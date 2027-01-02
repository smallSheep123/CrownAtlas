param([string[]]$Section,[string[]]$Order,[switch]$Verge)
$ErrorActionPreference='Stop'
$route=if($Verge){'regional_west_yield'}else{'regional_west_rider'}
$done=$route.ToUpperInvariant()+'_OK'
$labels=@('mount','party','empty','approach')
if($Verge){$labels+='open'}
$photos=foreach ($n in ($labels+'cross'+'together')) {"${route}_$n"}
$rows=@($Section -cmatch "^\[ATLAS\] (RIDER_(FIXTURE|ENTER|RUN|CONTACT|GATHER)|$done) ")
$id='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
if(($Order -join ',') -cne ($photos -join ',') -or $rows.Count -ne 8 -or
    @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$route .* mode=SURVIVAL ").Count -ne 1 -or
    $rows[0] -cnotmatch " RIDER_FIXTURE world=AtlasQA-$id owner=($id) horse=($id) before=6 allowance=14 mount=12 hires=2 silver=6 clock=natural$" -or
    $Matches[1] -ceq $Matches[2]){throw 'Missing isolated Sandford rider or evidence'}
$horseId=$Matches[2]
$hits='rider=(?<r>\d+) horse=(?<h>\d+) detail=(?<d>\d+) g0=(?<a>\d+) g1=(?<b>\d+)'
function Confirm-WestContact([hashtable]$Row,[int]$Ticks){
    foreach($k in 'r','h','d','a','b'){
        if([int]$Row[$k] -gt $Ticks){throw 'Overlap cannot outlast its observation window'}
    }
    if([int]$Row.d -lt [math]::Max([int]$Row.a,[int]$Row.b) -or
       [int]$Row.d -gt ([int]$Row.a+[int]$Row.b)){throw 'Inconsistent detail overlaps'}
}
$distance=@{}
foreach($leg in 'base','pass'){
    $i=if($leg -eq 'base'){1}else{3}
    $count=if($leg -eq 'base'){0}else{24}
    if($rows[$i] -cnotmatch " RIDER_ENTER leg=$leg tick=(\d+) x=(\d+\.\d+) file=$count$" -or
        [double]$Matches[2] -lt 11473.5 -or [double]$Matches[2] -gt 11474.5){throw "Wrong $leg start gate"}
    $start=[long]$Matches[1];$x=[double]$Matches[2]
    if($rows[$i+1] -cnotmatch (" RIDER_RUN leg=$leg end=(?<end>\d+) x=(?<x>\d+\.\d+) samples=(?<ticks>\d+) w=(?<w>\d+) speed=(?<speed>\d+\.\d+) stall=(?<stall>\d+) drift=(?<drift>\d+\.\d+) lag=(?<lag>\d+\.\d+) $hits "+
            'headOn=(?<head>\d+) overtaken=(?<pass>\d+) opposed=(?<near>\d+) both=(?<both>\d+)$')){throw "Missing $leg motion"}
    $row=$Matches;$ticks=[int]$row.ticks;$stop=[long]$row.end
    if($ticks -ne $stop-$start+1 -or $ticks -lt 2 -or [int]$row.w -gt $ticks -or
       [int]$row.w*10 -lt 9*$ticks -or [int]$row.stall -ge $ticks -or
       [double]$row.x -lt 11445.5 -or [double]$row.x -gt 11446.5 -or
       [double]$row.drift -gt .85 -or [double]$row.lag -gt 32 -or
       [math]::Abs(($x-[double]$row.x)/($ticks-1)-[double]$row.speed) -gt .0002){throw "Unmatched $leg clock or speed"}
    Confirm-WestContact $row $ticks
    if($Verge -and [double]$row.drift -lt .42){throw "Centreline instead of verge on $leg"}
    if($leg -eq 'base'){$baselineTicks=$ticks}
    $distance[$leg]=[double]$row.speed
    if($leg -eq 'base'){
        if($stop -ge 2400 -or [int]$row.r+[int]$row.h+[int]$row.d+[int]$row.head+[int]$row.pass+[int]$row.near+[int]$row.both -ne 0){throw 'Baseline was not empty'}
    }else{
        if($start -lt 2900 -or $stop -ge 3340 -or [int]$row.head -lt 4 -or [int]$row.head -gt 12 -or
           [int]$row.pass -lt 1 -or [int]$row.pass -gt 12 -or [int]$row.both -lt 5 -or
           [int]$row.both -gt [int]$row.near -or [int]$row.near -gt $ticks){throw 'Missing active ride between moving files'}
        $during=$row
    }
}
if($rows[5] -cnotmatch (" RIDER_CONTACT ticks=(?<ticks>\d+) "+$hits+'$') -or [int]$Matches.ticks -lt $ticks){throw 'Missing approach or regrouping samples'}
$full=$Matches
Confirm-WestContact $full ([int]$full.ticks)
foreach($k in 'r','h','d','a','b'){
    if([int]$full[$k] -lt [int]$during[$k]){throw 'Missing a recorded contact'}
}
if($rows[6] -cnotmatch " RIDER_GATHER batch=($id) after=(\d+) guards=2 scans=(\d+) horse=$horseId hp=24 rider=20 guardsHP=40$" -or
    [int]$Matches[2] -ge 260 -or [int]$Matches[3] -lt 3){throw 'Incomplete real mounted party'}
$batch=$Matches[1]
if($rows[7] -cnotmatch " $done batch=$batch view=(\d+) base=(\d+\.\d+) pass=(\d+\.\d+) ratio=(\d+\.\d+) stable=24 guards=2 silver=6 neutral=true natural=true$" -or
   [int]$Matches[1] -lt 8 -or [double]$Matches[2] -ne $distance.base -or [double]$Matches[3] -ne $distance.pass -or
   $distance.base -le 0 -or [math]::Abs([double]$Matches[4]*$distance.base-$distance.pass) -gt .0005){throw 'Wrong speed comparison or final state'}
if($Verge){
    if([int]$full.r+[int]$full.h+[int]$full.d -ne 0){throw 'Overlap with horse, rider or guards'}
    $lift=@($Section -cmatch '^\[ATLAS\] RIDER_YIELD ')
    if($lift.Count -ne 1 -or $lift[0] -cnotmatch (' RIDER_YIELD base=(\d+) pass=(\d+) seen=(\d+) early=(\d+) clear=(\d+) back=(\d+) '+
            'copper=(\d+) drift=(\d+\.\d+) gap=(\d+\.\d+)$')){throw 'Missing independent shoulder observations'}
    if([int]$Matches[1] -lt 45 -or [int]$Matches[1] -gt $baselineTicks -or
       [int]$Matches[2] -lt 45 -or [int]$Matches[2] -gt $ticks -or [int]$Matches[3] -gt 12 -or
       [int]$Matches[3] -lt [int]$Matches[4] -or [int]$Matches[4] -lt [int]$Matches[5] -or
       [int]$Matches[5] -lt [int]$Matches[6] -or [int]$Matches[6] -lt 4 -or
       [int]$Matches[7] -lt 3 -or [int]$Matches[7] -gt 12 -or [double]$Matches[8] -ge .40 -or
       [double]$Matches[9] -le 1.07 -or [double]$Matches[9] -ge 2.3){throw 'No continuous early sidestep, clearance and recovery'}
}
