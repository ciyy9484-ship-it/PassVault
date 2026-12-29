"""生成单个版本的 Release 正文：安装包下载链接 + RELEASE_NOTES.md 里该版本的那一节。

用法: python -I tools/release_body.py <tag> [RELEASE_NOTES.md]
Release 工作流用它生成正文；本地也可用它重新生成某个版本的 Release 正文。
正文只放本版说明：之前是把整份 RELEASE_NOTES.md 贴上去，所有版本的说明堆在一起，
要翻到最底下才看到安装包。找不到该版本的小节时正文只放安装包链接和一句提示，不阻止发布。

tag 以 `v` 开头（如 v1.17.9）是 APK 版本发布：正文顶部放 APK 与当前扩展 zip 的链接；
tag 以 `ext-v` 开头（如 ext-v0.1.3）是只发浏览器扩展：只放扩展 zip 链接，不放 APK。
"""
import json
import os
import pathlib
import sys

REPO = "ciyy9484-ship-it/PassVault"


def extension_zip():
    """浏览器扩展 zip 文件名（版本取自 browser-ext/src/manifest.json）；文件不存在返回 None"""
    manifest = pathlib.Path("browser-ext/src/manifest.json")
    if not manifest.is_file():
        return None
    try:
        version = json.loads(manifest.read_text(encoding="utf-8"))["version"]
    except Exception:
        return None
    return "PassVault-BrowserExt-v%s.zip" % version


def section(text, tag):
    """取「# PassVault <tag>」到下一个「# PassVault 」之间的内容（不含标题行）；找不到返回空串"""
    title = "# PassVault %s" % tag
    out, found = [], False
    for line in text.splitlines():
        if line.startswith("# PassVault "):
            if found:
                break
            found = line.strip() == title
            continue
        if found:
            out.append(line.rstrip())
    return "\n".join(out).strip()


def main():
    # 重定向到文件时 Windows 默认用本地编码，中文正文会乱码
    sys.stdout.reconfigure(encoding="utf-8")
    sys.stderr.reconfigure(encoding="utf-8")
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    tag = sys.argv[1]
    path = pathlib.Path(sys.argv[2] if len(sys.argv) > 2 else "RELEASE_NOTES.md")
    # utf-8-sig：文件开头若有 BOM 也不影响匹配第一行
    ext_only = tag.startswith("ext-v")
    if not ext_only:
        apk = "PassVault-%s.apk" % tag
        print("**安装包：** [%s](https://github.com/%s/releases/download/%s/%s)" % (apk, REPO, tag, apk))
    ext = extension_zip()
    if ext:
        if not ext_only:
            print()
        print("**浏览器扩展：** [%s](https://github.com/%s/releases/download/%s/%s)" % (ext, REPO, tag, ext))
    print()
    body = section(path.read_text(encoding="utf-8-sig"), tag)
    if body:
        print(body)
    else:
        print("本版没有单独的更新说明，完整记录见 [RELEASE_NOTES.md](https://github.com/%s/blob/%s/RELEASE_NOTES.md)。" % (REPO, tag))
        if os.environ.get("GITHUB_ACTIONS"):
            print("::warning::RELEASE_NOTES.md 里没有「# PassVault %s」这一节" % tag, file=sys.stderr)


if __name__ == "__main__":
    main()
