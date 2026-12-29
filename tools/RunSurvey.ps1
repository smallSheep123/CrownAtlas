param(
    [Parameter(Mandatory=$true)][ValidatePattern('^[A-Za-z0-9]{1,32}$')][string]$Profile,
    [Parameter(Mandatory=$true)][ValidatePattern('^[a-z0-9_]+$')][string]$Route,
    [ValidateRange(5,20)][int]$Distance=12,
    [ValidateSet('One','Two','Three','Fresh')][string]$Compiler='Fresh',
    [switch]$Plain,
    [switch]$Film,
    [string]$Assets='../../.minecraft/assets',
    [ValidatePattern('^[a-z0-9_]+$')][string]$Then,
    [ValidatePattern('^[a-z0-9_]+(,[a-z0-9_]+){0,2}$')][string]$NextWorld
)
# Independent ForgeGradle output is important when two clients are open.
$ErrorActionPreference='Stop'
$project=Split-Path -Parent $PSScriptRoot
$lease=$null
Push-Location -LiteralPath $project
try {
    $views=Join-Path $PSScriptRoot "$Route.tsv"
    if (!(Test-Path -LiteralPath $views -PathType Leaf)) {throw "No such survey $Route"}
    if (!(Test-Path -LiteralPath $Assets -PathType Container)) {throw "No local asset library at $Assets"}
    # Unlike -Then, each route starts its own server with a fresh save.
    # All rows stay in order. The roadface_short world sets its own 5/5 view and simulation distances.
    $jobs=@($Route)
    if ($NextWorld) {
        if ($Then -or $Film) {throw 'Use -NextWorld without -Then or -Film'}
        $jobs+=$NextWorld.Split(',')
        $safe='streetfaces','greenway','greenrain','marketlife','lanternroad','foottraffic','port_workday','port_workday_outer','port_workday_loop'
        $safe+='roadface','roadface_short'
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
    # Keep the save, options, screenshots and report unique. A named compiler
    # reuses only outputs + Gradle state. Never rebuild classes under a live JVM.
    $slot=$Profile
    if ($Profile -match '^Worker(One|Two|Three)$') {throw 'Reserved compiler name'}
    if ($Compiler -ne 'Fresh') {
        $slot="Worker$Compiler"
        $lease=[IO.File]::Open((Join-Path $project ".localbuild/$slot.lock"),
            [IO.FileMode]::OpenOrCreate, [IO.FileAccess]::ReadWrite, [IO.FileShare]::None)
    }
    $weave=if ($Plain) {'false'} else {'true'}
    $packs=if ($Plain) {'[]'} else {'["crownatlas:wayfarer"]'}
    @('version:3465','lang:zh_cn',"resourcePacks:$packs",'incompatibleResourcePacks:[]') |
        Set-Content -Encoding ascii -LiteralPath "$dest/options.txt"
    # Let the child exit before evaluating stderr. Warnings go in the report.
    $ErrorActionPreference='Continue'
    & .\gradlew.bat --project-cache-dir ".localbuild/qa-cache-$slot" --offline --max-workers=2 "-Dorg.gradle.daemon.idletimeout=180000" runClient -PsmokeWorld "-PsurveySlot=$slot" "-PsurveyId=$Profile" "-PexistingAssets=$Assets" "-Datlas.distance=$Distance" "-Datlas.weave=$weave" "-Datlas.film=$recording" "-Datlas.views=$views" "-Datlas.nextWorld=$NextWorld" -x downloadAssets *> $log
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
        }
    }
    $end
    Write-Output "Report $log"
} finally {
    if ($null -ne $lease) {$lease.Dispose()}
    Pop-Location
}
