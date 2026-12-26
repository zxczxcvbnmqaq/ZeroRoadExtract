@echo off
chcp 65001 >nul
set CORE_JAR=%~1
if "%CORE_JAR%"=="" set CORE_JAR=libs\LegacyNukkit.jar
if not exist "%CORE_JAR%" (
  echo 用法: build.bat ^<LegacyNukkit核心JAR路径^>
  echo 示例: build.bat LegacyNukkit-Java26.jar
  exit /b 1
)
if exist build\classes rmdir /s /q build\classes
mkdir build\classes
if not exist release mkdir release
javac --release 17 -encoding UTF-8 -cp "%CORE_JAR%" -d build\classes src\main\java\com\zeroroad\extract\*.java
copy /y src\main\resources\plugin.yml build\classes\ >nul
copy /y src\main\resources\config.yml build\classes\ >nul
jar cf release\ZeroRoadExtract-2.1.0.jar -C build\classes .
echo 构建完成: release\ZeroRoadExtract-2.1.0.jar
