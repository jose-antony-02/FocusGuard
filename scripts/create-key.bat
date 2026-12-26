@echo off
rem Creates FocusGuard's permanent signing key. Run it once, then back the key up.
rem keytool asks for the password itself; it is not saved or shown anywhere.
setlocal
if not defined FOCUSGUARD_KEY set "FOCUSGUARD_KEY=%USERPROFILE%\FocusGuard-key\focusguard-release.jks"
if not defined JAVA_HOME set "JAVA_HOME=%ProgramFiles%\Android\Android Studio\jbr"

rem Replacing a key would mean nobody could update the app any more.
if exist "%FOCUSGUARD_KEY%" (
    echo A key already exists at "%FOCUSGUARD_KEY%". Nothing was changed.
    exit /b 1
)
if not exist "%JAVA_HOME%\bin\keytool.exe" (
    echo keytool was not found. Install Android Studio or set JAVA_HOME.
    exit /b 1
)
for %%F in ("%FOCUSGUARD_KEY%") do if not exist "%%~dpF" mkdir "%%~dpF"

echo Choose a strong password, at least 6 characters, and type it twice.
echo Nothing may appear while you type. That is normal.
"%JAVA_HOME%\bin\keytool.exe" -genkeypair -keystore "%FOCUSGUARD_KEY%" -storetype PKCS12 -alias focusguard -keyalg RSA -keysize 4096 -validity 10950 -dname "CN=FocusGuard"
if errorlevel 1 goto failed
if not exist "%FOCUSGUARD_KEY%" goto failed

echo.
echo Your key is ready: "%FOCUSGUARD_KEY%"
echo 1. Save the password in your password manager.
echo 2. Copy the key file somewhere safe that is not this PC.
echo Never upload the key or the password to GitHub, and never send them to anyone.
exit /b 0

:failed
echo The key was NOT created. Run this again.
exit /b 1
