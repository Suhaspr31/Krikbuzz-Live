@REM Apache Maven Wrapper (Windows bootstrap)
@echo off
setlocal
set "MAVEN_VERSION=3.9.12"
set "MAVEN_HOME=%USERPROFILE%\.m2\wrapper\dists\apache-maven-%MAVEN_VERSION%-bin\krikbuzz"
if exist "%MAVEN_HOME%\bin\mvn.cmd" goto run_maven
set "MAVEN_ZIP=%TEMP%\apache-maven-%MAVEN_VERSION%-bin.zip"
set "MAVEN_URL=https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/%MAVEN_VERSION%/apache-maven-%MAVEN_VERSION%-bin.zip"
echo Downloading Apache Maven %MAVEN_VERSION% for Maven Wrapper...
powershell -NoProfile -ExecutionPolicy Bypass -Command "$ProgressPreference='SilentlyContinue'; Invoke-WebRequest -UseBasicParsing -Uri '%MAVEN_URL%' -OutFile '%MAVEN_ZIP%'"
if errorlevel 1 exit /b 1
if not exist "%MAVEN_HOME%" mkdir "%MAVEN_HOME%"
powershell -NoProfile -ExecutionPolicy Bypass -Command "Expand-Archive -Force '%MAVEN_ZIP%' '%TEMP%\krikbuzz-maven-unpack'"
if errorlevel 1 exit /b 1
for /d %%D in ("%TEMP%\krikbuzz-maven-unpack\apache-maven-%MAVEN_VERSION%") do xcopy /E /I /Y "%%D\*" "%MAVEN_HOME%\" >nul
if errorlevel 1 exit /b 1
:run_maven
call "%MAVEN_HOME%\bin\mvn.cmd" %*
exit /b %ERRORLEVEL%
