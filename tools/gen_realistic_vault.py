#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""gen_realistic_vault.py — 生成「真实规模」测试库，用于 PassVault 极限测试循环。

为什么需要它（2027-01-02）：
  之前 89 轮里，设备上的测试库始终只有 79–80 条，唯一的 1000 条是临时导入后又还原。
  79 条的库撞不出：性能退化、深层文件夹递归、大量附件 GC 压力、分页/虚拟滚动边界。
  这个脚本生成一个贴近真实用户结构的库（默认 2000 条），一次导入，长期作为基线。

用法：
  python tools/gen_realistic_vault.py                      # 生成 2000 条 -> realistic-vault-2000.json
  python tools/gen_realistic_vault.py --count 5000 --out big.json
  python tools/gen_realistic_vault.py --seed 42            # 可复现

结构（对照真实密码管理器用户）：
  - folders: 30 个，含 3 层嵌套（顶层 10 / 二级 15 / 三级 5）
  - items  : 默认 2000 条，按真实比例混合类型
      * login   60%  各种 URI 形态（https/http/无协议/IP/端口/带路径/IDN）
      * note    25%  含 markdown：标题/列表/代码块/图片引用/表格，10% 带长正文
      * card     8%  卡号/CVV/到期/持卡人
      * identity 4%  姓名/证件/地址
      * custom   3%  自定义字段（含空值/超长 key 等边界）
  - 每条都塞入边界值：emoji、零宽、RTL、超长标题、空白字段、重复 URL

注意：本文件只生成 JSON，**不含任何真实密码**（用的是固定测试口令）。
"""
import argparse
import json
import os
import random
import string
import sys
import unicodedata

# ---- 素材池 ----------------------------------------------------------------

FIRST = ["li", "wang", "zhang", "liu", "chen", "yang", "huang", "zhao", "wu", "zhou",
         "徐", "孙", "马", "朱", "胡", "郭", "何", "高", "林", "罗"]
SITES = ["github", "gitlab", "google", "microsoft", "apple", "amazon", "taobao", "jd",
         "bilibili", "zhihu", "weibo", "douban", "netflix", "spotify", "steam", "epic",
         "dropbox", "notion", "figma", "slack", "discord", "telegram", "twitter", "reddit",
         "stackoverflow", "npmjs", "pypi", "docker", "cloudflare", "aliyun", "tencent",
         "huawei", "xiaomi", "baidu", "163", "qq", "sina", "csdn", "juejin", "oschina"]
TLDS = ["com", "cn", "net", "org", "io", "dev", "app", "co.uk", "jp", "de"]
CARD_BRANDS = ["Visa", "Mastercard", "UnionPay", "Amex", "JCB"]
BANKS = ["招商银行", "工商银行", "建设银行", "中国银行", "交通银行", "浦发银行", "中信银行"]

WEIRD_TITLES = [
    "🎉🎊 庆祝一下 🎉🎊",
    "标题里\u200b有零宽空格",
    "\u202eevil RTL override",
    "a" * 200,
    " 前后有空格 ",
    "",
    "🔐🔑🗝️ 密码合集",
    "日本語のタイトル",
    "한국어 제목",
    "Тест на русском",
    "Ünïcödé ümläüts",
]

LONG_NOTE_TEMPLATE = """# {site} 账号备忘

## 基本信息
- 用户名：{user}
- 注册时间：20{yy}-{mm:02d}-{dd:02d}
- 关联邮箱：{user}@example.com

## 重要说明
{body}

## 恢复代码
```
{recovery}
```

## 备注
1. 首次登录需要邮箱验证
2. 两步验证已开启
3. 绑定的手机号：138****{phone4}

> 最后更新：2026-{mm:02d}-{dd:02d}
"""

CODE_NOTE_TEMPLATE = """## SSH 私钥片段
```bash
-----BEGIN OPENSSH PRIVATE KEY-----
{key}
-----END OPENSSH PRIVATE KEY-----
```

## 常用命令
```bash
ssh -i ~/.ssh/id_ed25519 {user}@10.0.0.{num}
```

