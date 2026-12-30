param(
    [Parameter(Mandatory=$true)][ValidatePattern('^[0-9]{1,3}$')][string]$Batch,
    [ValidateSet(0,5,6)][int]$Reel=0,
    [switch]$Salt,
    [Parameter(Mandatory=$true)][ValidatePattern('^[A-Za-z0-9_.-]+$')][string]$VersionFolder,
    [string]$LibraryRoot='../../.minecraft',
    [switch]$Redridge,
    [switch]$Farm,
    [switch]$Upgrade,
    [switch]$Road,
    [switch]$From401,
    [switch]$From402,
    [ValidateSet(0,1,3)][int]$Company=0
)
$ErrorActionPreference='Stop'
$project=(Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).ProviderPath
if ($Company -and ($Road -or $Farm -or $Upgrade -or $Salt -or $Redridge -or $Reel -ne 0)) {throw 'Company requires an independent survival world'}
if (($From401 -or $From402) -and !$Upgrade) {throw 'Select an upgrade sample only with Upgrade'}
if ($From401 -and $From402) {throw 'Select only one upgrade sample'}
if ($Road -and ($Farm -or $Upgrade -or $Salt -or $Redridge -or $Reel -ne 0)) {throw 'Road proof requires a fresh survival world'}
if ($Upgrade -and ($Farm -or $Salt -or $Redridge -or $Reel -ne 0)) {throw 'Upgrade requires its own copy'}
if ($Farm -and ($Salt -or $Redridge -or $Reel -ne 0)) {throw 'Farm requires its own main-preset world'}
if ($Redridge -and ($Salt -or $Reel -ne 0)) {throw 'Redridge requires its own fresh world'}
if ($Salt -and $Reel -ne 0) {throw 'A harbour probe needs a dedicated world'}
if ($VersionFolder -in @('.','..')) {throw 'Expected a version directory name'}
$mc=(Resolve-Path -LiteralPath $LibraryRoot).ProviderPath
$flavor=$VersionFolder
$vroot=Join-Path $mc ('versions/'+$flavor);$json=Get-Content -LiteralPath ($vroot+'/'+$flavor+'.json') -Encoding utf8 -Raw|ConvertFrom-Json;
$libs=Join-Path $mc 'libraries'
$included = @($json.libraries|Where-Object {
    if($_.name -match ':natives-' -and $_.name -notmatch ':natives-windows$'){return $false}
    if(!$_.rules){return $true}
    $allow=$false
    foreach($rule in $_.rules){if((!$rule.os -or (!$rule.os.name -or $rule.os.name -eq 'windows') -and (!$rule.os.arch -or $rule.os.arch -match '^x86_64|amd64$'))){$allow=$rule.action -eq 'allow'}}
    return $allow
})
$entries= @($included|ForEach-Object {Join-Path $libs $_.downloads.artifact.path})

if ($json.mainClass -ne 'cpw.mods.bootstraplauncher.BootstrapLauncher' -or $json.assets -ne '5' -or
    'net.minecraftforge:fmlloader:1.20.1-47.4.10' -notin $json.libraries.name) {throw 'Expected Minecraft 1.20.1 with Forge 47.4.10'}
