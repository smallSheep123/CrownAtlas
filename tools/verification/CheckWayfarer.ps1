# Check the optional texture pack against this checkout, not a frozen file count.
# Pass -Standalone to check a ZIP. -CreateIfMissing may emit it once, never overwrite.
param(
    [Parameter(Mandatory=$true)][string]$Jar,
    [string]$PackRoot,
    [string]$Standalone,
    [switch]$CreateIfMissing
)
$ErrorActionPreference='Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
if (!$PackRoot) { $PackRoot=Join-Path $PSScriptRoot '../../src/main/resources/resourcepacks/wayfarer' }
if ($CreateIfMissing -and !$Standalone) { throw 'Specify the standalone ZIP path' }
$base=(Resolve-Path -LiteralPath $PackRoot).ProviderPath.TrimEnd('\','/')
$prefix='resourcepacks/wayfarer/'
$water='assets/minecraft/textures/block/water_still.png.mcmeta'
function Read-PackText($Item) {
    if (!$Item) { throw 'Missing archive metadata' }
    $reader=[IO.StreamReader]::new($Item.Open(), [Text.Encoding]::UTF8)
    try { $reader.ReadToEnd() } finally { $reader.Dispose() }
}
function Assert-PackEntries($Archive,[string]$Folder,$Expected) {
    $seen=[Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
    foreach ($entry in $Archive.Entries) {
        if (!$entry.Name -or !$entry.FullName.StartsWith($Folder,[StringComparison]::Ordinal)) { continue }
        $key=$entry.FullName.Substring($Folder.Length)
        if (!$seen.Add($key)) { throw "Duplicate pack entry $key" }
        if (!$Expected.ContainsKey($key)) { throw "Unexpected pack entry $key" }
        $stream=$entry.Open()
        try {
            if ($entry.Length -eq 0 -or (Get-FileHash -Algorithm SHA256 -InputStream $stream).Hash -cne $Expected[$key]) {
                throw "Resource pack mismatch $key"
            }
        } finally { $stream.Dispose() }
    }
    foreach ($key in $Expected.Keys) {
        if (!$seen.Contains($key)) { throw "Missing pack entry $key" }
    }
}
$library=[IO.Compression.ZipFile]::OpenRead((Resolve-Path -LiteralPath $Jar).ProviderPath)
try {
    $toml=Read-PackText $library.GetEntry('META-INF/mods.toml')
    $version=[regex]::Match($toml,'(?m)^version\s*=\s*"([^"]+)"').Groups[1].Value
    if (!$version -or $toml -cnotmatch '(?m)^modId\s*=\s*"crownatlas"') { throw 'Not a Crown Atlas build' }
    # Published .12 and .13 predate the opt-in Forge marker. The actual
    # texture files must still match, including rain, snow and masonry.
    $withWater=$version -cnotin '0.7.0-alpha.12','0.7.0-alpha.13'
    $files=[Collections.Generic.SortedDictionary[string,string]]::new([StringComparer]::Ordinal)
    foreach ($file in Get-ChildItem -LiteralPath $base -Recurse -File -Force) {
        $key=$file.FullName.Substring($base.Length+1).Replace('\','/')
        if ($key -ceq $water -and !$withWater) { continue }
        $files.Add($key,(Get-FileHash -Algorithm SHA256 -LiteralPath $file.FullName).Hash)
    }
    foreach ($key in 'pack.mcmeta','assets/minecraft/textures/block/stone_bricks.png',
             'assets/minecraft/textures/environment/rain.png','assets/minecraft/textures/environment/snow.png') {
        if (!$files.ContainsKey($key)) { throw "Incomplete pack source at $key" }
    }
    if ($files.ContainsKey('assets/minecraft/textures/block/water_still.png')) { throw 'Water PNG override' }
    Assert-PackEntries $library $prefix $files
    foreach ($key in 'cn/crownatlas/StillWater.class','cn/crownatlas/StillWater$Surface.class') {
        $found=@($library.Entries | Where-Object { $_.FullName -ceq $key })
        if (($withWater -and ($found.Count -ne 1 -or !$found[0].Length)) -or (!$withWater -and $found.Count)) {
            throw "Unexpected loader class state for $version at $key"
        }
    }
    if ($withWater) {
        $marker=(Read-PackText $library.GetEntry($prefix+$water)) | ConvertFrom-Json
        if ($marker.forge.loader -cne 'crownatlas:still_water' -or $marker.PSObject.Properties.Name -contains 'animation') {
            throw 'Invalid Forge-only water marker'
        }
        [void]$files.Remove($water)
    }
} finally { $library.Dispose() }
if ($Standalone) {
    $path=$ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Standalone)
    if ($CreateIfMissing -and !(Test-Path -LiteralPath $path)) {
        $zip=[IO.Compression.ZipFile]::Open($path,[IO.Compression.ZipArchiveMode]::Create)
        try {
            foreach ($key in $files.Keys) {
                $entry=$zip.CreateEntry($key)
                $entry.LastWriteTime=[DateTimeOffset]::new(2021,1,7,0,0,0,[TimeSpan]::Zero)
                $inputFile=[IO.File]::OpenRead((Join-Path $base $key))
                try {
                    $outputFile=$entry.Open()
                    try { $inputFile.CopyTo($outputFile) } finally { $outputFile.Dispose() }
                } finally { $inputFile.Dispose() }
            }
        } finally { $zip.Dispose() }
    }
    $zip=[IO.Compression.ZipFile]::OpenRead($path)
    try { Assert-PackEntries $zip '' $files } finally { $zip.Dispose() }
}
Write-Output "WAYFARER version=$version shared=$($files.Count) forgeWater=$withWater standalone=$([bool]$Standalone)"
