# Called only after the original west battle and its ten photographs pass.
param([string[]]$Section,[string]$Batch,[int]$Ended,[int]$Winner,[int]$Wheat,[int]$Copper)
$ErrorActionPreference='Stop'
$r=@($Section -cmatch '^\[ATLAS\] (RALLY_(RESULT|ALIGNED|VIEW|DISK|BACK)|SAND_LOGIN|REGIONAL_WEST_RALLY_OK) ')
$fixture=@($Section -cmatch '^\[ATLAS\] WEST_BATTLE_FIXTURE ')
if($Winner -notin 1,2 -or $r.Count -ne 7 -or $fixture.Count -ne 1 -or
    $fixture[0] -cnotmatch ' world=(AtlasQA-[a-f0-9-]{36}) '){throw 'No witnessed rout in the original Sandford world'}
$world=$Matches[1]
$loser=3-$Winner
$live=$Wheat+$Copper
$dead=24-$live
$out=if($loser -eq 1){$Wheat}else{$Copper}
$victors=$live-$out
if($victors -le $out -or $out -lt 1 -or $out -gt 5 -or
   $r[0] -cne "[ATLAS] RALLY_RESULT batch=$Batch end=$Ended winner=$Winner withdrawing=$loser remaining=$out home=$victors dead=$dead"){
    throw 'Missing withdrawal or inconsistent decision'
}
# Camera and final server alignment may finish in either order.
$view=@($r[1..2] -cmatch ' RALLY_VIEW ')
$formation=@($r[1..2] -cmatch ' RALLY_ALIGNED ')
if($view.Count -ne 1 -or $formation.Count -ne 1 -or
   $view[0] -cnotmatch " RALLY_VIEW batch=$Batch side=$loser alive=$out index=(\d+) outward=([\d.]+) fall=1$" -or
   [int]$Matches[1] -ge 24 -or (([int]$Matches[1]%6 -lt 3) -ne ($loser -eq 1)) -or
   [double]$Matches[2] -lt 1){throw 'No retreat visible from the watch'}
if($formation[0] -cnotmatch " RALLY_ALIGNED batch=$Batch at=(\d+) out=([1-9]\d*) home=([1-9]\d*) retreat=([\d.]+) regroup=([\d.]+) maxStep=([\d.]+) maxGap=([\d.]+) live=$live$" -or
   [int]$Matches[1] -lt $Ended+20 -or [int]$Matches[1] -ge $Ended+450 -or
   [int]$Matches[2] -gt $out -or [int]$Matches[3] -gt $victors -or [double]$Matches[4] -lt 2 -or
   [double]$Matches[5] -lt 1 -or [double]$Matches[6] -gt .8 -or [double]$Matches[6] -le 0 -or [double]$Matches[7] -gt 1){
    throw 'No continuous physical return to both sets of posts'
}
$aligned=[int]$Matches[1]
if($r[3] -cnotmatch " RALLY_DISK world=$world batch=$Batch at=(\d+) roster=24 silver=6$" -or
   [int]$Matches[1] -lt $aligned -or [int]$Matches[1] -ge $Ended+3600){throw 'Missing real roster on disk'}
$saved=[int]$Matches[1]
if($r[4] -cnotmatch " SAND_LOGIN world=$world silver=6 feet=" -or
   $r[5] -cnotmatch " RALLY_BACK batch=$Batch tick=(\d+) live=$live drift=([\d.]+) target=(\d+) uuid=([0-9a-f-]{36})$" -or
   [int]$Matches[1] -le $saved -or [int]$Matches[1] -ge $Ended+3600 -or [double]$Matches[2] -gt 1 -or
   [int]$Matches[3] -ge 24 -or (([int]$Matches[3]%6 -lt 3) -ne ($loser -eq 1))){throw 'Reloaded survivors changed'}
$target=$Matches[3];$id=$Matches[4]
if($r[6] -cne "[ATLAS] REGIONAL_WEST_RALLY_OK batch=$Batch winner=$Winner withdrawing=$loser live=$live dead=$dead yield=$out target=$target uuid=$id interactions=1 neutral=true hp=20 silver=6 rejoined=true"){
    throw 'Missing the original survivor and reply after login'
}
