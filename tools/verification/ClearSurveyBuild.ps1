# Default is an inventory. Deletion requires -Apply, and disposable worlds
# additionally require -IncludeWorlds. Never remove logs, photos or worker caches.
[CmdletBinding()]
param(
    [switch] $Apply,
    [switch] $IncludeWorlds,
    [ValidateNotNullOrEmpty()]
    [ValidatePattern('^([a-zA-Z0-9]{1,32}|forge-proof-[0-9]{1,3})$')]
    [string[]] $Profile
)
$ErrorActionPreference = 'Stop'
$project = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).ProviderPath
$cache = Join-Path $project '.localbuild'
if (!(Test-Path -LiteralPath $cache -PathType Container)) { return }
$root = [IO.DirectoryInfo]::new($cache)
$prefix = $root.FullName + [IO.Path]::DirectorySeparatorChar
$uuid = '[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}'
$reparse = [IO.FileAttributes]::ReparsePoint

# Check the path components too. A plain directory reached through a
# junction is not a disposable directory inside this project.
function Test-AtlasPath([IO.FileSystemInfo]$entry) {
    if (!$entry.FullName.StartsWith($prefix,[StringComparison]::OrdinalIgnoreCase)) { return $false }
    while ($null -ne $entry) {
        $entry.Refresh()
        if (!$entry.Exists -or ($entry.Attributes -band $reparse)) { return $false }
        if ($entry -is [IO.FileInfo]) {$entry=$entry.Directory} else {$entry=$entry.Parent}
    }
    return $true
}
function Test-AtlasTree([IO.DirectoryInfo]$target,[datetime]$cutoff=[datetime]::MaxValue) {
    if (!(Test-AtlasPath $target)) {return $false}
    $rel=$target.FullName.Substring($prefix.Length).Replace('\','/')
    if ($rel -notmatch "^(qa-(bin|cache)-[A-Za-z0-9]{1,32}|atlas-qa-[A-Za-z0-9]{1,32}/saves/AtlasQA-$uuid|forge-proof-[0-9]{1,3}/saves/JarQA-$uuid)$") {return $false}
    if ($rel -like 'qa-*') {
        $ok=if ($rel -like 'qa-bin-*') {
            '^(classes|classpath|createSrgToMcp|downloadMCMeta|downloadMcpConfig|extractSrg|generated|resources|tmp)$'
        } else { '^(8\.8|buildOutputCleanup|vcs-1)$' }
        foreach ($child in $target.EnumerateFileSystemInfos()) {
            if ($child.Name -notmatch $ok) {return $false}
        }
    }
    $pending=[Collections.Generic.Stack[IO.DirectoryInfo]]::new()
    $pending.Push($target)
    while ($pending.Count) {
        foreach ($child in $pending.Pop().EnumerateFileSystemInfos()) {
            if (($child.Attributes -band $reparse) -or
                ($child -is [IO.FileInfo] -and ($child.IsReadOnly -or $child.LastWriteTimeUtc -gt $cutoff)) -or
                !$child.FullName.StartsWith($prefix,[StringComparison]::OrdinalIgnoreCase)) {return $false}
            if ($child -is [IO.DirectoryInfo]) {$pending.Push($child)}
        }
    }
    return $true
}

# Do not yield any world until the entire ordered run has succeeded. A
# rejoin can save mid-test, so only a save *after* ATLAS_END counts.
function Get-AtlasCompleted([string]$report,[string]$game) {
    if (!$report -or $report -match 'BUILD FAILED|\[ATLAS\].*(pass=false|INVALID|SKIP row|GATE_BLOCKED|STOP_BLOCKED|BAD_SIGN|NO_ACCESS|ROYAL_GAP|ROYAL_FLOOR)') {return}
    $series=$report -cmatch '(?m)^\[ATLAS\] SERIES_'
    $state=if ($series) {'route'} else {'pack'}
    $routes=@{}
    $worlds=@()
    $world=''
    $pack=''
    foreach ($line in ($report -split '\r?\n')) {
        if ($line -cmatch '^\[ATLAS\] SERIES_BEGIN ') {
            if ($state -ne 'route' -or $line -cnotmatch "^\[ATLAS\] SERIES_BEGIN route=([a-z0-9_]+) world=(AtlasQA-$uuid)$") {return}
            $name=$Matches[1];$world=$Matches[2]
            if ($routes.ContainsKey($name) -or $world -in $worlds -or $worlds.Count -ge 4) {return}
            $routes[$name]=$true
            $state='pack'
        } elseif ($line -cmatch '^\[ATLAS\] WEAVE ') {
            if ($state -ne 'pack' -or $line -cnotmatch '^\[ATLAS\] WEAVE available=true active=(true|false) ') {return}
            if ($pack -and $pack -ne $Matches[1]) {return}
            $pack=$Matches[1]
            $state='begin'
        } elseif ($line -cmatch '^\[ATLAS\] BEGIN ') {
            if ($state -ne 'begin' -or $line -cnotmatch "^\[ATLAS\] BEGIN world=(AtlasQA-$uuid) .* table=(\d+) probe=(true|false) game=(.+)$") {return}
            if ($Matches[4] -ne $game -or ($series -and $world -cne $Matches[1])) {return}
            $expected=[long]$Matches[2]+[int]($Matches[3] -eq 'true')
            $world=$Matches[1]
            $state='run'
        } elseif ($line -cmatch '^\[ATLAS\] ATLAS_END ') {
            if ($state -ne 'run' -or $line -cnotmatch "^\[ATLAS\] ATLAS_END errors=0 world=$world views=([1-9]\d*) walks=\d+ shots=\d+ ticks=[1-9]\d* skipped=0$") {return}
            if ($series -and [long]$Matches[1] -ne $expected) {return}
            $worlds+=$world
            $state='end'
        } elseif ($line -cmatch '^\[ATLAS\] SERIES_END ') {
            if ($state -ne 'end' -or $worlds.Count -lt 2 -or $line -cne "[ATLAS] SERIES_END worlds=$($worlds.Count)") {return}
            $state='last'
        } elseif ($line -cmatch "Saving chunks for level 'ServerLevel\[([^\]]+)\]'/") {
            if ($world -cne $Matches[1]) {return}
            if ($state -in 'end','last') {$state=if ($series -and $state -eq 'end') {'saving'} else {'finalSave'}}
        } elseif ($line -cmatch 'All dimensions are saved$') {
            if ($state -eq 'saving') {$state='closed'}
            elseif ($state -eq 'finalSave') {$state='complete'}
        } elseif ($line -cmatch '^\[ATLAS\] SERIES_CLOSED ') {
            if ($state -ne 'closed' -or $line -cne "[ATLAS] SERIES_CLOSED world=$world") {return}
            $state='route'
        } elseif ($line -cmatch '^\[ATLAS\] (SERIES_|ATLAS_END|BEGIN\b|WEAVE\b)') {
            return
        } elseif ($line -cmatch '^BUILD SUCCESSFUL\b') {
            if ($state -ne 'complete') {return}
            $state='built'
        }
    }
    if ($state -eq 'built') {return $worlds}
}
function Get-AtlasProof([string]$report) {
    if (!$report -or $report -match 'ATLAS_PROOF FAILED' -or $report -cnotmatch '(?m)^ATLAS_PROOF PASS ') {return}
    $names=@([regex]::Matches($report,"Saving chunks for level 'ServerLevel\[(JarQA-$uuid)\]'/") |
        ForEach-Object {$_.Groups[1].Value} | Select-Object -Unique)
    if ($names.Count -eq 1 -and $report.LastIndexOf('All dimensions are saved') -gt $report.LastIndexOf($names[0])) {return $names}
}

function Invoke-AtlasInventory([IO.DirectoryInfo]$dir) {
    if (!(Test-AtlasPath $dir)) {return}
    $survey=$dir.Name -cmatch '^atlas-qa-([a-zA-Z0-9]{1,32})$'
    if ($survey) {
        $id=$Matches[1]
        if ($id -match '^Worker(One|Two|Three)$' -or ($Profile -and $id -notin $Profile)) {return}
        $log=[IO.FileInfo]::new((Join-Path $cache "$id.log"))
    } elseif ($IncludeWorlds -and $dir.Name -cmatch '^forge-proof-[0-9]{1,3}$') {
        if ($Profile -and $dir.Name -notin $Profile) {return}
        $mark=[IO.FileInfo]::new((Join-Path $dir.FullName 'proof-only.txt'))
        if (!(Test-AtlasPath $mark) -or [IO.File]::ReadAllText($mark.FullName).Trim() -cne 'isolated world for the published jar') {return}
        $log=[IO.FileInfo]::new((Join-Path $dir.FullName 'production.log'))
    } else {return}
    if (!(Test-AtlasPath $log)) {return}
    $leases=[Collections.Generic.List[IO.FileStream]]::new()
    $jobs=[Collections.Generic.List[IO.DirectoryInfo]]::new()
    $removing=$false
    try {
        # Exclude logs still being written and keep the log stable while checking its saves.
        $source=[IO.File]::Open($log.FullName,'Open','Read','Read')
        $leases.Add($source)
        $reader=[IO.StreamReader]::new($source,[Text.Encoding]::UTF8,$true,4096,$true)
        try {$report=$reader.ReadToEnd()} finally {$reader.Dispose()}
        if ($survey) {$worlds=@(Get-AtlasCompleted $report $dir.FullName)} else {$worlds=@(Get-AtlasProof $report)}
        if (!$worlds.Count) {return}
        if ($survey) {
            foreach ($out in "qa-bin-$id","qa-cache-$id") {
                $bin=[IO.DirectoryInfo]::new((Join-Path $cache $out))
                if (Test-AtlasTree $bin $log.LastWriteTimeUtc) {$jobs.Add($bin)}
            }
        }
        if ($IncludeWorlds) {
            $saves=[IO.DirectoryInfo]::new((Join-Path $dir.FullName 'saves'))
            if (!(Test-AtlasPath $saves)) {return}
            foreach ($name in $worlds) {
                # A previous cleanup may have removed only the first world.
                $level=@($saves.EnumerateFileSystemInfos($name))
                if (!$level.Count) {continue}
                if ($level.Count -ne 1 -or $level[0] -isnot [IO.DirectoryInfo] -or
                    $level[0].Name -cne $name -or !(Test-AtlasTree $level[0] $log.LastWriteTimeUtc)) {return}
                foreach ($leaf in 'level.dat','session.lock') {
                    $file=[IO.FileInfo]::new((Join-Path $level[0].FullName $leaf))
                    if (!(Test-AtlasPath $file) -or !$file.Length -or $file.LastWriteTimeUtc -gt $log.LastWriteTimeUtc) {return}
                }
                # No player or other writer may open session.lock between
                # inventory and removal. Share deletion only with the OS.
                $lock=Join-Path $level[0].FullName 'session.lock'
                $lease=[IO.File]::Open($lock,'Open','ReadWrite','Delete')
                $leases.Add($lease)
                $lease.Lock(0,1)
                $jobs.Add($level[0])
            }
        }
        $removing=$Apply.IsPresent
        foreach ($target in $jobs) {
            if ($Apply) {
                if (!(Test-AtlasTree $target $log.LastWriteTimeUtc)) {throw 'Unsafe test output changed after inventory'}
                [IO.Directory]::Delete($target.FullName,$true)
            }
            Write-Output $target.FullName
        }
    } catch [IO.IOException],[UnauthorizedAccessException] {
        if ($removing) {throw}
        Write-Warning "Unavailable or busy survey $($dir.Name)"
    } finally {
        foreach ($lease in $leases) {$lease.Dispose()}
    }
}
if ($root.Attributes -band $reparse) {throw 'Linked cache'}
$listed=@(foreach ($dir in $root.EnumerateDirectories()) {Invoke-AtlasInventory $dir})
$listed
Write-Host ("Survey directories: {0}. Applied: {1}" -f $listed.Count, $Apply.IsPresent)
