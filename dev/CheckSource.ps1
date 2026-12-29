<#
.SYNOPSIS
    Check the source checkout on a development or review machine.
.EXAMPLE
    .\dev\CheckSource.ps1 -Quick
.EXAMPLE
    .\dev\CheckSource.ps1 -Quick -BaseRef origin/main
.EXAMPLE
    .\dev\CheckSource.ps1 -Offline
.DESCRIPTION
    Run from any directory. Quick runs Git, java and javac only. Full checks
    run the project wrapper's build task, including check -> surveyMap.
    Offline requires a cached wrapper distribution and Forge dependencies.
    BaseRef must already exist locally. No fetch, staging or installation.
#>
[CmdletBinding()]
param(
    [switch]$Quick,
    [switch]$Offline,
    [ValidatePattern('^[A-Za-z0-9][A-Za-z0-9_./~^-]*$')][string]$BaseRef
)
$ErrorActionPreference = 'Stop'
$windowsHost = [Environment]::OSVersion.Platform -eq [PlatformID]::Win32NT

function Assert-AtlasJdk17([string]$Tool) {
    $exe = if ($windowsHost) { "$Tool.exe" } else { $Tool }
    if ($env:JAVA_HOME) {
        $path = Join-Path $env:JAVA_HOME "bin/$exe"
        if (!(Test-Path -LiteralPath $path -PathType Leaf)) { throw "JAVA_HOME must point to JDK 17. Missing bin/$exe." }
    } else {
        $path = (Get-Command $exe -CommandType Application -ErrorAction Stop | Select-Object -First 1).Source
    }
    $header = @(& $path --version)
    if ($LASTEXITCODE -ne 0 -or !$header -or $header[0] -notmatch '^(?:openjdk|java|javac)\s+(17(?:[.+_-]\S+)?)(?:\s|$)') {
        throw "Expected $Tool from JDK 17. Check JAVA_HOME and PATH."
    }
    Write-Host "$Tool $($Matches[1])"
}

function Test-AtlasDiff([string]$Label, [string[]]$Revisions) {
    $outputLines = @(& git diff --no-ext-diff --no-textconv --check @Revisions --)
    if ($LASTEXITCODE -ne 0) {
        # Avoid printing the added lines themselves, especially on public CI.
        $outputLines | Where-Object { $_ -match '^[^+].*:\d+:' } | Select-Object -First 15 | ForEach-Object { Write-Host $_ }
        throw "git diff --check failed ($Label)."
    }
    Write-Host "Diff OK ($Label)"
}

