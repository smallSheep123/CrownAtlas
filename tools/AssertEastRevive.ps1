param([string[]]$Section,[string[]]$Order)
$ErrorActionPreference='Stop'
$shots=@('post','death','home','return','punch','rest') | ForEach-Object {"regional_east_revive_$_"}
$id='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
$r=@($Section -cmatch '^\[ATLAS\] (?:EAST_REVIVE_|REGIONAL_EAST_REVIVE_OK )')
if (($Order -join ',') -cne ($shots -join ',') -or $r.Count -ne 7 -or
    @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_east_revive .* mode=SURVIVAL ').Count -ne 1 -or
    $r[0] -cnotmatch " EAST_REVIVE_BEGIN world=(AtlasQA-$id) owner=($id) natural=true gear=0 silver=6$") {
    throw 'Missing solo east walk'
}
$world=$Matches[1];$owner=$Matches[2]
if ($r[1] -cnotmatch ' EAST_REVIVE_DOWN at=(\d+) slot=[345] contacts=[1-9]\d* points=(\d{1,2}) delay=([0-4]) seq=([1-9]\d*)$') {
    throw 'No exhausted death from a sentry'
}
$down=[long]$Matches[1];$points=[int]$Matches[2];$delay=[int]$Matches[3];$seq=[long]$Matches[4]
if ($r[2] -cnotmatch " EAST_REVIVE_BODY at=(\d+) waited=(\d+) points=$points delay=$delay seq=$seq sameOwner=true hp=20$" -or
    [long]$Matches[1] -lt ($down+30) -or [long]$Matches[2] -lt 31) {throw 'Free rest or unobserved death screen'}
$born=[long]$Matches[1]
$elapsed=[int][Math]::Ceiling((100-$points)/2.0)+$delay
$full=$born+$elapsed
if ($r[3] -cnotmatch " EAST_REVIVE_FULL at=$full elapsed=$elapsed samples=(\d+) points=100 seq=$seq$" -or
    [int]$Matches[1] -lt $elapsed) {throw 'Wrong idle recovery duration'}
$seq++
if ($r[4] -cnotmatch " EAST_REVIVE_HIT at=(\d+) hand=empty slot=[345] walked=([\d.]+) damage=([\d.]+) points=80 seq=$seq$" -or
    [long]$Matches[1] -le $full -or [double]$Matches[2] -le 140 -or [double]$Matches[3] -le 0) {
    throw 'Expected one paid punch on returning to the east post'
}
$hit=[long]$Matches[1]
if ($r[5] -cnotmatch " EAST_REVIVE_REST at=(\d+) elapsed=(\d+) points=100 seq=$seq$" -or
    [long]$Matches[1]-$hit -ne [long]$Matches[2] -or [long]$Matches[2] -lt 10 -or [long]$Matches[2] -gt 40 -or
    $r[6] -cnotmatch " REGIONAL_EAST_REVIVE_OK world=$world owner=$owner hp=([\d.]+) life=2 gear=0 rank=0 silver=6 points=100 charged=20$" -or
    [double]$Matches[1] -le 0 -or [double]$Matches[1] -gt 20) {throw 'Failed subsequent refill or changed owner'}
