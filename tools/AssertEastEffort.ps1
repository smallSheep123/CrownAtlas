param([string[]]$Section,[string[]]$Order)
$ErrorActionPreference='Stop'
$shots=@('regional_east_effort_approach','regional_east_effort_return','regional_east_effort_second')
$id='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
$e=@($Section -cmatch '^\[ATLAS\] (?:EAST_EFFORT_|REGIONAL_EAST_EFFORT_OK )')
if (($Order -join ',') -cne ($shots -join ',') -or $e.Count -ne 6 -or
    $e[0] -cnotmatch " EAST_EFFORT_BEGIN world=(AtlasQA-$id) player=$id natural=true silver=6$") {
    throw 'Missing free combat journey'
}
$save=$Matches[1]
if ($e[1] -cnotmatch " EAST_EFFORT_DRAW at=(\d+) foe=($id) arrow=($id)$"){throw 'Missing first real arrow'}
$start=[long]$Matches[1];$man=$Matches[2];$arrow=$Matches[3]
if ($e[2] -cnotmatch ' EAST_EFFORT_DISK at=(\d+) spent=1 meter=(\[\d+, \d+, 1, \d+, ([1-9]\d*), \d+, \d+\])$'){throw 'No disk reload'}
$off=[long]$Matches[1];$row=$Matches[2];$wait=[long]$Matches[3]
if ($e[3] -cnotmatch " EAST_EFFORT_BODY at=(\d+) foe=($id) meter=(.+)$" -or $Matches[2] -ceq $man -or
    $Matches[3] -cne $row){throw 'Recreated fighter disagrees with saved reserve'}
$at=[long]$Matches[1];$who=$Matches[2]
if ($e[4] -cnotmatch " EAST_EFFORT_REPLY at=(\d+) foe=$who arrow=($id)$" -or
    $Matches[2] -ceq $arrow){throw 'Missing second shot'}
$hit=[long]$Matches[1]
if ($start -lt 1 -or $start -gt $off -or $off -gt $at -or $wait -gt 23 -or $hit -lt ($at+$wait-1) -or
    $e[5] -cnotmatch " REGIONAL_EAST_EFFORT_OK world=$save fired=$start disk=$off body=$at reload=$wait next=$hit silver=6 guards=3 free=true hp=([\d.]+)$" -or
    [double]$Matches[1] -le 0 -or [double]$Matches[1] -gt 20 -or
    @($Section -cmatch "^\[ATLAS\] TRACKS_LOGIN world=$save silver=6 ").Count -ne 1){throw 'Invalid east post return'}
