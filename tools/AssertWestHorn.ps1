param([string[]]$Section,[string[]]$Order)
$ErrorActionPreference='Stop'
$id='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
$r=@($Section -cmatch '^\[ATLAS\] (RIDER_FIXTURE|HORN_(CLOCK|MUSTER|QUIET|DISPATCH|HEARD|BEARING|DOWN)|REGIONAL_WEST_HORN_OK) ')
$shots=foreach($n in 'quiet','horn','paper','foot'){"regional_west_horn_$n"}
if(($Order -join ',') -cne ($shots -join ',') -or $r.Count -ne 10 -or
   @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_west_horn .* mode=SURVIVAL ').Count -ne 1 -or
   $r[0] -cnotmatch " RIDER_FIXTURE world=AtlasQA-$id owner=($id) horse=($id) before=6 allowance=14 mount=12 hires=2 silver=6 clock=natural$" -or
   $Matches[1] -ceq $Matches[2]){throw 'Wrong mounted dispatch fixture or frames'}
$horseId=$Matches[2]
if($r[1] -cnotmatch " HORN_CLOCK horse=$horseId sun=(\d+) skip=12000 tick=(\d+) hires=2 called=false$" -or
   [int]$Matches[1] -ge 400 -or [int]$Matches[2]-[int]$Matches[1] -ne 12000){throw 'Unexpected time offset or active followers'}
$start=[int]$Matches[2]
if($r[2] -cnotmatch " HORN_MUSTER ford=($id) at=(\d+) signal=(\d+) riding=true$"){throw 'Missing mounted muster'}
$ford=$Matches[1];$open=[int]$Matches[2];$call=[int]$Matches[3];$war=$open+1400
if($open -le $start -or $open -ge 13000 -or $call-$open -ne 400 -or
   $r[3] -cnotmatch " HORN_QUIET at=(\d+) signal=$call riding=true orders=0 hud=false$" -or
   [int]$Matches[1] -le $open -or [int]$Matches[1] -ge $call -or
   $r[4] -cnotmatch " HORN_DISPATCH ford=$ford west=($id) at=$call war=$war riding=true$" -or
   $Matches[1] -ceq $ford){throw 'Missing silent interval or mismatched departure'}
$west=$Matches[1]
if($r[5] -cnotmatch " HORN_HEARD west=$west at=(\d+) metres=(\d+) seconds=50 riding=true$"){throw 'No dispatch from this march'}
$at=[int]$Matches[1];$metres=[int]$Matches[2]
if($at -le $call -or $at-$call -gt 30 -or $metres -lt 334 -or $metres -gt 341){throw 'Order too early, late or far from the flags'}
$i=6
foreach($view in 'HUD','MAP'){
    if($r[$i] -cnotmatch " HORN_BEARING view=$view at=(\d+) metres=(\d+) amber=(\d+) fog=true$" -or
       [int]$Matches[1] -lt $at -or [math]::Abs([int]$Matches[2]-$metres) -gt 1 -or [int]$Matches[3] -lt 5){
        throw "Missing visible mounted bearing on $view"
    }
    $at=[int]$Matches[1];$i++
}
if($r[8] -cnotmatch ' HORN_DOWN at=(\d+) ridden=([\d.]+) after=([\d.]+) orders=1$' -or
   [int]$Matches[1] -le $at -or [double]$Matches[2] -lt 114 -or [double]$Matches[3] -lt 16){throw 'No onward mounted travel'}
$down=[int]$Matches[1]
if($r[9] -cnotmatch " REGIONAL_WEST_HORN_OK west=$west horse=$horseId at=(\d+) orders=1 foot=1 silver=6 hires=2 called=false neutral=true$" -or
   [int]$Matches[1]-$down -lt 60 -or [int]$Matches[1] -ge $war){throw 'Duplicate order or no sustained on-foot check'}
