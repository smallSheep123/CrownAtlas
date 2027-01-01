param([string[]]$Section,[string[]]$Order)
$ErrorActionPreference='Stop'
$photos=foreach($n in 'watch','captain','invite','sworn','bearer','saved','raised'){"regional_west_flag_$n"}
$rows=@($Section -cmatch '^\[ATLAS\] (WEST_JOIN_(?!WALK )\w+|WEST_FLAG_\w+|REGIONAL_WEST_FLAG_OK) ')
$id='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
if(($Order -join ',') -cne ($photos -join ',') -or $rows.Count -ne 8 -or
    @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_west_flag .* mode=SURVIVAL ').Count -ne 1 -or
    $rows[0] -cnotmatch " WEST_JOIN_FIXTURE world=AtlasQA-$id before=(\d+) skip=12000 sun=(\d+) muster=16000 silver=6$" -or
    [int]$Matches[1] -ge 400 -or $Matches[1] -ne $Matches[2] -or
    $rows[1] -cnotmatch " WEST_JOIN_CALL batch=($id) prior=($id) at=16400 muster=16000 walked=([\d.]+)$" -or
    $Matches[1] -ceq $Matches[2] -or [double]$Matches[3] -le 396){throw 'No unarmed Sandford walk or new battle'}
$batch=$Matches[1]
if($rows[2] -cnotmatch " WEST_JOIN_OFFER batch=$batch at=(\d+) captain=0 shift=false ally=0 empty=true$" -or
    [int]$Matches[1] -le 16400){throw 'Missing neutral officer inquiry'}
$offered=[int]$Matches[1]
if($rows[3] -cnotmatch " WEST_JOIN_SWORN batch=$batch at=(\d+) captain=0 shift=true ally=1 live=false$" -or
    [int]$Matches[1] -lt $offered+8 -or [int]$Matches[1] -gt $offered+200 -or [int]$Matches[1] -ge 17400 -or
    $rows[4] -cne "[ATLAS] WEST_FLAG_OPEN batch=$batch at=17400 slot=1 company=12 enemy=12 empty=true"){
    throw 'No deliberate commission before contact'
}
if($rows[5] -cnotmatch " WEST_FLAG_TAKEN batch=$batch at=(\d+) start=(\d+) hp=([\d.]+) mode=(wounded|fallen) clicks=(\d+) held=(\d+) roundtrip=true$"){
    throw 'No saved standard'
}
$taken=[int]$Matches[1];$start=[int]$Matches[2];$hp=[double]$Matches[3]
$mode=$Matches[4];$clicks=[int]$Matches[5];$held=[int]$Matches[6]
if($start -lt 17400 -or $taken -ge 18900 -or
    ($mode -ceq 'wounded' -and ($hp -le 0 -or $hp -ge 20 -or $taken -ne $start -or $clicks -ne 1 -or $held -ne 0)) -or
    ($mode -ceq 'fallen' -and ($hp -ne 0 -or $taken -lt $start+9 -or $taken -ge $start+120 -or $clicks -ne 0 -or $held -lt 10))){
    throw 'Invalid recovery position, gesture, wound or timing'
}
if($rows[6] -cnotmatch " WEST_FLAG_RAISED batch=$batch at=(\d+) next=(6|7|12|13|18|19) old=false same=true empty=true$" -or
    [int]$Matches[1] -lt $taken+8 -or [int]$Matches[1] -ge $taken+160 -or [int]$Matches[1] -ge 18900){
    throw 'Invalid carrier, formation or handoff window'
}
$raised=[int]$Matches[1];$next=$Matches[2]
if($rows[7] -cnotmatch " REGIONAL_WEST_FLAG_OK batch=$batch at=(\d+) next=$next prompts=1 received=1 passed=1 rendered=true roundtrip=true empty=true hp=([\d.]+) silver=6$" -or
    [int]$Matches[1] -lt $raised+4 -or [double]$Matches[2] -le 0 -or [double]$Matches[2] -gt 20){
    throw 'No visible retained standard, survival or unchanged means'
}
