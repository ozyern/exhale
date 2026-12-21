# Fetches libmpv-2.dll (shinchiro/mpv-winbuild-cmake) into desktop/resources/windows.
# The DLL is ~120 MB, so it is gitignored rather than committed.
#
#   powershell -ExecutionPolicy Bypass -File desktop/scripts/fetch-libmpv.ps1

param(
    [string]$Release = "",
    [string]$Build = ""
)

$ErrorActionPreference = "Stop"

$dest = Join-Path $PSScriptRoot "..\resources\windows"
$tmp = Join-Path ([IO.Path]::GetTempPath()) "exhale-libmpv"
New-Item -ItemType Directory -Force $dest, $tmp | Out-Null

if ($Release -and $Build) {
    $url = "https://github.com/shinchiro/mpv-winbuild-cmake/releases/download/$Release/$Build.7z"
    $archiveName = "$Build.7z"
} else {
    $headers = @{ "User-Agent" = "exhale-build" }
    if ($env:GITHUB_TOKEN) { $headers["Authorization"] = "Bearer $($env:GITHUB_TOKEN)" }
    $latest = Invoke-RestMethod -Uri "https://api.github.com/repos/shinchiro/mpv-winbuild-cmake/releases/latest" -Headers $headers
    $asset = $latest.assets | Where-Object { $_.name -like "mpv-dev-x86_64-*.7z" -and $_.name -notlike "*-v3-*" } | Select-Object -First 1
    if (-not $asset) { throw "Could not find mpv-dev-x86_64-*.7z in shinchiro/mpv-winbuild-cmake latest release ($($latest.tag_name))" }
    $url = $asset.browser_download_url
    $archiveName = $asset.name
    Write-Host "Resolved latest libmpv: $($latest.tag_name) -> $archiveName"
}

$archive = Join-Path $tmp $archiveName
Invoke-WebRequest -Uri $url -OutFile $archive

# Windows' bundled bsdtar reads 7z, so no 7-Zip install is needed.
& "$env:SystemRoot\System32\tar.exe" -xf $archive -C $tmp libmpv-2.dll
if ($LASTEXITCODE -ne 0) { throw "tar failed extracting libmpv-2.dll from $archive" }
Copy-Item (Join-Path $tmp "libmpv-2.dll") $dest -Force

Write-Host "libmpv-2.dll -> $((Resolve-Path $dest).Path)"
