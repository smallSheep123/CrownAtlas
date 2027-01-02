param([string[]]$Section,[string[]]$Order)
$ErrorActionPreference='Stop'
$id='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
$shots=foreach($n in 'road','ridge','file','watch','fight','return','rider','offer','paid','done'){"regional_sheaf_ride_$n"}
$a=@($Section -cmatch '^\[ATLAS\] (SHEAF_SOLD|SHEAF_RIDE_(OUT|MID|FILE|END|UNIT|DEAL)|REGIONAL_SHEAF_RIDE_OK) ')
$call=@($Section -cmatch '^\[ATLAS\] SHEAF_RIDE_CALL ')
$ridge=@($Section -cmatch '^\[ATLAS\] SHEAF_RIDE_RIDGE ')
if ($Order.Count -ne 27 -or ($Order[17..26] -join ',') -cne ($shots -join ',') -or
    $a.Count -ne 11 -or $call.Count -ne 1 -or $ridge.Count -ne 1 -or
    @($Section -cmatch '^\[ATLAS\] .*(_FIXTURE |fixture=true|skip=[1-9])').Count -gt 0 -or
    $a[0] -cnotmatch " SHEAF_SOLD horse=($id) ") {throw 'Missing natural merchant day'}
$horseId=$Matches[1]
if ($a[1] -cnotmatch " SHEAF_RIDE_OUT horse=$horseId at=(\d+) silver=0 arrows=12 feet=") {throw 'Not the original mount'}
$start=[long]$Matches[1]
if ($a[2] -cnotmatch ' SHEAF_RIDE_MID t=(\d+) ridden=([\d.]+)$' -or [double]$Matches[2] -lt 1000 -or
    [long]$Matches[1] -le $start -or
    $ridge[0] -cnotmatch ' SHEAF_RIDE_RIDGE from=(\d+) to=(\d+) feet=' -or
    [long]$Matches[1] -lt $start+3000 -or [long]$Matches[2] -lt [long]$Matches[1] -or
    [long]$Matches[2] -lt 16400 -or
    $call[0] -cnotmatch " SHEAF_RIDE_CALL batch=($id) at=16400 war=17400 rider=") {throw 'Wrong march or time jump'}
$batchId=$Matches[1]
if ($a[3] -cnotmatch ' SHEAF_RIDE_FILE at=(\d+) seen=(\d+) ridden=([\d.]+)$' -or
    [int]$Matches[1] -le 16400 -or [int]$Matches[1] -ge 17400 -or [int]$Matches[2] -lt 1 -or
    [double]$Matches[3] -lt 2010 -or
    $a[4] -cnotmatch " SHEAF_RIDE_END batch=$batchId at=(\d+) side=[12] alive=([1-9]\d*) beside=(\d+) peak=(\d+) neutral=true$" -or
    [int]$Matches[1] -le 17400 -or [int]$Matches[2] -gt 12 -or [int]$Matches[3] -lt 1 -or
    [int]$Matches[4] -lt 20 -or [int]$Matches[4] -gt 24) {throw 'No real column engagement'}
$end=[long]$Matches[1]
if ($a[5] -cnotmatch " SHEAF_RIDE_UNIT batch=$batchId index=(\d+) id=$id at=(\d+)$" -or
    [int]$Matches[1] -ge 24 -or [long]$Matches[2] -lt $end+320){throw 'Missing returning survivor'}
$unit=$Matches[1];$prior=[long]$Matches[2]
$i=6
foreach($name in 'RIDER','OFFER','PAID','DONE'){
    $low=if($i -ge 8){'true'}else{'false'}
    $onHorse=if($i -eq 6){'true'}else{'false'}
    $balance=if($i -ge 8){'arrows=0 silver=4'}else{'arrows=12 silver=0'}
    $key=$name.ToLowerInvariant()
    if ($a[$i] -cnotmatch " SHEAF_RIDE_DEAL step=$name at=(\d+) index=$unit mounted=$onHorse crouched=$low $balance answer=$key$" -or
        [long]$Matches[1] -le $prior -or [long]$Matches[1] -ge $end+3600 -or
        ($i -eq 8 -and ([long]$Matches[1]-$prior -lt 8 -or [long]$Matches[1]-$prior -gt 200))){
        throw "Wrong price, posture or payment at $name"
    }
    $prior=[long]$Matches[1];$i++
}
if ($a[10] -cnotmatch " REGIONAL_SHEAF_RIDE_OK horse=$horseId batch=$batchId at=(\d+) ridden=([\d.]+) arrows=0 silver=4 owner=true neutral=true duplicate=false natural=true fixture=false$" -or
    [long]$Matches[1] -le $prior -or [long]$Matches[1] -ge 24000 -or
    [double]$Matches[2] -lt 2080 -or [double]$Matches[2] -ge 2190){throw 'Incomplete merchant day'}
