param(
    [string]$Version = "0.1.0",

    [int]$VersionCode = 0,

    [ValidateSet("x64", "arm64")]
    [string]$TargetArch = "",

    [string]$UpdateUrl = "",

    [Alias("IncludeMsi")]
    [switch]$IncludeExe,

    [switch]$IncludeAndroidTv,

    [switch]$AndroidTvOnly,

    [string]$InnoSetupPath = "",

    [switch]$SkipTests
)

$ErrorActionPreference = "Stop"
$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path

$BuildDesktop = -not $AndroidTvOnly
$BuildAndroidTv = $IncludeAndroidTv -or $AndroidTvOnly

$HostArch = if ($env:PROCESSOR_ARCHITECTURE -match "ARM64") { "arm64" } else { "x64" }
if ([string]::IsNullOrWhiteSpace($TargetArch)) {
    $TargetArch = $HostArch
}

function Get-PeMachineHex {
    param([string]$FilePath)
    $fs = [System.IO.File]::OpenRead($FilePath)
    try {
        $br = New-Object System.IO.BinaryReader($fs)
        $fs.Seek(0x3C, [System.IO.SeekOrigin]::Begin) | Out-Null
        $peOffset = $br.ReadInt32()
        $fs.Seek($peOffset + 4, [System.IO.SeekOrigin]::Begin) | Out-Null
        $machine = $br.ReadUInt16()
        return ("0x{0:X4}" -f $machine)
    } finally {
        $fs.Dispose()
    }
}

function Resolve-InnoSetupCompiler {
    param([string]$ExplicitPath)

    if (-not [string]::IsNullOrWhiteSpace($ExplicitPath)) {
        if (Test-Path $ExplicitPath) {
            return (Resolve-Path $ExplicitPath).Path
        }
        throw "Specified Inno Setup compiler not found: $ExplicitPath"
    }

    $cmd = Get-Command iscc.exe -ErrorAction SilentlyContinue
    if ($cmd) {
        return $cmd.Source
    }

    $candidates = @(
        (Join-Path ${env:ProgramFiles(x86)} "Inno Setup 6\ISCC.exe"),
        (Join-Path $env:ProgramFiles "Inno Setup 6\ISCC.exe"),
        (Join-Path $env:LOCALAPPDATA "Programs\Inno Setup 6\ISCC.exe")
    )
    foreach ($candidate in $candidates) {
        if (-not [string]::IsNullOrWhiteSpace($candidate) -and (Test-Path $candidate)) {
            return $candidate
        }
    }

    throw @"
Inno Setup 6 compiler (ISCC.exe) not found.
Install it with:
  winget install JRSoftware.InnoSetup
or pass -InnoSetupPath "C:\Path\To\ISCC.exe".
"@
}

function Write-Sha256Sums {
    param(
        [string]$OutDir,
        [string[]]$Files
    )
    $ChecksumLines = foreach ($f in $Files) {
        $h = (Get-FileHash -Path $f -Algorithm SHA256).Hash.ToLowerInvariant()
        "$h  $(Split-Path $f -Leaf)"
    }
    # LF line endings so SHA256SUMS.txt works with `sha256sum -c` on Linux/macOS as well as Windows
    [System.IO.File]::WriteAllText(
        (Join-Path $OutDir "SHA256SUMS.txt"),
        (($ChecksumLines -join "`n") + "`n"),
        [System.Text.Encoding]::ASCII
    )
    return $ChecksumLines
}

$Subdir = "win-$TargetArch"
$NativeDll = Join-Path $RepoRoot "native-libs\$Subdir\libmpv-2.dll"
$IsccExe = $null

if ($BuildDesktop) {
    if (-not (Test-Path $NativeDll)) {
        Write-Warning "native-libs\$Subdir\libmpv-2.dll not found! The packaged build will run in stub mode until the DLL is placed there."
    } else {
        $sizeMb = [Math]::Round((Get-Item $NativeDll).Length / 1MB, 1)
        Write-Host "[Aurefin Release] Found $Subdir/libmpv-2.dll (${sizeMb} MB)" -ForegroundColor Green
    }

    if ($IncludeExe) {
        if ($TargetArch -ne $HostArch) {
            throw @"
Cannot build a native Windows $TargetArch EXE installer on a $HostArch host.
Compose Desktop's createReleaseDistributable (jpackage) always bundles the host JDK runtime ($HostArch).
To build Aurefin-$Version-win-$TargetArch.exe, run this script on a Windows $TargetArch machine (with an $TargetArch JDK 25).
You can still build the arch-independent portable ZIP here by omitting -IncludeExe.
"@
        }
        $IsccExe = Resolve-InnoSetupCompiler -ExplicitPath $InnoSetupPath
        Write-Host "[Aurefin Release] Using Inno Setup compiler: $IsccExe" -ForegroundColor Green
    }
}

