@echo off
setlocal ENABLEDELAYEDEXPANSION
title Gatling Load Test Runner (Java 17)

echo.
echo ============================================================
echo                 GATLING LOAD TEST RUNNER
echo                    JAVA REQUIRED: 17
echo ============================================================
echo.

:: ============================================
:: CHECK JAVA INSTALLED
:: ============================================
echo Checking Java installation...
java -version > java_check.tmp 2>&1

if errorlevel 1 (
    echo ERROR: Java not found in PATH.
    echo Install Java 17 and try again.
    pause
    exit /b 1
)

:: ============================================
:: VALIDATE JAVA VERSION = 17
:: ============================================
set "JAVA_VERSION="
for /f "tokens=2 delims==" %%a in ('java -XshowSettings:properties -version 2^>^&1 ^| findstr "java.specification.version"') do (
    set "JAVA_VERSION=%%a"
)

if "!JAVA_VERSION!"=="" (
    echo ERROR: Could not detect Java version.
    pause
    exit /b 1
)

set "JAVA_VERSION=!JAVA_VERSION:.=!"
echo Java detected: !JAVA_VERSION!


if NOT "!JAVA_VERSION!"=="17" (
    echo.
    echo ERROR: Java 17 is required!
    echo You are using Java !JAVA_VERSION!
    echo.
    echo Fix:
    echo   - Install Java 17 (Temurin, Zulu, Oracle, etc.)
    echo   - Or set JAVA_HOME to Java 17
    echo.
    pause
    exit /b 1
)

echo Java 17 OK!
echo.

:: ============================================
:: CHECK MAVEN WRAPPER
:: ============================================
if not exist "mvnw.cmd" (
    echo ERROR: mvnw.cmd not found in this directory.
    pause
    exit /b 1
)

:: ============================================
:: LIST SIMULATIONS (CORRECT PATH)
:: ============================================
echo Searching for Gatling simulations...
set count=0

for /r "src\gatling\simulations" %%f in (*.scala) do (
    set /a count+=1
    set "SIM_FILE_!count!=%%f"
    set "SIM_NAME_!count!=%%~nf"
)

if %count%==0 (
    echo No simulations found in src\gatling\simulations
    pause
    exit /b 1
)

echo Found %count% simulation^(s^).
echo.
echo ========== Select the simulation ==========
for /l %%i in (1,1,%count%) do (
    echo   %%i^) !SIM_NAME_%%i!
)
echo.

set /p SIM_CHOICE=Enter simulation number:
set "SIM_NAME=!SIM_NAME_%SIM_CHOICE%!"

if "!SIM_NAME!"=="" (
    echo Invalid selection.
    pause
    exit /b 1
)

echo Selected simulation: !SIM_NAME!
echo.
set "SIM_FQN=!SIM_NAME!"
echo FULLY QUALIFIED: !SIM_FQN!
echo.

:: ============================================
:: LOAD PROFILES
:: ============================================
echo ========== Load Profile ==========
echo  1^) Load Test
echo  2^) Stress Test
echo  3^) Spike Test
echo  4^) Endurance Test
echo  5^) Custom values
echo.

set "USERS="
set "RAMP="
set "DURATION="

set /p PROFILE=Choose profile:

if "%PROFILE%"=="1" (
    set "USERS=200"
    set "RAMP=30"
    set "DURATION=60"
)

if "%PROFILE%"=="2" (
    set "USERS=500"
    set "RAMP=10"
    set "DURATION=120"
)

if "%PROFILE%"=="3" (
    set "USERS=1000"
    set "RAMP=2"
    set "DURATION=30"
)

if "%PROFILE%"=="4" (
    set "USERS=100"
    set "RAMP=60"
    set "DURATION=3600"
)

if "%PROFILE%"=="5" (
    set /p USERS=Concurrent users:
    set /p RAMP=Ramp-up seconds:
    set /p DURATION=Duration seconds:
)

if "!USERS!"=="" (
    echo ERROR: invalid profile selection.
    pause
    exit /b 1
)

echo.
echo Configured Load Profile:
echo   Users: !USERS!
echo   Ramp: !RAMP!
echo   Duration: !DURATION!
echo.

:: ============================================
:: LOGFILE
:: ============================================
set "LOGDIR=logs"
if not exist "%LOGDIR%" mkdir "%LOGDIR%"

set "LOGFILE=%LOGDIR%\gatling_%date:~-4%%date:~3,2%%date:~0,2%_%time:~0,2%%time:~3,2%.log"
set "LOGFILE=%LOGFILE: =0%"

echo Saving log to: %LOGFILE%
echo.

:: ============================================
:: CLEAN
:: ============================================
echo Cleaning project...
call mvnw.cmd clean > "%LOGFILE%" 2>&1

if %ERRORLEVEL% neq 0 (
    echo ERROR during clean. See %LOGFILE%
    pause
    exit /b 1
)

:: ============================================
:: BUILD
:: ============================================
echo Building project...
call mvnw.cmd package >> "%LOGFILE%" 2>&1

if %ERRORLEVEL% neq 0 (
    echo ERROR during build. See %LOGFILE%
    pause
    exit /b 1
)

:: ============================================
:: RUN SIMULATION
:: ============================================
echo Running Gatling simulation: !SIM_FQN!
echo.

call mvnw.cmd gatling:test ^
    -Dgatling.simulationClass=!SIM_FQN! ^
    -Dusers=!USERS! ^
    -Dramp=!RAMP! ^
    -Dduration=!DURATION! >> "%LOGFILE%" 2>&1

if %ERRORLEVEL% neq 0 (
    echo ERROR running simulation. See %LOGFILE%
    pause
    exit /b 1
)

:: ============================================
:: FINISHED
:: ============================================
echo.
echo ============================================================
echo               TEST FINISHED SUCCESSFULLY!
echo ============================================================
echo Reports: target\gatling\
echo Logs: %LOGFILE%
echo.

pause
exit /b 0
