# Remove only disposable results from a completed, isolated Forge test.
# Default is an inventory. Player saves, screenshots and logs are never targets.
[CmdletBinding()]
param(
    [switch] $Apply,
    [switch] $IncludeWorlds,
    [string[]] $Profile
)
$ErrorActionPreference = 'Stop'
$project = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).ProviderPath
$cache = Join-Path $project '.localbuild'
if (!(Test-Path -LiteralPath $cache -PathType Container)) { return }
$root = [IO.DirectoryInfo]::new($cache)
if ($root.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Linked cache' }
$prefix = $root.FullName + [IO.Path]::DirectorySeparatorChar
$jobs = [Collections.Generic.List[string]]::new()
function Test-AtlasDirectory([IO.DirectoryInfo]$folder) {
    if (!$folder.Exists -or ($folder.Attributes -band [IO.FileAttributes]::ReparsePoint)) { return $false }
    if (!$folder.FullName.StartsWith($prefix, [StringComparison]::OrdinalIgnoreCase)) { return $false }
    return $true
}
function Add-AtlasCandidate([string]$path) {
    $target = [IO.DirectoryInfo]::new($path)
    if (!(Test-AtlasDirectory $target)) { return }
    $rel = $target.FullName.Substring($prefix.Length).Replace('\','/')
    if ($rel -notmatch '^(qa-(bin|cache)-[A-Za-z0-9]{1,32}|atlas-qa-[A-Za-z0-9]{1,32}/saves/AtlasQA-[0-9a-f-]{36}|forge-proof-[0-9]{1,3}/saves/JarQA-[0-9a-f-]{36})$') { throw "Unexpected target $rel" }
    if ($rel -like 'qa-*') {
        $ok = if ($rel.StartsWith('qa-bin-')) {
            '^(classes|classpath|createSrgToMcp|downloadMCMeta|downloadMcpConfig|extractSrg|generated|resources|tmp)$'
        } else { '^(8\.8|buildOutputCleanup|vcs-1)$' }
        foreach ($child in $target.EnumerateFileSystemInfos()) {
            if ($child.Name -notmatch $ok) {return}
        }
    }
    $jobs.Add($target.FullName)
}
foreach ($dir in $root.EnumerateDirectories()) {
    if (!(Test-AtlasDirectory $dir)) { continue }
    $test = $dir.Name -match '^atlas-qa-([a-zA-Z0-9]{1,32})$'
    if ($test) {
        $id = $Matches[1]
        if ($Profile -and $id -notin $Profile) {continue}
        $log = Join-Path $cache "$id.log"
        if (!(Test-Path -LiteralPath $log -PathType Leaf)) { continue }
        $report = Get-Content -LiteralPath $log -Raw
        if (!$report -or $report -notmatch 'BUILD SUCCESSFUL' -or
            $report -match 'BUILD FAILED|ATLAS_END errors=[1-9]' -or
            $report -notmatch '\[ATLAS\] ATLAS_END errors=0 world=(AtlasQA-[a-f0-9-]{36}) [^\r\n]*skipped=0') {continue}
        $world = $Matches[1]
        Add-AtlasCandidate (Join-Path $cache "qa-bin-$id")
        Add-AtlasCandidate (Join-Path $cache "qa-cache-$id")
    } elseif ($dir.Name -match '^forge-proof-[0-9]{1,3}$' -and $IncludeWorlds) {
        if ($Profile -and $dir.Name -notin $Profile) {continue}
        $log = Join-Path $dir.FullName 'production.log'
        $mark = Join-Path $dir.FullName 'proof-only.txt'
        if (!(Test-Path -LiteralPath $log) -or !(Test-Path -LiteralPath $mark)) {continue}
        if ((Get-Content -LiteralPath $mark -Raw).Trim() -ne 'isolated world for the published jar') {continue}
        $report = Get-Content -LiteralPath $log -Raw
        if (!$report -or $report -notmatch 'ATLAS_PROOF PASS' -or $report -match 'ATLAS_PROOF FAILED' -or
            $report -notmatch 'All dimensions are saved' -or
            $report -notmatch 'Saving chunks for level .ServerLevel\[(JarQA-[a-f0-9-]{36})\]') {continue}
        $world = $Matches[1]
    } else {continue}
    if (!$IncludeWorlds) { continue }
    $saves = [IO.DirectoryInfo]::new((Join-Path $dir.FullName 'saves'))
    if (!(Test-AtlasDirectory $saves)) {continue}
    $level = [IO.DirectoryInfo]::new((Join-Path $saves.FullName $world))
    if (!(Test-AtlasDirectory $level)) {continue}
    $guid = [guid]::Empty
    if (![guid]::TryParseExact($world.Substring($world.IndexOf('-')+1),'D',[ref]$guid)) {continue}
    $lock = Join-Path $level.FullName 'session.lock'
    if (!(Test-Path -LiteralPath $lock -PathType Leaf)) { continue }
    try { [IO.File]::Open($lock,'Open','ReadWrite','None').Dispose() } catch {continue}
    Add-AtlasCandidate $level.FullName
}
foreach ($job in $jobs) {
    $target = [IO.DirectoryInfo]::new($job)
    if (!(Test-AtlasDirectory $target) -or ($target.FullName -ne $job)) { throw 'Unsafe target path' }
    if ($Apply) {
        $pending=[Collections.Generic.Stack[IO.DirectoryInfo]]::new()
        $pending.Push($target)
        while ($pending.Count) {
            $item=$pending.Pop()
            if (!(Test-AtlasDirectory $item)) { throw 'Unexpected link inside test output' }
            foreach ($child in $item.EnumerateDirectories()) { $pending.Push($child) }
        }
        [IO.Directory]::Delete($target.FullName,$true)
    }
    Write-Output $job
}
Write-Host ("Survey directories: {0}. Applied: {1}" -f $jobs.Count, $Apply.IsPresent)
