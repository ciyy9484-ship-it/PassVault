#!/usr/bin/env node
/**
 * Bitwarden 模拟服务器（本地测试用，无第三方依赖，Node >= 18）。
 *
 * 用法：
 *   node tools/bw_mock_server.mjs [端口]      # 起 mock 服务（默认 8331），供 APK 手动联调
 *   node tools/bw_mock_server.mjs --vectors   # 打印测试向量 JSON（用于单元测试，密钥固定可复现）
 *
 * 独立实现 Bitwarden 客户端加密（对齐官方 Rust SDK）：
 *   主密钥  = PBKDF2-SHA256(主密码, 邮箱小写, 100000, 256bit)
 *   登录哈希 = PBKDF2-SHA256(主密钥, 主密码, 1 轮) → Base64
 *   拉伸    = HKDF-Expand-SHA256（仅 expand），info="enc"/"mac" 各 32B
 *   cipherstring type 2 = "2.iv|ct|mac"（AES-256-CBC + HMAC-SHA256，MAC 覆盖 iv||ct）
 *
 * 测试账号：test@example.com / 主密码 pv-test-1234
 */
import crypto from "node:crypto";
import http from "node:http";

export const EMAIL = "test@example.com";
export const MASTER_PASSWORD = "pv-test-1234";
export const ITERS = 100000;

// 两步验证（邮箱验证码）：启动时加 --2fa 或设 BW_MOCK_2FA=1 开启，固定验证码 123456
export const TWO_FACTOR = process.argv.includes("--2fa") || process.env.BW_MOCK_2FA === "1";
export const TWO_FACTOR_CODE = "123456";

// 固定密钥材料，保证向量可复现
const USER_KEY_HEX =
  "1111111111111111111111111111111111111111111111111111111111111111" +
  "2222222222222222222222222222222222222222222222222222222222222222";
const ITEM_KEY_HEX =
  "3333333333333333333333333333333333333333333333333333333333333333" +
  "4444444444444444444444444444444444444444444444444444444444444444";

// ---------- 独立加密实现 ----------

const b64 = (buf) => buf.toString("base64");
const unb64 = (s) => Buffer.from(s, "base64");

function pbkdf2(password, salt, iterations, len, digest = "sha256") {
  return crypto.pbkdf2Sync(password, salt, iterations, len, digest);
}

/** RFC 5869 仅 Expand 阶段 */
function hkdfExpand(prk, info, len) {
  const blocks = [];
  let t = Buffer.alloc(0);
  let i = 1;
  while (blocks.reduce((n, b) => n + b.length, 0) < len) {
    t = crypto.createHmac("sha256", prk).update(Buffer.concat([t, Buffer.from(info), Buffer.from([i])])).digest();
    blocks.push(t);
    i++;
  }
  return Buffer.concat(blocks).subarray(0, len);
}

function stretch(masterKey) {
  return {
    enc: hkdfExpand(masterKey, "enc", 32),
    mac: hkdfExpand(masterKey, "mac", 32),
  };
}

/** 用 64B 密钥（enc32+mac32）加密为 type 2 cipherstring */
function encryptCS(key64, plaintext) {
  const iv = crypto.randomBytes(16);
  const encKey = key64.subarray(0, 32);
  const macKey = key64.subarray(32, 64);
  const cipher = crypto.createCipheriv("aes-256-cbc", encKey, iv);
  const ct = Buffer.concat([cipher.update(Buffer.from(plaintext, "utf8")), cipher.final()]);
  const mac = crypto.createHmac("sha256", macKey).update(Buffer.concat([iv, ct])).digest();
  return `2.${b64(iv)}|${b64(ct)}|${b64(mac)}`;
}

/** 旧式 type 1（无 MAC）：AES-256-CBC，密钥为 enc32 */
function encryptLegacy1(key64, plaintext) {
  const iv = crypto.randomBytes(16);
  const cipher = crypto.createCipheriv("aes-256-cbc", key64.subarray(0, 32), iv);
  const ct = Buffer.concat([cipher.update(Buffer.from(plaintext, "utf8")), cipher.final()]);
  return `1.${b64(iv)}|${b64(ct)}`;
}

