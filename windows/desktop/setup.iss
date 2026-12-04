[Setup]
AppId=STC.SurroundLink
AppName=SurroundLink by STC
AppVersion=0.3.0
AppPublisher=Shardul Technologies Corporation
DefaultDirName={localappdata}\Programs\STC\SurroundLink
PrivilegesRequired=lowest
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
OutputDir=..\build\distribution
OutputBaseFilename=SurroundLink-Setup-x64
SetupIconFile=..\build\SurroundLink.ico
Compression=lzma2
SolidCompression=yes
UninstallDisplayIcon={app}\SurroundLink.exe
[Files]
Source: "..\build\product\*"; DestDir: "{app}"; Flags: recursesubdirs createallsubdirs ignoreversion
[Icons]
Name: "{userprograms}\SurroundLink by STC"; Filename: "{app}\SurroundLink.exe"
[Run]
Filename: "{app}\SurroundLink.exe"; Description: "Open SurroundLink"; Flags: postinstall nowait skipifsilent
