param(
    [Parameter(Mandatory=$true)][string]$Crowns,
    [Parameter(Mandatory=$true)][string]$Boroughs,
    [Parameter(Mandatory=$true)][string]$Access,
    [Parameter(Mandatory=$true)][string]$Districts,
    [Parameter(Mandatory=$true)][string]$Voyage,
    [Parameter(Mandatory=$true)][string]$Fields,
    [Parameter(Mandatory=$true)][string]$Remote,
    [Parameter(Mandatory=$true)][string]$Signs,
    [Parameter(Mandatory=$true)][string]$Audit,
    [Parameter(Mandatory=$true)][string]$Material,
    [Parameter(Mandatory=$true)][string]$Plain,
    [Parameter(Mandatory=$true)][string]$Hills,
    [Parameter(Mandatory=$true)][string]$Markets,
    [Parameter(Mandatory=$true)][string]$Entrances,
    [Parameter(Mandatory=$true)][string]$Backstreets,
    [ValidatePattern('^[a-zA-Z0-9]+$')][string]$EarlierHills='atlas79',
    [Parameter(Mandatory=$true)][ValidatePattern('^[0-9]+$')][string]$OldReel,
    [Parameter(Mandatory=$true)][ValidatePattern('^[0-9]+$')][string]$NewReel,
    [ValidatePattern('^[a-zA-Z0-9]+$')][string]$EarlierFields='atlas63',
    [ValidatePattern('^[a-zA-Z0-9]+$')][string]$EarlierVoyage='atlas67',
    [Parameter(Mandatory=$true)][string]$Coasts,
    [Parameter(Mandatory=$true)][string]$Harbours,
    [Parameter(Mandatory=$true)][string]$Bridges,
    [Parameter(Mandatory=$true)][string]$Trek,
    [Parameter(Mandatory=$true)][string]$Offing,
    [Parameter(Mandatory=$true)][string]$Shoals,
    [ValidatePattern('^[a-zA-Z0-9]+$')][string]$EarlierCoasts='atlas77',
    [string[]]$Retakes=@()
)
$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$version = '0.7.0-alpha.12'
$output = Join-Path $project "release/$version"
$scratch = Join-Path $project '.localbuild'
$cp = "$project/build/classes/java/surveyTools;$project/build/classes/java/main;$project/build/resources/main"
$utf = [Text.UTF8Encoding]::new($false)
$reports = @{}
$folders = @{}
$regions = 'red','maple','grain','iron','fir','frost','river','bay','sand'
$ids = 19,40,50,53,77,104,107,115,129,130,135,139,142,144,153
$allIds = $ids + @(2,37,39,76,86,94,105,163,164)
$locals = $ids | ForEach-Object {"city$_"}
function Assert-Record([string]$ProfileName,[string]$Expression) {
    if ($reports[$ProfileName] -notmatch $Expression) { throw "Missing report for $ProfileName ($Expression)" }
}
$profiles=@($Crowns,$Boroughs,$Access,$Districts,$Voyage,$Fields,$Remote,$Signs,$Audit,$Material,$Plain,$Hills,$Markets,$Entrances,$Backstreets,$Coasts,$Harbours,$Bridges,$Trek,$Offing,$Shoals)+@($Retakes | Where-Object {$_ -ne $EarlierCoasts})
$historic=@($EarlierFields,$EarlierVoyage,$EarlierHills,$EarlierCoasts)
if ($historic | Where-Object {$_ -in $profiles}) {throw 'Use distinct profiles for earlier captures'}
foreach ($batch in (($profiles+$historic) | Sort-Object -Unique)) {
    if ($batch -notmatch '^[a-zA-Z0-9]+$') {throw 'Invalid profile name'}
    $record = Join-Path $scratch "$batch.log"
    $reports[$batch] = Get-Content -LiteralPath $record -Raw
    $folders[$batch] = Join-Path $scratch "atlas-qa-$batch/screenshots"
    Assert-Record $batch 'ATLAS_END errors=0 .*skipped=0'
    Assert-Record $batch 'BUILD SUCCESSFUL'
    Assert-Record $batch 'ROOF states=200 inclined=200 faces=1080 missing=0'
    # The earlier release used the same states, with shorter edge skirts.
    $faces=if ($batch -in @($EarlierFields,$EarlierVoyage)) {51136} else {51408}
    Assert-Record $batch "PAVING states=5848 triangles=23392 faces=$faces missing=0"
    if ($batch -notin $historic) {
        Assert-Record $batch 'CLIFF states=5280 samples=337920 faces=[1-9][0-9]* inclined=[1-9][0-9]*'
    }
    if ($batch -eq $Plain) { Assert-Record $batch 'WEAVE available=true active=false brickSource=vanilla' }
    else { Assert-Record $batch 'WEAVE available=true active=true brickSource=crownatlas:wayfarer' }
    if ($reports[$batch] -match '\[ATLAS\].*(ROYAL_GAP|ROYAL_FLOOR|NO_ACCESS|NO_GATE|NO_YARD|BAD_SIGN|GATE_BLOCKED|STOP_BLOCKED|LOW_EAVE|DOOR_FRAME|pass=false|INVALID|SKIP row)') {
        throw "Blocked route in $batch"
    }
}
foreach ($key in 'scree_2','rock_153'){
    Assert-Record $Hills "CLIFF_SITE view=$key columns=[1-9]\d{2,} pieces=[1-9]\d* tallest=[345]"
}
foreach ($key in 'path_2','path_39','path_53','path_104','path_115','path_153','path_164'){
    Assert-Record $Hills "INPUT view=$key pass=true "
}
$upperLanes='144_1_r','144_1_l','144_3_l','129_1_r','129_1_l','76_3_l','104_3_r','86_2_r','115_3_r','139_3_l','53_3_r'
foreach ($key in $upperLanes) {
    Assert-Record $Access "SIDE_STAIR key=$key pass=true paths=6/6 probes=126 "
    Assert-Record $Hills "WALK name=side_$key pass=true .*blocked=0"
    Assert-Record $Hills "INPUT view=side_$key pass=true .*jumps=0"
}
foreach ($key in 'ramp_144a','ramp_144b','ramp_144c','ramp_39a','ramp_39b','ramp_39c','ramp_39d','ramp_39e') {
    Assert-Record $Hills "WALK name=$key pass=true .*blocked=0"
    Assert-Record $Hills "INPUT view=$key pass=true .*jumps=0"
}
Assert-Record $Hills 'WALK name=corner_104_3_r pass=true .*blocked=0'
Assert-Record $Hills 'INPUT view=corner_104_3_r pass=true .*jumps=0'
$sites=Get-Content -LiteralPath (Join-Path $project 'src/main/resources/cn/crownatlas/infill.tsv') -Encoding ascii
if ($sites.Count -ne 279) {throw 'Missing backstreet lots'}
foreach ($id in $allIds) {
    $local=@($sites|Where-Object {($_ -split ' ')[1] -eq "$id"})
    $through=@($local -match '^L ').Count
    $sheds=@($local -match '^A ').Count
    $bays=@($local -match '^B ').Count
    $built=$sheds+$bays
    $paths=2*$local.Count
    $checks=10*($through+($local | ForEach-Object { [int]($_ -split ' ')[5] } | Measure-Object -Sum).Sum)
    Assert-Record $Access "BACKSTREETS city=$id pass=true through=$through sheds=$sheds bays=$bays built=$built paths=$paths probes=$checks gaps=0"
    Assert-Record $Access "ACCESS city=$id pass=true doors=([1-9][0-9]*)/\1 approaches=4 office=true yards=3 exits=[234].*aprons=\1 thresholds=\1 boards=([1-9][0-9]*)/\2\b"
}
$boards = [regex]::Matches($reports[$Access],'boards=(\d+)/\1\b')
if ($boards.Count -ne 24 -or ($boards | ForEach-Object { [int]$_.Groups[1].Value } | Measure-Object -Sum).Sum -ne 406) {throw 'Incomplete doorway sign survey'}
foreach ($key in ($regions + $locals)) {
    $batch = if ($regions -contains $key) {$Crowns} else {$Boroughs}
    Assert-Record $batch "ROYAL plan=$key pass=true samples=[1-9]"
    Assert-Record $batch "STREETS plan=$key arms=4 gates=[234] samples=[1-9][0-9]* pass=true"
    Assert-Record $batch "WALK name=street_$key pass=true .*blocked=0"
}
foreach ($id in @(0,2)) {
    Assert-Record $Crowns "FACILITIES settlement=$id .*beds=[1-9][0-9]* menuProviders=[1-9]"
}
foreach ($name in 'walk_post','walk_chapel','walk_sawmill','cross_toll') { Assert-Record $Fields "WALK name=$name pass=true .*blocked=0" }
Assert-Record $Fields 'BANKS loaded=206'
Assert-Record $Fields 'VIADUCT columns=[1-9]\d* pillars=[1-9]\d* openings=[1-9]\d* ties=[1-9]\d* posts=0 pass=true'
foreach ($id in 1126,1155,1158,1186) { Assert-Record $Fields "WALK name=watch_$id pass=true .*blocked=0" }
$brackets = [regex]::Matches($reports[$Audit],'BRACKET index=(\d+) pass=true linked=true intact=true')
if ($brackets.Count -ne 83 -or @($brackets|ForEach-Object {$_.Groups[1].Value}|Sort-Object -Unique).Count -ne 83) {throw 'Incomplete inspection of suspended lamps'}
foreach ($id in 1199,1218) {
    Assert-Record $Fields "TRESTLE index=$id lamps=2 beams=[1-4] pass=true"
    Assert-Record $Fields "WALK name=trestle_$id pass=true .*blocked=0"
}
Assert-Record $Voyage 'WALK name=crypt pass=true .*blocked=0'
Assert-Record $Voyage 'BOAT name=boat_south pass=true'
Assert-Record $Signs 'SIGNS states=24 motifs=12 doubleSided=true'
$checks = [regex]::Matches($reports[$Audit],'STOP index=(\d+) kind=(\w+) .*targets=(\d+)/\3 pass=true')
$goals = ($checks | ForEach-Object {[int]$_.Groups[3].Value} | Measure-Object -Sum).Sum
if ($checks.Count -ne 759 -or @($checks|ForEach-Object {$_.Groups[1].Value}|Sort-Object -Unique).Count -ne 759 -or $goals -ne 1104) {throw "Incomplete site survey $($checks.Count) checks and $goals goals"}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$jar = Join-Path $project "build/libs/crownatlas-$version.jar"
$library = [IO.Compression.ZipFile]::OpenRead($jar)
try {
    if ($library.Entries.FullName -match 'Smoke|cn/blockcrown|^cn/crownatlas/(Survey|Chart|Directory|AlbumFiles|Wayfinder|CityPlates|SeatViews|FieldViews|DistrictViews|BakeBanks|BakeVillageBanks|BakeCoppices|BakeInfill|LaneViews|StallViews|SignViews|SkiffLines|PassageBook|HarbourViews|RoadSurvey|RoadNotesCheck|FenRoadCheck|VoyageAudit|LegacyFleetAudit|ShippingChart|LandfallAudit|LakeAudit|SpanViews)(\$|[.])') { throw 'Unexpected class in jar' }
    $classes = 'MapGenerator','Tidewater','CityPlan','CityRelief','CityForum','StreetFurniture','StreetPaving','CityGardens','Perimeter','Outflow','WaysidePlan','Palace','PalacePlan','PalaceApproach','EstateGrounds','StreetPattern','HouseResidence','RoyalPlan','RoyalApproach','SettlementPlan','HouseGuild','HouseInn','HouseRow','FortPurpose','FortOutwork','CivicForm','CivicMarket','RoadHouses','SpurSurvey','SpurSigns','BurialGround','FallenSites','ShopBoard','SlopingStreet','TurfTint','RoofTile'
    $classes+='FortTradePlan','VillageBank','Gully','WaysideBank','Viaduct','SignatureBeacon'
    $classes+='MountainCut','RockMantle','CliffFace','CourtEdge','HouseRowPorch','CivicInstruments','MarketStalls'
    $classes+='CourtLanding','CourtBoundary','Windbreak','FortMarch','FortLodge'
    $classes+='StreetInfill','LanePlan','YardAnnex','YardTrade'
    $classes+='Hamlets','RoadBoard','RoadPaving','RoadNotes','RoadWear','FenRoad','SeaMarks','LakeShore','RiverBanks','DockNotices'
    $classes+='LakeSpot','LakePlot','LakeCraft','LakeRemains','LakeMeadow'
    $classes+='Landfall','LandfallPainter','LandfallWorks','Offing'
    $classes+='RiverSpan','RiverMasonry','PortShip','PortBoats','Lettering','DryingNet'
    $classes+='HarbourPlan','HarbourWorks','HarbourLights','WaterStairs','Port','PortQuay','PortYards','PortMarket','PortLight'
    $classes+='VillageBank','PortShore','PortVerge','MoleSection','MoleWorks','MoleYard','PortSail'
    $classes+='Coppice','RoadOak','ForestOpening','BridgeRail','ReedBridge'
    foreach ($city in $allIds) {foreach($kind in 1..3){
        Assert-Record $Access "COURT_EDGE city=$city kind=$kind pass=true checked=\d+ walk=(\d+)/\1\b.*gaps=0"
        Assert-Record $Access "CROSSFALL city=$city kind=$kind pass=true edges=84 gaps=0 probes=420 "
    }}
    $rockModels=@($library.Entries | Where-Object { $_.FullName -match '^assets/crownatlas/models/block/cliff/[0-9]+[.]obj$' })
    $rockBindings=@($library.Entries | Where-Object { $_.FullName -match '^assets/crownatlas/models/block/cliff/[a-z_]+_[0-9]+[.]json$' })
    if($rockModels.Count -ne 165 -or $rockBindings.Count -ne 1320){throw 'Incomplete cliff models'}
    foreach ($required in (@('META-INF/mods.toml','cn/crownatlas/roadbanks.dat','cn/crownatlas/villagebanks.dat','cn/crownatlas/coppices.tsv','cn/crownatlas/infill.tsv','cn/crownatlas/hamlets.tsv','resourcepacks/wayfarer/pack.mcmeta','data/crownatlas/worldgen/world_preset/main.json','data/minecraft/tags/worldgen/world_preset/normal.json','assets/crownatlas/blockstates/pave_grass_block.json','assets/crownatlas/blockstates/drying_net.json','assets/crownatlas/models/block/drying_net_top.json','assets/crownatlas/models/block/drying_net_bottom.json')+@($classes|ForEach-Object {"cn/crownatlas/$_.class"}))) {
        if (-not $library.GetEntry($required)) { throw "Missing $required" }
    }
    # Compare the choice in the mod with the stand-alone pack, in memory.
    $textures = [IO.Compression.ZipFile]::OpenRead((Join-Path $output 'Atlas-Stone-and-Flax-1.1.zip'))
    try {
        if ($textures.Entries.Count -ne 491 -or @($textures.Entries | Where-Object Name -like '*.png').Count -ne 360) { throw 'Unexpected resource pack contents' }
        if (@($library.Entries | Where-Object { $_.Name -and $_.FullName.StartsWith('resourcepacks/wayfarer/') }).Count -ne $textures.Entries.Count) { throw 'Embedded and standalone packs differ in size' }
        foreach ($file in $textures.Entries) {
            if (!$file.Name) {continue}
            $loaded = $library.GetEntry('resourcepacks/wayfarer/'+$file.FullName)
            if (!$loaded -or $loaded.Length -ne $file.Length) {throw "Pack mismatch at $($file.FullName)"}
            $a=$file.Open()
            $b=$loaded.Open()
            try {
                if ((Get-FileHash -InputStream $a).Hash -ne (Get-FileHash -InputStream $b).Hash) { throw "Different file $($file.FullName)" }
            } finally { $a.Dispose();$b.Dispose() }
        }
    } finally { $textures.Dispose() }
} finally { $library.Dispose() }
# Rebuild with server-measured court heights rather than the planning diagram.
& java -cp $cp cn.crownatlas.CityPlates $output $folders[$Crowns] $folders[$Boroughs]
if ($LASTEXITCODE -ne 0) { throw 'Could not render the surveyed court plates' }
Copy-Item -LiteralPath $jar -Destination $output
Copy-Item -LiteralPath (Join-Path $project 'README.md') -Destination $output
Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'index.html') -Destination $output
$entries = @('directory.html','cities.html','journey.html','itinerary.html','coasts.html','index.html','relief.jpg','valley-relief.jpg','sea-relief.jpg','README.md',"crownatlas-$version.jar",'Atlas-Stone-and-Flax-1.1.zip','continent.png','valley.png','sea.png','capitals.png','seats.png','provinces.png','governors.png','nearby.png')
$photos = [ordered]@{}
function Add-Photo([string]$Label,[string]$ProfileName,[string]$Source='') {
    if (!$Source) { $Source=$Label }
    if ($photos.Contains($Label)) { throw "Duplicate $Label" }
    $photos[$Label]=Join-Path $folders[$ProfileName] "atlas-$Source.png"
}
foreach ($key in ($regions + $locals)) {
    $profileName = if ($regions -contains $key) {$Crowns} else {$Boroughs}
    foreach ($name in "street_$key","street_$key-end","ward_$key","roof_$key","hall_$key") { Add-Photo $name $profileName }
    foreach ($prefix in 'portal','outwork','court','lane') { Add-Photo ($prefix+'_'+$key) $Districts }
    if ($regions -contains $key) { Add-Photo "gate_$key" $profileName }
}
foreach ($id in $allIds) { Add-Photo "survey_$id" $Access }
foreach ($label in 'porch_53a','porch_53b','porch_53c','porch_153a','porch_153b','porch_153c','porch_86','service_77','service_107',
    'hatch_94','hatch_115','backcast_144','backstep_144','backstep_129','snow_66','hollow_222','fold_377','rise_862') {
    Add-Photo $label $Hills
}
foreach ($key in $upperLanes) { Add-Photo "stair_$key" $Hills }
foreach($set in @(@($Markets,'markets',50),@($Entrances,'entrances',98),@($Backstreets,'backstreets',279))){
    $count=0
    foreach($view in Get-Content -LiteralPath (Join-Path $PSScriptRoot ($set[1]+'.tsv'))){
        if($view -match '^((?:stall|yard|gateview|cutway|annex)_[0-9]+_[0-9]+) '){
            $label=$Matches[1]
            Assert-Record $set[0] "MARK name=$label feet="
            if ($label -like 'stall_*') {Assert-Record $Markets "STALL name=$label trade=[A-Z_]+ pass=true flanks=28/28"}
            if ($label -like 'cutway_*') {
                Assert-Record $Backstreets "WALK name=$label pass=true .*blocked=0"
                Assert-Record $Backstreets "INPUT view=$label pass=true .*jumps=0"
            }
            Add-Photo $label $set[0]
            $count++
        }
    }
    if($count -ne $set[2]){throw "Missing street scenes $($set[1]) $count"}
}
foreach ($name in 'gate','trades','library','armoury','clock','square','city','well','spring','scales','trial_red','cross_maple','dayend','canal') { Add-Photo $name $Crowns }
Add-Photo 'inn' $Crowns 'taproom'
foreach ($name in 'crypt','sanctum','camp','ruin','toll','outlet','boat_south','estuary') { Add-Photo $name $Voyage }
foreach ($k in 'roof_fir','roof_maple','ward_red','ward_grain','ward_bay','street_red') {
    $photos["previous_$k"]=Join-Path $project "release/$k.png"
}
# Both terrain reels are captured from normal production JARs. Compare
# exact camera records and the JARs before accepting the photo pairs.
$reel=@{}
foreach ($item in @(@(5,$OldReel,"$project/release/crownatlas-0.5.0.jar"),@(6,$NewReel,$jar))) {
    $folder=Join-Path $scratch ("forge-proof-"+$item[1])
    $log=Get-Content -LiteralPath (Join-Path $folder 'production.log') -Raw
    if ($log -notmatch ('ATLAS_PROOF PASS POSTCARDS '+$item[0])) {throw "Incomplete paired shots $folder"}
    $sample=Join-Path $folder ('mods/'+(Split-Path $item[2] -Leaf))
    if ((Get-FileHash -LiteralPath $sample).Hash -ne (Get-FileHash -LiteralPath $item[2]).Hash) {throw "JAR mismatch $sample"}
    if ($item[0] -eq 6 -and $log -notmatch 'ATLAS_PROOF PASS preset=cn.crownatlas.MapGenerator signs=5 roofs=[1-9]\d* paving=[1-9]\d* well=minecraft:ochre_froglight') {
        throw "Map generator, board, street, roof or well test failed"
    }
    if ($item[0] -eq 6 -and $log -notmatch 'ATLAS_PROOF shore boards=8 slips=9 lights=6 skiffs=9') {
        throw 'Missing release verification for notices, landing places, boats or rock lamps'
    }
    if ($item[0] -eq 6 -and $log -notmatch 'ATLAS_PROOF crossings=11 air=16 draft=4 netPanels=6') {
        throw 'Bridge clearance or hanging net missing from the release JAR'
    }
    if ($item[0] -eq 6 -and $log -notmatch 'ATLAS_PROOF landfall=4 caldera=clear') {
        throw 'Offshore terrain missing from release JAR'
    }
    $reel[$item[0]]=$log
    if ($item[0] -eq 6 -and $log -notmatch 'ATLAS_PROOF banks=clear trestle=minecraft:spruce_planks brackets=2') {
        throw 'Baked banks, low passage or trestle lamps failed in the release JAR'
    }
    $folders[('proof'+$item[0])]=Join-Path $folder 'screenshots'
}
$citySlopes=$allIds | ForEach-Object {"slope_$_"}
foreach ($k in (@('cut115','ridge104','cliff119','walls_red','crest_fir','crest_maple')+$citySlopes)) {
    $pattern="POSTCARD camera Camera\[name=$k,[^\]]*\]"
    $a=[regex]::Match($reel[5],$pattern).Value
    $b=[regex]::Match($reel[6],$pattern).Value
    if (!$a -or $a -cne $b) {throw "Unmatched terrain views $k"}
    $photos["previous_$k"]=Join-Path $folders.proof5 "$k.png"
    $photos[$k]=Join-Path $folders.proof6 "$k.png"
}
foreach ($k in 'eave_red','ward_fir','row_bay','row_iron','row_maple','street_red','taproom','sanctum'){
    Add-Photo "flax_$k" $Material $k
    Add-Photo "plain_$k" $Plain $k
    # Match world coordinates, bearing, field of view, time and render distance.
    foreach ($match in @("MARK name=$k feet=.*? block=", "READY view=$k xyz=.*? chunks=")) {
        $viewA = [regex]::Match($reports[$Material],$match).Value
        $viewB = [regex]::Match($reports[$Plain],$match).Value
        if (!$viewA -or $viewA -cne $viewB) {throw "Unmatched position $k, $viewA vs $viewB"}
    }
}
foreach ($i in 7,10,12,14,15,16,17,1101,1102,1108) { Add-Photo "stop_$i" $Fields }
foreach ($i in 1199,1218) {Add-Photo "trestle_$i" $Fields}
foreach ($name in 'dusk_post','sand_post','west_ledge','sand_ledge') { Add-Photo $name $Voyage }
foreach ($name in 'blue_lantern','cairn_gate','cairn_vault','cairn_stone','flood_gate','flood_dock','flood_skiff','flood_bier','well_arch','well_flight','well_down','well_pool','well_vault','walk_post','post_table','post_counter','walk_chapel','walk_chapel-end','walk_sawmill','walk_sawmill-end','fort_view','abbey_window','abbey_cellar','arcade_walk','cross_toll') { Add-Photo $name $Fields }
foreach ($i in 37,38,44,51,66,68,87,89,114,222) { Add-Photo "stop_$i" $Remote }
foreach ($id in 'lodge','bake','forge','weave','barn','stable','hall','bell','store','fish','academy','armoury') { Add-Photo "sign_$id" $Signs }
foreach ($name in 'watch_1126','watch_1155','watch_1158','watch_1186','timber_313','timber_426','fall_426','arcade_426','arch_426','apron_222') { Add-Photo $name $Fields }
foreach ($name in 'marsh_133','marsh_side') { Add-Photo $name $Voyage }
# Compare two runs from the same bearing, lighting and distance. The block
# under an elevated camera and ground height can change on the new slopes.
$paired='stop_222','stop_51','stop_37','stop_10','stop_17','trestle_1199','trestle_1218','sand_ledge'
$hillsides='scree_2','rock_2','path_2','shelf_2','path_153','rock_153','rock_104','rock_164','north_144','range_39','bridge_115','viaduct_426'
foreach ($name in $paired+$hillsides) {
    if ($name -in $hillsides) {
        $old=$EarlierHills
        $new=$Hills
        $label='prior_'
        Add-Photo $name $new
    } else {
        $old = if ($name -eq 'sand_ledge') {$EarlierVoyage} else {$EarlierFields}
        $new = if ($name -eq 'sand_ledge') {$Voyage} elseif ($name -match '^stop_(222|37|51)$') {$Remote} else {$Fields}
        $label='earlier_'
    }
    if ($old -eq $new -or !$photos.Contains($name)) {throw "Missing terrain pair $name"}
    foreach ($match in @("MARK name=$name feet=.*? block=", "sky=\d+ heading=.*? viewDistance=\d+", "READY view=$name xyz=.*? chunks=")) {
        $prefix = if ($match.StartsWith('sky=')) {"MARK name=$name [^\r\n]*?"} else {''}
        $a = [regex]::Match($reports[$old],$prefix+"("+$match+")").Groups[1].Value
        $b = [regex]::Match($reports[$new],$prefix+"("+$match+")").Groups[1].Value
        if (!$a -or $a -cne $b) {throw "Unmatched wilderness view $name, $a vs $b"}
    }
    Add-Photo ($label+$name) $old $name
}
# Camera corrections can supersede only selected frames, never the matched pairs.
foreach ($batch in $Retakes) {
    foreach ($pic in Get-ChildItem -LiteralPath $folders[$batch] -File -Filter 'atlas-*.png') {
        $label=$pic.BaseName.Substring(6)
        if ($label -notmatch '^(annex_|backstep_|backcast_)') {continue}
        if ($photos.Contains($label) -and $label -notmatch '^(previous|plain|flax|earlier|prior|slope)_' -and $label -notin ($paired+$hillsides)) {
            $photos[$label]=$pic.FullName
        }
    }
}
# Append matched water/road views last. An older session may also have
# supplied a better courtyard angle. It cannot replace a newer coast.
foreach ($i in 0..8) {
    Assert-Record $Harbours "MARK name=harbour_$i feet="
    Assert-Record $Harbours "HARBOUR_WALK id=$i pass=true routes=16/16 probes=[1-9]\d* "
    Assert-Record $Harbours "HARBOUR_WATER id=$i pass=true columns=2401 blocked=0 turn=33/33 "
    Assert-Record $Harbours "HARBOUR id=$i pass=true routes=16/16 water=true"
    Assert-Record $Harbours "MOLE id=$i pass=true deck=[1-9]\d* arches=\d+ lights=\d+ clear=1575 errors=0"
    Assert-Record $Harbours "JETTY id=$i pass=true notices=3 boats=0 post=true "
    Assert-Record $Coasts "LANDING id=$i pass=true .*ground=true wet=false"
}
foreach ($i in 0..10) {
    Assert-Record $Bridges "MAST id=$i pass=true form=\w+ arch=[1-9]\d* depth=\d+ air=(1[6-9]|[2-9]\d) "
}
foreach($name in 'voy_window','voy_estuary','voy_joint'){
    Assert-Record $Coasts "SEA_WINDOW name=$name pass=true opening="
}
Assert-Record $Coasts 'SEA_WINDOW name=voy_joint pass=true opening=-7[.]0 '
Assert-Record $Coasts 'SEA_WINDOW name=voy_joint pass=true opening=7[.]0 '
Assert-Record $Coasts "NET_MODEL states=4 quads=264"
Assert-Record $Coasts "NET_RACK pass=true sites=3 panels=18 posts=6"
Assert-Record $Coasts "NET_DECK pass=true panels=18"
& node "$PSScriptRoot/atelier/MakeNets.cjs" --check
if ($LASTEXITCODE -ne 0) {throw 'Net mesh drift'}
foreach ($i in 1..8) {
    Assert-Record $Shoals "SHOAL id=$i pass=true blocks=[1-9]\d* .*water=true unstable=0 loose=0 hollow=0"
}
foreach ($i in 1..27) {
    Assert-Record $Offing "OFFING id=$i pass=true solid=[1-9]\d* shelf=[1-9]\d* .*water=true .*errors=0"
}
foreach ($route in 'tidings','seatrials','bridges','offing','shoals','capes') {
    $batch=if ($route -eq 'bridges') {$Bridges} elseif ($route -eq 'offing') {$Offing} elseif ($route -eq 'shoals' -or $route -eq 'capes') {$Shoals} else {$Coasts}
    $count=0
    foreach ($row in Get-Content -LiteralPath (Join-Path $PSScriptRoot "$route.tsv") -Encoding UTF8) {
        if ($row -match '^\s*(#|$)') {continue}
        $pose=$row.Trim() -split '\s+'
        if ($pose.Count -ne 10 -or $pose[0] -notmatch '^[a-z0-9_-]+$') {throw "Bad view in $route $row"}
        $count++
        $label=$pose[0]
        Assert-Record $batch "MARK name=$label feet="
        Add-Photo $label $batch
        if ($route -eq 'tidings' -or $label -like 'under_*') {
            Assert-Record $EarlierCoasts "MARK name=$label feet="
            Add-Photo "priortrip_$label" $EarlierCoasts $label
        }
        if ($label -like 'mile_*') {
            Assert-Record $batch "ROAD_NOTE $label "
            Assert-Record $batch "ROAD_NOTE_WIDTH $label widest=[1-9]"
        }
        if ([int]$pose[8] -gt 0) {
            Assert-Record $batch "INPUT view=$label pass=true "
            if ($label -match '^boat_') {
                Assert-Record $batch "BOAT name=$label pass=true .*collision=0 dry=0 submerged=0 lostSeat=0 "
                Assert-Record $batch "ASHORE name=$label .*shift=true"
            } else {
                Assert-Record $batch "WALK name=$label pass=true .*blocked=0 wet=0"
            }
            Add-Photo "$label-end" $batch
        }
    }
    if ($count -ne (@{tidings=81;seatrials=58;bridges=33;offing=54;shoals=24;capes=18})[$route]) {throw "Bad camera count $route $count"}
}
& node "$PSScriptRoot/Coasts.cjs" $output "$scratch/$Coasts.log" "$scratch/$EarlierCoasts.log" "$scratch/$Bridges.log" "$scratch/$Offing.log" "$scratch/$Shoals.log"
if ($LASTEXITCODE -ne 0) {throw 'Water and road cameras do not match'}
Assert-Record $Trek 'TREK pass=true .* wet=0 blocked=0 offFoot=0 .* jumps=0 pictures=25\b'
Assert-Record $Trek 'TREK_DECK gangway=true deck=true bow=true'
& node "$PSScriptRoot/FirstJourney.cjs" $output "$scratch/$Trek.log"
if ($LASTEXITCODE -ne 0) {throw 'Opening journey or route reader failed'}
foreach($frame in [regex]::Matches($reports[$Trek],'TREK_VIEW name=([a-z_]+) xyz=')){
    Add-Photo ("trek_"+$frame.Groups[1].Value) $Trek
}
$manifest = Join-Path $scratch 'photos63.tsv'
$lines = foreach ($name in $photos.Keys) {
    $path = $photos[$name]
    if (!(Test-Path -LiteralPath $path -PathType Leaf)) {throw "Missing $path"}
    $entries += "photos/$name.jpg"
    "$name`t$path"
}
[IO.File]::WriteAllLines($manifest,[string[]]$lines,$utf)
$guideText = Get-Content -LiteralPath (Join-Path $output 'coasts.html') -Raw -Encoding UTF8
$guideData = [regex]::Match($guideText, '(?s)<script type="application/json" id="guide">(.+?)</script>')
if (!$guideData.Success) { throw 'Missing coast guide records' }
$guide = $guideData.Groups[1].Value | ConvertFrom-Json
$thumbKeys = [ordered]@{}
foreach ($frame in $guide.frames) {
    $key = [string]$frame.key
    if ($key -cnotmatch '^[a-z0-9_-]+$' -or !$photos.Contains($key) -or $thumbKeys.Contains($key)) {
        throw "Invalid, duplicate or missing guide photo: $key"
    }
    $thumbKeys[$key] = $true
}
if (!$thumbKeys.Count) { throw 'The coast guide has no frames' }
# An index image can opt in with src="thumb/<key>.jpg" (or srcset).
# Full-resolution links and the main viewer stay in photos/.
$homeText = Get-Content -LiteralPath (Join-Path $output 'index.html') -Raw -Encoding UTF8
foreach ($hit in [regex]::Matches($homeText, '(?:src|srcset)="thumb/([a-z0-9_-]+)\.jpg(?:\s|")')) {
    $key = $hit.Groups[1].Value
    if (!$photos.Contains($key)) { throw "Missing index photo: $key" }
    $thumbKeys[$key] = $true
}
$thumbManifest = Join-Path $scratch 'thumb63.txt'
[IO.File]::WriteAllLines($thumbManifest,[string[]]$thumbKeys.Keys,$utf)
foreach ($key in $thumbKeys.Keys) { $entries += "thumb/$key.jpg" }
& java -Xmx1g -cp $cp cn.crownatlas.AlbumFiles shots $output $manifest $thumbManifest
if ($LASTEXITCODE -ne 0) { throw 'Album export failed' }
$published=@{}
foreach ($item in $entries) { $published[$item]=$true }
foreach ($file in @('index.html','directory.html','cities.html','journey.html','coasts.html','itinerary.html')) {
    $page = Get-Content -LiteralPath (Join-Path $output $file) -Encoding utf8 -Raw
    if ($page -match '@[A-Z_]+@') {throw "Unexpanded template token in $file"}
    foreach ($link in [regex]::Matches($page,'(?:href|src)="([a-zA-Z0-9_./-]+)(?:#[^"]*)?"')) {
        if (!$published[$link.Groups[1].Value]) { throw "Missing static link in $file - $link" }
    }
    foreach ($picture in [regex]::Matches($page,'"((?:photos/)?[a-zA-Z0-9_-]+\.(?:png|jpg))"')) {
        if (!$published[$picture.Groups[1].Value]) {throw "Missing frame in $file - $picture"}
    }
}
& node "$PSScriptRoot/CheckDirectory.cjs" "$output/directory.html" "$output/index.html" --photos
if ($LASTEXITCODE -ne 0) {throw 'Street directory failed'}
foreach ($tool in 'CheckAlbum','CheckJourney') {
    & node "$PSScriptRoot/$tool.cjs" $output
    if ($LASTEXITCODE -ne 0) {throw "Failed $tool"}
}
& node "$PSScriptRoot/CheckItinerary.cjs" "$output/itinerary.html"
if ($LASTEXITCODE -ne 0) {throw 'Map itinerary check failed'}
& node "$PSScriptRoot/verification/CheckShipping.cjs" "$PSScriptRoot/../build/reports/shipping.json" "$output/itinerary.html"
if ($LASTEXITCODE -ne 0) {throw 'Sea chart does not match the map itinerary. Run chartMap shippingChart.'}
& node "$PSScriptRoot/CheckCoasts.cjs" $output
if ($LASTEXITCODE -ne 0) {throw 'Coast guide check failed'}
$files=Join-Path $scratch 'package63.txt'
[IO.File]::WriteAllLines($files,[string[]]$entries,$utf)
& java -Xmx512m -cp $cp cn.crownatlas.AlbumFiles zip $output $files "CrownAtlas-$version.zip"
if ($LASTEXITCODE -ne 0) {throw 'Zip integrity check failed'}
Get-ChildItem -LiteralPath $output -File | Select-Object Name,Length
