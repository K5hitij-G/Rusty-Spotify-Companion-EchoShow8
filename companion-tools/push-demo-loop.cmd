@echo off
setlocal
cd /d "%~dp0"
if not defined ADB set "ADB=adb"
set "DEST=/sdcard/Android/data/dev.rusty.app.companion/files/canvas"
"%ADB%" shell mkdir -p "%DEST%"
if errorlevel 1 exit /b 1
"%ADB%" push "demo-loop.mp4" "%DEST%/default.mp4"
if errorlevel 1 exit /b 1
echo Enable Video loops and animated artwork in Companion settings. Pause and resume Spotify to reload the clip.
