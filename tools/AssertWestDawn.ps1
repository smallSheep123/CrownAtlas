param([string[]]$Section,[string[]]$Order)
$ErrorActionPreference='Stop'
$photos=foreach($n in 'flags','ridge','ranks','arrows','contact','rest'){"regional_west_dawn_$n"}
$rows=@($Section -cmatch '^\[ATLAS\] (WEST_DAWN_(?!WALK |HINT )\w+|REGIONAL_WEST_DAWN_OK) ')
$id='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
if(($Order -join ',') -cne ($photos -join ',') -or $rows.Count -ne 6 -or
    @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_west_dawn .* mode=SURVIVAL ').Count -ne 1 -or
    @($Section -cmatch '^\[ATLAS\] WEST_\w+_FIXTURE ').Count -ne 0 -or
    $rows[0] -cnotmatch ' WEST_DAWN_START at=(\d+) day=(\d+) silver=6 items=0$' -or
    [int]$Matches[1] -ge 400 -or $Matches[1] -ne $Matches[2]){throw 'Missing the unmodified Sandford survival start'}
$start=[int]$Matches[1]
# Walk south from (11721.5, 8124.5) into the 88-block muster circle
# centred on (11765.5, 8209.5). The first stride can cross before 9.
$entry=85-[Math]::Sqrt(88*88-44*44)
if($rows[1] -cnotmatch " WEST_DAWN_MUSTER ford=($id) at=(\d+) walked=([0-9.]+)$" -or
    [int]$Matches[2] -le $start -or [int]$Matches[2] -ge ($start+250) -or
    [double]$Matches[3] -lt $entry -or [double]$Matches[3] -gt ($entry+1.3)){
    throw 'No initial encounter on foot'}
$ford=$Matches[1]
$issued=[int]$Matches[2]+400
$war=$issued+1000
if($rows[2] -cnotmatch " WEST_DAWN_MARCH ford=$ford west=($id) issued=$issued opens=$war$" -or
    $Matches[1] -eq $ford -or $issued -ge 2400){throw 'Invalid or late dispatch from the ford'}
$west=$Matches[1]
$hint=@($Section -cmatch '^\[ATLAS\] WEST_DAWN_HINT ')
if($hint.Count -ne 1 -or $hint[0] -cnotmatch ' westMetres=(\d+) seconds=(\d+)$' -or
    [int]$Matches[1] -lt 220 -or [int]$Matches[1] -gt 380 -or [int]$Matches[2] -lt 1 -or
    [int]$Matches[2] -gt 70){throw 'Missing visible directions to West Pass'}
if($rows[3] -cnotmatch " WEST_DAWN_LINE west=$west at=(\d+) wheat=12 copper=12 walked=([0-9.]+)$" -or
    [int]$Matches[1] -lt $issued -or [int]$Matches[1] -ge ($war+100) -or [double]$Matches[2] -le 300){
    throw 'Failed to reach both companies on foot before the first exchange'}
if($rows[4] -cnotmatch " WEST_DAWN_END west=$west at=(\d+) side=[0-2] left=(\d+) arrows=(\d+) pierced=(\d+) melee=(\d+)$" -or
    [int]$Matches[1] -le $war -or [int]$Matches[1] -gt ($war+1500) -or [int]$Matches[2] -ge 24 -or
    [int]$Matches[3] -lt 2 -or [int]$Matches[4] -lt 1 -or [int]$Matches[4] -gt [int]$Matches[3] -or
    [int]$Matches[5] -lt 1){throw 'Missing local arrows, sword blows, casualties or result'}
$ended=[int]$Matches[1]
if($rows[5] -cnotmatch " REGIONAL_WEST_DAWN_OK ford=$ford west=$west at=(\d+) day=(\d+) walked=([0-9.]+) neutral=true items=0 silver=6$" -or
    $Matches[1] -ne $Matches[2] -or [int]$Matches[1] -le ($ended+24) -or [double]$Matches[3] -le 400){
    throw 'Neutral witness, clocks or inventory did not reconcile'}