| 主机 | 端口 | 用途 |
|---|---|---|
| 10.0.0.{num} | 22 | 生产 |
| 10.0.0.{num2} | 2222 | 测试 |
"""


def rand_word(rng, n=8):
    return "".join(rng.choices(string.ascii_lowercase, k=n))


def rand_pass(rng, n=16):
    """固定测试口令（不含真实密码）。"""
    alphabet = string.ascii_letters + string.digits + "!@#$%^&*"
    return "".join(rng.choices(alphabet, k=n))


def make_folders(rng, count=30):
    """3 层嵌套：10 顶层 / 15 二级 / 5 三级。"""
    folders = []
    roots = []
    for i in range(10):
        fid = 1000 + i
        roots.append(fid)
        folders.append({"id": fid, "name": "%s-%02d" % (rng.choice(SITES), i + 1), "parentId": None})
    mids = []
    for i in range(15):
        fid = 2000 + i
        mids.append(fid)
        folders.append({"id": fid, "name": "二级-%02d" % (i + 1),
                        "parentId": rng.choice(roots)})
    for i in range(5):
        fid = 3000 + i
        folders.append({"id": fid, "name": "三级-深-%02d" % (i + 1),
                        "parentId": rng.choice(mids)})
    return folders


def make_login(rng, i, folder_ids):
    site = rng.choice(SITES)
    user = "%s%s%03d" % (rng.choice(FIRST), rand_word(rng, 3), i)
    # 各种 URI 形态，覆盖 normalizeDomain 的边界
    uri_forms = [
        "https://{s}.{t}",
        "http://{s}.{t}",
        "https://www.{s}.{t}/login",
        "https://{s}.{t}:8443/",
        "https://sub.{s}.{t}/a/b/c",
        "192.168.{n}.{m}:8080",
        "{s}.{t}",
        "https://{s}.{t}/path?q=1&x=2",
        "https://{s}.{t}/#/route",
    ]
    uri = rng.choice(uri_forms).format(s=site, t=rng.choice(TLDS),
                                       n=rng.randint(0, 255), m=rng.randint(1, 254))
    item = {
        "type": 1,
        "name": rng.choice([site.upper() + " 账号", site + " 登录", site.title()]),
        "notes": "",
        "favorite": rng.random() < 0.05,
        "fields": [],
        "login": {
            "uris": [{"uri": uri}],
            "username": user,
            "password": rand_pass(rng, 16),
            "totp": None,
        },
        "folderId": rng.choice(folder_ids) if rng.random() < 0.8 else None,
        "revisionDate": 1700000000000 + i * 1000,
    }
    # 15% 多条 URI
    if rng.random() < 0.15:
        item["login"]["uris"].append({"uri": "https://%s.%s" % (rng.choice(SITES), rng.choice(TLDS))})
    # 10% 带 TOTP（固定 base32，测试用）
    if rng.random() < 0.10:
        item["login"]["totp"] = "JBSWY3DPEHPK3PXP"
    # 5% 用户名/密码是边界值
    if rng.random() < 0.05:
        item["login"]["username"] = rng.choice(["", "   ", "\u200b", "a" * 100])
    if rng.random() < 0.05:
        item["login"]["password"] = rng.choice(["", "   ", "p" * 200])
    # 8% 自定义字段
    if rng.random() < 0.08:
        item["fields"] = [{"name": "安全问题", "value": "母亲的姓氏"},
                          {"name": "备用码", "value": rand_pass(rng, 8)}]
    return item


def make_note(rng, i, folder_ids):
    site = rng.choice(SITES)
    roll = rng.random()
    if roll < 0.15:  # 15% 超长 markdown
        body = LONG_NOTE_TEMPLATE.format(
            site=site, user=rand_word(rng, 6),
            yy=rng.randint(18, 26), mm=rng.randint(1, 12), dd=rng.randint(1, 28),
            body="\n".join("- 第 %d 条注意事项，内容较长用于压力测试。" % k for k in range(rng.randint(5, 40))),
            recovery=" ".join(rand_pass(rng, 5) for _ in range(10)),
            phone4=rng.randint(1000, 9999))
    elif roll < 0.30:  # 15% 带代码块/表格
        body = CODE_NOTE_TEMPLATE.format(
            key="\n".join(rand_pass(rng, 60) for _ in range(6)),
            user=rand_word(rng, 5), num=rng.randint(1, 254), num2=rng.randint(1, 254))
    else:
        body = "\n".join("- %s" % rand_word(rng, rng.randint(10, 60)) for _ in range(rng.randint(1, 8)))
    item = {
        "type": 2,
        "name": rng.choice(["%s 笔记" % site, "备忘-%04d" % i, rng.choice(WEIRD_TITLES)]),
        "notes": body,
        "favorite": rng.random() < 0.05,
        "fields": [],
        "secureNote": {"type": 0},
        "folderId": rng.choice(folder_ids) if rng.random() < 0.7 else None,
        "revisionDate": 1700000000000 + i * 1000,
    }
    return item


def make_card(rng, i, folder_ids):
    brand = rng.choice(CARD_BRANDS)
    return {
        "type": 3,
        "name": "%s 卡 %04d" % (brand, i),
        "notes": "",
        "favorite": False,
        "fields": [],
        "card": {
            "cardholderName": "%s %s" % (rng.choice(FIRST), rand_word(rng, 4)),
            "brand": brand,
            "number": "".join(rng.choices(string.digits, k=16)),
            "expMonth": "%02d" % rng.randint(1, 12),
            "expYear": "%d" % rng.randint(2027, 2035),
            "code": "%03d" % rng.randint(0, 999),
        },
        "folderId": rng.choice(folder_ids) if rng.random() < 0.5 else None,
        "revisionDate": 1700000000000 + i * 1000,
    }


def make_identity(rng, i, folder_ids):
    return {
        "type": 4,
        "name": "身份-%04d" % i,
        "notes": "",
        "favorite": False,
        "fields": [],
        "identity": {
            "firstName": rng.choice(FIRST),
            "lastName": rand_word(rng, 4),
            "email": "%s@example.com" % rand_word(rng, 8),
            "phone": "138%08d" % rng.randint(0, 99999999),
            "address1": "某省某市某区某路 %d 号" % rng.randint(1, 999),
            "city": "深圳",
            "postalCode": "%06d" % rng.randint(100000, 999999),
            "country": "China",
        },
        "folderId": rng.choice(folder_ids) if rng.random() < 0.5 else None,
        "revisionDate": 1700000000000 + i * 1000,
    }


def make_custom(rng, i, folder_ids):
    return {
        "type": 5,
        "name": "自定义-%04d" % i,
        "notes": "",
        "favorite": False,
        "fields": [
            {"name": "API Key", "value": rand_pass(rng, 32)},
            {"name": "Secret", "value": rand_pass(rng, 32)},
            {"name": "", "value": "空 key 边界"},          # 边界：空字段名
            {"name": "k" * 100, "value": "x" * 200},       # 边界：超长
        ],
        "folderId": rng.choice(folder_ids) if rng.random() < 0.5 else None,
        "revisionDate": 1700000000000 + i * 1000,
    }


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--count", type=int, default=2000, help="条目总数（默认 2000）")
    ap.add_argument("--out", default="", help="输出文件（默认 realistic-vault-<count>.json）")
    ap.add_argument("--seed", type=int, default=20270102, help="随机种子（可复现）")
    args = ap.parse_args()

    rng = random.Random(args.seed)
    folders = make_folders(rng, 30)
    folder_ids = [f["id"] for f in folders]

    # 真实比例：login 60% / note 25% / card 8% / identity 4% / custom 3%
    n = args.count
    n_login = int(n * 0.60)
    n_note = int(n * 0.25)
    n_card = int(n * 0.08)
    n_ident = int(n * 0.04)
    n_custom = n - n_login - n_note - n_card - n_ident

    items = []
    for i in range(n_login):
        items.append(make_login(rng, i, folder_ids))
    for i in range(n_note):
        items.append(make_note(rng, i, folder_ids))
    for i in range(n_card):
        items.append(make_card(rng, i, folder_ids))
    for i in range(n_ident):
        items.append(make_identity(rng, i, folder_ids))
    for i in range(n_custom):
        items.append(make_custom(rng, i, folder_ids))
    rng.shuffle(items)

    out = args.out or os.path.join(os.path.dirname(os.path.abspath(__file__)),
                                   "..", "..", "realistic-vault-%d.json" % n)
    out = os.path.abspath(out)
    payload = {"encrypted": False, "folders": folders, "items": items, "source": "gen_realistic_vault.py"}
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        json.dump(payload, f, ensure_ascii=False)

    size = os.path.getsize(out)
    print("已生成 %s" % out)
    print("  条目 %d（login %d / note %d / card %d / identity %d / custom %d）"
          % (len(items), n_login, n_note, n_card, n_ident, n_custom))
    print("  文件夹 %d（3 层嵌套）" % len(folders))
    print("  体积 %.1f KB" % (size / 1024.0))
    return 0


if __name__ == "__main__":
    sys.exit(main())
