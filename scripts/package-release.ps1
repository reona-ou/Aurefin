param(
    [string]$Version = "0.4.0",

    [int]$VersionCode = 0,

    [ValidateSet("x64", "arm64")]
    [string]$TargetArch = "",

    [string]$UpdateUrl = "",

    [string]$Arm64JdkPath = "",

    [switch]$EnableAotCache,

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
$IsCrossArchArm64 = $BuildDesktop -and ($TargetArch -eq "arm64") -and ($HostArch -eq "x64")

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

function Resolve-Arm64JdkHome {
    param([string]$ExplicitPath)

    $candidate = if (-not [string]::IsNullOrWhiteSpace($ExplicitPath)) {
        $ExplicitPath
    } else {
        $env:AUREFIN_ARM64_JDK_HOME
    }

    if ([string]::IsNullOrWhiteSpace($candidate)) {
        throw @"
Cross-arch Windows ARM64 packaging on an x64 host requires an extracted Windows ARM64 JDK 25 directory.
Pass -Arm64JdkPath "C:\Path\To\jdk-25-win-arm64" or set environment variable AUREFIN_ARM64_JDK_HOME.
"@
    }

    if (-not (Test-Path $candidate)) {
        throw "ARM64 JDK directory not found: $candidate"
    }
    $resolved = (Resolve-Path $candidate).Path
    $baseJmod = Join-Path $resolved "jmods\java.base.jmod"
    $jpackageJmod = Join-Path $resolved "jmods\jdk.jpackage.jmod"
    if (-not (Test-Path $baseJmod) -or -not (Test-Path $jpackageJmod)) {
        throw "ARM64 JDK directory is missing jmods\java.base.jmod or jmods\jdk.jpackage.jmod: $resolved"
    }
    return $resolved
}

function Resolve-HostJlinkExe {
    $cmd = Get-Command jlink.exe -ErrorAction SilentlyContinue
    if ($cmd) {
        return $cmd.Source
    }

    if (-not [string]::IsNullOrWhiteSpace($env:JAVA_HOME)) {
        $fromJavaHome = Join-Path $env:JAVA_HOME "bin\jlink.exe"
        if (Test-Path $fromJavaHome) {
            return (Resolve-Path $fromJavaHome).Path
        }
    }

    $javaCmd = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($javaCmd) {
        $siblingJlink = Join-Path (Split-Path $javaCmd.Source -Parent) "jlink.exe"
        if (Test-Path $siblingJlink) {
            return (Resolve-Path $siblingJlink).Path
        }
    }

    $searchRoots = @(
        (Join-Path $env:ProgramFiles "Java"),
        (Join-Path $env:ProgramFiles "Microsoft"),
        (Join-Path $env:ProgramFiles "Eclipse Adoptium"),
        (Join-Path $env:ProgramFiles "Zulu"),
        (Join-Path $env:LOCALAPPDATA "Programs\Eclipse Adoptium"),
        (Join-Path $env:USERPROFILE ".gradle\jdks")
    )
    $found = foreach ($root in $searchRoots) {
        if (-not [string]::IsNullOrWhiteSpace($root) -and (Test-Path $root)) {
            Get-ChildItem -Path $root -Directory -ErrorAction SilentlyContinue | ForEach-Object {
                $candidate = Join-Path $_.FullName "bin\jlink.exe"
                if (Test-Path $candidate) {
                    Get-Item $candidate
                }
            }
        }
    }
    $preferred = $found | Sort-Object FullName -Descending | Select-Object -First 1
    if ($preferred) {
        return $preferred.FullName
    }

    throw "jlink.exe not found in PATH, JAVA_HOME, or standard JDK directories. Set JAVA_HOME to a JDK 25 installation or add its bin directory to PATH."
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

function Extract-JpackageLauncherFromJmod {
    param(
        [string]$JmodPath,
        [string]$DestExePath
    )
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    # A .jmod file starts with a 4-byte "JM\x01\x00" header followed by a standard ZIP stream.
    $tempZip = Join-Path $env:TEMP ("aurefin-jmod-" + [Guid]::NewGuid().ToString("N") + ".zip")
    try {
        $bytes = [System.IO.File]::ReadAllBytes($JmodPath)
        if ($bytes.Length -lt 4 -or $bytes[0] -ne 0x4A -or $bytes[1] -ne 0x4D) {
            throw "Invalid jmod header in $JmodPath"
        }
        $zipBytes = New-Object byte[] ($bytes.Length - 4)
        [Array]::Copy($bytes, 4, $zipBytes, 0, $zipBytes.Length)
        [System.IO.File]::WriteAllBytes($tempZip, $zipBytes)

        $zip = [System.IO.Compression.ZipFile]::OpenRead($tempZip)
        try {
            # JDK stores the app-image launcher stub under classes/jdk/jpackage/internal/resources/
            # (older/alternative layouts may place it in lib/ or bin/), so match by file name.
            $entry = $zip.Entries | Where-Object {
                $_.FullName -match '(^|/)jpackageapplauncher\.exe$'
            } | Select-Object -First 1
            if ($null -eq $entry) {
                throw "Could not find jpackageapplauncher.exe inside $JmodPath"
            }
            [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $DestExePath, $true)
        } finally {
            $zip.Dispose()
        }
    } finally {
        if (Test-Path $tempZip) { Remove-Item -Path $tempZip -Force }
    }
}

$Subdir = "win-$TargetArch"
$NativeDll = Join-Path $RepoRoot "native-libs\$Subdir\libmpv-2.dll"
$IsccExe = $null
$ResolvedArm64Jdk = $null

if ($BuildDesktop) {
    if (-not (Test-Path $NativeDll)) {
        Write-Warning "native-libs\$Subdir\libmpv-2.dll not found! The packaged build will run in stub mode until the DLL is placed there."
    } else {
        $sizeMb = [Math]::Round((Get-Item $NativeDll).Length / 1MB, 1)
        Write-Host "[Aurefin Release] Found $Subdir/libmpv-2.dll (${sizeMb} MB)" -ForegroundColor Green
    }

    if ($TargetArch -ne $HostArch) {
        if ($IsCrossArchArm64) {
            $ResolvedArm64Jdk = Resolve-Arm64JdkHome -ExplicitPath $Arm64JdkPath
            Write-Host "[Aurefin Release] Cross-building win-arm64 on x64 using ARM64 JDK: $ResolvedArm64Jdk" -ForegroundColor Green
        } else {
            throw @"
Cannot build a native Windows $TargetArch EXE installer on a $HostArch host.
Only x64 -> arm64 cross-architecture packaging is supported (via -Arm64JdkPath).
"@
        }
    }
    $IsccExe = Resolve-InnoSetupCompiler -ExplicitPath $InnoSetupPath
    Write-Host "[Aurefin Release] Using Inno Setup compiler: $IsccExe" -ForegroundColor Green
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
    $ShouldRecordAot = $EnableAotCache -and (-not $IsCrossArchArm64)
    $TotalSteps = 0
    if (-not $SkipTests) { $TotalSteps++ }
    if ($BuildDesktop) {
        $TotalSteps += if ($ShouldRecordAot) { 4 } else { 3 }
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
        # Clear staged app-resources and previous app-image so switching -PaurefinTargetArch never
        # hits a stale UP-TO-DATE cache or carries over another architecture's DLL.
        $JpackageResDir = Join-Path $RepoRoot "app-desktop\build\jpackage-resources"
        $AppImageDir = if ($IsCrossArchArm64) {
            Join-Path $RepoRoot "app-desktop\build\cross-arch\$Subdir\app-image\Aurefin"
        } else {
            Join-Path $RepoRoot "app-desktop\build\compose\binaries\main-release\app\Aurefin"
        }
        if (Test-Path $JpackageResDir) { Remove-Item -Path $JpackageResDir -Recurse -Force }
        if (Test-Path $AppImageDir) { Remove-Item -Path $AppImageDir -Recurse -Force }

        if ($IsCrossArchArm64) {
            Write-Host "[$Step/$TotalSteps] Preparing cross-arch ARM64 app-image (v$Version)..." -ForegroundColor Cyan
            & .\gradlew.bat :app-desktop:prepareCrossArchApp @GradleArgs
            if ($LASTEXITCODE -ne 0) { throw "Gradle cross-arch staging failed with exit code $LASTEXITCODE" }

            $CrossRoot = Join-Path $RepoRoot "app-desktop\build\cross-arch\$Subdir"
            $CrossLibs = Join-Path $CrossRoot "app-libs"
            $JvmArgsFile = Join-Path $CrossRoot "jvm-args.txt"
            $StagedNativeDir = Join-Path $JpackageResDir "windows\native\$Subdir"

            New-Item -ItemType Directory -Force -Path $AppImageDir | Out-Null
            $AppDir = Join-Path $AppImageDir "app"
            $RuntimeDir = Join-Path $AppImageDir "runtime"
            $AppNativeDir = Join-Path $AppDir "resources\native\$Subdir"
            New-Item -ItemType Directory -Force -Path $AppDir | Out-Null
            New-Item -ItemType Directory -Force -Path $AppNativeDir | Out-Null

            # 1) Cross-build native ARM64 runtime/ via host jlink + ARM64 jmods
            $JlinkExe = Resolve-HostJlinkExe
            Write-Host "  Using host jlink: $JlinkExe" -ForegroundColor DarkGray
            $Modules = "java.base,java.desktop,java.logging,java.management,java.naming,java.net.http,java.sql,jdk.charsets,jdk.crypto.ec,jdk.unsupported"
            & $JlinkExe `
                --module-path (Join-Path $ResolvedArm64Jdk "jmods") `
                --add-modules $Modules `
                --strip-debug `
                --no-man-pages `
                --no-header-files `
                --compress=zip-6 `
                --output $RuntimeDir
            if ($LASTEXITCODE -ne 0) { throw "jlink cross-arch runtime generation failed with exit code $LASTEXITCODE" }

            # 2) Copy JARs and pre-extracted ARM64 native DLLs
            $JarFiles = Get-ChildItem -Path $CrossLibs -Filter "*.jar" | Sort-Object Name
            foreach ($jar in $JarFiles) {
                Copy-Item -Path $jar.FullName -Destination (Join-Path $AppDir $jar.Name) -Force
            }
            Get-ChildItem -Path $StagedNativeDir -Filter "*.dll" | ForEach-Object {
                Copy-Item -Path $_.FullName -Destination (Join-Path $AppNativeDir $_.Name) -Force
            }

            # 3) Extract native ARM64 jpackageapplauncher.exe -> Aurefin.exe (+ optional rcedit icon/version)
            $AppExePath = Join-Path $AppImageDir "Aurefin.exe"
            Extract-JpackageLauncherFromJmod `
                -JmodPath (Join-Path $ResolvedArm64Jdk "jmods\jdk.jpackage.jmod") `
                -DestExePath $AppExePath

            $RceditCmd = Get-Command rcedit.exe -ErrorAction SilentlyContinue
            $IconFileForLauncher = Join-Path $RepoRoot "app-desktop\icons\aurefin.ico"
            if ($RceditCmd -and (Test-Path $IconFileForLauncher)) {
                & $RceditCmd.Source $AppExePath `
                    --set-icon $IconFileForLauncher `
                    --set-file-version $Version `
                    --set-product-version $Version `
                    --set-version-string "ProductName" "Aurefin" `
                    --set-version-string "FileDescription" "Aurefin" `
                    --set-version-string "CompanyName" "Aurefin"
            } elseif (-not $RceditCmd) {
                Write-Warning "rcedit.exe not found in PATH; Aurefin.exe will use default jpackage launcher icon/metadata."
            }

            # 4) Write standard jpackage app\Aurefin.cfg
            $JvmArgsLines = Get-Content -Path $JvmArgsFile | Where-Object { -not [string]::IsNullOrWhiteSpace($_) }
            $CfgLines = New-Object System.Collections.Generic.List[string]
            $CfgLines.Add("[Application]")
            $CfgLines.Add("app.mainclass=dev.aurefin.desktop.MainKt")
            foreach ($jar in $JarFiles) {
                $CfgLines.Add("app.classpath=`$APPDIR\$($jar.Name)")
            }
            $CfgLines.Add("")
            $CfgLines.Add("[JavaOptions]")
            $CfgLines.Add("java-options=-Djpackage.app-version=$Version")
            foreach ($opt in $JvmArgsLines) {
                $CfgLines.Add("java-options=$opt")
            }
            $CfgPath = Join-Path $AppDir "Aurefin.cfg"
            # Write BOM-less UTF-8 to match jpackage output; a leading BOM breaks the launcher's INI parser.
            [System.IO.File]::WriteAllText($CfgPath, ($CfgLines -join "`r`n") + "`r`n", (New-Object System.Text.UTF8Encoding($false)))

            # Verify cfg does not leak x64 Skiko JARs
            if ((Get-Content -Path $CfgPath -Raw) -match "skiko-awt-runtime-windows-x64") {
                throw "Cross-arch Aurefin.cfg unexpectedly references skiko-awt-runtime-windows-x64!"
            }
            $Step++
        } else {
            Write-Host "[$Step/$TotalSteps] Building :app-desktop:createReleaseDistributable for $Subdir (v$Version)..." -ForegroundColor Cyan
            & .\gradlew.bat :app-desktop:createReleaseDistributable @GradleArgs
            if ($LASTEXITCODE -ne 0) { throw "Gradle packaging failed with exit code $LASTEXITCODE" }
            $Step++
        }

        $OutDir = Join-Path $RepoRoot "build\release\$Version\$Subdir"
        if (Test-Path $OutDir) {
            Get-ChildItem -Path $OutDir -File | Remove-Item -Force
        }
        New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

        $Collected = @()
        $AppExePath = Join-Path $AppImageDir "Aurefin.exe"
        if (-not (Test-Path $AppExePath)) {
            throw "Release app-image not found at $AppImageDir"
        }

        # Verify PE architecture of launcher, JVM runtime, and bundled native DLLs match TargetArch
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

        # Verify bundled native DLLs belong strictly to TargetArch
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
            $MpvMachine = Get-PeMachineHex -FilePath $BundledDll
            if ($MpvMachine -ne $ExpectedMachine) {
                throw "Architecture mismatch in libmpv-2.dll: expected $ExpectedMachine ($TargetArch), got $MpvMachine"
            }
        }

        $BundledNativeArchDir = Join-Path $BundledNativeRoot $Subdir
        if (Test-Path $BundledNativeArchDir) {
            Get-ChildItem -Path $BundledNativeArchDir -Filter "*.dll" -File | ForEach-Object {
                $DllMachine = Get-PeMachineHex -FilePath $_.FullName
                if ($DllMachine -ne $ExpectedMachine) {
                    throw "Architecture mismatch in $($_.Name): expected $ExpectedMachine ($TargetArch), got $DllMachine"
                }
            }
        }

        if ($ShouldRecordAot) {
            $RuntimeJava = Join-Path $AppImageDir "runtime\bin\java.exe"
            $AppDir = Join-Path $AppImageDir "app"
            $AotCacheFile = Join-Path $AppDir "aurefin.aot"
            $NativeDir = Join-Path $AppDir "resources\native\$Subdir"
            if (Test-Path $AotCacheFile) { Remove-Item -Path $AotCacheFile -Force }

            Write-Host "[$Step/$TotalSteps] Recording JDK 25 AOT Cache ($AotCacheFile)..." -ForegroundColor Cyan
            $AotArgs = @(
                "-Xms64m",
                "-Xmx256m",
                "-XX:+UseG1GC",
                "-XX:MaxGCPauseMillis=20",
                "-XX:G1PeriodicGCInterval=15000",
                "-XX:MinHeapFreeRatio=10",
                "-XX:MaxHeapFreeRatio=20",
                "-XX:ReservedCodeCacheSize=64m",
                "-XX:+UseCompactObjectHeaders",
                "-XX:AOTCacheOutput=$AotCacheFile",
                "-Dskiko.renderApi=DIRECT3D",
                "-Dskiko.vsync.enabled=true",
                "-Dskiko.library.path=$NativeDir",
                "-Dorg.sqlite.lib.path=$NativeDir",
                "-Dorg.sqlite.lib.name=sqlitejdbc.dll",
                "-Djna.boot.library.path=$NativeDir",
                "-Daurefin.aot.trainingExitMs=4500",
                "--enable-native-access=ALL-UNNAMED",
                "-cp", "$AppDir\*",
                "dev.aurefin.desktop.MainKt"
            )
            & $RuntimeJava @AotArgs
            if ($LASTEXITCODE -eq 0 -and (Test-Path $AotCacheFile)) {
                $aotSizeMb = [Math]::Round((Get-Item $AotCacheFile).Length / 1MB, 1)
                Write-Host "[Aurefin Release] Recorded aurefin.aot (${aotSizeMb} MB)" -ForegroundColor Green
            } else {
                Write-Warning "AOT Cache training exited with code $LASTEXITCODE (headless or unsupported JDK); continuing without aurefin.aot."
                if (Test-Path $AotCacheFile) { Remove-Item -Path $AotCacheFile -Force }
            }
            $Step++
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
