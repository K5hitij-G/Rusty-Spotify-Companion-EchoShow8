@echo off
setlocal
cd /d "%~dp0\.."
if not defined JAVA_HOME if exist "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe" set "JAVA_HOME=%ProgramFiles%\Android\Android Studio\jbr"
if not defined ANDROID_HOME if exist "%LOCALAPPDATA%\Android\Sdk" set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
if not defined ANDROID_HOME if defined ANDROID_SDK_ROOT set "ANDROID_HOME=%ANDROID_SDK_ROOT%"
if not defined ANDROID_HOME if not exist local.properties (
 echo Android SDK not located. Install Android Studio and API 36 via SDK Manager first.
 exit /b 1
)
call gradlew.bat :app:assembleDebug --stacktrace
if errorlevel 1 exit /b 1
if not exist "app\build\outputs\apk\debug\app-debug.apk" (
 echo APK not found. Check Gradle output.
 exit /b 1
)
echo APK: %CD%\app\build\outputs\apk\debug\app-debug.apk
exit /b 0
