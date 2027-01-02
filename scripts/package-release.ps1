param(
    [string]$Version = "0.4.3",

    [int]$VersionCode = 0,

    [ValidateSet("x64", "arm64")]
    [string]$TargetArch = "",

    [string]$UpdateUrl = "",

    [string]$Arm64JdkPath = "",

    [switch]$EnableAotCache,

    [switch]$IncludeAndroid,

    [switch]$IncludeAndroidTv,

    [switch]$AndroidTvOnly,

    [switch]$AllowDebugSigning,

    [string]$InnoSetupPath = "",

    [switch]$SkipTests
)

$ErrorActionPreference = "Stop"
$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path

$BuildDesktop = -not $AndroidTvOnly
$BuildAndroid = $IncludeAndroid -and (-not $AndroidTvOnly)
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

function Get-PeSubsystem {
    param([string]$FilePath)
    $fs = [System.IO.File]::OpenRead($FilePath)
    try {
        $br = New-Object System.IO.BinaryReader($fs)
        $fs.Seek(0x3C, [System.IO.SeekOrigin]::Begin) | Out-Null
        $peOffset = $br.ReadInt32()
        $fs.Seek($peOffset + 24 + 68, [System.IO.SeekOrigin]::Begin) | Out-Null
        return $br.ReadUInt16()
    } finally {
        $fs.Dispose()
    }
}

function Get-PeResourceTypeIds {
    param([string]$FilePath)
    $bytes = [System.IO.File]::ReadAllBytes($FilePath)
    $pe = [BitConverter]::ToInt32($bytes, 0x3C)
    $numSec = [BitConverter]::ToUInt16($bytes, $pe + 6)
    $optSize = [BitConverter]::ToUInt16($bytes, $pe + 20)
    $magic = [BitConverter]::ToUInt16($bytes, $pe + 24)
    $ddOff = $pe + 24 + $(if ($magic -eq 0x20B) { 112 } else { 96 })
    $resRva = [BitConverter]::ToUInt32($bytes, $ddOff + 16)
    if ($resRva -eq 0) { return @() }
    $secOff = $pe + 24 + $optSize
    $resOff = -1
    for ($i = 0; $i -lt $numSec; $i++) {
        $s = $secOff + $i * 40
        $va = [BitConverter]::ToUInt32($bytes, $s + 12)
        $vsz = [BitConverter]::ToUInt32($bytes, $s + 8)
        $rsz = [BitConverter]::ToUInt32($bytes, $s + 16)
        $rptr = [BitConverter]::ToUInt32($bytes, $s + 20)
        if ($resRva -ge $va -and $resRva -lt ($va + [Math]::Max($vsz, $rsz))) {
            $resOff = $resRva - $va + $rptr
            break
        }
    }
    if ($resOff -lt 0) { return @() }
    $nNamed = [BitConverter]::ToUInt16($bytes, $resOff + 12)
    $nId = [BitConverter]::ToUInt16($bytes, $resOff + 14)
    $ids = @()
    for ($i = 0; $i -lt ($nNamed + $nId); $i++) {
        $entryOff = $resOff + 16 + $i * 8
        $id = [BitConverter]::ToUInt32($bytes, $entryOff)
        if (($id -band 0x80000000) -eq 0) { $ids += [int]$id }
    }
    return $ids
}

