@echo off
cd /d "%~dp0"
for /f "tokens=2 delims==" %%i in ('java -XshowSettings:properties -version 2^>^&1 ^| findstr /c:"java.home"') do set "JH=%%i"
set "JH=%JH:~1%"
if not exist "%JH%\bin\jpackage.exe" echo No jpackage in "%JH%". Install JDK 14 or newer. && goto fail
set "PATH=%JH%\bin;%PATH%"
if exist build rmdir /s /q build
mkdir build\input
javac -d build\out *.java || goto fail
if exist icon.png copy /y icon.png build\out >nul
set "ICON="
if exist icon.ico set "ICON=--icon icon.ico"
jar --create --file build\input\LoreBible.jar --main-class LoreBible -C build\out . || goto fail
jpackage --type app-image --name LoreBible --input build\input --main-jar LoreBible.jar --dest build\app %ICON% || goto fail
powershell -NoProfile -Command "Compress-Archive -Path 'build\app\LoreBible' -DestinationPath 'LoreBible.zip' -Force" || goto fail
echo.
echo Done. Send LoreBible.zip to your sister.
pause
exit /b 0
:fail
echo.
echo Build failed. Copy the error above.
pause
exit /b 1
