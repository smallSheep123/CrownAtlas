param([string[]]$Section,[string[]]$Order,[string]$Route)
$ErrorActionPreference='Stop'
$photos=foreach($n in 'flags','ridge','ranks','arrows','contact','rest'){"regional_west_dawn_$n"}
$photos+=foreach($n in 'offer','lead','fork','haul','lamp','pay','again'){"regional_west_pack_$n"}
$shelf=$Route -ceq 'regional_west_pack'
if($shelf){$road='DETOUR';$north='true'}elseif($Route -ceq 'regional_west_post_road'){$road='PASS';$north='false'}
else{throw 'No such pack route'}
$id='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
$rows=@($Section -cmatch '^\[ATLAS\] (WEST_PACK_(?!WALK )\w+|REGIONAL_WEST_PACK_OK|REGIONAL_WEST_DAWN_OK|WEST_DAWN_END) ')
if(($Order -join ',') -cne ($photos -join ',') -or $rows.Count -ne 11 -or
    @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Route original=.* mode=SURVIVAL ").Count -ne 1 -or
    @($Section -cmatch '^\[ATLAS\] WEST_\w+_FIXTURE ').Count -ne 0 -or
    $rows[0] -cnotmatch " WEST_DAWN_END west=($id) at=(\d+) side=([012]) left=(\d+) arrows=(\d+) pierced=(\d+) melee=(\d+)$" -or
    [int]$Matches[4] -ge 24 -or [int]$Matches[5] -lt [int]$Matches[6] -or [int]$Matches[6] -lt 1 -or [int]$Matches[7] -lt 1){
    throw 'Missing original unassisted West Pass battle'}
$west=$Matches[1]
$end=[int]$Matches[2]
$side=[int]$Matches[3]
$pay=if(($side -eq 2) -eq $shelf){3}else{2}
$cash=6+$pay
if($rows[1] -cnotmatch " REGIONAL_WEST_DAWN_OK ford=($id) west=$west at=(\d+) day=(\d+) walked=([\d.]+) neutral=true items=0 silver=6$" -or
    $Matches[2] -ne $Matches[3] -or [double]$Matches[4] -le 400 -or [int]$Matches[2] -le $end){
    throw 'Missing neutral walk from Sandford'}
$opened=[int]$Matches[2]
if($rows[2] -cnotmatch " WEST_PACK_OPEN west=$west end=$end side=$side shelf=$north fee=$pay mule=($id) hint=1$"){
    throw 'Missing local lead or wrong demand after battle'}
$mule=$Matches[1]
if($rows[3] -cnotmatch " WEST_PACK_HAND step=READ at=(\d+) index=1 low=false mule=$mule silver=6$" -or
    [int]$Matches[1] -le $opened){throw 'No in-person consultation'}
$read=[int]$Matches[1]
if($rows[4] -cnotmatch " WEST_PACK_HAND step=SIGN at=(\d+) index=2 low=true mule=$mule silver=6$" -or
    [int]$Matches[1] -lt ($read+8) -or [int]$Matches[1] -gt ($read+200)){throw 'Unconfirmed order'}
$take=[int]$Matches[1]
if($rows[5] -cnotmatch " WEST_PACK_LANE at=(\d+) path=$road fee=$pay foot=\(.+\)$" -or
    [int]$Matches[1] -le $take){throw 'Wrong branch or rate'}
$fork=[int]$Matches[1]
if($rows[6] -cnotmatch ' WEST_PACK_PASS at=(\d+) muleX=([\d.]+) muleZ=([\d.]+) heroZ=([\d.]+) walked=([\d.]+) led=([\d.]+)$' -or
    [int]$Matches[1] -le $fork -or [double]$Matches[2] -lt 11458 -or [double]$Matches[2] -gt 11463 -or
    ([double]$Matches[3] -lt 7995.6) -ne $shelf -or ([double]$Matches[4] -lt 7995.6) -ne $shelf -or
    [double]$Matches[6] -lt 42){throw 'Guide and panniers did not cross the selected lane'}
$pass=[int]$Matches[1]
if($rows[7] -cnotmatch " WEST_PACK_HAND step=RECEIVE at=(\d+) index=3 low=false mule=$mule silver=6$" -or
    [int]$Matches[1] -le $pass -or [int]$Matches[1] -ge ($end+3600) -or
    $rows[8] -cnotmatch " WEST_PACK_DISK world=AtlasQA-$id west=$west silver=$cash$" -or
    $rows[9] -cnotmatch " WEST_PACK_HAND step=CHECK at=\d+ index=4 low=false mule=$mule silver=$cash$" -or
    $rows[10] -cnotmatch " REGIONAL_WEST_PACK_OK west=$west mule=$mule route=$road walked=([\d.]+) led=([\d.]+) clicks=4 paid=$pay silver=$cash rejoined=true duplicate=false neutral=true fixture=false$" -or
    [double]$Matches[1] -le 200 -or [double]$Matches[2] -le 110){
    throw 'Cargo, price or repeat interaction did not reconcile across reload'}
