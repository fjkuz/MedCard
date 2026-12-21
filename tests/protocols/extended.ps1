# PowerShell 7. Запускать только с одноразовой локальной базой.
$ErrorActionPreference='Stop'
function Check-Case($condition,$name) {
    if(!$condition){throw $name}
    Write-Output "$name PASS"
}
function Send-Local($path,$body,$expected=200,$auth=$token){
    $arg=@{Uri="http://127.0.0.1:18765$path";SkipHttpErrorCheck=$true}
    if($auth){$arg.Headers=@{Authorization="Bearer $auth"}}
    if($body){$arg.Method='Post';$arg.Body=($body|ConvertTo-Json);$arg.ContentType='application/json; charset=utf-8'}
    $r=Invoke-WebRequest @arg
    if($r.StatusCode -ne $expected){throw "$path $($body.action) expected $expected got $($r.StatusCode)"}
    Write-Host "$path $($body.action) HTTP $expected"
    if($r.Content){return ($r.Content|ConvertFrom-Json)}
}
$token=''
$login='trial'+([guid]::NewGuid().ToString() -replace '[^a-f]','')
$pass=[guid]::NewGuid().ToString('N')+[guid]::NewGuid().ToString('N')
$reg=@{login=$login;name='Мария';password='x'*7}
foreach($n in 7,51){$reg.password=$pass.Substring(0,$n);$null=Send-Local '/auth/register' $reg 400}
$reg.password=$pass.Substring(0,50)
$r=Send-Local '/auth/register' $reg 201
$token=$r.token
Check-Case ($r.account.name -eq 'Мария' -and $token) 'password 7/51/50'
$null=Send-Local '/auth/register' $reg 409
$null=Send-Local '/auth/login' @{login=$login;password='incorrect'} 401
$other=Send-Local '/auth/register' @{login=$login+'a';name='Анна';password=$pass.Substring(0,8)} 201
$null=Send-Local '/me/credentials' @{current=$reg.password;login=$login+'a'} 409
$null=Send-Local '/me/credentials' @{current=$reg.password;password=$pass.Substring(0,51)} 400
$null=Send-Local '/me/credentials' @{current=$reg.password;password=$pass.Substring(0,8)} 204
$r=Send-Local '/auth/login' @{login=$login;password=$pass.Substring(0,8)}
$token=$r.token
$r=Send-Local '/me/name' @{name='Тест'}
Check-Case ($r.name -eq 'Тест') 'rename and sign in at length 8'
$now=[TimeZoneInfo]::ConvertTimeBySystemTimeZoneId([datetime]::UtcNow,'Russian Standard Time')
$m=(Send-Local '/records' @{action='medicine';name='Пример 1';type='Таблетки';description='Пробная запись'}).saved
foreach($delta in -14,-15,60){
 $stamp=$now.AddMinutes($delta).ToString('yyyy-MM-ddTHH:mm')
 $r=Send-Local '/records' @{action='schedule';id=$m;time=$stamp;dose=1;unit='шт.'}
 $i=$r.saved
 $row=$r.intakes|Where-Object id -eq $i
 Write-Output "delta=$delta time=$stamp status=$($row.status) reviewed=$($row.reviewed)"
 if($delta -eq -14){
    Check-Case ($row.status -eq 'planned') '14 minutes'
    $r=Send-Local '/records' @{action='snooze';id=$i}
    $row=$r.intakes|Where-Object id -eq $i
    Write-Output "time=$($row.time) postponed=$($row.postponed) now=$($now.ToString('s'))"
    Check-Case ($row.time -eq $stamp -and [math]::Abs(([datetime]$row.postponed-$now).TotalSeconds-900) -lt 6) 'snooze 15 minutes'
 }elseif($delta -eq -15){
    Check-Case ($row.status -eq 'missed' -and !$row.reviewed) '15 minutes'
 }else{
    $null=Send-Local '/records' @{action='mark';id=$i;status='missed'} 404
 }
}
$null=Send-Local '/records' @{action='visit';specialist=' ';time=$stamp} 400
$v=(Send-Local '/records' @{action='visit';specialist='Терапевт';institution='Поликлиника';reason='Осмотр';time=$now.AddDays(-1).ToString('yyyy-MM-ddTHH:mm')}).saved
$r=Send-Local '/records' @{action='result';status='missed';id=$v}
Check-Case ($r.visits[0].status -eq 'missed') 'visit missed'
$r=Send-Local '/records' @{action='course';medicine=$m;dose=1;unit='шт.';times='08:00,20:00';start='2026-12-14';frequency='daily';duration='days';days=10;visitId=$v;note='Назначение'}
$cid=$r.saved
$events=@($r.intakes|Where-Object course -eq $cid)
Check-Case ($events.Count -eq 20 -and $events[0].time -eq '2026-12-14T08:00' -and $events[-1].time -eq '2026-12-23T20:00') '20 intakes 14 to 23 December'
$r=Send-Local '/records' @{action='deleteVisit';id=$v}
$c=$r.courses|Where-Object id -eq $cid
Check-Case ($c -and !$c.visit -and !$c.instructions -and $c.total -eq 20) 'unlink'
$r=Send-Local '/records' @{action='finishCourse';id=$cid}
$left=@($r.intakes|Where-Object course -eq $cid)
Check-Case ($left.Count -gt 0 -and $left.Count -lt 20 -and [datetime]$left[-1].time -le $now) 'finish history'
Write-Output "retained=$($left.Count)"
$r=Send-Local '/records' @{action='deleteCourse';id=$cid}
Check-Case ($r.courses.Count -eq 3 -and $r.meds.Count -eq 1) 'other courses retained'
$r=Send-Local '/records' $null 200 $other.token
Check-Case (($r.courses.Count+$r.intakes.Count+$r.meds.Count+$r.visits.Count) -eq 0) 'other user empty'
'EXTENDED PASS'
