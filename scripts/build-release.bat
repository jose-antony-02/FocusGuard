@echo off
rem Tests and builds the release APK, then signs it with FocusGuard's permanent key.
rem apksigner asks for the password itself; it is not saved or shown anywhere.
setlocal
if not defined FOCUSGUARD_KEY set "FOCUSGUARD_KEY=%USERPROFILE%\FocusGuard-key\focusguard-release.jks"
if not defined JAVA_HOME set "JAVA_HOME=%ProgramFiles%\Android\Android Studio\jbr"
if not defined ANDROID_HOME set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
set "SIGNER=%ANDROID_HOME%\build-tools\35.0.0\apksigner.bat"
set "OUT=%~dp0..\app\build\outputs\apk\release"

if not exist "%FOCUSGUARD_KEY%" (
    echo There is no key at "%FOCUSGUARD_KEY%". Run create-key.bat first.
    exit /b 1
)
if not exist "%SIGNER%" (
    echo apksigner was not found. Install Android SDK Build-Tools 35.0.0.
    exit /b 1
)

pushd "%~dp0.."
call .\gradlew.bat testDebugUnitTest assembleRelease
set "RESULT=%ERRORLEVEL%"
popd
if not "%RESULT%"=="0" (
    echo The build failed, so nothing was signed.
    exit /b 1
)

if exist "%OUT%\FocusGuard.apk" del "%OUT%\FocusGuard.apk"
call "%SIGNER%" sign --ks "%FOCUSGUARD_KEY%" --ks-key-alias focusguard --out "%OUT%\FocusGuard.apk" "%OUT%\app-release-unsigned.apk"
if errorlevel 1 goto failed
call "%SIGNER%" verify --print-certs "%OUT%\FocusGuard.apk"
if errorlevel 1 goto failed

echo.
echo Ready to share: "%OUT%\FocusGuard.apk"
exit /b 0

:failed
echo Signing failed. Check the password and run this again.
exit /b 1
