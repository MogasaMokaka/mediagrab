# Builds quickjs-ng (MIT) as an arm64 Android executable for yt-dlp's YouTube support.
# Output: app/src/main/jniLibs/arm64-v8a/libqjs.so plus its SHA-256 in tools/libqjs.sha256.
# It is a normal program. The lib*.so name is needed so that Android unpacks it to a folder it may run from.
#
# Needs: git, and from sdkmanager the NDK and CMake versions below.
# Usage: powershell -ExecutionPolicy Bypass -File tools\build-qjs.ps1
$ErrorActionPreference = 'Stop'

$Tag = 'v0.18.0'
$Commit = 'd7215b0ad3fc2c562e8317fd9bca058fd4863804'
$NdkVersion = '30.0.16248370'
$CmakeVersion = '4.1.2'
$MinSdk = 29

$root = Split-Path -Parent $PSScriptRoot
$sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
$ndk = "$sdk\ndk\$NdkVersion"
$cmakeBin = "$sdk\cmake\$CmakeVersion\bin"
foreach ($p in $ndk, $cmakeBin) { if (-not (Test-Path $p)) { throw "Missing $p" } }

function Invoke-Native([string]$Exe, [string[]]$Arguments) {
    & $Exe @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Exe failed with exit code $LASTEXITCODE" }
}

$work = Join-Path ([IO.Path]::GetTempPath()) "mediagrab-qjs-$Tag"
if (Test-Path $work) { Remove-Item -Recurse -Force $work }
$src = "$work\src"
$build = "$work\build"
Invoke-Native git @('-c', 'advice.detachedHead=false', 'clone', '--quiet', '--depth', '1', '--branch', $Tag,
    'https://github.com/quickjs-ng/quickjs.git', $src)
$actual = (git -C $src rev-parse HEAD).Trim()
if ($actual -ne $Commit) { throw "Tag $Tag is $actual, expected $Commit" }

# The prefix map keeps local folder names out of the binary.
$map = "-ffile-prefix-map=$($src -replace '\\', '/')=quickjs"
Invoke-Native "$cmakeBin\cmake.exe" @('-S', $src, '-B', $build, '-G', 'Ninja',
    "-DCMAKE_MAKE_PROGRAM=$cmakeBin\ninja.exe",
    "-DCMAKE_TOOLCHAIN_FILE=$ndk\build\cmake\android.toolchain.cmake",
    '-DANDROID_ABI=arm64-v8a', "-DANDROID_PLATFORM=android-$MinSdk",
    '-DCMAKE_BUILD_TYPE=Release', "-DCMAKE_C_FLAGS=$map")
Invoke-Native "$cmakeBin\cmake.exe" @('--build', $build, '--target', 'qjs_exe')

$outDir = "$root\app\src\main\jniLibs\arm64-v8a"
New-Item -ItemType Directory -Force $outDir | Out-Null
$out = "$outDir\libqjs.so"
Invoke-Native "$ndk\toolchains\llvm\prebuilt\windows-x86_64\bin\llvm-strip.exe" @('--strip-all', '-o', $out, "$build\qjs")
$hash = (Get-FileHash $out -Algorithm SHA256).Hash.ToLower()
[IO.File]::WriteAllText("$PSScriptRoot\libqjs.sha256", "$hash  libqjs.so`n")
Remove-Item -Recurse -Force $work
"Built quickjs-ng $Tag for arm64-v8a: $((Get-Item $out).Length) bytes, SHA-256 $hash"