/** 解密 type 2 cipherstring（验证客户端加密是否合规） */
function decryptCS(key64, cs) {
  const dot = cs.indexOf(".");
  const type = Number(cs.slice(0, dot));
  const parts = cs.slice(dot + 1).split("|").map((part) => Buffer.from(part, "base64"));
  const iv = parts[0];
  const ct = parts[1];
  const mac = parts[2];
  if (type === 2) {
    const expect = crypto.createHmac("sha256", key64.subarray(32, 64)).update(Buffer.concat([iv, ct])).digest();
    if (!expect.equals(mac)) throw new Error("MAC mismatch");
    const d = crypto.createDecipheriv("aes-256-cbc", key64.subarray(0, 32), iv);
    return Buffer.concat([d.update(ct), d.final()]).toString("utf8");
  }
  throw new Error("unsupported cipherstring type " + type);
}

// ---------- 账户与数据 ----------

export const userKey = Buffer.from(USER_KEY_HEX, "hex");
export const itemKey = Buffer.from(ITEM_KEY_HEX, "hex");

export function deriveAccount() {
  const masterKey = pbkdf2(MASTER_PASSWORD, EMAIL, ITERS, 32);
  const hash = pbkdf2(masterKey, MASTER_PASSWORD, 1, 32);
  const stretched = stretch(masterKey);
  return {
    masterKey,
    masterHashB64: b64(hash),
    stretchEnc: stretched.enc,
    stretchMac: stretched.mac,
  };
}

// profile.key：用户密钥用拉伸后的主密钥包裹
const account = deriveAccount();
export const USER_KEY_CIPHER = encryptCS(
  Buffer.concat([account.stretchEnc, account.stretchMac]),
  userKey.toString("binary"),
);
export const ITEM_KEY_CIPHER = encryptCS(userKey, itemKey.toString("binary"));

const NOTE_PLAIN = "# 服务器笔记\n\n- [x] 已装宝塔\n- [ ] 迁移到 1Panel\n\n密码见 **测试网站** 条目。";
const FOLDER_NAME = "生产环境";

/** 客户端推送上来的条目（POST /api/ciphers 存进来，下次 sync 返回） */
export const pushedCiphers = [];
/** 客户端 PUT /api/ciphers/:id 更新过的内置条目 / DELETE 删除过的条目 id */
export const cipherOverrides = new Map();
export const deletedCipherIds = new Set();

/** /api/sync 响应体 */
export function buildSyncBody() {
  const baseCiphers = [
      {
        id: "c1",
        organizationId: null,
        folderId: "f1",
        type: 1,
        name: encryptCS(itemKey, "测试网站"),
        notes: encryptCS(itemKey, "这是备注，含中文与 emoji 🎉"),
        key: ITEM_KEY_CIPHER,
        favorite: true,
        deletedDate: null,
        login: {
          username: encryptCS(itemKey, "root"),
          password: encryptCS(itemKey, "P@ss 高兴 🎉"),
          totp: encryptCS(itemKey, "otpauth://totp/Bitwarden:test%40example.com?secret=JBSWY3DPEHPK3PXP&issuer=Example"),
          uris: [{ uri: encryptCS(itemKey, "https://example.com/login"), match: null }],
        },
        card: null,
        identity: null,
        fields: [
          { type: 0, name: encryptCS(itemKey, "文本字段"), value: encryptCS(itemKey, "值 1") },
          { type: 1, name: encryptCS(itemKey, "API Key"), value: encryptCS(itemKey, "sk-123456") },
          { type: 2, name: encryptCS(itemKey, "已开启"), value: encryptCS(itemKey, "true") },
        ],
      },
      {
        id: "c2",
        organizationId: null,
        folderId: null,
        type: 2,
        name: encryptCS(userKey, "服务器笔记"),
        notes: encryptCS(userKey, NOTE_PLAIN),
        key: null,
        favorite: false,
        deletedDate: null,
        login: null,
        card: null,
        identity: null,
        fields: [],
      },
      {
        id: "c3",
        organizationId: "org-1",
        folderId: null,
        type: 1,
        name: encryptCS(userKey, "组织条目应被跳过"),
        notes: null,
        key: null,
        favorite: false,
        deletedDate: null,
        login: { username: encryptCS(userKey, "org"), password: encryptCS(userKey, "org-pw"), totp: null, uris: null },
        card: null,
        identity: null,
        fields: [],
      },
      {
        id: "c4",
        organizationId: null,
        folderId: null,
        type: 1,
        name: encryptCS(userKey, "回收站条目应被跳过"),
        notes: null,
        key: null,
        favorite: false,
        deletedDate: "2026-01-01T00:00:00.000Z",
        login: { username: null, password: encryptCS(userKey, "trash-pw"), totp: null, uris: null },
        card: null,
        identity: null,
        fields: [],
      },
      {
        id: "c5",
        organizationId: null,
        folderId: null,
        type: 1,
        name: encryptLegacy1(userKey, "旧式条目（type 1）"),
        notes: null,
        key: null,
        favorite: false,
        deletedDate: null,
        login: { username: encryptLegacy1(userKey, "legacy-user"), password: encryptCS(userKey, "legacy-pw"), totp: null, uris: null },
        card: null,
        identity: null,
        fields: [],
      },
      ];
  const ciphers = baseCiphers
    .filter((c) => !deletedCipherIds.has(c.id))
    .map((c) => cipherOverrides.get(c.id) || c)
    .concat(pushedCiphers.filter((c) => !deletedCipherIds.has(c.id)));
  return {
    profile: { key: USER_KEY_CIPHER },
    folders: [{ id: "f1", name: encryptCS(userKey, FOLDER_NAME) }],
    ciphers,
  };
}

