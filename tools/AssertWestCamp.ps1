param([string[]]$Section,[string[]]$Order)
$ErrorActionPreference='Stop'
$id='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
$r=@($Section -cmatch '^\[ATLAS\] (WEST_CAMP_(FIXTURE|REST|CALL|BOTH|WINDOW|DISK|BACK|RELEASE)|REGIONAL_WEST_CAMP_OK) ')
$shots=foreach($n in 'arrive','rest','dispatch','again','back','battle'){"regional_west_camp_$n"}
if(($Order -join ',') -cne ($shots -join ',') -or $r.Count -ne 9 -or
   @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_west_camp .* mode=SURVIVAL ').Count -ne 1 -or
   $r[0] -cnotmatch " WEST_CAMP_FIXTURE world=(AtlasQA-$id) before=(\d+) skip=12000 sun=(\d+) muster=16000 silver=6$" -or
   [int]$Matches[2] -ge 400 -or $Matches[2] -cne $Matches[3]){throw 'Wrong west camp fixture or photographs'}
$world=$Matches[1]
if($r[1] -cnotmatch " WEST_CAMP_REST prior=($id) at=(\d+) answers=1$" -or
   [int]$Matches[2] -lt 16062 -or [int]$Matches[2] -ge 16400){throw 'Did not ask the resting officer'}
$prior=$Matches[1]
if($r[2] -cnotmatch " WEST_CAMP_CALL prior=$prior batch=($id) at=16400 retained=12$" -or
   $Matches[1] -ceq $prior){throw 'Late dispatch, missing retained file or reused soldier IDs'}
$batch=$Matches[1]
if($r[3] -cnotmatch " WEST_CAMP_BOTH prior=$prior batch=$batch at=(\d+) old=12 new=12 stride=(\d+(?:\.\d+)?)$" -or
   [int]$Matches[1] -le 16400 -or [int]$Matches[1] -ge 16600 -or
   [double]::Parse($Matches[2],[cultureinfo]::InvariantCulture) -le 3){throw 'Did not see two distinct files or a moving leader'}
if($r[4] -cnotmatch " WEST_CAMP_WINDOW batch=$batch at=(\d+) ticks=200 replies=2 officer=same$" -or
   [int]$Matches[1] -lt 16605 -or [int]$Matches[1] -ge 17400){throw 'Left the original camp during the dispatch window'}
$window=[int]$Matches[1]
if($r[5] -cnotmatch " WEST_CAMP_DISK world=$world prior=$prior batch=$batch at=(\d+) v=5 silver=6$" -or
   [int]$Matches[1] -lt $window -or [int]$Matches[1] -ge 17400){throw 'Save did not preserve both orders'}
$saved=[int]$Matches[1]
if($r[6] -cnotmatch " WEST_CAMP_BACK prior=$prior batch=$batch at=(\d+) restored=12 met=false$" -or
   [int]$Matches[1] -lt $saved -or [int]$Matches[1] -ge 17400){throw 'Former roster or neutral identity lost on rejoin'}
$back=[int]$Matches[1]
if($r[7] -cnotmatch " WEST_CAMP_RELEASE batch=$batch at=(\d+) old=0 v=2$" -or
   [int]$Matches[1] -le $back){throw 'Retained patrol still held the road'}
$released=[int]$Matches[1]
if($r[8] -cnotmatch " REGIONAL_WEST_CAMP_OK prior=$prior batch=$batch at=(\d+) replies=3 peak=(\d+) soldiers=(\d+) camp=0 v=2 neutral=true silver=6 hp=20 walked=(\d+)$" -or
   [int]$Matches[1] -lt 17400 -or [int]$Matches[1] -le $released -or [int]$Matches[1] -ge 18020 -or
   [int]$Matches[2] -lt 24 -or [int]$Matches[2] -gt 32 -or [int]$Matches[3] -lt 20 -or
   [int]$Matches[3] -gt 24 -or [int]$Matches[4] -lt 410){throw 'Did not walk back to the active battle within the shared budget'}
