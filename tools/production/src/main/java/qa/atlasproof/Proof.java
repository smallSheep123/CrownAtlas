package qa.atlasproof;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import java.nio.file.Files;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Mod("atlasproof")
@Mod.EventBusSubscriber(modid="atlasproof",value=Dist.CLIENT)
public class Proof {
    private static final int reel=Integer.getInteger("atlas.postcards",0);
    private static int stage,age;
    private static final boolean SALT=Boolean.getBoolean("atlas.salt");
    private static final boolean REDRIDGE=Boolean.getBoolean("atlas.redridge");
    private static final boolean FARM=Boolean.getBoolean("atlas.farm");
    private static final boolean ROAD=Boolean.getBoolean("atlas.road");
    private static final int COMPANY=Integer.getInteger("atlas.company",0);
    private static final String UPGRADE=System.getProperty("atlas.upgrade","");
    private static String world;
    private static CompletableFuture<String> result;
    private static void verify(boolean v,String message){
        if(!v)throw new IllegalStateException(message);
    }
    private static String key(ServerLevel level, BlockPos p){
        return BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()).toString();
    }
    // Fixed references from the atlas. The proof mod has no compile-time
    // dependency on the map, so it cannot echo a broken generation formula.
    private static void board(ServerLevel level,int x,int y,int z,String name,int distance){
        var p=new BlockPos(x,y,z);
        var entity=level.getBlockEntity(p);
        verify(entity instanceof net.minecraft.world.level.block.entity.SignBlockEntity,"missing notice "+p);
        var sign=(net.minecraft.world.level.block.entity.SignBlockEntity)entity;
        var text=sign.getFrontText();
        verify(sign.isWaxed()&&text.hasGlowingText()&&text.getMessage(1,false).getString().equals(name)
                &&text.getMessage(2,false).getString().equals(distance+"格"),"wrong notice "+p);
    }
    // Independent samples of the four new coastal profiles, from the
    // published JAR. The samples include fittings on two separate islands.
    private static void offshore(ServerLevel level){
        var pile=new BlockPos(-8837,91,-16554);
        var roof=new BlockPos(-16585,81,14377);
        var tackle=new BlockPos(-16584,88,14386);
        var lip=new BlockPos(21611,103,-2078);
        var sill=new BlockPos(12466,85,-1822);
        verify(key(level,pile).equals("minecraft:cobblestone"),"lost cairn "+pile);
        verify(key(level,roof).equals("minecraft:oak_planks")&&key(level,tackle).equals("minecraft:chain"),
                "lost salt hoist "+roof+" "+tackle);
        for(var outcrop:new BlockPos[]{lip,sill}){
            String id=key(level,outcrop);
            verify(id.matches("minecraft:(blackstone|smooth_basalt|basalt)"),"bad lava rock "+outcrop+" "+id);
            for(int y=62;y<=outcrop.getY();y++){
                var here=new BlockPos(outcrop.getX(),y,outcrop.getZ());
                verify(!level.getBlockState(here).isAir()&&level.getFluidState(here).isEmpty(),"floating rock "+here);
            }
        }
        for(int z=-2109;z<=-2081;z++){
            var sea=new BlockPos(21630,63,z);
            verify(level.getFluidState(sea).isSource()&&level.getBlockState(sea.above()).isAir(),"closed breach "+sea);
        }
        System.out.println("ATLAS_PROOF landfall=4 caldera=clear");
    }
    // CheckPassage and Bundle still validate two archived maps. Select
    // their fixtures by the requested version, never by observed geometry.
    private static final boolean OLD_WATER=switch(System.getProperty("atlas.expectedVersion","")){
        case "0.6.3","0.7.0-alpha.36.3" -> true;
        default -> false;
    };
    private static void crossings(ServerLevel level){
        int air=OLD_WATER?16:23;
        // Main openings from the printed route book. Inspect actual runtime
        // blocks without linking to RiverSpan, Surface or Atlas.
        for(var xz:new int[][]{{6344,-3574},{5745,-4845},{6033,-10437},{6686,-13000},
                {5718,2637},{5174,5815},{5491,8311},{5388,10366},{9345,-2232},{13086,-1818},{16444,-1637}}){
            var p=new BlockPos(xz[0],64,xz[1]);
            for(int i=1;i<=4;i++)verify(level.getFluidState(p.below(i)).isSource(),"no draft at "+p);
            for(int i=0;i<air;i++)verify(level.getBlockState(p.above(i)).isAir(),"low beam at "+p);
            int beam=air;
            while(beam<200&&level.getBlockState(p.above(beam)).isAir())beam++;
            verify(beam<200,"missing bridge "+p);
        }
        int nets=0;
        for(int z=-637;z<=-635;z++)for(int y=64;y<=79;y++)
            if(key(level,new BlockPos(2307,y,z)).equals("crownatlas:drying_net"))nets++;
        verify(nets==6,"incomplete net on west shore "+nets);
        System.out.println("ATLAS_PROOF crossings=11 air="+air+" draft=4 netPanels="+nets);
    }
    private static void shoreline(ServerLevel level){
        board(level,37,98,-242,"← 青禾村",146);
        board(level,37,98,-244,"白桦驿 →",492);
        board(level,43,138,-1232,"← 赤脊城",188);
        board(level,43,138,-1230,"白桦驿 →",424);
        board(level,386,80,7,"← 青禾村",283);
        board(level,388,80,7,"苇湾 →",323);
        board(level,4264,180,-5600,"← 高堰城",768);
        board(level,4264,180,-5602,"白尖塔城 →",1268);
        for(var t:new int[][]{{2349,53,1,0},{5005,-3118,0,1},{9341,-485,-1,0},{6565,2338,0,-1},
                {-8857,-14254,0,-1},{3629,-11717,0,-1},{-16384,11952,0,1},{-12290,11955,0,1},{-9696,13322,0,1}}){
            var step=new BlockPos(t[0],64,t[1]);
            verify(key(level,step).equals("minecraft:dark_oak_slab"),"missing landing "+step);
            var launch=step.offset(t[2]*2,0,t[3]*2);
            verify(level.getBlockState(launch).isAir()&&level.getBlockState(launch.above()).isAir()
                    &&level.getFluidState(launch.below()).isSource(),"blocked slip "+launch);
        }
        for(var t:OLD_WATER?new int[][]{{6128,79,-4259},{5868,76,3456},{5868,73,3450},
                {10348,72,-1613},{10354,76,-1613},{10360,72,-1613}}:
                new int[][]{{6141,79,-4260},{5871,76,3456},{5871,73,3450},
                {10354,72,-1626},{10360,76,-1626},{10366,72,-1626}}){
            var pos=new BlockPos(t[0],t[1],t[2]);
            verify(key(level,pos).equals("minecraft:ochre_froglight"),"unlit signal "+pos);
            verify(key(level,pos.above(3)).equals("minecraft:waxed_cut_copper"),"missing lamp cap "+pos);
        }
        System.out.println("ATLAS_PROOF shore boards=8 slips=9 lights=6");
    }
    static String read(ServerLevel level){
        String generator=level.getChunkSource().getGenerator().getClass().getName();
        verify(generator.equals("cn.crownatlas.MapGenerator"),"Unexpected generator "+generator);
        shoreline(level);
        crossings(level);
        offshore(level);
        int signs=0,paving=0,roofs=0;
        for(var pos:new int[][]{{-51,167,-1550},{-134,168,-1555},{-32,163,-1504},{-105,169,-1559},{-101,172,-1577}}){
            String id=key(level,new BlockPos(pos[0],pos[1],pos[2]));
            verify(id.equals("crownatlas:shop_board"),"missing sign at "+pos[0]+" "+pos[2]+" = "+id);
            signs++;
        }
        for(var mark:new int[][]{{-71,152,-1342},{-71,152,-1350},{-71,153,-1359},{-44,159,-1504}}){
            String id=key(level,new BlockPos(mark[0],mark[1],mark[2]));
            System.out.println("ATLAS_PROOF surface "+java.util.Arrays.toString(mark)+" "+id);
            verify(id.startsWith("crownatlas:pave_"),"ungraded approach "+id);
        }
        for(int x=-76;x<=-27;x++)for(int z=-1538;z<=-1337;z++){
            if(z>-1498&&(x> -66||z< -1380))continue;
            var column=level.getChunk(x>>4,z>>4);
            int top=column.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE,x&15,z&15);
            for(int y=top;y>top-4;y--){
                String name=key(level,new BlockPos(x,y,z));
                if(name.startsWith("crownatlas:pave_"))paving++;
                if(name.startsWith("crownatlas:roof_"))roofs++;
            }
        }
        // Two fresh monuments force roadside hint, terrain and tomb painters
        // through the actual production classloader, away from the spawn.
        String well=key(level,new BlockPos(24,99,1535));
        String path=key(level,new BlockPos(-673,90,488));
        verify(well.equals("minecraft:ochre_froglight"),"deep well "+well);
        verify(paving>5&&roofs>5,"insufficient geometry "+paving+" / "+roofs);
        // This spur used to have a solid 20 m wall of earth alongside the
        // crossing. Check the bank, air gap, walkable timber and two lamps.
        var exposed=new BlockPos(-8614,70,-4129);
        verify(level.getBlockState(exposed).isAir(),"filled bridge abutment "+key(level,exposed));
        verify(!level.getBlockState(new BlockPos(-8614,63,-4129)).isAir(),"missing shore");
        String deck=key(level,new BlockPos(-8612,74,-4129));
        verify(deck.equals("minecraft:spruce_planks"),"missing elevated deck "+deck);
        for(var post:new BlockPos[]{new BlockPos(-1162,153,9996),new BlockPos(-2629,200,6663)})
            verify(key(level,post).equals("minecraft:lantern"),"missed junction "+post);
        System.out.println("ATLAS_PROOF banks=clear trestle="+deck+" brackets=2");
        return "preset="+generator+" signs="+signs+" roofs="+roofs+" paving="+paving+" well="+well+" approach="+path;
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if(e.phase!=TickEvent.Phase.END||!Boolean.getBoolean("atlas.proof")||stage==3)return;
        var mc=Minecraft.getInstance();
        try{
            verify(++age<(reel==0?6000:22000),"timeout at "+stage);
            if(age==1||age%70==0)System.out.println("ATLAS_PROOF progress "+age+" stage="+stage+" screen="+(mc.screen!=null?mc.screen.getClass().getName()+" "+mc.screen.getTitle().getString():"none")+" overlay="+mc.getOverlay());
            if(stage==0){
                if(mc.screen instanceof AccessibilityOnboardingScreen&&Files.isRegularFile(mc.gameDirectory.toPath().resolve("proof-only.txt")))mc.setScreen(new TitleScreen());
                if(age<30||!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;
                verify(mc.level==null&&mc.getSingleplayerServer()==null&&mc.getCurrentServer()==null,"existing connection");
                var root=mc.gameDirectory.toPath().toRealPath();
                verify(Files.isRegularFile(root.resolve("proof-only.txt")),"not a QA folder");
                verify(root.getFileName().toString().startsWith("forge-proof-"),"wrong root");
                if(!UPGRADE.isEmpty()){
                    verify(!FARM&&!ROAD&&!SALT&&!REDRIDGE&&COMPANY==0&&reel==0,"upgrade needs a dedicated copy");
                    world=UPGRADE;
                    mc.options.pauseOnLostFocus=false;
                    stage=8;
                    UpgradeProof.open(mc,root,world);
                    return;
                }
                world="JarQA-"+UUID.randomUUID();
                verify(!Files.exists(root.resolve("saves").resolve(world)),"unexpected world");
                boolean survival=FARM||ROAD||COMPANY!=0;
                verify(COMPANY==0||COMPANY==1||COMPANY==3,"unsupported company size");
                verify(!survival||((FARM?1:0)+(ROAD?1:0)+(COMPANY!=0?1:0)==1&&!SALT&&!REDRIDGE&&reel==0),
                        "survival proof needs an independent main world");
                var set=new LevelSettings(world,survival?GameType.SURVIVAL:GameType.ADVENTURE,false,
                        survival?Difficulty.NORMAL:Difficulty.PEACEFUL,false,new GameRules(),WorldDataConfiguration.DEFAULT);
                if(reel!=0)Postcards.init(mc);
                mc.options.pauseOnLostFocus=false;
                stage=1;
                mc.createWorldOpenFlows().createFreshLevel(world,set,new WorldOptions(143748L,false,false),a->{
                    var p=a.registryOrThrow(Registries.WORLD_PRESET).get(ResourceLocation.tryParse(REDRIDGE?"crownatlas:redridge":SALT?"crownatlas:salt":"crownatlas:main"));
                    verify(p!=null,"missing preset");
                    return p.createWorldDimensions();
                });
            }else if(stage==1){
                var host=mc.getSingleplayerServer();
                if(host==null||mc.player==null||mc.level==null||mc.screen!=null)return;
                verify(world.equals(host.getWorldData().getLevelName()),"unexpected world");
                var texture=mc.getResourceManager().getResource(ResourceLocation.tryParse("minecraft:textures/block/bricks.png")).orElseThrow().sourcePackId();
                verify(texture.equals(reel==5?"vanilla":"crownatlas:wayfarer"),"unexpected pack "+texture);
                System.out.println("ATLAS_PROOF client pack="+texture);
                if(reel==5){stage=4;return;}
                var installed=net.minecraftforge.fml.ModList.get().getModContainerById("crownatlas")
                        .orElseThrow().getModInfo().getVersion().toString();
                verify(installed.equals(System.getProperty("atlas.expectedVersion")),"wrong map version "+installed);
                verify(mc.options.renderDistance().get()==12&&mc.options.simulationDistance().get()==6,
                        "expected render distance 12 and simulation distance 6");
                System.out.println("ATLAS_PROOF map="+installed+" seed=143748 render=12 simulation=6");
                if(SALT||REDRIDGE||FARM||ROAD||COMPANY!=0){stage=7;return;}
                stage=2;
                result=CompletableFuture.supplyAsync(()->read(host.overworld()),host);
                // Keep each port on the integrated server's thread. The production
                // probe never teleports or switches game mode to load the quays.
                for(int i=0;i<9;i++){
                    final int id=i;
                    result=result.thenApplyAsync(summary->{
                        HarbourProof.inspect(host.overworld(),id);
                        return summary;
                    },host);
                }
            }else if(stage==8){
                String evidence=UpgradeProof.tick(mc);
                if(evidence==null)return;
                System.out.println("ATLAS_PROOF PASS "+evidence);
                stage=3;
                mc.stop();
            }else if(stage==7){
                String evidence=COMPANY!=0?CompanyProof.tick(mc):ROAD?RoadProof.tick(mc):FARM?FarmProof.tick(mc):REDRIDGE?RedridgeProof.tick(mc):SaltProof.tick(mc);
                if(evidence==null)return;
                System.out.println("ATLAS_PROOF PASS "+evidence);
                stage=3;
                mc.stop();
            }else if(stage==2&&result.isDone()){
                String evidence=result.join();
                System.out.println("ATLAS_PROOF PASS "+evidence);
                if(reel==6){stage=4;return;}
                stage=3;
                mc.stop();
            }else if(stage==4&&Postcards.tick(mc)){
                System.out.println("ATLAS_PROOF PASS POSTCARDS "+reel);
                stage=3;
                mc.stop();
            }
        }catch(Throwable t){
            System.out.println("ATLAS_PROOF FAILED "+t);
            t.printStackTrace();
            stage=3;
            if(mc.level==null||mc.getSingleplayerServer()!=null&&world!=null&&world.equals(mc.getSingleplayerServer().getWorldData().getLevelName()))mc.stop();
        }
    }
}
