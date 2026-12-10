@echo off
rem Lance Parcelle en local (Docker Desktop doit etre ouvert).
cd /d "%~dp0"
if not defined JAVA_HOME set "JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-21.0.13.10002-hotspot"
rem Java sous Windows ouvre des sockets locales dans un dossier temporaire au chemin court
for %%I in ("%USERPROFILE%\AppData\Local\Temp") do set "TMP_COURT=%%~sI"
set "JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=%TMP_COURT%"
docker compose up -d --wait
call "%~dp0mvnw.cmd" -q spring-boot:run
