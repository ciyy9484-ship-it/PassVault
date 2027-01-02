/**
 * WebDAV 客户端：与 Android 端 WebDavClient.kt 行为对齐。
 *
 * 关键行为（保证多端同时用同一份 KDBX 不互相覆盖）：
 * - 默认只允许 https；本机回环（localhost/127.0.0.1/::1）允许 http
 * - GET 跟随重定向（最多 3 跳）：同源保留 Authorization，跨源剥离认证头（302 到 CDN 场景）
 * - 下载时记录同源的强 ETag / Last-Modified，用于条件写入
 * - 写入：COPY 备份 .bak（尽力）→ PUT 临时文件 → MOVE 覆盖（不支持时回退直接条件 PUT）
 * - MOVE 前用 PROPFIND 复核正式文件元数据，与下载时不一致则 412
 * - 新建（远端不存在）用 PUT If-None-Match: *
 * - 上传后回读校验 KDBX 文件头，失败尽量回滚
 */
(function (root) {
  'use strict';

  class DavError extends Error {
    constructor(code, message) {
      super(message);
      this.name = 'DavError';
      this.code = code;
    }
  }

  const KDBX_MAGIC = [0x03, 0xd9, 0xa2, 0x9a];
  // 已确认存在（MKCOL 成功或已存在）的同步目录缓存：避免每次保存都重复 MKCOL 每个目录段
  const dirReady = new Set();
  // 单请求总超时（对齐 Android WebDavClient 的 readTimeout 60s / callTimeout 120s）：服务器挂起时不能无限等
  const DEFAULT_TIMEOUT_MS = 60000;

  function timeoutLabel(ms) {
    return ms >= 1000 ? Math.round(ms / 1000) + ' 秒' : ms + ' 毫秒';
  }

  /**
   * 上传后校验判定（对齐 Android WebDavClient.verifyUploaded 的 KdbxVault.isKdbx && size > 64，
   * 共享向量 interop/upload-verify-cases.json）：字节数必须 > 64 且前 4 字节为 KDBX 魔数；
   * gzip 头（1f 8b）不是合法 KDBX 文件头（KDBX4 压缩在加密层内，文件头仍是 KDBX 魔数），一律拒绝。
   */
  function isKdbx(bytes) {
    const b = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
    if (b.length <= 64) return false;
    return KDBX_MAGIC.every((v, i) => b[i] === v);
  }

  function toUint8(value) {
    if (value instanceof Uint8Array) return value;
    if (value instanceof ArrayBuffer) return new Uint8Array(value);
    if (ArrayBuffer.isView(value)) return new Uint8Array(value.buffer, value.byteOffset, value.byteLength);
    throw new Error('期望二进制数据');
  }

  function isLoopback(host) {
    return host === 'localhost' || host === '127.0.0.1' || host === '::1' || host === '[::1]';
  }

  /** 服务器地址策略（对齐 UrlPolicy.kt） */
  function validateServerUrl(raw) {
    const text = String(raw || '').trim();
    if (!text) return '请填写服务器地址';
    let url;
    try {
      url = new URL(text);
    } catch (_) {
      return '地址格式不正确（需要完整 URL，例如 https://dav.example.com）';
    }
    if (url.protocol === 'https:') return null;
    if (url.protocol === 'http:' && isLoopback(url.hostname)) return null;
    if (url.protocol === 'http:') return '只允许 https://（本机 localhost / 127.0.0.1 可用 http）';
    return '只支持 http(s) 地址';
  }

  function normalizeDir(dir) {
    const clean = String(dir || '').trim().replace(/^\/+/, '').replace(/\/+$/, '');
    return clean || 'passvault';
  }

  function base64Utf8(str) {
    const bytes = new TextEncoder().encode(str);
    let binary = '';
    for (const b of bytes) binary += String.fromCharCode(b);
    return btoa(binary);
  }

  function friendly(code, action) {
    switch (code) {
      case 401: return action + '失败：账号或密码错误（401）';
      case 403: return action + '失败：服务器拒绝访问（403）';
      case 404: return action + '失败：文件或目录不存在（404）';
      case 409: return action + '失败：目录不存在（409）';
      case 412: return action + '失败：文件已被其他设备更新（412）';
      case 423: return action + '失败：文件被锁定（423）';
      case 507: return action + '失败：网盘空间不足（507）';
      default:
        if (code >= 500 && code <= 599) return action + '失败：服务器错误（' + code + '）';
        return action + '失败：HTTP ' + code;
    }
  }

  function stripQuery(url) {
    try {
      return new URL(url).origin + new URL(url).pathname;
    } catch (_) {
      return url;
    }
  }

  /** 可用的强 ETag：带引号的标准写法，或部分服务器（坚果云等）返回的裸值；弱 ETag / 非法值不用（对齐 Android strongEtag） */
  function strongEtag(etag) {
    if (!etag) return null;
    const t = String(etag).trim();
    if (!t) return null;
    if (/^W\//i.test(t)) return null; // 弱 ETag 不能用于 If-Match
    const quoted = t.length > 2 && t.startsWith('"') && t.endsWith('"') && t.slice(1, -1).indexOf('"') < 0;
    if (quoted) return t;
    const bare = t.length <= 128 && t !== '*' && /^[\x21-\x7E]+$/.test(t) && !/[",\\]/.test(t);
    return bare ? t : null;
  }

  /** 两个 ETag 是否同一版本：只忽略「带引号 / 裸写」的写法差异（GET 头与 PROPFIND 可能不一致） */
  function sameEtag(a, b) {
    const x = String(a || '').trim();
    const y = String(b || '').trim();
    if (x === y) return true;
    const bare = (v) => (v.length >= 2 && v.startsWith('"') && v.endsWith('"') ? v.slice(1, -1) : v);
    return bare(x) === bare(y);
  }

  /** 两个 HTTP 日期是否同一秒（Last-Modified 头与 PROPFIND getlastmodified 格式可能不同） */
  function sameHttpDate(a, b) {
    const x = String(a || '').trim();
    const y = String(b || '').trim();
    if (x === y) return true;
    const tx = Date.parse(x);
    const ty = Date.parse(y);
    if (Number.isNaN(tx) || Number.isNaN(ty)) return false;
    return Math.floor(tx / 1000) === Math.floor(ty / 1000);
  }

  async function sha256Hex(bytes) {
    if (!(globalThis.crypto && globalThis.crypto.subtle)) return null;
    const digest = await globalThis.crypto.subtle.digest('SHA-256', bytes);
    return Array.from(new Uint8Array(digest)).map((b) => b.toString(16).padStart(2, '0')).join('');
  }

  class WebDavClient {
    /**
     * @param {{url:string,user?:string,pass?:string,dir?:string,timeoutMs?:number}} config
     */
    constructor(config) {
      const err = validateServerUrl(config && config.url);
      if (err) throw new Error(err);
      this.cfg = {
        url: String(config.url).trim().replace(/\/+$/, ''),
        user: String(config.user || '').trim(),
        pass: config.pass || '',
        dir: normalizeDir(config.dir),
      };
      const timeoutMs = Number(config.timeoutMs);
      this.timeoutMs = Number.isFinite(timeoutMs) && timeoutMs > 0 ? timeoutMs : DEFAULT_TIMEOUT_MS;
    }

    base() { return this.cfg.url; }
    dirUrl() { return this.cfg.url + '/' + this.cfg.dir; }
    kdbxUrl() { return this.dirUrl() + '/passvault.kdbx'; }
    backupUrl() { return this.dirUrl() + '/passvault.kdbx.bak'; }
    tmpUrl() {
      const id = Math.random().toString(36).slice(2, 10);
      return this.dirUrl() + '/passvault.kdbx.upload-' + id;
    }

    authHeader() {
      if (!this.cfg.user && !this.cfg.pass) return null;
      return 'Basic ' + base64Utf8(this.cfg.user + ':' + this.cfg.pass);
    }

    /**
     * 发请求：5xx 或网络异常重试一次（对齐 Android WebDavClient.execute）。
     * opts.retry === false 时不重试（临时文件 PUT / MOVE / COPY / DELETE / 新建 PUT，对齐 Android 同调用点 retry=false）。
     */
    async request(url, method, body, headers, opts) {
      const options = opts || {};
      const attempts = options.retry === false ? 1 : 2;
      let lastErr = null;
      for (let attempt = 0; attempt < attempts; attempt++) {
        try {
          const resp = await this.requestOnce(url, method, body, headers, opts);
          if (attempt + 1 < attempts && resp.status >= 500 && resp.status <= 599) {
            lastErr = new DavError(resp.status, friendly(resp.status, method));
            try { await resp.arrayBuffer(); } catch (_) {}
            if (resp.__pvFinish) resp.__pvFinish();
            continue;
          }
          return resp;
        } catch (e) {
          lastErr = e;
          if (attempt + 1 >= attempts) throw e;
        }
      }
      throw lastErr || new Error('请求失败');
    }

    async requestOnce(url, method, body, headers, opts) {
      const options = opts || {};
      const auth = this.authHeader();
      const h = new Headers(headers || {});
      if (!h.has('User-Agent')) h.set('User-Agent', 'passvault/Extension');
      if (auth && options.withAuth !== false) h.set('Authorization', auth);
      // 用普通对象传头：Node undici 对 Headers 实例的 content-length 处理有 bug（invalid content-length header）
      // no-store：WebDAV 文件可能被其他设备更新，绝不能让浏览器 HTTP 缓存返回旧 KDBX
      const init = { method, headers: Object.fromEntries(h.entries()), redirect: 'manual', cache: 'no-store' };
      if (body != null) init.body = body;
      // 服务器挂起（接受连接不响应 / 响应头后不发完 body）不能无限等：同步在写锁里跑，卡住会让所有写操作一起卡死
      const timeoutMs = this.timeoutMs;
      const ctrl = new AbortController();
      let timedOut = false;
      const timer = setTimeout(() => {
        timedOut = true;
        try { ctrl.abort(); } catch (_) {}
      }, timeoutMs);
      if (timer && typeof timer.unref === 'function') timer.unref();
      const finish = () => clearTimeout(timer);
      const timeoutError = () => new Error('网络请求超时（' + method + '）：' + timeoutLabel(timeoutMs) + '无响应');
      init.signal = ctrl.signal;
      let resp;
      try {
        resp = await fetch(url, init);
      } catch (e) {
        finish();
        if (timedOut) throw timeoutError();
        const cause = e && e.cause ? (e.cause.code || e.cause.message || String(e.cause)) : '';
        throw new Error('网络请求失败（' + method + '）：' + ((e && e.message) || e) + (cause ? ' · ' + cause : ''));
      }
      // 响应体读取也可能挂起：读取结束（或失败）时清掉定时器，超时统一抛「网络请求超时」
      for (const name of ['arrayBuffer', 'text', 'json', 'blob']) {
        const orig = resp[name];
        if (typeof orig !== 'function') continue;
        resp[name] = async (...args) => {
          try {
            return await orig.apply(resp, args);
          } catch (e) {
            if (timedOut) throw timeoutError();
            throw e;
          } finally {
            finish();
          }
        };
      }
      resp.__pvFinish = finish;
      resp.__pvTimeout = () => (timedOut ? timeoutError() : null);
      return resp;
    }

    async readBody(resp, limit) {
      const max = limit || 64 * 1024 * 1024;
      const declared = Number(resp.headers.get('Content-Length'));
      if (Number.isFinite(declared) && declared > max) {
        await resp.arrayBuffer().catch(() => {});
        throw new Error('响应过大');
      }
      const buf = await resp.arrayBuffer();
      if (buf.byteLength > max) throw new Error('响应过大');
      return new Uint8Array(buf);
    }

    /** 只读取响应体开头 n 字节（读够就取消下载），用于上传后校验文件头，避免每次保存回读整个 KDBX */
    async readPrefix(resp, n) {
      const reader = resp.body && typeof resp.body.getReader === 'function' ? resp.body.getReader() : null;
      if (!reader) {
        const buf = new Uint8Array(await resp.arrayBuffer());
        return buf.subarray(0, n);
      }
      const chunks = [];
      let total = 0;
      try {
        while (total < n) {
          const { done, value } = await reader.read();
          if (done) break;
          if (value && value.byteLength) {
            chunks.push(value);
            total += value.byteLength;
          }
        }
      } catch (e) {
        const te = resp.__pvTimeout && resp.__pvTimeout();
        if (te) throw te;
        throw e;
      } finally {
        try { await reader.cancel(); } catch (_) {}
        if (resp.__pvFinish) resp.__pvFinish();
      }
      const out = new Uint8Array(Math.min(total, n));
      let off = 0;
      for (const c of chunks) {
        if (off >= out.length) break;
        const take = Math.min(c.byteLength, out.length - off);
        out.set(c.subarray(0, take), off);
        off += take;
      }
      return out;
    }

    /** 跟随 3xx，最多 3 跳；同源保留认证，跨源剥离 */
    async follow(resp, action) {
      let current = resp;
      let hops = 0;
      while (current.status >= 300 && current.status < 400 && hops < 3) {
        const loc = current.headers.get('Location');
        if (!loc) break;
        const fromUrl = new URL(current.url);
        const nextUrl = new URL(loc, current.url);
        const sameOrigin =
          nextUrl.protocol === fromUrl.protocol &&
          nextUrl.hostname === fromUrl.hostname &&
          nextUrl.port === fromUrl.port;
        // 销毁旧响应体
        try { await current.arrayBuffer(); } catch (_) {}
        current = await this.request(
          nextUrl.toString(),
          'GET',
          null,
          sameOrigin ? {} : { Authorization: '' }, // 跨源剥离认证
          { withAuth: sameOrigin },
        );
        hops++;
      }
      return current;
    }

    /** 读取文件元数据（PROPFIND Depth: 0），不存在返回 null，服务器不支持返回 null */
    async metaOf(url) {
      try {
        const resp = await this.request(url, 'PROPFIND', null, { Depth: '0' });
        if (resp.status === 404) return null;
        if (resp.status !== 207 && resp.status >= 400) return null;
        const xml = await resp.text();
        const fromBody = parseMultistatusMeta(xml, url);
        // 以 multistatus 响应体为准；个别服务器只放在响应头里，响应体取不到时再用响应头兜底
        return {
          etag: strongEtag(fromBody && fromBody.etag) || strongEtag(resp.headers.get('ETag')),
          lastModified: (fromBody && fromBody.lastModified) || resp.headers.get('Last-Modified') || null,
        };
      } catch (_) {
        return null;
      }
    }

    /** 文件是否存在（用于 404 时区分「真没有」和「下载被拦截」） */
    async exists() {
      try {
        const resp = await this.request(this.kdbxUrl(), 'PROPFIND', null, { Depth: '0' });
        return resp.status === 207 || resp.ok;
      } catch (_) {
        return false;
      }
    }

    /**
     * 下载远端 KDBX。
     * @returns {Promise<{bytes:Uint8Array, etag:string|null, lastModified:string|null}|null>}
     */
    async getKdbx() {
      const target = new URL(this.kdbxUrl());
      let resp = await this.request(this.kdbxUrl(), 'GET', null, { Accept: 'application/octet-stream' });
      resp = await this.follow(resp, '下载');
      if (resp.status === 404) {
        if (await this.exists()) {
          throw new Error('下载失败：文件存在但读取被拒绝（404），请稍后重试或检查网盘权限');
        }
        return null;
      }
      if (!resp.ok) throw new DavError(resp.status, friendly(resp.status, '下载'));
      const bytes = await this.readBody(resp);
      const finalUrl = new URL(resp.url || this.kdbxUrl());
      const sameOrigin =
        finalUrl.protocol === target.protocol &&
        finalUrl.hostname === target.hostname &&
        finalUrl.port === target.port;
      return {
        bytes,
        etag: sameOrigin ? strongEtag(resp.headers.get('ETag')) : null,
        lastModified: sameOrigin ? resp.headers.get('Last-Modified') : null,
        sha256: await sha256Hex(bytes),
      };
    }

    dirKey() {
      return this.base() + '|' + this.cfg.dir + '|' + (this.cfg.user || '');
    }

    /** 创建目录（支持多级 dir）；已存在等情况忽略。确认存在后记住，后续保存跳过 MKCOL */
    async ensureDir() {
      const key = this.dirKey();
      if (dirReady.has(key)) return;
      const segments = this.cfg.dir.split('/').filter(Boolean);
      let acc = this.base();
      let confirmed = true;
      for (const seg of segments) {
        acc += '/' + seg;
        try {
          const resp = await this.request(acc, 'MKCOL');
          if (!resp.ok && resp.status !== 405 && resp.status !== 301 && resp.status !== 302) {
            // 忽略，由后续上传报错；但别记住「目录已确认」，下次保存还要再试
            confirmed = false;
          }
          await resp.arrayBuffer().catch(() => {});
        } catch (_) {
          // 创建目录失败继续尝试上传
          confirmed = false;
        }
      }
      if (confirmed) dirReady.add(key);
    }

    async putBytes(url, bytes, headers, action) {
      const h = new Headers(headers || {});
      h.set('Content-Type', 'application/x-kdbx');
      // 不手动设 Content-Length：浏览器把它当 forbidden header 忽略，Node undici 对显式 content-length 有校验 bug
      const resp = await this.request(url, 'PUT', bytes, h, { retry: false });
      if (!resp.ok) throw new DavError(resp.status, friendly(resp.status, action || '上传'));
      await resp.arrayBuffer().catch(() => {});
    }

    async deleteQuiet(url) {
      try {
        const resp = await this.request(url, 'DELETE', null, null, { retry: false });
        await resp.arrayBuffer().catch(() => {});
        return resp.ok;
      } catch (_) {
        return false;
      }
    }

    async verifyUploaded(rollback) {
      let ok = false;
      let meta = null;
      try {
        let resp = await this.request(this.kdbxUrl(), 'GET', null, { Accept: 'application/x-kdbx' });
        resp = await this.follow(resp, '校验上传');
        if (resp.ok) {
          // 只读前 65 字节即可判断 > 64 字节 + 文件头（不把整个 KDBX 再下载一遍）
          const bytes = await this.readPrefix(resp, 65);
          ok = isKdbx(bytes);
          if (ok) {
            const target = new URL(this.kdbxUrl());
            const finalUrl = new URL(resp.url || this.kdbxUrl());
            const sameOrigin =
              finalUrl.protocol === target.protocol &&
              finalUrl.hostname === target.hostname &&
              finalUrl.port === target.port;
            meta = {
              etag: sameOrigin ? strongEtag(resp.headers.get('ETag')) : null,
              lastModified: sameOrigin ? resp.headers.get('Last-Modified') : null,
            };
          }
        } else {
          await resp.arrayBuffer().catch(() => {});
        }
      } catch (_) {
        ok = false;
      }
      if (ok) return meta || { etag: null, lastModified: null };
      const rolledBack = rollback ? await rollback().catch(() => false) : false;
      throw new Error(
        rolledBack
          ? '上传后校验失败，已回滚到上传前的状态；请检查网盘状态后重试'
          : '上传后校验失败（远端文件可能不完整），且无法回滚；请手动检查 passvault.kdbx 与 .bak',
      );
    }

    /**
     * 上传 KDBX。
     * @param {Uint8Array|ArrayBuffer} bytes
     * @param {{ifMatch?:string|null, ifUnmodifiedSince?:string|null, createOnly?:boolean, expectedSha256?:string|null}} opts
     * @returns {Promise<{etag:string|null, lastModified:string|null}>} 上传后正式文件的元数据（取自校验 GET 响应头，可能为 null）
     */
    async putKdbx(bytes, opts) {
      const b = toUint8(bytes);
      const { ifMatch = null, ifUnmodifiedSince = null, createOnly = false, expectedSha256 = null } = opts || {};

      await this.ensureDir();

      if (createOnly) {
        const meta = await this.metaOf(this.kdbxUrl());
        if (meta) throw new DavError(412, '文件已被其他设备创建（412），本次未覆盖；请重新同步合并');
        const putOnce = async () => {
          const h = new Headers();
          h.set('If-None-Match', '*');
          const resp = await this.request(this.kdbxUrl(), 'PUT', b, h, { retry: false });
          await resp.arrayBuffer().catch(() => {});
          if (resp.status === 412) throw new DavError(412, '文件已被其他设备创建（412），本次未覆盖；请重新同步合并');
          if (!resp.ok) throw new DavError(resp.status, friendly(resp.status, '上传'));
        };
        try {
          await putOnce();
        } catch (e) {
          // 「目录已存在」缓存可能过期（目录被外部删了）：清掉缓存重试一次
          if (e instanceof DavError && (e.code === 404 || e.code === 409)) {
            dirReady.delete(this.dirKey());
            await this.ensureDir();
            await putOnce();
          } else {
            throw e;
          }
        }
        return await this.verifyUploaded(async () => this.deleteQuiet(this.kdbxUrl()));
      }

      const tmp = this.tmpUrl();
      try {
        // 1) 尽力留一份服务端备份（COPY）；与上传临时文件互不依赖，并行省一个往返
        let backupMade = false;
        try {
          [backupMade] = await Promise.all([this.backupBestEffort(), this.putBytes(tmp, b, null, '上传临时文件')]);
        } catch (e) {
          // 「目录已存在」缓存可能过期（目录被外部删了）：清掉缓存重试一次
          if (e instanceof DavError && (e.code === 404 || e.code === 409)) {
            dirReady.delete(this.dirKey());
            await this.ensureDir();
            [backupMade] = await Promise.all([this.backupBestEffort(), this.putBytes(tmp, b, null, '上传临时文件')]);
          } else {
            throw e;
          }
        }
        // 只有本次真的做成了备份才允许校验失败时回滚（不能拿旧的 .bak 覆盖远端）
        const rollback = backupMade ? async () => this.restoreFromBackup() : null;

        // 2) MOVE 前用 PROPFIND 复核正式文件没被别人改过
        const meta = await this.metaOf(this.kdbxUrl());
        const etagMismatch = ifMatch != null && meta && meta.etag != null && !sameEtag(meta.etag, ifMatch);
        const timeMismatch =
          ifMatch == null && ifUnmodifiedSince != null && meta && meta.lastModified != null &&
          !sameHttpDate(meta.lastModified, ifUnmodifiedSince);
        if (etagMismatch || timeMismatch) {
          throw new DavError(412, '文件已被其他设备更新（412），本次未覆盖；请重新同步合并');
        }
        const hadValidators = ifMatch != null || ifUnmodifiedSince != null;
        const canVerify = ifMatch != null ? !!(meta && meta.etag != null)
          : (ifUnmodifiedSince != null ? !!(meta && meta.lastModified != null) : false);

        if (hadValidators && !canVerify) {
          // 下载时拿到的校验值现在读不到了：不能无条件 MOVE，改走带条件头的直接 PUT 让服务器判定
          if (expectedSha256 != null) await this.requireUnchangedContent(expectedSha256);
          await this.putDirect(b, meta, ifMatch, ifUnmodifiedSince);
          await this.deleteQuiet(tmp);
        } else {
          // 没有任何条件头可用的服务器（123 云盘这类下载拿不到校验值）：替换前按内容复核
          if (!hadValidators && expectedSha256 != null) {
            await this.requireUnchangedContent(expectedSha256);
          }
          // 3) MOVE 覆盖；不支持（405/501/500 等）时回退直接条件 PUT，成功后清理临时文件
          if (!(await this.safeMove(tmp))) {
            await this.putDirect(b, meta, ifMatch, ifUnmodifiedSince);
            await this.deleteQuiet(tmp);
          }
        }
        return await this.verifyUploaded(rollback);
      } catch (e) {
        await this.deleteQuiet(tmp);
        throw e;
      }
    }

    /** COPY 正式文件 → .bak；不支持就放弃 */
    async backupBestEffort() {
      try {
        const h = new Headers();
        h.set('Destination', this.backupUrl());
        h.set('Overwrite', 'T');
        const resp = await this.request(this.kdbxUrl(), 'COPY', null, h, { retry: false });
        await resp.arrayBuffer().catch(() => {});
        return resp.ok;
      } catch (_) {
        return false;
      }
    }

    async restoreFromBackup() {
      try {
        // 直接把 .bak 复制回正式文件（MOVE 不可用的服务器也能回滚）
        const h = new Headers();
        h.set('Destination', this.kdbxUrl());
        h.set('Overwrite', 'T');
        const c = await this.request(this.backupUrl(), 'COPY', null, h, { retry: false });
        await c.arrayBuffer().catch(() => {});
        return c.ok;
      } catch (_) {
        return false;
      }
    }

    /** 尝试 MOVE 覆盖正式文件；成功后返回 true，不支持（405/501/500 等）返回 false */
    async safeMove(fromUrl) {
      try {
        const h = new Headers();
        h.set('Destination', this.kdbxUrl());
        h.set('Overwrite', 'T');
        const resp = await this.request(fromUrl, 'MOVE', null, h, { retry: false });
        await resp.arrayBuffer().catch(() => {});
        return resp.ok;
      } catch (_) {
        return false;
      }
    }

    /** 正式文件当前内容的摘要；读不到（网络错误、文件被删）返回 null */
    async digestOf(url) {
      try {
        let resp = await this.request(url, 'GET', null, { Accept: 'application/octet-stream' });
        resp = await this.follow(resp, '复核');
        if (!resp.ok) {
          await resp.arrayBuffer().catch(() => {});
          return null;
        }
        return await sha256Hex(await this.readBody(resp));
      } catch (_) {
        return null;
      }
    }

    /** 替换前按内容复核正式文件是否还是下载时的版本：变了抛 412，读不到时不拦着上传 */
    async requireUnchangedContent(expectedSha256) {
      const current = await this.digestOf(this.kdbxUrl());
      if (current == null) return;
      if (current !== expectedSha256) {
        throw new DavError(412, '文件已被其他设备更新（412），本次未覆盖；请重新同步合并');
      }
    }

    /** 直接条件 PUT 覆盖正式文件（MOVE 不可用时的回退） */
    async putDirect(bytes, meta, ifMatch, ifUnmodifiedSince) {
      const h = new Headers();
      const etag = ifMatch != null ? (meta && meta.etag ? meta.etag : ifMatch) : null;
      if (etag != null) h.set('If-Match', etag);
      else if (ifUnmodifiedSince != null) h.set('If-Unmodified-Since', ifUnmodifiedSince);
      const resp = await this.request(this.kdbxUrl(), 'PUT', bytes, h);
      if (resp.status === 412) {
        await resp.arrayBuffer().catch(() => {});
        throw new DavError(412, '文件已被其他设备更新（412），本次未覆盖；请重新同步合并');
      }
      if (!resp.ok) throw new DavError(resp.status, friendly(resp.status, '上传'));
      await resp.arrayBuffer().catch(() => {});
    }

    /** 测试连接：PROPFIND 目标目录（404 也视为服务器可达） */
    async test() {
      const resp = await this.request(this.dirUrl(), 'PROPFIND', null, { Depth: '0' });
      await resp.arrayBuffer().catch(() => {});
      if (resp.status === 207 || resp.ok) return;
      if (resp.status === 404) return;
      throw new DavError(resp.status, friendly(resp.status, '测试连接'));
    }

    async mkcol() {
      await this.ensureDir();
    }
  }

  function decodeXmlEntities(s) {
    return String(s).replace(/&(#x[0-9a-fA-F]+|#\d+|quot|apos|lt|gt|amp);/g, (m, name) => {
      if (name === 'quot') return '"';
      if (name === 'apos') return "'";
      if (name === 'lt') return '<';
      if (name === 'gt') return '>';
      if (name === 'amp') return '&';
      const code = name.startsWith('#x') ? parseInt(name.slice(2), 16) : parseInt(name.slice(1), 10);
      if (!Number.isFinite(code) || code < 0 || code > 0x10ffff) return m;
      try {
        return String.fromCodePoint(code);
      } catch (_) {
        return m;
      }
    });
  }

  function urlPathKey(url) {
    try {
      return decodeURIComponent(url.pathname);
    } catch (_) {
      return url.pathname;
    }
  }

  /** 解析 PROPFIND multistatus 响应体里的 getetag / getlastmodified（对齐 Android parseMultiStatus） */
  function parseMultistatusMeta(xml, requestUrl) {
    if (!xml) return null;
    const text = String(xml);
    // 响应来自网盘，按不可信输入处理：带 DOCTYPE 的响应不解析（防实体展开）
    if (/<!DOCTYPE/i.test(text)) return null;
    const responses = [];
    const respRe = /<(?:[\w-]+:)?response[\s>][\s\S]*?<\/(?:[\w-]+:)?response>/gi;
    let rm;
    while ((rm = respRe.exec(text)) !== null) responses.push(rm[0]);
    if (responses.length === 0) return null;

    const parseOne = (block) => {
      let etag = null;
      let lastModified = null;
      const propstats = [];
      const psRe = /<(?:[\w-]+:)?propstat[\s>][\s\S]*?<\/(?:[\w-]+:)?propstat>/gi;
      let pm;
      while ((pm = psRe.exec(block)) !== null) propstats.push(pm[0]);
      // 只认 status 是 200 的 propstat（404 propstat 里是空属性，不能当成取到值）；没有 propstat 的简化响应直接取
      const scopes = propstats.length > 0
        ? propstats.filter((ps) => /<(?:[\w-]+:)?status[^>]*>[^<]*\b200\b/i.test(ps))
        : [block];
      for (const scope of scopes) {
        if (etag == null) {
          const em = /<(?:[\w-]+:)?getetag[^>]*>([^<]*)<\/(?:[\w-]+:)?getetag>/i.exec(scope);
          if (em) {
            const v = decodeXmlEntities(em[1]).trim();
            if (v) etag = v;
          }
        }
        if (lastModified == null) {
          const lm = /<(?:[\w-]+:)?getlastmodified[^>]*>([^<]*)<\/(?:[\w-]+:)?getlastmodified>/i.exec(scope);
          if (lm) {
            const v = decodeXmlEntities(lm[1]).trim();
            if (v) lastModified = v;
          }
        }
      }
      const hm = /<(?:[\w-]+:)?href[^>]*>([^<]*)<\/(?:[\w-]+:)?href>/i.exec(block);
      return { href: hm ? decodeXmlEntities(hm[1]).trim() : '', etag, lastModified };
    };

    const parsed = responses.map(parseOne);
    let pick = parsed.length === 1 ? parsed[0] : null;
    if (!pick && requestUrl) {
      try {
        const targetPath = urlPathKey(new URL(requestUrl));
        pick = parsed.find((r) => {
          if (!r.href) return false;
          try {
            return urlPathKey(new URL(r.href, requestUrl)) === targetPath;
          } catch (_) {
            return false;
          }
        }) || null;
      } catch (_) {
        pick = null;
      }
    }
    // 认不出请求的那个资源就当作没取到值：宁可不校验，也不能拿别的资源的 ETag 去比
    return { etag: pick ? pick.etag : null, lastModified: pick ? pick.lastModified : null };
  }

  const api = {
    WebDavClient,
    DavError,
    validateServerUrl,
    normalizeDir,
    friendly,
    isKdbx,
    strongEtag,
    sameEtag,
    sameHttpDate,
    sha256Hex,
    parseMultistatusMeta,
  };

  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  (root.PV = root.PV || {}).webdav = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
