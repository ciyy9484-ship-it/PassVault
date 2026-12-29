/**
 * 扩展更新检查：从 GitHub Releases 里找最新的浏览器扩展 zip（PassVault-BrowserExt-v*.zip），
 * 与当前 manifest.version 比较。
 *
 * 未打包（加载解压缩目录）扩展浏览器不会自动升级，所以这里只负责「发现新版本 + 给出下载链接」；
 * 下载后覆盖固定扩展目录并在扩展管理页点「重新加载」即可，manifest.key 固定了扩展 ID，配置不会丢。
 */
(function (root) {
  'use strict';

  const REPO = 'ciyy9484-ship-it/PassVault';
  const RELEASES_API = 'https://api.github.com/repos/' + REPO + '/releases?per_page=10';
  const RELEASES_PAGE = 'https://github.com/' + REPO + '/releases/latest';
  const EXT_ASSET_RE = /^PassVault-BrowserExt-v(\d+\.\d+\.\d+)\.zip$/i;

  function parseVersion(v) {
    const m = /^v?(\d+)\.(\d+)\.(\d+)$/.exec(String(v == null ? '' : v).trim());
    if (!m) return null;
    return [Number(m[1]), Number(m[2]), Number(m[3])];
  }

  /** a > b 返回 1，a === b 返回 0，a < b 返回 -1；任一版本号无法解析按 0（相等）处理 */
  function compareVersions(a, b) {
    const pa = parseVersion(a);
    const pb = parseVersion(b);
    if (!pa || !pb) return 0;
    for (let i = 0; i < 3; i++) {
      if (pa[i] !== pb[i]) return pa[i] > pb[i] ? 1 : -1;
    }
    return 0;
  }

  /** 从 Release 附件名里取扩展版本：PassVault-BrowserExt-v0.1.2.zip → 0.1.2 */
  function assetVersion(name) {
    const m = EXT_ASSET_RE.exec(String(name == null ? '' : name));
    return m ? m[1] : null;
  }

  /** 从 GitHub releases 数组里找版本号最大的扩展 zip 附件；找不到返回 null */
  function pickLatestExtension(releases) {
    let best = null;
    for (const rel of Array.isArray(releases) ? releases : []) {
      if (!rel || rel.draft || rel.prerelease) continue;
      for (const asset of Array.isArray(rel.assets) ? rel.assets : []) {
        const version = assetVersion(asset && asset.name);
        if (!version || !asset.browser_download_url) continue;
        if (!best || compareVersions(version, best.version) > 0) {
          best = {
            version,
            name: asset.name,
            url: asset.browser_download_url,
            releaseTag: rel.tag_name || '',
            releaseUrl: rel.html_url || RELEASES_PAGE,
            publishedAt: rel.published_at || '',
          };
        }
      }
    }
    return best;
  }

  /**
   * 检查是否有新版扩展。返回 { ok, current, latest, hasUpdate, url, releaseUrl, assetName, releaseTag, checkedAt }
   * 或 { ok:false, error }。网络失败/限流不抛异常，由调用方决定是否提示。
   */
  async function checkForUpdate(options) {
    const opts = options || {};
    const fetchImpl = opts.fetch || (typeof fetch === 'function' ? fetch.bind(globalThis) : null);
    if (!fetchImpl) return { ok: false, error: '当前环境不支持网络请求' };
    const cur = parseVersion(opts.current) ? String(opts.current) : '';
    if (!cur) return { ok: false, error: '当前版本号无效：' + String(opts.current) };
    try {
      const res = await fetchImpl(opts.apiUrl || RELEASES_API, {
        headers: { Accept: 'application/vnd.github+json' },
        cache: 'no-store',
      });
      if (!res || !res.ok) return { ok: false, error: 'GitHub API HTTP ' + (res ? res.status : '无响应') };
      const releases = await res.json();
      const latest = pickLatestExtension(releases);
      if (!latest) return { ok: false, error: '发布记录里没有找到扩展 zip' };
      return {
        ok: true,
        current: cur,
        latest: latest.version,
        hasUpdate: compareVersions(latest.version, cur) > 0,
        url: latest.url,
        releaseUrl: latest.releaseUrl,
        assetName: latest.name,
        releaseTag: latest.releaseTag,
        checkedAt: Date.now(),
      };
    } catch (e) {
      return { ok: false, error: (e && e.message) || String(e) };
    }
  }

  const api = {
    REPO,
    RELEASES_API,
    RELEASES_PAGE,
    parseVersion,
    compareVersions,
    assetVersion,
    pickLatestExtension,
    checkForUpdate,
  };

  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  (root.PV = root.PV || {}).update = api;
})(typeof globalThis !== 'undefined' ? globalThis : this);
