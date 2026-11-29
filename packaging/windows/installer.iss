; Inno Setup 6 script for audcalc.
; Run packaging\windows\build_windows.ps1 first: it fills dist\audcalc.
; The version is read from the VERSION file in the repository root.

#define VersionHandle FileOpen(SourcePath + "..\..\VERSION")
#define AppVersion FileRead(VersionHandle)
#expr FileClose(VersionHandle)
#define AppName "audcalc"
#define AppExe "audcalc.exe"

[Setup]
AppId={{B3D4E2A1-7C55-4F0B-9A55-2D1C6E8F4A10}
AppName={#AppName}
AppVersion={#AppVersion}
AppPublisher=audcalc
AppPublisherURL=https://github.com/arcalc/audcalc
AppSupportURL=https://github.com/arcalc/audcalc/issues
DefaultDirName={autopf}\{#AppName}
DefaultGroupName={#AppName}
DisableProgramGroupPage=yes
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir={#SourcePath}..\..\dist
OutputBaseFilename=audcalc-setup-{#AppVersion}
Compression=lzma2
SolidCompression=yes
WizardStyle=modern
UninstallDisplayIcon={app}\{#AppExe}

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"; Flags: unchecked

[Files]
Source: "{#SourcePath}..\..\dist\audcalc\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\{#AppName}"; Filename: "{app}\{#AppExe}"
Name: "{autodesktop}\{#AppName}"; Filename: "{app}\{#AppExe}"; Tasks: desktopicon

[Run]
Filename: "{app}\{#AppExe}"; Description: "{cm:LaunchProgram,{#AppName}}"; Flags: nowait postinstall skipifsilent
