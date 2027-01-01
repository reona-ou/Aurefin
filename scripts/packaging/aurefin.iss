; Aurefin Windows Installer Script (Inno Setup 6)
; Packages the self-contained app-image produced by `:app-desktop:createReleaseDistributable`.
;
; Required /D defines passed by scripts/package-release.ps1:
;   AppVersion          e.g. 0.2.0
;   TargetArch          x64 | arm64
;   SourceDir           path to app-desktop\build\compose\binaries\main-release\app\Aurefin
;   OutputDir           path to output directory for the compiled .exe
;   OutputBaseFilename  e.g. Aurefin-0.2.0-win-x64
;   IconFile            path to app-desktop\icons\aurefin.ico
;   LicenseFile         path to LICENSE

#ifndef AppVersion
  #define AppVersion "0.1.0"
#endif

#ifndef TargetArch
  #define TargetArch "x64"
#endif

#ifndef SourceDir
  #define SourceDir "..\..\app-desktop\build\compose\binaries\main-release\app\Aurefin"
#endif

#ifndef OutputDir
  #define OutputDir "..\..\build\release\installer"
#endif

#ifndef OutputBaseFilename
  #define OutputBaseFilename "Aurefin-" + AppVersion + "-win-" + TargetArch
#endif

#ifndef IconFile
  #define IconFile "..\..\app-desktop\icons\aurefin.ico"
#endif

#ifndef LicenseFile
  #define LicenseFile "..\..\LICENSE"
#endif

#define AppName "Aurefin"
#define AppPublisher "Aurefin"
#define AppURL "https://github.com/reona-ou/Aurefin"
#define AppExeName "Aurefin.exe"

[Setup]
; Keep the same UUID previously used as jpackage upgradeUuid for consistent identity
AppId={{8d3d4a26-2d2b-47c3-9f25-3c3d0e6a41c2}
AppName={#AppName}
AppVersion={#AppVersion}
AppVerName={#AppName} {#AppVersion}
AppPublisher={#AppPublisher}
AppPublisherURL={#AppURL}
AppSupportURL={#AppURL}/issues
AppUpdatesURL={#AppURL}/releases
DefaultDirName={autopf}\{#AppName}
DefaultGroupName={#AppName}
DisableProgramGroupPage=auto
LicenseFile={#LicenseFile}
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
OutputDir={#OutputDir}
OutputBaseFilename={#OutputBaseFilename}
SetupIconFile={#IconFile}
UninstallDisplayIcon={app}\{#AppExeName}
UninstallDisplayName={#AppName}
Compression=lzma2/ultra64
SolidCompression=yes
WizardStyle=modern
CloseApplications=yes
RestartApplications=no
UsePreviousAppDir=yes
UsePreviousGroup=yes
UsePreviousTasks=yes

#if TargetArch == "arm64"
ArchitecturesAllowed=arm64
ArchitecturesInstallIn64BitMode=arm64
#else
  #if VER >= 0x06030000
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
  #else
ArchitecturesAllowed=x64
ArchitecturesInstallIn64BitMode=x64
  #endif
#endif

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"
Name: "japanese"; MessagesFile: "compiler:Languages\Japanese.isl"
#if FileExists(AddBackslash(CompilerPath) + "Languages\ChineseSimplified.isl")
Name: "chinesesimplified"; MessagesFile: "compiler:Languages\ChineseSimplified.isl"
#endif

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"; Flags: unchecked

[InstallDelete]
; Clean stale versioned JARs and cross-arch native binaries/ICU data from prior installations on upgrade
Type: files; Name: "{app}\app\*.jar"
Type: files; Name: "{app}\app\resources\native\*\*.dll"
Type: files; Name: "{app}\app\resources\native\*\icudtl.dat"

[Files]
Source: "{#SourceDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{autoprograms}\{#AppName}"; Filename: "{app}\{#AppExeName}"
Name: "{autodesktop}\{#AppName}"; Filename: "{app}\{#AppExeName}"; Tasks: desktopicon

[Run]
; Interactive install: offer launch checkbox on finish page
Filename: "{app}\{#AppExeName}"; Description: "{cm:LaunchProgram,{#StringChange(AppName, '&', '&&')}}"; Flags: nowait postinstall skipifsilent
; Silent in-app update (/SILENT only; never /VERYSILENT): relaunch Aurefin automatically after upgrade
Filename: "{app}\{#AppExeName}"; Flags: nowait postinstall skipifnotsilent; Check: ShouldRelaunchAfterSilentInstall

[Code]
function IsVerySilent: Boolean;
var
  I: Integer;
begin
  Result := False;
  for I := 1 to ParamCount do
  begin
    if CompareText(ParamStr(I), '/VERYSILENT') = 0 then
    begin
      Result := True;
      Exit;
    end;
  end;
end;

function ShouldRelaunchAfterSilentInstall: Boolean;
begin
  Result := WizardSilent and (not IsVerySilent);
end;