$GradleArgs = @(
    "--console=plain",
    "-PaurefinVersion=$Version",
    "-PaurefinTargetArch=$TargetArch"
)
if ($VersionCode -gt 0) {
    $GradleArgs += "-PaurefinVersionCode=$VersionCode"
}
if (-not [string]::IsNullOrWhiteSpace($UpdateUrl)) {
    $GradleArgs += "-PaurefinUpdateUrl=$UpdateUrl"
}

Push-Location $RepoRoot
try {
    $TotalSteps = 0
    if (-not $SkipTests) { $TotalSteps++ }
    if ($BuildDesktop) {
        $TotalSteps += if ($IncludeExe) { 3 } else { 2 }
    }
    if ($BuildAndroidTv) {
        $TotalSteps += 2
    }
    $Step = 1

    if (-not $SkipTests) {
        if ($AndroidTvOnly) {
            Write-Host "[$Step/$TotalSteps] Running Android TV core unit tests..." -ForegroundColor Cyan
            & .\gradlew.bat --no-daemon --no-parallel :core:image:desktopTest @GradleArgs
        } else {
            Write-Host "[$Step/$TotalSteps] Running test suite..." -ForegroundColor Cyan
            & .\gradlew.bat test allTests @GradleArgs
        }
        if ($LASTEXITCODE -ne 0) { throw "Tests failed with exit code $LASTEXITCODE" }
        $Step++
    }

    if ($BuildDesktop) {
        $Tasks = @(":app-desktop:packagePortableZip")
        if ($IncludeExe) {
            # Clear staged app-resources and previous app-image so switching -PaurefinTargetArch never
            # hits a stale UP-TO-DATE cache or carries over another architecture's DLL.
            $JpackageResDir = Join-Path $RepoRoot "app-desktop\build\jpackage-resources"
            $AppImageDir = Join-Path $RepoRoot "app-desktop\build\compose\binaries\main-release\app\Aurefin"
            if (Test-Path $JpackageResDir) { Remove-Item -Path $JpackageResDir -Recurse -Force }
            if (Test-Path $AppImageDir) { Remove-Item -Path $AppImageDir -Recurse -Force }
            $Tasks += ":app-desktop:createReleaseDistributable"
        }

        Write-Host "[$Step/$TotalSteps] Building $($Tasks -join ', ') for $Subdir (v$Version)..." -ForegroundColor Cyan
        & .\gradlew.bat @Tasks @GradleArgs
        if ($LASTEXITCODE -ne 0) { throw "Gradle packaging failed with exit code $LASTEXITCODE" }
        $Step++

        $OutDir = Join-Path $RepoRoot "build\release\$Version\$Subdir"
        if (Test-Path $OutDir) {
            Get-ChildItem -Path $OutDir -File | Remove-Item -Force
        }
        New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

        $Collected = @()
        $ZipPath = Join-Path $RepoRoot "app-desktop\build\distributions\Aurefin-$Version-$Subdir-portable.zip"
        if (Test-Path $ZipPath) {
            $ZipDest = Join-Path $OutDir (Split-Path $ZipPath -Leaf)
            Copy-Item $ZipPath $ZipDest -Force
            $Collected += $ZipDest
        }

        if ($IncludeExe) {
            $AppImageDir = Join-Path $RepoRoot "app-desktop\build\compose\binaries\main-release\app\Aurefin"
            $AppExePath = Join-Path $AppImageDir "Aurefin.exe"
            if (-not (Test-Path $AppExePath)) {
                throw "Release app-image not found at $AppImageDir"
            }

            # Verify PE architecture of launcher and bundled JVM runtime match TargetArch
            $ExpectedMachine = if ($TargetArch -eq "arm64") { "0xAA64" } else { "0x8664" }
            $AppMachine = Get-PeMachineHex -FilePath $AppExePath
            if ($AppMachine -ne $ExpectedMachine) {
                throw "Architecture mismatch in Aurefin.exe: expected $ExpectedMachine ($TargetArch), got $AppMachine"
            }
            $JvmDllPath = Join-Path $AppImageDir "runtime\bin\server\jvm.dll"
            if (Test-Path $JvmDllPath) {
                $JvmMachine = Get-PeMachineHex -FilePath $JvmDllPath
                if ($JvmMachine -ne $ExpectedMachine) {
                    throw "Architecture mismatch in runtime jvm.dll: expected $ExpectedMachine ($TargetArch), got $JvmMachine"
                }
            }

            # Verify bundled native libmpv-2.dll belongs strictly to TargetArch
            $BundledNativeRoot = Join-Path $AppImageDir "app\resources\native"
            if (Test-Path $NativeDll) {
                $ArchDirs = @(Get-ChildItem -Path $BundledNativeRoot -Directory -ErrorAction SilentlyContinue | Select-Object -ExpandProperty Name)
                if ($ArchDirs.Count -ne 1 -or $ArchDirs[0] -ne $Subdir) {
                    throw "Unexpected native directories in app-image ($BundledNativeRoot): expected only '$Subdir', got '$($ArchDirs -join ', ')'"
                }
                $BundledDll = Join-Path $BundledNativeRoot "$Subdir\libmpv-2.dll"
                if (-not (Test-Path $BundledDll)) {
                    throw "Bundled libmpv-2.dll not found at $BundledDll"
                }
                $ExpectedHash = (Get-FileHash -Path $NativeDll -Algorithm SHA256).Hash
                $ActualHash = (Get-FileHash -Path $BundledDll -Algorithm SHA256).Hash
                if ($ActualHash -ne $ExpectedHash) {
                    throw "Bundled libmpv-2.dll SHA-256 mismatch for $Subdir (expected $ExpectedHash, got $ActualHash)"
                }
            }

            $IssScript = Join-Path $RepoRoot "scripts\packaging\aurefin.iss"
            $IconFile = Join-Path $RepoRoot "app-desktop\icons\aurefin.ico"
            $LicenseFile = Join-Path $RepoRoot "LICENSE"
            $BaseName = "Aurefin-$Version-$Subdir"

            Write-Host "[$Step/$TotalSteps] Compiling Inno Setup installer ($BaseName.exe)..." -ForegroundColor Cyan
            & $IsccExe `
                "/Qp" `
                "/DAppVersion=$Version" `
                "/DTargetArch=$TargetArch" `
                "/DSourceDir=$AppImageDir" `
                "/DOutputDir=$OutDir" `
                "/DOutputBaseFilename=$BaseName" `
                "/DIconFile=$IconFile" `
                "/DLicenseFile=$LicenseFile" `
                $IssScript
            if ($LASTEXITCODE -ne 0) { throw "Inno Setup compilation failed with exit code $LASTEXITCODE" }
            $Step++

            $ExeDest = Join-Path $OutDir "$BaseName.exe"
            if (-not (Test-Path $ExeDest)) {
                throw "Expected Inno Setup output not found: $ExeDest"
            }
            $Collected += $ExeDest
        }

        Write-Host "[$Step/$TotalSteps] Writing desktop SHA256SUMS.txt..." -ForegroundColor Cyan
        $DesktopChecksums = Write-Sha256Sums -OutDir $OutDir -Files $Collected
        $Step++

        Write-Host ""
        Write-Host "Desktop release artifacts ready in $OutDir :" -ForegroundColor Green
        $DesktopChecksums | ForEach-Object { Write-Host "  $_" }
    }

    if ($BuildAndroidTv) {
        Write-Host "[$Step/$TotalSteps] Building :app-android-tv:assembleRelease (v$Version)..." -ForegroundColor Cyan
        # Run non-parallel without daemon to avoid R8 + Kotlin compiler heap contention on 2 GiB Gradle JVMs.
        & .\gradlew.bat --no-daemon --no-parallel :app-android-tv:assembleRelease @GradleArgs
        if ($LASTEXITCODE -ne 0) { throw "Android TV release build failed with exit code $LASTEXITCODE" }
        $Step++

        $TvApkDir = Join-Path $RepoRoot "app-android-tv\build\outputs\apk\release"
        $TvOutDir = Join-Path $RepoRoot "build\release\$Version\android-tv"
        if (Test-Path $TvOutDir) {
            Get-ChildItem -Path $TvOutDir -File | Remove-Item -Force
        }
        New-Item -ItemType Directory -Force -Path $TvOutDir | Out-Null

        $TvAbiMap = [ordered]@{
            "armeabi-v7a" = "app-android-tv-armeabi-v7a-release.apk"
            "arm64-v8a"   = "app-android-tv-arm64-v8a-release.apk"
            "universal"   = "app-android-tv-universal-release.apk"
        }

        $TvCollected = @()
        foreach ($abi in $TvAbiMap.Keys) {
            $srcApk = Join-Path $TvApkDir $TvAbiMap[$abi]
            if (-not (Test-Path $srcApk)) {
                throw "Expected Android TV APK not found: $srcApk"
            }
            $destApk = Join-Path $TvOutDir "Aurefin-$Version-android-tv-$abi.apk"
            Copy-Item $srcApk $destApk -Force
            $TvCollected += $destApk
        }

        Write-Host "[$Step/$TotalSteps] Writing Android TV SHA256SUMS.txt..." -ForegroundColor Cyan
        $TvChecksums = Write-Sha256Sums -OutDir $TvOutDir -Files $TvCollected
        $Step++

        Write-Host ""
        Write-Host "Android TV release artifacts ready in $TvOutDir :" -ForegroundColor Green
        $TvChecksums | ForEach-Object { Write-Host "  $_" }
    }
} finally {
    Pop-Location
}
