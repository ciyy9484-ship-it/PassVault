<#
.SYNOPSIS
  更新 PassVault 浏览器扩展到最新版本（下载最新 Release 的扩展 zip 并覆盖固定目录）。
.DESCRIPTION
  未打包（加载已解压的扩展）浏览器不会自动升级。本脚本从 GitHub Release 找到最新的
  PassVault-BrowserExt-v*.zip，解压覆盖扩展目录（默认 %USERPROFILE%\PassVault-Extension）。
  扩展 manifest 里固定了公钥（key），扩展 ID 不变，WebDAV 配置与本地缓存会保留；
  覆盖后在 edge://extensions（或 chrome://extensions）点「重新加载」即可。
.PARAMETER Dir
  扩展目录，默认 %USERPROFILE%\PassVault-Extension
.PARAMETER Zip
  使用本地 zip 离线更新（不传则从 GitHub Release 下载最新版）
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File tools\update-browser-ext.ps1
.EXAMPLE
  powershell -ExecutionPolicy Bypass -File tools\update-browser-ext.ps1 -Dir "C:\Users\me\PassVault-Extension"
#>
param(
  [string]$Dir = (Join-Path $env:USERPROFILE 'PassVault-Extension'),
  [string]$Zip = ''
)

$ErrorActionPreference = 'Stop'
try { [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12 } catch {}
$repo = 'ciyy9484-ship-it/PassVault'
$headers = @{ 'User-Agent' = 'PassVault-Updater'; 'Accept' = 'application/vnd.github+json' }
$tmp = Join-Path ([IO.Path]::GetTempPath()) ('passvault-ext-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tmp -Force | Out-Null

try {
  if (-not $Zip) {
    Write-Host '查询最新版本...'
    $releases = Invoke-RestMethod -Uri "https://api.github.com/repos/$repo/releases?per_page=10" -Headers $headers
    $best = $null
    foreach ($rel in @($releases)) {
      if ($null -eq $rel -or $rel.draft) { continue }
      foreach ($asset in @($rel.assets)) {
        if ($null -eq $asset) { continue }
        if ($asset.name -match '^PassVault-BrowserExt-v(\d+\.\d+\.\d+)\.zip$') {
          $ver = [version]$Matches[1]
          if ($null -eq $best -or $ver -gt $best.ver) {
            $best = [pscustomobject]@{ ver = $ver; name = $asset.name; url = $asset.browser_download_url }
          }
        }
      }
    }
    if ($null -eq $best) { throw '没有在 GitHub Release 里找到 PassVault-BrowserExt-v*.zip' }
    $Zip = Join-Path $tmp $best.name
    Write-Host ("下载 " + $best.name + " ...")
    Invoke-WebRequest -Uri $best.url -OutFile $Zip -Headers $headers -UseBasicParsing
  }

  if (-not (Test-Path -LiteralPath $Zip)) { throw "找不到 zip：$Zip" }
  $unzip = Join-Path $tmp 'unzip'
  Expand-Archive -LiteralPath $Zip -DestinationPath $unzip -Force
  $newManifest = Join-Path $unzip 'manifest.json'
  if (-not (Test-Path -LiteralPath $newManifest)) { throw 'zip 里没有 manifest.json，不是有效的扩展包' }
  $newVersion = (Get-Content -LiteralPath $newManifest -Raw -Encoding UTF8 | ConvertFrom-Json).version

  if (Test-Path -LiteralPath $Dir) {
    $oldManifest = Join-Path $Dir 'manifest.json'
    if (Test-Path -LiteralPath $oldManifest) {
      try {
        $oldVersion = (Get-Content -LiteralPath $oldManifest -Raw -Encoding UTF8 | ConvertFrom-Json).version
        Write-Host ("当前扩展目录版本：v" + $oldVersion)
      } catch {}
    }
    Get-ChildItem -LiteralPath $Dir -Force | Remove-Item -Recurse -Force
  } else {
    New-Item -ItemType Directory -Path $Dir -Force | Out-Null
  }
  Copy-Item -Path (Join-Path $unzip '*') -Destination $Dir -Recurse -Force

  Write-Host ("已更新到 v" + $newVersion + " → " + $Dir)
  Write-Host '下一步：打开 edge://extensions（或 chrome://extensions），找到 PassVault 点「重新加载」。'
  Write-Host '扩展 ID 固定不变，WebDAV 配置与本地缓存会保留；重新加载后可能需要再输一次主密码解锁。'
} finally {
  Remove-Item -LiteralPath $tmp -Recurse -Force -ErrorAction SilentlyContinue
}
