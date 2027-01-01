param([string[]]$Section,[string[]]$Order)
$ErrorActionPreference='Stop'
$frames=foreach($n in 'watch','captain','invite','sworn','ready','strike','victory','return','offer','bow','repeat'){"regional_west_relic_$n"}
$rows=@($Section -cmatch '^\[ATLAS\] (WEST_(JOIN|RELIC)_(?!WALK )\w+|REGIONAL_WEST_RELIC_OK) ')
$id='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
if(($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne 13 -or
    @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_west_relic .* mode=SURVIVAL ').Count -ne 1 -or
    $rows[0] -cnotmatch " WEST_JOIN_FIXTURE world=AtlasQA-$id before=(\d+) skip=12000 sun=(\d+) muster=16000 silver=6$" -or
    [int]$Matches[1] -ge 400 -or $Matches[1] -ne $Matches[2] -or
    $rows[1] -cne '[ATLAS] WEST_JOIN_KIT qa=true iron_sword=1 remaining=30 slot=1 armour=0 other=0 silver=6' -or
    $rows[2] -cnotmatch " WEST_JOIN_CALL batch=($id) prior=($id) at=16400 muster=16000 walked=([\d.]+)$" -or
    $Matches[1] -ceq $Matches[2] -or [double]$Matches[3] -le 396){throw 'Missing original Sandford walk and sword fixture'}
$batch=$Matches[1]
if($rows[3] -cnotmatch " WEST_JOIN_OFFER batch=$batch at=(\d+) captain=0 shift=false ally=0 empty=true$" -or
    [int]$Matches[1] -le 16400){throw 'Missing first captain inquiry'}
$offered=[int]$Matches[1]
if($rows[4] -cnotmatch " WEST_JOIN_SWORN batch=$batch at=(\d+) captain=0 shift=true ally=1 live=false$" -or
    [int]$Matches[1] -lt $offered+8 -or [int]$Matches[1] -gt $offered+200 -or [int]$Matches[1] -ge 17400 -or
    $rows[5] -cne "[ATLAS] WEST_JOIN_OPEN batch=$batch at=17400 company=12 enemy=12 armed=true" -or
    $rows[6] -cnotmatch " WEST_JOIN_HIT batch=$batch at=(\d+) slot=(\d+) hp=([\d.]+) loss=([\d.]+) left=([\d.]+) wear=(\d+) swings=(\d+) effort=100->80 seq=(\d+)->(\d+) sprint=false$" -or
    [int]$Matches[1] -lt 17400 -or [int]$Matches[2] -gt 23 -or [int]$Matches[2]%6 -lt 3 -or
    [double]$Matches[4] -le 0 -or [double]$Matches[5] -ge [double]$Matches[3] -or
    [int]$Matches[6] -lt 1 -or [int]$Matches[7] -ne [int]$Matches[9] -or [int]$Matches[9] -ne [int]$Matches[8]+1){
    throw 'Missing a verified hit against the opposing army'
}
$hit=[int]$Matches[1]
if($rows[7] -cnotmatch " WEST_RELIC_SOURCE batch=$batch at=(\d+) slot=(4|10|16|22) actor=($id) shots=([1-8]) hp=0.0 alive=true$" -or
    [int]$Matches[1] -lt $hit -or [int]$Matches[1] -gt 18900){throw 'Not a fallen enemy archer from this fight'}
$end=[int]$Matches[1];$source=$Matches[2];$dead=$Matches[3];$life=64-[int]$Matches[4]
if($rows[8] -cnotmatch " WEST_JOIN_END batch=$batch at=$end winner=1 wheat=([1-9]|1[0-2]) copper=(\d+) withdrawn=false$" -or
    [int]$Matches[2] -gt 11 -or $rows[9] -cnotmatch " WEST_RELIC_AWAY batch=$batch at=(\d+) range=([\d.]+) visible=0$" -or
    [int]$Matches[1] -le $end -or [double]$Matches[2] -le 82){throw 'No victory and genuine post-battle departure'}
$away=[int]$Matches[1]
if($rows[10] -cnotmatch " WEST_RELIC_RETURN batch=$batch at=(\d+) slot=(\d+) actor=($id) old=(\d+) new=(\d+)$" -or
    [int]$Matches[1] -le $away -or [int]$Matches[2] -gt 20 -or [int]$Matches[2]%6 -gt 2 -or
    $Matches[3] -ceq $dead -or $Matches[4] -eq $Matches[5]){throw 'Did not return to a living allied soldier'}
$returned=[int]$Matches[1];$giver=$Matches[2]
if($rows[11] -cnotmatch " WEST_RELIC_BOW batch=$batch asked=(\d+) given=(\d+) source=$source by=$giver life=$life count=1$" -or
    [int]$Matches[1] -le $returned -or [int]$Matches[2] -lt [int]$Matches[1]+8 -or
    [int]$Matches[2] -gt [int]$Matches[1]+200){throw 'Invalid witness, confirmation window or bow condition'}
$given=[int]$Matches[2]
if($rows[12] -cnotmatch " REGIONAL_WEST_RELIC_OK batch=$batch at=(\d+) repeat=(\d+) clicks=3 donated=1 count=1 silver=6 roundtrip=true$" -or
    [int]$Matches[1] -lt [int]$Matches[2] -or [int]$Matches[2] -lt $given+8 -or
    [int]$Matches[2] -ge $end+3600){throw 'Missing anti-repeat evidence before camp expiration'}
