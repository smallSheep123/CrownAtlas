param(
    [switch]$References,
    [switch]$SkipRoadsides
)
# The diagnostics run the plain terrain code inside each release JAR. They
# never generate a save or place any classes in the Forge mods directory.
$ErrorActionPreference='Stop'
Push-Location -LiteralPath (Split-Path -Parent (Split-Path -Parent $PSScriptRoot))
try {
    $new="build/libs/crownatlas-0.6.2.jar"
    $old="release/crownatlas-0.5.0.jar"
    $last="release/0.6.0/crownatlas-0.6.0.jar"
    $dir='.localbuild/relief-check'
    $required=if ($References) {@($new,$old,$last)} else {@($new)}
    foreach ($file in $required) {
        if(!(Test-Path -LiteralPath $file -PathType Leaf)){throw "Missing $file"}
    }
    New-Item -ItemType Directory -Force -Path $dir |Out-Null
    $checks='OutskirtsAudit','RoadsideAudit','NetworkAudit' | ForEach-Object {Join-Path $PSScriptRoot "$_.java"}
    & javac '-J-Xmx128m' -encoding UTF-8 -proc:none -cp $new -d $dir $checks tools/BakeBanks.java
    if($LASTEXITCODE){throw 'Could not compile the terrain checks'}
    function Invoke-ReliefCheck([string]$Library,[string]$Class,[string]$Report,[string[]]$Parameters=@()){
        & java '-XX:ActiveProcessorCount=3' '-Xmx512m' -cp "$dir;$Library" "cn.crownatlas.$Class" @Parameters > "$dir/$Report.log"
        if($LASTEXITCODE){throw "Failed $Class for $Library"}
        Get-Content -LiteralPath "$dir/$Report.log" | Select-String -Pattern '(^cities=|^former cities=|^Surveyed |^all|^All |^32 rays |^foundationWet=|^steps=)' |ForEach-Object {Write-Host $_.Line}
    }
    Invoke-ReliefCheck $new BakeBanks data @('--verify')
    Invoke-ReliefCheck $new NetworkAudit paths
    if ($References) {
        Invoke-ReliefCheck $old OutskirtsAudit oldtowns @('record')
        Invoke-ReliefCheck $new OutskirtsAudit towns @('compare')
        if (!$SkipRoadsides) {
            Invoke-ReliefCheck $last RoadsideAudit earlier @('reference60','75')
            Invoke-ReliefCheck $new RoadsideAudit roadside @('candidate61','75','reference60')
        }
    } else {
        Invoke-ReliefCheck $new OutskirtsAudit towns
        if (!$SkipRoadsides) {Invoke-ReliefCheck $new RoadsideAudit roadside @('candidate61','75')}
    }
    Write-Output "Reports in $dir"
} finally { Pop-Location }
