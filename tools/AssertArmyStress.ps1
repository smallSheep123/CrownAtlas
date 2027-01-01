param([string]$Name,[string[]]$Section,[string[]]$Order,[string]$Folder)
$ErrorActionPreference='Stop'
if($Name -cnotin 'regional_stress_48','regional_stress_96'){throw 'Unknown stress run'}
$side=if($Name -ceq 'regional_stress_48'){48}else{96}
$size=2*$side
$intro=@($Section -cmatch "^\[ATLAS\] STRESS_PREP roster=$size perSide=$side localQA=true synthetic=true truceSkip=2900 daylight=\d+ opens=(\d+) war=640$")
if($intro.Count -ne 1 -or $intro[0] -cnotmatch ' opens=(\d+) war=640$'){throw 'Missing isolated stress fixture'}
$zero=[long]$Matches[1]
if(($Order -join ',') -cne "${Name}_quiet,${Name}_line,${Name}_fight" -or
   @($Section -cmatch '^\[ATLAS\] STRESS_CAMERA width=\d+ height=\d+ cap=120 vsync=false distance=\d+ simulation=\d+ fov=\d+ gpu=.+$').Count -ne 1 -or
   @($Section -cmatch '^\[ATLAS\] STRESS_WINDOW ').Count -ne 4 -or
   @($Section -ceq "[ATLAS] REGIONAL_STRESS_OK roster=$size battle=QA-only damage=hp-loss draw=unique-post probes=enabled csv=2 windows=4").Count -ne 1){
    throw 'Missing camera, shots or completion of real stress observations'
}
$files=@{}
foreach($kind in 'ticks','frames'){
    $file=Get-Item -LiteralPath (Join-Path $Folder "${Name}_$kind.csv")
    if($file.Attributes -band [IO.FileAttributes]::ReparsePoint -or $file.Length -gt 16MB){throw "Invalid $kind trace"}
    $files[$kind]=@(Import-Csv -LiteralPath $file.FullName)
}
$times=[ordered]@{quiet=@(-600,400);march=@(20,70);ranks=@(260,285);fight=@(645,400)}
$i=0;$j=0
foreach($part in $times.Keys){
    $start,$duration=$times[$part]
    $rows=@($Section -cmatch "^\[ATLAS\] STRESS_WINDOW roster=$size part=$part ")
    if($rows.Count -ne 1){throw "Missing $part stress summary"}
    $m=@{}
    foreach($item in $rows[0].Split(' ')){
        if($item -cmatch '^([a-zA-Z0-9]+)=(\d+(?:\.\d+)?)$'){$m[$Matches[1]]=[double]$Matches[2]}
    }
    if($m.n -ne $duration -or $m.frames -lt 2 -or $m.fps -le 0 -or $m.low1 -le 0 -or $m.frame99 -le 0 -or
       $m.avg -le 0 -or $m.p95 -le 0 -or $m.p99 -lt $m.p95 -or $m.worst -lt $m.p99 -or $m.over50 -gt $duration){
        throw "Missing or invalid timing metrics $part"
    }
    $ns=0L;$peak=0;$priorHp=0.0;$slow=0
    for($k=0;$k -lt $duration;$k++){
        $r=$files.ticks[$i++]
        $living=[int]$r.wheat+[int]$r.copper
        if($r.section -cne $part -or [int]$r.age -ne $start+$k -or [long]$r.gameTime -ne $zero+$start+$k -or
           [long]$r.ns -le 0 -or [long]$r.probeNs -le 0 -or [int]$r.usedMiB -le 0 -or [int]$r.chunks -le 0 -or
           [int]$r.entities -lt $living -or [int]$r.wheat -gt $side -or [int]$r.copper -gt $side -or
           [double]$r.hpLostTotal -lt $priorHp -or [double]$r.hpLostTotal -gt 20*$size -or
           ($part -ceq 'quiet' -and ($living -ne 0 -or [long]$r.ordersNs -ne 0)) -or
           ($part -cne 'quiet' -and [long]$r.ordersNs -le 0) -or
           ($part -cne 'fight' -and ([int]$r.arrowsTotal -ne 0 -or [int]$r.woundedTotal -ne 0)) -or
           ($part -cin 'march','ranks' -and $living -ne $size) -or
           ($part -ceq 'ranks' -and ([int]$r.advanced -ne $size -or [int]$r.posted -lt $size*.95))){
            throw "Bad stress tick $part #$k"
        }
        if(!$k){$first=$r}
        $priorHp=[double]$r.hpLostTotal
        if([long]$r.ns -gt 50000000){$slow++}
        $ns+=[long]$r.ns
    }
    if([Math]::Abs($ns/1e6/$duration-$m.avg) -gt .00051 -or $slow -ne $m.over50 -or
       $m.wheat -ne [int]$r.wheat -or $m.copper -ne [int]$r.copper -or
       [Math]::Abs($priorHp-$m.hpLost) -gt .00051 -or
       ($part -ceq 'march' -and $m.movingMax -lt $side) -or
       ($part -ceq 'fight' -and ($priorHp -le [double]$first.hpLostTotal -or
        [int]$r.arrowsTotal -le [int]$first.arrowsTotal -or [int]$r.hitsTotal -le [int]$first.hitsTotal -or [int]$r.woundedTotal -lt 2))){
        throw "Mismatched tick summary or missing real combat $part"
    }
    $ns=0L;$last=$start
    for($k=0;$k -lt $m.frames;$k++){
        $r=$files.frames[$j++]
        if($r.section -cne $part -or [int]$r.index -ne $k -or [long]$r.ns -le 0 -or
           [int]$r.latestAge -lt $last -or [int]$r.latestAge -ge $start+$duration -or
           [int]$r.dying -lt 0 -or [int]$r.rendered -lt [int]$r.dying -or [int]$r.rendered -gt $size){
            throw "Bad render frame $part #$k"
        }
        $peak=[Math]::Max($peak,[int]$r.rendered)
        $last=[int]$r.latestAge
        $ns+=[long]$r.ns
    }
    if([Math]::Abs(1e9*$m.frames/$ns-$m.fps) -gt .0051 -or $m.drawMax -ne $peak -or
       ($part -ceq 'quiet' -and $peak -ne 0) -or ($part -cne 'quiet' -and $peak -lt $size/3)){
        throw "Mismatched frame summary or insufficient real renders $part"
    }
}
if($i -ne $files.ticks.Count -or $j -ne $files.frames.Count){throw 'Trailing stress samples'}
