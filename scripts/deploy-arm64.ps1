param(
    [Parameter(Mandatory = $false)]
    [string]$TargetHost = $env:AUREFIN_ARM64_HOST,

    [Parameter(Mandatory = $false)]
    [string]$User = $env:AUREFIN_ARM64_USER,

    [string]$RemoteDir = "C:/AurefinTest",

    [switch]$FullSync,

    [switch]$SkipBuild,

    [switch]$TrainAot,

    [switch]$Launch
)

$ErrorActionPreference = "Stop"
$RepoRoot = Resolve-Path (Join-Path $PSScriptRoot "..")
$LocalEnv = Join-Path $RepoRoot ".env.arm64"

if (Test-Path $LocalEnv) {
    Get-Content $LocalEnv | ForEach-Object {
        if ($_ -match '^\s*([^#=\s]+)\s*=\s*(.+?)\s*$') {
            $k = $matches[1]
            $v = $matches[2].Trim('"').Trim("'")
            if ($k -eq "AUREFIN_ARM64_HOST" -and [string]::IsNullOrWhiteSpace($TargetHost)) { $TargetHost = $v }
            if ($k -eq "AUREFIN_ARM64_USER" -and [string]::IsNullOrWhiteSpace($User)) { $User = $v }
            if ($k -eq "AUREFIN_ARM64_DIR" -and $RemoteDir -eq "C:/AurefinTest") { $RemoteDir = $v }
        }
    }
}

if ([string]::IsNullOrWhiteSpace($TargetHost) -or [string]::IsNullOrWhiteSpace($User)) {
    Write-Error @"
Missing ARM64 SSH target. Pass -User <user> -TargetHost <ip> or create a gitignored .env.arm64 file:
  AUREFIN_ARM64_USER=your_user
  AUREFIN_ARM64_HOST=192.168.x.x
"@
    exit 1
}

$SshTarget = "$User@$TargetHost"
$PortableDir = Join-Path $RepoRoot "app-desktop\build\portable"
$PortableLib = Join-Path $PortableDir "lib"

if (-not $SkipBuild) {
    Write-Host "[1/4] Building portable cross-arch distribution..." -ForegroundColor Cyan
    Push-Location $RepoRoot
    try {
        & .\gradlew.bat :app-desktop:stagePortableDist
        if ($LASTEXITCODE -ne 0) { throw "Gradle build failed with exit code $LASTEXITCODE" }
    } finally {
        Pop-Location
    }
}

if (-not (Test-Path $PortableLib)) {
    throw "Portable distribution not found at $PortableLib. Run without -SkipBuild."
}

