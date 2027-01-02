param(
    [Parameter(Mandatory)][AllowEmptyString()][string[]]$Section,
    [Parameter(Mandatory)][string[]]$Order
)
$ErrorActionPreference='Stop'
$labels=foreach($name in 'distant','smoke','stairs','lookout','stores','bread','empty','return'){
    "regional_ridge_beacon_$name"
}
if (($Order -join ',') -cne ($labels -join ',') -or
    @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_ridge_beacon .* mode=SURVIVAL ').Count -ne 1) {
    throw 'Missing Sandford start, signal post photos or return to the pass'
}
$proof=@($Section -cmatch '^\[ATLAS\] (RIDGE_(MAST|FIRE|TOP|TAKE|REOPEN)|REGIONAL_RIDGE_BEACON_OK) ')
if ($proof.Count -ne 6 -or
    $proof[0] -cnotmatch '^\[ATLAS\] RIDGE_MAST walked=(\d+) at=(\d+) feet=\(' -or
    [int]$Matches[1] -lt 1300 -or [int]$Matches[1] -gt 1360) {
    throw 'The real walk to the distant signal mast was not witnessed'
}
$when=[int]$Matches[2]
$steps=@(
    'RIDGE_FIRE road=true seal=true bread=2',
    'RIDGE_TOP gates=8 bread=2',
    'RIDGE_TAKE bread=2 stock=0 silver=6',
    'RIDGE_REOPEN original=true bread=2 stock=0'
)
for ($i=0;$i -lt $steps.Count;$i++) {
    $line=$steps[$i]
    if ($proof[$i+1] -cnotmatch "^\[ATLAS\] $line at=(\d+)( feet=\(.*\))?$" -or
        [int]$Matches[1] -le $when) {
        throw "Missing or out-of-order signal post evidence $line"
    }
    $when=[int]$Matches[1]
}
if ($proof[5] -cnotmatch '^\[ATLAS\] REGIONAL_RIDGE_BEACON_OK gates=15 walked=(\d+) ticks=(\d+) bread=2 stock=0 silver=6 same=true road=true natural=true fixture=false$' -or
    [int]$Matches[1] -lt 1460 -or [int]$Matches[1] -gt 1510 -or [int]$Matches[2] -le 5800 -or
    ([int]$Matches[2]+400) -le $when) {
    throw 'Incomplete return from the lookout or changed provisions'
}
