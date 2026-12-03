@echo off
setlocal
pushd "%~dp0.." || exit /b 1
if not defined CRM_IGNITE_VOLUME set "CRM_IGNITE_VOLUME=djc-crm-ignite-data"
for %%V in ("%CRM_IGNITE_VOLUME%" "%CRM_IGNITE_VOLUME%-admin" "%CRM_IGNITE_VOLUME%-app") do (
  docker volume create "%%~V" >nul
  if errorlevel 1 (
    popd
    exit /b 1
  )
)
docker compose -f docker-compose.yml -f docker-compose.ignite.yml up -d --build %*
set "status=%ERRORLEVEL%"
popd
exit /b %status%
