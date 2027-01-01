param([string[]]$Section,[string[]]$Order)
$ErrorActionPreference='Stop'
$photos=foreach($n in 'flag','call','hills','offer','joined','battle','left'){"regional_west_transfer_$n"}
$rows=@($Section -cmatch '^\[ATLAS\] (WEST_TRANSFER_(?!WALK )\w+|REGIONAL_WEST_TRANSFER_OK) ')
$id='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
if(($Order -join ',') -cne ($photos -join ',') -or $rows.Count -ne 7 -or
    @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_west_transfer .* mode=SURVIVAL ').Count -ne 1 -or
    $rows[0] -cnotmatch " WEST_TRANSFER_FIXTURE world=AtlasQA-$id at=(\d+) skip=8000 sun=(\d+) empty=true silver=6$" -or
    [int]$Matches[1] -ge 400 -or $Matches[1] -ne $Matches[2]){throw 'Missing the isolated, empty-handed Sandford start'}
$start=8000+[int]$Matches[1]
if($rows[1] -cnotmatch " WEST_TRANSFER_CALL ford=($id) west=($id) muster=(\d+) picked=(\d+) march=(\d+) war=(\d+) side=2$"){
    throw 'No linked western detachment'
}
$ford=$Matches[1]; $west=$Matches[2]; $muster=[int]$Matches[3]; $picked=[int]$Matches[4]
$march=[int]$Matches[5]; $war=[int]$Matches[6]
if($ford -ceq $west -or $muster -le $start -or $picked -le $muster -or $picked -ge $war -or
    $march -ne $muster+400 -or $war -ne $march+1000){throw 'Unrelated battle clocks'}
if($rows[2] -cnotmatch " WEST_TRANSFER_ASK west=$west at=(\d+) actor=($id) slot=11 shift=false ford=2 ally=0 walked=([\d.]+)$" -or
    [double]$Matches[3] -le 400){throw 'No cross-country approach or first empty-hand inquiry'}
$asked=[int]$Matches[1]; $actor=$Matches[2]; $distance=[double]$Matches[3]
if($asked -le $march -or $asked -le $picked -or
    $rows[3] -cnotmatch " WEST_TRANSFER_JOIN west=$west at=(\d+) actor=$actor slot=11 shift=true ford=0 ally=2$"){
    throw 'The second click did not transfer the sole active allegiance'
}
$joined=[int]$Matches[1]
if($joined-$asked -lt 8 -or $joined-$asked -gt 200 -or
    $rows[4] -cnotmatch " WEST_TRANSFER_LIVE west=$west at=(\d+) allies=([1-9]|1[0-2]) enemies=([1-9]|1[0-2])$" -or
    [int]$Matches[1] -le $joined -or [int]$Matches[1] -lt $war){throw 'Missing real hostilities after consent'}
$live=[int]$Matches[1]
if($rows[5] -cnotmatch " WEST_TRANSFER_EXIT west=$west at=(\d+) range=([\d.]+) ally=0$" -or
    [int]$Matches[1] -le $live -or [int]$Matches[1] -ge $war+1500 -or
    [double]$Matches[2] -le 70 -or [double]$Matches[2] -ge 72){throw 'Missing voluntary departure on foot'}
$left=[int]$Matches[1]
if($rows[6] -cnotmatch " REGIONAL_WEST_TRANSFER_OK ford=$ford west=$west at=(\d+) walked=([\d.]+) clicks=2 transfer=1 ally=0 pledged=2 roundtrip=true silver=6 wage=false rank=civilian$" -or
    [int]$Matches[1] -lt $left -or [double]$Matches[2] -le $distance+45){throw 'Incomplete transfer evidence'}
