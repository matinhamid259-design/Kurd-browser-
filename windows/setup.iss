#ifndef MyAppVersion
  #define MyAppVersion "1.8"
#endif
#ifndef PublishDir
  #define PublishDir "publish\win-x64"
#endif
#ifndef OutputDir
  #define OutputDir "..\release-files"
#endif
#ifndef OutputBaseName
  #define OutputBaseName "KURD-Browser-v" + MyAppVersion + "-windows-x64-setup"
#endif

[Setup]
AppId={{8B14551F-D491-4BE6-95B7-D91DB1F63552}
AppName=KURD Browser
AppVersion={#MyAppVersion}
AppVerName=KURD Browser {#MyAppVersion}
AppPublisher=KURD Browser
DefaultDirName={autopf}\KURD Browser
DefaultGroupName=KURD Browser
DisableProgramGroupPage=yes
AllowNoIcons=yes
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
MinVersion=10.0.17763
#if VER >= 0x06030000
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
#else
ArchitecturesAllowed=x64
ArchitecturesInstallIn64BitMode=x64
#endif
OutputDir={#OutputDir}
OutputBaseFilename={#OutputBaseName}
SetupIconFile=Assets\KurdBrowser.ico
UninstallDisplayIcon={app}\KurdBrowser.exe
UninstallDisplayName=KURD Browser
Compression=lzma2/normal
SolidCompression=yes
WizardStyle=modern
CloseApplications=yes
RestartApplications=no

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"

[Files]
Source: "{#PublishDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{autoprograms}\KURD Browser"; Filename: "{app}\KurdBrowser.exe"
Name: "{autodesktop}\KURD Browser"; Filename: "{app}\KurdBrowser.exe"; Tasks: desktopicon

[Run]
Filename: "{app}\KurdBrowser.exe"; Description: "{cm:LaunchProgram,KURD Browser}"; Flags: nowait postinstall skipifsilent
