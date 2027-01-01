param([string[]]$Section,[string[]]$Order)
$ErrorActionPreference='Stop'
$frames=foreach($n in 'terms','issue','fork','slope','slit','west','road','approach','offer','moving','pair','again','safe'){"regional_patrol_exit_$n"}
$rows=@($Section -cmatch '^\[ATLAS\] (ORDER_(PAPERS|ISSUE)|SCOUT_(VIEW|ROAD)|EXIT_(REAR|ASK|TAKEN|WAIT|DISK|BACK|SAFE)|DETAIL_LOGIN|REGIONAL_PATROL_EXIT_OK) ')
$id='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
if(($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne 13 -or
    @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:reed ').Count -ne 1 -or
    @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_patrol_exit .* mode=SURVIVAL ').Count -ne 1 -or
    $rows[0] -cnotmatch " ORDER_PAPERS batch=($id) at=(\d+) fixture=priorRank merit=2 active=false supply=0 silver=6$"){
    throw 'No isolated prior commission or thirteen patrol views'
}
$batch=$Matches[1];$start=[long]$Matches[2]
if($rows[1] -cnotmatch " ORDER_ISSUE batch=$batch run=($id) at=(\d+) men=2 silver=6$" -or
    $Matches[1] -ceq $batch -or [long]$Matches[2] -le $start+3000){throw 'Patrol was not issued in person'}
$run=$Matches[1];$issued=[long]$Matches[2]
if($rows[2] -cnotmatch " SCOUT_VIEW run=$run y=([\d.]+) gap=([\d.]+) sight=true offroad=2 raider=20$" -or
    [double]$Matches[1] -lt 99.95 -or [double]$Matches[2] -le 40 -or [double]$Matches[2] -ge 65 -or
    $rows[3] -cnotmatch " SCOUT_ROAD run=$run first=([\d.]+) second=([\d.]+) raider=20$" -or
    [double]$Matches[1] -le 105 -or [double]$Matches[2] -le 105 -or
    $rows[4] -cnotmatch " EXIT_REAR run=$run west=true men=2 gap=([\d.]+) courier=6 raider=20$" -or
    [double]$Matches[1] -le 10 -or [double]$Matches[1] -gt 32){
    throw 'No actual west-side approach via the beacon slope, or combat already started'
}
if($rows[5] -cnotmatch " EXIT_ASK run=$run at=(\d+) firstRejected=true bound=false$" -or
    [long]$Matches[1] -le $issued){throw 'Bypassed a question or took over automatically'}
$asked=[long]$Matches[1]
if($rows[6] -cnotmatch " EXIT_TAKEN run=$run at=(\d+) clicks=3 crouch=true escort=true raider=20$" -or
    [long]$Matches[1] -lt $asked+8 -or [long]$Matches[1] -gt $asked+200 -or
    $rows[7] -cnotmatch " EXIT_WAIT run=$run metres=([\d.]+) still=(\d+) raider=20$" -or
    [double]$Matches[1] -le 16 -or [int]$Matches[2] -lt 20 -or
    $rows[8] -cnotmatch " EXIT_DISK world=(AtlasQA-$id) batch=$batch run=$run west=true rescue=ESCORT raider=20$"){
    throw 'Missing confirmation, actual escape or a live sentry on disk'
}
$world=$Matches[1]
if($rows[9] -cnotmatch " DETAIL_LOGIN world=$world silver=6 feet=" -or
    $rows[10] -cne "[ATLAS] EXIT_BACK run=$run ids=4 sameFeet=4 courier=6 raider=20" -or
    $rows[11] -cnotmatch " EXIT_SAFE run=$run courier=([\d.]+) first=([\d.]+) second=([\d.]+) men=2 rescue=SAFE raider=20$" -or
    [double]$Matches[1] -le 54 -or [double]$Matches[2] -le 52 -or [double]$Matches[3] -le 52 -or
    $rows[12] -cnotmatch " REGIONAL_PATROL_EXIT_OK batch=$batch run=$run clicks=3 signals=31 prior=2 silver=6 natural=true unarmed=true westWalk=([\d.]+)$" -or
    [double]$Matches[1] -le 66){
    throw 'Moved after reload or missing unarmed return of this patrol and the same courier'
}
