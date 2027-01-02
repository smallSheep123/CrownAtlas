param([string[]]$Section,[string[]]$Order)
$ErrorActionPreference='Stop'
# RunSurvey verifies all ten pre-existing merchant views plus real purchase,
# sale, failed repeat, disk receipt and the first login before entering here.
$views=foreach ($label in 'march','ask','again','draw','loose') {"regional_west_volley_$label"}
if ($Order.Count -ne 15 -or ($Order[10..14] -join ',') -cne ($views -join ',')) {
    throw 'Missing the physical archer, second login, draw or release'
}
$id='[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}'
$fixture=@($Section -cmatch '^\[ATLAS\] WEST_TRADE_FIXTURE ')
if ($fixture.Count -ne 1 -or $fixture[0] -cnotmatch " world=(AtlasQA-$id) ") {throw 'Lost the original merchant world'}
$world=$Matches[1]
$r=@($Section -cmatch '^\[ATLAS\] (REGIONAL_WEST_TRADE_OK|WEST_VOLLEY_(WAIT|ORDER|LOAD|QUOTE|DISK|ARROW)|SAND_LOGIN|REGIONAL_WEST_VOLLEY_OK) ')
if ($r.Count -lt 12 -or $r.Count -gt 15 -or $r[0] -cnotmatch " SAND_LOGIN world=$world silver=9 feet=" -or
        $r[1] -cnotmatch " REGIONAL_WEST_TRADE_OK batch=($id) side=([12]) ") {throw 'Wrong sale or second sortie length'}
$old=$Matches[1];$side=[int]$Matches[2]
if ($r[2] -cnotmatch " WEST_VOLLEY_WAIT world=$world from=$old side=$side before=(\d+) to=64250 sun=(\d+) silver=9 arrows=0$" -or
        [int]$Matches[1] -ne 12000+[int]$Matches[2] -or [int]$Matches[1] -ge 21000 -or
        $r[3] -cnotmatch " WEST_VOLLEY_ORDER from=$old batch=($id) side=$side at=(\d+) open=(\d+)$") {
    throw 'Unrelated resupply or altered daylight'
}
$army=$Matches[1];$started=[int]$Matches[2];$open=[int]$Matches[3]
if ($army -ceq $old -or $started -lt 64650 -or $started -gt 64850 -or $open -ne $started+1000) {
    throw 'Reused the selling army or missed the next order'
}
$i=if ($side -eq 1) {20} else {22}
$previous=$started
foreach ($n in 4,8) {
    if ($r[$n] -cnotmatch " WEST_VOLLEY_LOAD batch=$army at=(\d+) side=$side i=$i archer=($id) entity=(\d+) same=4x11 other=4x8$" -or
            [int]$Matches[1] -le $previous -or [int]$Matches[1] -ge $open) {throw 'Who received those twelve arrows?'}
    $load=[int]$Matches[1];$entity=$Matches[3]
    if ($n -eq 4) {$archer=$Matches[2]}
    elseif ($Matches[2] -cne $archer) {throw 'Archer identity changed after the new issue'}
    if ($r[$n+1] -cnotmatch " WEST_VOLLEY_QUOTE batch=$army i=$i entity=$entity at=(\d+) answer=11/11$" -or
            [int]$Matches[1] -le $load -or [int]$Matches[1] -ge $open) {throw 'No answer from the supplied archer'}
    $previous=[int]$Matches[1]
}
if ($r[6] -cne "[ATLAS] WEST_VOLLEY_DISK world=$world batch=$army arrows=0 silver=9" -or
        $r[7] -cnotmatch " SAND_LOGIN world=$world silver=9 feet=") {throw 'Missing issued order on disk'}
$men=@{};$arrows=@{};$first=0;$last=0
for ($n=10;$n -lt $r.Count-1;$n++) {
    if ($r[$n] -cnotmatch " WEST_VOLLEY_ARROW batch=$army i=(\d+) age=(\d+) draw=(\d+) arrow=($id) remaining=10$") {
        throw 'No charged physical arrow'
    }
    $bow=[int]$Matches[1];$age=[int]$Matches[2];$draw=[int]$Matches[3];$arrow=$Matches[4]
    if ($bow -ge 24 -or ($bow % 6) -ne (2*$side) -or $draw -lt 21 -or $age -lt 57 -or $age -ge 100 -or
            $age -lt $last -or $men[$bow] -or $arrows[$arrow]) {throw 'Unissued, duplicate or unreal opening shot'}
    $men[$bow]=$true;$arrows[$arrow]=$true
    if (!$first) {$first=$age}
    $last=$age
}
if ($r[-1] -cnotmatch " REGIONAL_WEST_VOLLEY_OK batch=$army side=$side issued=12 same=4x11 other=4x8 first=$first enemy=(\d+) arrows=(\d+) seen=([1-4]) silver=9 hp=20 twice=true walked=([\d.]+)$" -or
        ([int]$Matches[1] -ne 0 -and [int]$Matches[1] -le $first) -or [int]$Matches[2] -ne $arrows.Count -or
        [int]$Matches[3] -gt $arrows.Count -or [double]$Matches[4] -le 40) {
    throw 'Missing early fire, witness or unchanged merchant'
}
