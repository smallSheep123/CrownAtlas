param([string[]]$Section,[string[]]$Order)
$ErrorActionPreference='Stop'
$photos=foreach($n in 'neutral','captain','sworn','offer','sent','slope','line','cross','enter'){"regional_west_wing_$n"}
$rows=@($Section -cmatch '^\[ATLAS\] (WEST_JOIN_(?!WALK )\w+|WEST_WING_\w+|REGIONAL_WEST_WING_OK) ')
$id='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
if(($Order -join ',') -cne ($photos -join ',') -or $rows.Count -ne 13 -or
    @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_west_wing .* mode=SURVIVAL ').Count -ne 1 -or
    $rows[0] -cnotmatch " WEST_JOIN_FIXTURE world=AtlasQA-$id before=(\d+) skip=12000 sun=(\d+) muster=16000 silver=6$" -or
    [int]$Matches[1] -ge 400 -or $Matches[1] -ne $Matches[2] -or
    $rows[1] -cnotmatch " WEST_WING_NEUTRAL prior=($id) at=(\d+) seen=24$" -or
    [int]$Matches[2] -lt 15100 -or [int]$Matches[2] -ge 16400){throw 'Missing the unarmed Sandford walk or earlier neutral company'}
$prior=$Matches[1]
if($rows[2] -cnotmatch " WEST_JOIN_CALL batch=($id) prior=$prior at=16400 muster=16000 walked=([\d.]+)$" -or
    $Matches[1] -ceq $prior -or [double]$Matches[2] -le 396){throw 'No fresh company at the west road'}
$batch=$Matches[1]
$notes=@('JOIN_OFFER','JOIN_SWORN','WING_ASK','WING_SENT')
$roles=@('false ally=0 empty=true','true ally=1 live=false','false ally=1','true slots=18,19,20')
$previous=16400
for($i=0;$i -lt 4;$i++){
    $key=$notes[$i];$role=$roles[$i]
    if($rows[$i+3] -cnotmatch " WEST_$key batch=$batch at=(\d+) captain=0 shift=$role$" -or
        [int]$Matches[1] -lt $previous+8 -or [int]$Matches[1] -ge 16880 -or
        (($i % 2) -eq 1 -and [int]$Matches[1] -gt $previous+200)){throw "Wrong officer action $key"}
    $previous=[int]$Matches[1]
}
if($rows[7] -cnotmatch " WEST_WING_SHELF batch=$batch at=(\d+) file=3 wait=80 roundtrip=true$" -or
    [int]$Matches[1] -le $previous+80 -or [int]$Matches[1] -ge 17400 -or
    $rows[8] -cne "[ATLAS] WEST_WING_OPEN batch=$batch at=17400 field=21 arriving=3 neutral=5"){
    throw 'Missing the real north lookout, ordinary line or neutral travellers'
}
$previous=17400
$men=@()
for($i=0;$i -lt 3;$i++){
    $slot=$i+18
    if($rows[$i+9] -cnotmatch " WEST_WING_ENTER batch=$batch at=(\d+) slot=$slot id=($id) metres=([\d.]+) z=([\d.]+) hostile=true same=true$" -or
        [int]$Matches[1] -le $previous -or $men -contains $Matches[2] -or
        [double]$Matches[3] -le 55 -or [double]$Matches[4] -lt 8014 -or [double]$Matches[4] -ge 8016){
        throw "Wrong activation, identity or movement for rear slot $slot"
    }
    $previous=[int]$Matches[1];$men+=$Matches[2]
}
if($rows[12] -cnotmatch " REGIONAL_WEST_WING_OK batch=$batch at=(\d+) clicks=4 offers=1 sent=1 arrivals=1 same=3 active=3 roundtrip=true unarmed=true hp=20 silver=6$" -or
    [int]$Matches[1] -lt $previous -or [int]$Matches[1] -ge 17700){throw 'Missing the same three arrivals or the unarmed return'}