export const NOTE_PLAINTEXT = NOTE_PLAIN;
export const FOLDER_NAME_PLAINTEXT = FOLDER_NAME;

// ---------- 测试向量输出 ----------

function printVectors() {
  const sync = buildSyncBody();
  const c1 = sync.ciphers[0];
  console.log(JSON.stringify({
    email: EMAIL,
    password: MASTER_PASSWORD,
    iters: ITERS,
    masterKeyHex: account.masterKey.toString("hex"),
    masterHashB64: account.masterHashB64,
    stretchEncHex: account.stretchEnc.toString("hex"),
    stretchMacHex: account.stretchMac.toString("hex"),
    userKeyHex: userKey.toString("hex"),
    itemKeyHex: itemKey.toString("hex"),
    userKeyCipher: USER_KEY_CIPHER,
    itemKeyCipher: ITEM_KEY_CIPHER,
    // RFC 5869 附录 A.1（HKDF-SHA256，Expand 阶段以官方 PRK 为输入）
    rfc5869: {
      prkHex: "077709362c2e32df0ddc3f0dc47bba6390b6c73bb50f9c3122ec844ad7c2b3e5",
      infoHex: "f0f1f2f3f4f5f6f7f8f9",
      okmHex: "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
    },
    // 官方 Rust SDK utils.rs test_stretch_kdf_key 的向量
    sdkStretch: {
      keyHex: "1f4f68e29647b15ac250acd1118184518aa745a7fe95021b27c5402a16c3564b",
      encHex: "6f1fb22dee9825728fd77c5387adc3178e8678f93d84a3b671c5bdccbc15ed60",
      macHex: "dd7fceea651bca265634221c4e1cb910303d7fa6d1f7c257e81a3055c1f9b39b",
    },
    expect: {
      loginName: "测试网站",
      loginUsername: "root",
      loginPassword: "P@ss 高兴 🎉",
      loginUrl: "https://example.com/login",
      loginTotpSecret: "JBSWY3DPEHPK3PXP",
      loginNotes: "这是备注，含中文与 emoji 🎉",
      folderName: FOLDER_NAME,
      legacyName: "旧式条目（type 1）",
      legacyUsername: "legacy-user",
      legacyPassword: "legacy-pw",
      noteName: "服务器笔记",
      notePlain: NOTE_PLAIN,
      fieldName0: "文本字段",
      fieldValue0: "值 1",
      fieldName1: "API Key",
      fieldValue1: "sk-123456",
      fieldName2: "已开启",
      fieldValue2: "true",
    },
    canned: {
      prelogin: { kdf: 0, kdfIterations: ITERS },
      token: { access_token: "mock-token-abc", token_type: "Bearer", refresh_token: "mock-refresh-xyz", expires_in: 3600 },
      sync,
    },
  }, null, 2));
}

