@echo off
setlocal
set "sdk=%LOCALAPPDATA%\Android\Sdk"
set "adb=%sdk%\platform-tools\adb.exe"
if not exist "%adb%" goto fail
call :findphone
if defined phone goto ready
echo Starting MedCard. Please wait for Android...
start "" "%sdk%\emulator\emulator.exe" -avd MedCard -no-snapshot -no-boot-anim -dns-server 1.1.1.1,1.0.0.1
for /L %%i in (1,1,100) do (
 timeout /t 2 /nobreak >nul
 call :findphone
 if defined phone goto ready
)
goto fail
:findphone
set "phone="
for /f "tokens=1,2" %%a in ('"%adb%" devices') do if "%%b"=="device" call :check %%a
exit /b
:check
echo %1| findstr /b "emulator-" >nul || exit /b
"%adb%" -s %1 emu avd name 2>nul | findstr /x "MedCard" >nul || exit /b
"%adb%" -s %1 shell getprop sys.boot_completed 2>nul | findstr /b "1" >nul || exit /b
set "phone=%1"
exit /b
:ready
"%adb%" -s %phone% shell input keyevent 82
"%adb%" -s %phone% shell pm path ru.practice.medcard | findstr "package:" >nul
if errorlevel 1 (
 "%adb%" -s %phone% install -r "%~dp0MedCard\MedCard-cloud.apk" || goto fail
)
"%adb%" -s %phone% shell am start -W -n ru.practice.medcard/.MainActivity || goto fail
exit /b 0
:fail
echo Could not launch MedCard. Check Android Studio Device Manager.
pause
exit /b 1
