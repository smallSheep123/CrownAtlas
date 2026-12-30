# Only the named disposable regional_day surveys. No arbitrary game directory,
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
        throw "Survey file mismatch in $Root"
    }
}
function New-AtlasUpgradeCopy([string]$Project,[string]$Profile,[switch]$From401,[switch]$From402) {
    if ($From401 -and $From402) {throw 'Select only one upgrade sample'}
    if ($From402) {
        $sample='Day402b'
        $previous='0.7.0-alpha.40.2'
        $folder='../parties40/.localbuild/atlas-qa-Day402b/saves'
    } elseif ($From401) {
        $sample='Day401a'
        $previous='0.7.0-alpha.40.1'
        $folder='.localbuild/atlas-qa-Day401a/saves'
    } else {
        $sample='Day39a'
        $previous='0.7.0-alpha.39'
        $folder='../rewards39/.localbuild/atlas-qa-Day39a/saves'
    }
    $base=[IO.Path]::GetFullPath((Join-Path $Project $folder))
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
    if ($From401) {
        # This batch also ran regional_march and regional_patrol. Their
        # UUIDs and directory order are unrelated to the regional_day save.
        $worlds=@($worlds | Where-Object {
            !($_.Attributes -band [IO.FileAttributes]::ReparsePoint) -and
            $_.Name -cmatch '^AtlasQA-[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$' -and
            (Test-Path -LiteralPath (Join-Path $_.FullName '.atlas-road-day') -PathType Leaf)
        })
    }
    if ($worlds.Count -ne 1 -or ($worlds[0].Attributes -band [IO.FileAttributes]::ReparsePoint) -or
        $worlds[0].Name -cnotmatch '^AtlasQA-[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$') {throw "Expected one $sample world"}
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
            throw "Missing $sample save identity"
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
        # Keep the source expectation outside the unmodified world. The
        # packaged probe verifies level.dat against it before opening the copy.
        [IO.File]::WriteAllText("$Profile/upgrade-copy.txt",$previous+"`n"+$token)
        [pscustomobject]@{ Source=$source; Files=$files; World=$name; Owner=$owner.Replace('-','')
            Previous=$previous; Sample=$sample }
    } finally { $handle.Dispose() }
}
