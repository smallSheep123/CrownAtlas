# Read only. Supply one or two RunSurvey .log files, oldest run first.
# Frames are consecutive render-end spacings. A capped hidden window is
# useful for hitch comparisons, not a measurement of uncapped throughput.
[CmdletBinding()]
param([Parameter(Mandatory=$true)][string]$Baseline,[string]$Candidate)
$ErrorActionPreference='Stop'
function Read-ReefSample([string]$path) {
    $log=Get-Item -LiteralPath $path
    if ($log.Name -cnotmatch '^[A-Za-z0-9]{1,32}\.log$') {throw "Bad profile $path"}
    $name='atlas-qa-'+$log.BaseName
    $root=Join-Path $log.DirectoryName $name
    $lines=Get-Content -LiteralPath $log.FullName
    $file=Join-Path $root 'reef-frames.json'
    $raw=[IO.File]::ReadAllText($file)|ConvertFrom-Json
    $identity=(Get-FileHash -LiteralPath "$root/reef-classes.txt" -Algorithm SHA256).Hash
    $hash=(Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash
    $image=Get-Item -LiteralPath "$root/screenshots/atlas-sky_reef_flank.png"
    if ($image.Length -le 100 -or $raw.schema -ne 1 -or $raw.profile -cne $name -or
        $raw.world -cnotmatch '^AtlasQA-[a-f0-9-]{36}$' -or $raw.view -cne 'sky_reef_flank' -or
        $raw.stable -lt 12 -or $raw.idle -lt 5 -or $raw.warmNs -lt 5000000000 -or
        $raw.minSections -le 0 -or $raw.maxSections -lt $raw.minSections -or
        $raw.worldTicks -le 0 -or $raw.serverTicks -le 0 -or
        $raw.settings.width -le 0 -or $raw.settings.height -le 0 -or
        $raw.settings.distance -ne 6 -or $raw.settings.simulation -ne 6 -or !$raw.settings.gpu -or !$raw.settings.cpu) {
        throw "Unverified reef metadata $path"
    }
    $world=$raw.world
    $warm=@($lines -cmatch "^\[ATLAS\] REEF_WARM world=$world ")
    $result=@($lines -cmatch "^\[ATLAS\] REEF_RESULT world=$world n=$($raw.n) elapsedNs=$($raw.durationNs) worldTicks=$($raw.worldTicks) serverTicks=$($raw.serverTicks) ")
    $photo=@($lines -cmatch '^\[ATLAS\] SHOT view=sky_reef_flank end=false ')
    if ($warm.Count -ne 1 -or $photo.Count -ne 1 -or $result.Count -ne 1 -or
        !$result[0].EndsWith('sha256='+$hash.ToLowerInvariant()) -or
        @($lines -cmatch "^\[ATLAS\] BEGIN world=$world seed=$($raw.seed) .* distance=6 simulation=6 .* table=1 probe=true ").Count -ne 1 -or
        @($lines -cmatch '^\[ATLAS\] READY view=sky_reef_flank .* time=3400 F1=true radius=6 .*chunks=113/113 ').Count -ne 1 -or
        @($lines -cmatch "^\[ATLAS\] ATLAS_END errors=0 world=$world views=2 walks=1 shots=3 ticks=\d+ skipped=0$").Count -ne 1 -or
        @($lines -cmatch '^BUILD SUCCESSFUL ').Count -ne 1 -or
        ($lines -match 'BUILD FAILED|\[ATLAS\].*(pass=false|INVALID|SKIP row|SERIES_BEGIN|ATLAS_END errors=[1-9])')) {
        throw "Missing or inconsistent reef evidence $path"
    }
    $first=[array]::IndexOf($lines,$warm[0])
    $last=[array]::IndexOf($lines,$result[0])
    if ($first -ge $last -or $last -ge [array]::IndexOf($lines,$photo[0]) -or
        ($lines[$first..$last] -cmatch '^\[ATLAS\] (SHOT|MARK|READY|ATLAS_END) ')) {throw "Interrupted run $path"}
    $n=[int]$raw.n
    if ($n -lt 2 -or $raw.framesNs.Count -ne $n) {throw "Wrong sample count $path"}
    [long[]]$ns=$raw.framesNs
    [long]$total=0
    foreach ($dt in $ns) {
        if ($dt -le 0) {throw "Nonpositive frame $path"}
        $total+=$dt
    }
    if ($total -ne $raw.durationNs -or $total -lt 60000000000 -or $total-$ns[-1] -ge 60000000000 -or
        $raw.startMs -le $raw.jvmStartMs -or [Math]::Abs(($raw.endMs-$raw.startMs)-$total/1e6) -gt 250) {
        throw "Wrong reef interval $path"
    }
    [array]::Sort($ns)
    $tail=[int][Math]::Ceiling($n/100.0)
    [long]$slow=0
    for ($i=$n-$tail;$i -lt $n;$i++) {$slow+=$ns[$i]}
    $metric=[ordered]@{meanMs=$total/1e6/$n; maxMs=$ns[-1]/1e6; averageFps=1e9*$n/$total; slowOnePctFps=1e9*$tail/$slow}
    foreach ($pct in 50,95,99) {$metric["p$($pct)Ms"]=$ns[[int][Math]::Ceiling($pct*$n/100.0)-1]/1e6}
    foreach ($key in $metric.Keys) {
        if ($null -eq $raw.$key -or [Math]::Abs([double]$raw.$key-$metric[$key]) -gt 0.000001) {
            throw "Metric mismatch $key in $path"
        }
    }
    $display=[ordered]@{profile=$name;classes=$identity;frames=$n;seconds=$total/1e9;worldTicks=$raw.worldTicks;
        worldSeconds=$raw.worldTicks/20.0;serverTicks=$raw.serverTicks;gpu=$raw.settings.gpu;cpu=$raw.settings.cpu;
        hidden=$raw.settings.hidden;vsync=$raw.settings.vsync;cap=$raw.settings.cap;
        pixels="$($raw.settings.width)x$($raw.settings.height)"}
    foreach ($key in $metric.Keys) {$display[$key]=[Math]::Round($metric[$key],5)}
    return [pscustomobject]@{Raw=$raw;Display=[pscustomobject]$display;Metric=$metric;
        Finished=[DateTimeOffset]::new($log.LastWriteTimeUtc).ToUnixTimeMilliseconds()}
}
$a=Read-ReefSample $Baseline
if (!$Candidate) {$a.Display;return}
$b=Read-ReefSample $Candidate
if ($a.Raw.world -eq $b.Raw.world -or $a.Raw.seed -ne $b.Raw.seed -or
    $a.Raw.endMs -ge $b.Raw.jvmStartMs -or $a.Finished -ge $b.Raw.jvmStartMs -or
    ($a.Raw.settings|ConvertTo-Json -Compress) -cne ($b.Raw.settings|ConvertTo-Json -Compress)) {
    throw 'Runs overlap, are out of order, or differ in hardware, presentation or settings.'
}
$a.Display
$b.Display
foreach ($key in $a.Metric.Keys) {
    $change=100*($b.Metric[$key]/$a.Metric[$key]-1)
    Write-Host ("{0} change {1:+0.00;-0.00;0.00}%" -f $key,$change)
}
