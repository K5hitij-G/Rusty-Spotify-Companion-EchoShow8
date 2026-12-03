@echo off
setlocal
cd /d "%~dp0\.."
if not defined ADB set "ADB=adb"
if not exist "app\build\outputs\apk\debug\app-debug.apk" (
 echo Build the APK first using companion-tools\build-windows.cmd
 exit /b 1
)
"%ADB%" devices
"%ADB%" install -r "app\build\outputs\apk\debug\app-debug.apk"
if errorlevel 1 exit /b 1
"%ADB%" shell am start -n dev.rusty.app.companion/dev.rusty.app.HomeActivity
