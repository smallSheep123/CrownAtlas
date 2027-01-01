param([string[]]$Section,[string[]]$Order)
$ErrorActionPreference='Stop'
$photos=foreach ($n in 'flag','desk','filed','read','expired') {"regional_west_relay_$n"}
$rows=@($Section -cmatch '^\[ATLAS\] (WEST_RELAY_(FIXTURE|SEEN|ASK|DISK)|SAND_LOGIN|REGIONAL_WEST_RELAY_OK) ')
$id='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
if (($Order -join ',') -cne ($photos -join ',') -or $rows.Count -ne 8 -or
    @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_west_relay .* mode=SURVIVAL ').Count -ne 1 -or
    $rows[0] -cnotmatch " WEST_RELAY_FIXTURE world=(AtlasQA-$id) before=(\d+) skip=12000 sun=(\d+) muster=16000 silver=6$" -or
    $Matches[2] -cne $Matches[3] -or [int]$Matches[2] -ge 400) {throw 'Wrong views, arrival or clock fixture'}
$world=$Matches[1]
if ($rows[1] -cnotmatch " WEST_RELAY_SEEN batch=($id) hidden=(\d+) at=(\d+) west=(\d+) flag=1 neutral=true$" -or
    [int]$Matches[2] -lt 12 -or [int]$Matches[3] -lt 14975 -or [int]$Matches[3] -ge 15250 -or
    [int]$Matches[4] -lt 120 -or [int]$Matches[4] -gt 176) {throw 'Missing direct sighting at the north trail'}
$batch=$Matches[1]
$seen=[int]$Matches[3]
$west=$Matches[4]
if ($rows[2] -cnotmatch ' WEST_RELAY_ASK n=1 at=(\d+) gate=134-123 filed=1 read=0 age=0 expired=false silver=6$' -or
    [int]$Matches[1] -lt $seen+450 -or [int]$Matches[1] -ge $seen+2400) {throw 'Skipped the walk back to the western driver'}
$filed=[int]$Matches[1]
if ($rows[3] -cne "[ATLAS] WEST_RELAY_DISK world=$world batch=$batch seen=$seen west=$west filed=true silver=6" -or
    $rows[4] -cnotmatch " SAND_LOGIN world=$world silver=6 feet=") {throw 'Changed note, owner or account on rejoin'}
if ($rows[5] -cnotmatch ' WEST_RELAY_ASK n=2 at=(\d+) gate=134-123 filed=1 read=1 age=(\d+) expired=false silver=6$' -or
    [int]$Matches[1] -le $filed -or [int]$Matches[1] -ge $seen+2400 -or
    [Math]::Abs([int]$Matches[1]-$seen-20*[int]$Matches[2]) -gt 80) {throw 'Re-reading does not match the original observation'}
$age=$Matches[2]
if ($rows[6] -cnotmatch " WEST_RELAY_ASK n=3 at=(\d+) gate=134-123 filed=1 read=1 age=$age expired=true silver=6$" -or
    [int]$Matches[1] -lt $seen+2400 -or [int]$Matches[1] -ge $filed+2400 -or
    $rows[7] -cnotmatch " REGIONAL_WEST_RELAY_OK batch=$batch walked=([\d.]+) flag=1 save=true ttl=2400 reports=1 silver=6$" -or
    [double]$Matches[1] -le 525) {throw 'Expired report replayed or delivery renewed its timer'}
