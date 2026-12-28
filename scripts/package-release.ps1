param(
    [string]$Version = "0.1.0",

    [ValidateSet("x64", "arm64")]
    [string]$TargetArch = "",

    [string]$UpdateUrl = "",

    [Alias("IncludeMsi")]
    [switch]$IncludeExe,

    [string]$InnoSetupPath = "",

    [switch]$SkipTests
)

$ErrorActionPreference = "Stop"
$RepoRoot = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path

if ([string]::IsNullOrWhiteSpace($TargetArch)) {
    $procArch = $env:PROCESSOR_ARCHITECTURE
    $TargetArch = if ($procArch -match "ARM64") { "arm64" } else { "x64" }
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

$Subdir = "win-$TargetArch"
$NativeDll = Join-Path $RepoRoot "native-libs\$Subdir\libmpv-2.dll"
if (-not (Test-Path $NativeDll)) {
    Write-Warning "native-libs\$Subdir\libmpv-2.dll not found! The packaged build will run in stub mode until the DLL is placed there."
} else {
    $sizeMb = [Math]::Round((Get-Item $NativeDll).Length / 1MB, 1)
    Write-Host "[Aurefin Release] Found $Subdir/libmpv-2.dll (${sizeMb} MB)" -ForegroundColor Green
}

$IsccExe = $null
if ($IncludeExe) {
    $IsccExe = Resolve-InnoSetupCompiler -ExplicitPath $InnoSetupPath
    Write-Host "[Aurefin Release] Using Inno Setup compiler: $IsccExe" -ForegroundColor Green
}

$GradleArgs = @(
    "--console=plain",
    "-PaurefinVersion=$Version",
    "-PaurefinTargetArch=$TargetArch"
)
if (-not [string]::IsNullOrWhiteSpace($UpdateUrl)) {
    $GradleArgs += "-PaurefinUpdateUrl=$UpdateUrl"
}

Push-Location $RepoRoot
try {
    $TotalSteps = if ($IncludeExe) { 4 } else { 3 }
    $Step = 1

    if (-not $SkipTests) {
        Write-Host "[$Step/$TotalSteps] Running test suite..." -ForegroundColor Cyan
        & .\gradlew.bat test allTests @GradleArgs
        if ($LASTEXITCODE -ne 0) { throw "Tests failed with exit code $LASTEXITCODE" }
    }
    $Step++

    $Tasks = @(":app-desktop:packagePortableZip")
    if ($IncludeExe) {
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
        if (-not (Test-Path (Join-Path $AppImageDir "Aurefin.exe"))) {
            throw "Release app-image not found at $AppImageDir"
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

    Write-Host "[$Step/$TotalSteps] Writing SHA256SUMS.txt..." -ForegroundColor Cyan
    $ChecksumLines = foreach ($f in $Collected) {
        $h = (Get-FileHash -Path $f -Algorithm SHA256).Hash.ToLowerInvariant()
        "$h  $(Split-Path $f -Leaf)"
    }
    # LF line endings so SHA256SUMS.txt works with `sha256sum -c` on Linux/macOS as well as Windows
    [System.IO.File]::WriteAllText(
        (Join-Path $OutDir "SHA256SUMS.txt"),
        (($ChecksumLines -join "`n") + "`n"),
        [System.Text.Encoding]::ASCII,
    )

    Write-Host ""
    Write-Host "Release artifacts ready in $OutDir :" -ForegroundColor Green
    $ChecksumLines | ForEach-Object { Write-Host "  $_" }
} finally {
    Pop-Location
}