foreach ($file in $entries) {
    $candidate=(Resolve-Path -LiteralPath $file).Path
    if (!$candidate.StartsWith($libs+'\') -or !$candidate.EndsWith('.jar')) {throw 'Bad artifact'}
}
$entries+=Join-Path $vroot ($flavor+'.jar')
$build=[IO.File]::ReadAllText((Join-Path $project 'build.gradle'))
if($build -notmatch "(?m)^version = '([0-9A-Za-z.-]+)'\s*$"){throw 'Cannot determine map version'}
$expected=$Matches[1]
if ($Upgrade) {
    $target = if ($From402) {'^0\.7\.0-alpha\.(4[3-9]|5[0-9])(\.\d+)?$'} else {'^0\.7\.0-alpha\.40(\.\d+)?$'}
    if ($expected -notmatch $target) {throw 'Incorrect build for this upgrade sample'}
}
$proof=Get-Item -LiteralPath (Join-Path $project '.localbuild/production-build/libs/atlasproof-1.0.jar')
$inputs=@(Get-ChildItem -File -Recurse -LiteralPath (Join-Path $PSScriptRoot 'src'))
$inputs+=Get-Item -LiteralPath (Join-Path $PSScriptRoot 'build.gradle')
if($inputs | Where-Object LastWriteTimeUtc -gt $proof.LastWriteTimeUtc){throw 'Compile the current probe with gradlew -p tools/production build first'}
$profile=Join-Path $project ('.localbuild/forge-proof-'+$Batch)
if (Test-Path -LiteralPath $profile) { throw 'A new probe profile is required' }
[void](New-Item -Path $profile -ItemType Directory)
[void](New-Item -Path ($profile+'/mods') -ItemType Directory)
# Skip only the separate Forge splash in this new disposable profile.
[void][IO.Directory]::CreateDirectory((Join-Path $profile 'config'))
Set-Content -LiteralPath "$profile/config/fml.toml" -Encoding ascii -Value 'earlyWindowControl = false'
'isolated world for the published jar'| Set-Content -Encoding ascii -Path ($profile+'/proof-only.txt')
$proofUser='AtlasLocal';$proofId='2a18759013c248d4a4a05aa987128cf1';$view=12
$upgradeName=''
if ($Upgrade) {
    . (Join-Path $PSScriptRoot 'UpgradeCopy.ps1')
    $copy=New-AtlasUpgradeCopy $project $profile -From401:$From401 -From402:$From402
    $upgradeName=$copy.World;$proofUser='Dev';$proofId=$copy.Owner;$view=6
    "Verified $($copy.Files.Count) files in the isolated $($copy.Sample) copy"
}
@('version:3465','resourcePacks:["crownatlas:wayfarer"]','incompatibleResourcePacks:[]',('renderDistance:'+$view),'simulationDistance:6','lang:en_us','skipMultiplayerWarning:true','tutorialStep:none','onboardAccessibility:false')|Set-Content -Encoding ascii -Path ($profile+'/options.txt')
$jar=Join-Path $project ("build/libs/crownatlas-$expected.jar")
if($Reel -eq 5){
  $expected='0.5.0'
  $jar=Join-Path $project 'release/crownatlas-0.5.0.jar'
  @('version:3465','resourcePacks:[]','incompatibleResourcePacks:[]','renderDistance:12','simulationDistance:6','lang:en_us','skipMultiplayerWarning:true','tutorialStep:none','onboardAccessibility:false')|Set-Content -Encoding ascii -Path ($profile+'/options.txt')
}
Copy-Item -LiteralPath $jar -Destination ($profile+'/mods')
Copy-Item -LiteralPath $proof.FullName -Destination ($profile+'/mods')
$hash=Get-FileHash -LiteralPath ($profile+'/mods/'+(Split-Path $jar -Leaf))
if ($hash.Hash -ne (Get-FileHash -LiteralPath $jar).Hash) {throw 'Package copy mismatch'}
'Production jar '+$hash.Hash
$modulePath=@($entries|Where-Object {(Split-Path $_ -Leaf) -match '^(bootstraplauncher-|securejarhandler-|asm-|JarJarFileSystems-)'})
if ($modulePath.Count -ne 8){throw ('bad module path '+$modulePath.Count)}
$heap=if ($Salt -or $Farm -or $Upgrade -or $Road -or $Company) {'-Xmx2160m'} else {'-Xmx4G'}
$vm=@('-Xms384m',$heap,'-XX:ActiveProcessorCount=5','-Dfile.encoding=UTF-8','-Datlas.proof=true',('-Datlas.expectedVersion='+$expected),('-Datlas.salt='+[bool]$Salt),('-Datlas.redridge='+[bool]$Redridge),('-Datlas.postcards='+$Reel),'-Djava.net.preferIPv4Stack=true',
     ('-DignoreList=bootstraplauncher,securejarhandler,asm-commons,asm-util,asm-analysis,asm-tree,asm,JarJarFileSystems,client-extra,fmlcore,javafmllanguage,lowcodelanguage,mclanguage,forge-,'+$flavor+'.jar'),
     ('-Datlas.farm='+[bool]$Farm),('-Datlas.upgrade='+$upgradeName),('-Datlas.road='+[bool]$Road),('-Datlas.company='+$Company),
     '-DmergeModules=jna-5.12.1.jar,jna-platform-5.12.1.jar',('-DlibraryDirectory='+$libs),
     '-p',($modulePath -join ';'),'--add-modules','ALL-MODULE-PATH',
     '--add-opens','java.base/java.util.jar=cpw.mods.securejarhandler','--add-opens','java.base/java.lang.invoke=cpw.mods.securejarhandler',
     '--add-exports','java.base/sun.security.util=cpw.mods.securejarhandler','--add-exports','jdk.naming.dns/com.sun.jndi.dns=java.naming',
     '-cp',($entries -join ';'),'cpw.mods.bootstraplauncher.BootstrapLauncher',
     '--username',$proofUser,'--version',$flavor,'--gameDir','.','--assetsDir',(Join-Path $mc 'assets'),'--assetIndex','5',
     '--uuid',$proofId,'--accessToken','0','--userType','legacy','--versionType','release','--width','1600','--height','900',
     '--launchTarget','forgeclient','--fml.forgeVersion','47.4.10','--fml.mcVersion','1.20.1','--fml.forgeGroup','net.minecraftforge','--fml.mcpVersion','20230612.114412')
$cmdline=$vm|ForEach-Object {'"'+$_.Replace('\','/')+'"'}
[IO.File]::WriteAllLines(($profile+'/forge.args'),[string[]]$cmdline,[Text.UTF8Encoding]::new($false))
$record=Join-Path $profile 'production.log'
Push-Location -LiteralPath $profile
try{
    $ErrorActionPreference='Continue'
    & java '@forge.args' *> $record
    $code=$LASTEXITCODE
    $ErrorActionPreference='Stop'
    if ($code -ne 0 -or (Select-String -LiteralPath $record -Pattern 'ATLAS_PROOF FAILED' -Quiet) -or !(Select-String -LiteralPath $record -Pattern 'ATLAS_PROOF PASS' -Quiet)) {
       Get-Content -LiteralPath $record -Tail 10
       throw 'Client probe failed'
    }
    if ($Upgrade) {
        $wear = if ($From402) {11} else {12}
        $proofs=@(
            "UPGRADE disk=$($copy.Previous) silver=1 wear=$wear ",
            "UPGRADE login=1 silver=1 wear=$wear",
            'UPGRADE map=true stationary=true',
            'UPGRADE cleared=3 claim=false followers=0',
            'UPGRADE merchant=Martin resale=false',
            "UPGRADE disk=$expected silver=1 wear=$wear ",
            "UPGRADE login=2 silver=1 wear=$wear",
            "PASS upgrade=true silver=1 wear=$wear bows=0 fighters=0 claim=false resale=false rejoin=true shots=5"
        )
        $events=@((Select-String -LiteralPath $record -Pattern 'ATLAS_PROOF (UPGRADE |PASS )').Line)
        if ($events.Count -ne $proofs.Count) {throw 'Missing or duplicate upgrade proof'}
        for ($i=0;$i -lt $events.Count;$i++) {
            if (!$events[$i].Contains('ATLAS_PROOF '+$proofs[$i])) {throw "Unexpected upgrade result $($events[$i])"}
        }
        foreach ($shot in 'start','map','camp','merchant','rejoin') {
            $file=Get-Item -LiteralPath "$profile/screenshots/upgrade_$shot.png"
            if ($file.PSIsContainer -or $file.Length -lt 23000 -or ($file.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
                throw "Missing upgrade screenshot $shot"
            }
        }
        $events[0..6]
    } elseif ($Company) {
        $events=@((Select-String -LiteralPath $record -Pattern 'ATLAS_PROOF (COMPANY |PASS )').Line)
        $flags=if ($Company -eq 3) {'stride=true contact=true retired=true convoy=true shots=6'} else {'stride=false contact=true retired=true convoy=true shots=5'}
        if (@($events | Where-Object {$_.Contains("ATLAS_PROOF PASS company=$Company $flags ")}).Count -ne 1) {throw 'Incomplete company journey'}
        $images=@('hires','contact','stop','trade','convoy')
        if ($Company -eq 3) {$images+='north'}
        foreach ($shot in $images) {
            $file=Get-Item -LiteralPath "$profile/screenshots/company_$shot.png"
            if ($file.PSIsContainer -or $file.Length -lt 23000 -or ($file.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
                throw "Missing company screenshot $shot"
            }
        }
        $events -cmatch 'ATLAS_PROOF COMPANY (FORMED|NORTH|stride|CONTACT|STOOD_DOWN|HANDOFF|VERIFIED|convoy) '
    } elseif ($Road) {
        $events=@((Select-String -LiteralPath $record -Pattern 'ATLAS_PROOF (ROAD |PASS )').Line)
        $focus=@($events -cmatch 'ATLAS_PROOF ROAD (spawn|gear|watch|fight|clear|claim|reopen|sold)( |$)')
        $stages=@($focus | ForEach-Object {($_ -split 'ATLAS_PROOF ROAD ')[1].Split(' ')[0]})
        if (($stages -join ',') -cne 'spawn,gear,watch,fight,clear,claim,reopen,sold' -or
            @($events -cmatch 'ATLAS_PROOF PASS road=true survival=true blade=true shield=true hired=0 seen=3 killed=3 pickedBow=1 duplicate=false sold=1 silver=1 deliveries=0 shots=6 ').Count -ne 1) {
            throw 'Incomplete release journey'
        }
        foreach ($shot in 'armed','watch','fight','choice','taken','sold') {
            $file=Get-Item -LiteralPath "$profile/screenshots/road_$shot.png"
            if ($file.PSIsContainer -or $file.Length -lt 23000 -or ($file.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
                throw "Missing road screenshot $shot"
            }
        }
        $focus
    } elseif ($Farm) {
        $events=@((Select-String -LiteralPath $record -Pattern 'ATLAS_PROOF (FARM |PASS )').Line)
        $proofs=@(
            'FARM spawn=gravel north=true mode=SURVIVAL difficulty=NORMAL',
            'FARM stationaryMap=true',
            'FARM merchant=Martin',
            'FARM balance=2 militia=0 bows=1 arrows=12',
            'FARM balance=1 militia=1 bows=1 arrows=12',
            'PASS farm=true stationaryMap=true walk=true merchant=Martin heldBow=true arrows=12 militia=1 silver=1 party=true shots=6'
        )
        if ($events.Count -ne $proofs.Count) {throw 'Missing or duplicate farm proof'}
        for ($i=0;$i -lt $events.Count;$i++) {
            if (!$events[$i].Contains('ATLAS_PROOF '+$proofs[$i])) {throw "Unexpected farm result $($events[$i])"}
        }
        foreach ($shot in 'spawn','map','martin','gear','hire','party') {
            $file=Get-Item -LiteralPath "$profile/screenshots/farm_$shot.png"
            if ($file.PSIsContainer -or $file.Length -lt 23000 -or ($file.Attributes -band [IO.FileAttributes]::ReparsePoint)) {
                throw "Missing farm screenshot $shot"
            }
        }
        $events[0..4]
    } elseif ($Salt) {
        if (!(Select-String -LiteralPath $record -SimpleMatch 'salt=true gates=3 hull=1 crew=4 ticket=true refund=true stationaryMap=true' -Quiet)) { throw 'Incomplete harbour checks' }
    } elseif ($Redridge) {
        if (!(Select-String -LiteralPath $record -SimpleMatch 'redridge=true spawn=andesite north=true stationaryMap=true patrol=true gate=true shots=2' -Quiet)) {throw 'Incomplete Redridge checks'}
        (Select-String -LiteralPath $record -SimpleMatch 'ATLAS_PROOF REDGATE').Line
    } elseif ($Reel -ne 5) {
        foreach ($id in 0..8) {
            $visits=@(Select-String -LiteralPath $record -Pattern ("ATLAS_PROOF port=$id passed lanes=6 channel=2401 "))
            if ($visits.Count -ne 1) {throw "Missing or duplicate port inspection $id"}
            $visits[0].Line
        }
        if (!(Select-String -LiteralPath $record -Pattern 'ATLAS_PROOF PASS preset=cn.crownatlas.MapGenerator' -Quiet)) {throw 'Missing production checks'}
    }
    if ($Reel -ne 0 -and !(Select-String -LiteralPath $record -Pattern ('ATLAS_PROOF PASS POSTCARDS '+$Reel) -Quiet)){throw 'Incomplete camera sweep'}
    (Select-String -LiteralPath $record -Pattern 'ATLAS_PROOF PASS').Line
} finally {
    Pop-Location
    if ($Upgrade) {
        Assert-AtlasUpgradeFiles $copy.Source $copy.Files
        "Verified original $($copy.Sample) files unchanged ($($copy.Files.Count) files, excluding session.lock)"
    }
}
