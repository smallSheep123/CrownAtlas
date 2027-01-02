param([string[]]$Section,[string[]]$Order)
$ErrorActionPreference='Stop'
$id='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
$r=@($Section -cmatch '^\[ATLAS\] (WEST_SCOUT_(FIXTURE|NEUTRAL|ASK|WARN|GLASS)|REGIONAL_WEST_SCOUT_OK) ')
$shots=foreach($n in 'detour','ask','warn','scope','out'){"regional_west_scout_$n"}
if(($Order -join ',') -cne ($shots -join ',') -or $r.Count -ne 6 -or
   @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_west_scout .* mode=SURVIVAL ').Count -ne 1 -or
   $r[0] -cnotmatch " WEST_SCOUT_FIXTURE world=AtlasQA-$id skip=12000 sun=(\d+) spyglass=1 silver=6$" -or
   [int]$Matches[1] -ge 400){throw 'Wrong west scout fixture or frames'}
if($r[1] -cnotmatch " WEST_SCOUT_NEUTRAL prior=($id) at=(\d+) seen=24 warnings=0$" -or
   [int]$Matches[2] -lt 15100 -or [int]$Matches[2] -ge 16400){throw 'No real neutral passage before the muster'}
$prior=$Matches[1]
if($r[2] -cnotmatch " WEST_SCOUT_ASK batch=($id) at=(\d+) officer=0 invite=1 enemy=unknown$" -or
   $Matches[1] -ceq $prior -or [int]$Matches[2] -le 16400 -or [int]$Matches[2] -ge 16820){throw 'Officer revealed an unseen column or missing invitation'}
$batch=$Matches[1];$ask=[int]$Matches[2]
if($r[3] -cnotmatch " WEST_SCOUT_WARN batch=$batch at=(\d+) scout=2 eta=(\d+) automatic=true$" -or
   [int]$Matches[1] -lt ($ask+20) -or [int]$Matches[1] -ge 16880 -or
   [int]$Matches[2] -ne [math]::Ceiling((17400-[int]$Matches[1])/20)){throw 'Warning absent, stale or after the fork'}
$warn=[int]$Matches[1]
if($r[4] -cnotmatch " WEST_SCOUT_GLASS batch=$batch at=(\d+) side=2 seen=([1-9]|1[0-2]) metres=(\d+) shelf=true$" -or
   [int]$Matches[1] -le ($warn+20) -or [int]$Matches[1] -ge 17400 -or
   ([int]$Matches[2] -ge 5 -and [int]$Matches[2]%2) -or
   [int]$Matches[3] -lt 8 -or [int]$Matches[3] -gt 46){throw 'Invalid line-of-sight report'}
if($r[5] -cnotmatch " REGIONAL_WEST_SCOUT_OK batch=$batch at=(\d+) brief=(\d+) warning=1 readings=1 clicks=1 pledge=0 fork=true rejoined=true war=true hp=20 silver=6 metres=(\d+)$" -or
   [int]$Matches[1] -lt 17400 -or [int]$Matches[1] -ge 17850 -or [int]$Matches[2] -lt 4 -or
   [int]$Matches[2] -ge 20 -or [int]$Matches[3] -lt 530){throw 'Observer did not exit the northern trail safely'}