// ---------- HTTP 服务 ----------

function json(res, code, body) {
  res.writeHead(code, {
    "Content-Type": "application/json",
    "Access-Control-Allow-Origin": "*",
    "Access-Control-Allow-Methods": "GET, POST, PUT, DELETE, OPTIONS",
    "Access-Control-Allow-Headers": "Authorization, Content-Type",
  });
  res.end(JSON.stringify(body));
}

async function readBody(req) {
  const chunks = [];
  for await (const c of req) chunks.push(c);
  return Buffer.concat(chunks).toString("utf8");
}

function serve(port) {
  const server = http.createServer(async (req, res) => {
    if (req.method === "OPTIONS") return json(res, 204, {});
    const url = new URL(req.url, `http://127.0.0.1:${port}`);
    try {
      if (req.method === "POST" && url.pathname === "/identity/accounts/prelogin") {
        const body = JSON.parse(await readBody(req));
        if (body.email !== EMAIL) return json(res, 200, { kdf: 0, kdfIterations: ITERS });
        return json(res, 200, { kdf: 0, kdfIterations: ITERS });
      }
      if (req.method === "POST" && url.pathname === "/api/two-factor/send-email-login") {
        const body = JSON.parse(await readBody(req));
        console.log(`[bw-mock] send-email-login: email=${body.email ?? "-"} device=${body.deviceIdentifier ?? "-"}`);
        return json(res, 200, {});
      }
      if (req.method === "POST" && url.pathname === "/identity/connect/token") {
        const form = new URLSearchParams(await readBody(req));
        if (form.get("grant_type") === "password") {
          const expected = account.masterHashB64;
          if (form.get("username") !== EMAIL || form.get("password") !== expected) {
            return json(res, 400, { error: "invalid_grant", error_description: "Username or password incorrect." });
          }
          if (TWO_FACTOR) {
            const tf = form.get("twoFactorToken");
            if (!tf) {
              console.log("[bw-mock] password ok, 2FA required");
              return json(res, 400, {
                error: "invalid_grant",
                error_description: "Two factor required.",
                TwoFactorProviders: [1],
                TwoFactorProviders2: { 1: { Email: EMAIL } },
              });
            }
            if (tf !== TWO_FACTOR_CODE) {
              console.log(`[bw-mock] wrong 2FA code: ${tf}`);
              return json(res, 400, { error: "invalid_grant", error_description: "Invalid two factor token." });
            }
            console.log(`[bw-mock] 2FA ok (provider=${form.get("twoFactorProvider")})`);
          }
          return json(res, 200, {
            access_token: "mock-token-abc",
            token_type: "Bearer",
            refresh_token: "mock-refresh-xyz",
            expires_in: 3600,
          });
        }
        if (form.get("grant_type") === "refresh_token") {
          if (form.get("refresh_token") !== "mock-refresh-xyz") {
            return json(res, 400, { error: "invalid_grant", error_description: "Invalid refresh token." });
          }
          return json(res, 200, {
            access_token: "mock-token-refreshed",
            token_type: "Bearer",
            refresh_token: "mock-refresh-xyz",
            expires_in: 3600,
          });
        }
        return json(res, 400, { error: "unsupported_grant_type" });
      }
      if (req.method === "POST" && url.pathname === "/api/ciphers") {
        const auth = req.headers.authorization || "";
        if (!["Bearer mock-token-abc", "Bearer mock-token-refreshed"].includes(auth)) {
          return json(res, 401, { error: "unauthorized" });
        }
        const body = JSON.parse(await readBody(req));
        // 解密验证客户端加密是否合规
        const dec = (cs) => {
          try { return decryptCS(userKey, cs); } catch { return null; }
        };
        const name = dec(body.name);
        if (name === null) return json(res, 400, { error: "bad cipher (decrypt failed)" });
        console.log(
          `[bw-mock] pushed cipher: name="${name}" username="${dec(body.username) ?? "-"}" password="${dec(body.password) ?? "-"}"` +
          ` favorite=${body.favorite ?? false} notes="${dec(body.notes) ?? "-"}" fields=${(body.fields ?? []).length}` +
          ` tags=${(body.fields ?? []).map((f) => `${dec(f.name)}=${dec(f.value)}`).join(",") || "-"}`,
        );
        const id = "c-pushed-" + (pushedCiphers.length + 1);
        const cipher = {
          id,
          organizationId: null,
          folderId: body.folderId ?? null,
          type: 1,
          name: body.name,
          notes: body.notes ?? null,
          favorite: body.favorite ?? false,
          reprompt: body.reprompt ?? 0,
          login: {
            uri: null,
            uris: body.login?.uris ?? null,
            username: body.username ?? null,
            password: body.password ?? null,
            totp: body.totp ?? null,
          },
          collectionIds: null,
          deletedDate: null,
          edit: true,
          viewPassword: true,
          object: "cipherDetails",
        };
        pushedCiphers.push(cipher);
        return json(res, 200, cipher);
      }
      const cipherIdMatch = /^\/api\/ciphers\/([^/]+)$/.exec(url.pathname);
      if (cipherIdMatch && (req.method === "PUT" || req.method === "DELETE")) {
        const auth = req.headers.authorization || "";
        if (!["Bearer mock-token-abc", "Bearer mock-token-refreshed"].includes(auth)) {
          return json(res, 401, { error: "unauthorized" });
        }
        const id = decodeURIComponent(cipherIdMatch[1]);
        if (req.method === "DELETE") {
          deletedCipherIds.add(id);
          console.log(`[bw-mock] deleted cipher id=${id}`);
          return json(res, 200, {});
        }
        const body = JSON.parse(await readBody(req));
        const dec = (cs) => {
          try { return decryptCS(userKey, cs); } catch { return null; }
        };
        const name = dec(body.name);
        if (name === null) return json(res, 400, { error: "bad cipher (decrypt failed)" });
        const existing = pushedCiphers.find((c) => c.id === id);
        const known = existing || cipherOverrides.has(id) || ["c1", "c2", "c3", "c4", "c5"].includes(id);
        if (!known) return json(res, 404, { error: "not found" });
        const updated = {
          id,
          organizationId: null,
          folderId: existing ? existing.folderId ?? null : null,
          type: body.type ?? 1,
          name: body.name,
          notes: body.notes ?? null,
          key: null,
          favorite: body.favorite ?? false,
          reprompt: body.reprompt ?? 0,
          deletedDate: null,
          login: body.login
            ? {
                uri: null,
                uris: body.login.uris ?? null,
                username: body.login.username ?? null,
                password: body.login.password ?? null,
                totp: body.login.totp ?? null,
              }
            : null,
          card: null,
          identity: null,
          fields: body.fields ?? [],
          secureNote: body.secureNote ?? null,
          collectionIds: null,
          edit: true,
          viewPassword: true,
          object: "cipherDetails",
        };
        if (existing) pushedCiphers[pushedCiphers.indexOf(existing)] = updated;
        else cipherOverrides.set(id, updated);
        console.log(
          `[bw-mock] updated cipher id=${id} name="${name}" notes="${dec(body.notes) ?? "-"}" fields=${(body.fields ?? []).length}`,
        );
        return json(res, 200, updated);
      }
      if (req.method === "GET" && url.pathname === "/api/sync") {
        const auth = req.headers.authorization || "";
        if (!["Bearer mock-token-abc", "Bearer mock-token-refreshed"].includes(auth)) {
          return json(res, 401, { error: "unauthorized" });
        }
        return json(res, 200, buildSyncBody());
      }
      json(res, 404, { error: "not found" });
    } catch (e) {
      console.error("[bw-mock] handler error:", String(e && e.message || e));
      json(res, 500, { error: String(e && e.message || e) });
    }
  });
  server.listen(port, () => {
    console.log(`[bw-mock] listening on http://127.0.0.1:${port}`);
    console.log(`[bw-mock] account: ${EMAIL} / master password: ${MASTER_PASSWORD}`);
    console.log("[bw-mock] 在 APK 设置 → Bitwarden 导入 填 http://127.0.0.1:" + port + " 测试");
  });
}

if (process.argv.includes("--vectors")) {
  printVectors();
} else {
  serve(Number(process.argv[2]) || 8331);
}
