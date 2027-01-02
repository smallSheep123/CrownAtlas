param(
    [ValidatePattern('^[A-Za-z0-9]{1,32}$')][string]$Profile,
    [Parameter(Mandatory=$true)][ValidatePattern('^[a-z0-9_]+$')][string]$Route,
    [ValidateRange(5,20)][int]$Distance=12,
    [ValidateSet('Auto','One','Two','Three','Fresh')][string]$Compiler='Auto',
    [switch]$Plain,
    [switch]$Film,
    [string]$Assets='../../.minecraft/assets',
    [ValidatePattern('^[a-z0-9_]+$')][string]$Then,
    [ValidatePattern('^[a-z0-9_]+(,[a-z0-9_]+){0,2}$')][string]$NextWorld,
    [switch]$PreflightOnly,
    [switch]$Timings,
    [switch]$DrainUploads
)
# Independent ForgeGradle output is important when two clients are open.
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$lease=$null
# Only hints for choosing a worker. Gradle still validates every task input
# and output. In particular a new profile never inherits an old work directory.
function Open-SurveyCompiler {
    param([string]$Root,[string]$Choice)
    $pool=if ($Choice -eq 'Auto') {'WorkerOne','WorkerTwo','WorkerThree'} else {"Worker$Choice"}
    $workers=foreach ($key in $pool) {
        $bin=Join-Path $Root "qa-bin-$key"
        $cache=Join-Path $Root "qa-cache-$key"
        $smoke=Join-Path $bin 'classes/java/main/cn/crownatlas/AtlasSmoke.class'
        $warm=0
        if ([IO.Directory]::Exists($cache)) {
            if ([IO.Directory]::Exists("$bin/resources/surveyGeometry")) {$warm+=4}
            if ([IO.Directory]::Exists("$bin/resources/main")) {$warm+=2}
            if ([IO.File]::Exists($smoke)) {$warm++}
        }
        $file=Join-Path $Root "$key.lock"
        [pscustomobject]@{Key=$key;Path=$file;Weight=$warm;Used=[IO.File]::GetLastWriteTimeUtc($smoke)}
    }
    foreach ($item in ($workers | Sort-Object -Property Weight,Used -Descending)) {
        try {
            $handle=[IO.File]::Open($item.Path,[IO.FileMode]::OpenOrCreate,
                [IO.FileAccess]::ReadWrite,[IO.FileShare]::None)
        } catch [IO.IOException] {
            # Only a sharing or lock violation means "busy". Surface other IO failures.
            if ($Choice -eq 'Auto' -and ($_.Exception.HResult -band 65535) -in 32,33) {continue}
            throw
        }
        return [pscustomobject]@{Key=$item.Key;Lease=$handle}
    }
    throw 'All three survey compilers are busy. Retry with this profile after a client exits.'
}
function Assert-SurveyPost {
    param([string[]]$Section,[string]$Battle,[int]$Winner,[string]$End)
    $loser=3-$Winner
    $r=@($Section -cmatch '^\[ATLAS\] (POST_(RESULT|FLAG|CANCEL|HELD|SEAT|VISIT|SIGNED|DISK|LOGIN)|EAST_TICKET|EAST_LAND|REGIONAL_POST_OK) ')
    if ($r.Count -ne 14 -or $End -cnotmatch ' health=([\d.]+),([\d.]+),([\d.]+),([\d.]+)$') {
        throw 'Missing original casualties or courier visit'
    }
    $red=[int]([double]$Matches[1] -eq 0)+[int]([double]$Matches[2] -eq 0)
    $bay=[int]([double]$Matches[3] -eq 0)+[int]([double]$Matches[4] -eq 0)
    if ($r[0] -cne "[ATLAS] POST_RESULT batch=$Battle winner=$Winner ranks=2 losses=$red,$bay fee=4 silver=6" -or
        $r[1] -cnotmatch " n=1 side=$loser at=" -or $r[2] -cnotmatch " n=2 side=$Winner at=" -or
        $r[3] -cne "[ATLAS] POST_CANCEL side=$Winner held=false silver=6" -or
        $r[4] -cne "[ATLAS] POST_HELD batch=$Battle winner=$Winner silver=6") {
        throw 'Wrong victory, fallen count or post confirmation'
    }
    if ($r[5] -cne '[ATLAS] EAST_TICKET from=3 to=0 price=1 purse=6' -or
        $r[6] -cnotmatch '^\[ATLAS\] EAST_LAND town=0 silver=5 metres=([\d.]+) feet=' -or
        [math]::Abs([double]$Matches[1]-521.454) -gt .005 -or
        $r[7] -cnotmatch '^\[ATLAS\] POST_SEAT rides=1 arrivals=1 silver=5 fare=1 ghost=false driven=([\d.]+) maxStride=([\d.]+) seated=(\d+)$' -or
        [math]::Abs([double]$Matches[1]-521.454) -gt .005 -or [double]$Matches[2] -gt .502 -or [int]$Matches[3] -lt 1043 -or
        $r[8] -cnotmatch '^\[ATLAS\] POST_VISIT n=1 bernard=([a-f0-9-]{36}) feet=') {
        throw 'Missing west coach, fare or actual delivery visit'
    }
    $recipient=$Matches[1]
    if ($r[9] -cne "[ATLAS] POST_SIGNED batch=$Battle bernard=$recipient before=5 fee=4 silver=9" -or
        $r[10] -cnotmatch "^\[ATLAS\] POST_DISK world=(AtlasQA-[a-f0-9-]{36}) batch=$Battle silver=9 delivered=true order=OPEN$" -or
        $r[11] -cnotmatch "^\[ATLAS\] POST_LOGIN world=$($Matches[1]) silver=9 feet=" -or
        $r[12] -cnotmatch "^\[ATLAS\] POST_VISIT n=2 bernard=$recipient feet=" -or
        $r[13] -cnotmatch "^\[ATLAS\] REGIONAL_POST_OK batch=$Battle winner=$Winner joined=false posts=2 fee=4 fare=1 silver=9 visits=2 repeated=false order=OPEN rejoin=true walked=([\d.]+)$" -or
        [double]$Matches[1] -le 780) {throw 'Courier reward, old order, saved world or identity changed'}
}
function Assert-SurveyPay {
    param([string[]]$Section,[string]$Battle,[string]$Saved)
    $pay=@($Section -cmatch '^\[ATLAS\] (FRONT_PAY_[A-Z]+|FRONT_POST|FRONT_SERVICE_OK|SERVICE_DISK|SERVICE_LOGIN) ')
    if ($pay.Count -ne 13 -or
        $pay[2] -cnotmatch ' n=3 side=2 at=' -or
        $pay[3] -cne '[ATLAS] FRONT_PAY_ENEMY side=2 due=0 silver=6' -or
        $pay[4] -cnotmatch ' n=4 side=1 at=' -or
        $pay[5] -cne '[ATLAS] FRONT_PAY_CANCEL side=1 due=1 amount=6 silver=6' -or
        $pay[6] -cne "[ATLAS] FRONT_PAY_CREDIT batch=$Battle silver=12 merit=1" -or
        $pay[7] -cne "[ATLAS] FRONT_PAY_DISK world=$Saved batch=$Battle silver=12 paid=true" -or
        $pay[8] -cne "[ATLAS] SERVICE_DISK world=$Saved batch=$Battle rank=REGULAR merit=1" -or
        $pay[9] -cnotmatch "^\[ATLAS\] SERVICE_LOGIN world=$Saved silver=12 feet=" -or
        $pay[10] -cnotmatch ' n=5 side=1 at=' -or
        $pay[11] -cne "[ATLAS] FRONT_PAY_OK batch=$Battle hints=1 silver=12 merit=1 unpaid=0 enemy=false repeated=false" -or
        $pay[12] -cne "[ATLAS] FRONT_SERVICE_OK batch=$Battle announced=2 awards=1 retired=false merit=1") {
        throw 'Missing enemy refusal, voluntary payment or durable one-time receipt'
    }
}
function Assert-SurveyBows {
    param([string[]]$Section,[string]$First,[string]$Saved)
    $muster=@($Section -cmatch '^\[ATLAS\] BOW_MUSTER ')
    if (@($Section -ceq "[ATLAS] FRONT_SERVICE_OK batch=$First announced=2 awards=1 retired=false merit=1").Count -ne 1 -or
        $muster.Count -ne 1 -or $muster[0] -cnotmatch "^\[ATLAS\] BOW_MUSTER batch=([a-f0-9-]{36}) previous=$First red=2 bay=2$") {
        throw 'Missing retained rank or second muster'
    }
    $second=$Matches[1]
    $clock=@($Section -cmatch '^\[ATLAS\] BOW_CLOCK ')
    if ($second -ceq $First -or $clock.Count -ne 1 -or
        $clock[0] -cnotmatch "^\[ATLAS\] BOW_CLOCK localQA=true world=$Saved previous=$First skipped=([1-9]\d*) opening=\d+$" -or
        [long]$Matches[1] -ge 48000) {throw 'Invalid QA truce acceleration'}
    $doors=@($Section -cmatch '^\[ATLAS\] BOW_POST ')
    $end=@($Section -cmatch '^\[ATLAS\] BOW_TRUCE ')
    if ($doors.Count -ne 2 -or $doors[0] -cnotmatch " batch=$second n=1 at=" -or $doors[1] -cnotmatch " batch=$second n=2 at=" -or
        @($Section -ceq "[ATLAS] BOW_ADDED batch=$second original=4 red=3 bay=3 arrows=8,8 declined=true").Count -ne 1 -or
        @($Section -ceq "[ATLAS] BOW_START batch=$second wait=3000 neutral=true").Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] BOW_DISK world=$Saved batch=$second spent=[1-8],[1-8] rank=REGULAR merit=1$").Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] BOW_LOGIN world=$Saved silver=6 feet=").Count -ne 1 -or
        $end.Count -ne 1 -or $end[0] -cnotmatch "^\[ATLAS\] BOW_TRUCE batch=$second ticks=([1-9]\d*) owner=([12]) arrows=[0-8],[0-8]$" -or
        [long]$Matches[1] -gt 1100) {throw 'Missing six-person muster, second save, truce or stone post'}
    $owner=$Matches[2]
    $arrows=@{}
    $struck=@{}
    $red=0
    $bay=0
    foreach ($line in ($Section -cmatch '^\[ATLAS\] BOW_(FLIGHT|HIT) ')) {
        if ($line -cmatch "^\[ATLAS\] BOW_FLIGHT batch=$second side=([12]) slot=([24]) arrow=([a-f0-9-]{36})$") {
            if ($arrows.ContainsKey($Matches[3]) -or 2*[int]$Matches[1] -ne [int]$Matches[2]) {throw 'Duplicate or wrong bow'}
            $arrows[$Matches[3]]=$Matches[1]
            if ($Matches[1] -ceq '1') {$red++} else {$bay++}
        } elseif ($line -cmatch "^\[ATLAS\] BOW_HIT batch=$second side=([12]) target=([12]) loss=([\d.]+) arrow=([a-f0-9-]{36})$") {
            if ($Matches[1] -ceq $Matches[2] -or $arrows[$Matches[4]] -cne $Matches[1] -or
                $struck.ContainsKey($Matches[4]) -or [double]$Matches[3] -le 0) {throw 'Unverified arrow damage'}
            $struck[$Matches[4]]=$true
        } else {throw 'Foreign arrow or battle'}
    }
    if (!$struck.Count -or !$red -or !$bay -or $red -gt 8 -or $bay -gt 8 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_BOW_OK batch=$second previous=$First posts=2 fired=$red,$bay hits=$($struck.Count) neutral=true owner=$owner merit=1 saved=true silver=6 walked=[\d.]+$").Count -ne 1) {
        throw 'Missing live arrows from both sides, damage or preserved service'
    }
}
function Assert-SurveyRescue {
    param([string[]]$Section,[string]$Saved,[string]$Battle,[string]$Run)
    $steps=@($Section -cmatch '^\[ATLAS\] (RESCUE_\w+|DETAIL_(CLEAR|LOGIN)|REGIONAL_FRONT_RESCUE_OK) ')
    if ($steps.Count -ne 9 -or
        $steps[0] -cnotmatch "^\[ATLAS\] RESCUE_SEEN run=$Run body=([a-f0-9-]{36}) gap=([\d.]+)$" -or
        [double]$Matches[2] -le 16 -or [double]$Matches[2] -gt 40) {throw 'No visible choice before the fight'}
    $body=$Matches[1]
    if ($body -cin $Run,$Battle -or $steps[1] -cnotmatch "^\[ATLAS\] DETAIL_CLEAR run=$Run " -or
        $steps[2] -cnotmatch "^\[ATLAS\] RESCUE_HELP run=$Run body=$body gap=([\d.]+) empty=true$" -or
        [double]$Matches[1] -gt 3.25 -or [double]$Matches[1] -le 0 -or
        $steps[3] -cne "[ATLAS] RESCUE_RETRY run=$Run body=$body") {throw 'Missing close assistance after combat'}
    if ($steps[4] -cnotmatch "^\[ATLAS\] RESCUE_DISK world=$Saved run=$Run state=ESCORT feet=\(" -or
        $steps[5] -cnotmatch "^\[ATLAS\] DETAIL_LOGIN world=$Saved silver=6 feet=" -or
        $steps[6] -cnotmatch "^\[ATLAS\] RESCUE_BACK run=$Run body=$body walked=([\d.]+)$" -or
        [double]$Matches[1] -lt 1 -or [double]$Matches[1] -gt 18 -or
        $steps[7] -cnotmatch "^\[ATLAS\] RESCUE_HOME run=$Run body=$body walked=([\d.]+) silver=6$" -or
        [double]$Matches[1] -le 50 -or
        $steps[8] -cne "[ATLAS] REGIONAL_FRONT_RESCUE_OK batch=$Battle run=$Run body=$body saved=true safe=true repeat=false silver=6") {
        throw 'Missing courier, replaced escort or changed purse'
    }
}
function Assert-SurveyCaptain {
    param([string[]]$Section,[string]$First,[string]$Saved,[switch]$Patrol,[switch]$Rescue)
    $waves=if ($Patrol) {1} else {2}
    $clocks=@($Section -cmatch '^\[ATLAS\] CAPTAIN_CLOCK ')
    $openings=@($Section -cmatch '^\[ATLAS\] CAPTAIN_OPEN ')
    $starts=@($Section -cmatch '^\[ATLAS\] CAPTAIN_START ')
    $ends=@($Section -cmatch '^\[ATLAS\] CAPTAIN_END ')
    $joined=@($Section -cmatch '^\[ATLAS\] CAPTAIN_JOIN ')
    if ($clocks.Count -ne $waves -or $openings.Count -ne $waves -or $starts.Count -ne $waves -or $ends.Count -ne $waves -or
        $joined.Count -ne $waves -or
        @($Section -ceq "[ATLAS] FRONT_SERVICE_OK batch=$First announced=2 awards=1 retired=false merit=1").Count -ne 1) {
        throw 'Missing first earned term or two subsequent fights'
    }
    $batches=@($First)
    for ($i=0;$i -lt $waves;$i++) {
        $previous=$batches[$i]
        $wave=$i+2
        if ($clocks[$i] -cnotmatch "^\[ATLAS\] CAPTAIN_CLOCK world=$Saved localQA=true wave=$($i+1) batch=$previous at=(\d+) skipped=(\d+) opening=(\d+)$") {
            throw 'Unverified captain truce advance'
        }
        $at=[long]$Matches[1]
        $skip=[long]$Matches[2]
        $opening=[long]$Matches[3]
        if ($skip -le 0 -or $skip -ge 48000 -or $at+$skip+1 -ne $opening -or
            $openings[$i] -cnotmatch "^\[ATLAS\] CAPTAIN_OPEN wave=$wave batch=([a-f0-9-]{36}) previous=$previous at=$opening$" -or
            $Matches[1] -cin $batches) {throw 'Reused campaign or skipped a live engagement'}
        $batch=$Matches[1]
        $batches+=$batch
        $neutral=if ($i -eq 0) {'false'} else {'true'}
        if ($joined[$i] -cne "[ATLAS] CAPTAIN_JOIN wave=$wave batch=$batch side=1" -or
            $starts[$i] -cne "[ATLAS] CAPTAIN_START wave=$wave batch=$batch wait=3000 neutral=$neutral" -or
            $ends[$i] -cnotmatch "^\[ATLAS\] CAPTAIN_END wave=$wave batch=$batch ticks=([1-9]\d*) owner=([12]) red=[1-9]\d* bay=[1-9]\d* order=0 merit=2$" -or
            [int]$Matches[1] -gt 1100 -or (!$i -and $Matches[2] -ne '1')) {throw 'Missing real battle or service victory'}
        $winner=$Matches[2]
    }
    $second=$batches[1]
    if (!$Patrol) {$third=$batches[2]}
    $hits=@($Section -cmatch '^\[ATLAS\] CAPTAIN_HIT ')
    if (!$hits.Count) {throw 'No second personal strike'}
    for ($i=0;$i -lt $hits.Count;$i++){
        if ($hits[$i] -cnotmatch "^\[ATLAS\] CAPTAIN_HIT batch=$second n=$($i+1) slot=[35] before=([\d.]+) after=([\d.]+)$" -or
            [double]$Matches[2] -ge [double]$Matches[1]) {throw 'No loss from personal strike'}
    }
    $posts=@($Section -cmatch '^\[ATLAS\] CAPTAIN_POST ')
    if ($Patrol) {
        if ($posts.Count -ne 2 -or @($Section -ceq "[ATLAS] CAPTAIN_RANK batch=$second rank=CAPTAIN merit=2").Count -ne 1) {
            throw 'Missing real commission after victory'
        }
        $rows=@($Section -cmatch '^\[ATLAS\] (DETAIL_(ISSUE|WATCH|CLEAR|DISK|LOGIN|HOME)|REGIONAL_FRONT_PATROL_OK) ')
        if ($rows.Count -ne 7 -or $rows[0] -cnotmatch "^\[ATLAS\] DETAIL_ISSUE batch=$second run=([a-f0-9-]{36}) men=2 silver=6$") {
            throw 'No distinct patrol issue'
        }
        $run=$Matches[1]
        $hits=@($Section -cmatch '^\[ATLAS\] DETAIL_HIT ')
        if ($run -cin $batches -or !$hits.Count -or $rows[1] -cnotmatch "^\[ATLAS\] DETAIL_WATCH run=$run gap=([\d.]+) hp=20$" -or
                [double]$Matches[1] -le 32) {throw 'Road guard not posted before arrival'}
        $hp=20.0
        for ($i=0;$i -lt $hits.Count;$i++) {
            if ($hits[$i] -cnotmatch "^\[ATLAS\] DETAIL_HIT run=$run n=$($i+1) before=([\d.]+) after=([\d.]+)$" -or
                    [double]$Matches[1] -ne $hp -or [double]$Matches[2] -ge $hp) {throw 'Unverified roadside damage'}
            $hp=[double]$Matches[2]
        }
        if ($hp -ne 0 -or $rows[2] -cnotmatch "^\[ATLAS\] DETAIL_CLEAR run=$run hits=$($hits.Count) hp=([\d.]+),([\d.]+)$" -or
                $rows[3] -cne "[ATLAS] DETAIL_DISK world=$Saved batch=$second run=$run hp=$($Matches[1]),$($Matches[2]) raider=0" -or
                $rows[4] -cnotmatch "^\[ATLAS\] DETAIL_LOGIN world=$Saved silver=6 feet=") {throw 'Patrol altered on disk'}
        if ($rows[5] -cnotmatch "^\[ATLAS\] DETAIL_HOME run=$run living=([12]) wounded=([012]) dead=([01]) walked=([\d.]+) first=([\d.]+) second=([\d.]+)$" -or
                [int]$Matches[1]+[int]$Matches[3] -ne 2 -or [int]$Matches[2] -gt [int]$Matches[1] -or
                [double]$Matches[4] -le 175 -or [math]::Max([double]$Matches[5],[double]$Matches[6]) -le 158 -or
                $rows[6] -cnotmatch "^\[ATLAS\] REGIONAL_FRONT_PATROL_OK batch=$second run=$run grade=CAPTAIN earned=2 silver=6 saved=true clear=true returned=true repeat=false walked=([\d.]+)$" -or
                [double]$Matches[1] -le 370) {throw 'Missing arrival or double issue check'}
        if ($Rescue) {Assert-SurveyRescue $Section $Saved $second $run}
        elseif (@($Section -cmatch '^\[ATLAS\] RESCUE_').Count) {throw 'Unexpected rescue on the unassisted route'}
        return
    }
    if ($posts.Count -ne 5) {throw 'Unexpected number of gate visits'}
    for ($i=0;$i -lt 5;$i++) {
        $banner=if ($i -eq 2) {2} else {1}
        $battle=if ($i -lt 2) {$second} else {$third}
        if ($posts[$i] -cnotmatch "^\[ATLAS\] CAPTAIN_POST n=$($i+1) batch=$battle side=$banner at=") {throw 'Wrong gate post'}
    }
    $records=@($Section -cmatch '^\[ATLAS\] CAPTAIN_(RANK|ORDER|DRESS|BOWS|DISK|LOGIN|RETURN|FOCUS) ')
    if ($records.Count -ne 8 -or $records[0] -cne "[ATLAS] CAPTAIN_RANK batch=$second rank=CAPTAIN merit=2" -or
        $records[1] -cnotmatch "^\[ATLAS\] CAPTAIN_ORDER batch=$third side=1 ranks=4 west=([a-f0-9-]{36}) east=([a-f0-9-]{36})$" -or
        $Matches[1] -ceq $Matches[2] -or
        $records[2] -cnotmatch "^\[ATLAS\] CAPTAIN_DRESS batch=$third west=(\d+) east=(\d+) travel=([\d.]+),([\d.]+) feet=" -or
        [long]$Matches[1] -ge [long]$Matches[2] -or [double]$Matches[3] -le 1.8 -or [double]$Matches[4] -le 1.8 -or
        $records[3] -cne "[ATLAS] CAPTAIN_BOWS batch=$third ranks=6 arrows=8,8 order=1" -or
        $records[4] -cne "[ATLAS] CAPTAIN_DISK world=$Saved batch=$third order=1 ranks=6 arrows=8,8 merit=2" -or
        $records[5] -cnotmatch "^\[ATLAS\] CAPTAIN_LOGIN world=$Saved silver=6 feet=" -or
        $records[6] -cne "[ATLAS] CAPTAIN_RETURN batch=$third order=1 ranks=6 arrows=8,8 merit=2" -or
        $records[7] -cnotmatch "^\[ATLAS\] CAPTAIN_FOCUS batch=$third target=3 age=(\d+)$" -or [int]$Matches[1] -ge 120 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_CAPTAIN_OK first=$First last=$third posts=5 hits=$($hits.Count) awards=2 merit=2 order=0 silver=6 saved=true owner=$winner walked=[\d.]+$").Count -ne 1) {
        throw 'Missing commission, physical flanking order, renewed roster or focus on the west guard'
    }
}
function Assert-SurveyReedAppeal {
    param([string[]]$Section,[string[]]$Order)
    $more='oath','hint','desk','review','restored','reopen'
    $sequence='regional_front_flag,regional_front_muster,regional_appeal_'+($more -join ',regional_appeal_')
    $start=@($Section -cmatch '^\[ATLAS\] FRONT_MUSTER ')
    if (($Order -join ',') -cne $sequence -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:reed ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_reed_appeal .* mode=SURVIVAL ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] FRONT_POST n=1 side=1 at=').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] FRONT_(CHOICE|BLOW) ').Count -ne 0 -or
        $start.Count -ne 1 -or $start[0] -cnotmatch '^\[ATLAS\] FRONT_MUSTER batch=([a-f0-9-]{36}) red=2 bay=2 hp=80 owner=1$'){
        throw 'Missing Reed start, civilian walk or post'
    }
    $first=$Matches[1]
    $r=@($Section -cmatch '^\[ATLAS\] (APPEAL_(OATH|HISTORY|DESK|RESTORED|DISK|LOGIN)|REGIONAL_REED_APPEAL_OK) ')
    if ($r.Count -ne 8 -or $r[0] -cne "[ATLAS] APPEAL_OATH batch=$first rank=RECRUIT next=3" -or
        $r[1] -cnotmatch "^\[ATLAS\] APPEAL_HISTORY localQA=true world=(AtlasQA-[a-f0-9-]{36}) first=$first batch=([a-f0-9-]{36}) at=(\d+) end=(\d+) modeled=regular,refusal,availability rank=REGULAR merit=1 held=true fare=2$"){
        throw 'Missing enlistment or isolated prior service fixture'
    }
    $saved=$Matches[1]
    $batch=$Matches[2]
    $advance=[long]$Matches[4]-[long]$Matches[3]
    if ($first -ceq $batch -or $advance -le 157400 -or $advance -gt 160400 -or
        $r[2] -cne "[ATLAS] APPEAL_DESK batch=$batch xyz=1104,88,46 crouch=false held=true" -or
        $r[3] -cne "[ATLAS] APPEAL_DESK batch=$batch xyz=1104,88,46 crouch=true held=true" -or
        $r[4] -cne "[ATLAS] APPEAL_RESTORED batch=$batch fare=1 rank=REGULAR merit=1 silver=6" -or
        $r[5] -cne "[ATLAS] APPEAL_DISK world=$saved batch=$batch rank=REGULAR held=false reports=0 merit=1" -or
        $r[6] -cnotmatch "^\[ATLAS\] APPEAL_LOGIN world=$saved silver=6 feet=" -or
        $r[7] -cne "[ATLAS] REGIONAL_REED_APPEAL_OK batch=$batch hints=1 review=1 restored=1 merit=1 reports=0 silver=6 fare=1 saved=true mayRetire=true"){
        throw 'Changed offer, ledger, rank, fare, receipt or world in appeal'
    }
}
function Assert-SurveyMuster {
    param([string[]]$Section,[string[]]$Order)
    $more='oath','free','road','call','choice','cancel','refused','report','once','reopen','neutral'
    $sequence='regional_front_flag,regional_front_muster,regional_muster_'+($more -join ',regional_muster_')
    $first=@($Section -cmatch '^\[ATLAS\] FRONT_MUSTER ')
    if (($Order -join ',') -cne $sequence -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:reed ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_front_muster .* mode=SURVIVAL ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] FRONT_POST n=1 side=1 at=').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] FRONT_(CHOICE|BLOW) ').Count -ne 0 -or
        $first.Count -ne 1 -or $first[0] -cnotmatch '^\[ATLAS\] FRONT_MUSTER batch=([a-f0-9-]{36}) red=2 bay=2 hp=80 owner=1$') {
        throw 'Missing civilian walk or unexpected voluntary battle'
    }
    $batch=$Matches[1]
    $seen=@($batch)
    $clocks=@($Section -cmatch '^\[ATLAS\] MUSTER_CLOCK ')
    $openings=@($Section -cmatch '^\[ATLAS\] MUSTER_OPEN ')
    if ($clocks.Count -ne 3 -or $openings.Count -ne 3 -or
        @($Section -ceq "[ATLAS] MUSTER_SIGN batch=$batch rank=RECRUIT side=1 next=3").Count -ne 1) {
        throw 'Expected a fresh oath and exactly three QA advances'
    }
    for ($i=0;$i -lt 3;$i++) {
        if ($clocks[$i] -cnotmatch "^\[ATLAS\] MUSTER_CLOCK localQA=true world=(AtlasQA-[a-f0-9-]{36}) from=$($i+1) batch=$batch at=(\d+) skipped=(\d+) opening=(\d+)$") {
            throw 'Wrong world or campaign in QA time record'
        }
        if (!$i) {$saved=$Matches[1]}
        $at=[long]$Matches[2]
        $skipped=[long]$Matches[3]
        $opening=[long]$Matches[4]
        if ($saved -cne $Matches[1] -or $opening -ne $at+$skipped+1 -or $skipped -lt 49100 -or $skipped -ge 52100 -or
            $openings[$i] -cnotmatch "^\[ATLAS\] MUSTER_OPEN wave=$($i+2) batch=([a-f0-9-]{36}) at=$opening next=$(2-$i)$" -or
            $Matches[1] -cin $seen) {throw 'Skipped ordinary muster or repeated battle'}
        $batch=$Matches[1]
        $seen+=$batch
    }
    $actions=@($Section -cmatch '^\[ATLAS\] MUSTER_(NOTICE|CALL|POST|REFUSED|REPORT|DISK|LOGIN) ')
    if ($actions.Count -ne 8 -or $actions[0] -cne '[ATLAS] MUSTER_NOTICE n=1 step=CLOCK' -or
        $actions[1] -cnotmatch "^\[ATLAS\] MUSTER_CALL batch=$batch elapsed=(\d+) reports=0$" -or [long]$Matches[1] -ge 1200 -or
        $actions[2] -cnotmatch '^\[ATLAS\] MUSTER_POST n=2 side=1 at=' -or
        $actions[3] -cne "[ATLAS] MUSTER_REFUSED batch=$batch reports=0 held=false" -or
        $actions[4] -cne "[ATLAS] MUSTER_REPORT batch=$batch reports=1 neutral=true" -or
        $actions[5] -cne "[ATLAS] MUSTER_DISK world=$saved batch=$batch rank=RECRUIT reports=1 merit=0" -or
        $actions[6] -cnotmatch "^\[ATLAS\] MUSTER_LOGIN world=$saved silver=6 feet=" -or
        $actions[7] -cnotmatch '^\[ATLAS\] MUSTER_POST n=3 side=1 at=' -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_MUSTER_OK batch=$batch waves=4 orders=1 posts=3 reports=1 held=false neutral=true merit=0 silver=6 saved=true walkedAfterOath=[\d.]+$").Count -ne 1) {
        throw 'Missing personal call, amended refusal, independent report or same-world return'
    }
}
function Assert-SheafMount {
    param([string[]]$Section,[string[]]$Order,[string]$Name,[string[]]$ArrowLabels=@())
    $sequence=@('ask','take','return','loaded','gate','road','west','deliver','receipt','east','quote','sold' |
        ForEach-Object {"regional_sheaf_mount_$_"})
    $sequence+=$ArrowLabels
    $sequence+='regional_sheaf_mount_ride','regional_sheaf_mount_park','regional_sheaf_mount_back'
    $cash=1;$arrows=0
    if ($ArrowLabels.Count) {$cash=0;$arrows=12}
    $events=@($Section -cmatch '^\[ATLAS\] (PARCEL_(ASK|CHANGE|ARRIVE|OK)|SHEAF_(ROAD|SOLD|DISK|LOGIN)|REGIONAL_SHEAF_MOUNT_OK) ')
    if (($Order -join ',') -cne ($sequence -join ',') -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:wheat ').Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Name .* mode=SURVIVAL ").Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] (COACH_SEAT|MARCH_TICKET|MARCH_DISTANCE|MARCH_RIDE_OK) ').Count -or
        $events.Count -ne 12 -or
        $events[0] -cnotmatch '^\[ATLAS\] PARCEL_ASK kind=SEED silver=6 map=false target=' -or
        $events[1] -cne '[ATLAS] PARCEL_CHANGE kind=SEED n=1 grams=6000 silver=6 held=true' -or
        $events[2] -cne '[ATLAS] PARCEL_CHANGE kind=SEED n=2 grams=0 silver=6 held=false' -or
        $events[3] -cne '[ATLAS] PARCEL_CHANGE kind=SEED n=3 grams=6000 silver=6 held=true' -or
        $events[4] -cnotmatch '^\[ATLAS\] SHEAF_ROAD from=115 to=123 fare=0 metres=1573 silver=6 grams=6000 walked=([\d.]+) ticks=(\d+) grounded=(\d+) feet=' -or
        [double]$Matches[1] -lt 1560 -or [int]$Matches[2] -le 4250 -or [int]$Matches[3]*10 -lt [int]$Matches[2]*8 -or
        $events[5] -cne '[ATLAS] PARCEL_ARRIVE kind=SEED silver=6 held=true automatic=false' -or
        $events[6] -cne '[ATLAS] PARCEL_CHANGE kind=SEED n=4 grams=0 silver=13 held=false' -or
        $events[7] -cnotmatch '^\[ATLAS\] PARCEL_OK kind=SEED from=115 to=123 returned=1 fare=0 paid=7 silver=13 grams=0 duplicate=false fixture=false walked=' -or
        $events[8] -cnotmatch '^\[ATLAS\] SHEAF_SOLD horse=([a-f0-9-]{36}) cost=12 silver=1 cancelled=true same=true feet=') {
        throw "Missing street walk, seed receipt or Goldvale horse purchase at $Name"
    }
    $horse=$Matches[1]
    if ($events[9] -cnotmatch "^\[ATLAS\] SHEAF_DISK horse=$horse silver=$cash arrows=$arrows parked=" -or
        $events[10] -cnotmatch "^\[ATLAS\] SHEAF_LOGIN world=AtlasQA-[a-f0-9-]{36} silver=$cash feet=" -or
        $events[11] -cnotmatch "^\[ATLAS\] REGIONAL_SHEAF_MOUNT_OK horse=$horse silver=$cash arrows=$arrows east=([\d.]+) ridden=([\d.]+) mounted=(\d+) elapsed=(\d+) reload=true natural=true fixture=false duplicate=false feet=" -or
        [double]$Matches[1] -le 232 -or [double]$Matches[2] -le 115 -or [int]$Matches[3] -le 160 -or [int]$Matches[4] -lt 4250) {
        throw "Wrong mount, luggage, silver or parking position at $Name"
    }
}
function Assert-SurveySeedRelay {
    param([string[]]$Section)
    $seats=@($Section -cmatch '^\[ATLAS\] COACH_SEAT ')
    $watch=@($Section -cmatch '^\[ATLAS\] COACH_WATCH ')
    if ($seats.Count -ne 6 -or $watch.Count -ne 2 -or
        @($Section -cmatch '^\[ATLAS\] COACH_(DAMAGE|TARGET) ').Count -gt 0 -or
        $watch[0] -cnotmatch '^\[ATLAS\] COACH_WATCH stop=134 day=\d+ damage=0.0 spawning=true monsters=0$' -or
        $watch[1] -cnotmatch '^\[ATLAS\] COACH_WATCH stop=135 day=(\d+) damage=0.0 spawning=true monsters=0$' -or
        [long]$Matches[1] -lt 17500) {throw 'Unverified settlements or passenger damage'}
    $stops=115,123,134,135
    $last=0
    for($i=0;$i -lt 6;$i++){
        $j=$i -shr 1
        $state=if($i%2){'off'}else{'on'}
        if($seats[$i] -cnotmatch "^\[ATLAS\] COACH_SEAT $state from=$($stops[$j]) to=$($stops[$j+1]) day=(\d+) hp=20\.0 food=\d+ totalDamage=0\.0 blocked=(\d+) acquired=0$" -or
            [long]$Matches[1] -le $last) {throw "Missing survival seat or non-monotonic time at $i"}
        $last=[long]$Matches[1]
    }
    $events=@($Section -cmatch '^\[ATLAS\] (PARCEL_OK|RELAY_(GUIDE|CROSS|TICKET|DISTANCE|RIDE_OK|DISK|LOGIN|SHORT|PAD)|REGIONAL_SEED_RELAY_OK) ')
    if ($events.Count -ne 16 -or $events[0] -cnotmatch '^\[ATLAS\] PARCEL_OK kind=SEED ' -or
        $events[6] -cnotmatch '^\[ATLAS\] RELAY_DISK world=(AtlasQA-[a-f0-9-]{36}) silver=7 grams=0 settled=true feet=') {
        throw 'Missing delivered seed receipt or save at the ferry'
    }
    $world=$Matches[1]
    if ($events[7] -cnotmatch "^\[ATLAS\] RELAY_LOGIN world=$world silver=7 feet=") {throw 'Wrong passenger save or purse'}
    foreach ($leg in 0,1) {
        if ($leg -eq 0) {
            $i=1;$road='from=123 to=134';$before=10;$after=7;$fare=3;$metres=2370;$back='true'
        } else {
            $i=8;$road='from=134 to=135';$before=7;$after=3;$fare=4;$metres=2641;$back='false'
        }
        $ticket="$road fare=$fare"
        $paid="$ticket silver=$after metres=$metres"
        if ($events[$i] -cne "[ATLAS] RELAY_GUIDE $road silver=$before map=false" -or
            $events[$i+1] -cnotmatch "^\[ATLAS\] RELAY_CROSS $road silver=$before feet=" -or
            $events[$i+2] -cne "[ATLAS] RELAY_TICKET $ticket silver=$before metres=$metres" -or
            $events[$i+3] -cnotmatch "^\[ATLAS\] RELAY_DISTANCE $paid ticks=(\d+) peak=" -or
            [int]$Matches[1] -lt (2*$metres-1) -or
            $events[$i+4] -cne "[ATLAS] RELAY_RIDE_OK $paid active=false return=$back ghost=false fixture=false ticks=$($Matches[1])") {
            throw "Invalid transfer, fare, travel time or return offer at $road"
        }
    }
    if ($events[13] -cne '[ATLAS] RELAY_SHORT from=135 to=134 fare=4 silver=3 ride=false guide=136' -or
        $events[14] -cnotmatch '^\[ATLAS\] RELAY_PAD silver=3 map=false target=' -or
        $events[15] -cnotmatch '^\[ATLAS\] REGIONAL_SEED_RELAY_OK legs=3 metres=6584 paid=10 earned=7 silver=3 grams=0 reload=true map=false fixture=false natural=true walked=\[([\d.]+), ([\d.]+), ([\d.]+)\] dayTime=(\d+) feet=' -or
        [double]$Matches[1] -le 225 -or [double]$Matches[2] -le 225 -or [double]$Matches[3] -le 160 -or [long]$Matches[4] -le 13000) {
        throw 'Missing north gate directions, unavailable return fare or walk to the felt counter'
    }
}
function Assert-SurveySandNews {
    param([string[]]$Section,[string[]]$Order,[switch]$Intel)
    $route=if($Intel){'regional_sand_intel'}else{'regional_sand_news'}
    $frames='ask','march','muster','battle','fares','ticket' | ForEach-Object {"regional_alarm_$_"}
    $rows=@($Section -cmatch '^\[ATLAS\] (ALARM_|REGIONAL_SAND_NEWS_OK )')
    if(($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne 9 -or
            @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:wheat ').Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$route .* mode=SURVIVAL ").Count -ne 1 -or
            $rows[0] -cnotmatch '^\[ATLAS\] ALARM_CLOCK world=AtlasQA-[a-f0-9-]{36} localQA=true before=(\d+) at=15540 first=16000 silver=6$' -or
            [int]$Matches[1] -lt 1 -or [int]$Matches[1] -ge 2000 -or
            $rows[1] -cnotmatch '^\[ATLAS\] ALARM_NEWS n=1 key=march gate=coach/115/123 tick=(\d+) troops=0/0 west=3 south=4 silver=6$' -or
            [int]$Matches[1] -lt 15540 -or [int]$Matches[1] -ge 16000 -or
            $rows[2] -cnotmatch '^\[ATLAS\] ALARM_MUSTER batch=([a-f0-9-]{36}) tick=16000 alive=12/12$'){
        throw 'Missing fresh Wheat gate, one clock fixture, coachman or independent muster'
    }
    $batch=$Matches[1]
    if($rows[3] -cnotmatch '^\[ATLAS\] ALARM_NEWS n=2 key=muster gate=coach/115/123 tick=(\d+) troops=12/12 west=3 south=4 silver=6$' -or
            [int]$Matches[1] -le 16000 -or [int]$Matches[1] -ge 17400 -or
            $rows[4] -cne "[ATLAS] ALARM_WAR batch=$batch tick=17400 troops=12/12" -or
            $rows[5] -cnotmatch '^\[ATLAS\] ALARM_NEWS n=3 key=battle gate=coach/115/123 tick=(\d+) troops=([1-9]|1[01])/([1-9]|1[01]) west=3 south=4 silver=6$' -or
            [int]$Matches[1] -lt 18300 -or [int]$Matches[1] -ge 18900 -or
            $rows[6] -cnotmatch "^\[ATLAS\] ALARM_TRUCE batch=$batch tick=18900 winner=([12]) alive=4/4 remaining=48000$"){
        throw 'Missing real losses on both sides, shared battle or two-day truce'
    }
    $winner=$Matches[1]
    if($winner -eq '1'){$side='wheat';$fares='west=2 south=4'}else{$side='copper';$fares='west=3 south=3'}
    if($rows[7] -cnotmatch "^\[ATLAS\] ALARM_NEWS n=4 key=$side gate=coach/115/123 tick=(\d+) troops=4/4 $fares silver=6$" -or
            [int]$Matches[1] -lt 18900 -or [int]$Matches[1] -ge 66900 -or
            $rows[8] -cnotmatch "^\[ATLAS\] REGIONAL_SAND_NEWS_OK batch=$batch winner=$winner asks=4 offers=5 ticket=3 silver=6 loaded=0 bodies=0 walked=([\d.]+)$" -or
            [double]$Matches[1] -le 5 -or [double]$Matches[1] -ge 9){
        throw 'Wrong post-battle fare or unintended payment during a distant conversation'
    }
}

function Assert-SurveyPatrolSupply {
    param([string[]]$Section,[string[]]$Order,[bool]$Dry)
    if($Dry){
        $route='regional_patrol_rearm';$fixture='priorEight';$prior=8
        $names='choice','terms','issue','stores','empty','offer','filled','again','held','aim','hit'
    }else{
        $route='regional_patrol_supply';$fixture='none';$prior=0
        $names='choice','terms','issue','stores','held','aim','clear','offer','filled','again'
    }
    $frames=foreach($name in $names){"$($route)_$name"}
    $rows=@($Section -cmatch '^\[ATLAS\] (ORDER_(PAPERS|ISSUE)|PBOW_CANCEL|FLETCH_(PAIR|STORES|POST|SHOT|HIT|CLEAR|OFFER|PAID|DISK|BACK)|DETAIL_LOGIN|REGIONAL_PATROL_SUPPLY_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $rows.Count -lt 15 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:reed ').Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$route .* mode=SURVIVAL ").Count -ne 1 -or
        $rows[0] -cnotmatch ' ORDER_PAPERS batch=([a-f0-9-]{36}) at=(\d+) fixture=priorRank merit=2 active=false supply=0 silver=6$'){
        throw 'Expected the declared prior rank and a fresh Reed Bay supply patrol'
    }
    $batch=$Matches[1];$start=[long]$Matches[2]
    if ($rows[1] -cne "[ATLAS] PBOW_CANCEL batch=$batch issued=false" -or
        $rows[2] -cnotmatch " ORDER_ISSUE batch=$batch run=([a-f0-9-]{36}) at=(\d+) men=2 silver=6$" -or
        [long]$Matches[2] -le ($start+3000)){throw 'Missing purchase-free patrol issue'}
    $run=$Matches[1];$left=8-$prior
    if ($batch -ceq $run -or
        $rows[3] -cnotmatch " FLETCH_PAIR run=$run archer=([a-f0-9-]{36}) fixture=$fixture left=$left$" -or
        $rows[4] -cne "[ATLAS] FLETCH_STORES run=$run arrows=4 breadLeft=2 silver=6"){
        throw 'Unexpected quiver fixture, or no arrows from the real watch post'
    }
    $archer=$Matches[1];$i=5;$shots=0;$hit=$false;$flights=@{}
    if($Dry){
        if($rows[$i] -cnotmatch " FLETCH_POST run=$run dry=true range=([\d.]+) arrows=0$" -or [double]$Matches[1] -le 25){
            throw 'Missing sword and empty quiver outside combat'
        }
        $i++
    }
    $segments=if($Dry){'supply','fight'}else{'fight','supply'}
    foreach($segment in $segments){
        if($segment -ceq 'supply'){
            $amount=[Math]::Min(4,[int]($shots+$prior));$player=4-$amount;$spent=$prior+$shots;$new=$left+$amount
            if($amount -le 0 -or $new -gt 8 -or
                $rows[$i] -cne "[ATLAS] FLETCH_OFFER run=$run given=$amount player=4 quiver=$left" -or
                $rows[$i+1] -cne "[ATLAS] FLETCH_PAID run=$run archer=$archer given=$amount player=$player quiver=$new spent=$spent" -or
                $rows[$i+2] -cnotmatch " FLETCH_DISK world=(AtlasQA-[a-f0-9-]{36}) run=$run player=$player quiver=$new spent=$spent$"){
                throw 'Unpaid, discarded or duplicated arrows'
            }
            $world=$Matches[1]
            if($rows[$i+3] -cnotmatch " DETAIL_LOGIN world=$world silver=6 feet=" -or
                $rows[$i+4] -cne "[ATLAS] FLETCH_BACK run=$run archer=$archer player=$player quiver=$new"){
                throw 'Archer or player did not retain the same arrows on rejoin'
            }
            $i+=5;$left=$new
            continue
        }
        if ($rows[$i] -cnotmatch " FLETCH_POST run=$run dry=false range=([\d.]+) arrows=$left$" -or
            [double]$Matches[1] -le 10 -or [double]$Matches[1] -ge 16){throw 'Missing live post outside contact'}
        $i++
        while($i -lt $rows.Count -and $rows[$i] -cmatch ' FLETCH_(SHOT|HIT) '){
            if($rows[$i] -cmatch " FLETCH_SHOT run=$run n=(\d+) left=(\d+) arrow=([a-f0-9-]{36})$"){
                $left--;$shots++
                if($left -lt 0 -or [int]$Matches[1] -ne $shots -or [int]$Matches[2] -ne $left -or
                    $flights.ContainsKey($Matches[3])){throw 'Unpaid or repeated live shot'}
                $flights[$Matches[3]]=$true
            }elseif($rows[$i] -cmatch " FLETCH_HIT run=$run arrow=([a-f0-9-]{36}) hpLoss=([\d.]+)$"){
                if($hit -or !$flights.ContainsKey($Matches[1]) -or [double]$Matches[2] -le 0){throw 'Unobserved arrow hit'}
                $hit=$true
            }else{throw 'Malformed patrol shot'}
            $i++
        }
        if(!$hit){throw 'Missing actual hit'}
        if(!$Dry){
            if($rows[$i] -cne "[ATLAS] FLETCH_CLEAR run=$run shots=$shots left=$left"){throw 'Skirmish not cleared before resupply'}
            $i++
        }
    }
    $spent=$prior+$shots;$mode=$Dry.ToString().ToLowerInvariant()
    if($rows.Count -ne ($i+1) -or $rows[$i] -cne
        "[ATLAS] REGIONAL_PATROL_SUPPLY_OK run=$run dry=$mode given=$amount spent=$spent player=$player quiver=$left shots=$shots silver=6 rejoined=true"){
        throw 'Mixed patrol final balance mismatch'
    }
}
function Assert-SurveyPatrolBow {
    param([string[]]$Section,[string[]]$Order,[switch]$Screen)
    $route=if($Screen){'regional_patrol_screen'}else{'regional_patrol_bow'}
    $frames=foreach($name in 'choice','terms','issue','pair','held','aim','clear','count','rescue','again','home'){"${route}_$name"}
    $rows=@($Section -cmatch '^\[ATLAS\] (ORDER_(PAPERS|ISSUE)|PBOW_(CANCEL|PAIR|HELD|SHOT|HIT|CLEAR|COUNT|AID|DISK|BACK|HOME)|DETAIL_LOGIN|REGIONAL_PATROL_BOW_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $rows.Count -lt 15 -or $rows.Count -gt 22 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:reed ').Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$route .* mode=SURVIVAL ").Count -ne 1 -or
        $rows[0] -cnotmatch ' ORDER_PAPERS batch=([a-f0-9-]{36}) at=(\d+) fixture=priorRank merit=2 active=false supply=0 silver=6$'){
        throw 'Incomplete bow patrol frames or prior-rank-only start'
    }
    $batch=$Matches[1];$start=[long]$Matches[2]
    if ($rows[1] -cne "[ATLAS] PBOW_CANCEL batch=$batch issued=false" -or
        $rows[2] -cnotmatch " ORDER_ISSUE batch=$batch run=([a-f0-9-]{36}) at=(\d+) men=2 silver=6$"){
        throw 'No cancelled shield order or real issue'
    }
    $run=$Matches[1];$at=[long]$Matches[2]
    if ($batch -ceq $run -or $at -le ($start+3000) -or
        $rows[3] -cnotmatch " PBOW_PAIR run=$run shield=([a-f0-9-]{36}) archer=([a-f0-9-]{36}) arrows=8$" -or
        $Matches[1] -ceq $Matches[2]){throw 'Missing pair at the fork'}
    $shield=$Matches[1];$archer=$Matches[2]
    if($Screen){
        $proof=@($Section -cmatch '^\[ATLAS\] (SCREEN_ASK|SCREEN_ORDER|REGIONAL_PATROL_SCREEN_OK) ')
        $line=@($Section -cmatch '^\[ATLAS\] SCREEN_SPAN ')
        if($line.Count -ne 1 -or $line[0] -cnotmatch "^\[ATLAS\] SCREEN_SPAN run=$run commander=([\d.]+) first=([\d.]+) rear=([\d.]+)$" -or
            [double]$Matches[1] -le 10 -or [double]$Matches[2] -ge 10 -or [double]$Matches[3] -le 10 -or [double]$Matches[3] -ge 16){
            throw 'The captain must stay outside contact while the shield reaches the enemy'
        }
        if($proof.Count -ne 3 -or $proof[0] -cne "[ATLAS] SCREEN_ASK run=$run arrows=8 order=false" -or
            $proof[1] -cnotmatch "^\[ATLAS\] SCREEN_ORDER run=$run shield=\(.+\) bow=\(.+\) depth=6\.5 width=2\.7 nbt=true$" -or
            $proof[2] -cne "[ATLAS] REGIONAL_PATROL_SCREEN_OK run=$run formations=1 roundtrip=true rescue=SAFE"){
            throw 'Missing proof of a separate archer order or the retained patrol positions'
        }
    }
    if ($rows[4] -cnotmatch " PBOW_HELD run=$run range=([\d.]+) hp=20 waiting=2$" -or
        [double]$Matches[1] -le 10 -or [double]$Matches[1] -ge 16){throw 'Not posted outside contact range'}
    $paid=0;$hit=$false;$arrows=@{};$i=5
    while ($i -lt $rows.Count -and $rows[$i] -cmatch ' PBOW_(SHOT|HIT) '){
        if ($rows[$i] -cmatch " PBOW_SHOT run=$run paid=(\d+) left=(\d+) arrow=([a-f0-9-]{36})$"){
            $paid++
            if ([int]$Matches[1] -ne $paid -or [int]$Matches[2] -ne (8-$paid) -or
                $paid -gt 8 -or $arrows.ContainsKey($Matches[3])){throw 'Duplicate or unpaid flight'}
            $arrows[$Matches[3]]=$true
        } elseif ($rows[$i] -cmatch " PBOW_HIT run=$run target=3 hpLoss=([\d.]+) arrow=([a-f0-9-]{36})$"){
            if ($hit -or [double]$Matches[1] -le 0 -or !$arrows.ContainsKey($Matches[2])){throw 'Unobserved hit'}
            $hit=$true
        } else {throw 'Malformed flight'}
        $i++
    }
    $left=8-$paid
    if (!$hit -or $i+8 -ne $rows.Count -or
        $rows[$i] -cne "[ATLAS] PBOW_CLEAR run=$run used=$paid left=$left raider=0" -or
        $rows[$i+1] -cne "[ATLAS] PBOW_COUNT run=$run shown=$left left=$left" -or
        $rows[$i+2] -cnotmatch " PBOW_AID run=$run runner=([a-f0-9-]{36}) left=$left$" -or
        $Matches[1] -ceq $shield -or $Matches[1] -ceq $archer -or
        $rows[$i+3] -cnotmatch " PBOW_DISK world=(AtlasQA-[a-f0-9-]{36}) batch=$batch run=$run left=$left rescue=ESCORT$"){
        throw 'Missing live hit, remaining arrows, aid or persistent order'
    }
    $world=$Matches[1]
    if ($rows[$i+4] -cnotmatch " DETAIL_LOGIN world=$world silver=6 feet=" -or
        $rows[$i+5] -cne "[ATLAS] PBOW_BACK run=$run archer=$archer left=$left feet=3" -or
        $rows[$i+6] -cnotmatch " PBOW_HOME run=$run left=$left shield=([\d.]+) bow=([\d.]+) runner=([\d.]+) rescue=SAFE issued=1$" -or
        [double]$Matches[1] -le 140 -or [double]$Matches[2] -le 140 -or [double]$Matches[3] -le 50 -or
        $rows[$i+7] -cne "[ATLAS] REGIONAL_PATROL_BOW_OK batch=$batch run=$run paid=$paid left=$left prior=2 silver=6 natural=true"){
        throw 'Quiver changed or escort did not return with the courier'
    }
}
function Assert-SurveySentryVigor {
    param([string[]]$Section,[string[]]$Swings,[string]$Id,[bool]$Reply)
    $bills=@($Section -cmatch '^\[ATLAS\] SENTRY_BLADE ')
    $count=$Swings.Count
    $ends=@($Section -cmatch '^\[ATLAS\] SENTRY_(DISK|BACK) ')
    if ($count -lt 4 -or $bills.Count -ne $count -or $ends.Count -ne 2 -or
        $ends[0] -cnotmatch "^\[ATLAS\] SENTRY_DISK id=$Id seq=$count points=(\d+) shown=true spent=true$" -or
        [int]$Matches[1] -gt 100 -or $ends[1] -cne "[ATLAS] SENTRY_BACK id=$Id seq=$count points=100 hidden=true rank=0" -or
        @($Section -ceq '[ATLAS] SENTRY_BREAK hidden=true resumed=true').Count -ne [int]$Reply){
        throw 'Missing restored personal reserve or wrong meter transitions at the vault'
    }
    for ($n=1;$n -le $count;$n++){
        if ($Swings[$n-1] -cnotmatch "^\[ATLAS\] VAULT_WATCH_SWING index=$n t=(\d+) "){
            throw 'No tick for west-aisle sword attack'
        }
        $tick=$Matches[1]
        if ($bills[$n-1] -cnotmatch "^\[ATLAS\] SENTRY_BLADE n=$n before=(\d+) after=(\d+) id=$Id t=$tick$"){
            throw 'No same-tick sword receipt for this guard'
        }
        $before=[int]$Matches[1];$after=[int]$Matches[2]
        if ($before -lt 20 -or $before -gt 100 -or $after -lt $before-20 -or
            $after -gt [math]::Min(100,$before+2)-20 -or ($n -eq 1 -and ($before -ne 100 -or $after -ne 80))){
            throw 'Invalid west-aisle stamina change'
        }
    }
}
function Assert-SurveyPatrolAdvance {
    param([string[]]$Section,[string[]]$Order)
    $frames=foreach($name in 'terms','issue','offer','waiting','again','ahead','march','fight','posted','follow','home'){"regional_patrol_advance_$name"}
    $rows=@($Section -cmatch '^\[ATLAS\] (ORDER_(PAPERS|ISSUE)|ADVANCE_(GO|WAIT|DISK|BACK|AHEAD|MARCH|HIT|POST|FOLLOW|HOME)|DETAIL_LOGIN|REGIONAL_PATROL_ADVANCE_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne 14 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:reed ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_patrol_advance .* mode=SURVIVAL ').Count -ne 1 -or
        $rows[0] -cnotmatch ' ORDER_PAPERS batch=([a-f0-9-]{36}) at=(\d+) fixture=priorRank merit=2 active=false supply=0 silver=6$'){
        throw 'Missing the isolated captain start or eleven ordered march frames'
    }
    $batch=$Matches[1];$start=[long]$Matches[2]
    if ($rows[1] -cnotmatch " ORDER_ISSUE batch=$batch run=([a-f0-9-]{36}) at=(\d+) men=2 silver=6$"){
        throw 'No live infantry issue'
    }
    $run=$Matches[1];$issued=[long]$Matches[2]
    if ($batch -ceq $run -or $issued -le ($start+3000) -or
        $rows[2] -cne "[ATLAS] ADVANCE_GO run=$run clicks=2 confirmed=true assigned=2 raider=20" -or
        $rows[3] -cnotmatch " ADVANCE_WAIT run=$run ticks=(\d+) first=([\d.]+) second=([\d.]+) enemy=20$" -or
        [int]$Matches[1] -lt 22 -or [double]$Matches[2] -le 10 -or [double]$Matches[3] -le 10 -or
        $rows[4] -cnotmatch " ADVANCE_DISK world=(AtlasQA-[a-f0-9-]{36}) batch=$batch run=$run marching=2 raider=20$"){
        throw 'No independent movement, off-road hold or persisted marching order'
    }
    $world=$Matches[1]
    if ($rows[5] -cnotmatch " DETAIL_LOGIN world=$world silver=6 feet=" -or
        $rows[6] -cne "[ATLAS] ADVANCE_BACK run=$run uuid=2 feet=2 marching=true raider=20" -or
        $rows[7] -cnotmatch " ADVANCE_AHEAD run=$run waiting=2 lead=([\d.]+)$" -or [double]$Matches[1] -le 4 -or
        $rows[8] -cnotmatch " ADVANCE_MARCH run=$run resumed=2 z=([\d.]+)$" -or [double]$Matches[1] -ge 30 -or
        $rows[9] -cnotmatch " ADVANCE_HIT run=$run target=3 amount=([\d.]+)$" -or [double]$Matches[1] -le 0 -or
        $rows[10] -cnotmatch " ADVANCE_POST run=$run held=2 enemy=0 hp=([\d.]+),([\d.]+)$" -or
        [double]$Matches[1] -le 4 -or [double]$Matches[2] -le 4 -or
        $rows[11] -cne "[ATLAS] ADVANCE_FOLLOW run=$run clicks=3 men=2" -or
        @($Section -ceq "[ATLAS] SENTRY_OBSERVER run=$run hidden=true spent=0").Count -ne 1 -or
        $rows[12] -cnotmatch " ADVANCE_HOME run=$run first=([\d.]+) second=([\d.]+) men=2 silver=6$" -or
        [double]$Matches[1] -le 141 -or [double]$Matches[2] -le 141 -or
        $rows[13] -cnotmatch " REGIONAL_PATROL_ADVANCE_OK batch=$batch run=$run prior=2 clicks=3 signals=63 silver=6 natural=true forkWalk=([\d.]+)$" -or
        [double]$Matches[1] -le 175){
        throw 'Missing field defence, same-body resumption, regrouping, recall or handover'
    }
}
function Assert-SurveyPatrolScout {
    param([string[]]$Section,[string[]]$Order)
    $frames=foreach($name in 'terms','issue','fork','slope','slit','stores','edge','again','empty','west','road','home'){"regional_patrol_scout_$name"}
    $rows=@($Section -cmatch '^\[ATLAS\] (ORDER_(PAPERS|ISSUE)|SCOUT_(VIEW|STORES|WAIT|DISK|BACK|EMPTY|ROAD|HOME)|DETAIL_LOGIN|REGIONAL_PATROL_SCOUT_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne 12 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:reed ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_patrol_scout .* mode=SURVIVAL ').Count -ne 1 -or
        $rows[0] -cnotmatch ' ORDER_PAPERS batch=([a-f0-9-]{36}) at=(\d+) fixture=priorRank merit=2 active=false supply=0 silver=6$'){
        throw 'Missing the isolated captain start or twelve ordered scout frames'
    }
    $batch=$Matches[1];$start=[long]$Matches[2]
    if ($rows[1] -cnotmatch " ORDER_ISSUE batch=$batch run=([a-f0-9-]{36}) at=(\d+) men=2 silver=6$"){
        throw 'No patrol issued in person'
    }
    $run=$Matches[1];$issued=[long]$Matches[2]
    if ($batch -ceq $run -or $issued -le ($start+3000) -or
        $rows[2] -cnotmatch " SCOUT_VIEW run=$run y=([\d.]+) gap=([\d.]+) sight=true offroad=2 raider=20$" -or
        [double]$Matches[1] -lt 99.95 -or [double]$Matches[2] -le 40 -or [double]$Matches[2] -ge 65 -or
        $rows[3] -cne "[ATLAS] SCOUT_STORES run=$run bread=2 arrows=4 empty=true silver=6" -or
        $rows[4] -cnotmatch " SCOUT_WAIT run=$run ticks=(\d+) outside=true waiting=2 z=([\d.]+)$" -or
        [int]$Matches[1] -lt 22 -or [double]$Matches[2] -le 110 -or
        $rows[5] -cnotmatch " SCOUT_DISK world=(AtlasQA-[a-f0-9-]{36}) batch=$batch run=$run waiting=2 raider=20 bread=2 arrows=4$"){
        throw 'No live lookout, supplies or saved border detail'
    }
    $world=$Matches[1]
    if ($rows[6] -cnotmatch " DETAIL_LOGIN world=$world silver=6 feet=" -or
        $rows[7] -cne "[ATLAS] SCOUT_BACK run=$run uuid=2 feet=2 raider=20" -or
        $rows[8] -cne "[ATLAS] SCOUT_EMPTY run=$run second=true bread=2 arrows=4" -or
        $rows[9] -cnotmatch " SCOUT_ROAD run=$run first=([\d.]+) second=([\d.]+) raider=20$" -or
        [double]$Matches[1] -le 105 -or [double]$Matches[2] -le 105 -or
        $rows[10] -cnotmatch " SCOUT_HOME run=$run first=([\d.]+) second=([\d.]+) men=2 rescue=PASSED raider=20 silver=6$" -or
        [double]$Matches[1] -le 240 -or [double]$Matches[2] -le 240 -or
        $rows[11] -cnotmatch " REGIONAL_PATROL_SCOUT_OK batch=$batch run=$run prior=2 signals=31 silver=6 natural=true forkWalk=([\d.]+)$" -or
        [double]$Matches[1] -le 280){
        throw 'Changed scouts, repeated supplies or no physical return to the road and east stand'
    }
}
function Assert-SurveyPatrolOrder {
    param([string[]]$Section,[string[]]$Order)
    $frames=foreach($name in 'terms','issue','file','held','away','return','fight','reform','follow','home'){"regional_patrol_order_$name"}
    $rows=@($Section -cmatch '^\[ATLAS\] (ORDER_(PAPERS|ISSUE|BANDIT|HOLD|STAND|DISK|BACK|LURE|INTERCEPT|CLEAR|FOLLOW|HOME)|DETAIL_LOGIN|REGIONAL_PATROL_ORDER_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne 14 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:reed ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_patrol_order .* mode=SURVIVAL ').Count -ne 1 -or
        $rows[0] -cnotmatch ' ORDER_PAPERS batch=([a-f0-9-]{36}) at=(\d+) fixture=priorRank merit=2 active=false supply=0 silver=6$'){
        throw 'Missing the isolated Reed Bay papers or ten patrol frames'
    }
    $batch=$Matches[1];$start=[long]$Matches[2]
    if ($rows[1] -cnotmatch " ORDER_ISSUE batch=$batch run=([a-f0-9-]{36}) at=(\d+) men=2 silver=6$"){
        throw 'The player did not take two footmen at the real post'
    }
    $run=$Matches[1];$at=[long]$Matches[2]
    if ($run -ceq $batch -or $at -le ($start+3000) -or
        $rows[2] -cnotmatch " ORDER_BANDIT run=$run gap=([\d.]+) hp=20$" -or [double]$Matches[1] -le 32 -or
        $rows[3] -cnotmatch " ORDER_HOLD run=$run mid=\(.+\) gap=([\d.]+) crouch=true$" -or [double]$Matches[1] -le 12 -or
        $rows[4] -cnotmatch " ORDER_STAND run=$run ticks=(\d+) sentries=2$" -or [int]$Matches[1] -lt 16 -or
        $rows[5] -cnotmatch " ORDER_DISK world=(AtlasQA-[a-f0-9-]{36}) batch=$batch run=$run sentries=2 raider=20$"){
        throw 'No real wait, watch, enemy or persistent post before reload'
    }
    $world=$Matches[1]
    if ($rows[6] -cnotmatch " DETAIL_LOGIN world=$world silver=6 feet=" -or
        $rows[7] -cne "[ATLAS] ORDER_BACK run=$run uuid=2 feet=2 raider=20" -or
        $rows[8] -cnotmatch " ORDER_LURE run=$run gap=([\d.]+) stationed=2$" -or [double]$Matches[1] -ge 9.25 -or
        $rows[9] -cnotmatch " ORDER_INTERCEPT run=$run sally=([\d.]+) enemy=([\d.]+)$" -or
        [double]$Matches[1] -le .6 -or [double]$Matches[2] -ge 20 -or
        $rows[10] -cnotmatch " ORDER_CLEAR run=$run hp=[\d.]+,[\d.]+ enemy=0$" -or
        $rows[11] -cne "[ATLAS] ORDER_FOLLOW run=$run shift=false issued=1 recalled=1"){
        throw 'Changed detail or missing real intercept and recall'
    }
    if ($rows[12] -cnotmatch " ORDER_HOME run=$run living=[12] first=[\d.]+ second=[\d.]+ follow=([\d.]+) silver=6$" -or
        [double]$Matches[1] -le 73 -or
        $rows[13] -cnotmatch " REGIONAL_PATROL_ORDER_OK batch=$batch run=$run owner=true prior=2 posted=true returned=true clicks=2 orders=2 silver=6 natural=true walked=([\d.]+)$" -or
        [double]$Matches[1] -le 560){throw 'No actual return march or changed captain, clock or purse'}
}
function Assert-SurveySandIntel {
    param([string[]]$Section,[string[]]$Order)
    Assert-SurveySandNews $Section @($Order -clike 'regional_alarm_*') -Intel
    $frames='intel_empty','alarm_ask','alarm_march','intel_march','alarm_muster','alarm_battle',
        'intel_battle','alarm_fares','alarm_ticket','intel_fares','intel_again' | ForEach-Object {"regional_$_"}
    $rows=@($Section -cmatch '^\[ATLAS\] (INTEL_|REGIONAL_SAND_INTEL_OK )')
    $world=@($Section -cmatch '^\[ATLAS\] ALARM_CLOCK world=')[0]
    if(($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne 12 -or
        $world -cnotmatch ' world=(AtlasQA-[a-f0-9-]{36}) localQA=true '){throw 'Missing Sandford note frames or world'}
    $id=$Matches[1]
    if($rows[0] -cnotmatch ' INTEL_PAGE page=EMPTY news=NONE at=(\d+) heard=-1 pin=(\d+) hidden=true$'){
        throw 'A report before asking the coachman'
    }
    $empty=[long]$Matches[1];$pin=$Matches[2]
    if($rows[1] -cnotmatch ' INTEL_HEARD n=1 news=MARCH tick=(\d+) west=0 south=0$' -or
        [long]$Matches[1] -le $empty -or [long]$Matches[1] -ge 16000){throw 'No dated march rumour'}
    $march=$Matches[1]
    if($rows[2] -cnotmatch " INTEL_PAGE page=MARCH news=MARCH at=(\d+) heard=$march pin=$pin hidden=true$" -or
        [long]$Matches[1] -le 16000){throw 'Unasked muster update or lost marker'}
    $at=[long]$Matches[1]
    if($rows[3] -cnotmatch ' INTEL_HEARD n=2 news=MUSTER tick=(\d+) west=0 south=0$' -or
        [long]$Matches[1] -le $at -or [long]$Matches[1] -ge 17400 -or
        $rows[4] -cnotmatch ' INTEL_HEARD n=3 news=BATTLE tick=(\d+) west=0 south=0$' -or
        [long]$Matches[1] -lt 18300 -or [long]$Matches[1] -ge 18900){throw 'Wrong reports or times'}
    $war=$Matches[1]
    if($rows[5] -cnotmatch " INTEL_PAGE page=BATTLE news=BATTLE at=(\d+) heard=$war pin=$pin hidden=true$" -or
        [long]$Matches[1] -le 18900){throw 'Unasked truce update'}
    $at=[long]$Matches[1]
    if(@($Section -cmatch '^\[ATLAS\] ALARM_TRUCE .* winner=1 ').Count -eq 1){$side='WHEAT';$cost='west=2 south=4'}
    else{$side='COPPER';$cost='west=3 south=3'}
    if($rows[6] -cnotmatch " INTEL_HEARD n=4 news=$side tick=(\d+) $cost$" -or
        [long]$Matches[1] -le $at){throw 'Winning road or remembered fare changed'}
    $stamp=$Matches[1]
    if($rows[7] -cnotmatch " INTEL_PAGE page=FARES news=$side at=(\d+) heard=$stamp pin=$pin hidden=true$" -or
        [long]$Matches[1] -le [long]$stamp){throw 'Missing fare page'}
    $at=[long]$Matches[1]
    if($rows[8] -cne "[ATLAS] INTEL_DISK world=$id heard=$stamp pin=$pin" -or
        $rows[9] -cnotmatch " INTEL_LOGIN world=$id silver=6 feet=" -or
        $rows[10] -cnotmatch " INTEL_PAGE page=AGAIN news=$side at=(\d+) heard=$stamp pin=$pin hidden=true$" -or
        [long]$Matches[1] -le $at -or
        $rows[11] -cne "[ATLAS] REGIONAL_SAND_INTEL_OK asks=4 maps=5 winner=$side $cost heard=$stamp pin=$pin loaded=0 silver=6"){
        throw 'Chart note, timestamp or pin changed across a real login'
    }
}

function Assert-SurveySandScope {
    param([string[]]$Section,[string[]]$Order)
    $frames=foreach($name in 'price','buy','post','march','bow','choice'){"regional_sand_scope_$name"}
    $rows=@($Section -cmatch '^\[ATLAS\] (GLASS_(BUY|BLOCK|NORTH|SOUTH)|REGIONAL_SAND_SCOPE_OK) ')
    $notes=@($Section -cmatch '^\[ATLAS\] GLASS_NOTE ')
    if (($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne 5 -or $notes.Count -ne 8 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:sandford ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_sand_scope .* mode=SURVIVAL ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] SAND_(JOIN_KIT|FLAG) ').Count -ne 0 -or
        $rows[0] -cnotmatch ' GLASS_BUY batch=([a-f0-9-]{36}) elapsed=(\d+) price=2 coins=4 count=1$'){
        throw 'Missing the fresh Sandford glass purchase'
    }
    $batch=$Matches[1];$buy=[long]$Matches[2]
    $wanted='glass.rack','glass.offer','bought','glass.use','glass.report','glass.report','terms','choose'
    for($i=0;$i -lt $wanted.Count;$i++){
        if(!$notes[$i].EndsWith(" key=journey.crownatlas.sand.$($wanted[$i]) valid=true")){throw 'Missing or repeated glass notice'}
    }
    if($notes[4] -cnotmatch ' step=NORTH ' -or $notes[5] -cnotmatch ' step=SOUTH ' -or
        $rows[1] -cnotmatch " GLASS_BLOCK batch=$batch elapsed=(\d+) actor=(\d+) blocked=(\d+) reports=0$" -or
        [long]$Matches[3] -lt 28 -or [long]$Matches[1] -lt ($buy+28)){throw 'No blind control behind a standard'}
    $shield=$Matches[2];$blocked=[long]$Matches[1]
    if($rows[2] -cnotmatch " GLASS_NORTH batch=$batch elapsed=(\d+) actor=$shield moving=(\d+) travelled=([\d.]+) reports=1$" -or
        [long]$Matches[1] -lt ($blocked+32) -or [long]$Matches[1] -lt 532 -or [long]$Matches[2] -lt 32 -or
        [double]$Matches[3] -le 0.5){throw 'Did not recognise the same advancing shield'}
    $north=[long]$Matches[1]
    if($rows[3] -cnotmatch " GLASS_SOUTH batch=$batch elapsed=(\d+) actor=(\d+) lined=(\d+) reports=1 shift=true pin=false$" -or
        $Matches[2] -eq $shield -or [long]$Matches[1] -lt ($north+32) -or [long]$Matches[1] -lt 1022 -or
        [long]$Matches[3] -lt 32){throw 'No crouched archer sight or spurious map mark'}
    $south=[long]$Matches[1]
    if($rows[4] -cnotmatch " REGIONAL_SAND_SCOPE_OK batch=$batch elapsed=(\d+) neutral=true choice=true coins=4 reports=2 natural=true walked=([\d.]+)$" -or
        [long]$Matches[1] -le $south -or [long]$Matches[1] -ge 1400 -or [double]$Matches[2] -le 100){
        throw 'Missing the neutral voluntary choice at the flag'
    }
}
function Assert-SurveyArrowExit {
    param([string[]]$Section,[string[]]$Order)
    $frames=foreach($k in 'north','south','halt','turn','wheat','copper','ranks','draw','return','fight'){"regional_arrow_exit_$k"}
    $rows=@($Section -cmatch '^\[ATLAS\] (RELIEF_(FIXTURE|ENTER|RANKS|VIEW|WAR|DISK|BACK)|ARROW_EXIT_(REQUEST|TRACK|RETURN)|SAND_LOGIN|REGIONAL_ARROW_EXIT_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne 12 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:sandford ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_arrow_exit .* mode=SURVIVAL ').Count -ne 1 -or
        @($Section -match 'ConcurrentModificationException|OverlappingFileLockException|Exception stopping the server').Count -ne 0 -or
        $rows[0] -cnotmatch ' RELIEF_FIXTURE world=(AtlasQA-[a-f0-9-]{36}) localQA=true previous=1,1 start=(\d+) skipped=101700 daylight=(\d+) next=(\d+) silver=6$'){
        throw 'Missing clean Sandford arrow-exit fixture'
    }
    $world=$Matches[1];$first=[long]$Matches[2];$sun=[long]$Matches[3];$open=[long]$Matches[4]
    if ($sun -ne $first -or $open -ne ($first+101800) -or
        $rows[1] -cnotmatch ' RELIEF_ENTER batch=([a-f0-9-]{36}) at=\d+ bodies=48 groups=8 wheat=24 copper=24 shields=16 blades=16 bows=16 nearest=[\d.]+$'){
        throw 'Missing prior campaigns or full muster'
    }
    $batch=$Matches[1];$war=$open+1400
    if ($rows[2] -cnotmatch " RELIEF_RANKS batch=$batch at=\d+ bodies=48 lines=8 bothWings=true shortest=[\d.]+$" -or
        $rows[3] -cne "[ATLAS] RELIEF_VIEW batch=$batch client=48 names=48" -or
        $rows[4] -cne "[ATLAS] RELIEF_WAR batch=$batch at=$war bodies=48 neutral=true" -or
        $rows[5] -cnotmatch " ARROW_EXIT_REQUEST batch=$batch at=(\d+) arrow=[a-f0-9-]{36} slot=(\d+)$"){
        throw 'Missing live archer at the save request'
    }
    $request=[long]$Matches[1];$asked=[int]$Matches[2]
    if ($request -le $war -or $asked -ge 48 -or ($asked%6) -notin 2,4 -or
        $rows[6] -cnotmatch " ARROW_EXIT_TRACK batch=$batch at=(\d+) section=-?\d+ size=(\d+) slot=(\d+) archer=([a-f0-9-]{36}) arrow=([a-f0-9-]{36}) other=([a-f0-9-]{36}) spent=(\d+) stillPresent=true arrowAfter=true otherAfter=true$"){
        throw 'Missing live same-section shooter, arrow and third actor at server shutdown'
    }
    $stop=[long]$Matches[1];$size=[int]$Matches[2];$slot=[int]$Matches[3]
    $archer=$Matches[4];$arrow=$Matches[5];$third=$Matches[6];$paid=[int]$Matches[7]
    if ($stop -lt $request -or $stop -ge ($war+1500) -or $size -lt 3 -or $slot -ge 48 -or ($slot%6) -notin 2,4 -or
        $archer -eq $arrow -or $archer -eq $third -or $arrow -eq $third -or $paid -lt 1 -or $paid -gt 8 -or
        $rows[7] -cnotmatch " RELIEF_DISK world=$world batch=$batch phase=WAR at=$stop bodies=(\d+) spent=(\d+) silver=6$"){
        throw 'Battle was not persisted at the inspected shutdown tick'
    }
    $alive=[int]$Matches[1];$total=[int]$Matches[2]
    if ($alive -lt 2 -or $alive -gt 48 -or $total -lt $paid -or $total -gt 128 -or
        $rows[8] -cnotmatch " ARROW_EXIT_RETURN batch=$batch at=(\d+) slot=$slot archer=$archer arrow=$arrow spent=$paid stale=0$"){
        throw 'Quiver or flight changed on disk'
    }
    $back=[long]$Matches[1]
    if ($back -lt $stop -or $back -ge ($stop+100) -or
        $rows[9] -cne "[ATLAS] RELIEF_BACK batch=$batch at=$back bodies=$alive sameIds=true wounds=true quivers=true" -or
        $rows[10] -cnotmatch " SAND_LOGIN world=$world silver=6 feet=" -or
        $rows[11] -cnotmatch " REGIONAL_ARROW_EXIT_OK batch=$batch at=(\d+) slot=$slot arrow=$arrow resumedHits=(\d+) shots=(\d+) neutral=true silver=6 hp=20$" -or
        [long]$Matches[1] -le $back -or [int]$Matches[2] -lt 1 -or [int]$Matches[3] -lt $total -or [int]$Matches[3] -gt 128){
        throw 'No same-battle, same-archer return to live combat'
    }
}
function Assert-SurveySandRelief {
    param([string[]]$Section,[string[]]$Order)
    $frames=foreach($name in 'north','south','halt','turn','wheat','copper','ranks','draw','volley','clash','return','fight','retire','quiet'){"regional_sand_relief_$name"}
    $rows=@($Section -cmatch '^\[ATLAS\] (RELIEF_(FIXTURE|ENTER|HALT|RANKS|VIEW|WAR|DISK|BACK|END|RETIRE|TIMING)|SAND_LOGIN|REGIONAL_SAND_RELIEF_OK) ')
    $hits=@($Section -cmatch '^\[ATLAS\] RELIEF_HIT ')
    if (($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne 15 -or $hits.Count -ne 2 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:sandford ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_sand_relief .* mode=SURVIVAL ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] SAND_(JOIN_KIT|FLAG) ').Count -ne 0 -or
        $rows[0] -cnotmatch ' RELIEF_FIXTURE world=(AtlasQA-[a-f0-9-]{36}) localQA=true previous=1,1 start=(\d+) skipped=101700 daylight=(\d+) next=(\d+) silver=6$'){
        throw 'Missing Sandford relief fixture disclosure, civilian origin, or photos'
    }
    $world=$Matches[1]; $first=[long]$Matches[2]; $sun=[long]$Matches[3]; $open=[long]$Matches[4]
    if ($first -ne $sun -or $first -ge 16000 -or $open -ne ($first+101800) -or
        $rows[1] -cnotmatch ' RELIEF_ENTER batch=([a-f0-9-]{36}) at=(\d+) bodies=48 groups=8 wheat=24 copper=24 shields=16 blades=16 bows=16 nearest=([\d.]+)$'){
        throw 'Expected only two prior contests, untouched daylight and both full armies'
    }
    $batch=$Matches[1]; $enter=[long]$Matches[2]; $near=[double]$Matches[3]
    if ($near -lt 35 -or $enter -lt $open -or $enter -ge ($open+500) -or
        $rows[2] -cnotmatch " RELIEF_HALT batch=$batch at=(\d+) bodies=48 depth=15$"){throw 'Missing rear ranks or early deployment'}
    $halt=[long]$Matches[1]; $war=$open+1400
    if ($halt -lt ($open+500) -or $halt -ge ($open+805) -or
        $rows[3] -cnotmatch " RELIEF_RANKS batch=$batch at=(\d+) bodies=48 lines=8 bothWings=true shortest=([\d.]+)$"){
        throw 'Missing natural halt or relief columns'
    }
    if ([long]$Matches[1] -le ($open+805) -or [long]$Matches[1] -ge $war -or [double]$Matches[2] -le 30 -or
        $rows[4] -cne "[ATLAS] RELIEF_VIEW batch=$batch client=48 names=48" -or
        $rows[5] -cne "[ATLAS] RELIEF_WAR batch=$batch at=$war bodies=48 neutral=true" -or
        $rows[6] -cnotmatch " RELIEF_DISK world=$world batch=$batch phase=WAR at=(\d+) bodies=(\d+) spent=(\d+) silver=6$"){
        throw 'Missing names, timely formation or battle on disk'
    }
    $saved=[long]$Matches[1];$living=[int]$Matches[2];$spent=[int]$Matches[3];$kinds=@()
    foreach($hit in $hits){
        if ($hit -cnotmatch " RELIEF_HIT batch=$batch kind=(arrow|sword) from=(\d+) to=(\d+) loss=([\d.]+) at=(\d+)$"){throw 'Missing live strike'}
        $kind=$Matches[1];$a=[int]$Matches[2];$b=[int]$Matches[3];$loss=[double]$Matches[4];$time=[long]$Matches[5]
        if ($a -ge 48 -or $b -ge 48 -or (($a%6 -lt 3) -eq ($b%6 -lt 3)) -or $kind -cin $kinds -or
            ($kind -ceq 'arrow' -and ($a%6) -notin 2,4) -or $loss -le 0 -or $loss -gt 20 -or $time -le $war -or $time -gt $saved){
            throw 'Invalid first melee or missile hit'
        }
        $kinds+=$kind
    }
    if ($saved -lt ($war+170) -or $saved -ge ($war+1500) -or $spent -lt 2 -or $spent -gt 128 -or
        $living -lt 2 -or $living -gt 48 -or
        $rows[7] -cnotmatch " RELIEF_BACK batch=$batch at=(\d+) bodies=$living sameIds=true wounds=true quivers=true$"){
        throw 'Changed battle, identities, wounds, or ammunition after reloading'
    }
    $back=[long]$Matches[1]
    if ($back -lt $saved -or $back -ge ($saved+100) -or $rows[8] -cnotmatch " SAND_LOGIN world=$world silver=6 feet=" -or
        $rows[9] -cnotmatch " RELIEF_END batch=$batch at=(\d+) owner=([012]) wheat=(\d+) copper=(\d+) deaths=(\d+) melee=(\d+) pierced=(\d+) shots=(\d+) resumed=(\d+)$"){
        throw 'Missing evidence after resuming the fight'
    }
    $end=[long]$Matches[1];$winner=[int]$Matches[2];$wheat=[int]$Matches[3];$copper=[int]$Matches[4]
    $lost=[int]$Matches[5];$melee=[int]$Matches[6];$pierced=[int]$Matches[7];$shots=[int]$Matches[8];$resumed=[int]$Matches[9]
    $survivors=$wheat+$copper
    if ($end -le $back -or $end -gt ($war+1500) -or $survivors -gt $living -or $wheat -gt 24 -or $copper -gt 24 -or
        ($survivors+$lost) -ne 48 -or $lost -eq 0 -or $melee -lt 1 -or $pierced -lt 1 -or
        $shots -lt $spent -or $shots -gt 128 -or $pierced -gt $shots -or $resumed -lt 1 -or $resumed -gt ($melee+$pierced) -or
        $rows[10] -cnotmatch " RELIEF_RETIRE batch=$batch moved=(\d+)$"){throw 'Unaccounted casualties or no resumed combat'}
    if ([int]$Matches[1] -lt 1 -or [int]$Matches[1] -gt $survivors -or
        $rows[11] -cnotmatch " RELIEF_DISK world=$world batch=$batch phase=TRUCE at=(\d+) bodies=$survivors spent=$shots silver=6$" -or
        [long]$Matches[1] -lt ($end+130) -or [long]$Matches[1] -ge ($end+48000) -or
        $rows[12] -cnotmatch " SAND_LOGIN world=$world silver=6 feet="){throw 'Missing departure or recorded outcome'}
    $intervals=@($Section -cmatch '^\[ATLAS\] RELIEF_INTERVAL at=\d+ phase=(STANDOFF|WAR) ticks=20 wallMs=\d+$')
    if ($intervals.Count -lt 65 -or
        $rows[13] -cnotmatch " RELIEF_TIMING intervals=$($intervals.Count) worst20ms=\d+ worstTickMs=\d+ frames=\d+ maxGapMs=\d+ over100ms=\d+ excludesSaves=true$"){
        throw 'Missing observed twenty-tick wall timings'
    }
    $fare123=3-[int]($winner -eq 1);$fare135=4-[int]($winner -eq 2)
    if ($rows[14] -cnotmatch " REGIONAL_SAND_RELIEF_OK batch=$batch owner=$winner wheat=$wheat copper=$copper fare123=$fare123 fare135=$fare135 groups=8 neutral=true silver=6 hp=20 saved=2 priorFixture=true walked=([\d.]+)$" -or
        [double]$Matches[1] -le 103 -or [double]$Matches[1] -ge 114){throw 'Wrong truce fare or observer state'}
}
function Assert-SurveyWestTrade {
    param($Section,$Order,[switch]$Volley)
    $route=if ($Volley) {'regional_west_volley'} else {'regional_west_trade'}
    $photos=foreach ($n in 'table','price','arrows','driver','news','camp','offer','paid','closed','return') {"regional_west_trade_$n"}
    $r=@($Section -cmatch '^\[ATLAS\] (WEST_TRADE_(FIXTURE|MUSTER|CALL|END|NEWS|UNIT|TOUCH|DISK)|SAND_LOGIN|REGIONAL_WEST_TRADE_OK) ')
    $shop=@($Section -cmatch '^\[ATLAS\] WEST_TRADE_SHOP ')
    if (($Order -join ',') -cne ($photos -join ',') -or $r.Count -ne 14 -or $shop.Count -ne 2 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$route .* mode=SURVIVAL ").Count -ne 1 -or
        $r[0] -cnotmatch ' WEST_TRADE_FIXTURE world=(AtlasQA-[a-f0-9-]{36}) before=(\d+) skip=12000 sun=(\d+) arrows=0 silver=6$' -or
        $Matches[2] -cne $Matches[3] -or [int]$Matches[2] -ge 400) {throw 'Wrong merchant start, gear or views'}
    $world=$Matches[1];$start=12000+[int]$Matches[2]
    if ($r[1] -cnotmatch ' WEST_TRADE_MUSTER at=(\d+) near=true$' -or [int]$Matches[1] -le $start -or
        [int]$Matches[1] -ge 16000) {throw 'No natural mobilisation on approach to Sandford'}
    $muster=[int]$Matches[1]
    if ($shop[0] -cnotmatch ' WEST_TRADE_SHOP step=PRICE at=(\d+) silver=6 arrows=0$' -or
        [int]$Matches[1] -le $muster) {throw 'Missing empty-handed quote from fletcher'}
    $price=[int]$Matches[1]
    if ($shop[1] -cnotmatch ' WEST_TRADE_SHOP step=BUY at=(\d+) silver=5 arrows=12$' -or
        [int]$Matches[1] -le $price) {throw 'No arrow purchase with real money'}
    $purchase=[int]$Matches[1]
    if ($r[2] -cnotmatch ' WEST_TRADE_CALL batch=([a-f0-9-]{36}) at=(\d+) open=(\d+)$' -or
        [int]$Matches[2] -ne ($muster+400) -or [int]$Matches[3] -ne ($muster+1400)) {throw 'Unrelated battle'}
    $batch=$Matches[1];$open=[int]$Matches[3]
    if ($r[3] -cnotmatch " WEST_TRADE_END batch=$batch at=(\d+) side=([12]) survivors=(\d+)$" -or
        [int]$Matches[1] -le $open -or [int]$Matches[1] -gt ($open+1500) -or [int]$Matches[3] -notin (1..12)) {
        throw 'No surviving victor to trade with'
    }
    $end=[int]$Matches[1];$side=[int]$Matches[2];$survivors=[int]$Matches[3]
    if ($r[4] -cnotmatch " WEST_TRADE_NEWS batch=$batch coach=134-123 at=(\d+) arrows=12 price=4 silver=5 desk=1 camp=0$" -or
        [int]$Matches[1] -lt $end -or [int]$Matches[1] -le $purchase) {throw 'No demand reported at the western coach stop'}
    $last=[int]$Matches[1]
    foreach ($n in 5,11) {
        $back=if ($n -eq 5) {'false'} else {'true'}
        if ($r[$n] -cnotmatch " WEST_TRADE_UNIT batch=$batch index=(\d+) uuid=([a-f0-9-]{36}) rejoined=$back walked=([\d.]+)$" -or
            [int]$Matches[1] -ge 24 -or (([int]$Matches[1]%6 -lt 3) -ne ($side -eq 1)) -or [double]$Matches[3] -le 600) {
            throw 'Skipped road or wrong recipient'
        }
        if ($n -eq 5) {$first=$Matches[1];$person=$Matches[2]}
        else {
            $second=$Matches[1]
            if (($second -ceq $first) -ne ($person -ceq $Matches[2]) -or
                (($second -ceq $first) -ne ($survivors -eq 1))) {throw 'Did not retest the same detachment'}
        }
    }
    foreach ($n in 6,7,8,12) {
        $who=if ($n -eq 12) {$second} else {$first}
        $action=switch($n){6{'ASK'}7{'SELL'}8{'REPEAT'}12{'AGAIN'}}
        $reply=switch($n){6{'offer silver=5 arrows=12'}7{'paid silver=9 arrows=0'}default{'done silver=9 arrows=0'}}
        if ($r[$n] -cnotmatch " WEST_TRADE_TOUCH batch=$batch step=$action index=$who at=(\d+) answer=$reply$" -or
            [int]$Matches[1] -lt ($last+8) -or [int]$Matches[1] -ge ($end+3600) -or
            ($n -eq 7 -and [int]$Matches[1] -gt ($last+200))) {throw "Unverified west sale at $action"}
        $last=[int]$Matches[1]
    }
    if ($r[9] -cne "[ATLAS] WEST_TRADE_DISK world=$world batch=$batch arrows=0 silver=9" -or
        $r[10] -cnotmatch " SAND_LOGIN world=$world silver=9 feet=" -or
        $r[13] -cnotmatch " REGIONAL_WEST_TRADE_OK batch=$batch side=$side first=$first second=$second shop=2 camp=4 arrows=0 profit=3 silver=9 hp=20 neutral=true rejoined=true walked=([\d.]+)$" -or
        [double]$Matches[1] -le 600) {throw 'Missing persisted earnings or duplicate-order protection'}
}
function Assert-SurveyWestJoin {
    param($Section,$Order)
    $photos=foreach ($name in 'watch','captain','invite','sworn','ready','strike','road','result') {"regional_west_join_$name"}
    $rows=@($Section -cmatch '^\[ATLAS\] (WEST_JOIN_(FIXTURE|KIT|CALL|OFFER|SWORN|OPEN|HIT|QUIT|END)|REGIONAL_WEST_JOIN_OK) ')
    if (($Order -join ',') -cne ($photos -join ',') -or $rows.Count -notin 9,10 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_west_join .* mode=SURVIVAL ').Count -ne 1 -or
        $rows[0] -cnotmatch ' WEST_JOIN_FIXTURE world=AtlasQA-[a-f0-9-]{36} before=(\d+) skip=12000 sun=(\d+) muster=16000 silver=6$' -or
        $Matches[1] -cne $Matches[2] -or [int]$Matches[1] -ge 400 -or
        $rows[1] -cne '[ATLAS] WEST_JOIN_KIT qa=true iron_sword=1 remaining=30 slot=1 armour=0 other=0 silver=6' -or
        $rows[2] -cnotmatch ' WEST_JOIN_CALL batch=([a-f0-9-]{36}) prior=([a-f0-9-]{36}) at=16400 muster=16000 walked=([\d.]+)$' -or
        $Matches[1] -ceq $Matches[2] -or [double]$Matches[3] -le 396) {
        throw 'Missing Sandford walk, clock or sword fixture for the west encounter'
    }
    $batch=$Matches[1]
    if ($rows[3] -cnotmatch " WEST_JOIN_OFFER batch=$batch at=(\d+) captain=0 shift=false ally=0 empty=true$" -or
        [int]$Matches[1] -lt 16400) {throw 'A first conversation must leave the player neutral'}
    $offered=[int]$Matches[1]
    if ($rows[4] -cnotmatch " WEST_JOIN_SWORN batch=$batch at=(\d+) captain=0 shift=true ally=1 live=false$" -or
        [int]$Matches[1] -lt ($offered+8) -or [int]$Matches[1] -gt ($offered+200) -or [int]$Matches[1] -ge 17400 -or
        $rows[5] -cne "[ATLAS] WEST_JOIN_OPEN batch=$batch at=17400 company=12 enemy=12 armed=true") {
        throw 'West volunteer did not confirm before the two armies engaged'
    }
    if ($rows[6] -cnotmatch " WEST_JOIN_HIT batch=$batch at=(\d+) slot=(\d+) hp=([\d.]+) loss=([\d.]+) left=([\d.]+) wear=(\d+) swings=(\d+) effort=100->80 seq=(\d+)->(\d+) sprint=false$" -or
        [int]$Matches[1] -lt 17400 -or [int]$Matches[2] -ge 24 -or ([int]$Matches[2]%6) -lt 3 -or
        [double]$Matches[4] -le 0 -or [double]$Matches[3] -le [double]$Matches[5] -or
        [int]$Matches[6] -lt 1 -or [int]$Matches[7] -ne [int]$Matches[9] -or
        [int]$Matches[9] -ne ([int]$Matches[8]+1)) {throw 'Missing a sword wound paid for by exactly one stamina action'}
    $at=[int]$Matches[1]
    $swings=$Matches[7]
    $withdrawn='false'
    if ($rows.Count -eq 10) {
        if ($rows[7] -cnotmatch " WEST_JOIN_QUIT batch=$batch at=(\d+) range=([\d.]+) ally=0$" -or
            [int]$Matches[1] -le $at -or [double]$Matches[2] -le 70 -or [double]$Matches[2] -ge 73) {
            throw 'West commission ended without leaving the field'
        }
        $at=[int]$Matches[1]
        $withdrawn='true'
    }
    if ($rows[-2] -cnotmatch " WEST_JOIN_END batch=$batch at=(\d+) winner=([012]) wheat=(\d+) copper=(\d+) withdrawn=$withdrawn$" -or
        [int]$Matches[1] -le $at -or [int]$Matches[1] -gt 18900 -or [int]$Matches[3] -gt 12 -or [int]$Matches[4] -gt 12 -or
        ([int]$Matches[3] -gt [int]$Matches[4] -and $Matches[2] -ne '1') -or
        ([int]$Matches[3] -lt [int]$Matches[4] -and $Matches[2] -ne '2')) {throw 'Invalid outcome for the west encounter'}
    $end=[int]$Matches[1]
    $winner=$Matches[2]
    if ($rows[-1] -cnotmatch " REGIONAL_WEST_JOIN_OK batch=$batch at=(\d+) winner=$winner withdrawn=$withdrawn offers=1 sworn=1 swings=$swings hud=100->80->hidden reported=true roundtrip=true silver=6 hp=([\d.]+)$" -or
        [int]$Matches[1] -le $end -or [double]$Matches[2] -le 0 -or [double]$Matches[2] -gt 20) {
        throw 'Missing west battle message, personal stamina or saved allegiance'
    }
}

function Assert-SurveyWestBattle {
    param($Section,$Order,[switch]$Bypass,[switch]$Rally)
    $route=if($Bypass){'regional_west_bypass'}elseif($Rally){'regional_west_rally'}else{'regional_west_battle'}
    $list=@('watch','detour','wheat','copper','ranks','draw','volley','clash')
    if($Bypass){$list+=@('north','reply','rear','east')}
    $list+=@('loss','rest')
    if($Rally){$list+=@('withdraw','formed','back','reply')}
    $photos=foreach ($n in $list) {"${route}_$n"}
    $rows=@($Section -cmatch '^\[ATLAS\] (WEST_BATTLE_(FIXTURE|PASS|CALL|LINE|WAR|HIT|END)|REGIONAL_WEST_BATTLE_OK) ')
    if (($Order -join ',') -cne ($photos -join ',') -or $rows.Count -ne 9 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$route .* mode=SURVIVAL ").Count -ne 1 -or
        $rows[0] -cnotmatch ' WEST_BATTLE_FIXTURE world=AtlasQA-[a-f0-9-]{36} before=(\d+) skip=12000 sun=(\d+) muster=16000 silver=6$' -or
        $Matches[1] -cne $Matches[2] -or [int]$Matches[1] -ge 400) {
        throw 'Missing isolated west watch, game-clock offset or views'
    }
    if ($rows[1] -cnotmatch ' WEST_BATTLE_PASS batch=([a-f0-9-]{36}) at=(\d+) bodies=24 walked=([\d.]+)$' -or
        [int]$Matches[2] -lt 14400 -or [int]$Matches[2] -ge 16000 -or [double]$Matches[3] -le 396) {
        throw 'Did not walk from Sandford to see the detour'
    }
    $prior=$Matches[1]
    if ($rows[2] -cnotmatch " WEST_BATTLE_CALL batch=([a-f0-9-]{36}) prior=$prior at=16400 muster=16000$" -or
        $Matches[1] -ceq $prior) {throw 'Confused the earlier detour with the battle force'}
    $batch=$Matches[1]
    if ($rows[3] -cnotmatch " WEST_BATTLE_LINE batch=$batch at=(\d+) south=24 wheat=12 copper=12 seen=both min=([\d.]+)$" -or
        [int]$Matches[1] -le 16400 -or [int]$Matches[1] -ge 17400 -or [double]$Matches[2] -le 40 -or
        @($Section -ceq "[ATLAS] WEST_BATTLE_VIEW batch=$batch client=24 neutral=true").Count -ne 1 -or
        $rows[4] -cne "[ATLAS] WEST_BATTLE_WAR batch=$batch at=17400 local=true neutral=true") {
        throw 'Missing formed ranks, visible soldiers or local combat'
    }
    $kind='';$last=17400
    foreach ($row in $rows[5..6]) {
        if ($row -cnotmatch " WEST_BATTLE_HIT batch=$batch at=(\d+) kind=(melee|arrow) from=(\d+) to=(\d+) loss=([\d.]+)$" -or
            [int]$Matches[1] -lt $last -or $Matches[2] -ceq $kind -or [int]$Matches[3] -ge 24 -or
            [int]$Matches[4] -ge 24 -or [double]$Matches[5] -le 0 -or [double]$Matches[5] -gt 20) {
            throw 'Missing a genuine bow or hand-to-hand wound'
        }
        $last=[int]$Matches[1];$kind=$Matches[2]
        $from=[int]$Matches[3]%6;$to=[int]$Matches[4]%6
        if (($from -lt 3) -eq ($to -lt 3) -or ($kind -ceq 'arrow' -and $from -notin 2,4)) {
            throw 'Same side hit or no bow'
        }
    }
    if ($rows[7] -cnotmatch " WEST_BATTLE_END batch=$batch at=(\d+) winner=([012]) wheat=(\d+) copper=(\d+) deaths=(\d+) shots=(\d+) arrowHits=(\d+) melee=([1-9]\d*) hitSides=3$") {
        throw 'Missing battle result'
    }
    $ended=[int]$Matches[1];$winner=[int]$Matches[2];$wheat=[int]$Matches[3];$copper=[int]$Matches[4]
    $deaths=[int]$Matches[5];$arrows=[int]$Matches[6];$hits=[int]$Matches[7]
    if ($ended -lt $last -or $ended -gt 18900 -or $wheat -gt 12 -or $copper -gt 12 -or
        $deaths -le 0 -or $wheat+$copper+$deaths -ne 24 -or $arrows -lt 2 -or $arrows -gt 64 -or
        $hits -le 0 -or $hits -gt $arrows -or ($wheat -gt $copper -and $winner -ne 1) -or
        ($copper -gt $wheat -and $winner -ne 2) -or
        $rows[8] -cnotmatch " REGIONAL_WEST_BATTLE_OK batch=$batch at=(\d+) winner=$winner stable=24 neutral=true hp=20 silver=6 rest=true announced=true onlyClock=12000$" -or
        [int]$Matches[1] -lt ($ended+24)) {throw 'Inconsistent losses, result or civilian at rest'}
    if($Rally){
        & (Join-Path $PSScriptRoot 'AssertWestRally.ps1') -Section $Section -Batch $batch -Ended $ended -Winner $winner -Wheat $wheat -Copper $copper
    }
    if(!$Bypass){return}
    $finish=[int]$Matches[1]
    $cross=@($Section -cmatch '^\[ATLAS\] (WEST_BYPASS_(LINE|ASK|EAST|FAR)|REGIONAL_WEST_BYPASS_OK) ')
    if ($cross.Count -ne 5 -or
        $cross[0] -cnotmatch " WEST_BYPASS_LINE batch=$batch run=([a-f0-9-]{36}) at=(\d+) field=(\d+) passing=5$" -or
        $Matches[1] -in $batch,$prior -or [int]$Matches[2] -lt 17180 -or
        [int]$Matches[3] -gt 24 -or [int]$Matches[3] -lt (24-$deaths)) {throw 'Missing independent passing company'}
    $at=[int]$Matches[2];$field=[int]$Matches[3]
    if ($cross[1] -cnotmatch " WEST_BYPASS_ASK batch=$batch at=(\d+) side=5 officer=[a-f0-9-]{36} empty=true town=134$" -or
        [int]$Matches[1] -le $at -or [int]$Matches[1] -le 17400) {throw 'No on-foot officer contact'}
    $at=[int]$Matches[1]
    if ($cross[2] -cnotmatch " WEST_BYPASS_EAST batch=$batch at=(\d+) north=5 crossed=5 rejoined=5 clearance=([\d.]+)$" -or
        [int]$Matches[1] -le $at -or [double]$Matches[2] -le 0.65) {throw 'Blocked centre or incomplete north detour'}
    $at=[int]$Matches[1]
    if ($cross[3] -cnotmatch " WEST_BYPASS_FAR batch=$batch at=(\d+) released=5 east=true nbt=2$" -or
        [int]$Matches[1] -le $at -or [int]$Matches[1] -ge $finish) {throw 'Missing eastward handoff or campaign readback'}
    if ($cross[4] -cnotmatch " REGIONAL_WEST_BYPASS_OK batch=$batch at=$finish asked=1 crew=5 client=5 banner=5 hp=20 stable=true peak=(\d+) added=([1-4]) min=([\d.]+) civilian=true silver=6$" -or
        [int]$Matches[1] -lt ($field+5) -or [int]$Matches[1] -gt 32 -or [double]$Matches[3] -le 130) {
        throw 'Incomplete neutral column, over budget or changed traveller'
    }
}
function Assert-SurveyWestDetour {
    param($Section,$Order)
    $photos=foreach ($n in 'turn','road','officer','return','south','merge') {"regional_west_detour_$n"}
    $rows=@($Section -cmatch '^\[ATLAS\] (DETOUR_(FIXTURE|START|SPLIT|MET|DISK|BACK|MERGE)|SAND_LOGIN|REGIONAL_WEST_DETOUR_OK) ')
    if (($Order -join ',') -cne ($photos -join ',') -or $rows.Count -ne 9 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_west_detour .* mode=SURVIVAL ').Count -ne 1 -or
        $rows[0] -cnotmatch ' DETOUR_FIXTURE world=(AtlasQA-[a-f0-9-]{36}) before=(\d+) skip=12000 sun=(\d+) muster=16000 silver=6$' -or
        $Matches[2] -cne $Matches[3] -or [int]$Matches[2] -ge 400) {
        throw 'Missing the isolated second-departure clock fixture or views'
    }
    $world=$Matches[1]
    if ($rows[1] -cnotmatch ' DETOUR_START batch=([a-f0-9-]{36}) plan=DETOUR at=1440[0-2] walked=([\d.]+)$' -or
        [double]$Matches[2] -le 388) {throw 'Wrong order or skipped the real approach'}
    $batch=$Matches[1]
    if ($rows[2] -cnotmatch " DETOUR_SPLIT batch=$batch elapsed=(\d+) turn=0 road=3 bodies=24$" -or
        [int]$Matches[1] -ge 610) {throw 'Missing the simultaneous trail and road approaches'}
    $split=[int]$Matches[1]
    if ($rows[3] -cnotmatch " DETOUR_MET batch=$batch elapsed=(\d+) index=0 range=([\d.]+)$" -or
        [int]$Matches[1] -le $split -or [double]$Matches[2] -le 0 -or [double]$Matches[2] -ge 4) {
        throw 'The wheat officer was not asked in person'
    }
    $met=[int]$Matches[1]
    if ($rows[4] -cnotmatch " DETOUR_DISK world=$world batch=$batch at=(\d+) met=true silver=6$" -or
        [int]$Matches[1] -le (14400+$met) -or $rows[5] -cnotmatch " SAND_LOGIN world=$world silver=6 feet=") {
        throw 'No matching disk and login witnesses'
    }
    $saved=[int]($rows[4] -creplace '^.* at=(\d+) met=.*$','$1')-14400
    if ($rows[6] -cnotmatch " DETOUR_BACK batch=$batch elapsed=(\d+) identities=24 gap=(\d+) furthest=([\d.]+)$" -or
        [int]$Matches[1] -le $saved -or [int]$Matches[2] -le 0 -or [int]$Matches[2] -ge 230 -or
        [double]$Matches[3] -gt (4+.19*[int]$Matches[2])) {
        throw 'Different actors or discontinuity across a real save and reopening'
    }
    $back=[int]$Matches[1]
    if ($rows[7] -cnotmatch " DETOUR_MERGE batch=$batch elapsed=(\d+) northern=12 southern=12 returned=12 shortest=([\d.]+) spacing=([\d.]+)$" -or
        [int]$Matches[1] -le $back -or [double]$Matches[2] -le 65 -or [double]$Matches[3] -le .60) {
        throw 'Missing the full northern detour, main road file or return'
    }
    $merge=[int]$Matches[1]
    if ($rows[8] -cnotmatch " REGIONAL_WEST_DETOUR_OK batch=$batch elapsed=(\d+) wheat=12 destination=134 hint=1 restored=true hp=20 silver=6 onlyClock=12000$" -or
        [int]$Matches[1] -le $merge -or [int]$Matches[1] -ge 1110) {
        throw 'Incomplete detour conversation, merge or survival evidence'
    }
}
function Assert-SurveyBend {
    param($Name,$Section,$Order)
    $barter=$Name -ceq 'regional_bend_barter'
    $base=if ($barter){6000}else{0}
    $silver=if ($barter){5}else{6}
    $warn=$barter -or $Name -ceq 'regional_bend_warn'
    $hands=if ($warn){2}else{0}
    $high=if ($warn){7}else{0}
    $shots=if ($warn){'look','offer','warn','train','terrace','result','back'}else{'look','train','melee','result','back'}
    if ($barter){$shots='price','arrows','look','offer','warn','train','terrace','result','ask','bread','back','repeat','meal'}
    $frames=foreach($shot in $shots){"$($Name)_$shot"}
    $rows=@($Section -cmatch '^\[ATLAS\] (BEND_(LINE|HAND|CONTACT|RESULT|DISK)|SAND_LOGIN|REGIONAL_BEND_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne (6+$hands) -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Name .* mode=SURVIVAL ").Count -ne 1 -or
        $rows[0] -cnotmatch ' BEND_LINE batch=([a-f0-9-]{36}) at=(\d+) early=true walked=([\d.]+) guards=2 pack=1 band=2$' -or
        [int]$Matches[2] -lt $base -or [int]$Matches[2] -ge ($base+3530) -or [double]$Matches[3] -le 706){throw 'Missing full caravan on the west road before departure'}
    $batch=$Matches[1];$t=[int]$Matches[2]
    if ($warn){
        if ($rows[1] -cnotmatch " BEND_HAND batch=$batch index=1 low=false at=(\d+) lead=([a-f0-9-]{36})$" -or
            [int]$Matches[1] -le $t){throw 'Guard did not offer directions'}
        $t=[int]$Matches[1];$lead=$Matches[2]
        if ($rows[2] -cnotmatch " BEND_HAND batch=$batch index=2 low=true at=(\d+) lead=$lead$" -or
            [int]$Matches[1] -lt ($t+8) -or [int]$Matches[1] -gt ($t+200) -or [int]$Matches[1] -ge ($base+3663)){
            throw 'Missing timely confirmation at the same guard'
        }
    }
    if ($rows[1+$hands] -cnotmatch " BEND_CONTACT batch=$batch at=(\d+) warn=$($warn.ToString().ToLowerInvariant()) hits=(\d+) terrace=$high metre=([\d.]+)$" -or
        [int]$Matches[1] -lt ($base+3663) -or [int]$Matches[1] -ge ($base+4520) -or ([int]$Matches[2] -eq 0) -ne $warn -or
        [double]$Matches[3] -lt 1790){throw 'Missing real ambush or high path'}
    $contact=[int]$Matches[1]
    if ($rows[2+$hands] -cnotmatch " BEND_RESULT batch=$batch at=(\d+) result=(SAFE|WIN|LOSS|HOLD) attackers=([0-3]) hits=(\d+) guards=([012]) band=([012])$" -or
        [int]$Matches[1] -lt $contact -or [int]$Matches[1] -gt ($base+4520)){throw 'No settlement on the observed shift'}
    $end=[int]$Matches[1];$result=$Matches[2];$sides=[int]$Matches[3];$hits=[int]$Matches[4];$guards=[int]$Matches[5];$band=[int]$Matches[6]
    if (($result -ceq 'SAFE') -ne $warn -or ($sides -eq 0) -ne $warn -or ($hits -eq 0) -ne $warn -or
        ($guards -eq 0) -ne ($result -ceq 'LOSS') -or ($band -eq 0) -ne ($result -ceq 'WIN') -or
        ($warn -and ($guards+$band) -ne 4) -or
        $rows[3+$hands] -cnotmatch " BEND_DISK world=(AtlasQA-[a-f0-9-]{36}) batch=$batch result=$result$"){
        throw 'Inconsistent casualties or saved caravan'
    }
    $world=$Matches[1]
    if ($rows[4+$hands] -cnotmatch " SAND_LOGIN world=$world silver=$silver feet=" -or
        $rows[5+$hands] -cnotmatch " REGIONAL_BEND_OK batch=$batch result=$result mule=[a-f0-9-]{36} walked=([\d.]+) pack=([\d.]+) clearance=([\d.]+) clicks=$hands hits=$hits terrace=$high hp=20 silver=$silver neutral=true rejoined=true natural=true fixture=false$" -or
        [double]$Matches[1] -le 824 -or [double]$Matches[2] -le 30 -or ($warn -and [double]$Matches[2] -le 73) -or
        [double]$Matches[3] -le 1.5){throw 'Walk, mule, centre clearance or persistence not proven'}
    if ($barter) {
        $steps=@($Section -cmatch '^\[ATLAS\] (PANNIER_[A-Z_]+|BEND_RESULT|BEND_DISK|SAND_LOGIN) ')
        if ($steps.Count -ne 10 -or $steps[0] -cnotmatch ' PANNIER_SHOP silver=5 arrows=12 grams=600 at=(\d+)$' -or
            [int]$Matches[1] -ge $base -or $steps[1] -cne $rows[4] -or
            $steps[2] -cnotmatch " PANNIER_HAND batch=$batch at=(\d+) mule=([a-f0-9-]{36}) index=1 low=false$" -or
            [int]$Matches[1] -le $end){throw 'No ordinary arrow purchase and arrival before barter'}
        $ask=[int]$Matches[1];$mule=$Matches[2]
        if ($steps[3] -cnotmatch " PANNIER_HAND batch=$batch at=(\d+) mule=$mule index=2 low=true$" -or
            [int]$Matches[1] -lt ($ask+8) -or [int]$Matches[1] -gt ($ask+200) -or
            $steps[4] -cne "[ATLAS] PANNIER_TRADE batch=$batch silver=5 arrows=8 bread=2 grams=1200" -or
            $steps[5] -cne "[ATLAS] PANNIER_DISK batch=$batch silver=5 arrows=8 bread=2 paid=true" -or
            $steps[6] -cne $rows[5] -or $steps[7] -cne $rows[6]){throw 'Pannier exchange or save mismatch'}
        $paid=[int]$Matches[1]
        if ($steps[8] -cnotmatch " PANNIER_HAND batch=$batch at=(\d+) mule=$mule index=3 low=false$" -or
            [int]$Matches[1] -le $paid -or [int]$Matches[1] -ge 12000 -or $rows[7] -cnotmatch " mule=$mule " -or
            $steps[9] -cnotmatch " PANNIER_OK batch=$batch mule=$mule orders=1 bread=1 arrows=8 grams=800 hunger=(\d+)->(\d+) soldOut=true silver=5 fixture=false$" -or
            [int]$Matches[1] -le 0 -or [int]$Matches[2] -le [int]$Matches[1] -or [int]$Matches[2] -gt 20){
            throw 'Missing same-mule refusal or surviving meal'
        }
    }
}
function Assert-SurveyWestPass {
    param($Section,$Order,[switch]$Dusk)
    $prefix=if ($Dusk) {'regional_west_lamp'} else {'regional_west_pass'}
    $natural=if ($Dusk) {'false'} else {'true'}
    $photos=foreach ($n in 'station','copper','wheat','officer','cross','clear') {"${prefix}_$n"}
    if ($Dusk) {
        $lights=@($Section -cmatch '^\[ATLAS\] WEST_LAMP ')
        if ($lights.Count -ne 1 -or $lights[0] -cnotmatch '^\[ATLAS\] WEST_LAMP start=18000 sources=2 paired=(\d+) faces=([1-9]\d*)$' -or [int]$Matches[1] -lt 3) {
            throw 'Two lit standards must pass together and reach the ground'
        }
    }
    $rows=@($Section -cmatch '^\[ATLAS\] (WEST_(VERGE|START|FULL|MET|CROSS)|REGIONAL_WEST_PASS_OK) ')
    if (($Order -join ',') -cne ($photos -join ',') -or $rows.Count -ne 6 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$prefix .* mode=SURVIVAL ").Count -ne 1 -or
        $rows[0] -cnotmatch ' WEST_VERGE at=(\d+) north=true station=134 walked=([\d.]+) silver=6$' -or
        [int]$Matches[1] -ge 2400 -or [double]$Matches[2] -le 387 -or
        $rows[1] -cnotmatch ' WEST_START batch=([a-f0-9-]{36}) start=(2399|2400|2401) plan=PASS$') {
        throw 'Missing the original Sandford approach and first neutral march'
    }
    $batch=$Matches[1]
    if ($rows[2] -cnotmatch " WEST_FULL batch=$batch elapsed=(\d+) wheat=12 copper=12 distinct=24$" -or
        [int]$Matches[1] -ge 510) {throw 'Missing a whole company before the approach'}
    $full=[int]$Matches[1]
    if ($rows[3] -cnotmatch " WEST_MET batch=$batch elapsed=(\d+) index=3 empty=true distance=([\d.]+)$" -or
        [int]$Matches[1] -le $full -or [double]$Matches[2] -ge 4 -or [double]$Matches[2] -le 0) {
        throw 'The copper officer was never asked in person'
    }
    $met=[int]$Matches[1]
    if ($rows[4] -cnotmatch " WEST_CROSS batch=$batch elapsed=(\d+) pairs=144 together=(\d+) shortest=([\d.]+) spacing=([\d.]+) centre=([\d.]+)$" -or
        [int]$Matches[1] -le $met -or [int]$Matches[1] -le 650 -or [int]$Matches[1] -ge 910 -or
        [int]$Matches[2] -ne (1+[int]$Matches[1]-$full) -or [double]$Matches[3] -le 38 -or
        [double]$Matches[4] -le .6 -or [double]$Matches[5] -le .65) {
        throw 'Interrupted, overlapping or obstructed passage'
    }
    $cross=[int]$Matches[1]
    if ($rows[5] -cnotmatch " REGIONAL_WEST_PASS_OK batch=$batch view=(\d+) replied=1 copper=12 destination=123 elapsed=(\d+) centreSteps=(\d+) walked=([\d.]+) hp=20 silver=6 neutral=true natural=${natural}$" -or
        [int]$Matches[1] -lt 8 -or [int]$Matches[2] -le $cross -or [int]$Matches[2] -ge 1100 -or
        [int]$Matches[3] -lt 60 -or [double]$Matches[4] -le 419) {
        throw 'Missing an on-foot passage through the open road after both files crossed'
    }
}
function Assert-SurveySandMarch {
    param([string[]]$Section,[string[]]$Order)
    $frames=foreach($name in 'north','south','return','advance','ranks','clash'){"regional_sand_march_$name"}
    $rows=@($Section -cmatch '^\[ATLAS\] (MARCH_(ENTER|PAUSE|HALT|DISK|BACK|RANKS|WAR)|SAND_LOGIN|REGIONAL_SAND_MARCH_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne 9 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:sandford ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_sand_march .* mode=SURVIVAL ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] SAND_(JOIN_KIT|FLAG) ').Count -ne 0 -or
        $rows[0] -cnotmatch ' MARCH_ENTER batch=([a-f0-9-]{36}) opening=(\d+) at=(\d+) bodies=24 shields=8 reserve=8 bows=8 nearest=([\d.]+)$'){
        throw 'Missing the two original field columns or a neutral observer'
    }
    $batch=$Matches[1];$opened=[long]$Matches[2];$enter=[long]$Matches[3];$nearest=[double]$Matches[4]
    if ($enter -lt $opened -or $enter -ge ($opened+500) -or $nearest -lt 35 -or
        $rows[1] -cnotmatch " MARCH_PAUSE batch=$batch at=(\d+) paused=16$"){throw 'Missing the paused march'}
    $pause=[long]$Matches[1]
    if ($pause -lt ($opened+500) -or $rows[2] -cnotmatch " MARCH_HALT batch=$batch at=(\d+) bodies=24 depth=15$"){
        throw 'Missing the assembly halt'
    }
    $halt=[long]$Matches[1]
    if ($halt -le $pause -or $rows[3] -cnotmatch " MARCH_DISK world=(AtlasQA-[a-f0-9-]{36}) batch=$batch feet=24 silver=6$"){
        throw 'Missing the saved ranks'
    }
    $world=$Matches[1]
    if ($rows[4] -cnotmatch " SAND_LOGIN world=$world silver=6 feet=" -or
        $rows[5] -cnotmatch " MARCH_BACK batch=$batch at=(\d+) uuid=24 feet=24 bodies=24$"){
        throw 'Incomplete marching roster after reload'
    }
    $back=[long]$Matches[1]
    if ($back -le $halt -or $back -ge ($opened+805) -or
        $rows[6] -cnotmatch " MARCH_RANKS batch=$batch at=(\d+) bodies=24 north=12 south=12 shortest=([\d.]+)$"){
        throw 'Missing the second stage of the march'
    }
    $posted=[long]$Matches[1];$distance=[double]$Matches[2]
    if ($distance -le 30 -or $posted -le ($opened+805) -or $posted -ge ($opened+1400) -or
        $rows[7] -cne "[ATLAS] MARCH_WAR batch=$batch at=$($opened+1400) bodies=24" -or
        $rows[8] -cnotmatch " REGIONAL_SAND_MARCH_OK batch=$batch bodies=24 paused=true saved=true volleys=2 hit=true neutral=true silver=6 natural=true walked=([\d.]+)$" -or
        [double]$Matches[1] -le 103){throw 'Missing physical march, original battle time, or natural first contact'}
}
function Assert-SurveySandAid {
    param([string[]]$Section,[string[]]$Order,[switch]$WestGuide)
    $origin=if($WestGuide){'regional_west_guide'}else{'regional_sand_aid'}
    $frames=foreach($name in 'offer','line','cost','working','healed','spent','result','return'){"regional_sand_aid_$name"}
    $rows=@($Section -cmatch '^\[ATLAS\] (AID_(RANK|WOUND|TREATED|DISK)|SAND_LOGIN|REGIONAL_SAND_AID_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne 6 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:sandford ').Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$origin .* mode=SURVIVAL ").Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] SAND_JOIN_KIT ').Count -gt 0 -or
        $rows[0] -cnotmatch ' AID_RANK batch=([a-f0-9-]{36}) ally=1 units=24 silver=6 armed=false at=(\d+)$'){
        throw 'Missing unarmed volunteer or live Sandford formation'
    }
    $batch=$Matches[1];$war=[long]$Matches[2]
    if ($rows[1] -cnotmatch " AID_WOUND batch=$batch slot=(\d+) hits=[1-9]\d* before=([\d.E-]+) after=([\d.E-]+) silver=5 actor=\d+ at=(\d+)$"){
        throw 'Missing injury or verified recovery'
    }
    $slot=[int]$Matches[1];$hurt=[double]$Matches[2];$healed=[double]$Matches[3];$at=[long]$Matches[4]
    if ($slot -ge 24 -or $slot%6 -gt 2 -or $at -lt ($war+16) -or $at -ge ($war+1500) -or
        $hurt -le 0 -or $hurt -ge 20 -or [Math]::Abs([Math]::Min([double]20,$hurt+6)-$healed) -gt .0001 -or
        $rows[2] -cnotmatch ' AID_TREATED prices=[1-9]\d* attempts=[1-9]\d* started=[1-9]\d* interrupted=\d+ paid=1 spent=1 wage=false$' -or
        $rows[3] -cnotmatch " AID_DISK world=(AtlasQA-[a-f0-9-]{36}) batch=$batch slot=$slot silver=5$"){
        throw 'Invalid ally, aid amount, fee, repeat or save'
    }
    $world=$Matches[1]
    if ($rows[4] -cnotmatch " SAND_LOGIN world=$world silver=5 feet=" -or
        $rows[5] -cnotmatch " REGIONAL_SAND_AID_OK batch=$batch slot=$slot winner=[012] silver=5 hands=empty attacks=0 neutral=true saved=true natural=true walked=([\d.]+)$" -or
        [double]$Matches[1] -le 150){
        throw 'Lost field dressing, funds or neutral status on reload'
    }
}
function Assert-SurveyWestGuide {
    param([string[]]$Section,[string[]]$Order)
    $frames=foreach($name in 'driver','news','captain','offer','accepted','waiting','turn','pair','merge','home','again'){"regional_west_guide_$name"}
    $r=@($Section -cmatch '^\[ATLAS\] (GUIDE_(WOUND|WAIT|NEWS|MARCH|ORDER|LINE|MERGE|CAMP|DISK)|REGIONAL_WEST_GUIDE_OK) ')
    if ($r.Count -ne 10 -or $Order.Count -ne 19 -or ($Order[8..18] -join ',') -cne ($frames -join ',') -or
        $r[0] -cnotmatch ' GUIDE_WOUND battle=([a-f0-9-]{36}) slot=(\d+) name=(\d+) uuid=([a-f0-9-]{36}) hp=([\d.]+) spent=(\d+) due=26400 silver=5$'){
        throw 'Missing living beneficiary or guide photographs'
    }
    $source=$Matches[1];$slot=[int]$Matches[2];$number=[int]$Matches[3];$patient=$Matches[4];$life=$Matches[5]
    $cut=[array]::IndexOf($Section,$r[0])
    if ($cut -lt 6){throw 'No original trip before the north trail'}
    Assert-SurveySandAid -Section ($Section[0..($cut-1)]) -Order ($Order[0..7]) -WestGuide
    if ([double]$life -le 0 -or [double]$life -gt 20 -or $number -ne (3*[Math]::Floor($slot/6)+$slot%6+1) -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SAND_AID_OK batch=$source slot=$slot ").Count -ne 1 -or
        $r[1] -cnotmatch ' GUIDE_WAIT world=(AtlasQA-[a-f0-9-]{36}) before=(\d+) after=25080 skip=(\d+) sun=(\d+) walked=([\d.]+) location=134$' -or
        [long]$Matches[2] -ne [long]$Matches[4] -or [long]$Matches[2]+[long]$Matches[3] -ne 25080 -or [double]$Matches[5] -le 330){
        throw 'A real casualty and one empty station wait are required'
    }
    $world=$Matches[1];$skip=$Matches[3]
    if (@($Section -ceq "[ATLAS] AID_DISK world=$world batch=$source slot=$slot silver=5").Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] SAND_LOGIN world=$world silver=5 feet=").Count -ne 2 -or
        $r[2] -cnotmatch " GUIDE_NEWS battle=$source name=$number coach=134-123 seconds=(\d+) silver=5$" -or
        [int]$Matches[1] -le 60 -or [int]$Matches[1] -gt 75 -or
        $r[3] -cnotmatch ' GUIDE_MARCH batch=([a-f0-9-]{36}) depart=26400 planned=PASS feet='){
        throw 'The original driver, saved beneficiary or normal appointment was not observed'
    }
    $march=$Matches[1]
    if ($march -ceq $source -or
        $r[4] -cnotmatch " GUIDE_ORDER batch=$march quote=(\d+) confirmed=(\d+) officer=([a-f0-9-]{36}) planned=DETOUR$" -or
        [long]$Matches[1] -lt 26400 -or [long]$Matches[2] -gt 26790 -or [long]$Matches[2]-[long]$Matches[1] -lt 8 -or
        [long]$Matches[2]-[long]$Matches[1] -gt 200 -or $Matches[3] -ceq $patient -or
        $r[5] -cnotmatch " GUIDE_LINE batch=$march march=11 waiting=1 copper=12 total=24 age=(\d+)$" -or
        [int]$Matches[1] -gt 750 -or
        $r[6] -cnotmatch " GUIDE_MERGE uuid=$patient after=([a-f0-9-]{36}) at=(\d+) feet=" -or
        $Matches[1] -ceq $patient -or [long]$Matches[2] -le 27213 -or
        $r[7] -cnotmatch " GUIDE_CAMP batch=$march uuid=$patient followed=([\d.]+) walked=([\d.]+) hp=([0-9.]+)$" -or
        [double]$Matches[1] -le 106 -or [double]$Matches[2] -le 700 -or $Matches[3] -cne $life){
        throw 'Wrong leader, invented recruit, route, movement or health'
    }
    if ($r[8] -cne "[ATLAS] GUIDE_DISK world=$world batch=$march uuid=$patient plan=DETOUR silver=5" -or
        $r[9] -cnotmatch " REGIONAL_WEST_GUIDE_OK battle=$source batch=$march uuid=$patient slot=$slot name=$number officers=2 patientTalks=2 seen=24 reloads=2 silver=5 waitingOnly=$skip walked=([\d.]+)$" -or
        [double]$Matches[1] -le 700){
        throw 'Original patient and committed north route must survive the second reload'
    }
}
function Assert-SurveySandPact {
    param([string[]]$Section,[string[]]$Order)
    $frames='regional_sand_ranks,regional_pact_battle,regional_pact_carry,regional_pact_done,regional_pact_retreat,regional_pact_report,regional_pact_again'
    $r=@($Section -cmatch '^\[ATLAS\] (SAND_(OPEN|FLAG|START|HIT|END|LOGIN)|PACT_(TAP|AGREED|LEAVE|MAP|DISK)|REGIONAL_SAND_PACT_OK) ')
    if (($Order -join ',') -cne $frames -or $r.Count -lt 14 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:sandford ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_sand_pact .* mode=SURVIVAL ').Count -ne 1 -or
        $r[0] -cnotmatch '^\[ATLAS\] SAND_OPEN batch=([a-f0-9-]{36}) at=(\d+) units=24 groups=4 bows=8$'){
        throw 'Missing natural start or formation'
    }
    $batch=$Matches[1]
    $battle=[long]$Matches[2]+1400
    if ($r[1] -cne "[ATLAS] SAND_START batch=$batch at=$battle formed=24 neutral=true"){
        throw 'Changed assembly clock or badge'
    }
    $k=2
    $loss=@(0,0)
    $slain=@{}
    $hits=0
    $taps=0
    $offers=0
    $first=0
    $last=$battle
    $confirmed=0
    $opening=0
    while ($k -lt $r.Count -and $r[$k] -cnotmatch '^\[ATLAS\] SAND_END '){
        if ($r[$k] -cmatch "^\[ATLAS\] SAND_HIT batch=$batch n=(\d+) at=(\d+) from=(\d+) to=(\d+) loss=([\d.]+) hp=([\d.]+)$"){
            $from=[int]$Matches[3]
            $to=[int]$Matches[4]
            if ([int]$Matches[1] -ne ++$hits -or [long]$Matches[2] -lt $battle -or [long]$Matches[2] -gt $battle+1500 -or
                $from -ge 24 -or $to -ge 24 -or ($from%6 -lt 3) -eq ($to%6 -lt 3) -or $slain.ContainsKey($to) -or
                [double]$Matches[5] -le 0 -or [double]$Matches[6] -ge 20) {throw 'Wrong combat evidence'}
            if ([double]$Matches[6] -eq 0){
                $slain[$to]=$true
                $loss[[int]($to%6 -ge 3)]++
            }
        }elseif ($r[$k] -cmatch "^\[ATLAS\] PACT_TAP batch=$batch n=(\d+) at=(\d+) side=([12]) sneak=(true|false) wheat=(\d+) copper=(\d+)$"){
            $at=[long]$Matches[2]
            $side=[int]$Matches[3]
            $w=[int]$Matches[5]
            $c=[int]$Matches[6]
            if ([int]$Matches[1] -ne ++$taps -or $at -le $last -or $at -ge $battle+1500 -or
                $w -lt 1 -or $w -gt 11 -or $c -lt 1 -or $c -gt 11 -or [math]::Abs($w-$c) -gt 2){
                throw 'Early, unbalanced or late mediation'
            }
            if($Matches[4] -ceq 'false'){
                $opening=$at
                $first=$side
                $offers++
                $confirmed=0
            }else{
                if(!$first -or $first -eq $side -or $at-$opening -gt 300){throw 'Invalid second flagstone'}
                $confirmed=$at
                $first=0
            }
            $last=$at
        }else{throw 'Unexpected enlistment or mixed field logs'}
        $k++
    }
    if (!$confirmed -or $r.Count-$k -ne 8 -or
        $r[$k] -cnotmatch "^\[ATLAS\] SAND_END batch=$batch ticks=(\d+) owner=0 wheat=(\d+) copper=(\d+) blows=$hits shots=([1-9]\d*) deaths=(\d+)$"){
        throw 'Not a negotiated ceasefire'
    }
    $at=$battle+[long]$Matches[1]
    $w=[int]$Matches[2]
    $c=[int]$Matches[3]
    if ($w -lt 1 -or $w -gt 11 -or $c -lt 1 -or $c -gt 11 -or [math]::Abs($w-$c) -gt 2 -or
        $w -ne 12-$loss[0] -or $c -ne 12-$loss[1] -or [int]$Matches[5] -ne $slain.Count -or
        $at -lt $confirmed -or $at-$opening -gt 302 -or $at -gt $battle+1500 -or
        $r[$k+1] -cnotmatch "^\[ATLAS\] PACT_AGREED batch=$batch at=$at heard=(\d+) wheat=$w copper=$c source=FLAG owner=0 west=2 south=3 neutral=true$"){
        throw 'Casualties or fares differ from the live battle'
    }
    $heard=[long]$Matches[1]
    if ($heard -lt $confirmed -or $heard -gt $at -or $at-$heard -gt 2 -or
        $r[$k+2] -cne "[ATLAS] PACT_LEAVE batch=$batch wheat=true copper=true retained=true" -or
        $r[$k+3] -cne "[ATLAS] PACT_MAP n=1 batch=$batch heard=$heard source=FLAG news=PACT" -or
        $r[$k+4] -cnotmatch "^\[ATLAS\] PACT_DISK world=(AtlasQA-[a-f0-9-]{36}) batch=$batch heard=$heard note=PACT$"){
        throw 'Missing retreat, map entry or compressed agreement'
    }
    $saved=$Matches[1]
    if ($r[$k+5] -cnotmatch "^\[ATLAS\] SAND_LOGIN world=$saved silver=6 feet=" -or
        $r[$k+6] -cne "[ATLAS] PACT_MAP n=2 batch=$batch heard=$heard source=FLAG news=PACT" -or
        $r[$k+7] -cnotmatch "^\[ATLAS\] REGIONAL_SAND_PACT_OK batch=$batch taps=$taps offers=([1-9]\d*) done=1 retreat=both map=2 silver=6 hp=20 neutral=true natural=true saved=true$" -or
        [int]$Matches[1] -gt $offers){throw 'Another player, result or report after reload'}
}
function Assert-SurveyReedMark {
    param([string[]]$Section,[string[]]$Order)
    $frames=foreach($name in 'flags','paper','blind','fog','steel','clash','away','ink'){"regional_reed_mark_$name"}
    $r=@($Section -cmatch '^\[ATLAS\] (REED_MARK_(OPEN|SEEN|CLEAR|HIT)|REGIONAL_REED_MARK_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $r.Count -ne 11 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:reed ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_reed_mark .* mode=SURVIVAL ').Count -ne 1 -or
        $r[0] -cnotmatch '^\[ATLAS\] REED_MARK_OPEN batch=([a-f0-9-]{36}) tick=(\d+)$'){
        throw 'Missing the first Reed Bay encounter or the civilian walk'
    }
    $batch=$Matches[1];$start=[long]$Matches[2]
    if ($r[5] -cnotmatch "^\[ATLAS\] REED_MARK_HIT batch=$batch tick=(\d+)$" -or
        [long]$Matches[1] -lt ($start+3000) -or [long]$Matches[1] -gt ($start+4100)){
        throw 'No real damage in the first toll gate battle'
    }
    $hit=[long]$Matches[1];$previous=-1
    foreach($i in 1,2,6,7){
        $layer=if($i -in 2,7){'M'}else{'HUD'}
        $lines=if($layer -ceq 'M'){4}else{0}
        $crossed=if($i -gt 5){'true'}else{'false'}
        $count=if($i -gt 5){'[12]'}else{'2'}
        if ($r[$i] -cnotmatch "^\[ATLAS\] REED_MARK_SEEN layer=$layer crossed=$crossed red=$count bay=$count tick=(\d+) lines=$lines$" -or
            [long]$Matches[1] -le $previous){throw "Missing current gate observation $layer $crossed"}
        $previous=[long]$Matches[1]
    }
    $previous=$start
    foreach($i in 3,4,8,9){
        $layer=if($i -in 4,9){'M'}else{'HUD'}
        $posted=if($i -lt 5){'true'}else{'false'}
        if ($r[$i] -cnotmatch "^\[ATLAS\] REED_MARK_CLEAR layer=$layer metres=(\d+) stationed=$posted tick=(\d+)$" -or
            [long]$Matches[2] -le $previous -or
            ($i -lt 5 -and ([int]$Matches[1] -notin 65..89 -or [long]$Matches[2] -ge ($start+3000))) -or
            ($i -gt 5 -and ([int]$Matches[1] -le 110 -or [long]$Matches[2] -le $hit))){
            throw "Gate visibility was not checked beyond range on $layer"
        }
        $previous=[long]$Matches[2]
    }
    if ($r[10] -cnotmatch "^\[ATLAS\] REGIONAL_REED_MARK_OK batch=$batch walked=(\d+(?:\.\d+)?) maps=4 hud=4 drags=\d+ civilian=true silver=6 hp=20 natural=true$" -or
        [double]$Matches[1] -le 680 -or [double]$Matches[1] -ge 755){
        throw 'Incomplete civilian walk or stale intelligence from the arch'
    }
}

function Assert-SurveyBattleMark {
    param([string[]]$Section,[string[]]$Order)
    $frames=foreach($name in 'road','flags','paper','steel','clash','away','ink'){"regional_battle_mark_$name"}
    $r=@($Section -cmatch '^\[ATLAS\] (MARK_(PAPER|ENCOUNTER|READY|SEEN|HIT|AWAY)|REGIONAL_BATTLE_MARK_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $r.Count -ne 11 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:sandford ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_battle_mark .* mode=SURVIVAL ').Count -ne 1 -or
        $r[0] -cnotmatch '^\[ATLAS\] MARK_PAPER visit=OUT pin=(-?\d+) known=false intel=false icon=false$'){
        throw 'Missing a fresh, unreported approach to the ford'
    }
    $pin=$Matches[1]
    if ($r[1] -cnotmatch '^\[ATLAS\] MARK_ENCOUNTER batch=([a-f0-9-]{36}) opened=(\d+)$'){
        throw 'Missing observed battle'
    }
    $batch=$Matches[1];$opened=[long]$Matches[2]
    if ($r[2] -cnotmatch '^\[ATLAS\] MARK_READY bodies=24 tick=(\d+)$' -or
        [long]$Matches[1] -le $opened -or [long]$Matches[1] -ge ($opened+1400) -or
        $r[5] -cnotmatch '^\[ATLAS\] MARK_HIT sides=2 tick=(\d+)$' -or
        [long]$Matches[1] -lt ($opened+1400) -or [long]$Matches[1] -gt ($opened+2900)){
        throw 'Both formations and a genuine clash must precede the chart frames'
    }
    $previous=-1
    foreach ($i in 3,4,6,7){
        $large=$i -in 4,7
        $layer=if($large){'M'}else{'HUD'}
        $lines=if($large){4}else{0}
        $crossed=if($i -lt 5){'false'}else{'true'}
        if ($r[$i] -cnotmatch "^\[ATLAS\] MARK_SEEN layer=$layer crossed=$crossed left=([1-9]|1[0-2]) right=([1-9]|1[0-2]) tick=(\d+) day=[1-9]\d* time=([01]\d|2[0-3]):[0-5]\d lines=$lines$" -or
            [long]$Matches[3] -le $previous){throw "Missing live chart reading $layer $crossed"}
        $previous=[long]$Matches[3]
    }
    if ($r[8] -cne "[ATLAS] MARK_AWAY clear=true entities=false pin=$pin" -or
        $r[9] -cne "[ATLAS] MARK_PAPER visit=BACK pin=$pin known=true intel=false icon=false" -or
        $r[10] -cnotmatch "^\[ATLAS\] REGIONAL_BATTLE_MARK_OK batch=$batch pin=$pin drags=(\d+) walked=(\d+(?:\.\d+)?) maps=2 hud=2 sight=true intel=false silver=6 hp=20 natural=true$" -or
        [int]$Matches[1] -lt 2 -or [double]$Matches[2] -le 200 -or [double]$Matches[2] -ge 237){
        throw 'Battle marker did not expire cleanly on the same civilian round trip'
    }
}

function Assert-SurveySandField {
    param([string[]]$Section,[string[]]$Order)
    $frames='regional_sand_ranks,regional_sand_wheat,regional_sand_copper,regional_sand_volley,regional_sand_clash,regional_sand_retire,regional_sand_return'
    $r=@($Section -cmatch '^\[ATLAS\] (SAND_(OPEN|FLAG|START|HIT|END|LEAVE|DISK|LOGIN)|REGIONAL_SAND_FIELD_OK) ')
    if (($Order -join ',') -cne $frames -or $r.Count -lt 14 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:sandford ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_sand_field .* mode=SURVIVAL ').Count -ne 1 -or
        $r[0] -cnotmatch '^\[ATLAS\] SAND_OPEN batch=([a-f0-9-]{36}) at=(\d+) units=24 groups=4 bows=8$') {throw 'Missing Sandford assembly'}
    $batch=$Matches[1]
    $battle=[long]$Matches[2]+1400
    $flags='1 side=1 shift=false stance=0','2 side=1 shift=true stance=1','3 side=1 shift=false stance=1','4 side=1 shift=true stance=-1','5 side=2 shift=false stance=-1'
    for($n=1;$n -le 5;$n++){
        if($r[$n] -cne ("[ATLAS] SAND_FLAG n="+$flags[$n-1])){throw 'Sandford flag did not confirm or withdraw'}
    }
    if($r[6] -cne "[ATLAS] SAND_START batch=$batch at=$battle formed=24 neutral=true"){throw 'Shortened assembly or player still enlisted'}
    $clock=$battle
    $sides=0
    $blows=$r.Count-12
    for($n=1;$n -le $blows;$n++){
        if($r[$n+6] -cnotmatch "^\[ATLAS\] SAND_HIT batch=$batch n=$n at=(\d+) from=(\d+) to=(\d+) loss=([\d.E+-]+) hp=([\d.E+-]+)$" -or
            [long]$Matches[1] -lt $clock -or [int]$Matches[2] -ge 24 -or [int]$Matches[3] -ge 24 -or
            [double]$Matches[4] -le 0 -or [double]$Matches[5] -lt 0 -or
            (([int]$Matches[2]%6 -lt 3) -eq ([int]$Matches[3]%6 -lt 3))) {throw 'Invalid or friendly strike at Sandford'}
        $clock=[long]$Matches[1]
        if([int]$Matches[2]%6 -lt 3){$sides=$sides -bor 1}else{$sides=$sides -bor 2}
    }
    if($sides -ne 3 -or $r[-5] -cnotmatch "^\[ATLAS\] SAND_END batch=$batch ticks=(\d+) owner=([12]) wheat=(\d+) copper=(\d+) blows=$blows shots=(\d+) deaths=(\d+)$" -or
        [int]$Matches[1] -gt 1500 -or $clock -gt $battle+[int]$Matches[1] -or [int]$Matches[5] -lt 2 -or
        [int]$Matches[6] -lt 1 -or [int]$Matches[3] -gt 12 -or [int]$Matches[4] -gt 12 -or
        [int]$Matches[3]+[int]$Matches[4]+[int]$Matches[6] -ne 24) {throw 'Unaccounted soldiers or shots'}
    $owner=[int]$Matches[2]
    $result="batch=$batch owner=$owner wheat=$($Matches[3]) copper=$($Matches[4])"
    if($r[-4] -cnotmatch '^\[ATLAS\] SAND_LEAVE moved=([1-9]\d*) ticks=(\d+)$' -or [int]$Matches[2] -lt 120 -or
        $r[-3] -cnotmatch "^\[ATLAS\] SAND_DISK world=(AtlasQA-[a-f0-9-]{36}) $result$" -or
        $r[-2] -cnotmatch "^\[ATLAS\] SAND_LOGIN world=$($Matches[1]) silver=6 feet=" -or
        $r[-1] -cnotmatch "^\[ATLAS\] REGIONAL_SAND_FIELD_OK $result fare123=$($owner+1) fare135=$(5-$owner) neutral=true silver=6 hp=20 saved=true natural=true walked=([\d.]+)$" -or
        [double]$Matches[1] -le 103) {throw 'Sandford withdrawal, reload or one-way fare mismatch'}
}

function Assert-SurveyRange {
    param([string[]]$Section,[string[]]$Order)
    $frames=foreach($name in 'window','wind','ridge','inspect','bow','short','near','middle','far','column','beam'){"regional_abbey_range_$name"}
    $rows=@($Section -cmatch '^\[ATLAS\] (ABBEY_(SPUR|SIGHT|RACK)|RANGE_(SHOT|DISK|LOGIN|VIEW)|REGIONAL_RANGE_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne 15 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:sandford ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_abbey_range .* mode=SURVIVAL ').Count -ne 1 -or
        $rows[0] -cnotmatch '^\[ATLAS\] ABBEY_SPUR marker=ruin feet=' -or
        $rows[1] -cnotmatch '^\[ATLAS\] ABBEY_SIGHT vane=1 hint=true feet=' -or
        $rows[2] -cnotmatch '^\[ATLAS\] ABBEY_SIGHT vane=2 feet=' -or
        $rows[3] -cne '[ATLAS] ABBEY_RACK n=1 shift=true reply=take claimed=false' -or
        $rows[4] -cne '[ATLAS] ABBEY_RACK n=2 shift=false reply=inspect claimed=false' -or
        $rows[5] -cne '[ATLAS] ABBEY_RACK n=3 shift=true reply=found claimed=true'){
        throw 'Missing approach to the range or unassisted bow claim'
    }
    $targets='short','near','middle','far'
    $answers='short','hit','hit','learned'
    $least=4,8,16,28
    $most=6,12,20,34
    $fired=0
    for($i=0;$i -lt 4;$i++){
        if($rows[$i+6] -cnotmatch "^\[ATLAS\] RANGE_SHOT target=$($targets[$i]) shot=(\d+) metres=(\d+) reply=$($answers[$i]) hits=$i arrows=(\d+)$" -or
                [int]$Matches[1] -le $fired -or [int]$Matches[2] -lt $least[$i] -or [int]$Matches[2] -gt $most[$i] -or
                ([int]$Matches[3]+[int]$Matches[1]) -ne 12){throw "Invalid shot at stage $i"}
        $fired=[int]$Matches[1]
    }
    $left=12-$fired
    if($left -lt 1 -or @($Section -cmatch '^\[ATLAS\] RANGE_MISS ').Count -ne ($fired-4) -or
            $rows[10] -cnotmatch "^\[ATLAS\] RANGE_DISK world=(AtlasQA-[a-f0-9-]{36}) owner=([a-f0-9-]{36}) hits=3 arrows=$left$"){
        throw 'Missing persisted range mastery or incorrect quiver'
    }
    $world=$Matches[1]
    $owner=$Matches[2]
    if($rows[11] -cnotmatch "^\[ATLAS\] RANGE_LOGIN world=$world silver=6 feet=" -or
            $rows[12] -cnotmatch '^\[ATLAS\] RANGE_VIEW surface=column metres=2[5-7] rise=2 hud=true$' -or
            $rows[13] -cnotmatch '^\[ATLAS\] RANGE_VIEW surface=beam metres=3[0-2] rise=3 hud=true$' -or
            $rows[14] -cne "[ATLAS] REGIONAL_RANGE_OK owner=$owner shots=$fired hits=3 arrows=$left left=$(64-$fired) silver=6 reload=true neutral=true views=2"){
        throw 'Range view, unchanged inventory or owner missing on rejoin'
    }
}
function Assert-SurveyStalk {
    param([string[]]$Section,[string[]]$Order,[ValidateSet('regional_abbey_stalk','regional_abbey_fleece','regional_sand_wagon','regional_sand_supply')][string]$Journey='regional_abbey_stalk')
    $frames=foreach($name in 'window','wind','ridge','inspect','bow','sign','flock','rush','trail','quiet','draw','wool','spared'){"regional_abbey_stalk_$name"}
    $rows=@($Section -cmatch '^\[ATLAS\] (ABBEY_(SPUR|SIGHT|RACK|LOGIN)|STALK_(FLOCK|ALERT|RUN|TRACK|QUIET|KILL|LOOT|DISK)|REGIONAL_STALK_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne 16 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:sandford ').Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Journey .* mode=SURVIVAL ").Count -ne 1 -or
        $rows[0] -cnotmatch '^\[ATLAS\] ABBEY_SPUR marker=ruin feet=' -or
        $rows[1] -cnotmatch '^\[ATLAS\] ABBEY_SIGHT vane=1 hint=true feet=' -or
        $rows[2] -cnotmatch '^\[ATLAS\] ABBEY_SIGHT vane=2 feet=' -or
        $rows[3] -cne '[ATLAS] ABBEY_RACK n=1 shift=true reply=take claimed=false' -or
        $rows[4] -cne '[ATLAS] ABBEY_RACK n=2 shift=false reply=inspect claimed=false' -or
        $rows[5] -cne '[ATLAS] ABBEY_RACK n=3 shift=true reply=found claimed=true' -or
        $rows[6] -cnotmatch ' STALK_FLOCK first=([a-f0-9-]{36}) second=([a-f0-9-]{36}) '){
        throw 'Missing Sandford approach, real kit or wild pair'
    }
    $a=$Matches[1];$b=$Matches[2]
    if ($a -ceq $b -or $rows[7] -cnotmatch " STALK_ALERT sprint=true animal=($a|$b) "){
        throw 'Missing flight trigger'
    }
    $hunted=$Matches[1];$spared=if ($hunted -ceq $a) {$b} else {$a}
    if ($rows[8] -cnotmatch ' STALK_RUN alive=true end=' -or
        $rows[9] -cnotmatch ' STALK_TRACK fresh=true feet=' -or
        $rows[10] -cnotmatch ' STALK_QUIET crouch=true seen=true distance=' -or
        $rows[11] -cnotmatch " STALK_KILL arrow=true shots=([1-8]) animal=$hunted at="){
        throw 'Missing natural sprint, hoofprints, approach or arrow damage'
    }
    $shots=[int]$Matches[1]
    if ($rows[12] -cnotmatch ' STALK_LOOT wool=1 meat=([12]) silver=6 feet='){throw 'Missing wool or mutton'}
    $meat=$Matches[1]
    if ($rows[13] -cnotmatch " STALK_DISK world=(AtlasQA-[a-f0-9-]{36}) owner=[a-f0-9-]{36} wool=1 meat=$meat arrows=(\d+)$"){
        throw 'Missing on-disk hunting receipt'
    }
    $world=$Matches[1];$arrows=[int]$Matches[2]
    if ($arrows -lt (12-$shots) -or $arrows -gt 11 -or
        $rows[14] -cnotmatch " ABBEY_LOGIN world=$world silver=6 feet=" -or
        $rows[15] -cnotmatch " REGIONAL_STALK_OK hunted=$hunted spared=$spared shots=$shots arrows=$arrows wool=1 meat=$meat silver=6 reload=true practice=0 neutral=true fixture=false walked="){
        throw 'Changed survivor, ammunition or goods after rejoining'
    }
}
function Assert-SurveyFleece {
    param([string[]]$Section,[string[]]$Order)
    if ($Order.Count -ne 21) {throw 'Missing hunting or trading frames'}
    Assert-SurveyStalk $Section ($Order[0..12]) 'regional_abbey_fleece'
    $frames=foreach($name in 'shed','offer','sold','done','arrows','bought','reload','closed'){"regional_abbey_fleece_$name"}
    $rows=@($Section -cmatch '^\[ATLAS\] (STALK_DISK|REGIONAL_STALK_OK|FLEECE_(SHED|TRADE|DISK)|SAND_LOGIN|REGIONAL_FLEECE_OK) ')
    if (($Order[13..20] -join ',') -cne ($frames -join ',') -or $rows.Count -ne 13 -or
        $rows[1] -cnotmatch ' REGIONAL_STALK_OK ' -or
        $rows[0] -cnotmatch ' STALK_DISK world=(AtlasQA-[a-f0-9-]{36}) owner=([a-f0-9-]{36}) wool=1 meat=([12]) arrows=(\d+)$'){
        throw 'Missing earlier hunt, sale or logout'
    }
    $world=$Matches[1];$owner=$Matches[2];$meat=$Matches[3];$before=[int]$Matches[4]
    if ($rows[2] -cnotmatch ' FLEECE_SHED batch=([a-f0-9-]{36}) truce=true silver=6 wool=1 arrows=(\d+) feet='){
        throw 'Missing wool at the open counter'
    }
    $batch=$Matches[1];$arrows=[int]$Matches[2];$after=$arrows+12
    if ($arrows -lt $before -or $arrows -gt 11 -or
        $rows[9] -cne "[ATLAS] FLEECE_DISK world=$world owner=$owner batch=$batch silver=7 wool=0 meat=$meat arrows=$after" -or
        $rows[10] -cnotmatch " SAND_LOGIN world=$world silver=7 feet=" -or
        $rows[12] -cnotmatch " REGIONAL_FLEECE_OK batch=$batch silver=7 wool=0 arrows=$after meat=$meat reloads=2 neutral=true fixture=false nodes=15 planned=([\d.]+) walked=([\d.]+)$" -or
        [double]$Matches[2] -lt ([double]$Matches[1]-12) -or [double]$Matches[2] -le 310 -or [double]$Matches[2] -ge 510){
        throw 'Wrong wool, arrows, purse or session at the second reload'
    }
    $steps=@(
        "shift=false reply=cloth.offer silver=6 wool=1 arrows=$arrows"
        "shift=true reply=cloth.sold silver=8 wool=0 arrows=$arrows"
        "shift=false reply=cloth.done silver=8 wool=0 arrows=$arrows"
        "shift=true reply=cloth.done silver=8 wool=0 arrows=$arrows"
        "shift=false reply=cloth.arrows silver=8 wool=0 arrows=$arrows"
        "shift=true reply=bought silver=7 wool=0 arrows=$after"
        "shift=false reply=cloth.done silver=7 wool=0 arrows=$after"
    )
    foreach($n in 1..7){
        $index=if($n -eq 7){11}else{$n+2}
        if ($rows[$index] -cne "[ATLAS] FLEECE_TRADE n=$n $($steps[$n-1]) batch=$batch"){
            throw "Wrong counter response or payout at interaction $n"
        }
    }
}
function Assert-SurveySandWagon {
    param([string[]]$Section,[string[]]$Order,[ValidateSet('regional_sand_wagon','regional_sand_supply')][string]$Journey='regional_sand_wagon')
    if ($Order.Count -ne 21) {throw 'Missing Sandford wool journey frames'}
    Assert-SurveyStalk $Section ($Order[0..12]) $Journey
    $frames='regional_abbey_fleece_shed','regional_abbey_fleece_offer'
    $frames+=foreach($name in 'board','ride','arrive','buyer','paid','closed'){"regional_sand_wagon_$name"}
    $rows=@($Section -cmatch '^\[ATLAS\] (STALK_DISK|REGIONAL_STALK_OK|FLEECE_(SHED|TRADE)|WAGON_(CHOICE|TICKET|DISTANCE|RIDE_OK|HANDOVER|DISK)|SAND_LOGIN|REGIONAL_SAND_WAGON_OK) ')
    if (($Order[13..20] -join ',') -cne ($frames -join ',') -or $rows.Count -ne 12 -or
        $rows[1] -cnotmatch ' REGIONAL_STALK_OK ' -or
        $rows[0] -cnotmatch ' STALK_DISK world=(AtlasQA-[a-f0-9-]{36}) owner=([a-f0-9-]{36}) wool=1 meat=([12]) arrows=(\d+)$'){
        throw 'Missing first hunt or camp offer'
    }
    $world=$Matches[1];$owner=$Matches[2];$meat=$Matches[3];$before=[int]$Matches[4]
    if ($rows[2] -cnotmatch ' FLEECE_SHED batch=([a-f0-9-]{36}) truce=true silver=6 wool=1 arrows=(\d+) feet='){
        throw 'No camp buyer in this truce'
    }
    $batch=$Matches[1];$arrows=[int]$Matches[2]
    if ($arrows -lt $before -or $arrows -gt 11 -or
        $rows[3] -cne "[ATLAS] FLEECE_TRADE n=1 shift=false reply=cloth.offer silver=6 wool=1 arrows=$arrows batch=$batch" -or
        $rows[4] -cnotmatch " WAGON_CHOICE batch=$batch winner=([012]) to=(123|135) fare=([34]) price=([678]) camp=2 seconds=([1-9]\d*) silver=6 wool=1$"){
        throw 'Camp took the wool or failed to name a buyer'
    }
    $winner=[int]$Matches[1];$to=[int]$Matches[2];$fare=[int]$Matches[3];$price=[int]$Matches[4];$seconds=[int]$Matches[5]
    if ($to -eq 135) {$metres=2641;$back='false'} else {$metres=2370;$back='true'}
    $after=6-$fare;$balance=$after+$price
    $ticket="from=134 to=$to fare=$fare"
    $paid="$ticket silver=$after metres=$metres"
    if (($winner -eq 1) -ne ($to -eq 135) -or ($to -eq 135) -ne ($fare -eq 4) -or $seconds -gt 2400 -or
        $balance -ne (10-[int]($winner -eq 0)) -or
        $rows[5] -cne "[ATLAS] WAGON_TICKET $ticket silver=6 metres=$metres" -or
        $rows[6] -cnotmatch " WAGON_DISTANCE $paid ticks=(\d+) peak=" -or [int]$Matches[1] -lt (2*$metres-1) -or
        $rows[7] -cne "[ATLAS] WAGON_RIDE_OK $paid active=false return=$back ghost=false fixture=false ticks=$($Matches[1])"){
        throw 'Wrong branch, price or passenger travel'
    }
    if ($rows[8] -cne "[ATLAS] WAGON_HANDOVER to=$to received=$price silver=$balance wool=0" -or
        $rows[9] -cne "[ATLAS] WAGON_DISK world=$world owner=$owner batch=$batch silver=$balance wool=0 meat=$meat arrows=$arrows" -or
        $rows[10] -cnotmatch " SAND_LOGIN world=$world silver=$balance feet=" -or
        $rows[11] -cnotmatch " REGIONAL_SAND_WAGON_OK batch=$batch winner=$winner to=$to silver=$balance wool=0 camp=false post=false reloads=2 neutral=true fixture=false walked=([\d.]+)$" -or
        [double]$Matches[1] -le 100 -or [double]$Matches[1] -ge 385){
        throw 'Missing delivery, lost earnings or order still open on second login'
    }
}
function Assert-SurveySandSupply {
    param([string[]]$Section,[string[]]$Order)
    if ($Order.Count -ne 24 -or ($Order[21..23] -join ',') -cne
        'regional_sand_supply_muster,regional_sand_supply_used,regional_sand_supply_result') {
        throw 'Missing the three military answers after wool delivery'
    }
    Assert-SurveySandWagon $Section ($Order[0..20]) 'regional_sand_supply'
    $prior=@($Section -cmatch '^\[ATLAS\] (WAGON_DISK|REGIONAL_SAND_WAGON_OK) ')
    if ($prior.Count -ne 2 -or $prior[0] -cnotmatch ' WAGON_DISK world=(AtlasQA-[a-f0-9-]{36}) owner=[a-f0-9-]{36} batch=([a-f0-9-]{36}) silver=(9|10) ') {
        throw 'Missing reloaded seller'
    }
    $world=$Matches[1];$source=$Matches[2];$cash=$Matches[3]
    if ($prior[1] -cnotmatch " REGIONAL_SAND_WAGON_OK batch=$source winner=[012] to=(123|135) silver=$cash ") {
        throw 'Delivery belongs to another sale'
    }
    $post=$Matches[1]
    if ($post -ceq '123') {$side=1;$slot=0} else {$side=2;$slot=3}
    $rows=@($Section -cmatch '^\[ATLAS\] (REGIONAL_SAND_WAGON_OK|SUPPLY_[A-Z_]+|REGIONAL_SAND_SUPPLY_OK) ')
    if ($rows.Count -ne 9 -or $rows[0] -cne $prior[1] -or
        $rows[1] -cnotmatch " SUPPLY_DEPOT world=$world source=$source to=$post side=$side silver=$cash tip=true tooltip=true receipt=true before=(\d+) at=(\d+) first=(\d+)$") {
        throw 'Fixture before the actual sale, other buyer, or no supply preview'
    }
    $before=[long]$Matches[1];$at=[long]$Matches[2];$first=[long]$Matches[3];$skip=$at-$before;$war=$first+1400
    if ($skip -le 0 -or $skip -ge 48000 -or $first-$at -ne 160 -or
        $rows[2] -cnotmatch " SUPPLY_FORM source=$source batch=([a-f0-9-]{36}) tick=$first men=12/12 west=3$") {
        throw 'Missing fresh muster or invalid truce clock'
    }
    $batch=$Matches[1]
    if ($batch -ceq $source -or $rows[3] -cnotmatch " SUPPLY_REPORT n=1 key=muster benefit=waiting tick=(\d+) west=3 south=4 silver=$cash$" -or
        [long]$Matches[1] -lt $first -or [long]$Matches[1] -ge $war -or
        $rows[4] -cnotmatch " SUPPLY_HIT batch=$batch tick=$($war+100) slot=$slot before=20\.0 raw=(\d+\.?\d*) after=(\d+\.?\d*) pad=(\d+\.?\d*)$") {
        throw 'Supply did not reach the proper file in the next battle'
    }
    $raw=[double]$Matches[1];$after=[double]$Matches[2];$pad=[double]$Matches[3]
    if ($raw -le 0 -or $raw -gt 16 -or $after -ge 20 -or $after-$raw -ne $pad -or
        $pad -ne [Math]::Min(4.0,(20-$raw)*.5) -or
        $rows[5] -cnotmatch " SUPPLY_REPORT n=2 key=battle benefit=used tick=(\d+) west=3 south=4 silver=$cash$") {
        throw 'Unconfirmed or excessive reduction'
    }
    $during=[long]$Matches[1]
    if ($rows[6] -cnotmatch " SUPPLY_TRUCE batch=$batch tick=(\d+) winner=([012]) spent=1 men=(\d+)/(\d+)$") {
        throw 'No post-delivery truce'
    }
    $end=[long]$Matches[1];$winner=[int]$Matches[2];$wheat=[int]$Matches[3];$copper=[int]$Matches[4]
    $outcome=('draw','wheat','copper')[$winner]
    $west=3-[int]($winner -eq 1);$south=4-[int]($winner -eq 2)
    if ($during -lt $war+100 -or $during -ge $end -or $end -gt $war+1500 -or $wheat -ge 12 -or $copper -ge 12 -or
        $rows[7] -cnotmatch " SUPPLY_REPORT n=3 key=$outcome benefit=used tick=(\d+) west=$west south=$south silver=$cash$" -or
        [long]$Matches[1] -lt $end -or [long]$Matches[1] -ge $end+48000 -or
        $rows[8] -cne "[ATLAS] REGIONAL_SAND_SUPPLY_OK source=$source batch=$batch post=$post side=$side winner=$winner asks=3 silver=$cash spent=1 neutral=true bodies=0 reloads=2 truceSkip=$skip") {
        throw 'Wrong beneficiary, final fares, duplicate use or unintended earnings'
    }
}
function Assert-SurveyBelfry {
    param([string[]]$Section,[string[]]$Order)
    $frames=foreach($name in 'turn','priory','window','cold','climb','bell','skyline','echo','solid','axe','spent','again','home'){"regional_belfry_$name"}
    $rows=@($Section -cmatch '^\[ATLAS\] (BELFRY_(TURN|TAP|UP|DOWN|ECHO|DISK)|FREE_MARCH_LOGIN|REGIONAL_BELFRY_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne 13 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:main ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_belfry .* mode=SURVIVAL ').Count -ne 1 -or
        $rows[0] -cnotmatch '^\[ATLAS\] BELFRY_TURN feet=' -or
        $rows[1] -cne '[ATLAS] BELFRY_TAP n=1 key=silent x=-307 axes=0 bell=0' -or
        $rows[2] -cnotmatch '^\[ATLAS\] BELFRY_UP rungs=(\d+) feet=' -or [int]$Matches[1] -le 34 -or
        $rows[3] -cne '[ATLAS] BELFRY_TAP n=2 key=echo x=-318 axes=0 bell=1' -or
        $rows[4] -cnotmatch '^\[ATLAS\] BELFRY_DOWN rungs=(\d+) feet=' -or [int]$Matches[1] -le 45 -or
        $rows[5] -cnotmatch '^\[ATLAS\] BELFRY_ECHO x=(-307|-303) pulses=[1-9]\d* feet='){
        throw 'Belfry needs the marked turn, silent crypt, climb, bell, descent and a sound in the crypt'
    }
    $stone=$Matches[1]
    $other=if($stone -ceq '-307'){'-303'}else{'-307'}
    $echo=if($stone -ceq '-307'){'-1'}else{'1'}
    if ($rows[6] -cne "[ATLAS] BELFRY_TAP n=3 key=dull x=$other axes=0 bell=1" -or
        $rows[7] -cne "[ATLAS] BELFRY_TAP n=4 key=open x=$stone axes=1 bell=1" -or
        $rows[8] -cne "[ATLAS] BELFRY_TAP n=5 key=empty x=$stone axes=1 bell=1" -or
        $rows[9] -cnotmatch "^\[ATLAS\] BELFRY_DISK world=(AtlasQA-[a-f0-9-]{36}) owner=([a-f0-9-]{36}) echo=$echo axe=1$"){
        throw 'Belfry answer differs from the acoustic cue or saved handover'
    }
    $world=$Matches[1];$owner=$Matches[2]
    if ($rows[10] -cnotmatch "^\[ATLAS\] FREE_MARCH_LOGIN world=$world silver=6 feet=" -or
        $rows[11] -cne "[ATLAS] BELFRY_TAP n=6 key=empty x=$stone axes=1 bell=1" -or
        $rows[12] -cnotmatch "^\[ATLAS\] REGIONAL_BELFRY_OK world=$world owner=$owner side=$stone walked=(\d+(?:\.\d+)?) up=(\d+) down=(\d+) bell=1 clicks=6 axe=1 unbreaking=1 silver=6 reload=true$" -or
        [double]$Matches[1] -le 440 -or [double]$Matches[1] -ge 610 -or
        [int]$Matches[2] -le 34 -or [int]$Matches[3] -le 45){
        throw 'Missing real return walk, same owner or unique axe across login'
    }
}

function Assert-SurveyAbbey {
    param([string[]]$Section,[string[]]$Order)
    $frames=foreach($name in 'window','wind','ridge','inspect','bow','again','draw','shot'){"regional_abbey_bow_$name"}
    $rows=@($Section -cmatch '^\[ATLAS\] (ABBEY_(SPUR|SIGHT|RACK|DISK|LOGIN)|REGIONAL_ABBEY_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $rows.Count -ne 10 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:sandford ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_abbey_bow .* mode=SURVIVAL ').Count -ne 1 -or
        $rows[0] -cnotmatch '^\[ATLAS\] ABBEY_SPUR marker=ruin feet=' -or
        $rows[1] -cnotmatch '^\[ATLAS\] ABBEY_SIGHT vane=1 hint=true feet=' -or
        $rows[2] -cnotmatch '^\[ATLAS\] ABBEY_SIGHT vane=2 feet=' -or
        $rows[3] -cne '[ATLAS] ABBEY_RACK n=1 shift=true reply=take claimed=false' -or
        $rows[4] -cne '[ATLAS] ABBEY_RACK n=2 shift=false reply=inspect claimed=false' -or
        $rows[5] -cne '[ATLAS] ABBEY_RACK n=3 shift=true reply=found claimed=true' -or
        $rows[6] -cnotmatch '^\[ATLAS\] ABBEY_DISK world=(AtlasQA-[a-f0-9-]{36}) owner=([a-f0-9-]{36}) bow=1 arrows=12 left=64$'){
        throw 'Missing one-time abbey find, approach or disk receipt'
    }
    $world=$Matches[1]
    $owner=$Matches[2]
    if ($rows[7] -cnotmatch "^\[ATLAS\] ABBEY_LOGIN world=$world silver=6 feet=" -or
        $rows[8] -cne '[ATLAS] ABBEY_RACK n=4 shift=true reply=claimed claimed=true' -or
        $rows[9] -cnotmatch "^\[ATLAS\] REGIONAL_ABBEY_OK owner=$owner bow=1 arrows=11 left=63 silver=6 reload=true neutral=true walked=([\d.]+)$" -or
        [double]$Matches[1] -le 315 -or [double]$Matches[1] -ge 400){
        throw 'Changed owner, missed repeat refusal or no shot after rejoin'
    }
}
function Assert-SurveySandJoin {
    param([string[]]$Section,[string[]]$Order,[switch]$Paid,[switch]$Reserve,[switch]$Flank)
    $frames='regional_sand_join_offer,regional_sand_join_rank,regional_sand_join_flank,regional_sand_join_strike,regional_sand_join_result'
    $route='regional_sand_join'
    $gear='[ATLAS] SAND_JOIN_KIT qa=true iron_sword=1 remaining=30 slot=1 armour=0 other=0 silver=6'
    if($Paid){
        $route='regional_sand_hire'
        $frames='regional_sand_hire_forge,regional_sand_hire_sword,'+$frames.Replace('sand_join','sand_hire')+',regional_sand_hire_wage,regional_sand_hire_paid,regional_sand_hire_return'
        $gear='[ATLAS] HIRE_BUY silver=2 price=4 slot=0 wear=0'
        if($Flank){
            $route='regional_sand_flank'
            foreach($suffix in 'normal','offer','cancel','accept','return','hold','flag','sent','advance','screen','sweep','result'){
                $frames+=",regional_sand_flank_$suffix"
            }
        }elseif($Reserve){
            $route='regional_sand_reserve'
            foreach($suffix in 'normal','offer','cancel','accept','return','hold','sent','advance','result'){
                $frames+=",regional_sand_reserve_$suffix"
            }
        }
    }
    $r=@($Section -cmatch '^\[ATLAS\] (SAND_JOIN_(KIT|FLAG|RANK|FRIEND|HIT|RETREAT|END)|REGIONAL_SAND_(JOIN|HIRE)_OK|HIRE_BUY) ')
    if (($Order -join ',') -cne $frames -or $r.Count -lt 9 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:sandford ').Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$route .* mode=SURVIVAL ").Count -ne 1 -or
        $r[0] -cne $gear -or
        $r[1] -cnotmatch '^\[ATLAS\] SAND_JOIN_FLAG shift=false stance=0 batch=([a-f0-9-]{36})$') {throw 'Missing Sandford volunteer or undeclared test kit'}
    $batch=$Matches[1]
    if ($r[2] -cne "[ATLAS] SAND_JOIN_FLAG shift=true stance=1 batch=$batch" -or
        $r[3] -cnotmatch "^\[ATLAS\] SAND_JOIN_RANK batch=$batch side=1 friends=12 foes=12 at=(\d+)$") {throw 'Wrong flag or formation'}
    $clock=[long]$Matches[1]
    $friends=0
    $hits=0
    foreach($line in $r[4..($r.Count-4)]){
        if ($line -cmatch '^\[ATLAS\] SAND_JOIN_FRIEND slot=(\d+) hp=([\d.]+) hostile=false$' -and
            [int]$Matches[1] -lt 24 -and [int]$Matches[1]%6 -lt 3 -and [double]$Matches[2] -gt 0 -and !$hits){
            $friends++
        } elseif ($line -cmatch '^\[ATLAS\] SAND_JOIN_HIT at=(\d+) slot=(\d+) direct=(true|false) before=([\d.]+) loss=([\d.]+) hp=([\d.]+) confirmed=(\d+)$' -and
            $friends -and [long]$Matches[1] -ge $clock -and [int]$Matches[2] -lt 24 -and [int]$Matches[2]%6 -ge 3 -and
            [double]$Matches[5] -gt 0 -and [double]$Matches[4] -gt [double]$Matches[6] -and [int]$Matches[7] -eq $hits+[int]($Matches[3] -ceq 'true')){
            $clock=[long]$Matches[1]
            $hits=[int]$Matches[7]
        } else {throw "Sandford incorrect damage log $line"}
    }
    if (!$hits -or $r[-3] -cnotmatch '^\[ATLAS\] SAND_JOIN_RETREAT at=(\d+) feet=.+ hp=([\d.]+) alive=\d+/\d+$' -or
        [long]$Matches[1] -lt $clock -or [double]$Matches[2] -le 0 -or
        $r[-2] -cnotmatch "^\[ATLAS\] SAND_JOIN_END owner=([012]) wheat=(\d+) copper=(\d+) hits=$hits clashes=(\d+) received=\d+ low=([\d.]+)$" -or
        [int]$Matches[2] -gt 12 -or [int]$Matches[3] -gt 12 -or [int]$Matches[4] -lt 1 -or
        [double]$Matches[5] -le 0) {throw 'Volunteer did not retreat safely or battle incomplete'}
    $owner=[int]$Matches[1]
    $f123=3-[int]($owner -eq 1)
    $f135=4-[int]($owner -eq 2)
    if($Paid){
        $winner="wheat=$($Matches[2]) copper=$($Matches[3]) owner=$owner fare123=$f123 fare135=$f135"
        $money=@($Section -cmatch '^\[ATLAS\] (SAND_JOIN_KIT|HIRE_(FORGE|BUY|OFFER|PAID|REPEAT|DISK|LOGIN)) ')
        $fee=if($owner -eq 1){5}else{2}
        $silver=2+$fee
        if($money.Count -ne 7 -or $money[0] -cne '[ATLAS] HIRE_FORGE silver=6 price=4 sword=0' -or
            $money[1] -cne $gear -or
            $money[2] -cne "[ATLAS] HIRE_OFFER batch=$batch side=1 owner=$owner amount=$fee silver=2" -or
            $money[3] -cne "[ATLAS] HIRE_PAID batch=$batch amount=$fee silver=$silver" -or
            $money[4] -cne "[ATLAS] HIRE_REPEAT batch=$batch silver=$silver" -or
            $money[5] -cnotmatch "^\[ATLAS\] HIRE_DISK world=(AtlasQA-[a-f0-9-]{36}) batch=$batch silver=$silver wear=([1-9]\d*)$"){
            throw 'Sandford purchase, salary or receipt mismatch'
        }
        $wear=[int]$Matches[2]
        $save=$Matches[1]
        if ($wear -gt 250 -or $money[6] -cnotmatch "^\[ATLAS\] HIRE_LOGIN world=$save silver=$silver feet=" -or
            $r[-1] -cnotmatch "^\[ATLAS\] REGIONAL_SAND_HIRE_OK batch=$batch side=1 hits=$hits wear=$wear friendlyDamage=0 $winner silver=$silver wage=$fee civilian=true saved=true natural=true walked=([\d.]+)$" -or
            [double]$Matches[1] -le 150){throw 'Missing reloaded Sandford pay or survivor'}
        if($Reserve){
            if($owner -ne 1 -or $silver -ne 7){throw 'A paid Wheat victory is required to advise the same side'}
            Assert-SurveySandReserve $Section $save $batch $wear -Flank:$Flank
        }
        return
    }
    $end="wheat=$($Matches[2]) copper=$($Matches[3]) owner=$owner fare123=$f123 fare135=$f135 silver=6 civilian=true"
    if ($r[-1] -cnotmatch "^\[ATLAS\] REGIONAL_SAND_JOIN_OK batch=$batch side=1 hits=$hits wear=(\d+) friendlyDamage=0 $end hp=([\d.]+) low=([\d.]+) natural=true walked=([\d.]+)$" -or
        [int]$Matches[1] -lt 1 -or [int]$Matches[1] -gt 30 -or [double]$Matches[2] -le 0 -or
        [double]$Matches[3] -le 0 -or [double]$Matches[4] -le 150){throw 'Volunteer award, health or weapon wear incorrect'}
}

function Assert-SurveySandReserve {
    param([string[]]$Section,[string]$World,[string]$Original,[int]$Wear,[switch]$Flank)
    $r=@($Section -cmatch '^\[ATLAS\] (RESERVE_(CLOCK|OPEN|PLAN|DISK|LOGIN|RETURN|HELD|SIGNAL|WALK)|REGIONAL_SAND_RESERVE_OK) ')
    if($r.Count -ne 12 -or $r[0] -cnotmatch "^\[ATLAS\] RESERVE_CLOCK world=$World localQA=true batch=$Original closed=(\d+) at=(\d+) skipped=(\d+) opening=(\d+) silver=7$" -or
        [long]$Matches[1] -gt [long]$Matches[2] -or [long]$Matches[3] -lt 1 -or
        [long]$Matches[1]+48000 -ne [long]$Matches[4] -or [long]$Matches[2]+[long]$Matches[3]+1 -ne [long]$Matches[4]){
        throw 'Second fight requires one disclosed truce-only skip'
    }
    $opening=[long]$Matches[4]
    $war=$opening+1400
    if($r[1] -cnotmatch "^\[ATLAS\] RESERVE_OPEN batch=([a-f0-9-]{36}) original=$Original at=$opening soldiers=24 normal=true$" -or
        $Matches[1] -ceq $Original){throw 'Missing fresh normal formation'}
    $batch=$Matches[1]
    $previous=$opening
    for($i=1;$i -le 3;$i++){
        if($r[$i+1] -cnotmatch "^\[ATLAS\] RESERVE_PLAN batch=$batch change=$i reserve=$($i%2) at=(\d+)$" -or
            [long]$Matches[1] -le $previous -or [long]$Matches[1] -ge $war){throw 'Invalid reserve confirmation sequence'}
        $previous=[long]$Matches[1]
    }
    if($r[5] -cne "[ATLAS] RESERVE_DISK world=$World batch=$batch silver=7 wear=$Wear" -or
        $r[6] -cnotmatch "^\[ATLAS\] RESERVE_LOGIN world=$World silver=7 feet=" -or
        $r[7] -cnotmatch "^\[ATLAS\] RESERVE_RETURN batch=$batch uuid=24 feet=24 side=1 remaining=([1-9]\d*)$" -or
        [long]$Matches[1] -gt $war-$previous){throw 'Muster, money, army or positions changed on return'}
    $distance='(\d+(?:\.\d+)?(?:E[+-]?\d+)?)'
    if($r[8] -cnotmatch "^\[ATLAS\] RESERVE_HELD batch=$batch war=$war elapsed=(\d+) slots=1,7 max=$distance east13=$distance east19=$distance$" -or
        [long]$Matches[1] -lt 125 -or [double]$Matches[2] -ge 2 -or
        [double]$Matches[3] -le 4 -or [double]$Matches[4] -le 4){throw 'Missing simultaneous west/east movement comparison'}
    $held=[long]$Matches[1]
    if($r[9] -cnotmatch "^\[ATLAS\] RESERVE_SIGNAL batch=$batch at=(\d+) elapsed=(\d+) side=1$" -or
        [long]$Matches[1] -ne $war+[long]$Matches[2] -or [long]$Matches[2] -lt 150 -or
        [long]$Matches[2] -lt $held -or [long]$Matches[2] -ge 400){throw 'Missing early local signal'}
    $signal=[long]$Matches[1]
    if($r[10] -cnotmatch "^\[ATLAS\] RESERVE_WALK batch=$batch ticks=([1-9]\d*) west1=$distance west7=$distance strides=(\d+),(\d+) maxStep=$distance sameBodies=true$" -or
        [long]$Matches[1] -gt 140 -or [double]$Matches[2] -le 3 -or [double]$Matches[3] -le 3 -or
        [int]$Matches[4] -lt 8 -or [int]$Matches[5] -lt 8 -or [double]$Matches[6] -ge 1.6 -or
        $r[11] -cnotmatch "^\[ATLAS\] REGIONAL_SAND_RESERVE_OK batch=$batch original=$Original owner=[012] damage=[1-9]\d* changes=3 saved=true manual=1 freshWages=0 civilian=true silver=7 wear=$Wear$"){
        throw 'Invalid relief movement, casualties, rank or extra pay'
    }
    $events=@($Section -cmatch '^\[ATLAS\] (FLANK_(ARC|REPLY|ROUTE)|REGIONAL_SAND_FLANK_OK) ')
    if(!$Flank){
        if($events.Count){throw 'A normal reserve release must not order a flank'}
        return
    }
    $reply=@($events -cmatch '^\[ATLAS\] FLANK_REPLY ')
    $arc=@($events -cmatch '^\[ATLAS\] FLANK_ARC ')
    if($events.Count -ne 4 -or $reply.Count -ne 1 -or $arc.Count -ne 1 -or
        $reply[0] -cnotmatch "^\[ATLAS\] FLANK_REPLY batch=$batch at=(\d+) after=(\d+) guard=(-?\d+) v3=true$" -or
        [long]$Matches[1] -ne $signal+[long]$Matches[2] -or [int]$Matches[2] -lt 22 -or [int]$Matches[2] -ge 420){
        throw 'No unique enemy decision inside the actual detour'
    }
    $guard=[int]$Matches[3];$decided=[int]$Matches[2]
    if(($guard -ne -1 -and ($guard -lt 0 -or $guard -ge 24 -or $guard%6 -lt 3)) -or
        $arc[0] -cnotmatch "^\[ATLAS\] FLANK_ARC batch=$batch after=(\d+) left=$distance right=$distance$" -or
        [double]$Matches[2] -le 4 -or [double]$Matches[3] -le 4){throw 'No west turn by both living footmen'}
    $turn=[int]$Matches[1]
    if($events[2] -cnotmatch "^\[ATLAS\] FLANK_ROUTE batch=$batch after=(\d+) depth=(-?[\d.E+-]+) guard=$guard guardWalk=$distance gap=$distance$" -or
        [int]$Matches[1] -lt $turn -or [int]$Matches[1] -lt $decided -or [int]$Matches[1] -ge 420 -or
        [double]$Matches[2] -lt -3 -or ($guard -eq -1 -and [double]$Matches[2] -lt 6) -or
        ($guard -ge 0 -and [double]$Matches[4] -ge 4 -and ([double]$Matches[3] -le 1.5 -or [double]$Matches[4] -ge 17)) -or
        $events[3] -cne "[ATLAS] REGIONAL_SAND_FLANK_OK batch=$batch hem=11743,73,8205 guard=$guard preview=1 order=1 answer=1 cleared=true"){
        throw 'No real screen or raid behind the line, repeat signal or unexpired orders'
    }
}

function Assert-SurveyField {
    param([string[]]$Section,[string[]]$Order)
    $frames='regional_front_flag,regional_field_watch,regional_field_enter,regional_field_ranks,regional_field_clash,regional_field_retire,regional_field_return,regional_field_post'
    $opens=@($Section -cmatch '^\[ATLAS\] FIELD_OPEN ')
    $clocks=@($Section -cmatch '^\[ATLAS\] FIELD_CLOCK ')
    if (($Order -join ',') -cne $frames -or $opens.Count -ne 4 -or $clocks.Count -ne 4 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_front_field .* mode=SURVIVAL ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] FRONT_TURN banner=').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] FRONT_(BLOW|CHOICE|POST|SERVICE_OK) ').Count) {throw 'Incomplete field visit or unexpected intervention'}
    $seen=@()
    $world=''
    $opening=0L
    for ($i=0;$i -lt 4;$i++) {
        $wave=$i+1
        $files=if ($i -eq 3) {6} else {2}
        if ($opens[$i] -cnotmatch "^\[ATLAS\] FIELD_OPEN wave=$wave batch=([a-f0-9-]{36}) at=(\d+) next=$(3-$i) red=$files bay=$files foot=$(2*$files)$" -or
            $Matches[1] -cin $seen -or [long]$Matches[2] -lt $opening) {throw "Reused or wrong field roster $wave"}
        $batch=$Matches[1];$seen+=$batch;$seenAt=[long]$Matches[2]
        if ($clocks[$i] -cnotmatch "^\[ATLAS\] FIELD_CLOCK localQA=true world=(AtlasQA-[a-f0-9-]{36}) wave=$wave batch=$batch at=(\d+) skipped=(\d+) until=(\d+)$") {
            throw 'Missing explicit isolated field clock'
        }
        if (!$i) {$world=$Matches[1]}
        $at=[long]$Matches[2];$skip=[long]$Matches[3];$until=[long]$Matches[4]
        if ($Matches[1] -cne $world -or $at -lt $seenAt -or $until -ne $at+$skip -or
            ($i -lt 3 -and ($skip -lt 49100 -or $skip -ge 52100 -or ($i -ne 0 -and $until+1 -ne $opening+52100))) -or
            ($i -eq 3 -and ($until -ne $opening+2900 -or $at -lt $opening+120))) {throw 'Field clock skipped live action'}
        if ($i -lt 3) {$opening=$until+1}
    }
    $war=$opening+3000
    $events=@($Section -cmatch '^\[ATLAS\] (FIELD_(START|HIT|END|LEAVE|DISK|LOGIN|POST)|REGIONAL_FIELD_OK) ')
    $hits=$events.Count-7
    if ($hits -lt 2 -or $events[0] -cne "[ATLAS] FIELD_START batch=$batch at=$war formed=3 red=6 bay=6 neutral=true") {
        throw 'Missing twelve-person live formation'
    }
    $struck=0;$hurt=0;$at=$war
    $red=0,1,6,7,8,9
    $bay=3,5,10,11,12,13
    $slots=$red+$bay
    for ($i=1;$i -le $hits;$i++) {
        if ($events[$i] -cnotmatch "^\[ATLAS\] FIELD_HIT batch=$batch n=$i at=(\d+) from=(\d+) to=(\d+) loss=([\d.E+-]+) hp=([\d.E+-]+)$" -or
            [long]$Matches[1] -lt $at -or [double]$Matches[4] -le 0 -or [double]$Matches[5] -lt 0 -or [double]$Matches[5] -ge 20) {
            throw "Missing or inconsistent field damage $i"
        }
        $at=[long]$Matches[1];$a=[int]$Matches[2];$b=[int]$Matches[3]
        if ($a -notin $slots -or $b -notin $slots -or ($a -in $red) -eq ($b -in $red)) {throw 'Foreign unit or friendly fire'}
        if ($a -ge 6) {$struck=$struck -bor (1+[int]($a -in $bay))}
        if ($b -ge 6) {$hurt=$hurt -bor (1+[int]($b -in $bay))}
    }
    if ($struck -ne 3 -or $hurt -ne 3 -or
        $events[-6] -cnotmatch "^\[ATLAS\] FIELD_END batch=$batch ticks=(\d+) owner=([12]) red=([0-6]) bay=([0-6]) blows=$hits struck=3 hurt=3$" -or
        [long]$Matches[1] -gt 1100 -or [long]$Matches[1] -lt $at-$war) {throw 'Unverified field duration or reserves'}
    $owner=$Matches[2];$result="owner=$owner red=$($Matches[3]) bay=$($Matches[4])"
    if ($events[-5] -cnotmatch "^\[ATLAS\] FIELD_LEAVE wave=4 owner=$owner moved=([123]) ticks=(\d+)$" -or [int]$Matches[2] -lt 120) {
        throw 'No retreat on foot'
    }
    $leaving=$Matches[1]
    if ($events[-4] -cne "[ATLAS] FIELD_DISK world=$world batch=$batch $result rank=CIVILIAN" -or
        $events[-3] -cnotmatch "^\[ATLAS\] FIELD_LOGIN world=$world silver=6 feet=" -or
        $events[-2] -cnotmatch "^\[ATLAS\] FIELD_POST n=1 side=$owner at=" -or
        $events[-1] -cnotmatch "^\[ATLAS\] REGIONAL_FIELD_OK batch=$batch $result waves=4 ranks=12 joined=false neutral=true merit=0 notice=1 start=1 retreat=$leaving saved=true silver=6 hp=20 walked=([\d.]+)$" -or
        [double]$Matches[1] -le 31) {throw 'Field ownership, civilian status or casualties changed on reload'}
}
function Assert-SurveySpan {
    param([string[]]$Section,[string[]]$Order,[bool]$Back,[switch]$Canvas,[switch]$Relay,[switch]$Rally)
    if ($Back) {
        $direction='back';$up='true';$bay='false';$preset='southbay';$last=14159
        $landmarks='reeds','willow','fort';$marks=4621,6424,12873
        $anchors=112,4806,6609;$wakes=4381,6184,12633;$a=4;$b=2
        $frames='pier,cast,bunk1,wake1,login,reeds,bunk2,wake2,willow,bunk3,wake3,fort,approach,land,transfer,board'
    } else {
        $direction='out';$up='false';$bay='true';$preset='whiteport';$last=14258
        $landmarks='fort','willow','reeds';$marks=941,7389,9192
        $anchors=1126,7574,9377;$wakes=7149,8952,13898;$a=2;$b=4
        $frames='pier,cast,fort,bunk1,wake1,login,willow,bunk2,wake2,reeds,bunk3,wake3,approach,land,transfer,board'
    }
    $expected=@($frames.Split(',') | ForEach-Object {"regional_span_$($direction)_$_"})
    $view="regional_span_$direction";$purse=6
    if ($Canvas) {
        if ($Back) {throw 'A west-stand collection must travel to South Bay'}
        $view=if($Rally){'regional_rally_relay'}elseif($Relay){'regional_canvas_relay'}else{'regional_canvas_span'}
        $purse=3;$preset='main'
        $expected=@('regional_east_desk','regional_east_road','regional_east_reed','regional_east_change',
            'regional_east_alley','regional_east_ticket','regional_east_coast','regional_east_harbour',
            'regional_canvas_offer','regional_canvas_roll','regional_canvas_quay')+$expected
    }
    $r=@($Section -cmatch '^\[ATLAS\] (SPAN_(WALK_OK|PIER|DISK|REJOIN|BERTH|LAND)|REGIONAL_SPAN_OK) ')
    $sights=@($Section -cmatch '^\[ATLAS\] SPAN_SIGHT ')
    $keys=@($Section -cmatch '^\[ATLAS\] SPAN_KEY ')
    $holds=@($Section -cmatch '^\[ATLAS\] SPAN_HOLD ')
    $rests=@($Section -cmatch '^\[ATLAS\] SPAN_WAKE ')
    if (($Order -join ',') -cne ($expected -join ',') -or $r.Count -ne 8 -or
        $keys.Count -ne 10 -or $sights.Count -ne 3 -or $holds.Count -ne 3 -or $rests.Count -ne 3 -or
        @($Section -cmatch "^\[ATLAS\] PRESET confirmed=crownatlas:$preset ").Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$view .* mode=SURVIVAL ").Count -ne 1 -or
        $r[0] -cnotmatch "^\[ATLAS\] SPAN_WALK_OK bay=$up toSpan=true signs=$a metres=([\d.]+) feet=" -or
        [double]$Matches[1] -lt 70 -or $keys[0] -cne '[ATLAS] SPAN_KEY n=1 order=CAST tick=0' -or
        $r[1] -cnotmatch "^\[ATLAS\] SPAN_PIER ship=([a-f0-9-]{36}) local=([a-f0-9-]{36}) owner=([a-f0-9-]{36}) back=$up silver=$purse$") {
        throw 'Missing pier, second hull, departure, photographs or inputs'
    }
    $hull=$Matches[1];$localHull=$Matches[2];$passenger=$Matches[3];$elapsed=0
    for($i=0;$i -lt 3;$i++){
        $n=$i+1;$k=3*$i+1;$to=$wakes[$i]
        if ($sights[$i] -cnotmatch "^\[ATLAS\] SPAN_SIGHT ship=$hull name=$($landmarks[$i]) tick=$($marks[$i]) awake=true feet=" -or
            $keys[$k] -cnotmatch "^\[ATLAS\] SPAN_KEY n=$($k+1) order=HOLD tick=(\d+)$" -or
            [int]$Matches[1] -lt $anchors[$i]) {throw 'Missed an island or an anchor order'}
        $given=[int]$Matches[1]
        if ($holds[$i] -cnotmatch "^\[ATLAS\] SPAN_HOLD n=$n tick=(\d+) wake=$to$") {throw 'Missing landing plan'}
        $from=[int]$Matches[1]
        $elapsed+=$to-$from
        if ($from -lt $given -or $from -gt $anchors[$i]+15 -or $to-$from -lt 900 -or
            $keys[$k+1] -cne "[ATLAS] SPAN_KEY n=$($k+2) order=REST_EVENT tick=$from" -or
            $keys[$k+2] -cne "[ATLAS] SPAN_KEY n=$($k+3) order=RESUME tick=$to" -or
            $rests[$i] -cnotmatch "^\[ATLAS\] SPAN_WAKE n=$n from=$from to=$to elapsed=$elapsed warm=(\d+)$" -or
            [int]$Matches[1] -lt 49 -or [int]$Matches[1] -gt 650) {throw 'Unexpected rest or passage time'}
        if ($i -eq 0 -and ($r[2] -cne "[ATLAS] SPAN_DISK ship=$hull local=$localHull tick=$to elapsed=$elapsed v=1 leg=span" -or
            @($Section -cmatch "^\[ATLAS\] LAKE_LOGIN world=AtlasQA-[a-f0-9-]{36} silver=$purse feet=").Count -ne 1 -or
            $r[3] -cne "[ATLAS] SPAN_REJOIN ship=$hull owner=$passenger tick=$to elapsed=$elapsed")) {
            throw 'Changed vessel or clock across the save'
        }
    }
    $physical=$last-$elapsed
    if ($r[4] -cne "[ATLAS] SPAN_BERTH ship=$hull tick=$last physical=$physical elapsed=$elapsed" -or
        $r[5] -cnotmatch "^\[ATLAS\] SPAN_LAND ship=$hull local=([a-f0-9-]{36}) bay=$bay feet=") {throw 'Missed destination'}
    $connection=$Matches[1]
    if ($localHull -ceq $hull -or $connection -ceq $hull -or $connection -ceq $localHull -or
        $r[6] -cnotmatch "^\[ATLAS\] SPAN_WALK_OK bay=$bay toSpan=false signs=$b metres=([\d.]+) feet=" -or
        [double]$Matches[1] -lt 130 -or
        $r[7] -cnotmatch "^\[ATLAS\] REGIONAL_SPAN_OK ship=$hull back=$up join=$connection rests=3 sights=3 keys=10 saved=true aboard=true silver=$purse tick=$last physical=$physical elapsed=$elapsed feet=") {
        throw 'Did not walk to a distinct local vessel and board it'
    }
    if ($Canvas) {
        $route=@($Section -cmatch '^\[ATLAS\] (EAST_(TICKET|LAND|CHANGE|ALLEY)|REGIONAL_EAST_COACH_OK|CANVAS_(OFFER|TAKE|WALK|DISK)|REGIONAL_CANVAS_SPAN_OK|LAKE_LOGIN|SPAN_PIER|SPAN_DISK|REGIONAL_SPAN_OK) ')
        if ($route.Count -ne 16 -or
            $route[0] -cne '[ATLAS] EAST_TICKET from=0 to=3 price=1 purse=6' -or
            $route[1] -cnotmatch '^\[ATLAS\] EAST_LAND town=3 silver=5 metres=[\d.]+ feet=' -or
            $route[2] -cnotmatch '^\[ATLAS\] EAST_CHANGE from=3 to=158 silver=5 guide=true gap=' -or
            $route[3] -cne '[ATLAS] EAST_ALLEY town=3 alley=true post=true selected=false silver=5' -or
            $route[4] -cne '[ATLAS] EAST_TICKET from=3 to=158 price=2 purse=5' -or
            $route[5] -cnotmatch '^\[ATLAS\] EAST_LAND town=158 silver=3 metres=[\d.]+ feet=' -or
            $route[6] -cnotmatch '^\[ATLAS\] REGIONAL_EAST_COACH_OK rides=2 arrivals=2 silver=3 fares=1,2 guide=true alley=true fixture=false ghost=false reset=false ' -or
            $route[7] -cne "[ATLAS] CANVAS_OFFER actor=coach/158/3 owner=$passenger destination=107 silver=3 pay=5" -or
            $route[8] -cnotmatch "^\[ATLAS\] CANVAS_TAKE world=(AtlasQA-[a-f0-9-]{36}) owner=$passenger silver=3 grams=4000 pay=5 feet=") {
            throw 'Missing one of the two coach rides or the sailcloth pickup'
        }
        $world=$Matches[1]
        if ($route[9] -cnotmatch '^\[ATLAS\] CANVAS_WALK silver=3 grams=4000 metres=([\d.]+) feet=' -or
            [double]$Matches[1] -lt 292 -or [double]$Matches[1] -ge 300 -or
            $route[10] -cne $r[1] -or $route[11] -cne $r[2] -or
            $route[12] -cne "[ATLAS] CANVAS_DISK world=$world owner=$passenger ship=$hull silver=3 grams=4000 pay=5" -or
            $route[13] -cnotmatch "^\[ATLAS\] LAKE_LOGIN world=$world silver=3 feet=" -or
            $route[14] -cne $r[7] -or
            $route[15] -cnotmatch "^\[ATLAS\] REGIONAL_CANVAS_SPAN_OK world=$world owner=$passenger crossing=$hull packet=$connection tick=0 silver=3 grams=4000 pay=5 paid=false elapsed=$elapsed feet=") {
            throw 'Missing street crossing, retained sailcloth, or South Bay handoff'
        }
        if($Relay){return [pscustomobject]@{Packet=$connection;Owner=$passenger;Hull=$hull;Elapsed=$elapsed}}
    }
}
function Assert-SurveyPacketCall {
    param([string[]]$Section,[string[]]$Order)
    $frames='empty','busy','quote','cancel','wait','here','login','board'
    $expected=@($frames | ForEach-Object {"regional_packet_call_$_"})
    $r=@($Section -cmatch '^\[ATLAS\] (PACKET_CALL_|REGIONAL_PACKET_CALL_OK )')
    if (($Order -join ',') -cne ($expected -join ',') -or $r.Count -ne 12 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:vineyard ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_packet_call .* mode=SURVIVAL ').Count -ne 1 -or
        $r[0] -cnotmatch '^\[ATLAS\] PACKET_CALL_FIXTURE world=(AtlasQA-[a-f0-9-]{36}) ship=([a-f0-9-]{36}) bank=spindle players=0$') {
        throw 'Expected one remote packet in a fresh Vineyard world and all eight views'
    }
    $world=$Matches[1];$hull=$Matches[2]
    if ($r[1] -cnotmatch "^\[ATLAS\] PACKET_CALL_EMPTY ship=$hull walked=([\d.]+) silver=6 feet=" -or
        [double]$Matches[1] -lt 18) {throw 'Skipped the walk to the empty jetty'}
    $last=0
    for($i=1;$i -le 5;$i++){
        $index=(2,3,4,6,7)[$i-1]
        $shift=('false','true')[$i%2]
        if ($r[$index] -cnotmatch "^\[ATLAS\] PACKET_CALL_USE n=$i shift=$shift time=(\d+) feet=" -or
            [long]$Matches[1] -lt $last+4) {throw 'Missing enquiry, confirmation or rejected first attempt'}
        $last=[long]$Matches[1]
    }
    $chat='away,busy,info,confirm,tie,stop,info,confirm,tie,here'
    if ($r[5] -cnotmatch "^\[ATLAS\] PACKET_CALL_RETREAT ship=$hull held=(\d+) elapsed=0 feet=" -or
        [int]$Matches[1] -lt 1 -or [int]$Matches[1] -ge 60 -or
        $r[8] -cnotmatch "^\[ATLAS\] PACKET_CALL_HERE ship=$hull held=6[01] elapsed=17085 moved=false feet=" -or
        $r[9] -cne "[ATLAS] PACKET_CALL_DISK world=$world ship=$hull tick=17085 elapsed=17085 silver=6" -or
        @($Section -cmatch "^\[ATLAS\] SOUTH_LOGIN world=$world silver=6 feet=").Count -ne 1 -or
        $r[10] -cnotmatch "^\[ATLAS\] PACKET_CALL_BACK ship=$hull elapsed=17085 solo=true feet=" -or
        $r[11] -cnotmatch "^\[ATLAS\] REGIONAL_PACKET_CALL_OK ship=$hull uses=5 chat=$chat saved=true aboard=true tick=17085 elapsed=17085 silver=6 feet=") {
        throw 'Unexpected packet, calendar, wallet, cancellation, landing or rejoin'
    }
}
function Assert-SurveySpindleRest {
    param([string[]]$Section,[string[]]$Order,[string]$Packet='',[switch]$Rally)
    $purse=6;$preset='vineyard';$view='regional_spindle_rest'
    if($Packet){$purse=3;$preset='main';$view='regional_canvas_relay'}
    if($Rally){$view='regional_rally_relay'}
    $frames='pier','cast','bed1','cancel','wait','wake1','arch1','bed2','wake2','arch2','quay','land'
    $expected=@($frames | ForEach-Object {"regional_spindle_rest_$_"})
    $r=@($Section -cmatch '^\[ATLAS\] (NAP_(PIER|KEY|HOLD|BED|CANCEL|WAKE|ARCH|BERTH)|REGIONAL_SPINDLE_REST_OK) ')
    if(($Order -join ',') -cne ($expected -join ',') -or $r.Count -ne 21 -or
        @($Section -cmatch "^\[ATLAS\] PRESET confirmed=crownatlas:$preset ").Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$view .* mode=SURVIVAL ").Count -ne 1 -or
        $r[0] -cnotmatch "^\[ATLAS\] NAP_PIER ship=([a-f0-9-]{36}) silver=$purse feet=") {throw 'River rest needs the correct passenger and every view'}
    $ship=$Matches[1]
    if($Packet -and $ship -cne $Packet){throw 'Changed packet at Vineyard'}
    if($r[1] -cne '[ATLAS] NAP_KEY n=1 order=DOWNRIVER tick=0'){throw 'Wrong route'}
    $elapsed=0
    for($i=0;$i -le 1;$i++){
        $leg=$i+1
        $a=(2,12)[$i]
        $b=(8,15)[$i]
        $key=(2,7)[$i]
        $to=(8452,15571)[$i]
        $arch=$to+240
        if($r[$a] -cnotmatch "^\[ATLAS\] NAP_KEY n=$key order=HOLD tick=(\d+)$"){throw 'No real anchor order'}
        $given=[int]$Matches[1]
        if($r[$a+1] -cnotmatch "^\[ATLAS\] NAP_HOLD n=$leg tick=(\d+) outside=true feet="){throw 'Not anchored off the bed'}
        $hold=[int]$Matches[1]
        if($hold -lt $given -or $hold -gt $given+15 -or $hold -lt (80,8693)[$i] -or $to-$hold -lt 900 -or
            $r[$a+2] -cnotmatch "^\[ATLAS\] NAP_BED n=$leg tick=$hold u=(-[\d.]+) v=(-[\d.]+)$" -or
            [double]$Matches[1] -lt -3.2 -or [double]$Matches[1] -gt -2 -or
            [double]$Matches[2] -lt -7.7 -or [double]$Matches[2] -gt -5.6){throw 'Invalid river anchorage or passenger missed the bedroll'}
        if(!$i -and ($r[5] -cne "[ATLAS] NAP_KEY n=3 order=REST_EVENT tick=$hold" -or
            $r[6] -cne "[ATLAS] NAP_KEY n=4 order=WAKE tick=$hold" -or
            $r[7] -cnotmatch "^\[ATLAS\] NAP_CANCEL tick=$hold held=([1-9]\d*) elapsed=0 silver=$purse$")){
            throw 'Cancelled preview consumed time, fare or moved the ship'
        }
        $skip=$to-$hold
        $elapsed+=$skip
        $request=(5,8)[$i]
        if($r[$b] -cne "[ATLAS] NAP_KEY n=$request order=REST_EVENT tick=$hold" -or
            $r[$b+1] -cnotmatch "^\[ATLAS\] NAP_WAKE n=$leg from=$hold to=$to held=(\d+) skipped=$skip elapsed=$elapsed feet=" -or
            [long]$Matches[1] -lt 49 -or [long]$Matches[1] -gt 650 -or
            $r[$b+2] -cne "[ATLAS] NAP_KEY n=$($request+1) order=RESUME tick=$to" -or
            $r[$b+3] -cnotmatch "^\[ATLAS\] NAP_ARCH n=$leg tick=$arch deck=(\d+) feet=" -or
            [int]$Matches[1] -lt 87){throw 'Invalid rest duration or missed the physical bridge'}
    }
    $physical=16522-$elapsed
    if ($r[19] -cne "[ATLAS] NAP_BERTH ship=$ship tick=16522 physical=$physical elapsed=$elapsed v=5" -or
        $r[20] -cnotmatch "^\[ATLAS\] REGIONAL_SPINDLE_REST_OK ship=$ship keys=9 cancelled=1 rests=2 arches=2 solo=true dry=true silver=$purse tick=16522 physical=$physical elapsed=$elapsed clock=true feet="){
        throw 'Lost ship, time or passenger on arrival'
    }
    if($Packet){return $elapsed}
}

function Assert-SurveyCanvasFinish {
    param([string[]]$Section,[string[]]$Order,[string]$Packet,[string]$Owner)
    $expected=@('quay','deliver','paid','board','ride','arrive' | ForEach-Object {"regional_canvas_finish_$_"})
    $rows=@($Section -cmatch '^\[ATLAS\] (CANVAS_FINISH_(START|DESK|PAID|TICKET|DISTANCE|RIDE_OK)|REGIONAL_CANVAS_FINISH_OK) ')
    if(($Order -join ',') -cne ($expected -join ',') -or $rows.Count -ne 7 -or
            $Packet -cnotmatch '^[0-9a-f-]{36}$' -or $Owner -cnotmatch '^[0-9a-f-]{36}$' -or $Packet -ceq $Owner -or
            @($Section -cmatch '^\[ATLAS\] CANVAS_FIXTURE ').Count -ne 0 -or
            $rows[0] -cnotmatch "^\[ATLAS\] CANVAS_FINISH_START packet=$Packet owner=$Owner crossing=([0-9a-f-]{36}) silver=3 grams=4000 revision=1 elapsed=(\d+) time=(\d+)$"){
        throw 'Missing original packet, customer, unpaid canvas or final approach photos'
    }
    $hull=$Matches[1]
    $elapsed=$Matches[2]
    $start=[long]$Matches[3]
    $fare='from=107 to=115 fare=4 silver=4 metres=2372'
    if($hull -ceq $Packet -or $hull -ceq $Owner -or
            $rows[1] -cnotmatch '^\[ATLAS\] CANVAS_FINISH_DESK metres=([\d.]+) signs=9 silver=3 grams=4000$' -or
            [double]$Matches[1] -le 310 -or [double]$Matches[1] -ge 340 -or
            $rows[2] -cne '[ATLAS] CANVAS_FINISH_PAID actor=coach/107/115 silver=8 grams=0 pay=5 revision=2' -or
            $rows[3] -cne '[ATLAS] CANVAS_FINISH_TICKET from=107 to=115 fare=4 silver=8 metres=2372' -or
            $rows[4] -cnotmatch "^\[ATLAS\] CANVAS_FINISH_DISTANCE $fare ticks=(\d+) peak=[\d.]+ feet=" -or
            [int]$Matches[1] -lt 4744){
        throw 'Expected real dock walk, one payment and one measured coach trip'
    }
    $ticks=[int]$Matches[1]
    if($rows[5] -cne "[ATLAS] CANVAS_FINISH_RIDE_OK $fare active=false return=true ghost=false fixture=false ticks=$ticks" -or
            $rows[6] -cnotmatch "^\[ATLAS\] REGIONAL_CANVAS_FINISH_OK packet=$Packet owner=$Owner crossing=$hull grams=0 silver=4 revision=2 elapsed=$elapsed time=(\d+) fixture=false$" -or
            [long]$Matches[1] -lt $start+$ticks){
        throw 'The final purse, passenger, vessels or unmodified post-voyage clock did not match'
    }
}

function Assert-SurveyCanvasRelay {
    param([string[]]$Section,[string[]]$Order,[switch]$Rally)
    if($Order.Count -ne 49 -or
            ($Order[27..30] -join ',') -cne 'regional_south_deck,regional_south_lights,regional_south_arch,regional_south_land'){
        throw 'Missing one of the linked departures or landings'
    }
    $trip=Assert-SurveySpan $Section $Order[0..26] $false -Canvas -Relay -Rally:$Rally
    $owner=$trip.Owner;$packet=$trip.Packet;$base=$trip.Elapsed;$hull=$trip.Hull
    $sleep=Assert-SurveySpindleRest $Section $Order[31..42] $packet -Rally:$Rally
    $elapsed=$base+$sleep
    $legs=@($Section -cmatch '^\[ATLAS\] (REGIONAL_CANVAS_SPAN_OK|SOUTH_(KEY|CAST|LIGHTS|ARCH|ARRIVE|OFF|HOLD|RESUME|LOGIN)|CANVAS_VINEYARD|NAP_PIER|NAP_BERTH|CANVAS_SPINDLE|CANVAS_FINISH_START) ')
    if($legs.Count -ne 12 -or $legs[0] -cnotmatch '^\[ATLAS\] REGIONAL_CANVAS_SPAN_OK ' -or
            $legs[1] -cne "[ATLAS] SOUTH_KEY n=1 order=CAST ship=$packet tick=0" -or
            $legs[2] -cnotmatch "^\[ATLAS\] SOUTH_CAST ship=$packet n=1 up=false silver=3 feet=" -or
            $legs[3] -cnotmatch '^\[ATLAS\] SOUTH_LIGHTS n=1 up=false tick=212 feet=' -or
            $legs[4] -cnotmatch '^\[ATLAS\] SOUTH_ARCH n=1 up=false tick=(\d+) deck=(\d+) feet=' -or
            [math]::Abs([int]$Matches[1]-4300) -gt 90 -or [int]$Matches[2] -lt 87 -or
            $legs[5] -cnotmatch "^\[ATLAS\] SOUTH_ARRIVE ship=$packet n=1 up=false tick=4689 metres=1722\.31\d+$" -or
            $legs[6] -cnotmatch "^\[ATLAS\] SOUTH_OFF ship=$packet feet=" -or
            $legs[7] -cnotmatch "^\[ATLAS\] CANVAS_VINEYARD packet=$packet owner=$owner tick=4689 elapsed=$base game=(\d+) silver=3 grams=4000 feet=") {
        throw 'Missing a real river stride, navigation marks, the first bridge or Vineyard transfer'
    }
    $vine=[long]$Matches[1]
    if($legs[8] -cnotmatch "^\[ATLAS\] NAP_PIER ship=$packet " -or
            $legs[9] -cnotmatch "^\[ATLAS\] NAP_BERTH ship=$packet " -or
            $legs[10] -cnotmatch "^\[ATLAS\] CANVAS_SPINDLE packet=$packet owner=$owner tick=16522 elapsed=$elapsed game=(\d+) silver=3 grams=4000 feet=" -or
            [long]$Matches[1] -lt $vine+16522-$sleep -or
            $legs[11] -cne "[ATLAS] CANVAS_FINISH_START packet=$packet owner=$owner crossing=$hull silver=3 grams=4000 revision=1 elapsed=$elapsed time=$($Matches[1])"){
        throw 'Spindle handoff changed the carried roll, ship, or time'
    }
    Assert-SurveyCanvasFinish $Section $Order[43..48] $packet $owner
}

function Assert-SurveySpindle {
    param([string[]]$Section,[string[]]$Order,[bool]$Upstream)
    $up=$Upstream.ToString().ToLowerInvariant()
    $down=(!$Upstream).ToString().ToLowerInvariant()
    if ($Upstream){
        $preset='spindle';$route='regional_spindle_up';$action='CAST';$a=960;$lights=5672;$b=8080
        $last=17085;$metres=6331.48;$size=9
    }else{
        $preset='vineyard';$route='regional_spindle_down';$action='DOWNRIVER';$a=8692;$lights=11100;$b=15811
        $last=16522;$metres=6159.73;$size=10
    }
    $frames='pier','deck','river','arch1','bend','arch2','quay','land'
    if(!$Upstream){$frames+='road'}
    $expected=@($frames | ForEach-Object {"$($route)_$_"})
    $r=@($Section -cmatch '^\[ATLAS\] (SPINDLE_(PIER|KEY|CAST|ARCH|MARKS|BERTH|OFF|WALK_OK)|REGIONAL_SPINDLE_OK) ')
    if(($Order -join ',') -cne ($expected -join ',') -or $r.Count -ne $size -or
        @($Section -cmatch "^\[ATLAS\] PRESET confirmed=crownatlas:$preset ").Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$route .* mode=SURVIVAL ").Count -ne 1 -or
        $r[0] -cnotmatch "^\[ATLAS\] SPINDLE_PIER ship=([a-f0-9-]{36}) up=$up walked=([\d.]+) feet=" -or
        [double]$Matches[2] -lt 17) {throw 'Spindle quay or passenger not reached'}
    $ship=$Matches[1]
    if($r[1] -cne "[ATLAS] SPINDLE_KEY n=1 order=$action ship=$ship tick=0" -or
        $r[2] -cnotmatch "^\[ATLAS\] SPINDLE_CAST ship=$ship up=$up shift=$down silver=6 feet=" -or
        $r[3] -cnotmatch "^\[ATLAS\] SPINDLE_ARCH ship=$ship n=1 up=$up tick=$a deck=(\d+) traffic=clear feet=" -or
        [int]$Matches[1] -lt 87 -or
        $r[4] -cne "[ATLAS] SPINDLE_MARKS ship=$ship up=$up tick=$lights z=6626 sides=2" -or
        $r[5] -cnotmatch "^\[ATLAS\] SPINDLE_ARCH ship=$ship n=2 up=$up tick=$b deck=(\d+) traffic=clear feet=" -or
        [int]$Matches[1] -lt 87 -or
        $r[6] -cnotmatch "^\[ATLAS\] SPINDLE_BERTH ship=$ship up=$up tick=$last metres=([\d.]+) elapsed=(\d+) v=5$" -or
        [Math]::Abs([double]$Matches[1]-$metres) -gt .06 -or [int]$Matches[2] -lt ($last-1) -or
        $r[7] -cnotmatch "^\[ATLAS\] SPINDLE_OFF ship=$ship up=$up feet="){throw 'Spindle departure, bridge sequence or distance mismatch'}
    if(!$Upstream -and ($r[8] -cnotmatch '^\[ATLAS\] SPINDLE_WALK_OK toPier=false signs=9 metres=([\d.]+) feet=' -or
        [double]$Matches[1] -lt 275)){throw 'Spindle path not reached'}
    if($r[-1] -cnotmatch "^\[ATLAS\] REGIONAL_SPINDLE_OK ship=$ship up=$up keys=1 arches=2 hulls=1 dry=true silver=6 natural=true road=$down tick=$last metres=([\d.]+) walked=([\d.]+) feet=" -or
        [Math]::Abs([double]$Matches[1]-$metres) -gt .06 -or [double]$Matches[2] -lt 18){throw 'Spindle packet did not complete the voyage'}
}

function Assert-SurveyCapeWings {
    param([string[]]$Section,[string[]]$Order)
    $labels='pier','choice','approach','west','east','held','rejoin','split','turn','land'
    $seq=($labels | ForEach-Object {"regional_squad_$_"}) -join ','
    $r=@($Section -cmatch '^\[ATLAS\] (SQUAD_(?!WAIT )[A-Z]+|SOUTH_DISK|SOUTH_LOGIN|REGIONAL_CAPE_WINGS_OK) ')
    if (($Order -join ',') -cne $seq -or $r.Count -ne 18 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:cape ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_cape_wings .* mode=SURVIVAL ').Count -ne 1 -or
        $r[0] -cnotmatch '^\[ATLAS\] SQUAD_PIER ids=([a-f0-9,-]+) walked=([\d.]+)$' -or
        [double]$Matches[2] -le 18) {throw 'Missing Cape start, full drill or real boarding'}
    $ids=$Matches[1] -split ','
    $ship=$ids[0]
    if ($ids.Count -ne 4 -or @($ids | Sort-Object -Unique).Count -ne 4 -or
        @($ids -cnotmatch '^[0-9a-f-]{36}$').Count -or
        $r[1] -cne "[ATLAS] SQUAD_KEY n=1 order=DRILL ship=$ship tick=0" -or
        $r[2] -cnotmatch "^\[ATLAS\] SQUAD_CAST ship=$ship crouch=(\d+) silver=6$" -or [int]$Matches[1] -lt 5 -or
        $r[3] -cne '[ATLAS] SQUAD_FORM tick=512 decks=4') {throw 'Wrong departure or duplicate escort'}
    $last=512
    foreach ($side in 'west','east') {
        $idx=if ($side -ceq 'west') {4} else {5}
        if ($r[$idx] -cnotmatch "^\[ATLAS\] SQUAD_PHOTO side=$side tick=(\d+) hulls=4$" -or
                [int]$Matches[1] -le $last -or [int]$Matches[1] -ge 712) {throw 'Missing view of moving wings'}
        $last=[int]$Matches[1]
    }
    if ($r[6] -cnotmatch "^\[ATLAS\] SQUAD_KEY n=2 order=HOLD ship=$ship tick=(\d+)$" -or
        [int]$Matches[1] -lt 712 -or [int]$Matches[1] -gt 724) {throw 'Missing mid-exercise command'}
    $request=[int]$Matches[1]
    if ($r[7] -cnotmatch "^\[ATLAS\] SQUAD_HOLD ship=$ship tick=(\d+) decks=4 feet=" -or
        [int]$Matches[1] -lt $request -or [int]$Matches[1] -gt 727) {throw 'Missing four physical decks'}
    $held=[int]$Matches[1]
    if ($r[8] -cne "[ATLAS] SQUAD_FILE ship=$ship tick=$held v=7 deck=true" -or
        $r[9] -cnotmatch "^\[ATLAS\] SOUTH_DISK world=(AtlasQA-[a-f0-9-]{36}) ship=$ship tick=$held state=STOPPED feet=" -or
        $r[10] -cnotmatch "^\[ATLAS\] SOUTH_LOGIN world=$($Matches[1]) silver=6 feet=" -or
        $r[11] -cne "[ATLAS] SQUAD_BACK ship=$ship tick=$held decks=4" -or
        $r[12] -cne "[ATLAS] SQUAD_KEY n=3 order=RESUME ship=$ship tick=$held" -or
        $r[13] -cnotmatch "^\[ATLAS\] SQUAD_RESUME ship=$ship tick=(\d+)$" -or
        [int]$Matches[1] -lt $held -or [int]$Matches[1] -gt $held+1) {throw 'Wrong voyage, rejoin or restart'}
    if ($r[14] -cnotmatch "^\[ATLAS\] SQUAD_BREAK tick=912 steps=400 metres=([\d.]+) water=9600 before=$($held-512) after=$(912-$held)$" -or
        [math]::Abs([double]$Matches[1]-149.957) -gt .002 -or
        $r[15] -cne '[ATLAS] SQUAD_STOP tick=1008 anchored=3' -or
        $r[16] -cnotmatch "^\[ATLAS\] SQUAD_DOCK ship=$ship tick=2636 v=6 metres=([\d.]+)$" -or
        [math]::Abs([double]$Matches[1]-952.23) -gt .01 -or
        $r[17] -cne "[ATLAS] REGIONAL_CAPE_WINGS_OK ship=$ship controls=3 steps=400 hulls=1 dry=true silver=6 natural=true") {
        throw 'Incomplete open-sea formation, water samples or Cape return'
    }
}
function Assert-SurveySouthWings {
    param([string[]]$Section,[string[]]$Order)
    $labels='pier','shift','lights','west','east','approach','hold','rejoin','leave','land'
    $seq=($labels | ForEach-Object {"regional_flotilla_$_"}) -join ','
    $spans=@($Section -cmatch '^\[ATLAS\] FLOTILLA_SPAN ')
    # SPAN has its own per-hull checks. WAIT is a periodic progress log, not
    # one of the 20 ordered events; its count depends on travel and load time.
    $r=@($Section -cmatch '^\[ATLAS\] (FLOTILLA_(?!SPAN |WAIT )[A-Z]+|SOUTH_DISK|SOUTH_LOGIN|REGIONAL_FLOTILLA_OK) ')
    if (($Order -join ',') -cne $seq -or $r.Count -ne 20 -or $spans.Count -ne 4 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:southbay ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_south_wings .* mode=SURVIVAL ').Count -ne 1 -or
        $r[0] -cnotmatch '^\[ATLAS\] FLOTILLA_PIER ids=([a-f0-9,-]+) walked=([\d.]+)$' -or
        [double]$Matches[2] -le 14) {throw 'Missing real South Bay boarding or convoy frames'}
    $ids=$Matches[1] -split ','
    $ship=$ids[0]
    if ($ids.Count -ne 4 -or @($ids | Sort-Object -Unique).Count -ne 4 -or
        @($ids -cnotmatch '^[0-9a-f-]{36}$').Count -or
        $r[1] -cne "[ATLAS] FLOTILLA_KEY n=1 order=DRILL ship=$ship tick=0" -or
        $r[2] -cnotmatch "^\[ATLAS\] FLOTILLA_CAST ship=$ship crouch=(\d+) silver=6$" -or [int]$Matches[1] -lt 5 -or
        $r[3] -cne '[ATLAS] FLOTILLA_LIGHTS tick=212' -or
        $r[4] -cne '[ATLAS] FLOTILLA_FORM tick=4052 hulls=4') {throw 'Wrong Shift+B voyage or duplicate escort'}
    $last=4052
    foreach ($i in 0..2) {
        $side=('west','east','arch')[$i]
        if ($r[5+$i] -cnotmatch "^\[ATLAS\] FLOTILLA_PHOTO side=$side hulls=4 moving=true tick=(\d+)$" -or
            [int]$Matches[1] -le $last -or [int]$Matches[1] -ge 4300) {throw 'Missing view of moving escorts'}
        $last=[int]$Matches[1]
    }
    # Skew arch. The centre of each physical deck crosses a different road column.
    foreach ($i in 0..3) {
        $lane=(3,0,2,1)[$i]
        $at=(4285,4295,4303,4313)[$i]
        if ($spans[$i] -cnotmatch "^\[ATLAS\] FLOTILLA_SPAN hull=$lane id=$($ids[$lane]) tick=$at deck=(\d+)$" -or
            [int]$Matches[1] -lt 87) {throw "Missing overhead road for vessel $lane"}
    }
    if ($r[8] -cnotmatch "^\[ATLAS\] FLOTILLA_KEY n=2 order=HOLD ship=$ship tick=(\d+)$" -or
        [int]$Matches[1] -lt 4300 -or [int]$Matches[1] -gt 4308) {throw 'Missed the bridge stop'}
    $request=[int]$Matches[1]
    if ($r[9] -cnotmatch '^\[ATLAS\] FLOTILLA_ANCHOR tick=(\d+) hulls=4 under=4 feet=' -or
        [int]$Matches[1] -lt $request -or [int]$Matches[1] -gt 4310) {throw 'Missing four real decks under the arch'}
    $held=[int]$Matches[1]
    if ($r[10] -cne "[ATLAS] FLOTILLA_FILE ship=$ship tick=$held v=4 deck=true" -or
        $r[11] -cnotmatch "^\[ATLAS\] SOUTH_DISK world=(AtlasQA-[a-f0-9-]{36}) ship=$ship tick=$held state=STOPPED feet=" -or
        $r[12] -cnotmatch "^\[ATLAS\] SOUTH_LOGIN world=$($Matches[1]) silver=6 feet=" -or
        $r[13] -cnotmatch "^\[ATLAS\] FLOTILLA_REJOIN tick=$held hulls=4 under=4 feet=" -or
        $r[14] -cne "[ATLAS] FLOTILLA_KEY n=3 order=RESUME ship=$ship tick=$held" -or
        $r[15] -cnotmatch '^\[ATLAS\] FLOTILLA_RESUME tick=(\d+) hulls=4$' -or
        [int]$Matches[1] -lt $held -or [int]$Matches[1] -gt ($held+1)) {throw 'Fleet, deck or time changed on disk'}
    if ($r[16] -cnotmatch '^\[ATLAS\] FLOTILLA_BREAK tick=4320 steps=268 metres=([\d.]+) before=([1-9]\d*) after=([1-9]\d*)$' -or
        [double]$Matches[1] -lt 100 -or [double]$Matches[1] -gt 100.51 -or
        $r[17] -cnotmatch '^\[ATLAS\] FLOTILLA_PHOTO side=leave hulls=4 moving=true tick=(\d+)$' -or
        [int]$Matches[1] -lt 4320 -or [int]$Matches[1] -ge 4388 -or
        $r[18] -cnotmatch "^\[ATLAS\] FLOTILLA_BERTH ship=$ship tick=4689 v=3 metres=([\d.]+)$" -or
        [double]$Matches[1] -lt 1650 -or
        $r[19] -cne "[ATLAS] REGIONAL_FLOTILLA_OK ship=$ship keys=3 centres=4 sameDeck=true dry=true hulls=1 silver=6 natural=true") {
        throw 'Missing convoy movement through the arch or single-ship landing'
    }
}
function Assert-SurveySouth {
    param([string[]]$Section,[string[]]$Order,[bool]$ReturnTrip)
    $labels='pier','deck','lights'
    if (!$ReturnTrip) {$labels+='anchor','rejoin'}
    $labels+='arch','land'
    if ($ReturnTrip) {$labels+='back','arch_back','lights_back','home'} else {$labels+='path','road'}
    $sequence=($labels | ForEach-Object {"regional_south_$_"}) -join ','
    $s=@($Section -cmatch '^\[ATLAS\] (SOUTH_(PIER|KEY|CAST|LIGHTS|HOLD|DISK|LOGIN|RESUME|ARCH|ARRIVE|OFF|WALK)|REGIONAL_SOUTH_OK) ')
    $count=if ($ReturnTrip) {13} else {23}
    if (($Order -join ',') -cne $sequence -or $s.Count -ne $count -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:southbay ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_south_(packet|return) .* mode=SURVIVAL ').Count -ne 1 -or
        $s[0] -cnotmatch '^\[ATLAS\] SOUTH_PIER ship=([a-f0-9-]{36}) walked=([\d.]+) feet=' -or
        [double]$Matches[2] -le 14) {throw 'Missing natural South Bay departure or controls'}
    $ship=$Matches[1]
    if ($s[1] -cne "[ATLAS] SOUTH_KEY n=1 order=CAST ship=$ship tick=0" -or
        $s[2] -cnotmatch "^\[ATLAS\] SOUTH_CAST ship=$ship n=1 up=false silver=6 feet=" -or
        $s[3] -cnotmatch '^\[ATLAS\] SOUTH_LIGHTS n=1 up=false tick=212 feet=') {throw 'Missing cast or channel lights'}
    $i=4
    if (!$ReturnTrip) {
        if ($s[4] -cnotmatch "^\[ATLAS\] SOUTH_KEY n=2 order=HOLD ship=$ship tick=(\d+)$" -or
            [int]$Matches[1] -lt 3630 -or [int]$Matches[1] -gt 3715) {throw 'Wrong river anchorage'}
        $request=[int]$Matches[1]
        if ($s[5] -cnotmatch "^\[ATLAS\] SOUTH_HOLD ship=$ship tick=(\d+) feet=" -or
            [int]$Matches[1] -lt $request -or [int]$Matches[1] -gt 3715) {throw 'Anchor missed the reach'}
        $held=[int]$Matches[1]
        if ($s[6] -cnotmatch "^\[ATLAS\] SOUTH_DISK world=(AtlasQA-[a-f0-9-]{36}) ship=$ship tick=$held state=STOPPED feet=" -or
            $s[7] -cnotmatch "^\[ATLAS\] SOUTH_LOGIN world=$($Matches[1]) silver=6 feet=" -or
            $s[8] -cne "[ATLAS] SOUTH_KEY n=3 order=RESUME ship=$ship tick=$held" -or
            $s[9] -cnotmatch "^\[ATLAS\] SOUTH_RESUME ship=$ship tick=(\d+) feet=" -or
            [int]$Matches[1] -lt $held -or [int]$Matches[1] -gt $held+1) {throw 'Moved while anchored or changed worlds'}
        $i=10
    }
    if ($s[$i] -cnotmatch '^\[ATLAS\] SOUTH_ARCH n=1 up=false tick=(\d+) deck=(\d+) feet=' -or
        [math]::Abs([int]$Matches[1]-4300) -gt 90 -or [int]$Matches[2] -lt 87 -or
        $s[$i+1] -cnotmatch "^\[ATLAS\] SOUTH_ARRIVE ship=$ship n=1 up=false tick=4689 metres=([\d.]+)$" -or
        [double]$Matches[1] -lt 1650 -or $s[$i+2] -cnotmatch "^\[ATLAS\] SOUTH_OFF ship=$ship feet=") {
        throw 'No physical arch crossing and disembarkation at Vineyard'
    }
    if ($ReturnTrip) {
        if ($s[7] -cne "[ATLAS] SOUTH_KEY n=2 order=CAST ship=$ship tick=4689" -or
            $s[8] -cnotmatch "^\[ATLAS\] SOUTH_CAST ship=$ship n=2 up=true silver=6 feet=" -or
            $s[9] -cnotmatch '^\[ATLAS\] SOUTH_ARCH n=2 up=true tick=(\d+) deck=(\d+) feet=' -or
            [math]::Abs([int]$Matches[1]-771) -gt 90 -or [int]$Matches[2] -lt 87 -or
            $s[10] -cnotmatch '^\[ATLAS\] SOUTH_LIGHTS n=2 up=true tick=4861 feet=' -or
            $s[11] -cnotmatch "^\[ATLAS\] SOUTH_ARRIVE ship=$ship n=2 up=true tick=5347 metres=([\d.]+)$" -or
            [double]$Matches[1] -lt 3300) {throw 'Missing return passenger, bridge, lights or South Bay berth'}
        $summary='return=true keys=2 lights=2 arches=2 rejoined=false road=false'
    } else {
        for ($j=1;$j -le 9;$j++) {
            if ($s[12+$j] -cnotmatch "^\[ATLAS\] SOUTH_WALK n=$j feet=") {throw "Missing vineyard path waypoint $j"}
        }
        $summary='return=false keys=3 lights=1 arches=1 rejoined=true road=true'
    }
    if ($s[-1] -cnotmatch "^\[ATLAS\] REGIONAL_SOUTH_OK ship=$ship $summary dry=true silver=6 natural=true walked=([\d.]+) metres=([\d.]+) feet=" -or
        (!$ReturnTrip -and [double]$Matches[1] -le 172) -or ($ReturnTrip -and [double]$Matches[2] -lt 3300)) {
        throw 'Incomplete south packet walk, account or daylight receipt'
    }
}

function Assert-SurveyCompanionWatch {
    param([string[]]$Section,[string[]]$Order)
    $frames='desk','road','birch','invite','ridge','hold','alert','miss','follow','blade','safe'
    $expected=foreach($frame in $frames){"regional_companion_watch_$frame"}
    $r=@($Section -cmatch '^\[ATLAS\] (HOLD_PACT|WATCH_(ORDER|LIFT|INPUT|MISS|RESET)|REGIONAL_COMPANION_WATCH_OK) ')
    if (($Order -join ',') -cne ($expected -join ',') -or $r.Count -ne 12 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:main ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_companion_watch .* mode=SURVIVAL ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] COACH_(TICKET|DEPART|ALIGHT) ').Count -ne 3 -or
        @($Section -ceq '[ATLAS] COACH_TICKET from=0 to=1 price=2 purse=6').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] COACH_DEPART from=0 to=1 feet=').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] COACH_ALIGHT leg=1 at=[\d.]+ shift=false feet=').Count -ne 1 -or
        $r[0] -cnotmatch '^\[ATLAS\] HOLD_PACT actor=([a-f0-9-]{36}) revision=1 together=true silver=4$'){
        throw 'Missing actual Birchpost ticket or companion for the watch'
    }
    $guest=$Matches[1]
    $cut=0
    for($n=1;$n -le 2;$n++){
        $i=1+($n-1)*5
        $hold=if($n -eq 1){'true'}else{'false'}
        $cue=if($n -eq 1){'alert'}else{'blade'}
        # The client may receive the overlay just before the server's END sample.
        $pair=$r[($i+1)..($i+2)]
        $lift=@($pair -cmatch ' WATCH_LIFT ')
        if ($r[$i] -cnotmatch " WATCH_ORDER n=$n held=$hold actor=$guest feet=" -or
            @($pair -cmatch " WATCH_INPUT n=$n key=S from=$cue hud=$hold at=").Count -ne 1 -or
            $lift.Count -ne 1 -or $lift[0] -cnotmatch " WATCH_LIFT n=$n tick=(\d+) foe=([a-f0-9-]{36}) id=(\d+) hold=$hold dir=s span=16 player=.+ witness=.+ enemy="){
            throw 'Missing visible southern lunge or incorrect trigger'
        }
        $open=[long]$Matches[1]
        if($n -eq 1){$foe=$Matches[2];$body=$Matches[3]}
        if($guest -ceq $foe -or $Matches[2] -cne $foe -or $Matches[3] -cne $body -or $open -le $cut -or
            $r[$i+3] -cnotmatch " WATCH_MISS n=$n tick=(\d+) gap=([\d.]+) back=([\d.]+) health=20 spent=([1-9]\d*)$"){
            throw 'Different guard or unverified cut'
        }
        $cut=[long]$Matches[1]
        if ($cut -ne $open+16 -or [double]$Matches[2] -le 2.34 -or [double]$Matches[3] -le 1 -or
            @($Section -ceq "[ATLAS] SENTRY_WOOD n=$n shown=100 hidden=true").Count -ne 1 -or
            $r[$i+4] -cnotmatch " WATCH_RESET n=$n same=$foe held=$hold warnings=1 feet="){
            throw 'Invalid defence or extra warning'
        }
    }
    if($r[11] -cnotmatch " REGIONAL_COMPANION_WATCH_OK guest=$guest foe=$foe signals=2 warnings=1 dodges=2 health=20 silver=4 unarmed=true waited=false walked=([\d.]+) followed=([\d.]+)$" -or
        [double]$Matches[1] -le 320 -or [double]$Matches[2] -le 300){throw 'Companion trip or ending unverified'}
}

function Assert-SurveyCompanionCache {
    param([string[]]$Section,[string[]]$Order)
    $frames=foreach($n in 'desk','road','birch','invite','joined','fork','cloth','point','path','lantern','lodge'){
        "regional_companion_trail_$n"
    }
    $frames+=@(foreach($n in 'wood','side','cache','open','empty','fold','shear','wool','back'){"regional_cache_$n"})
    $id='[a-f0-9-]{36}'
    $a=@($Section -cmatch '^\[ATLAS\] (HOLD_(PACT|SIGNAL)|TRAIL_(ORDER|SIGHT|HEARD|SLICE)|CACHE_(APPROACH|FOLD|ASK|TAKE|SHEAR|WOOL|DISK|LOGIN)|REGIONAL_COMPANION_CACHE_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $a.Count -ne 23 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:main ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_companion_cache .* mode=SURVIVAL ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] COACH_(TICKET|DEPART|ALIGHT) ').Count -ne 3 -or
        @($Section -ceq '[ATLAS] COACH_TICKET from=0 to=1 price=2 purse=6').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] COACH_DEPART from=0 to=1 feet=').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] COACH_ALIGHT leg=1 at=[\d.]+ shift=false feet=').Count -ne 1 -or
        $a[0] -cnotmatch " HOLD_PACT actor=($id) revision=1 together=true silver=4$"){
        throw 'Missing southbound coach, accepted companion or cache photos'
    }
    $guest=$Matches[1]
    foreach($n in 1..8){
        $i=$n+2+[int]($n -gt 4)
        if($a[$i] -cnotmatch " TRAIL_SIGHT n=$n from=.+ marker=.+ companion="){throw 'Missing blaze before the fold'}
    }
    if ($a[1] -cnotmatch ' TRAIL_HEARD key=journey\.crownatlas\.companion\.trail\.turn words=' -or
        $a[2] -cnotmatch ' TRAIL_ORDER n=1 target=cloth1 raised=true at=' -or
        $a[7] -cnotmatch ' TRAIL_ORDER n=2 target=cloth5 raised=true at=' -or
        $a[12] -cnotmatch ' TRAIL_ORDER n=3 target=lamp raised=true at=' -or
        $a[13] -cnotmatch " CACHE_APPROACH guest=$guest marks=8 asks=3 bites=0 silver=4 walked=([\d.]+) followed=([\d.]+)$" -or
        [double]$Matches[1] -le 390 -or [double]$Matches[2] -le 380 -or
        $a[14] -cnotmatch " CACHE_FOLD sheep=($id) grass=true sealed=true at="){
        throw 'Incomplete woodland hike or missing grazer'
    }
    $sheep=$Matches[1]
    if ($guest -ceq $sheep -or
        $a[15] -cne '[ATLAS] CACHE_ASK n=1 mark=wood visible=false pointing=true' -or
        $a[16] -cne '[ATLAS] CACHE_ASK n=2 mark=cache visible=true pointing=true' -or
        $a[17] -cne '[ATLAS] CACHE_TAKE shears=1 wear=0 empty=true hint=false silver=4' -or
        $a[18] -cnotmatch " CACHE_SHEAR sheep=$sheep health=8\.0 wear=1 drops=([1-3]) at="){
        throw 'Missing hidden woodpile, physical container or live shearing'
    }
    $drops=[int]$Matches[1]
    if ($a[19] -cnotmatch " CACHE_WOOL sheep=$sheep wool=([1-3]) alive=true trade=true silver=4$" -or
            [int]$Matches[1] -gt $drops){throw 'Missing harvest or extra wool'}
    $wool=$Matches[1]
    if ($a[20] -cnotmatch " CACHE_DISK world=(AtlasQA-$id) owner=($id) v=1 revision=1 silver=4$"){
        throw 'Missing saved equipment and agreement'
    }
    $world=$Matches[1]
    if ($Matches[2] -in @($sheep,$guest) -or $a[21] -cnotmatch " CACHE_LOGIN world=$world silver=4 feet=" -or
        $a[22] -cnotmatch " REGIONAL_COMPANION_CACHE_OK sheep=$sheep wool=$wool shears=1 wear=1 empty=true guest=$guest silver=4 reload=true metres=([\d.]+)$" -or
        [double]$Matches[1] -le 22 -or [double]$Matches[1] -ge 60){throw 'Changed harvest or identities on rejoin'}
}
function Assert-SurveyTrailLore {
    param([string[]]$Section,[string[]]$Order)
    $expected=foreach($name in 'north','first','route','valley','south','before','learn','after','book','again'){"regional_lore_$name"}
    $events=@($Section -cmatch '^\[ATLAS\] (LORE_(START|STUDY|REPEAT|FOG|DISK)|FREE_MARCH_LOGIN|REGIONAL_TRAIL_LORE_OK) ')
    if (($Order -join ',') -cne ($expected -join ',') -or $events.Count -ne 9 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:main ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_trail_lore .* mode=SURVIVAL ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] MAP_CLICK button=0 world=').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] COACH_(TICKET|DEPART|ALIGHT) ').Count -ne 0 -or
        $events[0] -cnotmatch ' LORE_START world=(AtlasQA-[a-f0-9-]{36}) day=\d+ gates=0$'){
        throw 'Wayfinding needs the ordinary survival start, on foot, with a personal pin'
    }
    $world=$Matches[1]
    if ($events[1] -cnotmatch ' LORE_STUDY town=0 exit=3 to=1 held=(\d+) radius=80$' -or [int]$Matches[1] -lt 40 -or
        $events[2] -cnotmatch ' LORE_REPEAT held=52 gates=1 radius=80 pin=(-?\d+)$'){
        throw 'Missing first observation or duplicate safeguard'
    }
    $pin=$Matches[1]
    if ($events[3] -cnotmatch ' LORE_FOG x=(-?\d+) z=(-?\d+) radius=80 west72=true west96=false west112=false actors=64$'){
        throw 'Missing original western fog edge'
    }
    $x=[int]$Matches[1];$z=[int]$Matches[2]
    if ([Math]::Abs($x+88) -gt 4 -or [Math]::Abs($z+656) -gt 4 -or
        $events[4] -cnotmatch ' LORE_STUDY town=1 exit=1 to=0 held=(\d+) radius=104$' -or [int]$Matches[1] -lt 40 -or
        $events[5] -cnotmatch " LORE_FOG x=$x z=$z radius=104 west72=true west96=true west112=false actors=64$"){
        throw 'Expected only the western 96 m cell to change from the same Birchpost vantage'
    }
    if ($events[6] -cnotmatch " LORE_DISK world=$world pin=$pin gates=2$" -or
        $events[7] -cnotmatch " FREE_MARCH_LOGIN world=$world silver=6 feet=" -or
        $events[8] -cnotmatch " REGIONAL_TRAIL_LORE_OK world=$world pin=$pin walked=([\d.]+) elapsed=(\d+) radius=104 actors=64 silver=6 gates=2$" -or
        [double]$Matches[1] -le 750 -or [int]$Matches[2] -le 2200){
        throw 'Incomplete on-foot travel, missing disk proof or changed pin'
    }
}

function Assert-SurveyCompanionTrail {
    param([string[]]$Section,[string[]]$Order)
    $frames='desk','road','birch','invite','joined','fork','cloth','point','path','lantern','lodge','meal','bite','back'
    $expected=foreach($frame in $frames){"regional_companion_trail_$frame"}
    $events=@($Section -cmatch '^\[ATLAS\] (HOLD_(PACT|SIGNAL)|TRAIL_(HEARD|SIGHT|ORDER|SLICE|DISK|LOGIN)|REGIONAL_COMPANION_TRAIL_OK) ')
    if (($Order -join ',') -cne ($expected -join ',') -or $events.Count -ne 18 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:main ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_companion_trail .* mode=SURVIVAL ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] COACH_(TICKET|DEPART|ALIGHT) ').Count -ne 3 -or
        @($Section -ceq '[ATLAS] COACH_TICKET from=0 to=1 price=2 purse=6').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] COACH_DEPART from=0 to=1 feet=').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] COACH_ALIGHT leg=1 at=[\d.]+ shift=false feet=').Count -ne 1 -or
        $events[0] -cnotmatch '^\[ATLAS\] HOLD_PACT actor=([a-f0-9-]{36}) revision=1 together=true silver=4$'){
        throw 'Missing paid coach or inn invitation on the woodland walk'
    }
    $guest=$Matches[1]
    if ($events[1] -cnotmatch ' TRAIL_HEARD key=journey\.crownatlas\.companion\.trail\.turn words=' -or
        $events[2] -cnotmatch ' TRAIL_ORDER n=1 target=cloth1 raised=true at=' -or
        $events[7] -cnotmatch ' TRAIL_ORDER n=2 target=cloth5 raised=true at=' -or
        $events[12] -cnotmatch ' TRAIL_ORDER n=3 target=lamp raised=true at=' -or
        $events[13] -cnotmatch ' TRAIL_HEARD key=journey\.crownatlas\.companion\.trail\.meal words=' -or
        $events[14] -cnotmatch ' TRAIL_SLICE bites=1 food=(\d+)->(\d+) at='){
        throw 'Missing companion help, pointing or shared meal'
    }
    $food=[int]$Matches[1]
    if ($food -lt 1 -or $food -ge 20 -or [int]$Matches[2] -ne [Math]::Min(20,($food+2))){
        throw 'Meal did not recover lost hunger'
    }
    for ($n=1;$n -le 8;$n++){
        $i=$n+2+[int]($n -gt 4)
        if($events[$i] -cnotmatch " TRAIL_SIGHT n=$n from=.+ marker=.+ companion="){throw 'Missing physical trail marker'}
    }
    if($events[15] -cnotmatch ' TRAIL_DISK world=(AtlasQA-[a-f0-9-]{36}) owner=([a-f0-9-]{36}) v=1 revision=1 silver=4$'){
        throw 'Missing traveller save'
    }
    $save=$Matches[1]
    if($Matches[2] -ceq $guest -or $events[16] -cnotmatch " TRAIL_LOGIN world=$save silver=4 feet=" -or
        $events[17] -cnotmatch " REGIONAL_COMPANION_TRAIL_OK guest=$guest marks=8 asks=3 hints=2 bites=1 silver=4 revision=1 reloaded=true walked=([\d.]+) followed=([\d.]+) climbs=(\d+) sprintCm=(\d+)$" -or
        [double]$Matches[1] -le 399 -or [double]$Matches[2] -le 395 -or [int]$Matches[3] -lt 5 -or [int]$Matches[4] -le 23500){
        throw 'Incomplete continuous walk or changed party on login'
    }
}

function Assert-SurveyCompanionHold {
    param([string[]]$Section,[string[]]$Order)
    $frames='desk','road','birch','invite','hold','bearing','return','follow','walk','part','again','joined'
    $expected=foreach($frame in $frames){"regional_companion_hold_$frame"}
    $events=@($Section -cmatch '^\[ATLAS\] (HOLD_(PACT|SIGNAL|BEARING|DISK|LOGIN|REJOIN|UNTRACKED)|REGIONAL_COMPANION_HOLD_OK) ')
    if (($Order -join ',') -cne ($expected -join ',') -or $events.Count -ne 11 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:main ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_companion_hold .* mode=SURVIVAL ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] COACH_(TICKET|DEPART|ALIGHT) ').Count -ne 3 -or
        @($Section -ceq '[ATLAS] COACH_TICKET from=0 to=1 price=2 purse=6').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] COACH_DEPART from=0 to=1 feet=').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] COACH_ALIGHT leg=1 at=[\d.]+ shift=false feet=').Count -ne 1 -or
        $events[0] -cnotmatch '^\[ATLAS\] HOLD_PACT actor=([a-f0-9-]{36}) revision=1 together=true silver=4$'){
        throw 'Missing first Birchpost ticket, meeting or wait frames'
    }
    $guest=$Matches[1]
    if ($events[1] -cne "[ATLAS] HOLD_SIGNAL actor=$guest order=HOLD uses=6 changes=1 revision=1" -or
        $events[2] -cne "[ATLAS] HOLD_BEARING actor=$guest direction=n metres=11 party=0 silver=4" -or
        $events[3] -cnotmatch '^\[ATLAS\] HOLD_DISK world=(AtlasQA-[a-f0-9-]{36}) owner=([a-f0-9-]{36}) v=2 revision=1 waiting=true silver=4$'){
        throw 'Missing one-time order, direction or traveller save'
    }
    $save=$Matches[1]
    $owner=$Matches[2]
    if ($owner -ceq $guest -or $events[4] -cnotmatch "^\[ATLAS\] HOLD_LOGIN world=$save silver=4 feet=" -or
        $events[5] -cne "[ATLAS] HOLD_REJOIN actor=$guest revision=1 waiting=true" -or
        $events[6] -cne "[ATLAS] HOLD_SIGNAL actor=$guest order=FOLLOW uses=6 changes=1 revision=1" -or
        $events[7] -cne "[ATLAS] HOLD_PACT actor=$guest revision=2 together=false silver=4" -or
        $events[8] -cne "[ATLAS] HOLD_UNTRACKED actor=$guest revision=2" -or
        $events[9] -cne "[ATLAS] HOLD_PACT actor=$guest revision=3 together=true silver=4" -or
        $events[10] -cnotmatch "^\[ATLAS\] REGIONAL_COMPANION_HOLD_OK actor=$guest owner=$owner revision=3 waitTicks=(\d+) afterLogin=(\d+) walked=([\d.]+) steps=(\d+) party=0 silver=4 natural=true$" -or
        [int]$Matches[1] -lt 100 -or [int]$Matches[2] -lt 40 -or [int]$Matches[2] -ge [int]$Matches[1] -or
        [double]$Matches[3] -lt 5 -or [int]$Matches[4] -lt 15){
        throw 'Lost waiting traveller, walking, farewell or invitation after login'
    }
}

function Assert-SurveyCapeBolts {
    param([string[]]$Section,[string[]]$Order,[string]$RiverShip='',[int]$RiverArrows=0)
    $relay=$RiverShip.Length -gt 0
    $fixture=(!$relay).ToString().ToLowerInvariant()
    $silver=if($relay){2}else{6}
    $claim=if($relay){2}else{0}
    $stock=if($relay){$RiverArrows}else{10}
    $names='cast','ambush','hurt','west','stow','east','clear','turn','mail','back'
    if(!$relay){$names=@('pier')+$names}
    $frames=foreach($k in $names){"regional_bolts_$k"}
    $id='[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}'
    if(!$relay -and (@($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:cape ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_cape_bolts .* mode=SURVIVAL ').Count -ne 1)){
        throw 'Expected one fresh Cape survivor'
    }
    $s=@($Section -cmatch '^\[ATLAS\] (BOLTS_(?!WAIT )[A-Z]+|REGIONAL_CAPE_BOLTS_OK) ')
    if(($Order -join ',') -cne ($frames -join ',') -or $stock -lt 2 -or $stock -gt 12 -or $s.Count -lt 20 -or
        $s[0] -cne "[ATLAS] BOLTS_KIT fixture=$fixture loaded=false wear=0 arrows=$stock silver=$silver river=$claim cape=0" -or
        $s[1] -cnotmatch "^\[ATLAS\] BOLTS_PIER ship=($id) walked=([\d.]+) relay=$($relay.ToString().ToLowerInvariant())$"){
        throw 'Missing crossbow, pictures or embarkation'
    }
    $ship=$Matches[1];$walk=[double]$Matches[2]
    if(($relay -and ($walk -ne 0 -or $ship -cne $RiverShip)) -or (!$relay -and $walk -le 18) -or
        $s[2] -cnotmatch "^\[ATLAS\] BOLTS_CAST ship=$ship crouch=(\d+) silver=$silver$" -or [int]$Matches[1] -lt 5 -or
        $s[3] -cnotmatch "^\[ATLAS\] BOLTS_FORM tick=512 ship=$ship far=($id) west=($id) east=($id) left=($id) right=($id) v=10$"){
        throw 'Missing physical four-ship raid or choice on the bow'
    }
    $ids=@($ship,$Matches[1],$Matches[2],$Matches[3],$Matches[4],$Matches[5])
    if(@($ids|Sort-Object -Unique).Count -ne 6){throw 'Repeated hull or archer'}
    $actor=@('',$ids[4],$ids[5]);$first=0,580,630
    $incoming=@{};$outgoing=@{};$wounded=@{};$struck=@{}
    $count=0,0,0;$mask=0;$retired=0;$charge=0;$aim=0;$last=512
    for($j=4;$j -lt $s.Count-4;$j++){
        $row=$s[$j]
        if($row -cnotmatch '^\[ATLAS\] BOLTS_([A-Z]+) tick=(\d+) lane=([12]) '){throw "Invalid raid event $row"}
        $kind=$Matches[1];$n=[int]$Matches[2];$i=[int]$Matches[3]
        $who=$actor[$i];$want=if($mask -eq 0){1}elseif($mask -eq 1){2}else{0}
        if($n -lt 512 -or $n -ge 912 -or ($kind -ne 'AIM' -and $n -lt $last)){throw 'Invalid raid clock'}
        $last=[Math]::Max($last,$n)
        switch($kind){
            'IN' {
                if($row -cnotmatch " lane=$i actor=$who id=($id)$" -or $n -ne $first[$i]+100*$count[$i] -or
                    $count[$i] -ge 3 -or ($mask -band $i) -or $Matches[1] -in $ids){throw 'Wrong enemy volley'}
                $key=$Matches[1];$ids+=$key;$incoming[$key]=@($i,$n);$count[$i]++
            }
            'HURT' {
                if($row -cnotmatch " lane=$i id=($id) hp=([\d.]+) to=([\d.]+)$" -or
                    [double]$Matches[2] -le [double]$Matches[3] -or [double]$Matches[3] -le 0){throw 'Expected real damage'}
                $key=$Matches[1]
                if(!$incoming.ContainsKey($key) -or $incoming[$key][0] -ne $i -or $wounded.ContainsKey($key) -or
                    $n -le $incoming[$key][1] -or $n-$incoming[$key][1] -gt 16){throw 'Unrelated enemy wound'}
                $wounded[$key]=$true
            }
            'LOAD' {
                if($row -cnotmatch ' n=(\d+) draw=(\d+) left=(\d+)$' -or $i -ne $want -or $charge -ne $outgoing.Count -or
                    [int]$Matches[1] -ne $charge+1 -or [int]$Matches[2] -lt 24 -or [int]$Matches[3] -ne $stock-$charge-1){
                    throw 'Missing draw or incorrect arrow debit'
                }
                $charge++
            }
            'AIM' {
                if($row -cnotmatch " n=$charge target=\(.+\) yaw=[\dEe+.-]+ pitch=[\dEe+.-]+$" -or $i -ne $want -or
                    !$wounded.Count -or $aim+1 -ne $charge){throw 'Unobserved charged right click'}
                $aim++
            }
            'OUT' {
                if($row -cnotmatch " n=$aim id=($id) v=\(.+\)$" -or $i -ne $want -or
                    $outgoing.Count+1 -ne $aim -or $Matches[1] -in $ids){throw 'Unpaid or repeated bolt'}
                $key=$Matches[1];$ids+=$key;$outgoing[$key]=@($i,$n)
            }
            'HIT' {
                $next=$mask -bor $i
                if($row -cnotmatch " mask=$next id=($id) actor=$who wear=$($outgoing.Count)$" -or $i -ne $want){
                    throw 'Incorrect attacker or hit credit'
                }
                $key=$Matches[1]
                if(!$outgoing.ContainsKey($key) -or $outgoing[$key][0] -ne $i -or $struck.ContainsKey($key) -or
                    $n -le $outgoing[$key][1] -or $n-$outgoing[$key][1] -gt 16){throw 'Missing matching bolt'}
                $struck[$key]=$true;$mask=$next
            }
            'RETREAT' {
                if($row -cnotmatch " actor=$who$" -or !($mask -band $i) -or ($retired -band $i)){throw 'Invalid withdrawal'}
                $retired=$retired -bor $i
            }
            default {throw "Unexpected raid event $row"}
        }
    }
    $spent=$outgoing.Count;$left=$stock-$spent;$taken=$wounded.Count
    if($mask -ne 3 -or $retired -ne 3 -or $struck.Count -ne 2 -or $taken -lt 1 -or $spent -ne $aim -or
        $spent -ne $charge -or $spent -gt $stock -or
        $s[-4] -cne "[ATLAS] BOLTS_BREAK tick=912 decks=4 steps=400 mask=3 shots=$spent hurt=$taken" -or
        $s[-3] -cnotmatch "^\[ATLAS\] BOLTS_DOCK ship=$ship tick=2636 metres=([\d.]+) silver=$silver mail=1$" -or
        [Math]::Abs([double]$Matches[1]-952.23) -gt .01 -or
        $s[-2] -cnotmatch "^\[ATLAS\] BOLTS_DISK world=(AtlasQA-$id) ship=$ship silver=$silver mail=1 cape=2 wear=$spent arrows=$left v=6$"){
        throw 'Incomplete exchange, Cape return or compressed prize record'
    }
    $world=$Matches[1]
    $ending=@($Section -cmatch '^\[ATLAS\] (BOLTS_DISK|SOUTH_LOGIN|REGIONAL_CAPE_BOLTS_OK) ')
    if($ending.Count -lt 3 -or $ending[-3] -cne $s[-2] -or
        $ending[-2] -cnotmatch "^\[ATLAS\] SOUTH_LOGIN world=$world silver=$silver feet=\(.+\)$" -or
        $ending[-1] -cne $s[-1] -or
        $s[-1] -cnotmatch "^\[ATLAS\] REGIONAL_CAPE_BOLTS_OK ship=$ship shots=$spent arrows=$left hurt=$taken hits=2 mask=3 mail=1 silver=$silver checks=(\d+) reload=true fixture=$fixture$" -or
        [int]$Matches[1] -lt 60){throw 'Cape armour or carried gear changed on login'}
}
function Assert-SurveyBoltVoyage {
    param([string[]]$Section,[string[]]$Order)
    # Each leg owns one SOUTH_LOGIN and the same hull. Pass each validator
    # only its own events, separated by the live handoff at the bow.
    $edge=@($Section -cmatch '^\[ATLAS\] (SOUTH_LOGIN|REGIONAL_BOLT_PASSAGE_OK|BOLTS_KIT|REGIONAL_CAPE_BOLTS_OK|REGIONAL_BOLT_VOYAGE_OK) ')
    if($Order.Count -ne 46 -or $edge.Count -ne 6 -or
       $edge[0] -cnotmatch '^\[ATLAS\] SOUTH_LOGIN world=(AtlasQA-[a-f0-9-]{36}) silver=2 '){
        throw 'Expected a single two-login South Bay voyage'
    }
    $world=$Matches[1]
    if($edge[1] -cnotmatch '^\[ATLAS\] REGIONAL_BOLT_PASSAGE_OK ship=([a-f0-9-]{36}) owner=([a-f0-9-]{36}) slot=2 left=(\d+) wear=(\d+) .* elapsed=(\d+) game=(\d+) bow=true ' -or
       $edge[2] -cnotlike '* BOLTS_KIT fixture=false *' -or $edge[3] -cnotlike "* SOUTH_LOGIN world=$world silver=2 *"){
        throw 'Expected a live handoff on the same save without the Cape kit'
    }
    $ship=$Matches[1];$owner=$Matches[2];$arrows=[int]$Matches[3];$bow=[int]$Matches[4]
    $elapsed=[long]$Matches[5];$start=[long]$Matches[6]
    $split=[array]::IndexOf($Section,$edge[1])
    Assert-SurveyBoltPassage $Section[0..$split] $Order[0..35] 'regional_bolt_voyage'
    Assert-SurveyCapeBolts $Section[($split+1)..($Section.Count-1)] $Order[36..45] $ship $arrows
    if($edge[4] -cnotmatch "^\[ATLAS\] REGIONAL_CAPE_BOLTS_OK ship=$ship shots=(\d+) arrows=(\d+) "){
        throw 'Missing seaward shots'
    }
    $used=[int]$Matches[1];$left=[int]$Matches[2]
    if($bow+$used+$left -ne 12 -or
       $edge[5] -cnotmatch "^\[ATLAS\] REGIONAL_BOLT_VOYAGE_OK world=$world ship=$ship owner=$owner bow=$bow crossbow=$used arrows=$left mail=1 silver=2 retries=(\d+) game=(\d+) elapsed=$elapsed fixture=false$" -or
       [int]$Matches[1] -lt 2 -or [long]$Matches[2] -lt $start+2636){
        throw 'Changed passenger, cargo, clock or duplicate prize at the Cape'
    }
}
function Assert-SurveyBoltPassage {
    param([string[]]$Section,[string[]]$Order,[string]$Journey='regional_bolt_passage')
    Assert-SurveyRiverDuel $Section $Order[0..14] $Journey
    $names='vine','bed1','wake1','arch1','bed2','wake2','arch2','spindle',
           'west','bed3','wake3','arch3','ferry','cape','bed4','wake4','salt','bed5','wake5','haven','bow'
    $frames=@($names|ForEach-Object {"regional_bolt_passage_$_"})
    $receipt=@($Section -cmatch '^\[ATLAS\] DUEL_FILE ')
    $r=@($Section -cmatch '^\[ATLAS\] (BOLT_PASS_(START|CAST|MARK|REST|MOOR)|REGIONAL_BOLT_PASSAGE_OK) ')
    if($Order.Count -ne 36 -or ($Order[15..35] -join ',') -cne ($frames -join ',') -or
            $receipt.Count -ne 1 -or $r.Count -ne 17 -or
            $receipt[0] -cnotmatch '^\[ATLAS\] DUEL_FILE ship=([a-f0-9-]{36}) tick=4689 wear=(\d+) arrows=(\d+) silver=2 crossbow=1 claim=2 v=3$'){
        throw 'No verified South Bay bow or return ticket'
    }
    $ship=$Matches[1];$wear=[int]$Matches[2];$left=[int]$Matches[3]
    if ($left -lt 2 -or $left+$wear -ne 12 -or
            $r[0] -cnotmatch "^\[ATLAS\] BOLT_PASS_START ship=$ship owner=([a-f0-9-]{36}) tick=4689 slot=2 left=$left wear=$wear silver=2 game=(\d+)$"){
        throw 'Prize did not reach the downstream departure'
    }
    $owner=$Matches[1];$origin=[long]$Matches[2]
    $hold=112,8892,112,112,14426
    $wake=8452,15571,5375,13996,16118
    $mark=8692,15811,5615,14236
    $last=16522,6383,16478
    $legStops=2,3,5
    $i=1;$passed=0;$elapsed=0;$warm=0;$length=0
    for($leg=1;$leg -le 3;$leg++){
        if($r[$i++] -cnotmatch "^\[ATLAS\] BOLT_PASS_CAST leg=$leg tick=[01] crouch=(\d+) ship=$ship$" -or [int]$Matches[1] -lt 5){
            throw "Missing downstream ticket for leg $leg"
        }
        while($passed -lt $legStops[$leg-1]){
            $n=$passed+1
            if($r[$i++] -cnotmatch "^\[ATLAS\] BOLT_PASS_REST n=$n leg=$leg from=(\d+) to=$($wake[$passed]) elapsed=(\d+) warm=(\d+) ship=$ship$"){
                throw "Lost the berth on rest $n"
            }
            $from=[int]$Matches[1];$clock=[int]$Matches[2];$age=[int]$Matches[3]
            $elapsed+=$wake[$passed]-$from
            $warm+=$age
            if($from -lt $hold[$passed] -or $from -gt $hold[$passed]+15 -or $age -lt 49 -or $age -gt 650 -or $elapsed -ne $clock){
                throw "Incorrect rest or clock change at $n"
            }
            if($passed -lt 4){
                if($r[$i++] -cnotmatch "^\[ATLAS\] BOLT_PASS_MARK n=$n leg=$leg tick=$($mark[$passed]) deck=(\d+) ship=$ship$" -or
                        ($passed -lt 3 -and [int]$Matches[1] -lt 87) -or ($passed -eq 3 -and [int]$Matches[1] -ne 0)){
                    throw "Missed physical landmark $n"
                }
            }
            $passed++
        }
        $end=$last[$leg-1]
        $length+=$end
        $physical=$length-$elapsed
        if($r[$i++] -cne "[ATLAS] BOLT_PASS_MOOR leg=$leg tick=$end elapsed=$elapsed physical=$physical left=$left ship=$ship"){
            throw "Wrong ship, clock or arrows at landing $leg"
        }
    }
    if($i -ne 16 -or $physical -lt 3525 -or $physical -gt 3600 -or
            $r[$i] -cnotmatch "^\[ATLAS\] REGIONAL_BOLT_PASSAGE_OK ship=$ship owner=$owner slot=2 left=$left wear=$wear silver=2 keys=18 rests=5 marks=4 physical=$physical elapsed=$elapsed game=(\d+) bow=true feet=\(" -or
            [long]$Matches[1] -lt $origin+$physical+$warm){
        throw 'Original loaded inventory, daylight or packet was lost before the Cape'
    }
}
function Assert-SurveyRiverDuel {
    param([string[]]$Section,[string[]]$Order,[string]$Journey='regional_river_duel')
    $ship=Assert-SurveyBayBow $Section $Order[0..5] $Journey
    $frames=foreach($n in 'cast','rival','hurt','draw','one','stow','arch','prize','back'){"regional_duel_$n"}
    $s=@($Section -cmatch '^\[ATLAS\] (DUEL_(CAST|SIGHT|VOLLEY|INJURY|DRAW|ARROW|HIT|STOW|ARCH|BERTH|FILE)|SOUTH_LOGIN|REGIONAL_RIVER_DUEL_OK) ')
    $id='[a-f0-9-]{36}'
    if ($Order.Count -ne 15 -or ($Order[6..14] -join ',') -cne ($frames -join ',') -or $s.Count -lt 16 -or
        $s[0] -cnotmatch "^\[ATLAS\] DUEL_CAST ship=$ship crouch=(\d+) silver=2$" -or [int]$Matches[1] -lt 5 -or
        $s[1] -cnotmatch "^\[ATLAS\] DUEL_SIGHT tick=4052 ship=$ship rival=($id) actor=($id) at=\("){
        throw 'Missing voluntary river patrol or east archer'
    }
    $wing=$Matches[1];$foe=$Matches[2]
    if ($wing -eq $ship -or $foe -eq $ship -or $wing -eq $foe){throw 'Indistinct duel participants'}
    $hostile=@();$hurt=@();$fired=@();$struck=@();$drawn=0;$last=4052
    for($i=2;$i -lt $s.Count-6;$i++){
        $row=$s[$i]
        if ($row -cmatch "^\[ATLAS\] DUEL_VOLLEY tick=(\d+) actor=$foe id=($id) origin=\(.+ v=\("){
            $n=[int]$Matches[1];$arrow=$Matches[2]
            if ($hostile.Count -ge 3 -or $n -ne (4110,4188,4266)[$hostile.Count] -or $arrow -in ($hostile+$fired)){
                throw 'Wrong hostile volley'
            }
            $hostile+=$arrow
        }elseif ($row -cmatch "^\[ATLAS\] DUEL_INJURY tick=(\d+) actor=$foe id=($id) before=([\d.]+) after=([\d.]+) feet=\("){
            $n=[int]$Matches[1];$arrow=$Matches[2];$old=[double]$Matches[3];$hp=[double]$Matches[4]
            if ($arrow -notin $hostile -or $arrow -in $hurt -or $hp -le 0 -or $hp -ge $old -or
                    (!$hurt.Count -and ($n -le 4110 -or $n -gt 4124 -or $arrow -ne $hostile[0] -or $old -ne 20))){
                throw 'Missing actual first arrow damage'
            }
            $hurt+=$arrow
        }elseif ($row -cmatch '^\[ATLAS\] DUEL_DRAW tick=(\d+) n=(\d+) target=\(.+ shooter=\(.+ yaw=.+ pitch='){
            $n=[int]$Matches[1]
            if (!$hurt.Count -or $drawn -ne $fired.Count -or [int]$Matches[2] -ne $drawn+1){throw 'Unobserved bow use'}
            $drawn++
        }elseif ($row -cmatch "^\[ATLAS\] DUEL_ARROW tick=(\d+) n=(\d+) draw=(\d+) id=($id) origin=\(.+ v=\("){
            $n=[int]$Matches[1];$arrow=$Matches[4]
            if ($drawn -ne $fired.Count+1 -or [int]$Matches[2] -ne $drawn -or [int]$Matches[3] -lt 18 -or
                    $arrow -in ($hostile+$fired)){throw 'Uncharged or duplicate arrow'}
            $fired+=$arrow
        }elseif ($row -cmatch "^\[ATLAS\] DUEL_HIT tick=(\d+) wounds=(\d+) wear=(\d+) id=($id) rival=$wing moving=true at=\(.+ feet=\("){
            $n=[int]$Matches[1];$arrow=$Matches[4]
            if ([int]$Matches[2] -ne $struck.Count+1 -or [int]$Matches[3] -ne $fired.Count -or
                    $arrow -notin $fired -or $arrow -in $struck){throw 'Invalid moving target credit'}
            $struck+=$arrow
        }else{throw "Unexpected river patrol event $row"}
        if ($n -gt 4300 -or ($n -lt $last -and $row -cnotmatch 'DUEL_DRAW ')){throw 'Discontinuous patrol clock'}
        $last=[Math]::Max($last,$n)
    }
    if ($s[-6] -cmatch '^\[ATLAS\] DUEL_ARCH ' -and $s[-5] -cmatch '^\[ATLAS\] DUEL_STOW '){
        $s[-5],$s[-6]=$s[-6],$s[-5]
    }
    $used=$fired.Count;$left=12-$used
    if ($struck.Count -ne 2 -or !$hurt.Count -or $used -ne $drawn -or $used -gt 12 -or
        $s[-6] -cnotmatch "^\[ATLAS\] DUEL_STOW tick=(\d+) actor=$foe at=\(" -or [int]$Matches[1] -le $last -or
        $s[-5] -cnotmatch "^\[ATLAS\] DUEL_ARCH tick=4300 wounds=2 arrows=$used volleys=$($hostile.Count)$" -or
        $s[-4] -cnotmatch "^\[ATLAS\] DUEL_BERTH ship=$ship tick=(\d+) metres=([\d.]+) silver=2 crossbow=1$" -or
        [int]$Matches[1] -ne 4689 -or [double]$Matches[2] -le 1650){
        throw 'Missing withdrawal, crossing, or single prize'
    }
    $end=$Matches[1]
    if ($s[-3] -cne "[ATLAS] DUEL_FILE ship=$ship tick=$end wear=$used arrows=$left silver=2 crossbow=1 claim=2 v=3" -or
        $s[-2] -cnotmatch "^\[ATLAS\] SOUTH_LOGIN world=AtlasQA-$id silver=2 feet=\(" -or
        $s[-1] -cnotmatch "^\[ATLAS\] REGIONAL_RIVER_DUEL_OK ship=$ship shots=$used left=$left wounds=2 taken=$($hurt.Count) silver=2 crossbow=1 rechecked=(\d+) reload=true$" -or
        [int]$Matches[1] -lt 40){throw 'River prize did not survive a save and login'}
}
function Assert-SurveyBayBow {
    param([string[]]$Section,[string[]]$Order,[string]$Journey='regional_bay_bow')
    $frames=foreach($n in 'stall','arrows','offer','paid','pier','deck'){"regional_bay_bow_$n"}
    $events=@($Section -cmatch '^\[ATLAS\] (BAY_KIT_(STALL|TOUCH)|REGIONAL_BAY_BOW_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $events.Count -ne 6 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:southbay ').Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Journey .* mode=SURVIVAL ").Count -ne 1 -or
        $events[0] -cnotmatch '^\[ATLAS\] BAY_KIT_STALL ship=([a-f0-9-]{36}) silver=6 protected=true$'){
        throw 'Missing South Bay start, original packet, or stall'
    }
    $ship=$Matches[1]
    if ($events[1] -cne '[ATLAS] BAY_KIT_TOUCH n=1 shift=false reply=arrows silver=6 bows=0 arrows=0' -or
        $events[2] -cne '[ATLAS] BAY_KIT_TOUCH n=2 shift=true reply=first silver=6 bows=0 arrows=0' -or
        $events[3] -cne '[ATLAS] BAY_KIT_TOUCH n=3 shift=false reply=bow silver=6 bows=0 arrows=0' -or
        $events[4] -cne '[ATLAS] BAY_KIT_TOUCH n=4 shift=true reply=paid silver=2 bows=1 arrows=12' -or
        $events[5] -cnotmatch "^\[ATLAS\] REGIONAL_BAY_BOW_OK ship=$ship silver=2 bow=1 arrows=12 grams=1800 aboard=true fore=true tick=0 fixture=false walked=([\d.]+)$" -or
        [double]$Matches[1] -le 21 -or [double]$Matches[1] -ge 30){
        throw 'Wrong counter, duplicate purchase, incorrect pack or interrupted boarding'
    }
    return $ship
}
function Assert-SurveyCapeBow {
    param([string[]]$Section,[string[]]$Order,[string]$Journey='regional_cape_bow')
    $frames=foreach($n in 'stall','arrows','offer','paid','pier','deck'){"regional_cape_bow_$n"}
    $events=@($Section -cmatch '^\[ATLAS\] (CAPE_KIT_(STALL|TOUCH)|REGIONAL_CAPE_BOW_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or $events.Count -ne 6 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:cape ').Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Journey .* mode=SURVIVAL ").Count -ne 1 -or
        $events[0] -cnotmatch '^\[ATLAS\] CAPE_KIT_STALL ship=([a-f0-9-]{36}) silver=6 protected=true$'){
        throw 'Missing Cape start, original packet, or stall'
    }
    $ship=$Matches[1]
    if ($events[1] -cne '[ATLAS] CAPE_KIT_TOUCH n=1 shift=false reply=arrows silver=6 bows=0 arrows=0' -or
        $events[2] -cne '[ATLAS] CAPE_KIT_TOUCH n=2 shift=true reply=first silver=6 bows=0 arrows=0' -or
        $events[3] -cne '[ATLAS] CAPE_KIT_TOUCH n=3 shift=false reply=bow silver=6 bows=0 arrows=0' -or
        $events[4] -cne '[ATLAS] CAPE_KIT_TOUCH n=4 shift=true reply=paid silver=2 bows=1 arrows=12' -or
        $events[5] -cnotmatch "^\[ATLAS\] REGIONAL_CAPE_BOW_OK ship=$ship silver=2 bow=1 arrows=12 grams=1800 aboard=true tick=0 fixture=false walked=([\d.]+)$" -or
        [double]$Matches[1] -le 31 -or [double]$Matches[1] -ge 42){
        throw 'Wrong counter, duplicate purchase, incorrect pack or interrupted boarding'
    }
}
function Assert-SurveyCapeShoot {
    param([string[]]$Section,[string[]]$Order,[string]$Journey='regional_cape_shoot')
    Assert-SurveyCapeBow $Section $Order[0..5] $Journey
    $frames=foreach($n in 'sail','west','one','still','back','east','both','clear','dock'){"regional_shoot_$n"}
    $events=@($Section -cmatch '^\[ATLAS\] (SHOOT_(TARGET|FILE|BACK)|REGIONAL_SHOOT_OK) ')
    $arrows=@($Section -cmatch '^\[ATLAS\] SHOOT_ARROW ')
    if($Order.Count -ne 15 -or ($Order[6..14] -join ',') -cne ($frames -join ',') -or
        $events.Count -ne 5 -or $arrows.Count -lt 2 -or $arrows.Count -gt 12 -or
        @($Section -cmatch '^\[ATLAS\] SHOOT_DRAW ').Count -ne $arrows.Count -or
        $events[0] -cnotmatch '^\[ATLAS\] SHOOT_TARGET lane=1 tick=(\d+) wear=(\d+) marks=1 ship=([a-f0-9-]{36})$'){
        throw 'Expected moving western mark from a purchased bow'
    }
    $west=[int]$Matches[1];$used=[int]$Matches[2];$id=$Matches[3]
    if($west -lt 512 -or $used -lt 1 -or $arrows.Count -le $used -or
        @($Section -cmatch "^\[ATLAS\] CAPE_KIT_STALL ship=$id ").Count -ne 1 -or
        $events[1] -cne "[ATLAS] SHOOT_FILE marks=1 wear=$used arrows=$(12-$used)" -or
        $events[2] -cnotmatch "^\[ATLAS\] SHOOT_BACK tick=(\d+) marks=1 wear=$used ship=$id$"){
        throw 'Missing first score after closing the world'
    }
    $anchor=[int]$Matches[1];$total=$arrows.Count
    if($anchor -le $west -or $events[3] -cnotmatch "^\[ATLAS\] SHOOT_TARGET lane=2 tick=(\d+) wear=$total marks=3 ship=$id$" -or
        [int]$Matches[1] -le $anchor -or [int]$Matches[1] -ge 912 -or
        $events[4] -cne "[ATLAS] REGIONAL_SHOOT_OK ship=$id arrows=$total left=$(12-$total) marks=3 moving=true reload=true dock=true silver=2"){
        throw 'Expected a moving eastern mark before disbanding and returning'
    }
}
function Assert-SurveyCapeGuard {
    param([string[]]$Section,[string[]]$Order)
    Assert-SurveyCapeShoot $Section $Order[0..14] 'regional_cape_guard'
    $names='ready,draw,air,back,west_hit,east_draw,east_hit,lost,again,west,left,east,right,won'
    $frames=foreach($n in $names.Split(',')){"regional_guard_$n"}
    $events=@($Section -cmatch '^\[ATLAS\] (GUARD_(BEGIN|DRAW|DISK|BACK|HIT|HOME|INTERCEPT)|REGIONAL_GUARD_OK) ')
    $arrows=@($Section -cmatch '^\[ATLAS\] GUARD_ARROW ')
    if($Order.Count -ne 29 -or ($Order[15..28] -join ',') -cne ($frames -join ',') -or
            $events.Count -ne 12 -or $arrows.Count -lt 2 -or
            $events[0] -cnotmatch '^\[ATLAS\] GUARD_BEGIN ship=([a-f0-9-]{36}) wear=(\d+)$'){
        throw 'Expected a qualified sailor to depart twice'
    }
    $id=$Matches[1];$used=[int]$Matches[2]
    if($used -lt 2 -or $used -ne @($Section -cmatch '^\[ATLAS\] SHOOT_ARROW ').Count -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_SHOOT_OK ship=$id arrows=$used ").Count -ne 1 -or
            $events[1] -cnotmatch '^\[ATLAS\] GUARD_DRAW lane=1 tick=640 actor=[a-f0-9-]{36}$' -or
            $events[2] -cnotmatch "^\[ATLAS\] GUARD_DISK tick=(\d+) phase=(\d+) wear=$used shield=0$"){
        throw 'Missing archer or frozen practice bolt'
    }
    $n=[int]$Matches[1];$phase=[int]$Matches[2]
    if($n -ne 652+$phase -or $phase -lt 0 -or $phase -ge 12 -or
            $events[3] -cne "[ATLAS] GUARD_BACK tick=$n phase=$phase ship=$id" -or
            $events[4] -cne "[ATLAS] GUARD_HIT lane=1 tick=664 wear=$used" -or
            $events[5] -cnotmatch '^\[ATLAS\] GUARD_DRAW lane=2 tick=815 actor=[a-f0-9-]{36}$' -or
            $events[6] -cne "[ATLAS] GUARD_HIT lane=2 tick=839 wear=$used" -or
            $events[7] -cne "[ATLAS] GUARD_HOME run=1 marks=0 shield=0 wear=$used" -or
            $events[8] -cnotmatch '^\[ATLAS\] GUARD_INTERCEPT lane=1 tick=(\d+) wear=(\d+)$'){
        throw 'Changed bolt clock, false prize or missing interception'
    }
    $west=[int]$Matches[1];$bill=[int]$Matches[2];$total=$used+$arrows.Count
    if($west -lt 512 -or $west -ge 652 -or $bill -le $used -or $bill -ge $total -or $total -gt 12 -or
            $events[9] -cnotmatch "^\[ATLAS\] GUARD_INTERCEPT lane=2 tick=(\d+) wear=$total$" -or
            [int]$Matches[1] -lt 687 -or [int]$Matches[1] -ge 827 -or
            $events[10] -cne "[ATLAS] GUARD_HOME run=2 marks=3 shield=1 wear=$total" -or
            $events[11] -cne "[ATLAS] REGIONAL_GUARD_OK ship=$id runs=2 hits=2 saved=2 shield=1 silver=2 wear=$total left=$(12-$total) reload=true fixture=false"){
        throw 'Missing second run or shield'
    }
}
function Assert-SurveyDelta {
    param([string[]]$Section,[string[]]$Order,[bool]$Up)
    $direction=if($Up){'up'}else{'down'}
    $start=if($Up){'cape'}else{'spindle'}
    $flag=$Up.ToString().ToLowerInvariant()
    $cast=if($Up){'CAST'}else{'DOWNRIVER'}
    $names=if($Up){
        'pier,cast1,sea,bed1,wake1,rejoin,ferry,jetty,road,back,cast2,arch,bed2,wake2,destination,shore'
    }else{
        'pier,cast1,bed1,wake1,rejoin,arch,ferry,cast2,bed2,wake2,sea,destination,shore,lookout'
    }
    $frames=foreach($n in $names.Split(',')){"regional_delta_$($direction)_$n"}
    $events=@($Section -cmatch '^\[ATLAS\] (DELTA_(PIER|KEY|CAST|HOLD|WAKE|DISK|REJOIN|SALT|SEA|ARCH|BERTH|OFF|WALK)|SOUTH_LOGIN|REGIONAL_DELTA_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or
        @($Section -cmatch "^\[ATLAS\] PRESET confirmed=crownatlas:$start ").Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=regional_delta_$direction .* mode=SURVIVAL ").Count -ne 1 -or
        $events[0] -cnotmatch "^\[ATLAS\] DELTA_PIER ship=([a-f0-9-]{36}) owner=([a-f0-9-]{36}) up=$flag silver=6$"){
        throw 'Wrong estuary departure, passenger or pictures'
    }
    $ship=$Matches[1]
    $owner=$Matches[2]
    $i=1
    $elapsed=0
    $total=0
    $old=0
    foreach($leg in 1,2){
        $cape=($leg -eq 1) -eq $Up
        $mark=if($cape){if($Up){312}else{14236}}else{if($Up){1061}else{5615}}
        $last=if($cape){if($Up){14685}else{16478}}else{if($Up){6697}else{6383}}
        $plan=if($Up){$mark+190}else{112}
        $wake=if($Up){$last-360}else{$mark-240}
        $key=4*$leg-3
        if ($events[$i++] -cne "[ATLAS] DELTA_KEY n=$key order=$cast tick=$old" -or
            $events[$i++] -cnotmatch "^\[ATLAS\] DELTA_CAST ship=$ship leg=$leg up=$flag tick=[01]$"){
            throw "Wrong packet cast-off $leg"
        }
        if($Up -and $cape){
            if($events[$i++] -cne "[ATLAS] DELTA_SALT ship=$ship tick=144 water=true" -or
               $events[$i++] -cnotmatch "^\[ATLAS\] DELTA_SEA ship=$ship tick=$mark feet="){throw 'Missed sea approach'}
        }elseif($Up -and $events[$i++] -cnotmatch "^\[ATLAS\] DELTA_ARCH ship=$ship tick=$mark deck=(8[7-9]|9[0-6]) feet="){
            throw 'No upstream bridge'
        }
        if($events[$i++] -cnotmatch "^\[ATLAS\] DELTA_KEY n=$($key+1) order=HOLD tick=(\d+)$"){throw 'No anchor input'}
        $asked=[int]$Matches[1]
        if ($asked -lt $plan -or $asked -gt ($plan+14) -or
            $events[$i++] -cnotmatch "^\[ATLAS\] DELTA_HOLD leg=$leg tick=(\d+) wake=$wake$"){
            throw 'Wrong passage offer'
        }
        $held=[int]$Matches[1]
        $elapsed+=$wake-$held
        if ($held -lt $asked -or $held -gt ($plan+15) -or
            $events[$i++] -cne "[ATLAS] DELTA_KEY n=$($key+2) order=REST_EVENT tick=$held" -or
            $events[$i++] -cnotmatch "^\[ATLAS\] DELTA_WAKE leg=$leg from=$held to=$wake elapsed=$elapsed warm=(\d+)$" -or
            [int]$Matches[1] -lt 49 -or [int]$Matches[1] -gt 650){
            throw 'Wrong elapsed time or bunk cycle'
        }
        if($leg -eq 1){
            if($events[$i++] -cnotmatch "^\[ATLAS\] DELTA_DISK world=(AtlasQA-[a-f0-9-]{36}) ship=$ship owner=$owner tick=$wake elapsed=$elapsed v=6 state=STOPPED$"){
                throw 'Missing v6 anchor receipt'
            }
            $world=$Matches[1]
            if($events[$i++] -cnotmatch "^\[ATLAS\] SOUTH_LOGIN world=$world silver=6 feet=" -or
               $events[$i++] -cne "[ATLAS] DELTA_REJOIN ship=$ship owner=$owner tick=$wake elapsed=$elapsed"){
                throw 'Changed berth on login'
            }
        }
        if($events[$i++] -cne "[ATLAS] DELTA_KEY n=$($key+3) order=RESUME tick=$wake"){throw 'Missing resume'}
        if(!$Up -and $cape){
            if($events[$i++] -cne "[ATLAS] DELTA_SALT ship=$ship tick=14080 water=true" -or
               $events[$i++] -cnotmatch "^\[ATLAS\] DELTA_SEA ship=$ship tick=$mark feet="){throw 'Missed open sea'}
        }elseif(!$Up -and $events[$i++] -cnotmatch "^\[ATLAS\] DELTA_ARCH ship=$ship tick=$mark deck=(8[7-9]|9[0-6]) feet="){
            throw 'No downstream bridge'
        }
        $total+=$last
        $old=$last
        if($events[$i++] -cne "[ATLAS] DELTA_BERTH ship=$ship leg=$leg tick=$last physical=$($total-$elapsed) elapsed=$elapsed"){
            throw 'Arrival and voyage clocks disagree'
        }
        if($Up -or $leg -eq 2){
            if($events[$i++] -cnotmatch "^\[ATLAS\] DELTA_OFF ship=$ship leg=$leg feet="){throw 'No dry landing'}
        }
        if($leg -eq 1 -and $Up){
            foreach($dest in 'KING','FERRY'){
                if($events[$i++] -cnotmatch "^\[ATLAS\] DELTA_WALK to=$dest metres=([\d.]+) feet=" -or
                   [double]$Matches[1] -le 255 -or [double]$Matches[1] -ge 290){throw "Missing west ferry walk $dest"}
            }
        }
    }
    if(!$Up -and ($events[$i++] -cnotmatch '^\[ATLAS\] DELTA_WALK to=LOOKOUT metres=([\d.]+) feet=' -or
            [double]$Matches[1] -le 87 -or [double]$Matches[1] -ge 91)){throw 'Missing headland walk'}
    if($events.Count -ne ($i+1) -or $ship -ceq $owner -or
       $events[$i] -cnotmatch "^\[ATLAS\] REGIONAL_DELTA_OK ship=$ship owner=$owner up=$flag keys=8 rests=2 saved=true dry=true physical=$($total-$elapsed) elapsed=$elapsed silver=6 clock=true feet="){
        throw 'Incomplete delta journey or repeated leg'
    }
}
function Assert-SurveyCanvas {
    param([string]$Name,[string[]]$Section,[string[]]$Order,[switch]$Rally)
    $drop=$Name -ceq 'regional_canvas_drop'
    $view=if($Rally){'regional_rally'}else{$Name}
    $frames=if($drop){'quay','deliver','duplicate','board','ride','arrive'}else{
        'desk','road','reed','change','alley','ticket','coast','harbour','take','return','again','pack'
    }
    $expected=@($frames | ForEach-Object {"$($Name)_$_"})
    if (($Order -join ',') -cne ($expected -join ',') -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$view .* mode=SURVIVAL ").Count -ne 1){
        throw 'Missing canvas handoff frames or original survival spawn'
    }
    $rows=@($Section -cmatch '^\[ATLAS\] (EAST_TICKET|EAST_LAND|REGIONAL_EAST_COACH_OK|SPINDLE_WALK_OK|CANVAS_(FIXTURE|CHANGE|WALK|PAID|TICKET|DISTANCE|RIDE_OK)|REGIONAL_CANVAS_OK) ')
    if(!$drop){
        if($rows.Count -ne 9 -or
                $rows[0] -cnotmatch '^\[ATLAS\] EAST_TICKET from=0 to=3 price=1 purse=6( |$)' -or
                $rows[1] -cnotmatch '^\[ATLAS\] EAST_LAND town=3 silver=5( |$)' -or
                $rows[2] -cnotmatch '^\[ATLAS\] EAST_TICKET from=3 to=158 price=2 purse=5( |$)' -or
                $rows[3] -cnotmatch '^\[ATLAS\] EAST_LAND town=158 silver=3( |$)' -or
                $rows[4] -cnotmatch '^\[ATLAS\] REGIONAL_EAST_COACH_OK rides=2 arrivals=2 silver=3 fares=1,2 guide=true alley=true fixture=false ghost=false reset=false ' -or
                $rows[5] -cne '[ATLAS] CANVAS_CHANGE actor=coach/158/3 n=1 grams=4000 silver=3' -or
                $rows[6] -cne '[ATLAS] CANVAS_CHANGE actor=coach/158/3 n=2 grams=0 silver=3' -or
                $rows[7] -cne '[ATLAS] CANVAS_CHANGE actor=coach/158/3 n=3 grams=4000 silver=3' -or
                $rows[8] -cne '[ATLAS] REGIONAL_CANVAS_OK drop=false fixture=false silver=3 grams=4000 actions=3 crossing=false'){
            throw 'Expected two actual fares and one outstanding roll after a free return'
        }
        return
    }
    $fare='from=107 to=115 fare=4 silver=4 metres=2372'
    if($rows.Count -ne 9 -or @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:spindle ').Count -ne 1 -or
            $rows[0] -cne '[ATLAS] CANVAS_FIXTURE destination=107 fares=1,2 silver=3 grams=4000 crossing=false' -or
            $rows[1] -cnotmatch '^\[ATLAS\] SPINDLE_WALK_OK toPier=false signs=9 metres=' -or
            $rows[2] -cnotmatch '^\[ATLAS\] CANVAS_WALK metres=([\d.]+) silver=3 grams=4000$' -or
            [double]$Matches[1] -le 330 -or [double]$Matches[1] -ge 360 -or
            $rows[3] -cne '[ATLAS] CANVAS_CHANGE actor=coach/107/115 n=1 grams=0 silver=8' -or
            $rows[4] -cne '[ATLAS] CANVAS_PAID silver=8 repeat=false coach=true' -or
            $rows[5] -cne '[ATLAS] CANVAS_TICKET from=107 to=115 fare=4 silver=8 metres=2372' -or
            $rows[6] -cnotmatch "^\[ATLAS\] CANVAS_DISTANCE $fare ticks=(\d+) peak=[\d.]+ feet=" -or
            [int]$Matches[1] -lt 4744){throw 'Missing declared destination fixture, payment, slope or real seat'}
    $ticks=$Matches[1]
    if($rows[7] -cne "[ATLAS] CANVAS_RIDE_OK $fare active=false return=true ghost=false fixture=false ticks=$ticks" -or
            $rows[8] -cne '[ATLAS] REGIONAL_CANVAS_OK drop=true fixture=true silver=4 grams=0 actions=1 crossing=false'){
        throw 'Missing completed paid ride or incorrect balance after handover'
    }
}
function Assert-SurveyRally {
    param([string]$Name,[string[]]$Section,[string[]]$Order)
    $full=$Name -ceq 'regional_rally_relay'
    $through=$full.ToString().ToLowerInvariant()
    $start=if($full){49}else{6}
    $frames='west','ask','take','east','seed_board','seed_ride','seed_arrive','deliver','change',
        'ford_board','ford_ride','ford_arrive','news','south','watch'
    $expected=@($frames | ForEach-Object {"regional_rally_$_"})
    $r=@($Section -cmatch '^\[ATLAS\] (RALLY_(START|CHOICE|TAKE|PAID|NEWS|SOUTH|(SEED|FORD)_(TICKET|DISTANCE|RIDE_OK))|REGIONAL_RALLY_OK) ')
    if($Order.Count -ne $start+15 -or ($Order[$start..($start+14)] -join ',') -cne ($expected -join ',') -or
        $r.Count -ne 13 -or $r[0] -cnotmatch "^\[ATLAS\] RALLY_START through=$through owner=([a-f0-9-]{36}) revision=2 silver=4 elapsed=(\d+) tick=(\d+)$"){
        throw 'Missing the original four-silver passenger or an onward stage'
    }
    $passenger=$Matches[1];$elapsed=[long]$Matches[2];$at=[long]$Matches[3]
    if($full){
        Assert-SurveyCanvasRelay $Section $Order[0..48] -Rally
        if($elapsed -le 0 -or @($Section -cmatch "^\[ATLAS\] REGIONAL_CANVAS_FINISH_OK .* owner=$passenger .* elapsed=$elapsed time=$at fixture=false$").Count -ne 1){
            throw 'Crew, clock or customer changed between the canvas and seed routes'
        }
    }else{
        Assert-SurveyCanvas 'regional_canvas_drop' $Section $Order[0..5] -Rally
        if($elapsed -ne 0){throw 'An isolated drop must not have a real lake passage'}
    }
    if($r[1] -cne '[ATLAS] RALLY_CHOICE at=115 silver=4 onward=6 short=2 pay=7 kg=6 east=true market=true' -or
       $r[2] -cnotmatch '^\[ATLAS\] RALLY_TAKE silver=4 grams=6000 day=(\d+)$' -or [long]$Matches[1] -le $at+$elapsed -or
       $r[6] -cne '[ATLAS] RALLY_PAID at=123 silver=8 grams=0 revision=4 duplicate=false'){
        throw 'Incorrect market directions, weight, price or custody'
    }
    $travel=0
    foreach($i in 3,7){
        if($i -eq 3){
            $tag='RALLY_SEED';$leg='from=115 to=123 fare=3';$before=4;$after=1;$dist=1573;$back='false'
        }else{
            $tag='RALLY_FORD';$leg='from=123 to=134 fare=3';$before=8;$after=5;$dist=2370;$back='true'
        }
        $result="$leg silver=$after metres=$dist"
        if($r[$i] -cne "[ATLAS] $($tag)_TICKET $leg silver=$before metres=$dist" -or
           $r[$i+1] -cnotmatch "^\[ATLAS\] $($tag)_DISTANCE $result ticks=(\d+) peak=[\d.]+ feet=" -or
           [int]$Matches[1] -lt 2*$dist){throw "Missing actual journey $leg"}
        $ticks=[int]$Matches[1];$travel+=$ticks
        if($r[$i+2] -cne "[ATLAS] $($tag)_RIDE_OK $result active=false return=$back ghost=false fixture=false ticks=$ticks"){
            throw "Unexpected return fare or passenger $leg"
        }
    }
    if($r[10] -cnotmatch '^\[ATLAS\] RALLY_NEWS silver=5 west=[23] south=[34] key=journey\.crownatlas\.sand\.news\.(march|muster|battle|wheat|copper|draw)$' -or
       $r[11] -cnotmatch '^\[ATLAS\] RALLY_SOUTH to=135 silver=5 fare=[34] canRide=true bought=false$' -or
       $r[12] -cnotmatch "^\[ATLAS\] REGIONAL_RALLY_OK through=$through owner=$passenger silver=5 grams=0 revision=4 flags=2 civilian=true walked=([\d.]+) elapsed=$elapsed ticks=(\d+) time=(\d+)$" -or
       [double]$Matches[1] -le 940 -or [long]$Matches[2] -le $travel -or [long]$Matches[3] -ne $at+[long]$Matches[2]){
        throw 'Incorrect news, onward terms, civilian status, walk or clock'
    }
}
function Assert-SurveyCoachHorse {
    param([string[]]$Section,[string]$Deed)
    $rows=@($Section -cmatch '^\[ATLAS\] (LEAD_(EARNED|LOAD|START|STOP|DISK|LOGIN|REJOIN|PARK)|REGIONAL_COACH_HORSE_OK) ')
    if ($rows.Count -ne 11 -or
        @($Section -cmatch '^\[ATLAS\] .*(_FIXTURE|WORKS_CLOCK) ').Count -or
        $rows[0] -cnotmatch " LEAD_EARNED silver=7 horse=$Deed feet=" -or
        $rows[1] -cne "[ATLAS] LEAD_LOAD horse=$Deed feed=1 silver=7" -or
        $rows[2] -cnotmatch " LEAD_START from=0 to=1 silver=4 horse=$Deed feet=" -or
        $rows[3] -cnotmatch " LEAD_STOP leg=1 left=false horse=$Deed coach=606\.\d+ hoof=60[2-9]\.\d+ feet=" -or
        $rows[4] -cnotmatch " LEAD_DISK world=(AtlasQA-[a-f0-9-]{36}) horse=$Deed silver=4 feed=1$") {
        throw 'Missing northbound wagon, real horse, weight or saved charge'
    }
    $world=$Matches[1]
    if (@($Section -cmatch "^\[ATLAS\] SADDLE_DISK world=$world silver=0 ").Count -ne 1 -or
        $rows[5] -cnotmatch " LEAD_LOGIN world=$world silver=4 feet=" -or
        $rows[6] -cnotmatch " LEAD_REJOIN horse=$Deed feed=1 silver=4 feet=" -or
        $rows[7] -cne '[ATLAS] LEAD_PARK regular=true lead=false silver=4' -or
        $rows[8] -cnotmatch " LEAD_START from=1 to=0 silver=1 horse=$Deed feet=" -or
        $rows[9] -cnotmatch " LEAD_STOP leg=2 left=true horse=$Deed coach=(5[2-9]|[6-9]\d|10\d)\.\d+ hoof=[\d.]+ feet=" -or
        $rows[10] -cnotmatch " REGIONAL_COACH_HORSE_OK horse=$Deed paid=6 silver=1 feed=1 arrival=true rejoin=true reverse=true left=true duplicate=false fixture=false north=[\d.]+ south=[\d.]+ steps=(\d+) ticks=(\d+)$" -or
        [int]$Matches[1] -le 1210 -or [int]$Matches[2] -le 1300) {
        throw 'Missing same-world remount, real reverse booking or voluntary stop'
    }
}

function Assert-SurveyEastSkiff {
    param([string[]]$Section,[string[]]$Order,[string]$Name='regional_east_skiff')
    $frames=foreach($n in 'quay','post','lights','lake','mouth','reach','bridge','roof','pavilion','table','chart','rejoin','back','turn','dry'){"regional_amber_$n"}
    $rows=@($Section -cmatch '^\[ATLAS\] (AMBER_(BOARD|MARK|LAND|COPY|DISK|LOGIN)|REGIONAL_EAST_SKIFF_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:amberford ').Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Name .* mode=SURVIVAL ").Count -ne 1 -or
        $rows.Count -ne 13 -or $rows[0] -cnotmatch ' AMBER_BOARD leg=1 empty=true silver=6 feet=') {
        throw 'Wrong Amberford spawn, camera order or pilot count'
    }
    $prior=0
    foreach($i in 1..5){
        if ($rows[$i] -cnotmatch " AMBER_MARK mark=$i metres=(\d+)\.\d+ feet=" -or [int]$Matches[1] -le $prior) {
            throw "Missing or out-of-order East River crossing at mark $i"
        }
        $prior=[int]$Matches[1]
    }
    if ($rows[6] -cnotmatch ' AMBER_LAND leg=1 dry=true metres=3(0[4-9]|1[0-4])\d\.\d+ feet=' -or
        $rows[7] -cnotmatch ' AMBER_COPY sheets=2 fog=true silver=6 feet=' -or
        $rows[8] -cnotmatch ' AMBER_DISK world=(AtlasQA-[a-f0-9-]{36}) sheets=2 silver=6$') {
        throw 'Missing east bank walk or saved charts'
    }
    $saved=$Matches[1]
    if ($rows[9] -cnotmatch " AMBER_LOGIN world=$saved silver=6 feet=" -or
        $rows[10] -cnotmatch ' AMBER_BOARD leg=2 empty=true silver=6 feet=' -or
        $rows[11] -cnotmatch ' AMBER_LAND leg=2 dry=true metres=(3[89]|4\d|5[0-3])\.\d+ feet=' -or
        $rows[12] -cnotmatch ' REGIONAL_EAST_SKIFF_OK board=2 marks=5 dry=2 pilot=both sheets=2 copies=2 reload=true fog=true silver=6 ghost=false fixture=false walked=[\d.]+ metres=[\d.]+ strokes=(\d+) ticks=(\d+)$' -or
        [int]$Matches[1] -le 6500 -or [int]$Matches[2] -le 7650) {
        throw 'Missing east bank reload, repeat charts or local return to the low stage'
    }
}

function Assert-SurveyShoalBridge {
    param([string[]]$Section,[string[]]$Order)
    if ($Order.Count -ne 24) {throw 'Missing Amberford or bridge views'}
    Assert-SurveyEastSkiff $Section $Order[0..14] 'regional_shoal_bridge'
    $extra=foreach($n in 'path','fork','signal','hulls','arch','wake','clear','gate','keep'){"regional_shoal_$n"}
    $rows=@($Section -cmatch '^\[ATLAS\] (REGIONAL_EAST_SKIFF_OK|SHOAL_(LINK|FORK|WAIT|CAST|CLEAR)|REGIONAL_SHOAL_BRIDGE_OK) ')
    if (($Order[15..23] -join ',') -cne ($extra -join ',') -or $rows.Count -ne 7 -or
        $rows[0] -cnotmatch ' REGIONAL_EAST_SKIFF_OK ' -or
        $rows[1] -cnotmatch ' SHOAL_LINK hut=true dry=true saved=true silver=6 feet=' -or
        $rows[2] -cnotmatch ' SHOAL_FORK signed=true climbed=22\.5 walked=(\d+)\.\d+ feet=' -or
        [int]$Matches[1] -lt 132 -or [int]$Matches[1] -gt 180 -or
        $rows[3] -cnotmatch ' SHOAL_WAIT ships=4 cargo=14 physical=true idle=true$' -or
        $rows[4] -cnotmatch ' SHOAL_CAST hand=empty foot=true signal=true silver=6$' -or
        $rows[5] -cnotmatch ' SHOAL_CLEAR ships=4 mask=15 ticks=500 metres=132 duplicate=false$' -or
        $rows[6] -cnotmatch ' REGIONAL_SHOAL_BRIDGE_OK port=160 gate=163 ships=4 through=4 clicked=2 launched=1 dry=true silver=6 charts=2 fixture=false walked=(\d+)\.\d+ ticks=(\d+)$' -or
        [int]$Matches[1] -lt 738 -or [int]$Matches[1] -gt 803 -or [int]$Matches[2] -lt 3500) {
        throw 'Missing wharf, bridge signal, real four-ship formation or onward walk to Capekeep'
    }
}

function Assert-SurveyFenWatch {
    param($Section,$Order,[bool]$Signal=$false)
    $routeName=if ($Signal) {'regional_fen_signal'} else {'regional_fen_watch'}
    $frames=foreach($n in 'loan','fork','west','steps','cask','scope','empty','post','east','hut','dry'){"regional_watch_$n"}
    if ($Signal) {
        $frames=$frames[0..4] + 'regional_signal_pillar' + $frames[5] + 'regional_signal_map' + $frames[6..10]
        $seen=@($Section -cmatch '^\[ATLAS\] (SIGNAL_[A-Z]+|REGIONAL_SIGNAL_OK|WATCH_LOGIN|WATCH_SCOPE|WATCH_EMPTY|WATCH_LAND leg=2) ')
        if ($seen.Count -ne 13 -or
            $seen[0] -cnotmatch ' WATCH_LOGIN ' -or
            $seen[1] -cnotmatch ' SIGNAL_BLOCKED pillar=true notices=0 ticks=(\d+)$' -or [int]$Matches[1] -lt 30 -or
            $seen[2] -cnotmatch ' WATCH_SCOPE ' -or
            $seen[3] -cnotmatch ' SIGNAL_NOTICE key=journey\.crownatlas\.scope\.gate phase=MEASURE valid=true$' -or
            $seen[4] -cnotmatch ' SIGNAL_GATE north=55 both=true pin=false ticks=(\d+)$' -or [int]$Matches[1] -lt 38 -or
            $seen[5] -cnotmatch ' SIGNAL_NOTICE key=journey\.crownatlas\.scope\.marked phase=MARK valid=true$' -or
            $seen[6] -cnotmatch ' SIGNAL_MARK pass=1 preserved=false x=526 z=305$' -or
            $seen[7] -cnotmatch ' SIGNAL_NOTICE key=journey\.crownatlas\.scope\.kept phase=SECOND valid=true$' -or
            $seen[8] -cnotmatch ' SIGNAL_MARK pass=2 preserved=true x=526 z=305$' -or
            $seen[9] -cnotmatch ' SIGNAL_MAP key=M x=526 z=305 known=true distant=false$' -or
            $seen[10] -cnotmatch ' WATCH_EMPTY ' -or $seen[11] -cnotmatch ' WATCH_LAND leg=2 dry=true ' -or
            $seen[12] -cnotmatch ' REGIONAL_SIGNAL_OK blocked=true sight=true direction=n distance=55 pass=both pin=true preserved=true east=true$') {
            throw 'Missing physical obstruction, scoped reading, deliberate pin, original mark, map view or passage'
        }
    }
    $rows=@($Section -cmatch '^\[ATLAS\] (WATCH_(BOARD|ARCH|LAND|TAKE|DISK|LOGIN|SCOPE|EMPTY)|REGIONAL_WATCH_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:reed ').Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$routeName .* mode=SURVIVAL ").Count -ne 1 -or
        $rows.Count -ne 12 -or
        $rows[0] -cnotmatch ' WATCH_BOARD leg=1 dry=true silver=6 feet=' -or
        $rows[1] -cnotmatch ' WATCH_ARCH opening=west depth=1 feet=' -or
        $rows[2] -cnotmatch ' WATCH_LAND leg=1 dry=true feet=' -or
        $rows[3] -cnotmatch ' WATCH_TAKE spyglass=1 empty=true protected=true feet=' -or
        $rows[4] -cnotmatch ' WATCH_DISK world=(AtlasQA-[a-f0-9-]{36}) owner=[a-f0-9-]{36} spyglass=1 feet=') {
        throw 'Missing Reed Bay origin, west arch, tower supplies or saved inventory'
    }
    $towerWorld=$Matches[1]
    if ($rows[5] -cnotmatch " WATCH_LOGIN world=$towerWorld silver=6 feet=" -or
        $rows[6] -cnotmatch ' WATCH_SCOPE item=spyglass visible=true tower=true feet=' -or
        $rows[7] -cnotmatch ' WATCH_EMPTY verified=true spyglass=1$' -or
        $rows[8] -cnotmatch ' WATCH_BOARD leg=2 dry=true silver=6 feet=' -or
        $rows[9] -cnotmatch ' WATCH_ARCH opening=east depth=1 feet=' -or
        $rows[10] -cnotmatch ' WATCH_LAND leg=2 dry=true feet=' -or
        $rows[11] -cnotmatch ' REGIONAL_WATCH_OK west=1 east=1 hints=1 reload=true spyglass=1 empty=true use=true dry=2 silver=6 ghost=false fixture=false walked=([\d.]+) metres=([\d.]+) strokes=(\d+)$' -or
        [double]$Matches[1] -le 219 -or [double]$Matches[2] -le 446 -or [double]$Matches[2] -ge 500 -or [int]$Matches[3] -le 760) {
        throw 'Missing same-world scope use, empty cask, east arch or dry hut landing'
    }
}
function Assert-SurveyRearm {
    param([string[]]$Section,[string]$Style)
    $r=@($Section -cmatch "^\[ATLAS\] DUEL_REARM style=$Style ")
    $d=@($Section -cmatch "^\[ATLAS\] DUEL_RELEASE style=$Style ")
    if ($r.Count -ne 1 -or $r[0] -cnotmatch ' first=(\d+) second=(\d+) hits=(\d+) cuts=(\d+) cadence=13$') {
        throw 'Missing second raise'
    }
    $first=[long]$Matches[1];$up=[long]$Matches[2];$hits=[int]$Matches[3];$cuts=[int]$Matches[4]
    if ($d.Count -ne 1 -or $d[0] -cnotmatch ' warm=(\d+) use=(?:[5-9]|\d{2}) lower=(\d+) withheld=(\d+) caught=(-?\d+) landed=(-?\d+)$') {
        throw 'Missing shield response'
    }
    $warm=[long]$Matches[1];$down=[long]$Matches[2];$held=[int]$Matches[3]
    $caught=[long]$Matches[4];$landed=[long]$Matches[5]
    $prior=@($Section | Where-Object {
        $_ -cmatch " DUEL_CONTACT style=$Style at=(\d+) victim=SENTRY " -and [long]$Matches[1] -lt $up
    })
    if ($up-$first -lt 60 -or $warm -le $up -or $down -le $warm -or $down-$up -gt 16 -or
        $prior.Count -ne $hits -or $hits -lt 2 -or $cuts -lt $hits+1 -or
        $prior[-1] -cnotmatch ' at=(\d+) ' -or $up-[long]$Matches[1] -gt 24 -or
        @($Section -cmatch " DUEL_GUARD style=$Style .* defender=SENTRY .* clean=true$").Count -ne 1) {
        throw 'Unproven shield cooldown, warm-up or prior pressure'
    }
    $during=@($Section | Where-Object {
        $_ -cmatch " DUEL_CUT style=$Style at=(\d+) " -and [long]$Matches[1] -ge $up -and [long]$Matches[1] -lt $down
    })
    $paid=@($Section -cmatch "^\[ATLAS\] DUEL_IMPACT style=$Style ")
    if ($Style -ceq 'AGAIN') {
        if ($held -ne 0 -or $caught -lt $warm -or $caught -ge $down -or
            @($during -cmatch " at=$caught ").Count -ne 1 -or
            @($Section -cmatch " DUEL_GUARD style=AGAIN at=$caught defender=SENTRY ").Count -ne 1 -or
            $paid.Count -ne 1 -or $paid[0] -cnotmatch " at=$caught sentry=(\d+)/(\d+) sentrySeq=(\d+)/(\d+)$" -or
            [int]$Matches[1]-[int]$Matches[2] -ne 8 -or [int]$Matches[4]-[int]$Matches[3] -ne 1) {
            throw 'No real second paid shield block'
        }
    } elseif ($held -lt 1 -or $caught -ne -1 -or $paid.Count -ne 0 -or $during.Count -ne 0 -or
              $down-$up -ne 16 -or $landed -lt $down -or $landed-$down -gt 20 -or
              @($Section -cmatch " DUEL_CUT style=WAIT at=$landed ").Count -ne 1 -or
              @($Section -cmatch " DUEL_CONTACT style=WAIT at=$landed victim=SENTRY ").Count -ne 1) {
        throw 'No clean delayed hit after the shield dropped'
    }
}
function Assert-SurveyIronDuel {
    param($Section,$Order,[string]$Name)
    $style=switch($Name) {
        'regional_duel' {'PRESS'}
        'regional_duel_evade' {'EVADE'}
        'regional_duel_shield' {'SHIELD'}
        'regional_duel_probe' {'PROBE'}
        'regional_duel_rush' {'RUSH'}
        'regional_duel_again' {'AGAIN'}
        'regional_duel_wait' {'WAIT'}
        default {throw 'Unrecognised iron duel'}
    }
    $rows=@($Section -cmatch '^\[ATLAS\] (DUEL_(FIXTURE|ATTRIBUTES|READY|BEGIN|RESULT)|REGIONAL_DUEL_OK) ')
    if (($Order -join ',') -cne "${Name}_post,${Name}_exchange,${Name}_result" -or
        @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Name .* mode=SURVIVAL ").Count -ne 1 -or
        $rows.Count -ne 6 -or
        $rows[0] -cnotmatch " DUEL_FIXTURE style=$style world=AtlasQA-[a-f0-9-]{36} seed=-?\d+ clock=natural normal=true left=3 absent=4,5 kit=iron_sword,shield,iron_armor qa=true hp=20/20 silver=6$" -or
        $rows[1] -cnotmatch " DUEL_ATTRIBUTES style=$style order=player/sentry hp=.+ armor=.+ toughness=.+ damage=.+ speed=.+ attackSpeed=.+ resist=.+ load=\d+ slow=0 food=\d+ saturation=.+ naturalRegen=(true|false) mobReach=.+ playerReach=.+$" -or
        $rows[2] -cnotmatch " DUEL_READY style=$style slot=3 actor=[a-f0-9-]{36} kitMatched=true stamina=100/100 hp=20/20 armor=15/15$" -or
        $rows[3] -cnotmatch " DUEL_BEGIN style=$style at=\d+ walked=([\d.]+) range=([\d.]+) feet=" -or
        [double]$Matches[1] -le 140 -or [double]$Matches[2] -ge 10) {throw "Incomplete duel approach: $Name"}
    if ($rows[4] -cnotmatch " DUEL_RESULT style=$style outcome=(SENTRY_DIED|PLAYER_DIED|TIME|PROBE) ticks=(\d+) ") {
        throw 'Missing observed duel result'
    }
    $outcome=$Matches[1];$ticks=[int]$Matches[2]
    $respawn=if($outcome -ceq 'PLAYER_DIED'){'true'}else{'false'}
    if ($ticks -le 0 -or $ticks -gt 600 -or ($outcome -ceq 'TIME' -and $ticks -ne 600) -or
        ($outcome -ceq 'PROBE') -ne ($style -ceq 'PROBE') -or
        $rows[5] -cne "[ATLAS] REGIONAL_DUEL_OK style=$style mode=survival roster=1 native=true outcome=$outcome respawn=$respawn weapon=iron_sword") {
        throw 'Invalid duel length or death handling'
    }
    $v=@{}
    foreach ($kv in $rows[4].Split(' ')) {
        $pair=$kv.Split('=')
        if ($pair.Count -ne 2) {continue}
        if ($v.ContainsKey($pair[0])) {throw 'Repeated duel metric'}
        $v[$pair[0]]=$pair[1]
    }
    foreach ($key in 'hp','taken','healed','hits','blocks','cuts','low','bar','seq','deaths') {
        $pattern=if($key -in 'hp','taken','healed'){'^\d+(?:\.\d+)?(?:E-?\d+)?/\d+(?:\.\d+)?(?:E-?\d+)?$'}else{'^\d+/\d+$'}
        if (!$v[$key] -or $v[$key] -cnotmatch $pattern) {throw "Missing duel pair $key"}
        $v[$key]=[double[]]$v[$key].Split('/')
    }
    $attacks=@($Section -cmatch "^\[ATLAS\] DUEL_CUT style=$style at=\d+ n=\d+ points=\d+ seq=\d+ charge=[\d.]+ range=[\d.]+$")
    if ($style -ceq 'RUSH' -and !@($attacks | Where-Object {
        $_ -cmatch ' charge=([\d.]+) ' -and [double]$Matches[1] -lt 0.8
    }).Count) {throw 'No genuine early swings in the rush test'}
    if ($attacks.Count -lt 1 -or $attacks.Count -ne $v.cuts[0] -or $v.windups -cnotmatch '^\d+$' -or
        $v.reversals -cnotmatch '^\d+$' -or $v.raises -cnotmatch '^\d+$' -or $v.retreat -cnotmatch '^[\d.]+(?:E-?\d+)?$' -or
        $v.clean -cnotmatch '^(true|false)$') {throw 'Missing attack, stamina or response evidence'}
    for ($i=0;$i -lt 2;$i++) {
        $body=if($i -eq 0){'PLAYER'}else{'SENTRY'}
        $dead=[int]($outcome -ceq "${body}_DIED")
        $hits=@($Section -cmatch "^\[ATLAS\] DUEL_CONTACT style=$style at=\d+ victim=$body ")
        $blocks=@($Section -cmatch "^\[ATLAS\] DUEL_GUARD style=$style at=\d+ defender=$body ")
        if ($v.hp[$i] -gt 20 -or ($v.hp[$i] -eq 0) -ne [bool]$dead -or $v.deaths[$i] -ne $dead -or
            [math]::Abs($v.hp[$i]+$v.taken[$i]-$v.healed[$i]-20) -gt 0.001 -or
            $v.hits[1-$i] -ne $hits.Count -or $v.blocks[$i] -ne $blocks.Count -or
            $v.low[$i] -gt $v.bar[$i] -or $v.bar[$i] -gt 100 -or
            ($v.taken[$i] -gt 0 -and $hits.Count -eq 0)) {throw "Unverified damage, stamina or blocks: $body"}
    }
    if (([int]$v.reversals -gt 0) -ne ($style -ceq 'EVADE') -or
        ([double]$v.retreat -gt 0) -ne ($style -ceq 'EVADE') -or
        ([int]$v.raises -gt 0) -ne ($style -ceq 'SHIELD')) {throw 'Did not play the selected style'}
    if ($style -cin 'AGAIN','WAIT') {Assert-SurveyRearm $Section $style}
    if ($style -ceq 'PROBE') {
        $guards=@($Section -cmatch '^\[ATLAS\] DUEL_GUARD style=PROBE ')
        if ($v.clean -cne 'true' -or $guards.Count -ne 1 -or $v.cuts[0] -ne 1 -or
            $guards[0] -cnotmatch ' at=(\d+) defender=SENTRY amount=([\d.]+) user=100/80/80 userSeq=0/1/1 sentry=100/(92|100) sentrySeq=0/(1|0) clean=(true|false)$' -or
            [double]$Matches[2] -le 0) {throw 'Unproven first shield impact'}
        $at=$Matches[1];$after=$Matches[3];$seq=$Matches[4];$seen=$Matches[5]
        $later=@($Section -ceq "[ATLAS] DUEL_RECHECK style=PROBE at=$at user=80 userSeq=1 sentry=92 sentrySeq=1")
        if ($attacks[0] -cnotmatch " at=$at n=1 points=100 seq=0 " -or
            !(($after -eq 92 -and $seq -eq 1 -and $seen -ceq 'true' -and $later.Count -eq 0) -or
              ($after -eq 100 -and $seq -eq 0 -and $seen -ceq 'false' -and $later.Count -eq 1))) {
            throw 'The shield and blade must each debit their own reserve once, on the same tick'
        }
    }
}
function Write-SurveyIronComparison {
    param([string[]]$Lines)
    $kit=@($Lines -cmatch '^\[ATLAS\] DUEL_ATTRIBUTES style=(PRESS|EVADE|SHIELD) ' |
        ForEach-Object {$_ -creplace '^.+ order=','order='} | Select-Object -Unique)
    $seeds=@($Lines -cmatch '^\[ATLAS\] DUEL_FIXTURE style=(PRESS|EVADE|SHIELD) '|ForEach-Object {($_ -split ' seed=')[1].Split(' ')[0]}|Select-Object -Unique)
    if ($kit.Count -ne 1 -or $seeds.Count -ne 1) {throw 'Different baseline attributes, load, food or seeds between worlds'}
    Write-Output $kit[0]
    $Lines -cmatch '^\[ATLAS\] DUEL_RESULT ' | ForEach-Object {Write-Output $_}
}

function Assert-SurveyBounty {
    param($Section,$Order)
    $photos='regional_bounty_offer,regional_bounty_taken,regional_picket_armed,regional_picket_watch,regional_picket_fight,regional_bounty_clear,regional_bounty_ready,regional_bounty_paid,regional_bounty_again'
    $rows=@($Section -cmatch '^\[ATLAS\] (BOUNTY_|SOLO_(WATCH |DOWN left=0 |TACTICS )|FREE_MARCH_(DISK|LOGIN) |REGIONAL_BOUNTY_OK )')
    if (($Order -join ',') -cne $photos -or $rows.Count -ne 10 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_bounty .* mode=SURVIVAL ').Count -ne 1 -or
        $rows[0] -cne '[ATLAS] BOUNTY_DECLINE state=OPEN silver=6 signed=false' -or
        $rows[1] -cnotmatch ' BOUNTY_SIGN reeve=([a-f0-9-]{36}) clock=natural silver=6$') {
        throw 'Expected an unsigned first visit and a fresh voluntary east post commission'
    }
    $reeve=$Matches[1]
    if ($rows[2] -cnotmatch ' SOLO_WATCH beforeFork=true ' -or $rows[3] -cnotmatch ' SOLO_DOWN left=0 ' -or
        $rows[4] -cnotmatch ' SOLO_TACTICS .* playerHits=(\d+) ' -or [int]$Matches[1] -lt 3) {
        throw 'The three live posts or personal hits are missing'
    }
    $hits=$Matches[1]
    if ($rows[5] -cnotmatch " BOUNTY_CLEAR hits=$hits silver=0 left=0 salvage=false strike=([a-f0-9-]{36})$") {
        throw 'Expected a cleared post, no loot and no automatic payment'
    }
    $strike=$Matches[1]
    if ($rows[6] -cne "[ATLAS] BOUNTY_PAID reeve=$reeve silver=3 strike=$strike" -or
        $rows[7] -cnotmatch ' FREE_MARCH_DISK world=(AtlasQA-[a-f0-9-]{36}) silver=3 sentries=0 feet=') {
        throw 'Wrong paymaster, strike or saved purse'
    }
    $world=$Matches[1]
    if ($rows[8] -cnotmatch " FREE_MARCH_LOGIN world=$world silver=3 feet=" -or
        $rows[9] -cnotmatch " REGIONAL_BOUNTY_OK fixture=false visits=3 enemies=3 hits=$hits silver=6/2/0/3 rejoin=true repeat=false walked=([\d.]+)$" -or
        [double]$Matches[1] -le 420) {
        throw 'Post-payment reload or return to the same reeve was not verified'
    }
}
function Assert-SurveyForkBlade {
    param([string[]]$Section,[string[]]$Order)
    $paths=foreach($k in 'entry','armoury','hired','quiet','cut'){"regional_fork_blade_$k"}
    $events=@($Section -cmatch '^\[ATLAS\] (GUARD_BUY|FORK_BLADE_(WAIT|INPUT|CUT|HIT)|REGIONAL_FORK_BLADE_OK) ')
    $keys=@($Section -cmatch '^\[ATLAS\] ESCORT_CLICK act=' | ForEach-Object {($_ -split ' ')[2]})
    if (($Order -join ',') -cne ($paths -join ',') -or $events.Count -ne 7 -or
        ($keys -join ',') -cne 'act=KIT_OPEN,act=KIT_BLADE,act=KIT_OPEN,act=KIT_SHIELD,act=START' -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_fork_blade .* mode=SURVIVAL ').Count -ne 1 -or
        $events[0] -cne '[ATLAS] GUARD_BUY silver=2 item=blade' -or
        $events[1] -cne '[ATLAS] GUARD_BUY silver=0 item=shield' -or
        $events[2] -cnotmatch ' FORK_BLADE_WAIT run=([a-f0-9-]{36}) foe=([a-f0-9-]{36}) stage=FORK silver=0 guards=0 mule=20 feet='){
        throw 'Expected a paid solo kit, unchosen fork and real waiting mule'
    }
    $run=$Matches[1];$foe=$Matches[2]
    if ($run -ceq $foe -or $events[3] -cnotmatch " FORK_BLADE_INPUT foe=$foe quiet=(\d+) meter=off stage=FORK$" -or
        [int]$Matches[1] -lt 8 -or
        $events[4] -cnotmatch " FORK_BLADE_CUT run=$run foe=$foe t=(\d+) gap=([\d.]+) before=100 after=80 seq=1$" -or
        [double]$Matches[2] -le 0 -or [double]$Matches[2] -gt 3){
        throw 'No quiet observation followed by one debited personal attack'
    }
    $tick=$Matches[1]
    if ($events[5] -cnotmatch " FORK_BLADE_HIT run=$run foe=$foe t=$tick health=([\d.]+) wear=1$" -or
        [double]$Matches[1] -le 0 -or [double]$Matches[1] -ge 20 -or
        $events[6] -cne "[ATLAS] REGIONAL_FORK_BLADE_OK run=$run foe=$foe stage=FORK meter=80 swings=1 fight=false rank=0 silver=0"){
        throw 'Missing real wound, personal meter or unchanged contract'
    }
}
function Assert-SurveyBrace {
    param($Section,$Order)
    $ready=@($Section -cmatch '^\[ATLAS\] BRACE_READY ')
    $guard=@($Section -cmatch '^\[ATLAS\] BRACE_GUARD ')
    $open=@($Section -cmatch '^\[ATLAS\] BRACE_OPEN ')
    $hit=@($Section -cmatch '^\[ATLAS\] BRACE_HIT ')
    $end=@($Section -cmatch '^\[ATLAS\] REGIONAL_BRACE_OK ')
    $debits=@($Section -cmatch '^\[ATLAS\] BRACE_DEBIT ')
    $animation=@($Section -cmatch '^\[ATLAS\] BRACE_ANIMATION ')
    if (($Order -join ',') -cne 'regional_picket_armed,regional_picket_watch,regional_brace_shield,regional_brace_counter' -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_brace .* mode=SURVIVAL ').Count -ne 1 -or
        $ready.Count -ne 1 -or $ready[0] -cne '[ATLAS] BRACE_READY clock=natural silver=6/2/0 sword=1 shield=1 escort=false hidden=true' -or
        $guard.Count -ne 1 -or $open.Count -ne 1 -or $hit.Count -ne 1 -or $end.Count -ne 1) {
        throw 'Expected the original village gear sale, visible posts, one proof of each cut and a single verdict'
    }
    if ($guard[0] -cnotmatch ' BRACE_GUARD slot=[345] weapon=stone front=true raw=([0-9.]+) before=(\d+)$' -or
        [double]$Matches[1] -le 0 -or [int]$Matches[2] -lt 8 -or
        $open[0] -cnotmatch ' BRACE_OPEN slot=[345] weapon=stone front=true lost=([0-9.]+) before=([0-9.]+)$' -or
        [double]$Matches[1] -le 0 -or [double]$Matches[1] -ge [double]$Matches[2] -or
        $hit[0] -cnotmatch ' BRACE_HIT slot=[345] damage=([0-9.]+) sinceGuard=(\d+) bladeWear=1$' -or
        [double]$Matches[1] -le 0 -or [int]$Matches[2] -lt 4) {
        throw 'Missing a genuine frontal cut, a shield impact against the same kit or a delayed counter'
    }
    if ($end[0] -cnotmatch ' REGIONAL_BRACE_OK blocks=(\d+) counters=1 seq=(\d+) shieldWear=(\d+) hp=([0-9.]+) silver=0 rank=0 escort=false$' -or
        [int]$Matches[1] -lt 1 -or [int]$Matches[2] -ne (1+[int]$Matches[1]) -or
        [int]$Matches[3] -le 0 -or [double]$Matches[4] -le 0) {
        throw 'The player did not survive a clean shield comparison with normal equipment costs'
    }
    $final=[int]$Matches[2]
    $priorSeq=0
    $blade=0
    foreach ($entry in $debits) {
        if ($entry -cnotmatch ' BRACE_DEBIT cost=(8|20) prior=(\d+) points=(\d+) seq=(\d+)$') {
            throw "Malformed contact debit $entry"
        }
        $cost=[int]$Matches[1]
        $change=[int]$Matches[2]-[int]$Matches[3]
        $seq=[int]$Matches[4]
        if ($seq -ne (1+$priorSeq) -or $seq -gt $final -or [int]$Matches[2] -gt 100 -or
            ($change -ne $cost -and !($cost -eq 20 -and $change -eq 18))) {
            throw "Wrong stamina delta or repeated debit $entry"
        }
        if ($cost -eq 20) {
            $blade++
            $postCut=[int]$Matches[3]
        }
        $priorSeq=$seq
    }
    if ($priorSeq -ne $final -or $blade -ne 1 -or $debits.Count -lt 2) {
        throw 'Missing actual guard/counter costs'
    }
    if ($animation.Count -ne 3) {throw 'Missing LevelTick counter frames'}
    $priorFrame=-2
    for ($i=0;$i -lt 3;$i++) {
        if ($animation[$i] -cnotmatch '^\[ATLAS\] BRACE_ANIMATION dt=([123]) frame=(-1|[0-2]) main=true seq=(\d+) points=(\d+) steps=0 sprint=false$' -or
            [int]$Matches[1] -ne 1+$i -or [int]$Matches[3] -ne $final -or [int]$Matches[4] -ne $postCut -or
            (!$i -and [int]$Matches[2] -gt 0) -or ($i -and [int]$Matches[2] -ne 1+$priorFrame)) {
            throw 'Duplicate counter cost, unintended sprint or missing sword animation'
        }
        $priorFrame=[int]$Matches[2]
    }
}
function Assert-SurveyRoadQuiet {
    param($Section,$Order)
    $frames=foreach ($n in 'hint','down','side','past','alert','chase') {"regional_quiet_$n"}
    $rows=@($Section -cmatch '^\[ATLAS\] (QUIET_(START|VIEW|DOWN|PASS|RISE|CHASE)|REGIONAL_QUIET_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_road_quiet .* mode=SURVIVAL ').Count -ne 1 -or
        $rows.Count -ne 7 -or
        $rows[0] -cne '[ATLAS] QUIET_START green=true normal=true clock=natural cargo=0 silver=6' -or
        $rows[1] -cnotmatch ' QUIET_VIEW hint=1 posts=3 target=([a-f0-9-]{36}) visible=true$') {
        throw 'Missing a fresh ordinary east road visit, guidance or step pictures'
    }
    $target=$Matches[1]
    if ($rows[2] -cnotmatch ' QUIET_DOWN held=(\d+) feet=' -or [int]$Matches[1] -lt 12 -or
        $rows[3] -cnotmatch ' QUIET_PASS ticks=(\d+) visible=(\d+) nearest=([0-9.]+) hold=(\d+) cross=true alarm=false feet=' -or
        [int]$Matches[1] -lt 125 -or [int]$Matches[2] -lt 25 -or [int]$Matches[2] -gt [int]$Matches[1] -or
        [double]$Matches[3] -le 12 -or [double]$Matches[3] -ge 16 -or [int]$Matches[4] -lt 12) {
        throw 'No grounded crouch past a visible picket at intermediate range'
    }
    if ($rows[4] -cnotmatch " QUIET_RISE tick=(\d+) prior=(\d+) target=$target distance=([0-9.]+) focus=[1357] still=true clear=true delay=0$" -or
        [long]$Matches[1] -ne (1+[long]$Matches[2]) -or [double]$Matches[3] -le 14 -or [double]$Matches[3] -ge 16) {
        throw 'The same picket did not spot the stationary traveller the instant sneak released'
    }
    $rise=[long]$Matches[1]
    if ($rows[5] -cnotmatch " QUIET_CHASE tick=(\d+) target=$target recrouched=(\d+) outside12=(\d+) moved=([0-9.]+) closer=([0-9.]+) still=true$" -or
        [int]$Matches[2] -lt 12 -or [long]$Matches[1] -lt ($rise+[int]$Matches[2]) -or
        [int]$Matches[3] -lt 1 -or [int]$Matches[3] -gt [int]$Matches[2] -or
        [double]$Matches[4] -le .6 -or [double]$Matches[5] -le .35 -or
        $rows[6] -cnotmatch ' REGIONAL_QUIET_OK green=true unchanged=3 warm=true rise=1 chased=true silver=6 walked=([0-9.]+)$' -or
        [double]$Matches[1] -le 168 -or [double]$Matches[1] -ge 196) {
        throw 'Lost first pursuit, re-crouch or continuous unarmed walk'
    }
}
function Assert-SurveyHomeShop {
    param($Section,$Order)
    $frames=foreach ($n in 'stall','price','paid','empty','deed','aisle','placed','return','hand') {"regional_rug_$n"}
    $rows=@($Section -cmatch '^\[ATLAS\] (RUG_(START|ASK|PAID|SOLD|SHORT|CREDIT|DEED|AISLE|PLACED|DISK|LOGIN|REOPEN)|REGIONAL_RUG_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_home_shop .* mode=SURVIVAL ').Count -ne 1 -or
        $rows.Count -ne 13 -or
        $rows[0] -cnotmatch ' RUG_START world=(AtlasQA-[a-f0-9-]{36}) owner=([a-f0-9-]{36}) cash=6 inventory=0$') {
        throw 'Missing a fresh village start, rug owner or home shop pictures'
    }
    $world=$Matches[1]
    $owner=$Matches[2]
    if (@($Section -cmatch '^\[ATLAS\] RUG_HELD repeats=([3-9]|[1-9][0-9]+) cash=6 red=0 lifted=true$').Count -ne 1 -or
        @($Section -ceq '[ATLAS] RUG_PRESS fresh=1 paid=1').Count -ne 1) {
        throw 'The old press must stay held without spending until a new use press.'
    }
    if ($rows[1] -cne '[ATLAS] RUG_ASK hint=true price=2 cash=6 red=0' -or
        $rows[2] -cne '[ATLAS] RUG_PAID ask=1 crouch=true weaver=1 cash=4 red=1' -or
        $rows[3] -cne '[ATLAS] RUG_SOLD sameDay=true cash=4 red=1' -or
        $rows[4] -cne '[ATLAS] RUG_SHORT cash=4 price=30 canBuy=false' -or
        $rows[5] -cne "[ATLAS] RUG_CREDIT world=$world fixture=house_only before=4 delta=26 after=30" -or
        $rows[6] -cne '[ATLAS] RUG_DEED price=30 cash=0 red=1') {
        throw 'Missing rug price, depleted stock, exact fixture or purchased house'
    }
    if ($rows[7] -cne '[ATLAS] RUG_AISLE rejected=true red=1' -or
        $rows[8] -cne '[ATLAS] RUG_PLACED x=-16 y=83 z=45 red=1 hand=0' -or
        $rows[9] -cnotmatch " RUG_DISK world=$world owner=$owner cash=0 red=0 deed=true stock=sold feet=" -or
        $rows[10] -cnotmatch " RUG_LOGIN world=$world silver=0 feet=" -or
        $rows[11] -cne '[ATLAS] RUG_REOPEN stock=sold red=1 hand=0 brown=1 weaver=1' -or
        $rows[12] -cnotmatch ' REGIONAL_RUG_OK purchased=1 recovered=1 owner=true silver=0 stock=sold original=1 walked=([0-9]+(?:\.[0-9]+)?)$' -or
        [double]$Matches[1] -le 77 -or [double]$Matches[1] -ge 104) {
        throw 'Wrong placement, reloaded ledger, carpet pickup or walking distance'
    }
}
function Assert-SurveyCampNight {
    param($Section,$Order)
    $frames=foreach ($n in 'lane','tents','roll','cancel','reopen','dawn','exit') {"regional_biv_$n"}
    $rows=@($Section -cmatch '^\[ATLAS\] (BIV_(START|ROAD|OFFER|CANCEL|(BREAK|PASS)_(DISK|LOGIN)|RETURN|DAWN|DAY)|REGIONAL_BIV_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_camp_night .* mode=SURVIVAL ').Count -ne 1 -or
        $rows.Count -ne 12 -or
        $rows[0] -cnotmatch ' BIV_START fixture=dusk clock=12600 origin=green silver=6 respawn=false raw=(\d+)$') {
        throw 'Missing a fresh village start, dusk fixture or camp pictures'
    }
    $base=[long]$Matches[1]
    if ($rows[1] -cnotmatch ' BIV_ROAD hint=1 west=true feet=' -or
        $rows[2] -cnotmatch ' BIV_OFFER alone=true elapsed=0$' -or
        $rows[3] -cnotmatch ' BIV_CANCEL movement=true elapsed=0$' -or
        $rows[4] -cnotmatch ' BIV_BREAK_DISK world=(AtlasQA-[a-f0-9-]{36}) owner=([a-f0-9-]{36}) elapsed=0 respawn=false feet=') {
        throw 'Missing camp guidance, unconfirmed or interrupted rest'
    }
    $world=$Matches[1]
    $owner=$Matches[2]
    if ($rows[5] -cnotmatch " BIV_BREAK_LOGIN world=$world silver=6 feet=" -or
        $rows[6] -cnotmatch ' BIV_RETURN interrupted=true elapsed=0$' -or
        $rows[7] -cnotmatch ' BIV_DAWN elapsed=(\d+) raw=(\d+) day=(\d+) stationary=true hp=20 respawn=false$') {
        throw 'Missing interrupted night or uninterrupted dawn'
    }
    $ticks=[long]$Matches[1]
    $real=[long]$Matches[2]
    $day=[long]$Matches[3]
    if ($ticks -le 0 -or $ticks -ge 11400 -or $day -lt 24000 -or $day -gt 24002 -or
        $real -le $base -or $day -ne (12600+$real-$base+$ticks) -or
        $rows[8] -cnotmatch " BIV_PASS_DISK world=$world owner=$owner elapsed=$ticks respawn=false feet=" -or
        $rows[9] -cnotmatch " BIV_PASS_LOGIN world=$world silver=6 feet=" -or
        $rows[10] -cne "[ATLAS] BIV_DAY refused=true elapsed=$ticks" -or
        $rows[11] -cnotmatch " REGIONAL_BIV_OK attempts=3 move=cancel logout=cancel dawn=1 replay=false respawn=false silver=6 inventory=0 hp=20 elapsed=$ticks walked=([0-9]+(?:\.[0-9]+)?)$" -or
        [double]$Matches[1] -le 263 -or [double]$Matches[1] -ge 325) {
        throw 'Invalid camp clock, ledger, owner, respawn or duplicate day'
    }
}
function Assert-SurveyQuarry {
    param($Section,$Order)
    $frames=foreach($n in 'road','gate','cart','return','open','helm','empty','north'){"regional_quarry_$n"}
    $rows=@($Section -cmatch '^\[ATLAS\] (QUARRY_(FOUND|GATE|PUSH|(LOAD|HELM)_(DISK|LOGIN)|TAKE|WEAR|EMPTY|EXIT)|REGIONAL_QUARRY_OK) ')
    if (($Order -join ',') -cne ($frames -join ',') -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:copper ').Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_quarry .* mode=SURVIVAL ').Count -ne 1 -or
        $rows.Count -ne 14 -or
        $rows[0] -cnotmatch ' QUARRY_FOUND south=true locked=true stock=1 feet=' -or
        $rows[1] -cnotmatch ' QUARRY_GATE blocked=true through=false stock=1$' -or
        $rows[2] -cnotmatch ' QUARRY_PUSH stage=1 x=12053 open=false stock=1$' -or
        $rows[3] -cnotmatch ' QUARRY_LOAD_DISK world=(AtlasQA-[a-f0-9-]{36}) owner=([a-f0-9-]{36}) stage=1 helmet=0 feet=') {
        throw 'Missing the Copper departure, closed mine gate or first saved load'
    }
    $world=$Matches[1]
    $owner=$Matches[2]
    if ($rows[4] -cnotmatch " QUARRY_LOAD_LOGIN world=$world silver=6 feet=" -or
        $rows[5] -cnotmatch ' QUARRY_PUSH stage=2 x=12051 open=false stock=1$' -or
        $rows[6] -cnotmatch ' QUARRY_PUSH stage=3 x=12049 open=true stock=1$' -or
        $rows[7] -cnotmatch ' QUARRY_TAKE helmet=1 empty=true$' -or
        $rows[8] -cnotmatch ' QUARRY_WEAR head=true armor=2 grams=2500$' -or
        $rows[9] -cnotmatch " QUARRY_HELM_DISK world=$world owner=$owner stage=3 helmet=1 feet=" -or
        $rows[10] -cnotmatch " QUARRY_HELM_LOGIN world=$world silver=6 feet=" -or
        $rows[11] -cnotmatch ' QUARRY_EMPTY second=true helmet=1$' -or
        $rows[12] -cnotmatch ' QUARRY_EXIT north=true feet=' -or
        $rows[13] -cnotmatch ' REGIONAL_QUARRY_OK reloads=2 pushes=3 helmet=1 empty=true north=true silver=6 fixture=false walked=([0-9]+(?:\.[0-9]+)?)$' -or
        [double]$Matches[1] -le 209 -or [double]$Matches[1] -ge 270) {
        throw 'Missing the counterweight, worn helmet, same-world empty barrel or north exit'
    }
}
function Assert-SurveyRegional {
    param([string]$Name,[string[]]$Section,[string]$Folder,[bool]$Multi)
    $dir=Get-Item -LiteralPath "$Folder/screenshots"
    if ($dir.Attributes -band [IO.FileAttributes]::ReparsePoint) {throw 'Redirected screenshots'}
    $prefix=if ($Multi) {"atlas-pack_series_$($Name)_"} else {'atlas-pack_'}
    $photos=@($Section -cmatch '^\[ATLAS\] REGIONAL_SHOT ')
    $count=$photos.Count
    if (!$count -or @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Name original=").Count -ne 1 -or
        @($Section -ceq "[ATLAS] REGIONAL_OK route=$Name shots=$count").Count -ne 1 -or
        @($Section -ceq "[ATLAS] ROW_DONE row=1 view=$Name").Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] ATLAS_END errors=0 .* views=1 walks=1 shots=$count ").Count -ne 1) {
        throw "Incomplete regional journey $Name"
    }
    $seen=@{}
    $order=@()
    foreach ($line in $photos) {
        if ($line -cnotmatch "^\[ATLAS\] REGIONAL_SHOT route=$Name label=(regional_[a-z0-9_]{1,48})$") {
            throw "Unexpected regional frame $line"
        }
        $id=$Matches[1]
        $file=Get-Item -LiteralPath "$Folder/screenshots/$prefix$id.png" -ErrorAction SilentlyContinue
        if (!$file -or $file.PSIsContainer -or $file.Length -le 100 -or
            ($file.Attributes -band [IO.FileAttributes]::ReparsePoint) -or $seen.ContainsKey($id)) {
            throw "Missing, redirected or duplicate regional photo $id"
        }
        $order+=$id
        $seen[$id]=$true
    }
    if ($Name -in 'regional_vault','regional_vault_guard','regional_vault_watch','regional_vault_reply') {
        $guard=$Name -ceq 'regional_vault_guard'
        $uses=@($Section -cmatch '^\[ATLAS\] VAULT_USE ')
        $actions='WEST_USE','EAST_USE','TAKE','OPEN','RETRY'
        $frames='entry','water','first'
        $result='REGIONAL_VAULT_OK wet=true dry=true claimed=true shortcut=true rejoin=true swords=1 clicks=5 retry=true '
        if ($guard) {
            $frames+='dry_exit'
            $actions='WEST_USE/EAST','WEST_USE/WEST','WEST_USE/REOPEN','WEST_USE/RECLOSE',
                'WEST_USE/FULL','WEST_USE/TAKE','OPEN/PAID','RETRY/PAID'
            $result='REGIONAL_VAULT_GUARD_OK wet=true dry=true claimed=true shortcut=true rejoin=true swords=1 clicks=8 retry=true handled=8 full=true reverse=true reflood=true receipt=5 revision=6 dryExit=true dryReturn=true '
            $events=@($Section -cmatch '^\[ATLAS\] VAULT_GUARD_(REQUEST|HANDLED) ')
            $notices=@($Section -cmatch '^\[ATLAS\] VAULT_GUARD_NOTICE ')
            if ($events.Count -ne 16 -or $notices.Count -ne 3 -or
                $notices[0] -cne '[ATLAS] VAULT_GUARD_NOTICE index=5 key=journey.crownatlas.reed.full' -or
                $notices[1] -cne '[ATLAS] VAULT_GUARD_NOTICE index=6 key=journey.crownatlas.reed.taken' -or
                $notices[2] -cne '[ATLAS] VAULT_GUARD_NOTICE index=8 key=journey.crownatlas.reed.empty' -or
                @($Section -ceq '[ATLAS] VAULT_GUARD_REFLOOD wet=true gate=closed').Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] VAULT_GUARD_DRY_EXIT dryExit=true wet=true gate=closed shortcut=false claimed=false revision=3 receipt=0 clicks=3 stairs=11 feet=').Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] VAULT_GUARD_DRY_RETURN dryReturn=true wet=true revision=3 clicks=3 stairs=11 feet=').Count -ne 1 -or
                @($Section -ceq '[ATLAS] VAULT_GUARD_REDRAIN dry=true gate=open').Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] VAULT_GUARD_PACK localQA=true original=0 flint=36 world=AtlasQA-').Count -ne 1 -or
                @($Section -ceq '[ATLAS] VAULT_GUARD_FULL refused=true receipt=0 freed=1 remaining=35').Count -ne 1 -or
                @($Section -ceq '[ATLAS] VAULT_GUARD_REWARD id=reed_warden swords=1 receipt=5 remaining=0').Count -ne 1) {
                throw 'Unverified high-water return, full pack or reward'
            }
            $keys=@($Section -cmatch '^\[ATLAS\] VAULT_GUARD_KEY ')
            if ($keys.Count -ne 5 -or $keys[0] -cne '[ATLAS] VAULT_GUARD_KEY tick=1 canceled=false swing=true' -or
                @($Section -ceq '[ATLAS] VAULT_GUARD_HOLD ticks=17 presses=1 canceled=4 requests=1 handled=1 released=true').Count -ne 1) {
                throw 'Missing continuous lever press or server receipt'
            }
            for ($i=1;$i -le 4;$i++) {
                if ($keys[$i] -cne "[ATLAS] VAULT_GUARD_KEY tick=$($i*4+1) canceled=true swing=false") {
                    throw "Unverified held lever repeat $i"
                }
            }
            $revision=0,1,2,3,4,4,5,6,6
            for ($i=0;$i -lt $actions.Count;$i++) {
                if ($events[2*$i] -cnotmatch "^\[ATLAS\] VAULT_GUARD_REQUEST index=$($i+1) t=(\d+) target=(.+) revision=$($revision[$i]) ") {
                    throw "Missing vault request $($i+1)"
                }
                $expected="[ATLAS] VAULT_GUARD_HANDLED index=$($i+1) t=$($Matches[1]) target=$($Matches[2]) revision=$($revision[$i+1]) "
                if (!$events[2*$i+1].StartsWith($expected,[StringComparison]::Ordinal)) {throw "Unpaired vault action $($i+1)"}
            }
        }
        $reply=$Name -ceq 'regional_vault_reply'
        $duel=$reply -or $Name -ceq 'regional_vault_watch'
        $frames+='second','sentry','reward'
        if ($duel) {
            $frames+='duel'
            $result=$result -creplace 'REGIONAL_VAULT_OK','REGIONAL_VAULT_WATCH_OK'
            if ($reply) {
                $frames+='counter'
                $retreat=@($Section -cmatch '^\[ATLAS\] VAULT_REPLY_')
                if ($retreat.Count -ne 3 -or
                    $retreat[0] -cnotmatch '^\[ATLAS\] VAULT_REPLY_HIT x=' -or
                    $retreat[1] -cnotmatch '^\[ATLAS\] VAULT_REPLY_LEFT hp=(\d+\.\d+) ' -or
                    !$retreat[2].StartsWith("[ATLAS] VAULT_REPLY_HOME hp=$($Matches[1]) quiet=12 ")) {
                    throw 'Sentry failed to counter or disengage in the cross aisle'
                }
            }
        }
        $frames+='exit','sentry_back','rejoin'
        $proof=@($Section -cmatch '^\[ATLAS\] VAULT_WATCH_(SEEN|ENTER|FALL|DISK|BACK|OK) ')
        if (!$proof.Count -or $proof[0] -cnotmatch '^\[ATLAS\] VAULT_WATCH_SEEN id=([a-f0-9-]{36}) count=1 hp=20 ') {
            throw 'No west guard in view'
        }
        $id=$Matches[1]
        if ($guard) {
            $retreat=@($Section -cmatch '^\[ATLAS\] VAULT_GUARD_(WINDUP|RETREAT|CLEAR) ')
            if ($retreat.Count -ne 3 -or
                $retreat[0] -cnotmatch "^\[ATLAS\] VAULT_GUARD_WINDUP id=$id t=\d+ span=[1-9]\d* " -or
                $retreat[1] -cnotmatch "^\[ATLAS\] VAULT_GUARD_RETREAT id=$id t=\d+ " -or
                $retreat[2] -cnotmatch "^\[ATLAS\] VAULT_GUARD_CLEAR id=$id t=\d+ quiet=(\d+) recalled=true hp=20 " -or
                [int]$Matches[1] -lt 41) {throw 'Unverified retreat or pursuit past the west aisle'}
        }
        $receipt=if ($guard) {5} else {3}
        $hp=if ($duel) {0} else {20}
        $live=if ($duel) {0} else {1}
        $n=if ($duel) {3} else {1}
        $clicks=@($Section -cmatch '^\[ATLAS\] VAULT_WATCH_CLICK ')
        $swings=@($Section -cmatch '^\[ATLAS\] VAULT_WATCH_SWING ')
        $hits=@($Section -cmatch '^\[ATLAS\] VAULT_WATCH_HIT ')
        if ($proof.Count -ne $n+3 -or
            $proof[$n] -cnotmatch "^\[ATLAS\] VAULT_WATCH_DISK id=$id hp=$hp\.0 receipt=$receipt revision=$($receipt+1) " -or
            $proof[$n+1] -cnotmatch "^\[ATLAS\] VAULT_WATCH_BACK id=$id count=$live hp=$hp " -or
            $proof[$n+2] -cnotmatch "^\[ATLAS\] VAULT_WATCH_OK id=$id duel=$($duel.ToString().ToLowerInvariant()) swords=1 receipt=$receipt swings=$($swings.Count) hits=$($hits.Count) " -or
            $clicks.Count -ne $swings.Count -or $hits.Count -gt $swings.Count -or
            ($duel -and (!$hits.Count -or $proof[1] -cnotmatch '^\[ATLAS\] VAULT_WATCH_ENTER ' -or
                $proof[2] -cnotmatch "^\[ATLAS\] VAULT_WATCH_FALL id=$id hp=0 hits=$($hits.Count) wear=[1-9]\d* ")) -or
            (!$duel -and ($swings.Count -or @($Section -cmatch '^\[ATLAS\] VAULT_WATCH_COUNTER ').Count))) {
            throw 'West guard combat, bypass or save mismatch'
        }
        if ($duel) {Assert-SurveySentryVigor $Section $swings $id $reply}
        if ($Name -ceq 'regional_vault_watch') {
            $answers=@($Section -cmatch '^\[ATLAS\] VAULT_WATCH_RELEASE t=\d+ raised=\d+ elapsed=10 span=10 ')
            if (!$answers.Count) {throw 'Missing observed ten-tick guard response'}
            foreach ($answer in $answers) {
                if ($answer -cnotmatch ' t=(\d+) raised=(\d+) ' -or [long]$Matches[1]-[long]$Matches[2] -ne 10) {
                    throw 'Incorrect west guard response interval'
                }
                $start=$Matches[2]
                if (@($Section -cmatch "^\[ATLAS\] VAULT_WATCH_RAISE t=$start span=10 ").Count -ne 1) {
                    throw 'Missing start of west guard response'
                }
            }
        }
        $previous=-10L
        for ($i=0;$i -lt $swings.Count;$i++) {
            if ($clicks[$i] -cnotmatch "^\[ATLAS\] VAULT_WATCH_CLICK index=$($i+1) tick=\d+ charge=(1\.0|0\.99\d*) " -or
                $swings[$i] -cnotmatch "^\[ATLAS\] VAULT_WATCH_SWING index=$($i+1) t=(\d+) gap=\d+ charge=(1\.0|0\.99\d*) damage=5\.0 speed=2\.0 angle=" -or
                [long]$Matches[1]-$previous -lt 10) {throw "Unverified west sword swing $($i+1)"}
            $previous=[long]$Matches[1]
        }
        if (($order -join ',') -cne ('regional_vault_'+($frames -join ',regional_vault_')) -or
            @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:reed ').Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Name .* mode=SURVIVAL ").Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] VAULT_DISK world=AtlasQA-[a-f0-9-]{36} swords=1 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] VAULT_LOGIN world=AtlasQA-[a-f0-9-]{36} dry=true claimed=true shortcut=true swords=1 ').Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] $result").Count -ne 1 -or
            $uses.Count -ne $actions.Count) {throw 'Incomplete Reed Bay vault journey'}
        for ($i=0;$i -lt $actions.Count;$i++) {
            if ($uses[$i] -cnotmatch "^\[ATLAS\] VAULT_USE index=$($i+1) step=$($actions[$i]) ") {
                throw "Unexpected vault interaction $($uses[$i])"
            }
        }
    } elseif ($Name -in 'regional_front_food','regional_front_pass') {
        $sequence='regional_front_price,regional_front_paid,regional_east_desk,regional_east_road,regional_east_reed,regional_east_change,regional_east_alley,regional_front_flag,regional_front_muster,regional_front_food,regional_front_pledge,regional_front_given,regional_front_away,regional_front_returned'
        $pass=$Name -ceq 'regional_front_pass'
        if ($pass) {$sequence=$sequence.Replace('regional_front_given,regional_front_away','regional_front_cancelled,regional_front_away,regional_front_announced')}
        $tickets=@($Section -cmatch '^\[ATLAS\] EAST_TICKET ')
        $arrivals=@($Section -cmatch '^\[ATLAS\] EAST_LAND ')
        if (($order -join ',') -cne $sequence -or
            @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:main ').Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Name .* mode=SURVIVAL ").Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] FRONT_BUY seller=[a-f0-9-]{36} cost=2 silver=4 food=3$').Count -ne 1 -or
            $tickets.Count -ne 1 -or $arrivals.Count -ne 1 -or
            $tickets[0] -cne '[ATLAS] EAST_TICKET from=0 to=3 price=1 purse=4' -or
            $arrivals[0] -cnotmatch '^\[ATLAS\] EAST_LAND town=3 silver=3 ' -or
            @($Section -cmatch '^\[ATLAS\] EAST_CHANGE from=3 to=158 silver=3 guide=true ').Count -ne 1 -or
            @($Section -ceq '[ATLAS] EAST_ALLEY town=3 alley=true post=true selected=false silver=3').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] FRONT_TRANSFER rides=1 arrivals=1 silver=3 fare=1 guide=true alley=true ').Count -ne 1) {
            throw 'Missing real supply purchase, single fare or transfer on foot'
        }
        $muster=@($Section -cmatch '^\[ATLAS\] FRONT_MUSTER ')
        $posts=@($Section -cmatch '^\[ATLAS\] FRONT_POST ')
        if ($posts.Count -ne 2 -or $posts[0] -cnotmatch ' n=1 side=1 at=' -or $posts[1] -cnotmatch ' n=2 side=1 at=' -or
            @($Section -cmatch '^\[ATLAS\] FRONT_TURN banner=').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] FRONT_(CHOICE|BLOW) ').Count -ne 0 -or
            $muster.Count -ne 1 -or $muster[0] -cnotmatch '^\[ATLAS\] FRONT_MUSTER batch=([a-f0-9-]{36}) red=2 bay=2 hp=80 owner=1$') {
            throw 'Courier did not visit the red post twice as a neutral traveller'
        }
        $battle=$Matches[1]
        $disk=@($Section -cmatch '^\[ATLAS\] FREE_MARCH_DISK ')
        if ($disk.Count -ne 1 -or $disk[0] -cnotmatch '^\[ATLAS\] FREE_MARCH_DISK world=(AtlasQA-[a-f0-9-]{36}) silver=3 ') {
            throw 'Missing courier save'
        }
        $saved=$Matches[1]
        if (@($Section -cmatch "^\[ATLAS\] FREE_MARCH_LOGIN world=$saved silver=3 ").Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] FRONT_REJOIN batch=$battle tick=\d+$").Count -ne 1 -or
            @($Section -ceq "[ATLAS] FRONT_START batch=$battle wait=3000 joined=false").Count -ne 1) {
            throw 'Missing same-world reload or distant battle'
        }
        if ($pass) {
            if (@($Section -ceq "[ATLAS] FRONT_KEPT batch=$battle side=0 food=3 silver=3 revision=1 allegiance=0").Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] FRONT_GIVEN ').Count -ne 0 -or
                @($Section -ceq "[ATLAS] FRONT_END batch=$battle ticks=1100 owner=2 held=0 health=0.0,2.0,0.0,18.5").Count -ne 1 -or
                @($Section -cmatch "^\[ATLAS\] FRONT_NOTICE batch=$battle owner=2 feet=").Count -ne 1 -or
                @($Section -cmatch "^\[ATLAS\] REGIONAL_FRONT_PASS_OK fixture=false silver=3 food=3 posts=2 joined=false owner=2 announced=2 saved=true remote=1100 hp=20\.0 walked=[\d.]+ batch=$battle$").Count -ne 1) {
                throw 'Missing refusal, preserved provisions or remote change of control'
            }
        } elseif (@($Section -ceq "[ATLAS] FRONT_GIVEN batch=$battle side=1 food=0 silver=3 revision=2 allegiance=0").Count -ne 1 -or
            @($Section -ceq "[ATLAS] FRONT_END batch=$battle ticks=1100 owner=1 held=0 health=0.0,15.5,0.0,15.5").Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_FRONT_FOOD_OK fixture=false silver=3 food=0 posts=2 joined=false owner=1 saved=true remote=1100 hp=20\.0 walked=[\d.]+ batch=$battle$").Count -ne 1) {
            throw 'Missing provision receipt, same-world reload or remote truce'
        }
    } elseif ($Name -ceq 'regional_reed_mark') {
        Assert-SurveyReedMark $Section $order
    } elseif ($Name -ceq 'regional_reed_appeal') {
        Assert-SurveyReedAppeal $Section $order
    } elseif ($Name -ceq 'regional_front_muster') {
        Assert-SurveyMuster $Section $order
    } elseif ($Name -ceq 'regional_belfry') {
        Assert-SurveyBelfry $Section $order
    } elseif ($Name -ceq 'regional_abbey_bow') {
        Assert-SurveyAbbey $Section $order
    } elseif ($Name -ceq 'regional_abbey_range') {
        Assert-SurveyRange $Section $order
    } elseif ($Name -ceq 'regional_abbey_stalk') {
        Assert-SurveyStalk $Section $order
    } elseif ($Name -ceq 'regional_abbey_fleece') {
        Assert-SurveyFleece $Section $order
    } elseif ($Name -ceq 'regional_sand_wagon') {
        Assert-SurveySandWagon $Section $order
    } elseif ($Name -ceq 'regional_sand_supply') {
        Assert-SurveySandSupply $Section $order
    } elseif ($Name -ceq 'regional_sand_hire') {
        Assert-SurveySandJoin $Section $order -Paid
    } elseif ($Name -ceq 'regional_sand_reserve') {
        Assert-SurveySandJoin $Section $order -Paid -Reserve
    } elseif ($Name -ceq 'regional_sand_flank') {
        Assert-SurveySandJoin $Section $order -Paid -Reserve -Flank
    } elseif ($Name -ceq 'regional_sand_news') {
        Assert-SurveySandNews $Section $order
    } elseif ($Name -ceq 'regional_sand_intel') {
        Assert-SurveySandIntel $Section $order
    } elseif ($Name -ceq 'regional_sand_join') {
        Assert-SurveySandJoin $Section $order
    } elseif ($Name -ceq 'regional_sand_pact') {
        Assert-SurveySandPact $Section $order
    } elseif ($Name -ceq 'regional_battle_mark') {
        Assert-SurveyBattleMark $Section $order
    } elseif ($Name -ceq 'regional_sand_field') {
        Assert-SurveySandField $Section $order
    } elseif ($Name -ceq 'regional_bend_aid') {
        & (Join-Path $PSScriptRoot 'AssertBendAid.ps1') -Section $Section -Order $order
    } elseif ($Name -ceq 'regional_west_volley') {
        $sale=@($Section -cmatch '^\[ATLAS\] REGIONAL_WEST_TRADE_OK ')
        if ($sale.Count -ne 1 -or $order.Count -ne 15) {throw 'Missing trade before resupply'}
        $last=[array]::IndexOf($Section,$sale[0])
        Assert-SurveyWestTrade $Section[0..$last] $order[0..9] -Volley
        & (Join-Path $PSScriptRoot 'AssertWestVolley.ps1') -Section $Section -Order $order
    } elseif ($Name -ceq 'regional_west_trade') {
        Assert-SurveyWestTrade $Section $order
    } elseif ($Name -ceq 'regional_west_guide') {
        Assert-SurveyWestGuide $Section $order
    } elseif ($Name -ceq 'regional_west_relic') {
        & (Join-Path $PSScriptRoot 'AssertWestRelic.ps1') -Section $Section -Order $order
    } elseif ($Name -ceq 'regional_west_flag') {
        & (Join-Path $PSScriptRoot 'AssertWestFlag.ps1') -Section $Section -Order $order
    } elseif ($Name -cin 'regional_west_pack','regional_west_post_road') {
        & (Join-Path $PSScriptRoot 'AssertWestPack.ps1') -Section $Section -Order $order -Route $Name
    } elseif ($Name -ceq 'regional_west_bearing') {
        & (Join-Path $PSScriptRoot 'AssertWestDawn.ps1') -Section $Section -Order $order -Bearing
    } elseif ($Name -ceq 'regional_west_dawn') {
        & (Join-Path $PSScriptRoot 'AssertWestDawn.ps1') -Section $Section -Order $order
    } elseif ($Name -ceq 'regional_west_cross') {
        & (Join-Path $PSScriptRoot 'AssertWestDawn.ps1') -Section $Section -Order $order -Cross
    } elseif ($Name -ceq 'regional_west_transfer') {
        & (Join-Path $PSScriptRoot 'AssertWestTransfer.ps1') -Section $Section -Order $order
    } elseif ($Name -ceq 'regional_west_wing') {
        & (Join-Path $PSScriptRoot 'AssertWestWing.ps1') -Section $Section -Order $order
    } elseif ($Name -ceq 'regional_west_join') {
        Assert-SurveyWestJoin $Section $order
    } elseif ($Name -ceq 'regional_west_rally') {
        Assert-SurveyWestBattle $Section $order -Rally
    } elseif ($Name -ceq 'regional_west_battle') {
        Assert-SurveyWestBattle $Section $order
    } elseif ($Name -ceq 'regional_west_bypass') {
        Assert-SurveyWestBattle $Section $order -Bypass
    } elseif ($Name -ceq 'regional_west_relay') {
        & (Join-Path $PSScriptRoot 'AssertWestRelay.ps1') -Section $Section -Order $order
    } elseif ($Name -ceq 'regional_west_detour') {
        Assert-SurveyWestDetour $Section $order
    } elseif ($Name -ceq 'regional_west_camp') {
        & (Join-Path $PSScriptRoot 'AssertWestCamp.ps1') -Section $Section -Order $order
    } elseif ($Name -ceq 'regional_west_scout') {
        & (Join-Path $PSScriptRoot 'AssertWestScout.ps1') -Section $Section -Order $order
    } elseif ($Name -ceq 'regional_west_horn') {
        & (Join-Path $PSScriptRoot 'AssertWestHorn.ps1') -Section $Section -Order $order
    } elseif ($Name -ceq 'regional_west_rider') {
        & (Join-Path $PSScriptRoot 'AssertWestRider.ps1') -Section $Section -Order $order
    } elseif ($Name -ceq 'regional_west_yield') {
        & (Join-Path $PSScriptRoot 'AssertWestRider.ps1') -Section $Section -Order $order -Verge
    } elseif ($Name -cin 'regional_bend','regional_bend_warn','regional_bend_barter') {
        Assert-SurveyBend $Name $Section $order
    } elseif ($Name -ceq 'regional_west_lamp') {
        Assert-SurveyWestPass $Section $order -Dusk
    } elseif ($Name -ceq 'regional_west_pass') {
        Assert-SurveyWestPass $Section $order
    } elseif ($Name -ceq 'regional_sand_march') {
        Assert-SurveySandMarch $Section $order
    } elseif ($Name -ceq 'regional_ridge_beacon') {
        & (Join-Path $PSScriptRoot 'AssertRidgeBeacon.ps1') -Section $Section -Order $order
    } elseif ($Name -cin @('regional_stress_48','regional_stress_96')) {
        & (Join-Path $PSScriptRoot 'AssertArmyStress.ps1') -Name $Name -Section $Section -Order $order -Folder $Folder
    } elseif ($Name -cin @('regional_bench_line','regional_bench_host')) {
        $size=if($Name -ceq 'regional_bench_line'){24}else{48}
        if (($order -join ',') -cne "${Name}_quiet,${Name}_line,${Name}_fight" -or
            @($Section -cmatch "^\[ATLAS\] ARMY_PREP roster=$size localQA=true ").Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] ARMY_CAMERA width=\d+ height=\d+ cap=120 vsync=false ').Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_ARMY_BENCH_OK roster=$size injured=\d+ inputs=0 windows=4$").Count -ne 1) {
            throw 'Missing Sandford benchmark camera, scale or witness'
        }
        $hits=@($Section -cmatch "^\[ATLAS\] ARMY_CONTACT roster=$size start=1405 end=1804 phase=WAR ticks=400 hurt=")
        if($hits.Count -ne 1 -or $hits[0] -cnotmatch ' hurt=(\d+)$' -or [int]$Matches[1] -lt 2 -or [int]$Matches[1] -gt $size -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_ARMY_BENCH_OK roster=$size injured=$($Matches[1]) inputs=0 windows=4$").Count -ne 1) {
            throw 'Expected 400 actual battle ticks and verified injuries in the same interval'
        }
        $expected=@{quiet=400;march=275;ranks=285;fight=400}
        foreach($part in $expected.Keys){
            $s=@($Section -cmatch "^\[ATLAS\] ARMY_PERF roster=$size part=$part ")
            if($s.Count -ne 1 -or $s[0] -cnotmatch ' frames=(\d+) fps=([\d.]+) low1=([\d.]+) frame99=([\d.]+) live=(\d+)-(\d+) chunks=(\d+) entities=(\d+) paths=(\d+) heapMiB=(\d+) mspt n=(\d+) avg=([\d.]+) p95=([\d.]+) p99=([\d.]+) worst=([\d.]+) over50=(\d+)$'){
                throw "Missing benchmark data $part"
            }
            if([int]$Matches[1] -lt 100 -or [double]$Matches[2] -le 0 -or [double]$Matches[3] -le 0 -or
                [double]$Matches[4] -le 0 -or [int]$Matches[5] -gt [int]$Matches[6] -or [int]$Matches[7] -le 0 -or
                [int]$Matches[8] -lt [int]$Matches[6] -or [int]$Matches[10] -le 0 -or [int]$Matches[11] -ne $expected[$part] -or
                [double]$Matches[12] -le 0 -or [double]$Matches[13] -le 0 -or [double]$Matches[14] -lt [double]$Matches[13] -or
                [double]$Matches[15] -lt [double]$Matches[14] -or [int]$Matches[16] -gt $expected[$part] -or
                ($part -ceq 'quiet' -and [int]$Matches[6] -ne 0) -or ($part -cne 'quiet' -and [int]$Matches[6] -ne $size) -or
                ($part -cin @('march','ranks') -and [int]$Matches[5] -ne $size)){
                throw "Invalid benchmark observations $part"
            }
        }
    } elseif ($Name -ceq 'regional_sand_relief') {
        Assert-SurveySandRelief $Section $order
    } elseif ($Name -ceq 'regional_arrow_exit') {
        Assert-SurveyArrowExit $Section $order
    } elseif ($Name -ceq 'regional_patrol_order') {
        Assert-SurveyPatrolOrder $Section $order
    } elseif ($Name -ceq 'regional_patrol_advance') {
        Assert-SurveyPatrolAdvance $Section $order
    } elseif ($Name -ceq 'regional_patrol_exit') {
        & (Join-Path $PSScriptRoot 'AssertPatrolExit.ps1') -Section $Section -Order $order
    } elseif ($Name -ceq 'regional_patrol_scout') {
        Assert-SurveyPatrolScout $Section $order
    } elseif ($Name -cin 'regional_patrol_supply','regional_patrol_rearm') {
        Assert-SurveyPatrolSupply $Section $order ($Name -ceq 'regional_patrol_rearm')
    } elseif ($Name -ceq 'regional_patrol_bow') {
        Assert-SurveyPatrolBow $Section $order
    } elseif ($Name -ceq 'regional_patrol_screen') {
        Assert-SurveyPatrolBow $Section $order -Screen
    } elseif ($Name -ceq 'regional_sand_scope') {
        Assert-SurveySandScope $Section $order
    } elseif ($Name -ceq 'regional_sand_aid') {
        Assert-SurveySandAid $Section $order
    } elseif ($Name -ceq 'regional_front_field') {
        Assert-SurveyField $Section $order
    } elseif ($Name -in 'regional_front','regional_front_join','regional_front_service','regional_front_fare','regional_front_bows','regional_front_captain','regional_front_patrol','regional_front_rescue','regional_front_pay','regional_front_post') {
        $postRun=$Name -ceq 'regional_front_post'
        $payRun=$Name -ceq 'regional_front_pay'
        $rescue=$Name -ceq 'regional_front_rescue'
        $patrol=$rescue -or $Name -ceq 'regional_front_patrol'
        $captain=$patrol -or $Name -ceq 'regional_front_captain'
        $bows=$Name -ceq 'regional_front_bows'
        $fareRide=$Name -ceq 'regional_front_fare'
        $service=$payRun -or $captain -or $bows -or $fareRide -or $Name -ceq 'regional_front_service'
        $joining=$service -or $Name -ceq 'regional_front_join'
        $mode=if ($joining) {'true'} else {'false'}
        $frames='flag','muster'
        if ($service) {$frames+='file','decline','enlisted','confirm','joined','strike'}
        elseif ($joining) {$frames+='offer','confirm','joined','left','refused','return','strike'}
        $frames+='clash','result'
        if ($service) {
            $frames+='merit','promoted'
            if ($payRun) {$frames+='pay_enemy','pay_ask','pay_cancel','pay_paid'}
            $frames+='reopened'
            if (!$payRun -and !$fareRide -and !$bows -and !$captain) {$frames+='retired'}
        }
        $sequence='regional_front_'+($frames -join ',regional_front_')
        if ($postRun) {
            $extra='other','ask','cancel','sealed','ticket','ride','home','reeve','read','back','paid','return','order'
            $sequence+=',regional_post_'+($extra -join ',regional_post_')
        }
        if ($fareRide) {$sequence+=',regional_east_ticket,regional_east_coast,regional_east_harbour'}
        if ($bows) {
            $more='offer','cancel','confirmed','neutral','ranks','draw','hit','resumed','verdict','post'
            $sequence+=',regional_bows_'+($more -join ',regional_bows_')
        }
        if ($captain) {
            $more='regular','hit','won','apply','cancel','rank','enemy','before','assist','plan','unchanged','issued','bows','neutral','dressed','resumed','line','clash','peace','expired'
            if ($patrol) {$more=$more[0..5]}
            $sequence+=',regional_captain_'+($more -join ',regional_captain_')
            if ($patrol) {
                $detail='terms','out','file','contact','fight','clear','resumed','home','closed'
                if ($rescue) {$detail='terms','out','file','warning','contact','fight','clear','aid','escort','resumed','home','closed'}
                $sequence+=',regional_detail_'+($detail -join ',regional_detail_')
            }
        }
        $muster=@($Section -cmatch '^\[ATLAS\] FRONT_MUSTER ')
        if (($order -join ',') -cne $sequence -or
            @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:reed ').Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Name .* mode=SURVIVAL ").Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] FRONT_TURN banner=').Count -ne 1 -or
            $muster.Count -ne 1 -or $muster[0] -cnotmatch '^\[ATLAS\] FRONT_MUSTER batch=([a-f0-9-]{36}) red=2 bay=2 hp=80 owner=1$') {
            throw 'Missing Reed Bay start, road banner or four soldiers'
        }
        $battle=$Matches[1]
        $end=@($Section -cmatch '^\[ATLAS\] FRONT_END ')
        if (@($Section -ceq "[ATLAS] FRONT_START batch=$battle wait=3000 joined=$mode").Count -ne 1 -or
            $end.Count -ne 1 -or $end[0] -cnotmatch "^\[ATLAS\] FRONT_END batch=$battle ticks=(\d+) owner=([12]) held=[012] health=") {
            throw 'Missing or inconsistent battle clock'
        }
        $winner=$Matches[2]
        if ([long]$Matches[1] -lt 1 -or [long]$Matches[1] -gt 1100) {throw 'Battle clock out of bounds'}
        $red=@($Section -cmatch '^\[ATLAS\] FRONT_BLOW tick=\d+ side=1 target=2 slot=[35] ').Count
        $bay=@($Section -cmatch '^\[ATLAS\] FRONT_BLOW tick=\d+ side=2 target=1 slot=[01] ').Count
        $own=@($Section -cmatch '^\[ATLAS\] FRONT_BLOW tick=\d+ side=3 target=2 slot=[35] ').Count
        $posts=@($Section -cmatch '^\[ATLAS\] FRONT_POST ')
        $choices=@($Section -cmatch '^\[ATLAS\] FRONT_CHOICE ')
        if (!$red -or !$bay -or $red+$bay+$own -ne @($Section -cmatch '^\[ATLAS\] FRONT_BLOW ').Count) {
            throw 'Missing two-way melee damage or unrelated combatant'
        }
        if ($service) {
            $records=@($Section -cmatch '^\[ATLAS\] SERVICE_')
            $recordCount=if ($payRun -or $fareRide -or $bows -or $captain) {7} else {8}
            $postCount=if ($payRun) {5} else {3}
            $loginSilver=if ($payRun) {12} else {6}
            if (!$own -or $winner -ne '1' -or $posts.Count -ne $postCount -or $choices.Count -ne 1 -or
                $choices[0] -cne '[ATLAS] FRONT_CHOICE n=1 side=1' -or
                $posts[0] -cnotmatch ' n=1 side=1 at=' -or $posts[1] -cnotmatch ' n=2 side=1 at=' -or
                (!$payRun -and $posts[2] -cnotmatch ' n=3 side=1 at=') -or $records.Count -ne $recordCount -or
                $records[0] -cne '[ATLAS] SERVICE_DECLINE rank=CIVILIAN side=0 merit=0' -or
                $records[1] -cne '[ATLAS] SERVICE_RANK rank=RECRUIT side=0 merit=0' -or
                $records[2] -cne "[ATLAS] SERVICE_PENDING batch=$battle rank=RECRUIT side=1 merit=0" -or
                $records[3] -cne "[ATLAS] SERVICE_AWARD batch=$battle owner=1 rank=RECRUIT merit=1" -or
                $records[4] -cne '[ATLAS] SERVICE_RANK rank=REGULAR side=0 merit=1' -or
                $records[5] -cnotmatch "^\[ATLAS\] SERVICE_DISK world=(AtlasQA-[a-f0-9-]{36}) batch=$battle rank=REGULAR merit=1$") {
                throw 'Missing voluntary enlistment, earned victory or promotion on disk'
            }
            $saved=$Matches[1]
            if ($records[6] -cnotmatch "^\[ATLAS\] SERVICE_LOGIN world=$saved silver=$loginSilver feet=") {
                throw 'Wrong service world or purse after rejoining'
            }
            if ($payRun) {Assert-SurveyPay $Section $battle $saved}
            elseif ($bows) {Assert-SurveyBows $Section $battle $saved}
            elseif ($captain) {Assert-SurveyCaptain $Section $battle $saved -Patrol:$patrol -Rescue:$rescue}
            elseif ($fareRide) {
                $receipts=@($Section -cmatch '^\[ATLAS\] (FRONT_FARE|EAST_TICKET|EAST_LAND|FRONT_SEAT|FRONT_SERVICE_OK) ')
                if ($receipts.Count -ne 5 -or
                    $receipts[0] -cne "[ATLAS] FRONT_FARE batch=$battle from=3 to=158 base=2 quote=1 rank=REGULAR silver=6" -or
                    $receipts[1] -cne '[ATLAS] EAST_TICKET from=3 to=158 price=1 purse=6' -or
                    $receipts[2] -cnotmatch '^\[ATLAS\] EAST_LAND town=158 silver=5 metres=[\d.]+ feet=' -or
                    $receipts[3] -cnotmatch '^\[ATLAS\] FRONT_SEAT rides=1 arrivals=1 silver=5 fare=1 ghost=false driven=[\d.]+ maxStride=[\d.]+ seated=\d+$' -or
                    $receipts[4] -cne "[ATLAS] FRONT_SERVICE_OK batch=$battle announced=3 awards=1 retired=false merit=1") {
                    throw 'Missing regular fare, real trip, return to gate or single charge'
                }
            } elseif ($records[7] -cne '[ATLAS] SERVICE_RANK rank=RETIRED side=0 merit=1' -or
                @($Section -ceq "[ATLAS] FRONT_SERVICE_OK batch=$battle announced=2 awards=1 retired=true merit=1").Count -ne 1) {
                throw 'Wrong service world, purse or merit on retirement'
            }
        } elseif ($joining) {
            if (!$own -or $posts.Count -ne 3 -or $choices.Count -ne 3 -or
                $posts[0] -cnotmatch ' n=1 side=1 at=' -or $posts[1] -cnotmatch ' n=2 side=2 at=' -or
                $posts[2] -cnotmatch ' n=3 side=1 at=' -or $choices[0] -cnotmatch ' n=1 side=1$' -or
                $choices[1] -cnotmatch ' n=2 side=-1$' -or $choices[2] -cnotmatch ' n=3 side=1$') {
                throw 'Missing voluntary enlistment, withdrawal, return or unarmed hit'
            }
        } elseif ($own -or $posts.Count -or $choices.Count) {throw 'Observer interfered in battle'}
        if ($postRun) {Assert-SurveyPost $Section $battle $winner $end[0]}
        $hp=if ($joining) {'[\d.]+'} else {'20\.0'}
        $silver=if ($fareRide) {5} elseif ($payRun) {12} else {6}
        if (@($Section -cmatch "^\[ATLAS\] REGIONAL_FRONT_OK join=$mode fixture=false redHits=$red bayHits=$bay ownHits=$own posts=$($posts.Count) changes=$($choices.Count) owner=$winner announced=$winner silver=$silver hp=$hp walked=[\d.]+ seen=\d+$").Count -ne 1) {
            throw 'Unverified result, resources or observer health'
        }
    } elseif ($Name -eq 'regional_coach') {
        if (($order -join ',') -cne 'regional_coach_desk,regional_coach_road,regional_coach_birch,regional_coach_north,regional_coach_city,regional_coach_left' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_COACH_OK rides=3 arrivals=2 shift=1 silver=2 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] COACH_CHANGE from=1 here=0 next=2 gap=240').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] COACH_TICKET ').Count -ne 3) {throw 'Incomplete coach journey'}
    } elseif ($Name -ceq 'regional_escort_passing') {
        $legs=@($Section -cmatch '^\[ATLAS\] PASS_ROUTE ' | ForEach-Object {$_ -creplace '^.* stage=([A-Z]+) .*$', '$1'})
        if (($order -join ',') -cne 'regional_passing_yield,regional_passing_cross,regional_passing_paid' -or
            ($legs -join ',') -cne 'ROAD,FORK,WOODS,CLEAR,ARRIVED' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_escort_passing .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] PASS_FIXTURE localQA=true first=RETREATED stolen=2 publicOnly=true until=23999 balance=6 private=0 world=AtlasQA-').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] PASS_DISPATCH public=[0-9]+ step=781 batch=').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] PASS_OLD referenceOnly=true forward=blocked north=blocked south=blocked reverse=blocked actualPack=').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] PASS_YIELD stage=CLEAR silver=6 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] PASS_CROSS stage=CLEAR ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] PASS_ARRIVE stage=ARRIVED silver=6 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] SADDLE_EARN start=6 pay=6 silver=12 job=').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_ESCORT_PASSING_OK sold=4 deliveries=1 payout=6 silver=12 duplicate=false public=').Count -ne 1) {
            throw 'Missing live fourth-run obstruction, passing manoeuvre or private payment proof'
        }
    } elseif ($Name -in 'regional_saddle','regional_saddlebags','regional_land','regional_iron','regional_coach_horse','regional_order','regional_estate','regional_birch_office','regional_birch_relief') {
        $withHorse=$Name -eq 'regional_coach_horse'
        $bags=$Name -eq 'regional_saddlebags'
        $office=$Name -eq 'regional_birch_office'
        $birchAid=$Name -eq 'regional_birch_relief'
        $estate=$office -or $birchAid -or $Name -eq 'regional_estate'
        $commission=$Name -eq 'regional_order'
        $iron=$estate -or $commission -or $withHorse -or $Name -eq 'regional_iron'
        $land=$iron -or $Name -eq 'regional_land'
        $expected=if ($land) {
            'regional_saddle_paid,regional_saddle_quote,regional_saddle_bought,regional_land_accept,regional_saddle_ride,regional_saddle_park,regional_saddle_rejoin,regional_land_road,regional_land_deliver,regional_land_iron'
        } elseif ($bags) {
            'regional_saddle_paid,regional_saddle_quote,regional_saddle_bought,regional_bags_hand,regional_bags_loaded,regional_saddle_ride,regional_saddle_park,regional_saddle_rejoin,regional_bags_restored,regional_bags_taken'
        } else {'regional_saddle_paid,regional_saddle_quote,regional_saddle_bought,regional_saddle_ride,regional_saddle_park,regional_saddle_rejoin'}
        if ($iron) {
            $expected=$expected.Replace('regional_land_road,','regional_land_road,regional_iron_goal_feed,')
            $expected+=',regional_iron_road,regional_iron_goal_iron,regional_iron_north,regional_iron_sold'
        }
        $outcome=if ($estate -or $commission -or $withHorse) {'REGIONAL_IRON_OK'} else {$Name.ToUpperInvariant()+'_OK'}
        $proof=if ($iron) {
            'deliveries=1 cost=12 advance=0 wage=4 sold=1 silver=7 supplied=1 next=5 woods=true same=true rejoin=true '
        } elseif ($land) {
            'deliveries=1 cost=12 advance=0 wage=4 iron=1 silver=1 woods=true same=true rejoin=true '
        } else {'deliveries=1 cost=12 silver=0 riding=true dismounted=true same=true rejoin=true '}
        if ($land) {
            $legs=@($Section -cmatch '^\[ATLAS\] LAND_(ACCEPT|REJOIN|DELIVER|IRON) ')
            if ($legs.Count -ne 4 -or $legs[0] -cnotmatch '^\[ATLAS\] LAND_ACCEPT silver=0 feed=1 iron=0 revision=1 horse=([a-f0-9-]{36})$') {
                throw 'Incomplete zero-capital freight departure'
            }
            $deed=$Matches[1]
            if ($iron -and (
                @($Section -cmatch "^\[ATLAS\] LAND_GUIDE cargo=feed target=bridge metres=[1-9]\d* mounted=true same=true revision=1 horse=$deed ").Count -ne 1 -or
                @($Section -cmatch "^\[ATLAS\] LAND_GUIDE cargo=iron target=north metres=[1-9]\d* mounted=true same=true revision=3 horse=$deed ").Count -ne 1
            )) {throw 'Missing mounted freight directions'}
            $sale=@($Section -cmatch '^\[ATLAS\] LAND_SELL ')
            if ($iron -and ($sale.Count -ne 1 -or
                $sale[0] -cne "[ATLAS] LAND_SELL silver=7 feed=0 iron=0 revision=4 horse=$deed") -or
                !$iron -and $sale.Count) {throw 'Iron took the wrong route or settled twice'}
            if ($legs[1] -cne "[ATLAS] LAND_REJOIN silver=0 feed=1 iron=0 revision=1 horse=$deed" -or
                $legs[2] -cne "[ATLAS] LAND_DELIVER silver=4 feed=0 iron=0 revision=2 horse=$deed" -or
                $legs[3] -cne "[ATLAS] LAND_IRON silver=1 feed=0 iron=1 revision=3 horse=$deed") {
                throw 'Changed packhorse, lost cargo or incorrect real payment'
            }
        }
        if ($withHorse) {
            $expected+=',regional_lead_wages,regional_lead_grain,regional_lead_choice,regional_lead_road,regional_lead_arrive,regional_lead_rejoin,regional_lead_cargo,regional_lead_wrong,regional_lead_position,regional_lead_south,regional_lead_return,regional_lead_stop'
            Assert-SurveyCoachHorse $Section $deed
        }
        if ($commission) {
            $expected='regional_order_offer,regional_order_signed,'+$expected+',regional_order_ready,regional_order_paid,regional_order_again'
            $receipts=@($Section -cmatch '^\[ATLAS\] (ORDER_|REGIONAL_ORDER_OK )')
            if ($receipts.Count -ne 5 -or @($Section -cmatch '^\[ATLAS\] .*(_FIXTURE|WORKS_CLOCK) ').Count -or
                $receipts[0] -cnotmatch '^\[ATLAS\] ORDER_SIGN declined=true bonus=([1-9]\d*) silver=6$') {
                throw 'Incomplete commission acceptance'
            }
            $bonus=[long]$Matches[1]
            $paid=7+$bonus
            if ($receipts[1] -cne '[ATLAS] ORDER_LOAD done=1 escort=1 freight=0 silver=12' -or
                $receipts[2] -cne "[ATLAS] ORDER_REJOIN done=1 bonus=$bonus horse=$deed" -or
                $receipts[3] -cne '[ATLAS] ORDER_LOAD done=2 escort=1 freight=1 silver=4' -or
                $receipts[4] -cnotmatch "^\[ATLAS\] REGIONAL_ORDER_OK fixture=false escort=1 freight=1 rejoin=true repeat=false before=7 bonus=$bonus silver=$paid walked=[\d.]+ horse=$deed$") {
                throw 'Lost commission, skipped delivery or incorrect bonus'
            }
        }
        if ($estate) {
            $expected+=',regional_estate_double,regional_estate_ready,regional_estate_smith,regional_estate_confirm,regional_estate_deed'
            $trips=@($Section -cmatch '^\[ATLAS\] ESTATE_TRIP ')
            if ($trips.Count -lt 3 -or
                @($Section -cmatch '^\[ATLAS\] ESTATE_START silver=6 fixture=false$').Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] .*(_FIXTURE|WORKS_CLOCK) ').Count -or
                @($Section -cmatch '^\[ATLAS\] ESTATE_READY ').Count -ne 1) {throw 'Unverified estate start or credit'}
            $cash=0
            for ($j=1; $j -le $trips.Count; $j++) {
                $supply=2*$j-1
                if ($trips[$j-1] -cnotmatch "^\[ATLAS\] ESTATE_TRIP round=$j silver=(\d+) delivered=$j supplied=$supply revision=\d+$" -or
                    $cash -ge 36 -or [long]$Matches[1] -le $cash) {throw 'Missing or extra estate circuit'}
                $cash=[long]$Matches[1]
            }
            $total=$trips.Count
            $left=$cash-36
            if ($left -lt 0 -or
                @($Section -ceq "[ATLAS] ESTATE_READY silver=$cash cost=36 supplied=$supply rounds=$total").Count -ne 1 -or
                @($Section -cmatch "^\[ATLAS\] REGIONAL_ESTATE_OK fixture=false cost=36 paid=true before=$cash silver=$left delivered=$total supplied=$supply same=true rejoin=true .* horse=$deed$").Count -ne 1) {
                throw 'Missing or incorrect deed payment'
            }
            if ($office) {
                $expected+=',regional_office_offer,regional_office_take,regional_office_confirm,regional_office_ready,regional_office_rejoin,regional_office_leave,regional_office_used'
                $officeLog=@($Section -cmatch '^\[ATLAS\] (OFFICE_|REGIONAL_BIRCH_OFFICE_OK )')
                if ($officeLog.Count -ne 7 -or
                    $officeLog[0] -cnotmatch "^\[ATLAS\] OFFICE_DISK world=(AtlasQA-[0-9a-f-]{36}) silver=$left stock=1 serving=true ready=true$") {
                    throw 'Missing appointment, stock or reserve at save'
                }
                $officeWorld=$Matches[1]
                if ($officeLog[1] -cnotmatch "^\[ATLAS\] OFFICE_LOGIN world=$officeWorld silver=$left feet=" -or
                    $officeLog[2] -cnotmatch '^\[ATLAS\] OFFICE_DAWN from=9200 to=25500 game=\d+ stock=1 serving=false ready=true$' -or
                    $officeLog[3] -cnotmatch '^\[ATLAS\] OFFICE_CART batch=([0-9a-f-]{36}) loaded=4 road=main guards=3$') {
                    throw 'Missing handback or morning cart after reload'
                }
                $officeBatch=$Matches[1]
                if ($officeLog[4] -cne "[ATLAS] OFFICE_ALARM batch=$officeBatch rescue=720 ready=true" -or
                    $officeLog[5] -cne "[ATLAS] OFFICE_DELIVERED batch=$officeBatch sold=3 lost=1 tomorrow=1 silver=$left stock=1" -or
                    $officeLog[6] -cne "[ATLAS] REGIONAL_BIRCH_OFFICE_OK silver=$left horse=$deed batch=$officeBatch stock=1 serving=false issued=1 cancelled=true rejoin=true sold=3 lost=1 tomorrow=1") {
                    throw 'Incorrect emergency fitting, bridge market or purse after resignation'
                }
            }
            if ($birchAid) {
                $expected+=',regional_birch_aid_offer,regional_birch_aid_take,regional_birch_aid_return,regional_birch_aid_confirm,regional_birch_aid_paid,regional_birch_aid_rejoin,regional_birch_aid_leave,regional_birch_aid_market'
                $aidLog=@($Section -cmatch '^\[ATLAS\] (BIRCH_AID_|REGIONAL_BIRCH_RELIEF_OK )')
                if ($left -lt 2 -or $aidLog.Count -ne 8 -or
                    $aidLog[0] -cnotmatch "^\[ATLAS\] BIRCH_AID_DAWN from=9200 to=25500 game=\d+ silver=$left ready=false$" -or
                    $aidLog[1] -cnotmatch '^\[ATLAS\] BIRCH_AID_CART batch=([0-9a-f-]{36}) loaded=4 road=main guards=3$') {
                    throw 'Missing unfitted cart or unsupported funding'
                }
                $returned=$Matches[1]
                $paid=$left-2
                if ($aidLog[2] -cne "[ATLAS] BIRCH_AID_ALARM batch=$returned rescue=720 ready=false" -or
                    $aidLog[3] -cne "[ATLAS] BIRCH_AID_RETURN batch=$returned lost=2 cart=2 tomorrow=3 silver=$left" -or
                    $aidLog[4] -cnotmatch "^\[ATLAS\] BIRCH_AID_DISK world=(AtlasQA-[0-9a-f-]{36}) silver=$paid stock=2 distributed=2 cart=0 tomorrow=2$") {
                    throw 'Changed retreat, forecast, consumed cargo or silver at save'
                }
                $aidWorld=$Matches[1]
                if ($aidLog[5] -cnotmatch "^\[ATLAS\] BIRCH_AID_LOGIN world=$aidWorld silver=$paid feet=" -or
                    $aidLog[6] -cnotmatch '^\[ATLAS\] BIRCH_AID_MARKET from=25500 to=49500 price=2 stock=2 till=2 next=([0-9a-f-]{36}) road=woods loaded=4$') {
                    throw 'Missing relief at login or no new forest load'
                }
                $following=$Matches[1]
                if ($following -ceq $returned -or
                    $aidLog[7] -cne "[ATLAS] REGIONAL_BIRCH_RELIEF_OK silver=$paid horse=$deed batch=$returned next=$following cost=2 distributed=2 cart=0 lost=2 sold=0 price=2 stock=2 till=2 serving=false cancelled=true rejoin=true") {
                    throw 'Wrong shipment, morning account or market after resignation'
                }
            }
        }
        if (($order -join ',') -cne $expected -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Name .* mode=SURVIVAL ").Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] SADDLE_EARN start=6 pay=6 silver=12 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] SADDLE_CANCEL silver=12 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] SADDLE_DISK world=.* silver=0 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] SADDLE_LOGIN world=.* silver=0 ').Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] $outcome $proof").Count -ne 1) {throw 'Incomplete horse purchase and ride'}
        $cargo=@($Section -cmatch '^\[ATLAS\] BAGS_')
        if ($bags) {
            if ($cargo.Count -ne 5 -or $cargo[0] -cnotmatch '^\[ATLAS\] BAGS_FIXTURE source=portLedger visitedPort=false credit=4 spent=4 silver=0 grams=22000 red=([1-9]\d*) blue=([1-9]\d*)$' -or
                $Matches[1] -eq $Matches[2]) {throw 'Missing or ambiguous test cargo'}
            $serial=$Matches[2]
            if ($cargo[1] -cne "[ATLAS] BAGS_LOAD hand=1 horse=1 grams=11000 serial=$serial" -or
                $cargo[2] -cne "[ATLAS] BAGS_DISK hand=1 horse=1 serial=$serial" -or
                $cargo[3] -cnotmatch "^\[ATLAS\] BAGS_REJOIN hand=1 horse=1 grams=11000 serial=$serial riddenTicks=[1-9]\d*$" -or
                $cargo[4] -cne "[ATLAS] BAGS_UNLOAD hand=2 horse=0 grams=22000 serial=$serial") {throw 'Incomplete saddle manifest journey'}
        } elseif ($cargo.Count) {throw 'Unexpected test goods on ordinary ride'}
    } elseif ($Name -eq 'regional_works') {
        $frames='regional_works_forge,regional_works_quote,regional_works_cancel,regional_works_bought,regional_works_arms,regional_works_rejoin,regional_works_earned,regional_works_paid,regional_works_pause,regional_works_transfer,regional_works_sold'
        if (($order -join ',') -cne $frames -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_works .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] WORKS_FIXTURE source=localQA start=6 credit=30 silver=36').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] WORKS_CANCEL silver=36').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] WORKS_PREVIEW sold=true expected=([01]) displayed=\1 net=').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] WORKS_FORECAST day=1 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] WORKS_FORECAST day=2 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] WORKS_DISK ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] WORKS_LOGIN ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] WORKS_CLOCK localQA=true').Count -ne 2 -or
            @($Section -cmatch '^\[ATLAS\] WORKS_KEEP owner=true silver=5').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_WORKS_OK cost=36 earned=5 silver=29 made=1 arms=true paused=true rejoin=true duplicate=false sold=24').Count -ne 1) {throw 'Missing smithy purchase, settlement or sale'}
    } elseif ($Name -eq 'regional_skiff') {
        $frames='trail','west','arch','east','return','home'
        if (($order -join ',') -cne ('regional_skiff_'+($frames -join ',regional_skiff_')) -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_skiff .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] SKIFF_BOARD leg=[12] ').Count -ne 2 -or
            @($Section -cmatch '^\[ATLAS\] SKIFF_ARCH leg=[12] ').Count -ne 2 -or
            @($Section -cmatch '^\[ATLAS\] SKIFF_LAND leg=[12] .* dry=true$').Count -ne 2 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SKIFF_OK board=2 arches=2 dry=2 silver=6 empty=true ghost=false fixture=false ').Count -ne 1) {throw 'Incomplete skiff trip or loan still active'}
    } elseif ($Name -eq 'regional_reeve') {
        $frames='office','door','contact','greet','grain','ledger','back'
        if (($order -join ',') -cne ('regional_reeve_'+($frames -join ',regional_reeve_')) -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_reeve .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_REEVE_OK office=true sight=true worked=true grain=true ledger=true back=true silver=6 ').Count -ne 1) {throw 'Incomplete reeve visit or map evidence'}
    } elseif ($Name -in 'regional_capital_locker','regional_copper_locker') {
        $frames='greet','heavy','stored','directions','rejoin','full','returned'
        if ($Name -ceq 'regional_capital_locker') {$here='WHEAT';$away='COPPER'} else {$here='COPPER';$away='WHEAT'}
        $preset=$here.ToLowerInvariant()
        $events=@($Section -cmatch '^\[ATLAS\] (LOCKER_(FIXTURE|DISK|LOGIN)|CAPITAL_SPLIT|REGIONAL_CAPITAL_LOCKER_OK) ')
        if (($order -join ',') -cne ($Name+'_'+($frames -join (','+$Name+'_'))) -or
            @($Section -cmatch "^\[ATLAS\] PRESET confirmed=crownatlas:$preset ").Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Name .* mode=SURVIVAL ").Count -ne 1 -or
            $events.Count -ne 5 -or
            $events[0] -cne "[ATLAS] LOCKER_FIXTURE localQA=true grams=35600 damage=17 ingots=34 local=$here away=$away" -or
            $events[1] -cne '[ATLAS] CAPITAL_SPLIT iron=34/33/34 grams=34000/33000/34000' -or
            $events[2] -cnotmatch " LOCKER_DISK world=AtlasQA-[a-f0-9-]{36} packSword=0 local=$here away=$away feet=" -or
            $events[3] -cnotmatch ' LOCKER_LOGIN grams=34000 stored=1 fillers=35 feet=' -or
            $events[4] -cnotmatch " REGIONAL_CAPITAL_LOCKER_OK local=$here away=$away grams=35600/34000/35600 directions=true rejoin=true full=true sword=1 silver=6 walked=([\d.]+)$" -or
            [double]$Matches[1] -le 12) {throw 'Incomplete station storage, split, return, full pack refusal or other-town isolation'}
    } elseif ($Name -eq 'regional_reed_locker') {
        $frames='map','greet','heavy','stored','directions','rejoin','full','returned'
        if (($order -join ',') -cne ('regional_reed_locker_'+($frames -join ',regional_reed_locker_')) -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_reed_locker .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REED_LOCKER_GUIDE town=3 door=818,69,29 arrived=true ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] LOCKER_FIXTURE localQA=true grams=35600 damage=17 ingots=34 green=1').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] LOCKER_DISK world=AtlasQA-\S+ packSword=0 green=1 reed=1 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] LOCKER_LOGIN grams=34000 stored=1 fillers=35 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_REED_LOCKER_OK grams=35600/34000/35600 directions=true rejoin=true full=true sword=1 green=1 silver=6 ').Count -ne 1) {throw 'Incomplete Reed direction, inn storage, isolation or reload'}
    } elseif ($Name -eq 'regional_locker') {
        $frames='greet','heavy','stored','directions','rejoin','full','returned'
        if (($order -join ',') -cne ('regional_locker_'+($frames -join ',regional_locker_')) -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_locker .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] LOCKER_FIXTURE localQA=true grams=41000 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] LOCKER_DISK ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] LOCKER_LOGIN grams=32000 stored=1 fillers=35 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_LOCKER_OK grams=41000/32000/41000 directions=true rejoin=true full=true armour=1 silver=6 ').Count -ne 1) {throw 'Incomplete inn storage, directions or reload'}
    } elseif ($Name -ceq 'regional_oak_seat') {
        $labels='regional_house_poor,regional_house_offer,regional_house_owned,regional_house_inside'
        $labels+=',regional_oak_place,regional_oak_sit,regional_oak_rejoin,regional_oak_clear,regional_oak_road'
        $steps=@($Section -cmatch '^\[ATLAS\] (HOUSE_(POOR|CREDIT|CANCEL|PAID|DISK)|OAK_[A-Z_]+|REGIONAL_OAK_OK) ')
        $uuid='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
        if (($order -join ',') -cne $labels -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Name .* mode=SURVIVAL ").Count -ne 1 -or
            $steps.Count -ne 14 -or $steps[0] -cne '[ATLAS] HOUSE_POOR balance=6 price=30 active=false' -or
            $steps[1] -cnotmatch "^\[ATLAS\] HOUSE_CREDIT localQA=true from=6 delta=24 to=30 world=(AtlasQA-$uuid) source=VoyageBook\.credit$"){
            throw 'Missing chair visit or wrong QA funding'
        }
        $world=$Matches[1]
        if ($steps[2] -cnotmatch ' HOUSE_CANCEL balance=30 sold=false ' -or
            $steps[3] -cnotmatch " HOUSE_PAID price=30 balance=0 owner=($uuid) "){throw 'Wrong chair home purchase'}
        $owner=$Matches[1]
        if ($steps[4] -cne "[ATLAS] OAK_FIXTURE localQA=true version=1.20.1-3.0.4 item=another_furniture:oak_chair count=1 owner=$owner" -or
            $steps[5] -cnotmatch ' OAK_PLACED at=.+ charter=true$' -or
            $steps[6] -cnotmatch " OAK_SIT seat=($uuid) entities=1 hp=20 silver=0$"){throw 'Chair was not placed and occupied once'}
        $seat=$Matches[1]
        if ($steps[7] -cne "[ATLAS] OAK_DISK seat=$seat attach=true chairItems=0 hp=20" -or
            $steps[8] -cnotmatch " HOUSE_DISK world=$world owner=true balance=0 feet=" -or
            $steps[9] -cne "[ATLAS] OAK_REJOIN seat=$seat entities=1 hp=20 silver=0" -or
            $steps[10] -cne "[ATLAS] OAK_RISE seat=$seat entities=0 hp=20 silver=0" -or
            $steps[11] -cnotmatch ' OAK_BROKEN at=.+ mounted=false$' -or
            $steps[12] -cnotmatch ' OAK_DENIED at=.+ charter=true$' -or
            $steps[13] -cne "[ATLAS] REGIONAL_OAK_OK owner=$owner seat=$seat localQA=24 fixture=1 placed=1 broken=1 denied=1 chair=1 seats=0 balance=0 hp=20 charter=true seatedSave=true"){
            throw 'Incorrect rider persistence, chair count, street protection or owner'
        }
    } elseif ($Name -ceq 'regional_house_display') {
        $labels='regional_house_poor,regional_house_offer,regional_house_owned,regional_house_inside'
        $labels+=',regional_house_display_store,regional_house_display_wall,regional_house_display_rejoin,regional_house_display_full,regional_house_display_retained'
        $labels+=',regional_house_display_space,regional_house_display_taken,regional_house_display_empty,regional_house_display_back,regional_house_display_fourth'
        $steps=@($Section -cmatch '^\[ATLAS\] (HOUSE_(POOR|CREDIT|CANCEL|PAID|DISK|DISPLAY_[A-Z_]+)|REGIONAL_HOUSE_DISPLAY_OK) ')
        $uuid='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
        if (($order -join ',') -cne $labels -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Name .* mode=SURVIVAL ").Count -ne 1 -or
            $steps.Count -ne 32 -or $steps[0] -cne '[ATLAS] HOUSE_POOR balance=6 price=30 active=false' -or
            $steps[1] -cnotmatch "^\[ATLAS\] HOUSE_CREDIT localQA=true from=6 delta=24 to=30 world=(AtlasQA-$uuid) source=VoyageBook\.credit$"){
            throw 'Missing display visit or wrong QA funding'
        }
        $world=$Matches[1]
        if ($steps[2] -cnotmatch ' HOUSE_CANCEL balance=30 sold=false ' -or
            $steps[3] -cnotmatch " HOUSE_PAID price=30 balance=0 owner=($uuid) "){throw 'Wrong display home purchase'}
        $owner=$Matches[1]
        $events=@($steps | ForEach-Object {($_ -split ' ')[1] -creplace '^HOUSE_DISPLAY_',''})
        $path='HOUSE_POOR HOUSE_CREDIT HOUSE_CANCEL HOUSE_PAID FIXTURE USE OPEN STORED VIEW DISK HOUSE_DISK REJOIN VIEW USE OPEN REQUEST QUICK QUICK VIEW USE OPEN REQUEST QUICK QUICK VIEW DISK HOUSE_DISK REJOIN VIEW USE OPEN REGIONAL_HOUSE_DISPLAY_OK'
        if (($events -join ' ') -cne $path -or
            $steps[4] -cnotmatch " HOUSE_DISPLAY_FIXTURE localQA=true sword=1 damage=37 paper=36 owner=$owner tag=" -or
            $steps[7] -cnotmatch ' HOUSE_DISPLAY_STORED slot=0 count=1 full=36 cursor=0$' -or
            $steps[31] -cnotmatch " REGIONAL_HOUSE_DISPLAY_OK owner=$owner balance=0 price=30 localQA=24 swordQA=1 paperQA=36 stored=1 refused=1 taken=1 empty=true opens=4 rejoined=2 swords=1 damage=37 posts=4 "){
            throw 'Incomplete or repeated display action'
        }
        $views='wall','rejoin','retained','empty','back'
        $at=8,12,18,24,28
        for ($i=0;$i -lt 5;$i++) {
            if ($steps[$at[$i]] -cnotmatch " name=$($views[$i]) rendered=$([int]($i -lt 3)) frames=(\d+) same=true " -or
                [long]$Matches[1] -lt 6){throw 'Missing real display frames'}
        }
        foreach ($i in 0,1) {
            $j=9+16*$i
            if ($steps[$j] -cnotmatch " HOUSE_DISPLAY_DISK n=$($i+1) same=true slots=36 hand=$i paper=36$" -or
                $steps[$j+1] -cnotmatch " HOUSE_DISK world=$world owner=true balance=0 " -or
                $steps[$j+2] -cnotmatch " HOUSE_DISPLAY_REJOIN n=$($i+1) slot=$(1-$i) hand=$i owner=$owner "){
                throw 'Wrong house rejoin state'
            }
        }
        $at=6,14,20,30
        for ($i=0;$i -lt 4;$i++) {
            $j=$at[$i]
            if ($steps[$j-1] -cnotmatch " HOUSE_DISPLAY_USE n=$($i+1) " -or
                $steps[$j] -cnotmatch " HOUSE_DISPLAY_OPEN n=$($i+1) menu=([1-9]\d*) slot=$([int]($i -in 1,2)) hand=$([int]($i -eq 3)) "){
                throw 'Wrong display window or contents'
            }
            $menu=$Matches[1]
            if ($i -in 1,2) {
                if ($steps[$j+1] -cnotmatch " HOUSE_DISPLAY_REQUEST n=$i menu=$menu type=QUICK_MOVE slot=0$" -or
                    $steps[$j+2] -cnotmatch " HOUSE_DISPLAY_QUICK n=$i when=BEFORE menu=$menu slot=1 free=$($i-1) hand=0 tick=\d+$" -or
                    $steps[$j+3] -cnotmatch " HOUSE_DISPLAY_QUICK n=$i when=AFTER menu=$menu slot=$(2-$i) free=0 hand=$($i-1) tick=\d+$"){
                    throw 'Missing failed full transfer or successful withdrawal'
                }
            }
        }
    } elseif ($Name -eq 'regional_house_legacy') {
        $labels='regional_legacy_door,regional_legacy_pair,regional_legacy_repair,regional_legacy_return,regional_legacy_again'
        $uses=@($Section -cmatch '^\[ATLAS\] LEGACY_USE ')
        $menus=@($Section -cmatch '^\[ATLAS\] LEGACY_MENU ')
        if (($order -join ',') -cne $labels -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_house_legacy .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] LEGACY_FIXTURE localQA=true sold=false silver=6 pair=east paper=1 flint=1 door=missing stove=missing carpet=blue supplies=furnace,door world=AtlasQA-[a-f0-9-]{36}$').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] LEGACY_(BLOCKED|DENIED) ').Count -or $uses.Count -ne 8 -or $menus.Count -ne 4 -or
            @($Section -ceq '[ATLAS] LEGACY_REFUSED repaired=false quote=false').Count -ne 1 -or
            @($Section -ceq '[ATLAS] LEGACY_REFUSED repaired=true quote=false').Count -ne 1 -or
            @($Section -ceq '[ATLAS] LEGACY_REPAIR taken=2 menus=2 stove=true door=true').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_HOUSE_LEGACY_OK joins=2 opens=4 taken=2 restored=2 door=east stove=true carpet=blue sold=false silver=6 clicks=8 walked=').Count -ne 1) {
            throw 'Missing legacy recovery or changed the vacant deed'
        }
        foreach ($n in 1..8) {
            if ($uses[$n-1] -cnotmatch "^\[ATLAS\] LEGACY_USE n=$n .* offer=false$") {throw "Legacy interaction $n"}
        }
        foreach ($n in 1..4) {
            if ($menus[$n-1] -cnotmatch "^\[ATLAS\] LEGACY_MENU n=$n id=[1-9]\d* rows=6$") {throw "Legacy menu $n"}
        }
        $world=(@($Section -cmatch '^\[ATLAS\] LEGACY_FIXTURE ')[0] -split '=')[-1]
        foreach ($n in 1,2) {
            $repaired=if ($n -eq 1) {'false'} else {'true'}
            $supplies=if ($n -eq 1) {2} else {0}
            if (@($Section -cmatch "^\[ATLAS\] LEGACY_DISK n=$n world=$world supplies=$supplies feet=").Count -ne 1 -or
                @($Section -cmatch "^\[ATLAS\] LEGACY_LOGIN n=$n pair=true paper=1 flint=1 door=$repaired stove=$repaired sold=false silver=6 feet=").Count -ne 1 -or
                @($Section -ceq "[ATLAS] LEGACY_TAKE count=$n").Count -ne 1) {
                throw "Missing legacy reload $n"
            }
        }
    } elseif ($Name -in 'regional_house','regional_house_earned','regional_house_estate') {
        $labels='regional_house_poor,regional_house_offer,regional_house_owned,regional_house_inside,regional_house_stored,regional_house_return,regional_house_reopen'
        if ($Name -ceq 'regional_house_estate') {
            $labels="regional_house_estate_quote,regional_house_estate_loaded,$labels,regional_house_estate_horse,regional_house_estate_bags"
            $ledger=@($Section -cmatch '^\[ATLAS\] (ESTATE_(CREDIT|MOUNT|LOAD|WORKS|DISK|BACK)|HOUSE_POOR|REGIONAL_HOUSE(_ESTATE)?_OK) ')
            $uuid='[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}'
            if ($ledger.Count -ne 9 -or $ledger[0] -cnotmatch "^\[ATLAS\] ESTATE_CREDIT localQA=true from=6 delta=48 to=54 horse=($uuid) source=VoyageBook\.credit world=(AtlasQA-$uuid)$") {
                throw 'Missing or repeated estate fixture or step'
            }
            $horse=$Matches[1]
            $world=$Matches[2]
            if ($ledger[1] -cnotmatch "^\[ATLAS\] ESTATE_MOUNT price=12 silver=42 horse=$horse actor=\d+ feet=" -or
                $ledger[2] -cne "[ATLAS] ESTATE_LOAD station=NORTH feed=1 revision=1 silver=42 horse=$horse" -or
                $ledger[3] -cne "[ATLAS] ESTATE_WORKS localQA=true visitedForge=false price=36 silver=6 horse=$horse feed=1 source=BirchWorks.act" -or
                $ledger[4] -cne '[ATLAS] HOUSE_POOR balance=6 price=30 active=false' -or
                $ledger[5] -cnotmatch '^\[ATLAS\] REGIONAL_HOUSE_OK owner=true balance=0 stored=1 same=true price=30 localQA=24 decor=true rejoin=true posts=4 ' -or
                $ledger[6] -cnotmatch "^\[ATLAS\] ESTATE_DISK versions=15/14/13 deed=true works=true stock=2 silver=0 horse=$horse feed=1 owner=($uuid)$") {
                throw 'Missing estate horse, cargo, forge or deed'
            }
            $owner=$Matches[1]
            if ($owner -ceq $horse -or
                @($Section -ceq "[ATLAS] HOUSE_CREDIT localQA=true from=6 delta=24 to=30 world=$world source=VoyageBook.credit").Count -ne 1 -or
                @($Section -cmatch "^\[ATLAS\] HOUSE_DISK world=$world owner=true balance=0 ").Count -ne 1 -or
                @($Section -cmatch "^\[ATLAS\] HOUSE_PAID price=30 balance=0 owner=$owner ").Count -ne 1 -or
                $ledger[7] -cnotmatch "^\[ATLAS\] ESTATE_BACK same=true saddled=true horse=$horse feed=1 actor=\d+ feet=.* player=" -or
                $ledger[8] -cnotmatch "^\[ATLAS\] REGIONAL_HOUSE_ESTATE_OK horse=$horse feed=1 deed=true works=true silver=0 rejoin=true same=true localQA=48\+24 remoteForge=true walked=[0-9.]+ owner=$owner$") {
                throw 'Wrong estate world, owner, loaded horse or return receipt'
            }
        }
        $earned=$Name -ceq 'regional_house_earned'
        $funding='HOUSE_CREDIT'
        if ($earned) {
            $funding='HOUSE_EARN_HOME'
            $labels=$labels.Replace('regional_house_offer','regional_house_earn_1,regional_house_earn_2,regional_house_earn_3,regional_house_earn_4,regional_house_offer')
            $history=@($Section -cmatch '^\[ATLAS\] HOUSE_EARN_STAGE ')
            $receipts=@($Section -cmatch '^\[ATLAS\] HOUSE_EARN_RECEIPT ')
            if ($history.Count -ne 24 -or $receipts.Count -ne 8 -or
                @($Section -cmatch '^\[ATLAS\] HOUSE_STEPS_OK clients=[1-9]\d* packets=[1-9]\d* ends=[1-9]\d* ').Count -ne 1 -or
                !@($Section -cmatch '^\[ATLAS\] HOUSE_FOOT FOURTH ').Count -or
                @($Section -cmatch '^\[ATLAS\] HOUSE_STEP_FAIL ').Count -or
                @($Section -cmatch '^\[ATLAS\] HOUSE_CREDIT ').Count -or
                @($Section -cmatch '^\[ATLAS\] HOUSE_EARN_BEGIN balance=6 ').Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] HOUSE_EARN_HOME silver=30 jobs=4 elapsed=[1-9]\d* ').Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] REGIONAL_HOUSE_OK owner=true balance=0 stored=1 same=true price=30 localQA=0 earned=24 jobs=4 ').Count -ne 1) {
                throw 'Missing actual house earnings'
            }
            $stages='ROAD','FORK','WOODS','CLEAR','ARRIVED','HOME'
            $orders=@{}
            for ($n=0;$n -lt 4;$n++) {
                for ($j=0;$j -lt 6;$j++) {
                    $paid=$n+[int]($j -eq 5)
                    $expect="^\[ATLAS\] HOUSE_EARN_STAGE tick=\d+ order=([a-f0-9-]{36}) stage=$($stages[$j]) paid=$paid silver=$(6+6*$paid) "
                    if ($history[$n*6+$j] -cnotmatch $expect) {throw 'Invalid escort or unexpected credit'}
                    $key=$Matches[1]
                    if ($j -eq 0) {
                        if ($orders.ContainsKey($key)) {throw 'Repeated delivery'}
                        $orders[$key]=$n
                    } elseif ($orders[$key] -ne $n) {throw 'Different escort'}
                }
                for ($k=0;$k -lt 2;$k++) {
                    $again=if ($k) {'true'} else {'false'}
                    if ($receipts[$n*2+$k] -cne "[ATLAS] HOUSE_EARN_RECEIPT n=$($n+1) reopened=$again silver=$(12+6*$n) give=false") {
                        throw 'Unexpected second payment or wrong receipt'
                    }
                }
            }
        } elseif (@($Section -cmatch '^\[ATLAS\] HOUSE_CREDIT localQA=true from=6 delta=24 to=30( |$)').Count -ne 1) {
            throw 'Missing local balance fixture'
        }
        if (($order -join ',') -cne $labels -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Name .* mode=SURVIVAL ").Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_HOUSE_OK owner=true balance=0 stored=1 same=true( |$)').Count -ne 1) {
            throw 'Incomplete house purchase, storage or rejoin'
        }
        $steps=@($Section -cmatch '^\[ATLAS\] HOUSE_(POOR|CREDIT|EARN_HOME|CANCEL|PAID|LIFT|DECOR|STORED|DISK|REJOIN) ')
        $names=foreach($line in $steps){($line -split ' ')[1]}
        if (($names -join ',') -cne "HOUSE_POOR,$funding,HOUSE_CANCEL,HOUSE_PAID,HOUSE_LIFT,HOUSE_DECOR,HOUSE_STORED,HOUSE_DISK,HOUSE_REJOIN" -or
            $steps[0] -cne '[ATLAS] HOUSE_POOR balance=6 price=30 active=false' -or
            $steps[2] -cnotmatch ' HOUSE_CANCEL balance=30 sold=false ' -or
            $steps[3] -cnotmatch ' HOUSE_PAID price=30 balance=0 owner=' -or
            $steps[6] -cnotmatch ' HOUSE_STORED slot=0 count=1 ' -or
            $steps[7] -cnotmatch ' HOUSE_DISK world=AtlasQA-[a-f0-9-]{36} owner=true balance=0 ') {
            throw 'Missing, repeated or reordered house operation'
        }
    } elseif ($Name -eq 'regional_asking') {
        if (($order -join ',') -cne 'regional_asking_pin,regional_asking_menu,regional_asking_guide,regional_asking_arrive' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_asking .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] ASKING_START place=STABLE silver=6 map=false pin=6,68').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] ASKING_CLEARED metres=').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_ASKING_OK place=STABLE silver=6 map=false pin=6,68 cleared=true autoClosed=true').Count -ne 1) {throw 'Missing village directions'}
    } elseif ($Name -eq 'regional_relief') {
        $frames='regional_relief_bend,regional_relief_contact,regional_relief_result'
        if (($order -join ',') -cne $frames -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_relief .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] PATROL_ARRIVE ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] PATROL_FIGHT ').Count -lt 1 -or
            @($Section -cmatch '^\[ATLAS\] PATROL_VERDICT ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_RELIEF_OK ').Count -ne 1) {throw 'Missing roadside patrol or outcome'}
    } elseif ($Name -ceq 'regional_sheaf_mount') {
        Assert-SheafMount -Section $Section -Order $order -Name $Name
    } elseif ($Name -in 'regional_sheaf_arrows','regional_sheaf_ride') {
        $base=$order
        if ($Name -ceq 'regional_sheaf_ride') {
            & (Join-Path $PSScriptRoot 'AssertSheafRide.ps1') -Section $Section -Order $order
            $base=$order[0..16]
        }
        Assert-SheafMount -Section $Section -Order $base -Name $Name -ArrowLabels @('regional_sheaf_arrows_quote','regional_sheaf_arrows_paid')
        $bundle=@($Section -cmatch '^\[ATLAS\] (SHEAF_SOLD|GOLD_ARROWS_\w+|SHEAF_DISK) ')
        if ($bundle.Count -ne 5 -or $bundle[0] -cnotmatch '^\[ATLAS\] SHEAF_SOLD horse=([a-f0-9-]{36}) ' -or
            $bundle[1] -cne '[ATLAS] GOLD_ARROWS_QUOTE driver=coach/123/134 silver=1 arrows=0 grams=0 cancelled=true refreshed=true' -or
            $bundle[2] -cne "[ATLAS] GOLD_ARROWS_PAID driver=coach/123/134 silver=0 cost=1 arrows=12 grams=600 horse=$($Matches[1])" -or
            $bundle[3] -cne '[ATLAS] GOLD_ARROWS_OK driver=coach/123/134 silver=0 arrows=12 grams=600 emptyHand=true repeat=false fixture=false' -or
            $bundle[4] -cnotmatch '^\[ATLAS\] SHEAF_DISK ') {
            throw "Missing, duplicated or mismatched East Post arrow purchase at $Name"
        }
    } elseif ($Name -in 'regional_seed','regional_pad','regional_seed_relay') {
        $relay=$Name -ceq 'regional_seed_relay'
        if ($Name -ceq 'regional_seed' -or $relay) {
            $preset='wheat';$kind='SEED';$town=115;$to=123;$metres=1573;$pay=7;$grams=6000
        } else {
            $preset='copper';$kind='PAD';$town=135;$to=136;$metres=1658;$pay=8;$grams=4000
        }
        $labels='ask','take','return','loaded','board','ride','arrive','deliver','receipt'
        $first=if ($relay) {'regional_seed'} else {$Name}
        $sequence=($labels | ForEach-Object {"${first}_$_"}) -join ','
        if ($relay) {
            $sequence+=',regional_relay_east_guide,regional_relay_east_board,regional_relay_east_ride,regional_relay_east_arrive'
            $sequence+=',regional_relay_south_guide,regional_relay_south_board,regional_relay_south_ride,regional_relay_south_arrive'
            $sequence+=',regional_relay_short,regional_relay_ask,regional_relay_stall'
            Assert-SurveySeedRelay -Section $Section
        }
        $leg="from=$town to=$to fare=3"
        $events=@($Section -cmatch '^\[ATLAS\] (PARCEL_(ASK|CHANGE|ARRIVE|OK)|MARCH_(TICKET|DISTANCE|RIDE_OK)) ')
        if (($order -join ',') -cne $sequence -or
            @($Section -cmatch "^\[ATLAS\] PRESET confirmed=crownatlas:$preset ").Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Name .* mode=SURVIVAL ").Count -ne 1 -or
            $events.Count -ne 10 -or
            $events[0] -cnotmatch "^\[ATLAS\] PARCEL_ASK kind=$kind silver=6 map=false target=" -or
            $events[1] -cne "[ATLAS] PARCEL_CHANGE kind=$kind n=1 grams=$grams silver=6 held=true" -or
            $events[2] -cne "[ATLAS] PARCEL_CHANGE kind=$kind n=2 grams=0 silver=6 held=false" -or
            $events[3] -cne "[ATLAS] PARCEL_CHANGE kind=$kind n=3 grams=$grams silver=6 held=true" -or
            $events[4] -cne "[ATLAS] MARCH_TICKET $leg silver=6 metres=$metres" -or
            $events[5] -cnotmatch "^\[ATLAS\] MARCH_DISTANCE $leg silver=3 metres=$metres ticks=" -or
            $events[6] -cnotmatch "^\[ATLAS\] MARCH_RIDE_OK $leg silver=3 metres=$metres active=false return=true ghost=false fixture=false " -or
            $events[7] -cne "[ATLAS] PARCEL_ARRIVE kind=$kind silver=3 held=true automatic=false" -or
            $events[8] -cne "[ATLAS] PARCEL_CHANGE kind=$kind n=4 grams=0 silver=$(3+$pay) held=false" -or
            $events[9] -cnotmatch "^\[ATLAS\] PARCEL_OK kind=$kind from=$town to=$to returned=1 fare=3 paid=$pay silver=$(3+$pay) grams=0 duplicate=false fixture=false walked=") {
            throw "Missing city walk, held parcel, coach payment or unique receipt at $Name"
        }
    } elseif ($Name -in 'regional_wheat','regional_copper','regional_cairn') {
        $preset=if ($Name -ceq 'regional_cairn') {'wheat'} else {$Name.Substring(9)}
        if ($preset -ceq 'wheat') {$town=115;$to=123;$metres=1573;$depth=26} else {$town=135;$to=136;$metres=1658;$depth=24}
        $first="regional_$preset"
        $sequence=($first+'_gate,'+$first+'_board,'+$first+'_ride,'+$first+'_arrive')
        if ($Name -ceq 'regional_cairn') {
            $sequence+=',regional_cairn_pin,regional_cairn_ask,regional_cairn_map,regional_cairn_road,regional_cairn_sign'
            $events=@($Section -cmatch '^\[ATLAS\] CAIRN_')
            if ($events.Count -ne 6 -or $events[0] -cnotmatch '^\[ATLAS\] CAIRN_PIN at=(\d+) auto=false silver=3$') {
                throw 'Missing fresh personal mark at Goldvale'
            }
            $pin=$Matches[1]
            if ($events[1] -cnotmatch "^\[ATLAS\] CAIRN_ASK count=1 metres=22\d\d pin=$pin$" -or
                $events[2] -cne "[ATLAS] CAIRN_CANCEL pin=$pin fog=true news=false" -or
                $events[3] -cnotmatch "^\[ATLAS\] CAIRN_ASK count=2 metres=22\d\d pin=$pin$" -or
                $events[4] -cnotmatch "^\[ATLAS\] CAIRN_ROAD pixels=[1-9]\d* metres=21\d\d pin=$pin$" -or
                $events[5] -cnotmatch "^\[ATLAS\] CAIRN_OK pin=$pin silver=3 coach=1 asks=2 cancelled=true maps=0 fog=true news=false walked=3[789]\d(\.\d+)? post=9681,8928 fixture=false$" -or
                @($Section -cmatch '^\[ATLAS\] ROAD_NOTE mile_9681_8928 ').Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] ROAD_NOTE_WIDTH mile_9681_8928 widest=').Count -ne 1) {
                throw 'Missing free west-pass advice, cancellation, needle, saved pin or actual roadside sign'
            }
        }
        $leg="from=$town to=$to fare=3"
        if (($order -join ',') -cne $sequence -or
            @($Section -cmatch "^\[ATLAS\] PRESET confirmed=crownatlas:$preset ").Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Name .* mode=SURVIVAL ").Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] MARCH_GATE preset=$preset town=$town dry=9 depth=$depth ").Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] MARCH_WALK metres=').Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] MARCH_TICKET $leg silver=6 metres=$metres( |$)").Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] MARCH_DISTANCE $leg silver=3 metres=$metres ticks=").Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] MARCH_RIDE_OK $leg silver=3 metres=$metres active=false return=true( |$)").Count -ne 1) {
            throw "Missing fresh start, paid journey or return quote at $Name"
        }
    } elseif ($Name -in 'regional_canvas_take','regional_canvas_drop') {
        Assert-SurveyCanvas $Name $Section $order
    } elseif ($Name -in 'regional_rally','regional_rally_relay') {
        Assert-SurveyRally $Name $Section $order
    } elseif ($Name -ceq 'regional_spindle_coach') {
        $frames='quay','fork','board','ride','arrive','desk','guide'
        $expected=@($frames | ForEach-Object {"regional_spindle_coach_$_"})
        $rows=@($Section -cmatch '^\[ATLAS\] (SPINDLE_COACH_(QUAY|WALK|TICKET|KEY|DISTANCE|RIDE_OK)|SPINDLE_WALK_OK|REGIONAL_SPINDLE_COACH_OK) ')
        if (($order -join ',') -cne ($expected -join ',') -or $rows.Count -ne 8 -or
            @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:spindle ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_spindle_coach .* mode=SURVIVAL ').Count -ne 1 -or
            $rows[0] -cnotmatch '^\[ATLAS\] SPINDLE_COACH_QUAY ship=([a-f0-9-]{36}) walked=1[89]\.\d\d silver=6$') {
            throw 'Missing fresh Spindle pier, packet or transfer photos'
        }
        $ship=$Matches[1]
        $fare='from=107 to=115 fare=4 silver=2 metres=2372'
        if ($rows[1] -cnotmatch '^\[ATLAS\] SPINDLE_WALK_OK toPier=false signs=9 metres=' -or
            $rows[2] -cnotmatch '^\[ATLAS\] SPINDLE_COACH_WALK signs=9 road=[\d.]+ total=[\d.]+ feet=' -or
            $rows[3] -cne '[ATLAS] SPINDLE_COACH_TICKET from=107 to=115 fare=4 silver=6 metres=2372' -or
            $rows[4] -cnotmatch '^\[ATLAS\] SPINDLE_COACH_KEY passenger=true at=' -or
            $rows[5] -cnotmatch "^\[ATLAS\] SPINDLE_COACH_DISTANCE $fare ticks=(\d+) peak=[\d.]+ feet=" -or
            [int]$Matches[1] -lt 4744) {throw 'Missing landing walk or measured coach ride'}
        $ticks=$Matches[1]
        if ($rows[6] -cne "[ATLAS] SPINDLE_COACH_RIDE_OK $fare active=false return=false ghost=false fixture=false ticks=$ticks" -or
            $rows[7] -cne "[ATLAS] REGIONAL_SPINDLE_COACH_OK ship=$ship berth=107 posts=2 guide=115/123 nextFare=3 silver=2 natural=true mounted=$ticks") {
            throw 'Wrong berth, return fare, balance or onward coach guide'
        }
    } elseif ($Name -ceq 'regional_water_guide') {
        $frames='regional_water_quay,regional_water_near,regional_water_chart,regional_water_guide,regional_water_fog,regional_water_fold,regional_water_back'
        $rows=@($Section -cmatch '^\[ATLAS\] (WATER_(LOCAL|ATLAS|TRANSFER|FOG|CAPTIONS)|REGIONAL_WATER_GUIDE_OK) ')
        if (($order -join ',') -cne $frames -or $rows.Count -ne 6 -or
            @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:vineyard ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_water_guide .* mode=SURVIVAL ').Count -ne 1 -or
            $rows[0] -cnotmatch '^\[ATLAS\] WATER_LOCAL scale=1 physical=true docks=1 ship=([a-f0-9-]{36})$') {
            throw 'Missing natural Vineyard start or physical packet landing'
        }
        $ship=$Matches[1]
        if ($rows[1] -cnotmatch '^\[ATLAS\] WATER_ATLAS legs=5 docks=7 crowns=11 countries=11 scale=(\d+)$' -or
            [int]$Matches[1] -lt 64) {throw 'Missing country labels in overview'}
        $scale=[int]$Matches[1]
        if ($rows[4] -cnotmatch '^\[ATLAS\] WATER_CAPTIONS folded=11 cards=([0-2]) width=(\d+) height=(\d+)$' -or
            ([int]$Matches[2] -ge 420 -and [int]$Matches[3] -ge 216 -and
                [int]$Matches[2] - 49152/$scale -ge 176 -and [int]$Matches[1] -ne 2) -or
            $rows[2] -cne '[ATLAS] WATER_TRANSFER name=true exits=2 unknown=2 minutes=4,14' -or
            $rows[3] -cne '[ATLAS] WATER_FOG terminals=6 pinned=false names=false' -or
            $rows[5] -cnotmatch "^\[ATLAS\] REGIONAL_WATER_GUIDE_OK m=2 toggles=2 cash=6 fog=true pinned=false moved=false ship=$ship feet=") {
            throw 'Missing packet timetable, hidden terminal or unchanged return'
        }
    } elseif ($Name -ceq 'regional_cape_shoot') {
        Assert-SurveyCapeShoot $Section $order
    } elseif ($Name -ceq 'regional_cape_guard') {
        Assert-SurveyCapeGuard $Section $order
    } elseif ($Name -ceq 'regional_cape_bolts') {
        Assert-SurveyCapeBolts $Section $order
    } elseif ($Name -ceq 'regional_river_duel') {
        Assert-SurveyRiverDuel $Section $order
    } elseif ($Name -ceq 'regional_bolt_passage') {
        Assert-SurveyBoltPassage $Section $order
    } elseif ($Name -ceq 'regional_bolt_voyage') {
        Assert-SurveyBoltVoyage $Section $order
    } elseif ($Name -ceq 'regional_bay_bow') {
        $null=Assert-SurveyBayBow $Section $order
    } elseif ($Name -ceq 'regional_cape_bow') {
        Assert-SurveyCapeBow $Section $order
    } elseif ($Name -ceq 'regional_cape_beacon') {
        $frames=foreach ($n in 'pier','trail','entry','vista','unknown','copy','west','roads','rejoin','home') {"regional_beacon_$n"}
        $events=@($Section -cmatch '^\[ATLAS\] (BEACON_(PIER|VIEW|COPY|DISK|LOGIN)|DELTA_WALK|REGIONAL_BEACON_OK) ')
        if (($order -join ',') -cne ($frames -join ',') -or $events.Count -ne 8 -or
            @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:cape ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_cape_beacon .* mode=SURVIVAL ').Count -ne 1 -or
            $events[0] -cnotmatch '^\[ATLAS\] BEACON_PIER ship=([a-f0-9-]{36}) silver=6 sheets=0$') {
            throw 'Missing natural Cape start, packet, or ordered lookout evidence'
        }
        $ship=$Matches[1]
        if ($events[1] -cnotmatch '^\[ATLAS\] DELTA_WALK to=LOOKOUT metres=' -or
            $events[2] -cnotmatch '^\[ATLAS\] BEACON_VIEW gallery=84 pier=true water=true distance=\d+ feet=' -or
            $events[3] -cnotmatch '^\[ATLAS\] BEACON_COPY chart=116 silver=6 items=0 remoteFog=true feet=' -or
            $events[4] -cnotmatch '^\[ATLAS\] BEACON_DISK world=(AtlasQA-[a-f0-9-]{36}) sheets=1 silver=6$') {
            throw 'Missing physical ascent, clear sightline, or one saved chart'
        }
        $world=$Matches[1]
        if ($events[5] -cnotmatch "^\[ATLAS\] BEACON_LOGIN world=$world silver=6 feet=" -or
            $events[6] -cnotmatch '^\[ATLAS\] DELTA_WALK to=CAPE metres=' -or
            $events[7] -cnotmatch "^\[ATLAS\] REGIONAL_BEACON_OK flights=4 chart=116 clicks=2 rejoin=true remoteFog=true silver=6 items=0 ship=$ship walked=") {
            throw 'Lost the western chart, original packet or return walk'
        }
    } elseif ($Name -ceq 'regional_bounty') {
        Assert-SurveyBounty $Section $order
    } elseif ($Name -ceq 'regional_brace') {
        Assert-SurveyBrace $Section $order
    } elseif ($Name -ceq 'regional_fork_blade') {
        Assert-SurveyForkBlade $Section $order
    } elseif ($Name -cin 'regional_duel','regional_duel_evade','regional_duel_shield','regional_duel_probe','regional_duel_rush','regional_duel_again','regional_duel_wait') {
        Assert-SurveyIronDuel $Section $order $Name
    } elseif ($Name -ceq 'regional_east_revive') {
        & (Join-Path $PSScriptRoot 'AssertEastRevive.ps1') -Section $Section -Order $order
    } elseif ($Name -ceq 'regional_east_effort') {
        & (Join-Path $PSScriptRoot 'AssertEastEffort.ps1') -Section $Section -Order $order
    } elseif ($Name -ceq 'regional_road_quiet') {
        Assert-SurveyRoadQuiet $Section $order
    } elseif ($Name -ceq 'regional_home_shop') {
        Assert-SurveyHomeShop $Section $order
    } elseif ($Name -ceq 'regional_camp_night') {
        Assert-SurveyCampNight $Section $order
    } elseif ($Name -ceq 'regional_quarry') {
        Assert-SurveyQuarry $Section $order
    } elseif ($Name -ceq 'regional_fen_watch' -or $Name -ceq 'regional_fen_signal') {
        Assert-SurveyFenWatch $Section $order ($Name -ceq 'regional_fen_signal')
    } elseif ($Name -ceq 'regional_shoal_bridge') {
        Assert-SurveyShoalBridge $Section $order
    } elseif ($Name -ceq 'regional_east_skiff') {
        Assert-SurveyEastSkiff $Section $order
    } elseif ($Name -ceq 'regional_fen_skiff') {
        $frames=foreach($n in 'flag','out','straight','hut','barrel','cast','path','road','empty','return','west','dry'){"regional_fen_$n"}
        $rows=@($Section -cmatch '^\[ATLAS\] (FEN_(SIGNS|BOARD|CHANNEL|LAND|DISK|LOGIN|CAST|LINK)|REGIONAL_FEN_OK) ')
        if (($order -join ',') -cne ($frames -join ',') -or
            @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:reed ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_fen_skiff .* mode=SURVIVAL ').Count -ne 1 -or
            $rows.Count -ne 13 -or
            $rows[0] -cnotmatch ' FEN_SIGNS lang=zh_cn rows=8 maxPx=([1-8]?\d|90)$' -or
            $rows[1] -cnotmatch ' FEN_SIGNS lang=en_us rows=8 maxPx=([1-8]?\d|90)$' -or
            $rows[2] -cnotmatch ' FEN_BOARD leg=1 charter=true silver=6 ' -or
            $rows[3] -cnotmatch ' FEN_CHANNEL leg=1 ' -or $rows[4] -cnotmatch ' FEN_LAND leg=1 dry=true ' -or
            $rows[5] -cnotmatch ' FEN_DISK world=(AtlasQA-[a-f0-9-]{36}) owner=[a-f0-9-]{36} rods=1 cod=1 feet=') {
            throw 'Wrong fen origin, signs, skiff or saved barrel inventory'
        }
        $fenWorld=$Matches[1]
        if ($rows[6] -cnotmatch " FEN_LOGIN world=$fenWorld silver=6 feet=" -or
            $rows[7] -cnotmatch ' FEN_CAST live=true source=true ' -or
            $rows[8] -cnotmatch ' FEN_LINK old=true held=true ' -or
            $rows[9] -cnotmatch ' FEN_BOARD leg=2 charter=true silver=6 ' -or
            $rows[10] -cnotmatch ' FEN_CHANNEL leg=2 ' -or $rows[11] -cnotmatch ' FEN_LAND leg=2 dry=true ' -or
            $rows[12] -cnotmatch ' REGIONAL_FEN_OK board=2 narrow=2 dry=2 silver=6 rods=1 cod=1 empty=true reload=true cast=true road=true ghost=false fixture=false walked=') {
            throw 'Missing fen reload, live hook, road link or dry return'
        }
    } elseif ($Name -ceq 'regional_delta_down' -or $Name -ceq 'regional_delta_up') {
        Assert-SurveyDelta $Section $order ($Name -ceq 'regional_delta_up')
    } elseif ($Name -ceq 'regional_span_out' -or $Name -ceq 'regional_span_back') {
        Assert-SurveySpan $Section $order ($Name -ceq 'regional_span_back')
    } elseif ($Name -ceq 'regional_canvas_span') {
        Assert-SurveySpan $Section $order $false -Canvas
    } elseif ($Name -ceq 'regional_canvas_relay') {
        Assert-SurveyCanvasRelay $Section $order
    } elseif ($Name -ceq 'regional_packet_call') {
        Assert-SurveyPacketCall $Section $order
    } elseif ($Name -ceq 'regional_spindle_rest') {
        Assert-SurveySpindleRest $Section $order
    } elseif ($Name -ceq 'regional_spindle_up' -or $Name -ceq 'regional_spindle_down') {
        Assert-SurveySpindle $Section $order ($Name -ceq 'regional_spindle_up')
    } elseif ($Name -ceq 'regional_cape_wings') {
        Assert-SurveyCapeWings $Section $order
    } elseif ($Name -ceq 'regional_south_wings') {
        Assert-SurveySouthWings $Section $order
    } elseif ($Name -in 'regional_south_packet','regional_south_return') {
        Assert-SurveySouth $Section $order ($Name -ceq 'regional_south_return')
    } elseif ($Name -in 'regional_east_coach','regional_harbour_skiff','regional_skiff_island','regional_lake_trial','regional_lake_wings') {
        $sequence='regional_east_desk,regional_east_road,regional_east_reed,regional_east_change,regional_east_alley,regional_east_ticket,regional_east_coast,regional_east_harbour'
        $island=$Name -eq 'regional_skiff_island'
        if ($Name -eq 'regional_harbour_skiff' -or $island) {
            $sequence+=',regional_harbour_quay,regional_harbour_post,regional_harbour_out,regional_harbour_lights,regional_harbour_fort'
            if ($island) {
                $sequence+=',regional_isle_lip,regional_isle_stairs,regional_isle_tower,regional_isle_top,regional_isle_chart,regional_isle_rejoin,regional_isle_base,regional_isle_post'
            }
            $sequence+=',regional_harbour_back,regional_harbour_home'
        } elseif ($Name -ceq 'regional_lake_trial') {
            $sequence+=',regional_lake_slip,regional_lake_pier,regional_lake_deck,regional_lake_anchor,regional_lake_rejoin,regional_lake_lights,regional_lake_turn,regional_lake_return,regional_lake_home'
        } elseif ($Name -ceq 'regional_lake_wings') {
            $sequence+=',regional_lake_slip,regional_lake_pier,regional_lake_deck,regional_lake_lights,regional_wings_port,regional_lake_anchor,regional_lake_rejoin,regional_wings_starboard,regional_lake_turn,regional_lake_return,regional_lake_home'
        }
        $tickets=@($Section -cmatch '^\[ATLAS\] EAST_TICKET ')
        $arrivals=@($Section -cmatch '^\[ATLAS\] EAST_LAND ')
        if (($order -join ',') -cne $sequence -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_SPAWN route=$Name .* mode=SURVIVAL ").Count -ne 1 -or
            $tickets.Count -ne 2 -or $arrivals.Count -ne 2 -or
            $tickets[0] -cnotmatch '^\[ATLAS\] EAST_TICKET from=0 to=3 price=1 purse=6( |$)' -or
            $arrivals[0] -cnotmatch '^\[ATLAS\] EAST_LAND town=3 silver=5( |$)' -or
            @($Section -cmatch '^\[ATLAS\] EAST_CHANGE from=3 to=158 silver=5 guide=true( |$)').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] EAST_ALLEY town=3 alley=true post=true selected=false silver=5( |$)').Count -ne 1 -or
            $tickets[1] -cnotmatch '^\[ATLAS\] EAST_TICKET from=3 to=158 price=([2-4]) purse=5( |$)') {throw 'Incomplete eastern coach transfer'}
        $cost=[int]$Matches[1]
        $left=5-$cost
        if ($arrivals[1] -cnotmatch "^\[ATLAS\] EAST_LAND town=158 silver=$left( |$)" -or
            @($Section -cmatch "^\[ATLAS\] REGIONAL_EAST_COACH_OK rides=2 arrivals=2 silver=$left fares=1,$cost guide=true alley=true fixture=false ghost=false( |$)").Count -ne 1) {throw 'Eastern ticket mismatch'}
        if ($Name -eq 'regional_harbour_skiff' -or $island) {
            $board=@($Section -cmatch '^\[ATLAS\] HARBOUR_BOARD ')
            $pass=@($Section -cmatch '^\[ATLAS\] HARBOUR_PASS ')
            if (@($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:main ').Count -ne 1 -or
                $board.Count -ne 1 -or $board[0] -cnotmatch "^\[ATLAS\] HARBOUR_BOARD post=.+ empty=true walked=[\d.]+ silver=$left at=.+ id=(\d+)$") {
                throw 'Missing public start or actual harbour boarding'
            }
            $loan=$Matches[1]
            if ($island) {
                $visit=@($Section -cmatch '^\[ATLAS\] ISLE_(LAND|TOWER|COPY|REPEAT|DISK|LOGIN|REJOIN|DOWN|BOARD) ')
                if ($visit.Count -ne 9 -or
                    $visit[0] -cnotmatch "^\[ATLAS\] ISLE_LAND dry=true id=$loan feet=" -or
                    $visit[1] -cnotmatch '^\[ATLAS\] ISLE_TOWER walked=true feet=' -or
                    $visit[2] -cnotmatch '^\[ATLAS\] ISLE_COPY sheets=2 fog=true feet=' -or
                    $visit[3] -cne '[ATLAS] ISLE_REPEAT clicks=2 sheets=2 copied=1 already=1' -or
                    $visit[4] -cnotmatch "^\[ATLAS\] ISLE_DISK world=(AtlasQA-[a-f0-9-]{36}) sheets=2 silver=$left$") {
                    throw 'Missing island landing, walk, survey, second use or saved road sheets'
                }
                $journey=$Matches[1]
                if ($visit[5] -cnotmatch "^\[ATLAS\] ISLE_LOGIN world=$journey silver=$left feet=" -or
                    $visit[6] -cnotmatch '^\[ATLAS\] ISLE_REJOIN sheets=2 same=true feet=' -or
                    $visit[7] -cnotmatch '^\[ATLAS\] ISLE_DOWN ladder=true feet=' -or
                    $visit[8] -cnotmatch "^\[ATLAS\] ISLE_BOARD id=(\d+) first=$loan empty=true feet=" -or
                    $Matches[1] -ceq $loan) {throw 'Missing chart reload, descent or second skiff loan'}
                $loan=$Matches[1]
                $result="REGIONAL_SKIFF_ISLAND_OK board=2 lights=2 fort=true dry=true returned=true sheets=2 repeated=true rejoin=true shore=1 overlook=1 silver=$left empty=true ghost=false fixture=false walked=[\d.]+ metres=[\d.]+ strokes=\d+ up=\d+ down=\d+"
            } else {
                $result="REGIONAL_HARBOUR_SKIFF_OK board=1 lights=2 fort=true dry=true returned=true notice=1 silver=$left empty=true ghost=false fixture=false walked=[\d.]+ metres=[\d.]+ strokes=\d+"
            }
            if ($pass.Count -ne 2 -or
                $pass[0] -cnotmatch '^\[ATLAS\] HARBOUR_PASS n=1 red=true green=true at=' -or
                $pass[1] -cnotmatch '^\[ATLAS\] HARBOUR_PASS n=2 red=true green=true at=' -or
                @($Section -cmatch '^\[ATLAS\] HARBOUR_ISLAND at=.+ metres=[\d.]+ strokes=\d+$').Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] HARBOUR_VIEW southGate=.+ yaw=.+ pitch=.+ at=').Count -ne 1 -or
                @($Section -cmatch "^\[ATLAS\] HARBOUR_LAND dry=true at=.+ metres=[\d.]+ id=$loan$").Count -ne 1 -or
                @($Section -cmatch "^\[ATLAS\] $result$").Count -ne 1) {
                throw 'Missing two light passages, island view, unchanged fare or dry return of the active skiff'
            }
        } elseif ($Name -in 'regional_lake_trial','regional_lake_wings') {
            $formation=$Name -ceq 'regional_lake_wings'
            $first=if ($formation){'DRILL'} else {'CAST'}
            $result=if ($formation){'REGIONAL_LAKE_WINGS_OK'} else {'REGIONAL_LAKE_TRIAL_OK'}
            $keys=@($Section -cmatch '^\[ATLAS\] LAKE_KEY ')
            if ($keys.Count -ne 3 -or $keys[0] -cnotmatch " order=$first " -or $keys[1] -cnotmatch ' order=HOLD ' -or
                $keys[2] -cnotmatch ' order=RESUME ' -or @($Section -cmatch '^\[ATLAS\] LAKE_PIER ').Count -ne 1 -or
                @($Section -cmatch "^\[ATLAS\] LAKE_CAST .* silver=$left ").Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] LAKE_HOLD ').Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] LAKE_DISK .* state=STOPPED ').Count -ne 1 -or
                @($Section -cmatch "^\[ATLAS\] LAKE_LOGIN .* silver=$left ").Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] LAKE_RESUME ').Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] LAKE_LIGHTS pass=[12] ').Count -ne 2 -or
                @($Section -cmatch '^\[ATLAS\] LAKE_ARRIVE ').Count -ne 1 -or
                @($Section -cmatch "^\[ATLAS\] $result keys=3 lights=2 rejoined=true dry=true hulls=1 silver=$left ").Count -ne 1) {
                throw 'Incomplete lake excursion, anchor, rejoin or disembarkation'
            }
            if ($formation) {
                $pause=@($Section -cmatch '^\[ATLAS\] WINGS_STOP tick=\d+ hulls=4 feet=')
                $return=@($Section -cmatch '^\[ATLAS\] WINGS_REJOIN tick=\d+ hulls=4 feet=')
                if ($pause.Count -ne 1 -or $return.Count -ne 1 -or
                    ($pause[0] -creplace 'WINGS_STOP','WINGS_REJOIN') -cne $return[0] -or
                    @($Section -cmatch '^\[ATLAS\] WINGS_SHIFT server=true ticks=\d+ ids=').Count -ne 1 -or
                    @($Section -cmatch '^\[ATLAS\] WINGS_FORM tick=\d+ hulls=4 sails=4 ').Count -ne 1 -or
                    @($Section -cmatch '^\[ATLAS\] WINGS_PHOTO side=port hud=false sails=4 ').Count -ne 1 -or
                    @($Section -cmatch '^\[ATLAS\] WINGS_PHOTO side=starboard hud=false sails=4 ').Count -ne 1 -or
                    @($Section -cmatch '^\[ATLAS\] WINGS_BREAK tick=\d+ hulls=4 metres=[1-9]\d{2,}(\.\d+)? steps=').Count -ne 1 -or
                    @($Section -cmatch '^\[ATLAS\] REGIONAL_LAKE_WINGS_OK .* trade=false saved=4 ').Count -ne 1) {
                    throw 'Missing four physical decks, matching anchor positions or the two clean sailing views'
                }
            }
        }
    } elseif ($Name -eq 'regional_west') {
        if (($order -join ',') -cne 'regional_west_desk,regional_west_road,regional_west_stone,regional_west_transfer,regional_west_highland,regional_west_wharf' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_WEST_OK rides=2 arrivals=2 silver=0 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] COACH_CHANGE from=5 here=0 next=78 gap=229').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] COACH_WEST_TICKET ').Count -ne 2) {throw 'Incomplete western journey'}
    } elseif ($Name -eq 'regional_load') {
        if (($order -join ',') -cne 'regional_load_light,regional_load_heavy,regional_load_clear' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_LOAD_OK light=26100 heavy=58100 slow=24 restored=true ').Count -ne 1) {throw 'Incomplete load measurement'}
    } elseif ($Name -eq 'regional_charter') {
        if (($order -join ',') -cne 'regional_charter_off,regional_charter_break,regional_charter_place,regional_charter_clear' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_CHARTER_OK defaultOff=true toggles=2 guestDenied=2 saved=2 denied=2 restored=true ').Count -ne 1) {throw 'Incomplete charter proof'}
    } elseif ($Name -eq 'regional_wild') {
        if (($order -join ',') -cne 'regional_wild_turn,regional_wild_trail,regional_wild_shelter,regional_wild_bench,regional_wild_meal' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_WILD_OK marks=8 lamps=3 bed=1 bench=1 bites=1( |$)').Count -ne 1) {throw 'Incomplete wild survey'}
    } elseif ($Name -eq 'regional_inn') {
        if (($order -join ',') -cne 'regional_inn_entry,regional_inn_work,regional_inn_talk,regional_inn_resume,regional_inn_desk' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_INN_OK counter=true walking=true stopped=true answer=true resumed=true desk=true( |$)').Count -ne 1) {throw 'Incomplete inn survey'}
    } elseif ($Name -in 'regional_warning','regional_tracks_report') {
        $expected='regional_tracks_watch,regional_tracks_ground,regional_tracks_seen,regional_tracks_read,regional_warning_offer,regional_warning_filed,regional_warning_time,regional_warning_held,regional_warning_depart'
        $steps=@($Section -cmatch '^\[ATLAS\] EAST_(SEEN|SKILL_FIXTURE|REPORT|READ) ')
        $events=foreach($line in $steps){($line -split ' ')[1]}
        if ($Name -eq 'regional_tracks_report') {
            $expected='regional_tracks_turn,regional_tracks_trail,regional_tracks_shelter,regional_tracks_bench,regional_tracks_meal,regional_tracks_scout,regional_tracks_standing,regional_tracks_learned,regional_tracks_again,'+$expected.Replace('regional_tracks_seen','regional_tracks_first')
            if (@($Section -cmatch '^\[ATLAS\] REGIONAL_TRACKS_OK scout=3 marks=8 kills=0 silver=6 inventory=0 arrows=0 repeat=true rejoin=true ').Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] TRACKS_DISK world=.* version=1 inventory=0 arrows=0 ').Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] TRACKS_LOGIN world=.* silver=6 ').Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] WARNING_RETURN owner=.* lesson=true fixture=false marks=11 road=13 ').Count -ne 1 -or
                ($events -join ',') -cnotmatch '^EAST_REPORT,EAST_READ(,EAST_READ)+$' -or
                @($Section -cmatch '^\[ATLAS\] EAST_BEGIN .* untrained=false armed=false$').Count -ne 1 -or
                @($Section -cmatch '^\[ATLAS\] REGIONAL_TRACKS_EAST_OK seen=0 .* fixture=false repeatStable=true silver=6 jobs=0 ').Count -ne 1) {
                throw 'Incomplete unassisted return from the north-road hunter'
            }
        } elseif (($events -join ',') -cnotmatch '^(EAST_SEEN,)+EAST_SKILL_FIXTURE,EAST_REPORT,EAST_READ(,EAST_READ)+$' -or
            @($Section -cmatch '^\[ATLAS\] EAST_BEGIN .* untrained=true armed=false$').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] EAST_SKILL_FIXTURE .* via=FieldSigns\.learn seen=[1-9]\d* lastBefore=null changes=learnerNBT_only hunterLesson=false$').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_TRACKS_EAST_OK .* fixture=true repeatStable=true silver=6 jobs=0 ').Count -ne 1) {
            throw 'Missing isolated learning control'
        }
        $observed=@($Section -cmatch '^\[ATLAS\] REGIONAL_TRACKS_EAST_OK ')
        if ($observed.Count -ne 1 -or $observed[0] -cnotmatch ' made=(\d+) examined=(\d+) heading=(e|se|s|sw|w|nw|n|ne) slot=[345] ') {
            throw 'No first-person observation to compare against the report'
        }
        $originalRead="made=$($Matches[1]) examined=$($Matches[2]) heading=$($Matches[3].ToUpperInvariant())"
        if (($order -join ',') -cne $expected -or
            @($Section -cmatch '^\[ATLAS\] EAST_BODY ').Count -ne 3 -or
            @($Section -cmatch '^\[ATLAS\] EAST_WATCH visible=[1-9]\d* ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] EAST_RETIRED ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] EAST_READ ' -cnotmatch ' unchanged=true ').Count -or
            @($Section -cmatch '^\[ATLAS\] EAST_DIAG ').Count -or
            @($Section -cmatch ('^\[ATLAS\] REGIONAL_SPAWN route='+$Name+' .* mode=SURVIVAL ')).Count -ne 1 -or
            @($Section -cmatch ('^\[ATLAS\] WARNING_PRINT '+$originalRead+' old=')).Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] WARNING_FILED declined=true morning=1 oldUnaffected=true age=\d+ batch=').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] WARNING_DISK world=.* version=1 inventory=0 arrows=0 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] WARNING_LOGIN world=.* silver=6 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] WARNING_CLOCK localQA=true time=25500 rejoin=true transientCleared=true ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] WARNING_LOAD hold=1200 lead=300 woods=(true|false) batch=').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_WARNING_OK choice=true hold=1200 rejoin=true silver=6 inventory=0 samePair=true walked=').Count -ne 1) {
            throw 'Incomplete east-road warning and morning departure'
        }
        $pair=@($Section -cmatch '^\[ATLAS\] WARNING_PAIR ')
        if ($pair.Count -ne 2 -or $pair[0] -cnotmatch ' frame=3 (driver=\d+ mule=\d+) remaining=[1-9]\d*$' -or
            $pair[1] -cnotmatch " frame=4 $($Matches[1]) remaining=-[1-9]\d*$") {
            throw 'No continuous view of the same held merchant and mule setting out'
        }
    } elseif ($Name -eq 'regional_grain') {
        if (($order -join ',') -cne 'regional_grain_depart,regional_grain_today,regional_grain_tomorrow,regional_grain_bought' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_grain .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] GRAIN_DISK ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] GRAIN_LOGIN ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] GRAIN_CLOCK localQA=true time=25500( |$)').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_GRAIN_OK intercepted=true retreated=true sold=0 lost=2 returned=2 today=2 tomorrow=3 rejoin=true silver=3 food=3 receipts=0( |$)').Count -ne 1) {throw 'Incomplete independent grain trade'}
    } elseif ($Name -eq 'regional_home') {
        if (($order -join ',') -cne 'regional_home_work,regional_home_cross,regional_home_door,regional_home_bed,regional_home_wake,regional_home_return' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_home .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] HOME_CLOCK ').Count -ne 2 -or
            @($Section -cmatch '^\[ATLAS\] HOME_CLOCK localQA=true time=13200( |$)').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] HOME_CLOCK localQA=true time=25500( |$)').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] HOME_SLEEP occupied=true ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_HOME_OK work=true cross=true entered=true sleep=true wake=true exited=true same=true( |$)').Count -ne 1) {throw 'Incomplete Greenfields commute'}
    } elseif ($Name -eq 'regional_bridge') {
        if (($order -join ',') -cne 'regional_bridge_pair,regional_bridge_look,regional_bridge_talk,regional_bridge_resume' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_bridge .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] BRIDGE_PAIR ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] BRIDGE_GAZE ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] BRIDGE_TALK ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_BRIDGE_OK moving=true notice=true talk=true stopped=true resumed=true grain=true same=true( |$)').Count -ne 1) {throw 'Incomplete daily bridge route'}
    } elseif ($Name -eq 'regional_village') {
        if (($order -join ',') -cne 'regional_village_look,regional_village_walk,regional_village_wheat,regional_village_bake,regional_village_evening,regional_village_bed,regional_village_dawn,regional_village_return' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_village .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] VILLAGE_CLOCK ').Count -ne 2 -or
            @($Section -cmatch '^\[ATLAS\] VILLAGE_CLOCK localQA=true time=13200 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] VILLAGE_CLOCK localQA=true time=25500 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] VILLAGE_GAZE menu=false ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] VILLAGE_LODGE_OK upstairs=true sleep=true wake=true back=true same=true ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] VILLAGE_SLEEP occupied=true ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_VILLAGE_OK notice=true walk=true wheat=true bed=true wake=true back=true same=true menu=false ').Count -ne 1) {throw 'Incomplete village day and night'}
    } elseif ($Name -eq 'regional_picket') {
        if (($order -join ',') -cne 'regional_picket_armed,regional_picket_watch,regional_picket_fight,regional_picket_far,regional_picket_choice,regional_picket_taken' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_PICKET_OK enemies=3 bows=1 silver=0 deliveries=0 replay=true( |$)').Count -ne 1) {throw 'Incomplete picket survey'}
    } elseif ($Name -eq 'regional_guide') {
        if (($order -join ',') -cne 'regional_guide_pin,regional_guide_desk,regional_guide_marked,regional_guide_road,regional_guide_clear,regional_guide_fare' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_GUIDE_OK( |$)').Count -ne 1) {throw 'Incomplete guide survey'}
    } elseif ($Name -eq 'regional_shops') {
        if (($order -join ',') -cne 'regional_shops_bake,regional_shops_baker,regional_shops_oven,regional_shops_ticket,regional_shops_ride,regional_shops_forge,regional_shops_smith,regional_shops_anvil' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SHOPS_OK( |$)').Count -ne 1) {throw 'Incomplete working households'}
    } elseif ($Name -eq 'regional_stride') {
        if (($order -join ',') -cne 'regional_stride_hires,regional_stride_ready,regional_stride_north,regional_stride_roster' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_stride .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_STRIDE_OK ').Count -ne 1) {throw 'Incomplete continuous party walk'}
    } elseif ($Name -ceq 'regional_companion_hold') {
        Assert-SurveyCompanionHold -Section $Section -Order $order
    } elseif ($Name -ceq 'regional_trail_lore') {
        Assert-SurveyTrailLore $Section $order
    } elseif ($Name -ceq 'regional_companion_cache') {
        Assert-SurveyCompanionCache $Section $order
    } elseif ($Name -ceq 'regional_companion_trail') {
        Assert-SurveyCompanionTrail -Section $Section -Order $order
    } elseif ($Name -ceq 'regional_companion_watch') {
        Assert-SurveyCompanionWatch -Section $Section -Order $order
    } elseif ($Name -eq 'regional_company') {
        if (($order -join ',') -cne 'regional_hunt_armed,regional_hunt_turn,regional_hunt_trail,regional_hunt_shelter,regional_hunt_bench,regional_hunt_meal,regional_hunt_scout,regional_hunt_fight,regional_hunt_ready,regional_hunt_done,regional_company_roster,regional_company_invite,regional_company_walking,regional_company_bearing,regional_company_part,regional_company_again' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_company .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] COMPANY_BEARING key=journey\.crownatlas\.companion\.(near|far|level) distance=').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] COMPANY_UNTRACKED parted=true( |$)').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_COMPANY_OK hires=1 enemies=1 arrows=12 silver=1 rejoin=true parted=true( |$)').Count -ne 1) {throw 'Incomplete companion journey'}
    } elseif ($Name -eq 'regional_tracks') {
        if (($order -join ',') -cne 'regional_tracks_turn,regional_tracks_trail,regional_tracks_shelter,regional_tracks_bench,regional_tracks_meal,regional_tracks_scout,regional_tracks_standing,regional_tracks_learned,regional_tracks_again' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_tracks .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_WILD_OK marks=8 .* bites=1 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] TRACKS_SCOUT ').Count -ne 3 -or
            @($Section -cmatch '^\[ATLAS\] TRACKS_SCOUT number=1 learned=false arrows=0 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] TRACKS_SCOUT number=2 learned=true arrows=0 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] TRACKS_SCOUT number=3 learned=true arrows=0 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] TRACKS_STILL learned=false shift=true ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] TRACKS_PRINT learned=false ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] TRACKS_LOOK learned=false shift=false ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] TRACKS_READ learned=true shift=true ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] TRACKS_REPEAT same=true arrows=0 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] TRACKS_DISK world=.* version=1 inventory=0 arrows=0 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] TRACKS_LOGIN world=.* silver=6 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] TRACKS_REJOIN same=true ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_TRACKS_OK scout=3 marks=8 kills=0 silver=6 inventory=0 arrows=0 repeat=true rejoin=true ').Count -ne 1) {throw 'Incomplete shelter lesson'}
    } elseif ($Name -eq 'regional_tracks_east') {
        $steps=@($Section -cmatch '^\[ATLAS\] EAST_(SEEN|SKILL_FIXTURE|REPORT|READ) ')
        $names=foreach($line in $steps){($line -split ' ')[1]}
        if (($order -join ',') -cne 'regional_tracks_watch,regional_tracks_ground,regional_tracks_seen,regional_tracks_read' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_tracks_east .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] EAST_BEGIN .* untrained=true armed=false$').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] EAST_BODY ').Count -ne 3 -or
            @($Section -cmatch '^\[ATLAS\] EAST_WATCH visible=[1-9]\d* ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] EAST_RETIRED ').Count -ne 1 -or
            ($names -join ',') -cnotmatch '^(EAST_SEEN,)+EAST_SKILL_FIXTURE,EAST_REPORT,EAST_READ(,EAST_READ)+$' -or
            @($Section -cmatch '^\[ATLAS\] EAST_SEEN ' -cnotmatch ' noReport=true args=0 ').Count -or
            @($Section -cmatch '^\[ATLAS\] EAST_SKILL_FIXTURE .* via=FieldSigns\.learn seen=[1-9]\d* lastBefore=null changes=learnerNBT_only hunterLesson=false$').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] EAST_READ ' -cnotmatch ' unchanged=true ').Count -or
            @($Section -cmatch '^\[ATLAS\] EAST_DIAG ').Count -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_TRACKS_EAST_OK .* fixture=true repeatStable=true silver=6 jobs=0 ').Count -ne 1) {
            throw 'Incomplete east sentry observations or unlabelled skill fixture'
        }
    } elseif ($Name -eq 'regional_hunt') {
        if (($order -join ',') -cne 'regional_hunt_armed,regional_hunt_turn,regional_hunt_trail,regional_hunt_shelter,regional_hunt_bench,regional_hunt_meal,regional_hunt_scout,regional_hunt_fight,regional_hunt_ready,regional_hunt_done' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_hunt .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] HUNT_POSTED beforeTalk=true hidden=true ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] HUNT_RESUME same=true enemies=1 full=true safeTicks=').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] HUNT_DELIVERY arrows=12 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] HUNT_REPLY ').Count -ne 4 -or
            @($Section -cmatch '^\[ATLAS\] HUNT_REJOIN arrows=12 silver=2 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_HUNT_OK marks=8 lamps=3 enemies=1 arrows=12 silver=2 repeat=true rejoin=true( |$)').Count -ne 1) {throw 'Incomplete woodland hunt'}
    } elseif ($Name -eq 'regional_day') {
        if (($order -join ',') -cne 'regional_day_desk,regional_day_guide,regional_day_ticket,regional_day_ride,regional_day_exit,regional_day_armed,regional_day_watch,regional_day_fight,regional_day_far,regional_day_choice,regional_day_taken,regional_day_resale,regional_day_paid,regional_day_rejoin,regional_day_cold' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_SPAWN route=regional_day .* mode=SURVIVAL ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_PICKET_OK enemies=3 bows=1 silver=0 .* startingSilver=4 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] ROAD_DAY_DISK silver=1 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] ROAD_DAY_REJOIN silver=1 ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_DAY_OK guide=true fare=2 voluntaryExit=true start=6 sword=4 shields=0 camp=3 bow=1 sold=1 silver=1 disk=true rejoin=true ').Count -ne 1) {throw 'Incomplete survival road day'}
    } elseif ($Name -in 'regional_patrol','regional_march') {
        $short=$Name -eq 'regional_patrol'
        $expected=if ($short) {'hires,line,contact,stop,back,escort'} else {'hires,line,woods,contact,stop,back,delivery,veterans'}
        $result=if ($short) {'mode=patrol rejoin=true hires=1 dead=0 injured=true counter=true convoy=true deliveries=0 silver=1'} else {'mode=march rejoin=true hires=3 dead=0 injured=true counter=true convoy=true deliveries=1 silver=7'}
        if (($order -join ',') -cne ('regional_march_'+$expected.Replace(',',',regional_march_')) -or
            @($Section -cmatch "^\[ATLAS\] FREE_MARCH_OK $result( |$)").Count -ne 1) {throw 'Incomplete free party trip'}
        foreach ($proof in 'STAND','DISK','LOGIN','CONVOY') {
            if (@($Section -cmatch "^\[ATLAS\] FREE_MARCH_$proof ").Count -ne 1) {throw "Missing party proof $proof"}
        }
        if (@($Section -cmatch '^\[ATLAS\] FREE_MARCH_SWING target=').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] FREE_MARCH_SIGHT hires=(1|3) .* friendlyHits=0( |$)').Count -ne 1) {
            throw 'Missing or unsafe melee visibility probe'
        }
        if ($short) {
            foreach ($proof in 'REFUSED fighting=true hires=1 retained=1 contract=false','OUTSIDE_DISK world=','OUTSIDE_LOGIN world=') {
                if (@($Section -cmatch "^\[ATLAS\] FREE_MARCH_$proof").Count -ne 1) {throw "Missing patrol proof $proof"}
            }
        } elseif (@($Section -cmatch '^\[ATLAS\] FREE_MARCH_SERVICE trips=1 bonus=1 damage=6 gathered=3 silver=7 initial=5( |$)').Count -ne 1 -or
                  @($Section -cmatch '^\[ATLAS\] FREE_MARCH_HOVER row=0 input=Screen\.renderWithTooltip( |$)').Count -ne 1) {
            throw 'Missing returning guard attribute or roster check'
        }
    } elseif ($Name -eq 'regional_block') {
        if (($order -join ',') -cne 'regional_block_start,regional_block_refused,regional_block_wait,regional_block_refund' -or
            @($Section -cmatch '^\[ATLAS\] REGIONAL_BLOCK_OK refused=1 receipts=1 refunds=1 silver=6 restored=true ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] COACH_BARRIER ').Count -ne 3) {throw 'Incomplete roadblock test'}
    } elseif (@($Section -cmatch '^\[ATLAS\] REGIONAL_MAP_OK( |$)').Count -ne 1) {throw 'Incomplete regional map test'}
}
function Assert-SurveyRye {
    param([string]$Name,[string[]]$Section,[string]$Folder,[bool]$Multi)
    $photos=Get-Item -LiteralPath "$Folder/screenshots"
    if ($photos.Attributes -band [IO.FileAttributes]::ReparsePoint) {throw 'Redirected screenshots'}
    $prefix=if ($Multi) {"atlas-pack_series_$($Name)_"} else {'atlas-pack_'}
    $seen=@{}
    $required='rye_entry','rye_hired','rye_fork','rye_action','rye_result'
    if ($Name -eq 'rye_rearm') {$required='rye_entry','rye_armoury','rye_hired','rye_fork','rye_action','rye_shield','rye_rearmed','rye_result'}
    if ($Name -eq 'rye_bow') {$required='rye_entry','rye_armoury','rye_hired','rye_fork','rye_action','rye_draw','rye_result'}
    if ($Name -eq 'rye_slain') {$required='rye_entry','rye_hired','rye_fork','rye_action','rye_death','rye_result'}
    if ($Name -in 'rye_loot','rye_use') {$required='rye_entry','rye_hired','rye_fork','rye_action','rye_loot_mule','rye_loot_choice','rye_loot_taken','rye_loot_back','rye_result','rye_loot_closed'}
    if ($Name -eq 'rye_loot') {$required+='rye_sale_offer','rye_sale_done'}
    if ($Name -eq 'rye_use') {$required+='rye_use_bundle','rye_use_draw','rye_use_spent'}
    if ($Name -eq 'rye_guard') {$required='rye_entry','rye_armoury','rye_hired','rye_fork','rye_action','rye_shield','rye_blade','rye_result'}
    if ($Name -eq 'rye_lane') {$required='rye_entry','rye_lane_draw','rye_lane_walker','rye_lane_ally','rye_lane_wall','rye_lane_blade','rye_result'}
    if ($Name -eq 'rye_mail') {$required+='rye_armoury','rye_mail_worn','rye_mail_back','rye_mail_hit'}
    $index=0
    foreach ($line in @($Section -cmatch '^\[ATLAS\] ESCORT_SHOT ')) {
        if ($line -cnotmatch "^\[ATLAS\] ESCORT_SHOT route=$Name label=(rye_[a-z0-9_]{1,48})$") {
            throw "Unexpected escort frame $line"
        }
        $id=$Matches[1]
        if ($id -in $required) {
            if ($index -ge $required.Count -or $id -cne $required[$index]) {throw "Out of order $id"}
            $index++
        }
        $file=Get-Item -LiteralPath "$Folder/screenshots/$prefix$id.png" -ErrorAction SilentlyContinue
        if (!$file -or $file.PSIsContainer -or $file.Length -le 100 -or
            ($file.Attributes -band [IO.FileAttributes]::ReparsePoint) -or $seen.ContainsKey($id)) {
            throw "Missing, redirected or duplicate escort frame $Name/$id"
        }
        $seen[$id]=$true
    }
    if ($Name -eq 'rye_lane') {
        # A reversible isolated encounter has no trades, convoy or fabricated ESCORT_RESULT.
        $events=@($Section -cmatch '^\[ATLAS\] (LANE_(DRAW|HELD|RELEASE|HIT|RESULT)|ESCORT_RESULT|ESCORT_OK|ROW_DONE|ATLAS_END) ')
        if ($events.Count -ne 16 -or $index -ne 7 -or $seen.Count -ne 10 -or
            @($Section -cmatch '^\[ATLAS\] ESCORT_SPAWN route=rye_lane original=').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:main ').Count -ne 1 -or
            $events[12] -cnotmatch '^\[ATLAS\] LANE_RESULT archer=([a-f0-9-]{36}) metres=(\d+(?:\.\d+)?) releases=3 hits=3 blade=true restored=true silver=6$' -or
            [double]$Matches[2] -le 78) {throw 'Missing controlled lane evidence'}
        $archer=$Matches[1]
        $n=0
        $arrows=@{}
        foreach ($trial in 'WALKER','ALLY','WALL') {
            if ($events[$n] -cnotmatch "^\[ATLAS\] LANE_DRAW test=$trial archer=$archer tick=\d+$" -or
                $events[$n+1] -cnotmatch "^\[ATLAS\] LANE_HELD test=$trial archer=$archer onset=(\d+) through=(\d+) blocked=(\d+) extra=0$" -or
                [int]$Matches[1] -ge 21 -or [int]$Matches[2] -lt 26 -or [int]$Matches[3] -lt 10 -or
                $events[$n+2] -cnotmatch "^\[ATLAS\] LANE_RELEASE test=$trial archer=$archer arrow=([a-f0-9-]{36}) draw=(\d+)$" -or
                [int]$Matches[2] -lt 20) {throw "Missing obstruction or short draw in $trial"}
            $arrow=$Matches[1]
            if ($arrows.ContainsKey($arrow) -or $events[$n+3] -cnotmatch "^\[ATLAS\] LANE_HIT test=$trial archer=$archer arrow=$arrow damage=[1-9]") {
                throw "Missing unique real impact in $trial"
            }
            $arrows[$arrow]=$true
            $n+=4
        }
        $wind=@($Section -cmatch '^\[ATLAS\] WIND_')
        if ($wind.Count -ne 4 -or !$seen.ContainsKey('rye_wind_guard') -or
            !$seen.ContainsKey('rye_wind_weak') -or !$seen.ContainsKey('rye_wind_full') -or
            $wind[0] -cnotmatch '^\[ATLAS\] WIND_FIXTURE run=[a-f0-9-]{36} actor=([a-f0-9-]{36}) range=' -or
            $wind[1] -cnotmatch "^\[ATLAS\] WIND_HIT test=TIRED actor=$($Matches[1]) points=(\d+) charge=1.0 raw=6.0 loss=([\d.]+) hp=" -or
            [int]$Matches[1] -ge 20 -or [Math]::Abs([double]$Matches[2]-2.7) -ge .01) {
            throw 'Missing measured low stamina hit'
        }
        $actor=($wind[0] -split ' actor=')[1].Split(' ')[0]
        if ($wind[2] -cnotmatch "^\[ATLAS\] WIND_HIT test=FRESH actor=$actor points=100 charge=1.0 raw=6.0 loss=([\d.]+) hp=" -or
            [Math]::Abs([double]$Matches[1]-6) -ge .01 -or
            $wind[3] -cnotmatch '^\[ATLAS\] WIND_OK misses=(\d+) taps=(\d+) low=(\d+) shield=(\d+) recovery=(\d+) damage=\S+ restored=true rank=0 silver=6$' -or
            [int]$Matches[1] -lt 5 -or [int]$Matches[2] -lt 5 -or [int]$Matches[3] -ge 20 -or
            [int]$Matches[4] -lt 20 -or [int]$Matches[5] -lt 40) {throw 'Missing guard or fresh comparison'}
        if ($events[13] -cne '[ATLAS] ESCORT_OK route=rye_lane shots=10' -or
            $events[14] -cne '[ATLAS] ROW_DONE row=1 view=rye_lane' -or
            $events[15] -cnotmatch '^\[ATLAS\] ATLAS_END errors=0 world=AtlasQA-[a-f0-9-]{36} views=1 walks=1 shots=10 .* skipped=0$') {
            throw 'Incomplete lane run'
        }
        return
    }
    # A controller acknowledgement cannot substitute for the server result.
    $tail=@($Section -cmatch '^\[ATLAS\] (ESCORT_RESULT|ESCORT_OK|ROW_DONE|ATLAS_END) ')
    $outcome=switch ($Name) {
        'rye_rearm'  {'silver=0 survivors=0 dead=0 injured=false hits=0 kit=0 sword=true combat=true nextDay=false rejoin=true'}
        'rye_flee'   {'silver=1 .* combat=true nextDay=false rejoin=true'}
        'rye_free'   {'silver=6 survivors=0 .* sword=true combat=false nextDay=true rejoin=false'}
        'rye_safe'   {'silver=\d+ .* combat=false nextDay=true rejoin=false'}
        'rye_battle' {'silver=\d+ .* combat=true nextDay=true rejoin=false'}
        'rye_use'    {'silver=9 .* combat=true nextDay=false rejoin=true'}
        'rye_loot'   {'silver=11 .* combat=true nextDay=false rejoin=true'}
        'rye_guard'  {'silver=0 survivors=0 dead=0 injured=false hits=0 kit=0 sword=true combat=true nextDay=false rejoin=false'}
        'rye_bow'    {'silver=9 .* combat=true nextDay=false rejoin=false'}
        'rye_mail'   {'silver=3 survivors=0 dead=0 injured=false hits=0 kit=0 sword=false combat=true nextDay=false rejoin=true'}
        'rye_slain'  {'silver=4 survivors=0 dead=0 injured=false hits=0 kit=0 sword=false combat=true nextDay=false rejoin=false'}
        'rye_loss'   {'silver=3 survivors=1 dead=0 .* combat=true nextDay=true rejoin=false'}
        default {throw "Unknown escort $Name"}
    }
    if ($tail.Count -ne 4 -or $tail[0] -cnotmatch "^\[ATLAS\] ESCORT_RESULT route=$Name metres=(\d+(?:\.\d+)?) peak=\S+ signed=([a-f0-9-]{36}) $outcome inputs=(\d+)$") {
        throw "Missing or inconsistent escort result $Name"
    }
    $run=$Matches[2]
    $inputs=[int]$Matches[3]
    $minDistance=if ($Name -in 'rye_flee','rye_slain','rye_guard','rye_rearm') {119} else {180}
    $minOrders=if ($Name -eq 'rye_slain') {3} elseif ($Name -eq 'rye_loss') {4} else {5}
    if ([double]$Matches[1] -le $minDistance -or $inputs -lt $minOrders) {throw "Short escort $Name"}
    $clicks=@($Section -cmatch '^\[ATLAS\] ESCORT_CLICK act=')
    $receipt=switch ($Name) {'rye_rearm' {'ABORT'} 'rye_guard' {'DIRECT'} 'rye_slain' {'DIRECT'} 'rye_flee' {'ABORT'} 'rye_loss' {'HIRE'} default {'GIVE'}}
    $count=if ($Name -in 'rye_flee','rye_rearm') {2} else {1}
    if ($clicks.Count -ne $inputs -or @($clicks -cmatch " act=$receipt ").Count -ne $count) {throw "Missing $receipt $Name"}
    $price=if ($Name -eq 'rye_loss') {3} else {1}
    if ($Name -eq 'rye_slain') {
        $fall=@($Section -cmatch '^\[ATLAS\] ESCORT_(SLAIN|RESPAWN|HEALTH|RESULT) ')
        if ($inputs -ne 3 -or $clicks[0] -cnotmatch ' act=FOOD ' -or $clicks[1] -cnotmatch ' act=START ' -or
            $fall.Count -ne 4 -or $fall[0] -cnotmatch "^\[ATLAS\] ESCORT_SLAIN run=$run owner=([a-f0-9-]{36}) raider=[345] difficulty=NORMAL$" -or
            $fall[1] -cnotmatch "^\[ATLAS\] ESCORT_RESPAWN run=$run owner=$($Matches[1]) at=\(" -or
            $fall[2] -cnotmatch '^\[ATLAS\] ESCORT_HEALTH difficulty=NORMAL least=0\.0 end=[1-9]' -or
            $fall[3] -cne $tail[0]) {throw "Incomplete defeat or respawn $Name"}
    } elseif ($Name -in 'rye_loot','rye_use') {
        $events=@($Section -cmatch '^\[ATLAS\] (LOOT_|TRAIL_|ESCORT_DAWN )')
        $orders=@($clicks | ForEach-Object {if ($_ -cmatch ' act=([A-Z_]+) ') {$Matches[1]}})
        $expected='HIRE,HIRE,HIRE,FOOD,START,DIRECT,STOP,TAKE_BOW,WALK,GIVE'
        $wear=64
        if ($Name -eq 'rye_use') {$expected+=',ARROWS'} else {
            $wear=32
            $expected=$expected.Replace('TAKE_BOW','TAKE_BLADE')+',SELL_SPOIL'
            if (@($Section -ceq "[ATLAS] RYE_SALE_REPLAY run=$run silver=11 blades=0").Count -ne 1 -or
                @($Section -ceq "[ATLAS] RYE_SALE_OK run=$run silver=11 blades=0 deliveries=1 replay=true").Count -ne 1) {
                throw 'Incomplete or duplicate resale'
            }
        }
        if (@($Section -ceq "[ATLAS] PICKET_COLD run=$run saved=0 returned=0 boundary=48000 rejoin=true").Count -ne 1) {throw 'Camp changed on reload'}
        if ($inputs -ne ($expected -split ',').Count -or ($orders -join ',') -cne $expected -or
            $events.Count -ne 7 -or $events[0] -cnotmatch "^\[ATLAS\] LOOT_CLEAR run=$run enemies=3 silver=1 hp=" -or
            $events[1] -cne "[ATLAS] LOOT_TAKEN run=$run slots=1 durability=$wear arrows=0 silver=1" -or
            $events[2] -cnotmatch "^\[ATLAS\] TRAIL_QUIT (world=AtlasQA-[a-f0-9-]{36} owner=([a-f0-9-]{36}) run=$run .* silver=1 feet=\([^)]+\)) party=\[(.+)\]$") {
            throw 'Incomplete live road salvage'
        }
        $snapshot=$Matches[1]
        $owner=$Matches[2]
        $party=($Matches[3] -split ', ' | Sort-Object) -join ', '
        if ($events[3] -cne "[ATLAS] LOOT_DISK run=$run durability=$wear owner=$owner" -or
            $events[4] -cne "[ATLAS] TRAIL_DISK $snapshot party=[]" -or
            $events[5] -cnotmatch "^\[ATLAS\] TRAIL_REJOIN $([regex]::Escape($snapshot)) party=\[(.+)\]$" -or
            (($Matches[1] -split ', ' | Sort-Object) -join ', ') -cne $party -or
            $events[6] -cne "[ATLAS] LOOT_OK run=$run skipped=true rejoin=true durability=$wear arrows=0 deliveries=1 silver=10") {
            throw 'Salvage, owner, pause, crew or silver changed on reload'
        }
        if ($Name -eq 'rye_use') {
            $use=@($Section -cmatch '^\[ATLAS\] (LOOT_OK |ESCORT_CLICK act=ARROWS |RYE_USE_|ESCORT_RESULT )')
            if ($use.Count -ne 6 -or $use[0] -cne $events[6] -or $use[1] -cne $clicks[10] -or
                $use[2] -cne "[ATLAS] RYE_USE_BOUGHT run=$run silver=9 arrows=12 durability=64" -or
                $use[3] -cnotmatch "^\[ATLAS\] RYE_USE_RELEASE run=$run owner=$owner arrow=([a-f0-9-]{36}) draw=(\d+) sky=true$" -or
                [int]$Matches[2] -lt 20 -or
                $use[4] -cne "[ATLAS] RYE_USE_OK run=$run arrow=$($Matches[1]) silver=9 arrows=11 durability=63 shots=1" -or
                $use[5] -cne $tail[0]) {throw 'Missing released salvage arrow or inconsistent payment and wear'}
        }
    } elseif ($Name -eq 'rye_guard') {
        $proof=@($Section -cmatch '^\[ATLAS\] GUARD_OK ')
        $buy=@($Section -cmatch '^\[ATLAS\] GUARD_BUY ')
        if ($inputs -ne 6 -or $clicks[0] -cnotmatch ' act=KIT_OPEN ' -or $clicks[1] -cnotmatch ' act=KIT_BLADE ' -or
            $clicks[2] -cnotmatch ' act=KIT_OPEN ' -or $clicks[3] -cnotmatch ' act=KIT_SHIELD ' -or
            $clicks[4] -cnotmatch ' act=START ' -or $clicks[5] -cnotmatch ' act=DIRECT ' -or
            $buy.Count -ne 2 -or $buy[0] -cne '[ATLAS] GUARD_BUY silver=2 item=blade' -or
            $buy[1] -cne '[ATLAS] GUARD_BUY silver=0 item=shield' -or $proof.Count -ne 1 -or
            $proof[0] -cnotmatch "^\[ATLAS\] GUARD_OK run=$run arrow=([a-f0-9-]{36}) shots=[1-9]\d* draw=(\d+) blocked=[1-9]\d* high=(\d+) low=(\d+) wear=\d+ outcome=(MULE|SLAIN)$") {
            throw 'Incomplete shield purchases or contact'
        }
        $arrow=$Matches[1]
        if ([int]$Matches[2] -lt 20 -or [int]$Matches[3] -gt 100 -or [int]$Matches[4] -ge [int]$Matches[3] -or
            ($Matches[5] -eq 'SLAIN' -and !$seen.ContainsKey('rye_death')) -or
            @($Section -cmatch "^\[ATLAS\] GUARD_RELEASE run=$run arrow=$arrow ").Count -ne 1 -or
            @($Section -cmatch "^\[ATLAS\] GUARD_BLOCK run=$run arrow=$arrow ").Count -ne 1) {
            throw 'Unverified shield impact or stamina'
        }
    } elseif ($Name -eq 'rye_bow') {
        if ($inputs -ne 5 -or @($clicks -cmatch ' act=HIRE ').Count -ne 2 -or
            @($clicks -cmatch ' act=DIRECT ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] RYE_BOW_BUY silver=2 bows=1 arrows=12$').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] RYE_BOW_OK shots=[1-9]\d* .* rank=1 silver=9 friendly=false$').Count -ne 1) {
            throw 'Incomplete live bow observation'
        }
    } elseif ($Name -eq 'rye_mail') {
        $iron=@($Section -cmatch '^\[ATLAS\] RYE_MAIL_(RECEIPT|BUY|DISK|REJOIN|DAMAGE|OK) ')
        if ($inputs -ne 7 -or @($clicks -cmatch ' act=START ').Count -ne 2 -or
            @($clicks -cmatch ' act=WOODS ').Count -ne 1 -or @($clicks -cmatch ' act=DIRECT ').Count -ne 1 -or
            @($clicks -cmatch ' act=ABORT ').Count -ne 2 -or @($Section -cmatch '^\[ATLAS\] ESCORT_DAWN ').Count -ne 0 -or
            @($Section -cmatch '^\[ATLAS\] RYE_MAIL_CLICK ').Count -ne 2 -or $iron.Count -ne 6 -or
            $iron[0] -cnotmatch '^\[ATLAS\] RYE_MAIL_RECEIPT run=([a-f0-9-]{36}) silver=12 crew=0$') {
            throw 'Missing solo iron purchase'
        }
        $first=$Matches[1]
        if ($first -eq $run -or $iron[1] -cne '[ATLAS] RYE_MAIL_BUY silver=3 slots=4 armour=15' -or
            $iron[2] -cnotmatch '^\[ATLAS\] RYE_MAIL_DISK silver=3 slots=4 feet=' -or
            $iron[3] -cnotmatch '^\[ATLAS\] RYE_MAIL_REJOIN silver=3 slots=4 armour=15 feet=' -or
            $iron[4] -cnotmatch "^\[ATLAS\] RYE_MAIL_DAMAGE run=$run enemy=[345] raw=([\d.]+) applied=([\d.]+) hp=\S+ wear=\d+$" -or
            [double]$Matches[1] -le [double]$Matches[2] -or [double]$Matches[2] -le 0 -or
            $iron[5] -cne "[ATLAS] RYE_MAIL_OK first=$first second=$run silver=3 delivered=1 fled=1") {
            throw 'Incomplete iron rejoin or damage observation'
        }
    } elseif ($Name -eq 'rye_rearm') {
        $events=@($Section -cmatch '^\[ATLAS\] REARM_')
        $orders=@($clicks | ForEach-Object {if ($_ -cmatch ' act=([A-Z_]+) ') {$Matches[1]}})
        $arrows=@($Section -cmatch "^\[ATLAS\] GUARD_RELEASE run=$run ")
        if ($inputs -ne 8 -or ($orders -join ',') -cne 'KIT_OPEN,KIT_BLADE,KIT_OPEN,KIT_SHIELD,START,DIRECT,ABORT,ABORT' -or
            $arrows.Count -ne 2 -or $events.Count -ne 6 -or
            $arrows[0] -cnotmatch ' arrow=([a-f0-9-]{36}) ticks=\d+ at=') {throw 'Missing real rearm actions'}
        $first=$Matches[1]
        $bar='\[(?:\d+, ){6}\d+\]'
        if (@($Section -cmatch "^\[ATLAS\] GUARD_BLOCK run=$run arrow=$first ").Count -ne 1 -or
            $events[0] -cnotmatch "^\[ATLAS\] REARM_QUIT (run=$run arrows=1 player=\d+/\d+/\d+/\d+ (slot3=$bar slot4=$bar slot5=$bar empty=0,1,2))$") {
            throw 'Missing original party or shield impact'
        }
        $state=$Matches[1]
        $meters=$Matches[2]
        if ($events[1] -cne "[ATLAS] REARM_DISK $state" -or $events[2] -cne "[ATLAS] REARM_LOGIN $state" -or
            $events[3] -cnotmatch "^\[ATLAS\] REARM_ACTORS run=$run arrows=1 player=\d+/\d+/\d+/\d+ $([regex]::Escape($meters)) at=\d+$" -or
            $events[4] -cnotmatch "^\[ATLAS\] REARM_AGAIN run=$run arrow=([a-f0-9-]{36}) waited=(\d+) remaining=(\d+) draw=(\d+)$") {
            throw 'Rearm save, login or actor restoration mismatch'
        }
        $second=$Matches[1]
        if ($first -eq $second -or [int]$Matches[4] -lt 22 -or [int]$Matches[3] -lt 1 -or
            [int]$Matches[2] -lt (28+[int]$Matches[3]) -or $arrows[1] -cnotmatch " arrow=$second " -or
            $events[5] -cne "[ATLAS] REARM_OK run=$run spent=2 result=FLED silver=0") {throw 'Extra or premature arrow'}
    } elseif ($Name -ne 'rye_flee' -and @($Section -cmatch "^\[ATLAS\] ESCORT_DAWN .* offer=$price$").Count -ne 1) {
        throw "Incomplete next day $Name"
    }
    if ($index -ne $required.Count -or @($Section -cmatch "^\[ATLAS\] ESCORT_SPAWN route=$Name original=").Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] PRESET confirmed=crownatlas:main ').Count -ne 1 -or
        $tail[1] -cne "[ATLAS] ESCORT_OK route=$Name shots=$($seen.Count)" -or
        $tail[2] -cne "[ATLAS] ROW_DONE row=1 view=$Name" -or
        $tail[3] -cnotmatch "^\[ATLAS\] ATLAS_END errors=0 world=(AtlasQA-[a-f0-9-]{36}) views=1 walks=1 shots=$($seen.Count) .* skipped=0$") {
        throw "Incomplete independent escort route $Name"
    }
    if ($Name -eq 'rye_flee') {
        $world=$Matches[1]
        $trail=@($Section -cmatch '^\[ATLAS\] TRAIL_')
        $steps='QUIT','DISK','REJOIN'
        if ($trail.Count -ne 3 -or [array]::IndexOf($Section,$trail[2]) -gt [array]::IndexOf($Section,$tail[0])) {
            throw "Incomplete fork resume $world"
        }
        for ($i=0;$i -lt 3;$i++) {
            if ($trail[$i] -cnotmatch "^\[ATLAS\] TRAIL_$($steps[$i]) world=$world (owner=[a-f0-9-]{36} run=$run metres=\S+ food=\d+ ate=true morale=\d+ silver=\d+ feet=\([^)]+\)) party=\[(.*)\]$") {
                throw "Mismatched fork resume $world"
            }
            $party=($Matches[2] -split ', ' | Sort-Object) -join ', '
            if ($i -eq 0) {$state=$Matches[1];$actors=$party}
            $expected=if ($i -eq 1) {''} else {$actors}
            if (!$actors -or $Matches[1] -cne $state -or $party -cne $expected) {
                throw "Changed fork snapshot $world"
            }
        }
    }
}
function Assert-SurveyVoyage {
    param([string]$Name,[string[]]$Section,[string]$Folder)
    $mode=switch ($Name) {'voyage' {'voyage_salt'} 'voyage_rain' {'rain_voyage_salt'} 'guest' {'voyage_guest'} default {$Name}}
    $result=@($Section -cmatch '^\[ATLAS\] VOYAGE_END ')
    $frames=@($Section -cmatch '^\[ATLAS\] VOYAGE_SHOT ')
    if (@($Section -cmatch '^\[ATLAS\] VOYAGE_START ').Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] ROW_DONE row=2 view=$mode$").Count -ne 1 -or
        $result.Count -ne 1 -or $frames.Count -lt 2 -or
        $result[0] -cnotmatch "^\[ATLAS\] VOYAGE_END pass=true .* shots=$($frames.Count) ") {
        throw "Incomplete voyage $Name"
    }
    $seen=@{}
    foreach ($frame in $frames) {
        if ($frame -cnotmatch "^\[ATLAS\] VOYAGE_SHOT (series_$($mode)_[a-z0-9_]+) at=") {
            throw "Mismatched screenshot for $Name"
        }
        $id=$Matches[1]
        $file=Get-Item -LiteralPath "$Folder/screenshots/atlas-voyage_$id.png" -ErrorAction SilentlyContinue
        if (!$file -or $file.PSIsContainer -or $file.Length -le 100 -or
            ($file.Attributes -band [IO.FileAttributes]::ReparsePoint) -or $seen.ContainsKey($id)) {
            throw "Missing, redirected or duplicate photo $id"
        }
        $seen[$id]=$true
    }
    if ($Name -notin 'guest','voyage_escort','voyage_recall','voyage_hooks','voyage_rails') {return}
    if (@($Section -cmatch "^\[ATLAS\] VOYAGE_FRESH view=$mode clear=true$").Count -ne 1 -or
        @($Section -cmatch '^\[ATLAS\] VOYAGE_START .* service=6->7$').Count -ne 1 -or
        @($Section -cmatch "^\[ATLAS\] ATLAS_END errors=0 .* views=2 walks=2 shots=$($frames.Count+2) ").Count -ne 1) {
        throw "Bad short-voyage world $Name"
    }
    if ($Name -eq 'guest') {
        if (@($Section -cmatch '^\[ATLAS\] GUEST_DIALOGUE .* resumed=(IDLE|WALK)$').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] GUEST_END preGate=true .* rejoin=0 ').Count -ne 1 -or
            $frames.Count -ne 6 -or $result[0] -cnotmatch ' job=CAPTAIN ') {throw 'Missing guest conversation'}
        $prefix="series_${mode}_"
        $required='pier','deck','mabel','mabel_answer','anchor','sea'
    } else {
        $kind=$Name.Substring(7)
        $prefix="series_${mode}_${kind}_"
        $recall=if ($kind -eq 'recall') {'true'} else {'false'}
        if (@($Section -cmatch "^\[ATLAS\] ESCORT_END pass=true recall=$recall ").Count -ne 1 -or
            $result[0] -cnotmatch ' orders=4 steering=0 .* job=WATCH .* retired=true drill=false$') {
            throw "Missing guard drill $Name"
        }
        $required='pier','deck','offer','overtake','retire','clear','old_drill'
        if ($kind -eq 'recall') {$required+='recall'}
        else {
            $required+='close','break'
            if ($kind -eq 'rails') {
                $required+='fore','waist','aft','credit'
                if (@($Section -cmatch '^\[ATLAS\] RAIL_END pass=true .* uses=3 .* due=3 saved=3 .* pictures=3$').Count -ne 1) {
                    throw 'Incomplete rail drill'
                }
            } else {
                $required+='beam'
                if ($kind -eq 'hooks') {
                    $required+='credit'
                    if (@($Section -cmatch '^\[ATLAS\] HOOK_END pass=true .* events=2 due=1 stored=true .* back=true$').Count -ne 1) {
                        throw 'Missing repeat hook check'
                    }
                }
            }
        }
    }
    foreach ($pose in $required) {
        if (!$seen.ContainsKey($prefix+$pose)) {throw "Missing photograph $Name/$pose"}
    }
}
# Use the same Java parsers as the real client, even for a merged -Then
# table. No Gradle, Forge, game folders, compiler leases or class caches.
# The game rechecks these inputs. The preflight does not grant a bypass.
function Test-SurveyInput {
    param([string]$ProjectPath,[string]$Table,[string]$Following,[string[]]$Joined)
    $java='java.exe'
    $compiler='javac.exe'
    if ($env:JAVA_HOME -and (Test-Path -LiteralPath "$env:JAVA_HOME/bin/javac.exe" -PathType Leaf)) {
        $java="$env:JAVA_HOME/bin/java.exe"
        $compiler="$env:JAVA_HOME/bin/javac.exe"
    }
    $build=[IO.Directory]::CreateDirectory((Join-Path $ProjectPath '.localbuild')).FullName
    $id='survey-preflight-'+[guid]::NewGuid().ToString('N')
    $temp=Join-Path $build $id
    $joinedFile=Join-Path $temp 'joined.tsv'
    $created=New-Item -Path $temp -ItemType Directory -ErrorAction Stop
    try {
        $sources=foreach ($name in 'Views','Series','Preflight') {
            Join-Path $PSScriptRoot "smoke/cn/crownatlas/AtlasSmoke$name.java"
        }
        if ($null -ne $Joined) {
            $Table=$joinedFile
            [IO.File]::WriteAllLines($Table,$Joined,[Text.UTF8Encoding]::new($false))
        }
        $params=@($Table)
        if ($Following) {$params+=$Following}
        & $compiler -J-Xmx128m -J-XX:TieredStopAtLevel=1 -proc:none --release 17 -encoding UTF-8 -classpath $temp -d $temp @sources
        if ($LASTEXITCODE -ne 0) {throw 'Could not compile the JDK 17 survey parser'}
        & $java -Xmx80m -XX:TieredStopAtLevel=1 -cp $temp cn.crownatlas.AtlasSmokePreflight @params
        if ($LASTEXITCODE -ne 0) {throw "Invalid survey input for $Route. No client launched."}
    } finally {
        # Only remove our unique scratch directory. Keep unexpected files.
        $current=Get-Item -LiteralPath $temp -Force
        if ($created.FullName -eq $current.FullName -and $current.Parent.FullName -eq $build -and
            $current.Name -ceq $id -and !($current.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
            $files=Join-Path $temp 'cn/crownatlas'
            if ([IO.Directory]::Exists($files)) {
                if (((Get-Item -LiteralPath "$temp/cn").Attributes -bor
                     (Get-Item -LiteralPath $files).Attributes) -band [IO.FileAttributes]::ReparsePoint) {
                    throw "Unexpected redirect under $temp"
                }
                foreach ($f in (Get-ChildItem -LiteralPath $files -File -Filter 'AtlasSmoke*.class')) {
                    Remove-Item -LiteralPath $f.FullName -ErrorAction Stop
                }
            }
            if ([IO.File]::Exists($joinedFile)) {Remove-Item -LiteralPath $joinedFile}
            foreach ($dir in $files,"$temp/cn",$temp) {
                if ([IO.Directory]::Exists($dir)) {[IO.Directory]::Delete($dir,$false)}
            }
        }
    }
}
function Assert-SurveyTour {
    param([string]$Name,[string[]]$Section,[string]$Folder)
    $prefix='atlas-pack_'
    $auto=if ($Name -eq 'helm_posts') {0} else {1}
    $frames=@()
    $rows=@()
    if ($Name -in 'ration_walk','ration_apple') {
        $kind=if ($Name -eq 'ration_walk') {'BREAD'} else {'APPLE'}
        $rows=@("sky_$Name")
        foreach ($id in 'price','bag','shoulder','delivery') {$frames+="series_sky_${Name}_ration_$id"}
        if (@($Section -cmatch "^\[ATLAS\] RATION_OK kind=$kind .* silver=6>5>6>5>8 photos=4 ").Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] RATION_BAG ').Count -ne 1 -or
            @($Section -cmatch '^\[ATLAS\] RATION_BUTTON .* dock=false$').Count -ne 3 -or
            @($Section -cmatch '^\[ATLAS\] RATION_BUTTON .* dock=true$').Count -ne 1) {
            throw "Incomplete delivery $Name"
        }
    } elseif ($Name -eq 'ration_shifts') {
        $rows='rain_ration_crane','sky_ration_roof','sky_ration_closed'
        $frames=$rows
        foreach ($view in $rows) {
            if (@($Section -cmatch "^\[ATLAS\] RATION_SHIFT_OK $view actor=").Count -ne 1) {throw "Incomplete shift $view"}
        }
    } elseif ($Name -eq 'citizen_tools') {
        $rows=@('sky_citizen_tools')
        $frames='tools_approach','tools_talk','tools_shop','tools_home'
        if (@($Section -cmatch '^\[ATLAS\] CITIZEN_TOOLS_OK ').Count -ne 1) {throw 'Incomplete tool purchase'}
    } elseif ($Name -eq 'citizen_market') {
        $rows='sky_citizen_grain','rain_citizen_eaves','sky_citizen_night'
        $frames='citizen_order','citizen_grain','citizen_return','citizen_rain','citizen_night'
        if (@($Section -cmatch '^\[ATLAS\] CITIZEN_OK ').Count -ne 3) {throw 'Incomplete customer loop'}
    } else {
        $prefix='atlas-helm_'
        $view=switch ($Name) {'helm' {'helm_salt'} 'shoal_salt' {'helm_shoal'} 'shoal_signal' {'helm_signal'} default {$Name}}
        $rows=@($view)
        $count=switch ($Name) {'helm_posts' {13} 'helm_handoff' {11} 'shoal_signal' {5} default {7}}
        $pass=switch ($Name) {
            'shoal_salt' {'SHOAL_SALT_OK wheel=both captain=true .+ paid=0$'}
            'shoal_signal' {'SHOAL_SIGNAL_OK automatic=true salary=0 '}
            default {"HELM_END pass=true shots=$count "}
        }
        foreach ($line in @($Section -cmatch '^\[ATLAS\] HELM_SHOT ')) {
            if ($line -cnotmatch "^\[ATLAS\] HELM_SHOT (series_${view}_[a-z0-9_]+) screen=") {
                throw "Unexpected helm photograph $Name"
            }
            $frames+=$Matches[1]
        }
        if ($frames.Count -ne $count -or @($Section -cmatch "^\[ATLAS\] $pass").Count -ne 1) {
            throw "Incomplete steering $Name"
        }
    }
    $expected=$auto+$rows.Count
    if (@($Section -cmatch "^\[ATLAS\] ATLAS_END errors=0 .* views=$expected walks=$expected shots=$($frames.Count+2*$auto) ").Count -ne 1) {
        throw "Incorrect walk or photograph count for $Name"
    }
    for ($i=0; $i -lt $rows.Count; $i++) {
        if (@($Section -ceq "[ATLAS] ROW_DONE row=$($i+1+$auto) view=$($rows[$i])").Count -ne 1) {
            throw "Incomplete controller row $($rows[$i])"
        }
    }
    $photos=Get-Item -LiteralPath "$Folder/screenshots"
    if ($photos.Attributes -band [IO.FileAttributes]::ReparsePoint) {throw 'Redirected screenshots'}
    $seen=@{}
    foreach ($id in $frames) {
        $file=Get-Item -LiteralPath "$Folder/screenshots/$prefix$id.png" -ErrorAction SilentlyContinue
        if (!$file -or $file.PSIsContainer -or $file.Length -le 100 -or
            ($file.Attributes -band [IO.FileAttributes]::ReparsePoint) -or $seen.ContainsKey($id)) {
            throw "Missing, redirected or duplicate photo $id"
        }
        $seen[$id]=$true
    }
}
Push-Location -LiteralPath $project
try {
    $views=Join-Path $PSScriptRoot "$Route.tsv"
    if (!(Test-Path -LiteralPath $views -PathType Leaf)) {throw "No such survey $Route"}
    if (!$PreflightOnly -and !$Profile) {throw 'Provide a fresh -Profile for a game run'}
    if (!$PreflightOnly -and !(Test-Path -LiteralPath $Assets -PathType Container)) {throw "No local asset library at $Assets"}
    if ($Then -eq 'reef_perf' -or ($Route -eq 'reef_perf' -and
        ($Distance -ne 6 -or $Film -or $Then -or $NextWorld -or $PSBoundParameters['DrainUploads']))) {
        throw 'Run reef_perf alone with -Distance 6 and the default renderer'
    }
    # Unlike -Then, each route starts its own server with a fresh save.
    # All rows stay in order. The roadface_short world sets its own 5/5 view and simulation distances.
    $tour='ration_walk','ration_apple','ration_shifts','citizen_market','citizen_tools',
        'helm','helm_posts','helm_bindings','helm_handoff','shoal_salt','shoal_signal'
    $rye='rye_rearm','rye_safe','rye_battle','rye_flee','rye_loss','rye_free','rye_slain','rye_bow','rye_guard','rye_lane','rye_mail','rye_loot','rye_use'
    $regional='regional_map','regional_coach','regional_block','regional_west','regional_load','regional_charter','regional_wild','regional_inn','regional_village','regional_picket','regional_guide','regional_shops','regional_day','regional_patrol','regional_march','regional_hunt','regional_tracks','regional_tracks_east','regional_company','regional_stride'
    $regional+='regional_companion_hold','regional_companion_trail','regional_companion_watch'
    $regional+='regional_companion_cache'
    $regional+='regional_trail_lore'
    $regional+='regional_escort_passing'
    $regional+='regional_saddle','regional_saddlebags','regional_land','regional_iron','regional_coach_horse','regional_order','regional_estate','regional_birch_office','regional_birch_relief','regional_works','regional_relief','regional_bridge','regional_home','regional_grain'
    $regional+='regional_vault','regional_vault_guard','regional_vault_watch','regional_vault_reply','regional_asking','regional_house','regional_oak_seat','regional_house_display','regional_house_legacy','regional_house_earned','regional_house_estate','regional_east_coach','regional_locker','regional_reeve','regional_skiff'
    $regional+='regional_reed_locker','regional_capital_locker','regional_copper_locker'
    $regional+='regional_front','regional_front_join','regional_front_food','regional_front_service','regional_front_pay','regional_front_post'
    $regional+='regional_front_pass','regional_front_fare'
    $regional+='regional_harbour_skiff','regional_skiff_island'
    $regional+='regional_wheat','regional_copper','regional_seed','regional_pad','regional_seed_relay','regional_sheaf_mount','regional_sheaf_arrows','regional_sheaf_ride'
    $regional+='regional_cairn'
    $regional+='regional_quarry'
    $regional+='regional_reed_appeal','regional_reed_mark'
    $regional+='regional_east_revive','regional_east_effort','regional_road_quiet','regional_brace'
    $regional+='regional_fork_blade'
    $regional+='regional_bounty'
    $regional+='regional_duel','regional_duel_evade','regional_duel_shield','regional_duel_probe','regional_duel_rush','regional_duel_again','regional_duel_wait'
    if ($Route -ceq 'regional_duel_again' -and !$NextWorld -and !$Film) {$NextWorld='regional_duel_wait'}
    # Three fresh worlds, with the normal seed. The fourth strict guard
    # probe is opt-in so older builds can still run the comparison.
    if ($Route -ceq 'regional_duel' -and !$NextWorld) {$NextWorld='regional_duel_evade,regional_duel_shield'}
    $regional+='regional_home_shop'
    $regional+='regional_camp_night'
    $regional+='regional_front_bows','regional_front_muster','regional_front_captain','regional_front_patrol','regional_front_rescue','regional_front_field','regional_sand_field','regional_sand_join','regional_sand_hire'
    $regional+='regional_battle_mark'
    $regional+='regional_sand_pact'
    $regional+='regional_sand_reserve','regional_sand_news','regional_sand_intel'
    $regional+='regional_sand_flank'
    $regional+='regional_sand_aid'
    $regional+='regional_patrol_order'
    $regional+='regional_patrol_advance'
    $regional+='regional_patrol_scout','regional_patrol_exit'
    $regional+='regional_patrol_bow','regional_patrol_screen'
    $regional+='regional_patrol_supply','regional_patrol_rearm'
    $regional+='regional_sand_march','regional_sand_scope'
    $regional+='regional_ridge_beacon'
    $regional+='regional_sand_relief','regional_bench_line','regional_bench_host'
    $regional+='regional_arrow_exit'
    $regional+='regional_bend','regional_bend_warn','regional_bend_barter'
    $regional+='regional_west_lamp','regional_west_pass','regional_west_detour','regional_west_rider','regional_west_horn','regional_west_scout','regional_west_camp','regional_west_yield','regional_west_relay'
    $regional+='regional_stress_48','regional_stress_96'
    $regional+='regional_west_join','regional_west_wing','regional_west_flag','regional_west_relic','regional_west_transfer'
    $regional+='regional_west_dawn','regional_west_cross'
    $regional+='regional_west_pack','regional_west_post_road','regional_west_bearing'
    $regional+='regional_west_trade'
    $regional+='regional_west_volley'
    $regional+='regional_bend_aid'
    $regional+='regional_west_guide'
    $regional+='regional_west_bypass'
    $regional+='regional_west_battle','regional_west_rally'
    $regional+='regional_lake_trial','regional_lake_wings','regional_south_packet','regional_south_return','regional_south_wings','regional_spindle_down','regional_spindle_up','regional_spindle_rest','regional_water_guide'
    $regional+='regional_bay_bow'
    $regional+='regional_river_duel'
    $regional+='regional_bolt_passage'
    $regional+='regional_bolt_voyage'
    $regional+='regional_spindle_coach'
    $regional+='regional_canvas_take','regional_canvas_drop'
    $regional+='regional_rally','regional_rally_relay'
    $regional+='regional_delta_down','regional_delta_up'
    $regional+='regional_fen_skiff','regional_east_skiff','regional_shoal_bridge'
    $regional+='regional_fen_watch'
    $regional+='regional_fen_signal'
    $regional+='regional_cape_beacon','regional_cape_wings','regional_cape_bow','regional_cape_shoot','regional_cape_guard'
    $regional+='regional_cape_bolts'
    $regional+='regional_packet_call'
    $regional+='regional_belfry'
    $regional+='regional_abbey_bow'
    $regional+='regional_abbey_range'
    $regional+='regional_abbey_stalk'
    $regional+='regional_abbey_fleece'
    $regional+='regional_sand_wagon'
    $regional+='regional_sand_supply'
    $regional+='regional_span_out','regional_span_back','regional_canvas_span','regional_canvas_relay'
    $regional+='regional_warning','regional_tracks_report'
    if ($Then -and ($Then -in $regional -or $Route -in $regional)) {throw 'Use -NextWorld for independent regional journeys'}
    if ($Then -and ($Then -in $rye -or $Route -in $rye)) {throw 'Use -NextWorld for independent escort worlds'}
    $jobs=@($Route)
    if ($NextWorld) {
        if ($Then -or $Film) {throw 'Use -NextWorld without -Then or -Film'}
        $jobs+=$NextWorld.Split(',')
        $safe='streetfaces','greenway','greenrain','marketlife','lanternroad','foottraffic','port_workday','port_workday_outer','port_workday_loop'
        $safe+=$rye
        $safe+=$regional
        $safe+='roadface','roadface_short'
        $safe+=$tour
        $safe+='weather','seasample','streetseam','whitewalls','portbreeze','gull_coast','tideline','reef_slope'
        $safe+='pack_west','pack_turn','pack_talk','pier_watch','pier_watch_outer'
        $safe+='bridge_out','bridge_home','bridge_rain','bridge_sun','bridge_late'
        $safe+='guest','voyage_escort','voyage_recall','voyage_hooks','voyage_rails'
        $safe+='voyage','voyage_board','voyage_haul','voyage_passage','voyage_watch','voyage_drift','voyage_rain'
        if (@($jobs | Select-Object -Unique).Count -ne $jobs.Count) {throw 'Duplicate route'}
        foreach ($job in $jobs) {
            if ($job -cnotin $safe) {throw "Run $job by itself"}
            if (!(Test-Path -LiteralPath (Join-Path $PSScriptRoot "$job.tsv") -PathType Leaf)) {
                throw "No such survey $job"
            }
        }
    }
    $joined=$null
    if ($Film -and $Route -notin 'trek','wholetrek','lakepass') {throw 'Capture is restricted to the three travel tests'}
    $recording=if ($Film) {'true'} else {'false'}
    if ($Then -and ($Route -in 'trek','wholetrek','lakepass' -or $Then -in 'trek','wholetrek','lakepass')) {throw 'The spawn-to-water walk needs its own world'}
    if ($Then -and ($Then -in 'streetfaces','foottraffic','marketlife','lanternroad','greenway','greenrain','roadbudget','roadreturn','roadface','roadface_short' -or $Route -in 'streetfaces','foottraffic','marketlife','lanternroad','greenway','greenrain','roadbudget','roadreturn','roadface','roadface_short')) {
        throw "Road timetables are sampled from a fresh world. Run this route by itself."
    }
    if ($Then) {
        # Reuse one game and one world when pack, distance and seed match.
        # Some lists share a control view. Only identical poses may repeat.
        $poses=[ordered]@{}
        foreach ($list in @($views,(Join-Path $PSScriptRoot "$Then.tsv"))) {
            foreach ($line in [IO.File]::ReadLines($list)) {
                $pose=$line.Trim()
                if (!$pose -or $pose.StartsWith('#')) {continue}
                $label=($pose -split '\s+',2)[0]
                if ($poses.Contains($label) -and $poses[$label] -cne $pose) {
                    throw "Pose $label differs between $Route and $Then"
                }
                $poses[$label]=$pose
            }
        }
        $joined=[string[]]$poses.Values
    }
    Test-SurveyInput $project $views $NextWorld $joined
    if ($PreflightOnly) {return}
    $dest=".localbuild/atlas-qa-$Profile"
    $log=".localbuild/$Profile.log"
    if ((Test-Path -LiteralPath $dest) -or (Test-Path -LiteralPath $log)) {throw "Use a fresh profile name"}
    if ($Profile -match '^Worker(One|Two|Three)$') {throw 'Reserved compiler name'}
    $slot=$Profile
    if ($Compiler -ne 'Fresh') {
        $root=[IO.Directory]::CreateDirectory((Join-Path $project '.localbuild')).FullName
        $worker=Open-SurveyCompiler $root $Compiler
        $lease=$worker.Lease
        $slot=$worker.Key
    }
    New-Item -ItemType Directory -Path $dest | Out-Null
    # A busy test machine can miss the early splash's GLFW timeout.
    # The actual game still opens its graphics window and renders each shot.
    [void][IO.Directory]::CreateDirectory((Join-Path $dest 'config'))
    Set-Content -LiteralPath "$dest/config/fml.toml" -Encoding ascii -Value 'earlyWindowControl = false'
    if ($null -ne $joined) {
        $views=Join-Path $project "$dest/survey.tsv"
        [IO.File]::WriteAllLines($views,$joined,[Text.UTF8Encoding]::new($false))
    }
    Write-Output "Survey profile=$Profile compiler=$slot"
    $weave=if ($Plain) {'false'} else {'true'}
    $packs=if ($Plain) {'[]'} else {'["crownatlas:wayfarer"]'}
    @('version:3465','lang:zh_cn',"resourcePacks:$packs",'incompatibleResourcePacks:[]') |
        Set-Content -Encoding ascii -LiteralPath "$dest/options.txt"
    # Optional per-task measurements, including the local MCP config check.
    $measure=@()
    if ($Timings) {$measure+='--profile'}
    if ($DrainUploads) {$measure+='-Datlas.drainUploads=true'}
    $started=[datetime]::UtcNow
    # Let the child exit before evaluating stderr. Warnings go in the report.
    $ErrorActionPreference='Continue'
    & .\gradlew.bat @measure --project-cache-dir ".localbuild/qa-cache-$slot" --offline --max-workers=2 "-Dorg.gradle.daemon.idletimeout=180000" runClient -PsmokeWorld "-PsurveySlot=$slot" "-PsurveyId=$Profile" "-PexistingAssets=$Assets" "-Datlas.distance=$Distance" "-Datlas.weave=$weave" "-Datlas.film=$recording" "-Datlas.views=$views" "-Datlas.nextWorld=$NextWorld" -x downloadAssets *> $log
    $exit=$LASTEXITCODE
    $ErrorActionPreference='Stop'
    $lines=Get-Content -LiteralPath $log
    $failures=$lines -match '\[ATLAS\].*(pass=false|INVALID|SKIP row|GATE_BLOCKED|STOP_BLOCKED|BAD_SIGN|NO_ACCESS|ROYAL_GAP|ROYAL_FLOOR)'
    $end=$lines -match '\[ATLAS\] ATLAS_END errors=0 .*skipped=0'
    if($exit -ne 0 -or !$end -or $failures -or !($lines -match "\[ATLAS\] WEAVE available=true active=$weave ")){
        $failures|Select-Object -First 12
        $lines|Select-Object -Last 10
        throw "Check $log"
    }
    if (!$NextWorld -and $Route -in $rye) {Assert-SurveyRye $Route $lines $dest $false}
    if (!$NextWorld -and $Route -in $regional) {Assert-SurveyRegional $Route $lines $dest $false}
    if ($NextWorld) {
        $starts=@($lines -match '^\[ATLAS\] SERIES_BEGIN ')
        $closed=@($lines -match '^\[ATLAS\] SERIES_CLOSED ')
        $ends=@($lines -match '^\[ATLAS\] ATLAS_END ')
        if ($starts.Count -ne $jobs.Count -or $ends.Count -ne $jobs.Count -or
            $closed.Count -ne $jobs.Count-1 -or
            @($lines -match "^\[ATLAS\] WEAVE available=true active=$weave ").Count -ne $jobs.Count -or
            @($lines -match "^\[ATLAS\] SERIES_END worlds=$($jobs.Count)$").Count -ne 1) {
            throw "Incomplete world series in $log"
        }
        $used=@{}
        $previous=-1
        for ($i=0; $i -lt $jobs.Count; $i++) {
            $label=$jobs[$i]
            if ($starts[$i] -cnotmatch "^\[ATLAS\] SERIES_BEGIN route=$label world=(AtlasQA-[a-f0-9-]{36})$") {
                throw "Unexpected world order for $label in $log"
            }
            $world=$Matches[1]
            if ($used.ContainsKey($world) -or $ends[$i] -cnotmatch "^\[ATLAS\] ATLAS_END errors=0 world=$world .* skipped=0$" -or
                ($i -lt $closed.Count -and $closed[$i] -cne "[ATLAS] SERIES_CLOSED world=$world")) {
                throw "Missing, reused or unsuccessful world for $label in $log"
            }
            $used[$world]=$true
            $a=[array]::IndexOf($lines,$starts[$i])
            $b=[array]::IndexOf($lines,$ends[$i])
            if ($a -le $previous -or $b -le $a) {throw "Out of order world $world"}
            $previous=if ($i -lt $closed.Count) {[array]::IndexOf($lines,$closed[$i])} else {$b}
            $section=$lines[$a..$b]
            if ($previous -lt $b -or @($section -cmatch "^\[ATLAS\] WEAVE available=true active=$weave ").Count -ne 1) {
                throw "Incomplete world $world"
            }
            # Require the relevant controller to have finished inside this
            # world's own log section. No result can satisfy the next job.
            if ($label -in $rye) {Assert-SurveyRye $label $section $dest $true}
            if ($label -in $regional) {Assert-SurveyRegional $label $section $dest $true}
            if ($label -in $tour) {Assert-SurveyTour $label $section $dest}
            if ($label.StartsWith('voyage') -or $label -eq 'guest') {Assert-SurveyVoyage $label $section $dest}
            if ($label -in 'bridge_out','bridge_home','bridge_rain','bridge_sun','bridge_late') {
                $east=if ($label -eq 'bridge_home') {'false'} else {'true'}
                if (@($section -cmatch "^\[ATLAS\] BRIDGE_BEGIN east=$east clockOnly=true ").Count -ne 1 -or
                    @($section -cmatch '^\[ATLAS\] BRIDGE_OK ').Count -ne 1) {
                    throw "Incomplete bridge crossing for $label in $log"
                }
            }
            if ($label -in 'bridge_rain','bridge_sun','bridge_late') {
                $pose=@{bridge_sun='sky_salute_east';bridge_rain='rain_salute_east';bridge_late='sky_salute_dark_east'}[$label]
                $expected=if ($label -eq 'bridge_late') {'raised=0 answered=0 lamp=true'} else {'raised=1 answered=1 lamp=false'}
                if (@($section -ceq "[ATLAS] SALUTE_OK $pose $expected").Count -ne 1 -or
                    @($section -cmatch "^\[ATLAS\] SALUTE_POSE $pose ").Count -ne 1) {
                    throw "Incomplete exchange for $label in $log"
                }
            }
            if (($label -eq 'pier_watch' -and @($section -cmatch '^\[ATLAS\] PIER_PASS ').Count -ne 7) -or
                ($label -eq 'pier_watch_outer' -and @($section -cmatch '^\[ATLAS\] PIER_PASS ').Count -ne 6) -or
                ($label -eq 'pack_west' -and @($section -cmatch '^\[ATLAS\] PACK_END row=').Count -ne 3) -or
                ($label -in 'pack_turn','pack_talk' -and @($section -cmatch '^\[ATLAS\] PACK_TURN_END ').Count -ne 1) -or
                ($label -eq 'pack_talk' -and @($section -cmatch '^\[ATLAS\] PACK_TALK_END .* resumed=true$').Count -ne 1) -or
                ($label -eq 'gull_coast' -and @($section -cmatch '^\[ATLAS\] COAST_GULL .* pass=true$').Count -ne 8)) {
                throw "Incomplete controller for $label in $log"
            }
        }
    }
    if ($Route -ceq 'regional_duel' -and 'regional_duel_evade' -cin $jobs -and 'regional_duel_shield' -cin $jobs) {
        Write-SurveyIronComparison $lines
    }
    if ('regional_duel_again' -cin $jobs -and 'regional_duel_wait' -cin $jobs) {
        $kit=@($lines -cmatch '^\[ATLAS\] DUEL_ATTRIBUTES style=(AGAIN|WAIT) ' |
            ForEach-Object {$_ -creplace '^.+ order=','order='} | Select-Object -Unique)
        $seeds=@($lines -cmatch '^\[ATLAS\] DUEL_FIXTURE style=(AGAIN|WAIT) ' |
            ForEach-Object {($_ -split ' seed=')[1].Split(' ')[0]} | Select-Object -Unique)
        if ($kit.Count -ne 1 -or $seeds.Count -ne 1) {throw 'Inconsistent repeat-guard baselines'}
        $lines -cmatch '^\[ATLAS\] DUEL_(REARM|IMPACT|RELEASE|RESULT) style=(AGAIN|WAIT) ' | ForEach-Object {Write-Output $_}
    }
    if ($Route -eq 'reef_perf') {
        # Fingerprint the actual compiled classes while this slot is still
        # locked. Exclude the development harness. Never touch the save.
        $classes=".localbuild/qa-bin-$slot/classes/java/main/cn/crownatlas"
        $manifest=Get-ChildItem -LiteralPath $classes -File -Filter '*.class' |
            Where-Object {$_.Name -notlike 'AtlasSmoke*'} | Sort-Object Name |
            ForEach-Object {$_.Name+' '+(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash}
        if (!$manifest) {throw 'No compiled reef classes'}
        $bytes=[Text.Encoding]::UTF8.GetBytes($manifest -join [char]10)
        $out=[IO.File]::Open((Join-Path $project "$dest/reef-classes.txt"),'CreateNew','Write','None')
        try {$out.Write($bytes,0,$bytes.Length)} finally {$out.Dispose()}
        & (Join-Path $PSScriptRoot 'verification/CompareReefPerf.ps1') -Baseline $log
    }
    $end
    Write-Output "Report $log"
    if ($Timings) {
        $reports=Join-Path $project ".localbuild/qa-bin-$slot/reports/profile"
        $report=Get-ChildItem -LiteralPath $reports -Filter 'profile-*.html' -File -ErrorAction SilentlyContinue |
            Where-Object {$_.LastWriteTimeUtc -ge $started} | Sort-Object LastWriteTimeUtc -Descending | Select-Object -First 1
        if ($report) {Write-Output "Gradle timings $($report.FullName)"}
        else {Write-Warning "See $log for the Gradle profiling report path"}
    }
} finally {
    if ($null -ne $lease) {$lease.Dispose()}
    Pop-Location
}