$RemoteWinDir = $RemoteDir.Replace("/", "\")

Write-Host "[2/4] Stopping running Aurefin instance (if any) and preparing $RemoteWinDir\lib on $SshTarget..." -ForegroundColor Cyan
$StopAndPrepScript = @"
Get-CimInstance Win32_Process -Filter "Name = 'java.exe' OR Name = 'javaw.exe'" | Where-Object { `$_.CommandLine -like '*dev.aurefin.desktop.MainKt*' } | ForEach-Object { Stop-Process -Id `$_.ProcessId -Force -ErrorAction SilentlyContinue }
New-Item -ItemType Directory -Force -Path '$RemoteWinDir\lib' | Out-Null
New-Item -ItemType Directory -Force -Path '$RemoteWinDir\native\win-arm64' | Out-Null
"@
$EncodedPrep = [Convert]::ToBase64String([System.Text.Encoding]::Unicode.GetBytes($StopAndPrepScript))
ssh $SshTarget "powershell -NoProfile -EncodedCommand $EncodedPrep"
if ($LASTEXITCODE -ne 0) { throw "SSH connection to $SshTarget failed." }

Write-Host "[3/4] Uploading launchers & JARs via SCP..." -ForegroundColor Cyan
scp (Join-Path $PortableDir "run-aurefin.bat") (Join-Path $PortableDir "build-aot-cache.bat") "${SshTarget}:${RemoteDir}/"
if ($LASTEXITCODE -ne 0) { throw "SCP upload of launch scripts failed." }

# Remove stale AOT cache whenever JARs change so JDK 25 never hits a classpath mismatch
ssh $SshTarget "if exist `"$RemoteWinDir\aurefin.aot`" del /f /q `"$RemoteWinDir\aurefin.aot`"" | Out-Null

if ($FullSync) {
    Write-Host "  -> Full sync of all runtime JARs (first-time or dependency update)..."
    scp -r "$PortableLib\*" "${SshTarget}:${RemoteDir}/lib/"
} else {
    Write-Host "  -> Fast incremental sync of Aurefin project JARs (use -FullSync on first run or after dependency changes)..."
    $projectJars = Get-ChildItem -Path $PortableLib -File | Where-Object {
        $_.Name -like "aurefin-*.jar" -or
        $_.Name -in @(
            "designsystem-0.1.0.jar",
            "database-0.1.0.jar",
            "image-0.1.0.jar",
            "jellyfin-0.1.0.jar",
            "player-mpv-0.1.0.jar",
            "login-0.1.0.jar",
            "home-0.1.0.jar",
            "library-0.1.0.jar",
            "detail-0.1.0.jar",
            "player-0.1.0.jar"
        )
    }
    if ($projectJars.Count -eq 0) {
        throw "No project JARs matched in $PortableLib"
    }
    $jarPaths = $projectJars | ForEach-Object { $_.FullName }
    scp @jarPaths "${SshTarget}:${RemoteDir}/lib/"
}
if ($LASTEXITCODE -ne 0) { throw "SCP upload failed." }

$Arm64NativeDir = Join-Path $PortableDir "native\win-arm64"
if ($FullSync -and (Test-Path (Join-Path $Arm64NativeDir "libmpv-2.dll"))) {
    Write-Host "  -> Syncing native ARM64 libmpv-2.dll..." -ForegroundColor Cyan
    scp (Join-Path $Arm64NativeDir "libmpv-2.dll") "${SshTarget}:${RemoteDir}/native/win-arm64/libmpv-2.dll"
    if ($LASTEXITCODE -ne 0) { throw "SCP upload of libmpv-2.dll failed." }
}

if ($TrainAot) {
    Write-Host "[4/5] Recording JDK 25 AOT Cache on $SshTarget (interactive task 'AurefinAotTrain' or direct)..." -ForegroundColor Cyan
    ssh $SshTarget "schtasks /Run /TN AurefinAotTrain"
    if ($LASTEXITCODE -ne 0) {
        Write-Warning "Scheduled task 'AurefinAotTrain' is not registered. Run $RemoteWinDir\build-aot-cache.bat once on the ARM64 desktop to record aurefin.aot."
    } else {
        Write-Host "  -> Waiting for AOT training run to finalize aurefin.aot (up to 50s)..." -ForegroundColor DarkCyan
        for ($i = 0; $i -lt 25; $i++) {
            Start-Sleep -Seconds 2
            $exists = ssh $SshTarget "if exist `"$RemoteWinDir\aurefin.aot`" echo READY"
            if ($exists -match "READY") {
                Write-Host "  -> aurefin.aot generated." -ForegroundColor Green
                break
            }
        }
    }
}

if ($Launch) {
    Write-Host "[4/4] Launching Aurefin via interactive desktop task 'AurefinTest' on $SshTarget..." -ForegroundColor Cyan
    ssh $SshTarget "schtasks /Run /TN AurefinTest"
    if ($LASTEXITCODE -ne 0) {
        Write-Warning "Scheduled task 'AurefinTest' failed or is not registered yet. Launch $RemoteWinDir\run-aurefin.bat directly on the ARM64 desktop."
    }
} else {
    Write-Host "[4/4] Done! Tip: run $RemoteWinDir\build-aot-cache.bat once on ARM64 to generate JDK 25 AOT cache, then launch $RemoteWinDir\run-aurefin.bat (or pass -TrainAot -Launch)." -ForegroundColor Green
}
