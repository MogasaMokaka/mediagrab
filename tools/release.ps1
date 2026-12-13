# Builds, signs and publishes a MediaGrab release.
#
#   powershell -ExecutionPolicy Bypass -File tools\release.ps1 -Version 0.3.1 -Notes "What changed"
#
# Add -NoPublish to only build and check the signed APK.
# The signing key is read from %USERPROFILE%\mediagrab-keys (or MEDIAGRAB_KEYS). It must never be committed.
param(
    [Parameter(Mandatory = $true)][ValidatePattern('^\d+\.\d+\.\d+$')][string]$Version,
    [Parameter(Mandatory = $true)][string]$Notes,
    [switch]$NoPublish
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
$repo = 'MogasaMokaka/mediagrab'
$tag = "v$Version"

function Invoke-Native([string]$Exe, [string[]]$Arguments) {
    & $Exe @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Exe failed with exit code $LASTEXITCODE" }
}

if (-not $env:JAVA_HOME) { $env:JAVA_HOME = [Environment]::GetEnvironmentVariable('JAVA_HOME', 'User') }
if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk" }
$keys = if ($env:MEDIAGRAB_KEYS) { $env:MEDIAGRAB_KEYS } else { "$env:USERPROFILE\mediagrab-keys" }
if (-not (Test-Path "$keys\keystore.properties")) { throw "No signing key in $keys" }
if (git status --porcelain) { throw 'Commit your changes first.' }
if ((git branch --show-current) -ne 'main') { throw 'Releases are made from the main branch.' }
if (git tag --list $tag) { throw "$tag already exists." }

# 1. Version numbers
$gradle = "$root\app\build.gradle.kts"
$text = [IO.File]::ReadAllText($gradle)
$current = [regex]::Match($text, 'versionName = "([^"]+)"').Groups[1].Value
if ($current -ne $Version) {
    $code = [int][regex]::Match($text, 'versionCode = (\d+)').Groups[1].Value + 1
    $text = $text -replace 'versionCode = \d+', "versionCode = $code" -replace 'versionName = "[^"]+"', "versionName = `"$Version`""
    [IO.File]::WriteAllText($gradle, $text)
}

# 2. Test and build
Invoke-Native "$root\gradlew.bat" @('test', 'lint', 'assembleRelease', '--console=plain', '-q')
$apk = "$root\app\build\outputs\apk\release\app-release.apk"
$signer = Get-ChildItem "$env:ANDROID_HOME\build-tools\*\apksigner.bat" | Sort-Object { [version]$_.Directory.Name } | Select-Object -Last 1
Invoke-Native $signer.FullName @('verify', '--min-sdk-version', '29', $apk)

$out = "$root\build\release"
New-Item -ItemType Directory -Force $out | Out-Null
$name = "MediaGrab-$Version.apk"
Copy-Item $apk "$out\$name" -Force
$hash = (Get-FileHash "$out\$name" -Algorithm SHA256).Hash.ToLower()
[IO.File]::WriteAllText("$out\$name.sha256", "$hash  $name`n")
[IO.File]::WriteAllText("$out\notes.md", "$Notes`n`nSource code of this version: https://github.com/$repo/tree/$tag`n")
"Built $name, SHA-256 $hash"
if ($NoPublish) { return }

# 3. Commit, tag and publish
if (git status --porcelain) {
    Invoke-Native git @('commit', '-q', '-am', "Release $Version")
}
Invoke-Native git @('tag', '-a', $tag, '-m', "MediaGrab $Version")
Invoke-Native git @('push', '-q', 'origin', 'main', $tag)
Invoke-Native gh @('release', 'create', $tag, "$out\$name", "$out\$name.sha256", '--repo', $repo, '--verify-tag',
    '--title', "MediaGrab $Version", '--notes-file', "$out\notes.md")
