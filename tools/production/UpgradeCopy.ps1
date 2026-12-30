# Only the disposable Day39a survey is a source. No arbitrary game directory,
# no links and no session lock copied. Hash the original again after the run.
function Get-AtlasUpgradeFiles([string]$Root) {
    $stack=[Collections.Generic.Stack[string]]::new()
    $stack.Push($Root)
    while ($stack.Count) {
        $dir=$stack.Pop()
        foreach ($file in Get-ChildItem -Force -LiteralPath $dir) {
            if ($file.Attributes -band [IO.FileAttributes]::ReparsePoint) {throw "Linked save entry $($file.Name)"}
            if ($file.PSIsContainer) { $stack.Push($file.FullName); continue }
            $relative=$file.FullName.Substring($Root.Length+1)
            if ($relative -eq 'session.lock') {continue}
            [pscustomobject]@{ Name=$relative; Hash=(Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash }
        }
    }
}
function Assert-AtlasUpgradeFiles([string]$Root,$Expected) {
    $files=@(Get-AtlasUpgradeFiles $Root)
    if ($files.Count -ne $Expected.Count -or
        (Compare-Object -ReferenceObject $Expected -DifferenceObject $files -Property Name,Hash -CaseSensitive)) {
        throw "Day39a file mismatch in $Root"
    }
}
function New-AtlasUpgradeCopy([string]$Project,[string]$Profile) {
    $base=[IO.Path]::GetFullPath((Join-Path $Project '../rewards39/.localbuild/atlas-qa-Day39a/saves'))
    $qa=[IO.Path]::GetFullPath((Join-Path $Project '.localbuild'))
    if ([IO.Path]::GetDirectoryName($Profile) -ne $qa -or
        [IO.Path]::GetFileName($Profile) -cnotmatch '^forge-proof-[0-9]{1,3}$' -or
        !(Test-Path -LiteralPath "$Profile/proof-only.txt" -PathType Leaf)) {throw 'Not an isolated upgrade profile'}
    foreach ($dir in $base,$Profile) {
        $part=Get-Item -LiteralPath $dir -Force
        while ($null -ne $part) {
            if ($part -isnot [IO.DirectoryInfo] -or ($part.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
                throw 'Expected real QA directories'
            }
            $part=$part.Parent
        }
    }
    $worlds=@(Get-ChildItem -LiteralPath $base -Directory -Force)
    if ($worlds.Count -ne 1 -or ($worlds[0].Attributes -band [IO.FileAttributes]::ReparsePoint) -or
        $worlds[0].Name -cnotmatch '^AtlasQA-[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$') {throw 'Expected one Day39a world'}
    $name=$worlds[0].Name
    $source=$worlds[0].FullName
    $lock=Get-Item -LiteralPath "$source/session.lock" -Force
    if ($lock.PSIsContainer -or ($lock.Attributes -band [IO.FileAttributes]::ReparsePoint)) {throw 'Bad survey lock file'}
    $saves=Join-Path $Profile 'saves'
    if (Test-Path -LiteralPath $saves) {throw 'Upgrade profile must not contain any worlds'}
    # Read-only exclusive access rejects an active game. FileMode.Open cannot
    # create or truncate this file, even if a sweep has removed the old run.
    $handle=[IO.File]::Open($lock.FullName,[IO.FileMode]::Open,[IO.FileAccess]::Read,[IO.FileShare]::None)
    try {
        $files=@(Get-AtlasUpgradeFiles $source)
        $token=[IO.File]::ReadAllText("$source/.atlas-road-day")
        if ($token -cnotmatch ('^'+$name+' ([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}) [0-9a-f-]{36}$')) {
            throw 'Missing Day39a save identity'
        }
        $owner=$Matches[1]
        if ($owner -cne '380df991-f603-344c-a090-369bad2a924a' -or
            !(Test-Path -LiteralPath "$source/playerdata/$owner.dat" -PathType Leaf)) {
            throw 'Expected the offline Dev survey player'
        }
        $copy=Join-Path $saves $name
        foreach ($entry in $files) {
            $target=Join-Path $copy $entry.Name
            [void][IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($target))
            [IO.File]::Copy((Join-Path $source $entry.Name),$target,$false)
        }
        Assert-AtlasUpgradeFiles $copy $files
        [IO.File]::WriteAllText("$Profile/upgrade-copy.txt",$token)
        [pscustomobject]@{ Source=$source; Files=$files; World=$name; Owner=$owner.Replace('-','') }
    } finally { $handle.Dispose() }
}
