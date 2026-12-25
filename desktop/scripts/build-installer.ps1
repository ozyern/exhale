# Builds Exhale-Setup-<version>.exe: Exhale's own installer (desktop/installer/ExhaleSetup.cs) with the
# app image packed inside it. Needs nothing beyond Windows itself — the C# compiler and WPF ship with
# .NET Framework 4.8 — plus the JBR SDK the Gradle packaging uses (see desktop/build.gradle.kts).
#
#   powershell -ExecutionPolicy Bypass -File desktop\scripts\build-installer.ps1
#   ... -SkipApp    reuse the app image already in desktop\build\compose\binaries\main\app

param([switch]$SkipApp)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path "$PSScriptRoot\..\..").Path
$desktop = Join-Path $root 'desktop'
$out = Join-Path $desktop 'build\installer'
# The desktop build takes its version from the repo's version.properties (desktop/app/build.gradle.kts).
$props = Get-Content "$root\version.properties" | ConvertFrom-StringData
$version = "$($props.VERSION_MAJOR).$($props.VERSION_MINOR).$($props.VERSION_PATCH)"
New-Item -ItemType Directory -Force $out | Out-Null

# Code signing, when there's something to sign with. Without it every build is unsigned: SmartScreen
# warns, and Windows 11's Smart App Control refuses to run it at all.
#   $env:EXHALE_SIGN_PFX       a .pfx file (and $env:EXHALE_SIGN_PASSWORD, if it has one), signed with signtool
#   otherwise                  a code-signing certificate in the current user's store whose subject matches
#                              $env:EXHALE_SIGN_SUBJECT (default "CN=ozyern"), signed with PowerShell
# A self-signed certificate only helps the PC that trusts it: see desktop\scripts\trust-signing-cert.ps1.
function Get-SigningCert {
    $subject = if ($env:EXHALE_SIGN_SUBJECT) { $env:EXHALE_SIGN_SUBJECT } else { 'CN=ozyern' }
    Get-ChildItem Cert:\CurrentUser\My -CodeSigningCert -ErrorAction SilentlyContinue |
        Where-Object { $_.Subject -eq $subject -and $_.HasPrivateKey -and $_.NotAfter -gt (Get-Date) } |
        Sort-Object NotAfter -Descending | Select-Object -First 1
}

function Invoke-Sign {
    param([string[]]$Paths)
    $pfx = $env:EXHALE_SIGN_PFX
    if ($pfx) {
        if (-not (Test-Path $pfx)) { Write-Host "EXHALE_SIGN_PFX is set but $pfx isn't there; leaving the build unsigned."; return }
        $tool = Get-ChildItem "${env:ProgramFiles(x86)}\Windows Kits\10\bin\*\x64\signtool.exe" -ErrorAction SilentlyContinue |
            Sort-Object FullName -Descending | Select-Object -First 1
        if (-not $tool) { Write-Host "No signtool.exe (install the Windows SDK); leaving the build unsigned."; return }
        foreach ($path in $Paths) {
            $signArgs = @('sign', '/fd', 'SHA256', '/f', $pfx)
            if ($env:EXHALE_SIGN_PASSWORD) { $signArgs += @('/p', $env:EXHALE_SIGN_PASSWORD) }
            # A timestamp keeps the signature valid after the certificate itself expires.
            $signArgs += @('/tr', 'http://timestamp.digicert.com', '/td', 'SHA256', $path)
            & $tool.FullName @signArgs
            if ($LASTEXITCODE -ne 0) { throw "Signing failed for $path" }
        }
        return
    }
    $cert = Get-SigningCert
    if (-not $cert) { Write-Host "No signing certificate; leaving the build unsigned."; return }
    foreach ($path in $Paths) {
        # jpackage leaves its launcher read-only.
        Set-ItemProperty -LiteralPath $path -Name IsReadOnly -Value $false
        $result = Set-AuthenticodeSignature -FilePath $path -Certificate $cert -HashAlgorithm SHA256 -TimestampServer 'http://timestamp.digicert.com' -ErrorAction SilentlyContinue
        # No network for the timestamp is no reason to ship unsigned.
        if (-not $result -or -not $result.SignerCertificate) {
            $result = Set-AuthenticodeSignature -FilePath $path -Certificate $cert -HashAlgorithm SHA256
        }
        if (-not $result.SignerCertificate) { throw "Signing failed for $path : $($result.StatusMessage)" }
    }
}

