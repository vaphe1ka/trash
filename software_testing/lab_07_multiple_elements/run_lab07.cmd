@echo off
setlocal
cd /d "%~dp0"
powershell -NoProfile -Command "$ErrorActionPreference='Stop'; if (-not $env:JAVA_HOME -and -not (Get-Command javac -ErrorAction SilentlyContinue)) { $jdk=Get-ChildItem (Join-Path $HOME '.jdks') -Directory -ErrorAction SilentlyContinue | Where-Object { Test-Path (Join-Path $_.FullName 'bin\javac.exe') } | Sort-Object LastWriteTime -Descending | Select-Object -First 1; if ($jdk) { $env:JAVA_HOME=$jdk.FullName } }; $c=Get-Credential -UserName 'admin' -Message 'Enter your local Litecart administrator credentials'; if (-not $c) { exit 1 }; $env:LITECART_ADMIN_USER=$c.UserName; $env:LITECART_ADMIN_PASSWORD=$c.GetNetworkCredential().Password; try { & '.\mvnw.cmd' test; exit $LASTEXITCODE } finally { Remove-Item Env:LITECART_ADMIN_PASSWORD -ErrorAction SilentlyContinue }"
exit /b %ERRORLEVEL%
