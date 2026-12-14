Unicode true
Name "LorMusic"
OutFile "windows/LorMusic.exe"
Icon "lormusic.ico"
RequestExecutionLevel user
SilentInstall silent
AutoCloseWindow true
!include "FileFunc.nsh"
VIProductVersion "1.9.0.1"
VIAddVersionKey "ProductName" "LorMusic"
VIAddVersionKey "FileDescription" "LorMusic Player"
VIAddVersionKey "FileVersion" "1.9.0.1"
VIAddVersionKey "LegalCopyright" "LorMusic contributors"
Section
 ${GetParameters} $0
 SetOutPath "$EXEDIR"
 ClearErrors
 Exec '"$EXEDIR\runtime\bin\javaw.exe" "-Dlormusic.home=$EXEDIR" "-Dcompose.application.resources.dir=$EXEDIR" "-Djna.library.path=$EXEDIR\vlc" "-Dfile.encoding=UTF-8" -Xmx1024m -cp "$EXEDIR\app\*" com.lormusic.desktop.MainKt $0'
 IfErrors 0 +3
 SetErrorLevel 1
 MessageBox MB_OK|MB_ICONSTOP "LorMusic could not start its Java runtime. Reinstall LorMusic in a writable folder."
SectionEnd
