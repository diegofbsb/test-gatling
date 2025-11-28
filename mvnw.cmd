@echo off
REM ================================================================
REM Maven Wrapper customizado com JAVA e MAVEN fixos
REM ================================================================

REM === CONFIGURAÇÃO DO JAVA (FIXO) ===
set "JAVA_HOME=C:\Users\re048323\.jdks\ms-17.0.17"
set "JAVA_EXE=%JAVA_HOME%\bin\java.exe"

if not exist "%JAVA_EXE%" (
    echo.
    echo ERRO: Java não encontrado em:
    echo   %JAVA_HOME%
    echo.
    exit /B 1
)

REM === CONFIGURAÇÃO DO MAVEN (FIXO) ===
set "MAVEN_HOME=C:\Users\re048323\.mvn\apache-maven-3.9.11"
set "MAVEN_BOOT=%MAVEN_HOME%\bin\mvn.cmd"

if not exist "%MAVEN_BOOT%" (
    echo.
    echo ERRO: Maven não encontrado em:
    echo   %MAVEN_HOME%
    echo.
    exit /B 1
)

REM ======================================================================
REM == SE NÃO RECEBER PARÂMETROS, EXECUTA CLEAN PACKAGE AUTOMATICAMENTE ==
REM ======================================================================

if "%~1"=="" (
    echo Nenhum comando informado. Executando automaticamente:
    echo     mvn clean package
    echo.
    "%MAVEN_BOOT%" clean package
    exit /B %ERRORLEVEL%
)

REM ================================================================
REM EXECUTAR O MAVEN DIRETO COM PARÂMETROS INFORMADOS
REM ================================================================

"%MAVEN_BOOT%" %*
exit /B %ERRORLEVEL%
