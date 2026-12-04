@echo off
rem 彩虹市：交通 · 线路图工具（Windows）
rem
rem 用法：
rem   caihong-transit.bat doctor
rem   caihong-transit.bat import-rmp "%USERPROFILE%\Downloads\city.json" --id egg-city
rem   caihong-transit.bat tool
rem
rem 游戏目录可以用环境变量指定：
rem   set CAIHONG_GAME_DIR=D:\mc\server

setlocal enabledelayedexpansion

set "DIR=%~dp0"
set "JAR="
for %%f in ("%DIR%caihongcity-transit-tool*.jar") do (
  if exist "%%f" set "JAR=%%f"
)

if "%JAR%"=="" (
  echo 找不到工具 jar（应该和本脚本放在同一目录） 1>&2
  exit /b 1
)

where java >nul 2>nul
if errorlevel 1 (
  echo 找不到 java，请先安装 JDK 17 或更高版本 1>&2
  exit /b 1
)

if not "%CAIHONG_GAME_DIR%"=="" (
  java -jar "%JAR%" --game-dir "%CAIHONG_GAME_DIR%" %*
) else (
  java -jar "%JAR%" %*
)

endlocal
