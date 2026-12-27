param(
    [string]$Version = "0.1.0",

    [ValidateSet("x64", "arm64")]
    [string]$TargetArch = "",

    [string]$UpdateUrl = "",

    [switch]$IncludeMsi,

    [switch]$SkipTests
)

$ErrorActionPreference = "Stop"
$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")

if ([string]::IsNullOrWhiteSpace($TargetArch)) {
    $procArch = $env:PROCESSOR_ARCHITECTURE
    $TargetArch = if ($procArch -match "ARM64") { "arm64" } else { "x64" }
}

$Subdir = "win-$TargetArch"
$NativeDll = Join-Path $RepoRoot "native-libs\$Subdir\libmpv-2.dll"
if (-not (Test-Path $NativeDll)) {
    Write-Warning "native-libs\$Subdir\libmpv-2.dll not found! The packaged build will run in stub mode until the DLL is placed there."
} else {
    $sizeMb = [Math]::Round((Get-Item $NativeDll).Length / 1MB, 1)
    Write-Host "[Aurefin Release] Found $Subdir/libmpv-2.dll (${sizeMb} MB)" -ForegroundColor Green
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
    if (-not $SkipTests) {
        Write-Host "[1/3] Running test suite..." -ForegroundColor Cyan
        & .\gradlew.bat test allTests @GradleArgs
        if ($LASTEXITCODE -ne 0) { throw "Tests failed with exit code $LASTEXITCODE" }
    }

    $Tasks = @(":app-desktop:packagePortableZip")
    if ($IncludeMsi) {
        $Tasks += ":app-desktop:packageReleaseMsi"
        # Guard against global WiX v4+/v7 (e.g. WIX7015 EULA or missing wixext) overriding Compose's bundled WiX v3
        $wixCmd = Get-Command wix.exe -ErrorAction SilentlyContinue
        if ($wixCmd) {
            $wixDir = Split-Path $wixCmd.Source -Parent
            & $wixCmd.Source extension list -g *> $null
            if ($LASTEXITCODE -ne 0) {
                Write-Host "[Aurefin Release] Global wix.exe in $wixDir is unavailable (exit $LASTEXITCODE); falling back to Compose bundled WiX v3." -ForegroundColor Yellow
                $env:PATH = ($env:PATH -split ';' | Where-Object { $_ -and ($_.TrimEnd('\') -ne $wixDir.TrimEnd('\')) }) -join ';'
            }
        }
    }

    Write-Host "[2/3] Packaging $($Tasks -join ', ') for $Subdir (v$Version)..." -ForegroundColor Cyan
    & .\gradlew.bat @Tasks @GradleArgs
    if ($LASTEXITCODE -ne 0) { throw "Packaging failed with exit code $LASTEXITCODE" }

    Write-Host "[3/3] Collecting release artifacts and SHA256SUMS.txt..." -ForegroundColor Cyan
    $OutDir = Join-Path $RepoRoot "build\release\$Version\$Subdir"
    New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

    $Collected = @()
    $ZipPath = Join-Path $RepoRoot "app-desktop\build\distributions\Aurefin-$Version-$Subdir-portable.zip"
    if (Test-Path $ZipPath) {
        $ZipDest = Join-Path $OutDir (Split-Path $ZipPath -Leaf)
        Copy-Item $ZipPath $ZipDest -Force
        $Collected += $ZipDest
    }

    if ($IncludeMsi) {
        $MsiFile = Get-ChildItem -Path (Join-Path $RepoRoot "app-desktop\build\compose\binaries\main-release\msi") -Filter "*.msi" -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($MsiFile) {
            $MsiDest = Join-Path $OutDir "Aurefin-$Version-$Subdir.msi"
            Copy-Item $MsiFile.FullName $MsiDest -Force
            $Collected += $MsiDest
        }
    }

    $ChecksumLines = foreach ($f in $Collected) {
        $h = (Get-FileHash -Path $f -Algorithm SHA256).Hash.ToLowerInvariant()
        "$h  $(Split-Path $f -Leaf)"
    }
    $ChecksumLines | Out-File -FilePath (Join-Path $OutDir "SHA256SUMS.txt") -Encoding ascii

    Write-Host ""
    Write-Host "Release artifacts ready in $OutDir :" -ForegroundColor Green
    $ChecksumLines | ForEach-Object { Write-Host "  $_" }
} finally {
    Pop-Location
}
