#requires -Version 7.0
param(
  [string]$Device='emulator-5554',
  [string]$PgBin="$PSScriptRoot\..\..\..\MedCard-server\.local\pg\bin",
  [string]$Sdk="$env:LOCALAPPDATA\Android\Sdk",
  [string]$Jdk="$HOME\.gradle\jdks\jetbrains_s_r_o_-21-amd64-windows.2",
  [switch]$NoAndroid
)
$ErrorActionPreference='Stop'
$root=Split-Path $PSScriptRoot -Parent
$env:JAVA_HOME=$Jdk
$env:ANDROID_HOME=$Sdk
$adb=Join-Path $Sdk 'platform-tools\adb.exe'
if(!(Test-Path "$Jdk/bin/java.exe")){throw 'Укажите JDK 21 параметром -Jdk.'}
if(!(Test-Path "$PgBin/initdb.exe")){throw 'Укажите каталог bin PostgreSQL 17 параметром -PgBin.'}
if(!$NoAndroid -and ($Device -notmatch '^emulator-[0-9]+$' -or (& $adb -s $Device shell getprop sys.boot_completed) -ne '1')){throw 'Нужен запущенный эмулятор. Укажите его идентификатор через -Device.'}
foreach($port in 55457,18765){
 if([Net.NetworkInformation.IPGlobalProperties]::GetIPGlobalProperties().GetActiveTcpListeners().Port -contains $port){throw "Порт $port уже занят. Чужие процессы не остановлены."}
}
$t=Join-Path $env:LOCALAPPDATA ('MedCardDev\run07-'+[guid]::NewGuid().ToString('N'))
New-Item $t,"$t\android","$t\android\app","$t\server" -ItemType Directory|Out-Null
Write-Host "Результаты в $t"
$android=$root
$server=[IO.Path]::GetFullPath((Join-Path $root "..\..\MedCard-server"))
Copy-Item "$android\gradle","$android\gradle.properties","$android\gradlew.bat","$android\build.gradle","$android\settings.gradle" "$t\android" -Recurse
Copy-Item "$android\app\src" "$t\android\app" -Recurse
Copy-Item "$server\src","$server\build.gradle","$server\settings.gradle" "$t\server" -Recurse
$gradle="$t\android\gradlew.bat"
$dir="$t\android\app"
$build=(Get-Content "$android\app\build.gradle" -Raw).Replace("applicationId 'ru.practice.medcard'","applicationId 'ru.practice.medcard.qa'").Replace('/MedCardDev/build/android','/MedCardDev/'+(Split-Path $t -Leaf)+'/buildAndroid')
$build=$build -replace '(debug \{ buildConfigField [^\r\n]*?)cloud \?: "https://medcard-server.onrender.com"','$1"http://10.0.2.2:18765"'
if(!$build.Contains('http://10.0.2.2:18765') -or !$build.Contains("applicationId 'ru.practice.medcard.qa'")){throw 'Не удалось подготовить локальный APK.'}
Set-Content "$dir\build.gradle" $build
New-Item "$dir\src\debug\res\xml" -ItemType Directory -Force|Out-Null
'<manifest xmlns:android="http://schemas.android.com/apk/res/android"><application android:networkSecurityConfig="@xml/local_test"/></manifest>'|Set-Content "$dir\src\debug\AndroidManifest.xml"
'<network-security-config><base-config cleartextTrafficPermitted="false"/><domain-config cleartextTrafficPermitted="true"><domain>10.0.2.2</domain></domain-config></network-security-config>'|Set-Content "$dir\src\debug\res\xml\local_test.xml"
$env:DB_URL='jdbc:postgresql://127.0.0.1:55457/postgres'
$env:DB_USER='medcard'
$env:PORT='18765'
$env:DB_PASSWORD=[guid]::NewGuid().ToString('N')
$env:MEDCARD_TEST_PASSWORD=$env:DB_PASSWORD
$serverProcess=$null
$started=$false
try {
 $env:DB_PASSWORD|Set-Content "$t\init.key" -Encoding ascii
 & "$PgBin\initdb.exe" -D "$t\db" -U medcard --pwfile="$t\init.key" -A scram-sha-256 -E UTF8 --locale=C
 if($LASTEXITCODE){throw 'initdb'}
 Remove-Item -LiteralPath "$t\init.key"
 & "$PgBin\pg_ctl.exe" -D "$t\db" -l "$t\pg.log" -o "-h 127.0.0.1 -p 55457" -w start
 if($LASTEXITCODE){throw 'pg_ctl'}
 $started=$true
 & $gradle -p "$t\server" installDist
 if($LASTEXITCODE){throw 'installDist'}
 $serverProcess=Start-Process -FilePath "$Jdk\bin\java.exe" -ArgumentList "-Dserver.address=127.0.0.1 -cp ""$t\server\build\install\medcard-server\lib\*"" ru.practice.server.Server" -WorkingDirectory "$t\server" -WindowStyle Hidden -PassThru -RedirectStandardOutput "$t\server.log" -RedirectStandardError "$t\err.log"
 for($i=0;$i -lt 50;$i++){
  if($serverProcess.HasExited){throw "См. $t\server.log"}
  try{if((Invoke-WebRequest http://127.0.0.1:18765/records -SkipHttpErrorCheck -TimeoutSec 2).StatusCode -eq 401){break}}catch{}
  Start-Sleep 1
 }
 if($i -eq 50){throw 'Тестовый сервер не ответил.'}
 & $gradle -p "$t\server" test --rerun-tasks
 if($LASTEXITCODE){throw 'JUnit'}
 $count=0
 Get-ChildItem "$t\server\build\test-results\test\TEST-*.xml"|ForEach-Object {
  $suite=([xml](Get-Content -LiteralPath $_.FullName -Raw)).testsuite
  $count+=[int]$suite.tests
  if([int]$suite.skipped -gt 0){throw 'Есть пропущенные тесты.'}
 }
 if($count -ne 32){throw "Проверено $count вместо 32."}
 Write-Host "JUnit PASS ($count). $t\server\build\reports\tests\test\index.html"
 & "$server\records-test.ps1" *>&1|Tee-Object "$t\api.log"
 if(!$NoAndroid){
  & $gradle -p "$t\android" :app:assembleDebug :app:assembleDebugAndroidTest
  if($LASTEXITCODE){throw 'Android Gradle'}
  foreach($file in 'debug\app-debug.apk','androidTest\debug\app-debug-androidTest.apk'){
   & $adb -s $Device install -r -g "$t\buildAndroid\outputs\apk\$file"
   if($LASTEXITCODE){throw 'adb install'}
  }
  $result=& $adb -s $Device shell am instrument -w ru.practice.medcard.qa.test/ru.practice.medcard.NavigationTest
  $result|Tee-Object "$t\instrument.log"
  if(!($result -match 'RECORDS PASS')){throw 'Сценарий не завершён.'}
  & $adb -s $Device logcat -d -s MedCardQA:I|Tee-Object "$t\checks.log"
 }
} finally {
 if($serverProcess -and !$serverProcess.HasExited){$serverProcess.Kill();$serverProcess.WaitForExit()}
 if($started){& "$PgBin\pg_ctl.exe" -D "$t\db" -m fast -w stop}
 if(Test-Path "$t\init.key"){Remove-Item -LiteralPath "$t\init.key"}
 Remove-Item Env:\MEDCARD_TEST_PASSWORD,Env:\DB_PASSWORD -ErrorAction SilentlyContinue
}

