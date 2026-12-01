/* PassVault's Android KDBX mapping. Load vendor/kdbx-bundle.js first. */
(() => {
  "use strict";

  const { Kdbx, Credentials, ProtectedValue, KdbxUuid, Consts, ByteUtils, Int64, VarDictionary,
    BinaryStream, KdbxHeader, KdbxContext } = globalThis.PassVaultKdbxVendor;
  const TRASH = "回收站";
  const MAX_FILE_BYTES = 128 * 1024 * 1024;
  const EXTRA_ENTRIES = "PV_Entries";
  const STANDARD_KEYS = new Set(["username", "password", "url", "notes", "content", "totpSecret"]);
  const signature = [0x03, 0xd9, 0xa2, 0x9a, 0x67, 0xfb, 0x4b, 0xb5];
  const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
  const blank = value => !value || /^[\s\u001c-\u001f]*$/u.test(value);
  const sameList = (a, b) => a.length === b.length && a.every((value, i) => value === b[i]);
  const GROUP_NAMES = new Map([["password", "密码"], ["note", "笔记"], ["passkey", "通行密钥"]]);

  function byteView(bytes) {
    if (bytes instanceof ArrayBuffer) return new Uint8Array(bytes);
    if (ArrayBuffer.isView(bytes)) return new Uint8Array(bytes.buffer, bytes.byteOffset, bytes.byteLength);
    return null;
  }

  function isKdbx(bytes) {
    const data = byteView(bytes);
    return !!data && data.length >= 12 && signature.every((value, i) => data[i] === value);
  }

  function credentials(password) {
    if (typeof password !== "string") throw new TypeError("KDBX 密码必须为字符串");
    return new Credentials(ProtectedValue.fromString(password));
  }

  function text(entry, key) {
    const value = entry.fields.get(key);
    return value instanceof ProtectedValue ? value.getText() : value ?? "";
  }

  function setText(entry, key, value) {
    if (key === "Password" || entry.fields.get(key) instanceof ProtectedValue) {
      entry.fields.set(key, ProtectedValue.fromString(value));
    } else {
      entry.fields.set(key, value);
    }
  }

  function decodeTotp(value) {
    value = value.trim();
    if (/^otpauth:\/\//i.test(value)) {
      try {
        const uri = new URL(value);
        const parts = new Map(new URLSearchParams(uri.search));
        if (!parts.has("secret")) return value;
        const secret = parts.get("secret");
        const label = decodeURIComponent(uri.pathname.replace(/^\//, "").replace(/\+/g, " "));
        return /^steam$/i.test(parts.get("issuer") || "") || /steam/i.test(label)
          ? "steam://" + secret.replaceAll(" ", "") : secret;
      } catch {
        return value;
      }
    }
    return value.replaceAll(" ", "");
  }

  function encodeTotp(value, title) {
    if (/^(otpauth|steam):\/\//i.test(value)) return value;
    const label = new URLSearchParams({ label: blank(title) ? "PassVault" : title }).toString().slice(6);
    return `otpauth://totp/${label}?secret=${value.replaceAll(" ", "").toUpperCase()}`;
  }

  function stringMap(raw) {
    if (blank(raw)) return Object.create(null);
    try {
      const data = JSON.parse(raw);
      if (data && typeof data === "object" && !Array.isArray(data) && Object.values(data).every(v => typeof v === "string")) {
        return Object.assign(Object.create(null), data);
      }
    } catch {
      // Keep malformed PV_Data on disk when patching unrelated fields.
    }
    return null;
  }

  function customEntries(raw) {
    try {
      const data = JSON.parse(raw);
      if (Array.isArray(data) && data.every(row => row && typeof row.key === "string" && typeof row.value === "string" && typeof row.secret === "boolean")) {
        return data.map(({ key, value, secret }) => ({ key, value, secret }));
      }
    } catch {
      // This key may contain data from another application.
    }
    return null;
  }

  function epoch(value, fallback) {
    const number = /^[-+]?\d+$/.test(value) ? Number(value) : NaN;
    if (Number.isSafeInteger(number) && Math.abs(number) <= 8.64e15) return number;
    const millis = fallback?.getTime();
    return Number.isSafeInteger(millis) ? millis : 0;
  }

  function idFor(entry) {
    const stored = text(entry, "PV_Id");
    if (!blank(stored)) return stored;
    const hex = ByteUtils.bytesToHex(entry.uuid.bytes);
    return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
  }

  function attachmentMetadata(entry) {
    const attachments = [];
    for (const name of entry.binaries.keys()) {
      const sep = name.indexOf(":", 4);
      if (name.startsWith("att-") && sep > 4) attachments.push({ id: name.slice(4, sep), name: name.slice(sep + 1) });
    }
    return attachments;
  }

  function itemFor(entry, inTrash) {
    const typeField = text(entry, "PV_Type");
    const title = text(entry, "Title");
    const notes = text(entry, "Notes");
    const password = text(entry, "Password");
    const type = blank(typeField) ? (!blank(notes) && blank(password) ? "note" : "password") : typeField;
    const fields = Object.assign(Object.create(null), { username: text(entry, "UserName"), password, url: text(entry, "URL") });
    if (type === "note") {
      fields.content = notes;
      fields.isMarkdown = "1";
    } else {
      fields.notes = notes;
    }
    fields.totpSecret = decodeTotp(text(entry, "TOTP"));
    Object.assign(fields, stringMap(text(entry, "PV_Data")));
    const entries = type === "custom" ? customEntries(fields[EXTRA_ENTRIES]) : null;
    if (entries) delete fields[EXTRA_ENTRIES];
    if (type === "note") {
      const attachments = attachmentMetadata(entry);
      if (attachments.length) fields.atts = JSON.stringify(attachments);
    }
    for (const key of Object.keys(fields)) if (blank(fields[key])) delete fields[key];
    return {
      id: idFor(entry), type, title: blank(title) ? "未命名" : title,
      favorite: text(entry, "PV_Favorite") === "1", tags: [...entry.tags],
      deleted: inTrash || text(entry, "PV_Deleted") === "1",
      createdAt: epoch(text(entry, "PV_CreatedAt"), entry.times.creationTime),
      updatedAt: Math.max(0, epoch(text(entry, "PV_UpdatedAt"), entry.times.lastModTime)),
      fields: { ...fields }, entries: entries || []
    };
  }

  function isTrash(db, group) {
    return group.name === TRASH || (db.meta.recycleBinEnabled && group.uuid.equals(db.meta.recycleBinUuid));
  }

  function groupInTrash(db, group) {
    for (; group; group = group.parentGroup) if (isTrash(db, group)) return true;
    return false;
  }

  function indexEntries(db) {
    const entries = new Map();
    const groups = db.groups.map(group => [group, false]).reverse();
    while (groups.length) {
      const [group, parentTrash] = groups.pop();
      const inTrash = parentTrash || isTrash(db, group);
      for (const entry of group.entries) {
        const item = itemFor(entry, inTrash);
        if (entries.has(item.id)) throw new Error("KDBX 包含重复的条目 ID");
        entries.set(item.id, { entry, item, inTrash });
      }
      for (let i = group.groups.length - 1; i >= 0; i--) groups.push([group.groups[i], inTrash]);
    }
    return entries;
  }

  function checkKdf(header) {
    const params = header.kdfParameters;
    const uuid = params?.get("$UUID");
    const aes = uuid instanceof ArrayBuffer && ByteUtils.bytesToBase64(uuid) === Consts.KdfId.Aes;
    if (header.versionMajor === 3 || aes) {
      const rounds = aes ? Number(params.get("R")) : header.keyEncryptionRounds;
      if (!Number.isSafeInteger(rounds) || rounds < 1 || rounds > 10_000_000) {
        throw new Error("KDBX AES-KDF 轮数超出浏览器限制");
      }
    }
  }

  function inspectHeader(input) {
    const stream = new BinaryStream(input);
    const header = KdbxHeader.read(stream, new KdbxContext({ kdbx: new Kdbx() }));
    checkKdf(header);
    if (header.versionMajor === 4) {
      // Validate the block framing before an invalid key can mask a truncated file.
      const view = new DataView(input);
      let offset = stream.pos + 64;
      let hasData = false;
      while (offset + 36 <= input.byteLength) {
        const length = view.getUint32(offset + 32, true);
        offset += 36;
        if (!length && hasData && offset === input.byteLength) return header;
        if (!length || length > input.byteLength - offset) break;
        hasData = true;
        offset += length;
      }
      throw new Error("KDBX 数据块边界无效");
    }
    return header;
  }

  async function read(bytes, password) {
    const data = byteView(bytes);
    if (!data || data.length > MAX_FILE_BYTES || !isKdbx(data)) throw new Error("KDBX 文件头无效或文件过大");
    const input = data.slice().buffer;
    const header = inspectHeader(input);
    let db;
    try {
      db = await Kdbx.load(input, credentials(password));
    } catch (error) {
      // In KDBX 4 the validated header's key check gives a bare InvalidKey.
      // A legacy AES padding failure or an authenticated payload error is ambiguous.
      if (header.versionMajor === 4 && error.code === Consts.ErrorCodes.InvalidKey && error.message === `Error ${Consts.ErrorCodes.InvalidKey}`) {
        throw Object.assign(new Error("KDBX 主密码不正确"), { code: "KDBX_BAD_PASSWORD" });
      }
      throw error;
    }
    const items = [...indexEntries(db).values()].map(({ item }) => item);
    return { vault: { app: "passvault", format: 1, rev: 1, updatedAt: Date.now(), items }, db };
  }

  function destination(db, item, entry) {
    const root = db.getDefaultGroup();
    if (item.deleted) {
      const configured = db.meta.recycleBinEnabled && db.getGroup(db.meta.recycleBinUuid);
      if (configured && configured !== root) return configured;
      return root.groups.find(group => group.name === TRASH) || db.createGroup(root, TRASH);
    }
    if (entry?.previousParentGroup) {
      const previous = db.getGroup(entry.previousParentGroup);
      if (previous && !groupInTrash(db, previous)) return previous;
    }
    const name = GROUP_NAMES.get(item.type) || "其他";
    return root.groups.find(group => group.name === name && !groupInTrash(db, group)) || db.createGroup(root, name);
  }

  function newDatabase(password) {
    const db = Kdbx.create(credentials(password), "PassVault");
    db.setKdf(Consts.KdfId.Argon2d);
    const kdf = db.header.kdfParameters;
    kdf.set("M", VarDictionary.ValueType.UInt64, new Int64(32 * 1024 * 1024));
    kdf.set("I", VarDictionary.ValueType.UInt64, new Int64(3));
    db.getGroup(db.meta.recycleBinUuid).name = TRASH;
    return db;
  }

  function updateFields(entry, item, before) {
    const fields = item.fields || {};
    const old = before?.fields || {};
    const data = stringMap(text(entry, "PV_Data"));
    let extraChanged = false;
    function standard(key, name, encode = value => value) {
      if (before && before.type === item.type && !Object.hasOwn(fields, key)) return;
      const value = blank(fields[key]) ? "" : fields[key];
      if (!before || value !== (old[key] || "")) {
        if (name !== "TOTP" || value) setText(entry, name, encode(value));
        else entry.fields.delete(name);
        if (data && Object.hasOwn(data, key)) {
          delete data[key];
          extraChanged = true;
        }
      }
    }
    standard("username", "UserName");
    standard("password", "Password");
    standard("url", "URL");
    standard(item.type === "note" ? "content" : "notes", "Notes");
    standard("totpSecret", "TOTP", value => encodeTotp(value, item.title));
    const extras = new Map(Object.entries(fields).filter(([key]) => !STANDARD_KEYS.has(key)));
    if (item.type === "custom" && item.entries) {
      const rows = customEntries(JSON.stringify(item.entries));
      if (rows && JSON.stringify(rows) !== JSON.stringify(before?.entries || [])) {
        extras.set(EXTRA_ENTRIES, rows.length ? JSON.stringify(rows) : "");
      }
    }
    for (const [key, raw] of extras) {
      const value = blank(raw) ? "" : raw;
      if (value === (old[key] || "") && !(key === EXTRA_ENTRIES && !value && before?.entries.length)) continue;
      if (!data) throw new Error("KDBX 条目的 PV_Data 无效，无法安全更新扩展字段");
      if (value) data[key] = value;
      else delete data[key];
      extraChanged = true;
    }
    if (extraChanged) {
      if (Object.keys(data).length) setText(entry, "PV_Data", JSON.stringify(data));
      else entry.fields.delete("PV_Data");
    }
  }

  function applyItem(db, item, previous, usedUuids) {
    const before = previous?.item;
    // App merge takes the remote on equal timestamps except for a local tombstone.
    if (before && (item.updatedAt < before.updatedAt ||
        (item.updatedAt === before.updatedAt && !(item.deleted && !before.deleted)))) return;
    const entry = previous?.entry || db.createEntry(destination(db, item));
    const updatedAt = new Date(item.updatedAt);
    if (!before) {
      if (UUID.test(item.id)) {
        const uuid = new KdbxUuid(ByteUtils.hexToBytes(item.id.replaceAll("-", "")));
        if (!uuid.empty && !usedUuids.has(uuid.id)) entry.uuid = uuid;
      }
      usedUuids.add(entry.uuid.id);
      entry.icon = item.type === "note" ? Consts.Icons.Note : Consts.Icons.Key;
      setText(entry, "PV_Id", item.id);
      entry.times.lastAccessTime = updatedAt;
      entry.times.locationChanged = updatedAt;
      entry.times.expiryTime = undefined;
    }
    if (!before || item.createdAt !== undefined && item.createdAt !== before.createdAt) {
      const createdAt = Number.isSafeInteger(item.createdAt) ? item.createdAt : item.updatedAt;
      setText(entry, "PV_CreatedAt", String(createdAt));
      entry.times.creationTime = new Date(createdAt > 0 ? createdAt : item.updatedAt);
    }
    if (!before || item.type !== before.type) setText(entry, "PV_Type", item.type);
    if (!before || item.title !== before.title) setText(entry, "Title", item.title);
    if (!before || !!item.favorite !== before.favorite) setText(entry, "PV_Favorite", item.favorite ? "1" : "0");
    if (!before || !sameList(item.tags || [], before.tags)) entry.tags = [...(item.tags || [])];
    if (!before || !!item.deleted !== before.deleted) {
      if (item.deleted) setText(entry, "PV_Deleted", "1");
      else entry.fields.delete("PV_Deleted");
      if (previous && !!item.deleted !== previous.inTrash) {
        db.move(entry, destination(db, item, entry));
        entry.times.locationChanged = updatedAt;
      }
    }
    updateFields(entry, item, before);
    setText(entry, "PV_UpdatedAt", String(item.updatedAt));
    entry.times.lastModTime = updatedAt;
  }

  async function write(vault, password, db = null) {
    if (db) db.credentials = credentials(password);
    else db = newDatabase(password);
    const entries = indexEntries(db);
    const usedUuids = new Set();
    for (const root of db.groups) for (const object of root.allGroupsAndEntries()) usedUuids.add(object.uuid.id);
    for (const item of vault.items) applyItem(db, item, entries.get(item.id), usedUuids);
    const bytes = await db.save();
    if (bytes.byteLength > MAX_FILE_BYTES) throw new Error("KDBX 文件过大");
    return new Uint8Array(bytes);
  }

  globalThis.PassVaultKdbx = Object.freeze({ read, write, isKdbx });
})();