# Every native file the app loads. Smart App Control judges each executable and library, not just the
# installer, so one unsigned runtime DLL is enough to stop the app starting.
function Invoke-SignTree {
    param([string]$Root)
    $todo = Get-ChildItem $Root -Recurse -File | Where-Object { $_.Extension -in '.exe', '.dll' } |
        Where-Object { (Get-AuthenticodeSignature $_.FullName).Status -eq 'NotSigned' } | ForEach-Object FullName
    if ($todo) {
        Write-Host ("Signing {0} native files..." -f @($todo).Count)
        Invoke-Sign @($todo)
    }
}

if (-not $SkipApp) {
    if (-not $env:JAVA_HOME) { $env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr' }
    # The desktop app is its own Gradle build under desktop/, run with the repo's wrapper.
    & "$root\gradlew.bat" -p $desktop :app:createDistributable --console=plain
    if ($LASTEXITCODE -ne 0) { throw "createDistributable failed" }
}
$image = Join-Path $desktop 'app\build\compose\binaries\main\app\Exhale'
if (-not (Test-Path "$image\Exhale.exe")) { throw "No app image at $image" }
# Recorded afresh below, for exactly these jars.
Remove-Item "$image\app\exhale.jsa", "$image\app\resources\shaders.bin" -Force -ErrorAction SilentlyContinue

# jpackage strips java.exe from the runtime, so the launcher of the JDK it was linked from is borrowed for
# the two recordings below and taken out again.
function Copy-Launcher {
    param([string]$Runtime)
    # A jlinked runtime's release file keeps only JAVA_VERSION; the packaging JDK is tried first.
    $wanted = (Get-Content "$Runtime\release" | Where-Object { $_ -like 'JAVA_VERSION=*' }) -replace '^JAVA_VERSION=', ''
    $candidates = @($env:EXHALE_PACKAGE_JDK, "$env:USERPROFILE\.jdks\jbrsdk-21.0.13.1", $env:JAVA_HOME, 'C:\Program Files\Android\Android Studio\jbr') | Where-Object { $_ }
    $jdk = $candidates | Where-Object {
        (Test-Path "$_\bin\java.exe") -and (Test-Path "$_\release") -and
        (((Get-Content "$_\release" | Where-Object { $_ -like 'JAVA_VERSION=*' }) -replace '^JAVA_VERSION=', '') -eq $wanted)
    } | Select-Object -First 1
    if (-not $jdk) { Write-Host "No JDK matching the runtime ($wanted) to record its class archives; start-up stays uncached."; return $null }
    $launcher = Join-Path $Runtime 'bin\java.exe'
    Copy-Item "$jdk\bin\java.exe" $launcher -Force
    return $launcher
}

# The runtime's base class-data archive (bin\server\classes.jsa). jlink leaves it out, and the app's own
# archive below can only be recorded on top of it.
function Add-BaseClassArchive {
    param([string]$Runtime)
    $archive = Join-Path $Runtime 'bin\server\classes.jsa'
    if (Test-Path $archive) { return }
    $launcher = Copy-Launcher $Runtime
    if (-not $launcher) { return }
    try {
        & $launcher -Xshare:dump -XX:SharedArchiveFile="$archive" | Out-Null
    } finally {
        Remove-Item $launcher -Force -ErrorAction SilentlyContinue
    }
    if (-not (Test-Path $archive)) { throw "The base class-data archive wasn't written" }
    Write-Host ("Base class-data archive: {0:N1} MB" -f ((Get-Item $archive).Length / 1MB))
}
Add-BaseClassArchive (Join-Path $image 'runtime')

# The app's own classes, already loaded and checked (app\exhale.jsa), and its compiled shaders
# (app\resources\shaders.bin): together more than a second of every launch. Both come from one run of the
# app on a profile of its own, driving itself through everything that opens, at both sizes of the window
# (ui/Bench.kt, "record"); a shader left out of it freezes the first popup or maximise on every PC for as long
# as it takes to compile. The same run is made for each of Windows' usual display scales, whose blurs differ:
# all of them at once, each on a profile of its own, with their windows out of sight. Recorded here and shipped, not by the first launch on each PC
# (-XX:+AutoCreateSharedArchive), which took that launch from 2 s to 14 s after every update.

# One file of shaders out of several, each shader once. An entry is its key (16 bytes), its length
# (4, high byte first) and itself: see ShaderCache.kt.
function Merge-Shaders {
    param([string[]]$From, [string]$To)
    $seen = New-Object 'System.Collections.Generic.HashSet[string]'
    $merged = New-Object IO.MemoryStream
    foreach ($file in $From) {
        $bytes = [IO.File]::ReadAllBytes($file)
        $at = 0
        while ($at + 20 -le $bytes.Length) {
            $size = ([int]$bytes[$at + 16] -shl 24) -bor ([int]$bytes[$at + 17] -shl 16) -bor ([int]$bytes[$at + 18] -shl 8) -bor [int]$bytes[$at + 19]
            if ($size -le 32 -or $at + 20 + $size -gt $bytes.Length) { break }
            if ($seen.Add([BitConverter]::ToString($bytes, $at, 16))) { $merged.Write($bytes, $at, 20 + $size) }
            $at += 20 + $size
        }
        Write-Host ("  {0}: {1:N0} KB, {2} shaders so far" -f (Split-Path (Split-Path (Split-Path (Split-Path $file))) -Leaf), ($bytes.Length / 1KB), $seen.Count)
    }
    if ($seen.Count) { [IO.File]::WriteAllBytes($To, $merged.ToArray()) }
}

function Add-AppClassArchive {
    param([string]$Image)
    $app = Join-Path $Image 'app'
    $archive = Join-Path $app 'exhale.jsa'
    $cfg = Join-Path $app 'Exhale.cfg'
    $launcher = Copy-Launcher (Join-Path $Image 'runtime')
    if (-not $launcher) { return }
    $profileDir = Join-Path $out 'recording'
    Remove-Item $profileDir -Recurse -Force -ErrorAction SilentlyContinue
    # Past setup and onboarding, so it opens on Home as it does for everyone after their first launch.
    $utf8 = New-Object Text.UTF8Encoding $false
    $settled = "setup_completed=true`nonboarding_completed=true`nvolume=0`n"

    $lines = Get-Content $cfg
    function Read-Cfg([string]$Key) { $lines | Where-Object { $_.StartsWith("$Key=") } | ForEach-Object { $_.Substring($Key.Length + 1).Replace('$APPDIR', $app) } }
    function Quote([string]$Text) { '"' + $Text.Replace('\', '\\') + '"' }
    $arguments = @(Read-Cfg 'java-options' | Where-Object { $_ -notlike '*SharedArchiveFile*' } | ForEach-Object { Quote $_ })
    $arguments += "-XX:ArchiveClassesAtExit=$(Quote $archive)", '-cp', (Quote ((Read-Cfg 'app.classpath') -join ';')), (Read-Cfg 'app.mainclass')

    $names = 'APPDATA', 'LOCALAPPDATA', 'EXHALE_BENCH', 'EXHALE_BENCH_MODE', 'EXHALE_BENCH_OUT', 'EXHALE_AT'
    $kept = @{}
    foreach ($name in $names) { $kept[$name] = [Environment]::GetEnvironmentVariable($name) }
    $runs = @()
    try {
        Write-Host "Recording the app's class archive and shaders (several minutes, out of sight)..."
        # The first run records the classes, at this PC's own scale; the rest only add shaders.
        foreach ($scale in 'own', '1', '1.25', '1.5') {
            $place = Join-Path $profileDir $scale
            New-Item -ItemType Directory -Force "$place\roaming\Exhale", "$place\local" | Out-Null
            [IO.File]::WriteAllText("$place\roaming\Exhale\settings.properties", $settled, $utf8)
            $these = if ($scale -eq 'own') { $arguments } else { @("-Dsun.java2d.uiScale=$scale") + @($arguments | Where-Object { $_ -notlike '*ArchiveClassesAtExit*' }) }
            [IO.File]::WriteAllLines("$place\arguments.txt", [string[]]$these, $utf8)
            $env:APPDATA = "$place\roaming"; $env:LOCALAPPDATA = "$place\local"
            $env:EXHALE_BENCH = '1'; $env:EXHALE_BENCH_MODE = 'record'; $env:EXHALE_BENCH_OUT = "$place\frames.txt"
            if (-not $kept['EXHALE_AT']) { $env:EXHALE_AT = '-6000,100' }
            $runs += Start-Process $launcher "`"@$place\arguments.txt`"" -PassThru -NoNewWindow -RedirectStandardOutput "$place\out.log" -RedirectStandardError "$place\err.log"
        }
        $until = (Get-Date).AddMinutes(10)
        foreach ($run in $runs) {
            $left = [Math]::Max(1, [int]($until - (Get-Date)).TotalMilliseconds)
            if (-not $run.WaitForExit($left)) { $run.Kill(); $run.WaitForExit() }
        }
    } finally {
        foreach ($run in $runs) { if (-not $run.HasExited) { $run.Kill(); $run.WaitForExit() } }
        foreach ($name in $names) { [Environment]::SetEnvironmentVariable($name, $kept[$name]) }
        Remove-Item $launcher -Force -ErrorAction SilentlyContinue
    }
    Merge-Shaders @(Get-ChildItem "$profileDir\*\local\Exhale\shaders.bin" | ForEach-Object FullName) "$app\resources\shaders.bin"
    if (-not (Test-Path $archive)) { throw "The app's class archive wasn't written; see $profileDir\err.log" }
    Set-ItemProperty -LiteralPath $archive -Name IsReadOnly -Value $false
    # Named in the launcher's options only now that it's there. One that doesn't fit is ignored.
    Set-ItemProperty -LiteralPath $cfg -Name IsReadOnly -Value $false
    if (-not ($lines -match 'SharedArchiveFile')) {
        $lines = $lines | ForEach-Object { $_; if ($_ -eq '[JavaOptions]') { 'java-options=-XX:SharedArchiveFile=$APPDIR\exhale.jsa' } }
        [IO.File]::WriteAllLines($cfg, [string[]]$lines, $utf8)
    }
    Write-Host ("App class archive: {0:N1} MB, shaders: {1:N0} KB" -f ((Get-Item $archive).Length / 1MB), ((Get-Item "$app\resources\shaders.bin" -ErrorAction SilentlyContinue).Length / 1KB))
}
Add-AppClassArchive $image

# The finished image opened once as it will be on someone's PC: its own launcher, class archive and all, on a
# profile of its own and out of sight. The recordings above run without the archive, so only this shows
# a fault the two make together. Nothing is packed unless the window opens and stays open.
function Test-Launch {
    param([string]$Image)
    $place = Join-Path $out 'launch-check'
    Remove-Item $place -Recurse -Force -ErrorAction SilentlyContinue
    New-Item -ItemType Directory -Force "$place\roaming\Exhale", "$place\local" | Out-Null
    [IO.File]::WriteAllText("$place\roaming\Exhale\settings.properties", "setup_completed=true`nonboarding_completed=true`nvolume=0`n", (New-Object Text.UTF8Encoding $false))
    $exe = Join-Path $Image 'Exhale.exe'
    $names = 'APPDATA', 'LOCALAPPDATA', 'EXHALE_AT'
    $kept = @{}
    foreach ($name in $names) { $kept[$name] = [Environment]::GetEnvironmentVariable($name) }
    try {
        $env:APPDATA = "$place\roaming"; $env:LOCALAPPDATA = "$place\local"
        if (-not $kept['EXHALE_AT']) { $env:EXHALE_AT = '-6000,100' }
        $run = Start-Process $exe -PassThru
    } finally {
        foreach ($name in $names) { [Environment]::SetEnvironmentVariable($name, $kept[$name]) }
    }
    try {
        $until = (Get-Date).AddSeconds(90)
        $opened = $null
        while ((Get-Date) -lt $until) {
            Start-Sleep -Milliseconds 500
            $crash = Get-ChildItem "$place\roaming\Exhale\crashes" -File -ErrorAction SilentlyContinue | Select-Object -First 1
            if ($crash) { throw ("The packaged app crashed on launch:`n" + ((Get-Content $crash.FullName -TotalCount 20) -join "`n")) }
            $window = Get-Process Exhale -ErrorAction SilentlyContinue | Where-Object { $_.Path -eq $exe -and $_.MainWindowTitle }
            if ($opened -and -not $window) { throw "The packaged app's window opened and closed again" }
            if ($window -and -not $opened) { $opened = Get-Date }
            if ($opened -and ((Get-Date) - $opened).TotalSeconds -ge 20) { Write-Host "The packaged app opens and stays open."; return }
        }
        throw "The packaged app didn't open a window in 90 seconds"
    } finally {
        Get-Process Exhale -ErrorAction SilentlyContinue | Where-Object { $_.Path -eq $exe } | Stop-Process -Force -ErrorAction SilentlyContinue
    }
}
Test-Launch $image

# Signed before they go into the payload, so the installed app is signed too.
Invoke-SignTree $image

Write-Host "Packing the app image..."
$zip = Join-Path $out 'payload.zip'
Remove-Item $zip -ErrorAction SilentlyContinue
Add-Type -AssemblyName System.IO.Compression.FileSystem
[IO.Compression.ZipFile]::CreateFromDirectory($image, $zip, [IO.Compression.CompressionLevel]::Optimal, $false)

# The welcome page lists what's inside: read the same way it reads an installed copy.
$runtimeVersion = ((Get-Content "$image\runtime\release" | Where-Object { $_ -like 'JAVA_VERSION=*' }) -replace '^JAVA_VERSION=', '').Trim('"')
$mpvDll = Get-ChildItem $image -Recurse -Filter 'libmpv-2.dll' | Select-Object -First 1
if (-not $mpvDll) { throw "libmpv-2.dll isn't in the app image (desktop\resources\windows)" }
$mpvVersion = [regex]::Match([string]$mpvDll.VersionInfo.FileVersion, '\d+\.\d+(\.\d+)?').Value
Set-Content -Encoding UTF8 "$out\Version.cs" ("namespace ExhaleSetup { static partial class Product { " +
    "public const string Version = `"$version`"; public const string RuntimeVersion = `"$runtimeVersion`"; " +
    "public const string MpvVersion = `"$mpvVersion`"; } }")

$fw = "$env:WINDIR\Microsoft.NET\Framework64\v4.0.30319"
$csc = "$fw\csc.exe"
$refs = @(
    "$fw\WPF\PresentationFramework.dll", "$fw\WPF\PresentationCore.dll", "$fw\WPF\WindowsBase.dll",
    "$fw\System.Xaml.dll", "$fw\System.IO.Compression.dll", "$fw\System.IO.Compression.FileSystem.dll",
    "$fw\System.Windows.Forms.dll", "$fw\Microsoft.CSharp.dll", "$fw\System.Core.dll"
) | ForEach-Object { "/r:$_" }
$common = @(
    '/nologo', '/target:winexe', '/optimize+', '/platform:anycpu', '/utf8output',
    "/win32icon:$desktop\icons\exhale.ico",
    "/win32manifest:$desktop\installer\app.manifest",
    "/resource:$desktop\app\src\main\resources\exhale.png,exhale.png",
    "/resource:$desktop\installer\fruitcake_room.jpg,fruitcake_room.jpg",
    "/resource:$desktop\app\src\main\resources\font\linotte.ttf,linotte.ttf"
)
$sources = @("$desktop\installer\ExhaleSetup.cs", "$out\Version.cs")

Write-Host "Compiling the uninstaller..."
$uninstaller = Join-Path $out 'Uninstall Exhale.exe'
& $csc @common @refs '/define:UNINSTALLER' "/out:$uninstaller" @sources
if ($LASTEXITCODE -ne 0) { throw "Uninstaller didn't compile" }
Invoke-Sign @($uninstaller)

Write-Host "Compiling setup..."
$setup = Join-Path $out "Exhale-Setup-$version.exe"
& $csc @common @refs "/resource:$uninstaller,uninstaller.exe" "/resource:$zip,payload.zip" "/out:$setup" @sources
if ($LASTEXITCODE -ne 0) { throw "Setup didn't compile" }
Invoke-Sign @($setup)

Write-Host ("Built {0} ({1:N0} MB)" -f $setup, ((Get-Item $setup).Length / 1MB))
