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
    private static String world;
    private static CompletableFuture<String> result;
    private static void verify(boolean v,String message){
        if(!v)throw new IllegalStateException(message);
    }
    private static String key(ServerLevel level, BlockPos p){
        return BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()).toString();
    }
    static String read(ServerLevel level){
        String generator=level.getChunkSource().getGenerator().getClass().getName();
        verify(generator.equals("cn.crownatlas.MapGenerator"),"Unexpected generator "+generator);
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
            verify(++age<(reel==0?2500:22000),"timeout at "+stage);
            if(age==1||age%70==0)System.out.println("ATLAS_PROOF progress "+age+" stage="+stage+" screen="+(mc.screen!=null?mc.screen.getClass().getName()+" "+mc.screen.getTitle().getString():"none")+" overlay="+mc.getOverlay());
            if(stage==0){
                if(mc.screen instanceof AccessibilityOnboardingScreen&&Files.isRegularFile(mc.gameDirectory.toPath().resolve("proof-only.txt")))mc.setScreen(new TitleScreen());
                if(age<30||!(mc.screen instanceof TitleScreen)||mc.getOverlay()!=null)return;
                verify(mc.level==null&&mc.getSingleplayerServer()==null&&mc.getCurrentServer()==null,"existing connection");
                var root=mc.gameDirectory.toPath().toRealPath();
                verify(Files.isRegularFile(root.resolve("proof-only.txt")),"not a QA folder");
                verify(root.getFileName().toString().startsWith("forge-proof-"),"wrong root");
                world="JarQA-"+UUID.randomUUID();
                verify(!Files.exists(root.resolve("saves").resolve(world)),"unexpected world");
                var set=new LevelSettings(world,GameType.ADVENTURE,false,Difficulty.PEACEFUL,false,new GameRules(),WorldDataConfiguration.DEFAULT);
                if(reel!=0)Postcards.init(mc);
                mc.options.pauseOnLostFocus=false;
                stage=1;
                mc.createWorldOpenFlows().createFreshLevel(world,set,new WorldOptions(143748L,false,false),a->{
                    var p=a.registryOrThrow(Registries.WORLD_PRESET).get(ResourceLocation.tryParse("crownatlas:main"));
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
                stage=2;
                result=CompletableFuture.supplyAsync(()->read(host.overworld()),host);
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
