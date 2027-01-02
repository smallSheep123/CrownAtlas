param([string[]]$Section,[string[]]$Order,[switch]$Bearing,[switch]$Cross)
$ErrorActionPreference='Stop'
$route=if ($Bearing){'regional_west_bearing'}elseif($Cross){'regional_west_cross'}else{'regional_west_dawn'}
$labels=if ($Bearing){'pin','flags','map','ridge','ranks','clear','arrows','contact','rest'}
        else{'flags','ridge','ranks','arrows','contact','rest'}
$photos=foreach($n in $labels){"$($route)_$n"}
$rows=@($Section -cmatch '^\[ATLAS\] (WEST_DAWN_(?!WALK |HINT )\w+|REGIONAL_WEST_DAWN_OK) ')
$id='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
if(($Order -join ',') -cne ($photos -join ',') -or $rows.Count -ne 6 -or
    @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$route .* mode=SURVIVAL ").Count -ne 1 -or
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
$boundary=$war+100
$assembled=$boundary-($boundary%10)+5
if($rows[3] -cnotmatch " WEST_DAWN_LINE west=$west at=(\d+) wheat=12 copper=12 walked=([0-9.]+)$" -or
    [int]$Matches[1] -lt $issued -or [double]$Matches[2] -le 300 -or
    (!$Cross -and [int]$Matches[1] -ge $boundary) -or ($Cross -and [int]$Matches[1] -ne $assembled)){
    throw 'Failed to reach both companies in the requested interval'}
if($rows[4] -cnotmatch " WEST_DAWN_END west=$west at=(\d+) side=[0-2] left=(\d+) arrows=(\d+) pierced=(\d+) melee=(\d+)$" -or
    [int]$Matches[1] -le $war -or [int]$Matches[1] -gt ($war+1500) -or [int]$Matches[2] -ge 24 -or
    [int]$Matches[3] -lt 2 -or [int]$Matches[4] -lt 1 -or [int]$Matches[4] -gt [int]$Matches[3] -or
    [int]$Matches[5] -lt 1){throw 'Missing local arrows, sword blows, casualties or result'}
$ended=[int]$Matches[1]
$liveShots=[int]$Matches[3]
if($rows[5] -cnotmatch " REGIONAL_WEST_DAWN_OK ford=$ford west=$west at=(\d+) day=(\d+) walked=([0-9.]+) neutral=true items=0 silver=6$" -or
    $Matches[1] -ne $Matches[2] -or [int]$Matches[1] -le ($ended+24) -or [double]$Matches[3] -le 400){
    throw 'Neutral witness, clocks or inventory did not reconcile'}

if ($Cross){
    $r=@($Section -cmatch '^\[ATLAS\] (WEST_CROSS_\w+|REGIONAL_WEST_CROSS_OK) ')
    $partial=4*($boundary%10)
    if($r.Count -ne 4 -or $partial -lt 4 -or $partial -gt 20 -or
        $r[0] -cnotmatch " WEST_CROSS_BEFORE at=$($boundary-1) bodies=$partial shield=(\d+) hp=20 archer=(\d+) spent=0$" -or
        $Matches[1] -eq $Matches[2]){throw 'Missing partial formation before the first exchange'}
    $shield=$Matches[1]
    $archer=$Matches[2]
    if($r[1] -cnotmatch " WEST_CROSS_ROUND at=$boundary shield=$shield hp=([\d.]+) archer=$archer spent=1 remote=8 physical=0$" -or
        [double]$Matches[1] -le 0 -or [double]$Matches[1] -ge 20){throw 'No proven remote losses'}
    if($r[2] -cnotmatch ' WEST_CROSS_SHOT at=(\d+) slot=(\d+) archer=(\d+) spent=2 remote=1 physical=1 effort=80$' -or
        [int]$Matches[1] -le $assembled -or [int]$Matches[1] -ge $ended -or [int]$Matches[2] -ge $partial -or
        ([int]$Matches[2]%6) -notin 2,4 -or ($Matches[2] -eq '2' -and $Matches[3] -ne $archer)){
        throw 'No staged archer paid for a live shot'}
    if($r[3] -cnotmatch " REGIONAL_WEST_CROSS_OK west=$west partial=$partial remote=8 physical=$liveShots paid=$liveShots sprintTicks=[1-9]\d*$"){
        throw 'Missing local ammunition and payment evidence'}
}
if ($Bearing){
    $r=@($Section -cmatch '^\[ATLAS\] (BEARING_\w+|REGIONAL_WEST_BEARING_OK) ')
    if ($r.Count -ne 6 -or $r[0] -cnotmatch ' BEARING_PIN pin=(\d+) at=(\d+) order=false$' -or
        [long]$Matches[1] -eq 0 -or [int]$Matches[2] -lt $start -or [int]$Matches[2] -ge ($issued-400)){
        throw 'Expected a personal pin before reaching Sandford muster'}
    $pin=$Matches[1]
    $at=$issued-400
    $ink=@()
    foreach($i in 1,2){
        $display=if ($i -eq 1){'HUD'}else{'MAP'}
        if ($r[$i] -cnotmatch " BEARING_SEEN view=$display pin=$pin metres=(\d+) amber=(\d+) at=(\d+) fog=true$" -or
            [int]$Matches[1] -lt 330 -or [int]$Matches[1] -gt 345 -or [int]$Matches[2] -lt 5 -or
            [int]$Matches[3] -lt $at -or [int]$Matches[3] -ge $war){
            throw "Missing visible $display bearing at the ford"}
        $ink+=$Matches[2]
        $at=[int]$Matches[3]
    }
    if ($r[3] -cnotmatch " BEARING_ARRIVE pin=$pin at=(\d+) war=$war metres=([\d.]+) left=(\d+)$" -or
        [int]$Matches[1] -le $at -or [int]$Matches[1] -ge $war -or [double]$Matches[2] -ge 31 -or
        [int]$Matches[3] -le 0){throw 'Marker did not clear on arrival before expiry'}
    $arrival=$Matches[1]
    if ($r[4] -cnotmatch " BEARING_CLEAR pin=$pin at=(\d+) hud=false map=false$" -or
        [int]$Matches[1] -lt [int]$arrival -or [int]$Matches[1] -ge $ended -or
        $r[5] -cne "[ATLAS] REGIONAL_WEST_BEARING_OK pin=$pin amber=$($ink -join ',') arrival=$arrival war=$war natural=true"){
        throw 'The original pin or map evidence did not survive the trip'}
}
