@echo off
rem Starts the app against the MySQL instance named in .env, with the dev seed data
rem loaded so scripts\verify-api.mjs has accounts and appointments to check.
rem .env is git-ignored; scripts\mysql-provision.ps1 writes it. Works from any directory.

pushd "%~dp0.."
set "ROOT=%CD%"
popd

if not exist "%ROOT%\.env" (
    echo No .env in %ROOT%.
    echo Create the schema and credentials first:
    echo     powershell -NoProfile -ExecutionPolicy Bypass -File "%ROOT%\scripts\mysql-provision.ps1"
    exit /b 1
)

rem Load KEY=VALUE lines from .env into the environment, skipping comments.
for /f "usebackq tokens=1,* delims==" %%A in (`findstr /r /v "^#" "%ROOT%\.env"`) do set "%%A=%%B"

set "SPRING_PROFILES_ACTIVE=prod,dev"
echo Database: %DB_URL%  user: %DB_USERNAME%  profile: %SPRING_PROFILES_ACTIVE%

cd /d "%ROOT%"
mvn spring-boot:run
