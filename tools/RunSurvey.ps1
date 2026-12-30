param(
    [Parameter(Mandatory=$true)][ValidatePattern('^[A-Za-z0-9]{1,32}$')][string]$Profile,
    [Parameter(Mandatory=$true)][ValidatePattern('^[a-z0-9_]+$')][string]$Route,
    [ValidateRange(5,20)][int]$Distance=12,
    [ValidateSet('Auto','One','Two','Three','Fresh')][string]$Compiler='Auto',
    [switch]$Plain,
    [switch]$Film,
    [string]$Assets='../../.minecraft/assets',
    [ValidatePattern('^[a-z0-9_]+$')][string]$Then,
    [ValidatePattern('^[a-z0-9_]+(,[a-z0-9_]+){0,2}$')][string]$NextWorld,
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
Push-Location -LiteralPath $project
try {
    $views=Join-Path $PSScriptRoot "$Route.tsv"
    if (!(Test-Path -LiteralPath $views -PathType Leaf)) {throw "No such survey $Route"}
    if (!(Test-Path -LiteralPath $Assets -PathType Container)) {throw "No local asset library at $Assets"}
    if ($Then -eq 'reef_perf' -or ($Route -eq 'reef_perf' -and
        ($Distance -ne 6 -or $Film -or $Then -or $NextWorld -or $PSBoundParameters['DrainUploads']))) {
        throw 'Run reef_perf alone with -Distance 6 and the default renderer'
    }
    # Unlike -Then, each route starts its own server with a fresh save.
    # All rows stay in order. The roadface_short world sets its own 5/5 view and simulation distances.
    $jobs=@($Route)
    if ($NextWorld) {
        if ($Then -or $Film) {throw 'Use -NextWorld without -Then or -Film'}
        $jobs+=$NextWorld.Split(',')
        $safe='streetfaces','greenway','greenrain','marketlife','lanternroad','foottraffic','port_workday','port_workday_outer','port_workday_loop'
        $safe+='roadface','roadface_short'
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
        $views=Join-Path $project "$dest/survey.tsv"
        [IO.File]::WriteAllLines($views,[string[]]$poses.Values,[Text.UTF8Encoding]::new($false))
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