function Set-PeLauncherIcon {
    param(
        [string]$ExePath,
        [string]$IconPath
    )
    # Strip any existing Authenticode signature directory & trailing signature bytes before
    # mutating PE resources so Windows never treats the rebranded launcher as a tampered binary.
    $bytes = [System.IO.File]::ReadAllBytes($ExePath)
    $pe = [BitConverter]::ToInt32($bytes, 0x3C)
    $magic = [BitConverter]::ToUInt16($bytes, $pe + 24)
    $ddOff = $pe + 24 + $(if ($magic -eq 0x20B) { 112 } else { 96 })
    $certOffset = [BitConverter]::ToUInt32($bytes, $ddOff + 32)
    $certSize = [BitConverter]::ToUInt32($bytes, $ddOff + 36)
    if ($certOffset -ne 0 -or $certSize -ne 0) {
        [Array]::Clear($bytes, $ddOff + 32, 8)
        $newLen = if ($certOffset -gt 0 -and ($certOffset + $certSize) -eq $bytes.Length) {
            [int]$certOffset
        } else {
            $bytes.Length
        }
        $fs = [System.IO.File]::Open($ExePath, [System.IO.FileMode]::Create, [System.IO.FileAccess]::Write)
        try { $fs.Write($bytes, 0, $newLen) } finally { $fs.Dispose() }
    }

    if (-not ("AurefinPeIconUpdater" -as [type])) {
        Add-Type -TypeDefinition @"
using System;
using System.IO;
using System.Runtime.InteropServices;

public static class AurefinPeIconUpdater {
    [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
    private static extern IntPtr BeginUpdateResourceW(string pFileName, bool bDeleteExistingResources);

    [DllImport("kernel32.dll", SetLastError = true)]
    private static extern bool UpdateResourceW(IntPtr hUpdate, IntPtr lpType, IntPtr lpName, ushort wLanguage, byte[] lpData, uint cbData);

    [DllImport("kernel32.dll", SetLastError = true)]
    private static extern bool EndUpdateResourceW(IntPtr hUpdate, bool fDiscard);

    private const int RT_ICON = 3;
    private const int RT_GROUP_ICON = 14;
    private const ushort LANG_NEUTRAL = 0;
    private const ushort LANG_EN_US = 1033;

    public static void ApplyIcon(string exePath, string icoPath) {
        byte[] ico = File.ReadAllBytes(icoPath);
        if (ico.Length < 6) throw new InvalidDataException("Invalid ICO file (too short)");
        ushort reserved = BitConverter.ToUInt16(ico, 0);
        ushort type = BitConverter.ToUInt16(ico, 2);
        ushort count = BitConverter.ToUInt16(ico, 4);
        if (reserved != 0 || type != 1 || count == 0) throw new InvalidDataException("Invalid ICO header");

        IntPtr hUpdate = BeginUpdateResourceW(exePath, false);
        if (hUpdate == IntPtr.Zero) throw new System.ComponentModel.Win32Exception(Marshal.GetLastWin32Error(), "BeginUpdateResourceW failed");

        bool success = false;
        try {
            byte[] grpDir = new byte[6 + count * 14];
            Buffer.BlockCopy(ico, 0, grpDir, 0, 6);
            for (int i = 0; i < count; i++) {
                int srcOff = 6 + i * 16;
                int dstOff = 6 + i * 14;
                uint bytesInRes = BitConverter.ToUInt32(ico, srcOff + 8);
                uint imgOffset = BitConverter.ToUInt32(ico, srcOff + 12);
                byte[] img = new byte[bytesInRes];
                Buffer.BlockCopy(ico, (int)imgOffset, img, 0, (int)bytesInRes);

                ushort iconId = (ushort)(i + 1);
                if (!UpdateResourceW(hUpdate, new IntPtr(RT_ICON), new IntPtr(iconId), LANG_EN_US, img, bytesInRes)) {
                    throw new System.ComponentModel.Win32Exception(Marshal.GetLastWin32Error(), "UpdateResourceW(RT_ICON) failed for index " + i);
                }
                Buffer.BlockCopy(ico, srcOff, grpDir, dstOff, 12);
                byte[] idBytes = BitConverter.GetBytes(iconId);
                grpDir[dstOff + 12] = idBytes[0];
                grpDir[dstOff + 13] = idBytes[1];
            }
            if (!UpdateResourceW(hUpdate, new IntPtr(RT_GROUP_ICON), new IntPtr(1), LANG_EN_US, grpDir, (uint)grpDir.Length)) {
                throw new System.ComponentModel.Win32Exception(Marshal.GetLastWin32Error(), "UpdateResourceW(RT_GROUP_ICON) failed");
            }
            success = true;
        } finally {
            if (!EndUpdateResourceW(hUpdate, !success)) {
                if (success) throw new System.ComponentModel.Win32Exception(Marshal.GetLastWin32Error(), "EndUpdateResourceW failed");
            }
        }
    }
}
"@
    }
    [AurefinPeIconUpdater]::ApplyIcon($ExePath, $IconPath)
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
            # JDK stores GUI launcher stub `jpackageapplauncherw.exe` (PE subsystem=2) and console
            # stub `jpackageapplauncher.exe` (PE subsystem=3). Desktop GUI apps must use `...w.exe`
            # so launching Aurefin.exe never spawns a stray console window.
            $entry = $zip.Entries | Where-Object {
                $_.FullName -match '(^|/)jpackageapplauncherw\.exe$'
            } | Select-Object -First 1
            if ($null -eq $entry) {
                throw "Could not find GUI launcher jpackageapplauncherw.exe inside $JmodPath"
            }
            [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, $DestExePath, $true)
        } finally {
            $zip.Dispose()
        }
    } finally {
        if (Test-Path -LiteralPath $tempZip) { Microsoft.PowerShell.Management\Remove-Item -LiteralPath $tempZip -Force }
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
if ($AllowDebugSigning) {
    $GradleArgs += "-PaurefinAllowDebugSigning=true"
}

Push-Location $RepoRoot
try {
    $ShouldRecordAot = $EnableAotCache -and (-not $IsCrossArchArm64)
    $TotalSteps = 0
    if (-not $SkipTests) { $TotalSteps++ }
    if ($BuildDesktop) {
        $TotalSteps += if ($ShouldRecordAot) { 4 } else { 3 }
    }
    if ($BuildAndroid) {
        $TotalSteps += 2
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
        if (Test-Path -LiteralPath $JpackageResDir) { Microsoft.PowerShell.Management\Remove-Item -LiteralPath $JpackageResDir -Recurse -Force }
        if (Test-Path -LiteralPath $AppImageDir) { Microsoft.PowerShell.Management\Remove-Item -LiteralPath $AppImageDir -Recurse -Force }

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

            # 2) Copy JARs and pre-extracted ARM64 native runtime files (*.dll + icudtl.dat)
            $JarFiles = Get-ChildItem -Path $CrossLibs -Filter "*.jar" | Sort-Object Name
            foreach ($jar in $JarFiles) {
                Copy-Item -Path $jar.FullName -Destination (Join-Path $AppDir $jar.Name) -Force
            }
            Get-ChildItem -Path $StagedNativeDir -File | Where-Object {
                $_.Extension -ieq ".dll" -or $_.Name -ieq "icudtl.dat"
            } | ForEach-Object {
                Copy-Item -Path $_.FullName -Destination (Join-Path $AppNativeDir $_.Name) -Force
            }
            $StagedAotScript = Join-Path $JpackageResDir "windows\build-aot-cache.ps1"
            if (Test-Path -LiteralPath $StagedAotScript) {
                Copy-Item -Path $StagedAotScript -Destination (Join-Path $AppDir "resources\build-aot-cache.ps1") -Force
            }

            # 3) Extract native ARM64 jpackageapplauncherw.exe -> Aurefin.exe (+ icon/version metadata)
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
            } elseif (Test-Path $IconFileForLauncher) {
                Write-Host "  Embedding aurefin.ico into Aurefin.exe via Win32 UpdateResourceW (rcedit.exe not in PATH)..." -ForegroundColor DarkGray
                Set-PeLauncherIcon -ExePath $AppExePath -IconPath $IconFileForLauncher
                Write-Warning "rcedit.exe not found in PATH; icon was embedded, but VersionInfo strings remain default OpenJDK metadata."
            } else {
                Write-Warning "aurefin.ico not found at $IconFileForLauncher; Aurefin.exe will have no custom icon."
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
            $CfgLines.Add('java-options=-Dcompose.application.resources.dir=$APPDIR\resources')
            if (-not ($JvmArgsLines | Where-Object { $_ -like "-Dcompose.application.configure.swing.globals=*" })) {
                $CfgLines.Add("java-options=-Dcompose.application.configure.swing.globals=false")
            }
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
            $CfgPath = Join-Path $AppImageDir "app\Aurefin.cfg"
            if (Test-Path $CfgPath) {
                $RawLines = Get-Content -Path $CfgPath
                $HasNativeSkiko = $RawLines | Where-Object { $_ -match "^java-options=-Dskiko\.library\.path=.*resources/native/" }
                $DedupLines = @($RawLines | Where-Object {
                    $t = $_.Trim()
                    $t -ne 'java-options=-Dcompose.application.configure.swing.globals=true' -and
                        (-not $HasNativeSkiko -or $t -ne 'java-options=-Dskiko.library.path=$APPDIR')
                })
                if ($DedupLines.Count -ne $RawLines.Count) {
                    [System.IO.File]::WriteAllText($CfgPath, ($DedupLines -join "`r`n") + "`r`n", (New-Object System.Text.UTF8Encoding($false)))
                }
            }
            $Step++
        }

        # Assert single -Dskiko.library.path pointing to resources/native/$Subdir
        $VerifyCfgPath = Join-Path $AppImageDir "app\Aurefin.cfg"
        if (Test-Path $VerifyCfgPath) {
            $SkikoPathLines = @(Get-Content -Path $VerifyCfgPath | Where-Object { $_ -like "java-options=-Dskiko.library.path=*" })
            if ($SkikoPathLines.Count -ne 1 -or ($SkikoPathLines[0] -notmatch "resources/native/$Subdir")) {
                throw "Expected exactly 1 -Dskiko.library.path pointing to resources/native/$Subdir in Aurefin.cfg, found ($($SkikoPathLines.Count)): $($SkikoPathLines -join '; ')"
            }
        }

        $OutDir = Join-Path $RepoRoot "build\release\$Version\$Subdir"
        if (Test-Path $OutDir) {
            Get-ChildItem -LiteralPath $OutDir -File | Microsoft.PowerShell.Management\Remove-Item -Force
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
        $AppSubsystem = Get-PeSubsystem -FilePath $AppExePath
        if ($AppSubsystem -ne 2) {
            throw "PE subsystem mismatch in Aurefin.exe: expected 2 (Windows GUI), got $AppSubsystem"
        }
        $ResTypeIds = @(Get-PeResourceTypeIds -FilePath $AppExePath)
        if ($ResTypeIds -notcontains 3 -or $ResTypeIds -notcontains 14) {
            throw "Aurefin.exe is missing embedded icon resources (RT_ICON=3 / RT_GROUP_ICON=14); found types: $($ResTypeIds -join ', ')"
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
            $BundledIcu = Join-Path $BundledNativeArchDir "icudtl.dat"
            if (-not (Test-Path $BundledIcu) -or (Get-Item $BundledIcu).Length -le 0) {
                throw "Missing or empty Skiko ICU data file next to skiko-windows-$TargetArch.dll: $BundledIcu"
            }
        }

        if ($ShouldRecordAot) {
            $RuntimeJava = Join-Path $AppImageDir "runtime\bin\java.exe"
            $AppDir = Join-Path $AppImageDir "app"
            $AotCacheFile = Join-Path $AppDir "aurefin.aot"
            $NativeDir = Join-Path $AppDir "resources\native\$Subdir"
            if (Test-Path -LiteralPath $AotCacheFile) { Microsoft.PowerShell.Management\Remove-Item -LiteralPath $AotCacheFile -Force }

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
                if (Test-Path -LiteralPath $AotCacheFile) { Microsoft.PowerShell.Management\Remove-Item -LiteralPath $AotCacheFile -Force }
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

    if ($BuildAndroid) {
        Write-Host "[$Step/$TotalSteps] Building :app-android:assembleRelease (v$Version)..." -ForegroundColor Cyan
        & .\gradlew.bat --no-daemon --no-parallel :app-android:assembleRelease @GradleArgs
        if ($LASTEXITCODE -ne 0) { throw "Android release build failed with exit code $LASTEXITCODE" }
        $Step++

        $AndroidApkSrc = Join-Path $RepoRoot "app-android\build\outputs\apk\release\app-android-release.apk"
        if (-not (Test-Path $AndroidApkSrc)) {
            throw "Expected Android APK not found: $AndroidApkSrc (if no release keystore is configured, pass -AllowDebugSigning)"
        }
        $AndroidOutDir = Join-Path $RepoRoot "build\release\$Version\android"
        if (Test-Path $AndroidOutDir) {
            Get-ChildItem -LiteralPath $AndroidOutDir -File | Microsoft.PowerShell.Management\Remove-Item -Force
        }
        New-Item -ItemType Directory -Force -Path $AndroidOutDir | Out-Null
        $AndroidApkDest = Join-Path $AndroidOutDir "Aurefin-$Version-android.apk"
        Copy-Item $AndroidApkSrc $AndroidApkDest -Force

        Write-Host "[$Step/$TotalSteps] Writing Android SHA256SUMS.txt..." -ForegroundColor Cyan
        $AndroidChecksums = Write-Sha256Sums -OutDir $AndroidOutDir -Files @($AndroidApkDest)
        $Step++

        Write-Host ""
        Write-Host "Android release artifacts ready in $AndroidOutDir :" -ForegroundColor Green
        $AndroidChecksums | ForEach-Object { Write-Host "  $_" }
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
            Get-ChildItem -LiteralPath $TvOutDir -File | Microsoft.PowerShell.Management\Remove-Item -Force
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
