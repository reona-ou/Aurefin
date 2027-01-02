param(
    [string]$AppRoot = "",
    [int]$RecordTimeoutSec = 120,
    [int]$CreateTimeoutSec = 60
)

$ErrorActionPreference = "Stop"

if ([string]::IsNullOrWhiteSpace($AppRoot)) {
    # Default layout: <AppRoot>\app\resources\build-aot-cache.ps1
    $AppRoot = (Resolve-Path (Join-Path $PSScriptRoot "..\..")).Path
} else {
    $AppRoot = (Resolve-Path $AppRoot).Path
}

$AppDir = Join-Path $AppRoot "app"
$MainExe = Join-Path $AppRoot "Aurefin.exe"
$MainCfg = Join-Path $AppDir "Aurefin.cfg"
if (-not (Test-Path -LiteralPath $MainExe) -or -not (Test-Path -LiteralPath $MainCfg)) {
    exit 0
}

$TrainExe = Join-Path $AppRoot "Aurefin-aot-train.exe"
$TrainCfg = Join-Path $AppDir "Aurefin-aot-train.cfg"
$ConfPath = Join-Path $AppDir "aurefin.aotconf"
$TmpAotPath = Join-Path $AppDir "aurefin.aot.tmp"
$FinalAotPath = Join-Path $AppDir "aurefin.aot"

function Stop-AotTrainerProcesses {
    param([int]$RootPid = 0)
    if ($RootPid -gt 0) {
        try {
            & taskkill.exe /F /T /PID $RootPid 2>$null | Out-Null
        } catch {}
    }
    try {
        & taskkill.exe /F /T /IM Aurefin-aot-train.exe 2>$null | Out-Null
    } catch {}
    # Give Windows a brief beat to release the image section handle before deleting the temp .exe
    for ($i = 0; $i -lt 15; $i++) {
        if (-not (Get-Process -Name "Aurefin-aot-train" -ErrorAction SilentlyContinue)) {
            break
        }
        Start-Sleep -Milliseconds 100
    }
}

function Invoke-WithTimeout {
    param(
        [string]$FilePath,
        [int]$TimeoutSec
    )
    $proc = Start-Process -FilePath $FilePath -WorkingDirectory $AppRoot -WindowStyle Hidden -PassThru
    try {
        if (-not $proc.WaitForExit($TimeoutSec * 1000)) {
            Stop-AotTrainerProcesses -RootPid $proc.Id
            return -1
        }
        return $proc.ExitCode
    } finally {
        $proc.Dispose()
    }
}

try {
    # Ensure no previous background trainer (jpackage stub + child JVM) is still holding temp files.
    Stop-AotTrainerProcesses

    # Base config copied verbatim from Aurefin.cfg (same classpath & JVM flags), minus AOT flags
    # which cannot coexist with -XX:AOTMode=record.
    $BaseLines = Get-Content -LiteralPath $MainCfg | Where-Object {
        $t = $_.Trim()
        -not ($t.StartsWith("java-options=-XX:AOTMode=") -or
              $t.StartsWith("java-options=-XX:AOTCache=") -or
              $t.StartsWith("java-options=-XX:AOTCacheOutput=") -or
              $t.StartsWith("java-options=-XX:AOTConfiguration=") -or
              $t.StartsWith("java-options=-Xlog:aot="))
    }

    $Utf8NoBom = New-Object System.Text.UTF8Encoding($false)
    Copy-Item -LiteralPath $MainExe -Destination $TrainExe -Force
    Remove-Item -LiteralPath $ConfPath, $TmpAotPath -Force -ErrorAction SilentlyContinue

    # Step 1: Record AOT configuration in isolated mode (in-memory DB, offscreen window, zero network)
    $RecordLines = New-Object System.Collections.Generic.List[string]
    foreach ($line in $BaseLines) { $RecordLines.Add($line) }
    $RecordLines.Add("java-options=-XX:AOTMode=record")
    $RecordLines.Add('java-options=-XX:AOTConfiguration=$APPDIR/aurefin.aotconf')
    $RecordLines.Add("java-options=-Daurefin.aot.trainingMode=true")
    $RecordLines.Add("java-options=-Daurefin.aot.trainingExitMs=600")
    [System.IO.File]::WriteAllText($TrainCfg, ($RecordLines -join "`r`n") + "`r`n", $Utf8NoBom)

    $rc1 = Invoke-WithTimeout -FilePath $TrainExe -TimeoutSec $RecordTimeoutSec
    if ($rc1 -ne 0 -or -not (Test-Path -LiteralPath $ConfPath)) {
        exit 0
    }

    # Step 2: Assemble final AOT cache from recorded configuration (exits without entering main())
    $CreateLines = New-Object System.Collections.Generic.List[string]
    foreach ($line in $BaseLines) { $CreateLines.Add($line) }
    $CreateLines.Add("java-options=-XX:AOTMode=create")
    $CreateLines.Add('java-options=-XX:AOTConfiguration=$APPDIR/aurefin.aotconf')
    $CreateLines.Add('java-options=-XX:AOTCache=$APPDIR/aurefin.aot.tmp')
    [System.IO.File]::WriteAllText($TrainCfg, ($CreateLines -join "`r`n") + "`r`n", $Utf8NoBom)

    $rc2 = Invoke-WithTimeout -FilePath $TrainExe -TimeoutSec $CreateTimeoutSec
    if ($rc2 -eq 0 -and (Test-Path -LiteralPath $TmpAotPath) -and (Get-Item -LiteralPath $TmpAotPath).Length -gt 1MB) {
        Move-Item -LiteralPath $TmpAotPath -Destination $FinalAotPath -Force
    }
} catch {
    # Never fail installation if AOT cache generation cannot complete (e.g., locked file or headless session)
    exit 0
} finally {
    Stop-AotTrainerProcesses
    Remove-Item -LiteralPath $TrainExe, $TrainCfg, $ConfPath, $TmpAotPath -Force -ErrorAction SilentlyContinue
}