Push-Location -LiteralPath (Split-Path -Parent $PSScriptRoot)
try {
    $prefix = & git rev-parse --show-prefix
    if ($LASTEXITCODE -ne 0 -or $prefix) { throw 'Run this check inside the CrownAtlas Git repository root.' }
    Assert-AtlasJdk17 java
    Assert-AtlasJdk17 javac

    # Only names from the index are inspected for private files. Do not
    # enumerate ignored game directories or print any configuration values.
    $raw = @(& git ls-files --cached --full-name -z)
    if ($LASTEXITCODE -ne 0 -or !$raw) { throw 'No files in the Git index. Check the clone or stage the intended source files.' }
    $tracked = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
    foreach ($name in (($raw -join [char]10).Split([char]0))) {
        if ($name) { [void]$tracked.Add($name) }
    }
    $privatePaths = @(
        '(^|/)(\.gradle|\.localbuild|\.minecraft|\.idea|\.vscode|build|out|run|release|saves|backups|logs|crash-reports|screenshots|mods|node_modules|\.cache)/',
        '(^|/)(level\.dat(_old)?|session\.lock|options\.txt|servers\.dat|usercache\.json|launcher_[^/]*\.json|local\.properties|\.env(\.[^/]+)?|\.DS_Store|id_rsa|id_ed25519)$',
        '\.(mca|mcr|class|hprof|iml|log|jks|keystore|p12|pfx|pem|key|jar|zip|7z|rar|exe|dll)$'
    ) -join '|'
    $unsafe = @($tracked | Where-Object { $_ -cne 'gradle/wrapper/gradle-wrapper.jar' -and $_ -match $privatePaths })
    if ($unsafe.Count) {
        $unsafe | Sort-Object | Select-Object -First 15 | ForEach-Object { Write-Host "Review tracked path: $_" }
        throw "Found $($unsafe.Count) tracked local, private or generated paths. Review the index before sharing."
    }

    $resources = 'src/main/resources'
    $assets = "$resources/assets/crownatlas"
    $pack = "$resources/resourcepacks/wayfarer"
    $required = @(
        'README.md', '.gitignore', 'build.gradle', 'settings.gradle', 'gradle.properties',
        'gradlew', 'gradlew.bat', 'gradle/wrapper/gradle-wrapper.jar', 'gradle/wrapper/gradle-wrapper.properties',
        'tools/Survey.java', 'tools/atelier/StreetBindings.json', 'tools/atelier/CliffMeshes.json',
        "$resources/META-INF/mods.toml", "$resources/pack.mcmeta", "$resources/cn/crownatlas/roadbanks.dat",
        "$resources/cn/crownatlas/infill.tsv", "$resources/data/crownatlas/dimension_type/highlands.json",
        "$resources/data/crownatlas/worldgen/world_preset/main.json", "$resources/data/minecraft/tags/worldgen/world_preset/normal.json",
        "$assets/lang/zh_cn.json", "$assets/models/block/roof.mtl", "$assets/models/block/street/paving.mtl",
        "$pack/pack.mcmeta", "$pack/pack.png"
    )
    foreach ($tile in 'stone_bricks','andesite','cobblestone','grass_block_top','oak_planks') {
        $required += "$pack/assets/minecraft/textures/block/$tile.png"
    }
    $street = Get-Content -LiteralPath 'tools/atelier/StreetBindings.json' -Raw -Encoding UTF8 | ConvertFrom-Json
    if ($street.cuts -lt 1 -or $street.cuts -gt 10000) { throw 'Invalid street mesh count.' }
    $required += @(1..$street.cuts | ForEach-Object { "$assets/models/block/street/$_.obj" })
    $missing = @($required | Where-Object {
        !$tracked.Contains($_) -or !(Test-Path -LiteralPath $_ -PathType Leaf) -or (Get-Item -LiteralPath $_ -Force).Length -eq 0
    })
    if ($missing.Count) {
        $missing | Select-Object -First 15 | ForEach-Object { Write-Host "Missing, empty or untracked: $_" }
        throw "Check $($missing.Count) required inputs."
    }
    Write-Host "Git index OK ($($tracked.Count) files, $($required.Count) required inputs)"

    Test-AtlasDiff 'working tree' @()
    Test-AtlasDiff 'staged changes' @('--cached')
    if ($BaseRef) {
        $start = & git merge-base $BaseRef HEAD
        if ($LASTEXITCODE -ne 0 -or !$start) { throw "No local common ancestor for $BaseRef and HEAD." }
        Test-AtlasDiff "commits since $BaseRef" @($start, 'HEAD')
        & git diff --no-ext-diff --no-textconv --shortstat $start --
        if ($LASTEXITCODE -ne 0) { throw 'Cannot summarize the changes.' }
    }
    if (!$Quick) {
        $flags = @('build')
        if ($Offline) {
            # The wrapper downloads its distribution before Gradle parses flags.
            $homeDir = if ($env:GRADLE_USER_HOME) { $env:GRADLE_USER_HOME } else { Join-Path $HOME '.gradle' }
            $wrapper = Get-Content -LiteralPath 'gradle/wrapper/gradle-wrapper.properties' -Raw
            if ($wrapper -notmatch '(?m)^distributionUrl=.*/(gradle-[\w.-]+-(?:bin|all))\.zip\s*$') { throw 'Unexpected Gradle distribution URL.' }
            $dist = $Matches[1]
            $cache = Join-Path $homeDir "wrapper/dists/$dist"
            if (!(Test-Path -Path "$cache/*/$dist.zip.ok")) { throw "Offline requires a previously initialized $dist wrapper cache." }
            $flags = @('--offline', 'build')
        }
        if ($windowsHost) { & .\gradlew.bat @flags } else { & sh ./gradlew @flags }
        if ($LASTEXITCODE -ne 0) { throw 'Gradle build failed.' }
        Write-Host 'Gradle build passed.'
    } else {
        Write-Host 'Quick checks passed. Gradle was skipped.'
    }
} finally {
    Pop-Location
}
