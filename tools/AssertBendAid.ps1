param([string[]]$Section,[string[]]$Order)
$ErrorActionPreference='Stop'
$labels=foreach ($pic in 'road','neutral','clash','sword','counter','out','end','back') {"regional_bend_aid_$pic"}
$steps=@($Section -cmatch '^\[ATLAS\] (BEND_AID_(KIT|LINE|CONTACT|IN|COUNTER|OUT|END|DISK)|SAND_LOGIN|REGIONAL_BEND_AID_OK) ')
$id='[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}'
if (($Order -join ',') -cne ($labels -join ',') -or $steps.Count -lt 10 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_bend_aid .* mode=SURVIVAL ').Count -ne 1 -or
        $steps[0] -cnotmatch " BEND_AID_KIT world=(AtlasQA-$id) owner=$id at=(\d+) ironSwordQA=1 wear=0 silver=6 hp=20$" -or
        [int]$Matches[2] -ge 400) {throw 'Missing actual walk or undeclared initial gear'}
$world=$Matches[1]
if ($steps[1] -cnotmatch " BEND_AID_LINE batch=($id) at=(\d+) infantry=4 mule=$id walked=([\d.]+)$" -or
        [int]$Matches[2] -ge 3530 -or [double]$Matches[3] -le 705) {throw 'No approaching caravan'}
$batch=$Matches[1]
if ($steps[2] -cnotmatch " BEND_AID_CONTACT batch=$batch at=(\d+) earlyRejected=true hp=20$" -or
        [int]$Matches[1] -lt 3663) {throw 'A neutral hit affected the march'}
$open=[int]$Matches[1]
if ($steps[3] -cnotmatch " BEND_AID_IN batch=$batch at=(\d+) i=4 lost=([\d.]+) effort=80 seq=1$" -or
        [int]$Matches[1] -le $open -or [double]$Matches[2] -le 0) {throw 'Not a single paid, physical first hit'}
$last=[int]$Matches[1];$answers=$steps.Count-9
for ($n=4;$n -lt (4+$answers);$n++){
    if ($steps[$n] -cnotmatch " BEND_AID_COUNTER batch=$batch at=(\d+) i=[34] health=([\d.]+) damage=([\d.]+)$" -or
            [int]$Matches[1] -le $last -or [double]$Matches[2] -le 0 -or
            [double]$Matches[2] -gt 20 -or [double]$Matches[3] -le 0) {throw 'Not a bandit counterattack'}
    $last=[int]$Matches[1]
}
if ($steps[-5] -cnotmatch " BEND_AID_OUT batch=$batch at=(\d+) hp=([\d.]+) strikes=$answers mile=([\d.]+) side=(-?[\d.]+)$" -or
        [int]$Matches[1] -le $last -or [double]$Matches[2] -le 0 -or
        ([math]::Pow(([double]$Matches[3]-1812),2)+[math]::Pow(([double]$Matches[4]-7),2)) -le 256) {
    throw 'No return to the road beyond the skirmish'
}
$out=[int]$Matches[1]
if ($steps[-4] -cnotmatch " BEND_AID_END batch=$batch at=(\d+) result=(WIN|LOSS|HOLD) blows=([1-9]\d*)$" -or
        [int]$Matches[1] -le $out -or [int]$Matches[1] -gt 4520) {throw 'The live fight did not outlast the helper'}
$result=$Matches[2]
if ($steps[-3] -cne "[ATLAS] BEND_AID_DISK world=$world batch=$batch result=$result choice=OUT wear=1 silver=6" -or
        $steps[-2] -cnotmatch " SAND_LOGIN world=$world silver=6 feet=" -or
        $steps[-1] -cnotmatch " REGIONAL_BEND_AID_OK batch=$batch result=$result liveHits=1 replies=$answers wounded=([\d.]+) detached=true rejoined=true silver=6 wear=1 walked=([\d.]+) clock=natural$" -or
        [double]$Matches[1] -le 0 -or [double]$Matches[1] -ge 20 -or [double]$Matches[2] -le 820) {
    throw 'Lost the wound, army, weapon, purse or commitment'
}
