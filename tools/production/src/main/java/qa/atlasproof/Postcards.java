package qa.atlasproof;
import java.util.*;
import java.util.concurrent.*;
import java.nio.file.Files;
import net.minecraft.client.*;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.Vec3;
import net.minecraft.server.level.ServerLevel;

final class Postcards {
    record Camera(String name,double x,double y,double z,float yaw,float pitch,int hour){}
    private static final Camera[] scenes={
        new Camera("cut115",7592.5,146.125,9065.5,135,37,1780),
        new Camera("ford115",7487.5,144.125,9077.5,-126,24,11400),
        new Camera("ridge39",-12031.5,258.125,11431.5,43,50,2060),
        new Camera("ridge104",3401.5,226.125,-6649.5,114,34,2260),
        new Camera("crest_fir",-826.5,150.125,-6064.5,42,35,1790),
        new Camera("crest_maple",-11539.5,356.125,8240.5,180,54,1790),
        new Camera("cliff119",9681.5,194.125,-10380.5,145,32,2010),
        new Camera("track55",-8633.5,116.125,-3551.5,-49,27,2450),
        new Camera("village0",77.5,149.125,105.5,145,27,1600),
        new Camera("walls_red",-85.5,223.125,-1242.5,180,16,1720),
        new Camera("grain_gate",-12535.5,126.125,11598.5,-86.31f,14,1860),
        new Camera("silver_square",-818.5,152.125,-6044.5,45,32,2250)
    };
    static final Camera[] reel=withOutskirts();
    private static Camera[] withOutskirts(){
        var cameras=new ArrayList<>(Arrays.asList(scenes));
        var ids=new HashSet<Integer>();
        try(var stream=Objects.requireNonNull(Postcards.class.getResourceAsStream("terrain.tsv"))){
            for(String row:new String(stream.readAllBytes(),java.nio.charset.StandardCharsets.UTF_8).lines().toList()){
                if(row.isBlank()||row.startsWith("#"))continue;
                int[] a=Arrays.stream(row.strip().split("\\s+")).mapToInt(Integer::parseInt).toArray();
                if(a.length!=10||!ids.add(a[0]))throw new IllegalArgumentException("Bad camera "+row);
                cameras.add(new Camera("slope_"+a[0],a[1]+.5,a[2]+.125,a[3]+.5,a[4],a[5],a[6]));
            }
        }catch(java.io.IOException error){throw new java.io.UncheckedIOException(error);}
        if(ids.size()!=24)throw new IllegalStateException("Missing city approaches");
        return cameras.toArray(Camera[]::new);
    }
    static int next,age,stable,old=-1;
    static CompletableFuture<Void> positioned;
    static CompletableFuture<String> saved;
    static void init(Minecraft m){
        m.options.renderDistance().set(12);
        m.options.simulationDistance().set(6);
        m.options.cloudStatus().set(CloudStatus.OFF);
        m.options.pauseOnLostFocus=false;
        m.options.tutorialStep=TutorialSteps.NONE;
        m.options.setCameraType(CameraType.FIRST_PERSON);
        m.options.fov().set(70);
        m.options.framerateLimit().set(60);
        org.lwjgl.glfw.GLFW.glfwHideWindow(m.getWindow().getWindow());
    }
    static boolean tick(Minecraft m) throws Exception{
        var server=Objects.requireNonNull(m.getSingleplayerServer());
        if(next>=reel.length)return true;
        if(++age>890)throw new IllegalStateException("timeout at "+next);
        if(m.player==null||m.screen!=null||m.level==null)return false;
        if(next==0&&age<60)return false;
        var c=reel[next];
        if(positioned==null){
            var id=m.player.getUUID();
            m.options.hideGui=true;
            System.out.println("POSTCARD place "+c);
            positioned=CompletableFuture.runAsync(()->{
                ServerLevel world=server.overworld();
                for(var rule:List.of(GameRules.RULE_DAYLIGHT,GameRules.RULE_WEATHER_CYCLE,GameRules.RULE_DOMOBSPAWNING)){
                    world.getGameRules().getRule(rule).set(false,server);
                }
                world.setWeatherParameters(100000,0,false,false);
                world.setDayTime(c.hour);
                var user=Objects.requireNonNull(server.getPlayerList().getPlayer(id));
                user.setGameMode(GameType.CREATIVE);
                user.getAbilities().flying=true;
                user.onUpdateAbilities();
                user.setDeltaMovement(Vec3.ZERO);
                user.teleportTo(world,c.x,c.y,c.z,c.yaw,c.pitch);
                user.resetFallDistance();
            },server);
            return false;
        }
        if(!positioned.isDone())return false;
        positioned.join();
        if(saved!=null){
            if(saved.isDone()){
                saved.join();
                var file=m.gameDirectory.toPath().resolve("screenshots").resolve(c.name+".png");
                if(Files.size(file)<23000)throw new IllegalStateException("small screenshot "+file);
                System.out.println("POSTCARD saved "+c.name+" bytes="+Files.size(file));
                next++;stable=age=0;old=-1;positioned=null;saved=null;
            }
            return false;
        }
        if(age%60==0)System.out.println("POSTCARD check "+next+" xyz="+m.player.position()+" flight="+m.player.getAbilities().flying+" t="+m.level.getDayTime());
        if(m.player.distanceToSqr(c.x,c.y,c.z)>.01||m.level.getDayTime()!=c.hour||!m.player.getAbilities().flying){
            if(age%146==0){positioned=null;stable=0;}
            return false;
        }
        m.player.setYRot(c.yaw);
        m.player.setXRot(c.pitch);
        m.player.setYHeadRot(c.yaw);
        int count=m.levelRenderer.countRenderedChunks(),x=(int)Math.floor(c.x)>>4,z=(int)Math.floor(c.z)>>4;
        int coverage=0;
        for(int i=-10;i<=10;i++)for(int j=-10;j<=10;j++)if(m.level.hasChunk(x+i,z+j))coverage++;
        if(coverage!=441||count==0||Math.abs(count-old)>Math.max(2,count/300))stable=0;
        else stable++;
        old=count;
        if(age%70==0)System.out.println("POSTCARD status "+c.name+" "+coverage+" "+count+" "+stable);
        if(stable<16||age<80||!m.levelRenderer.hasRenderedAllChunks()&&age<360)return false;
        if(m.player.isInWall()||m.player.isUnderWater())throw new IllegalStateException("Occluded "+c);
        System.out.println("POSTCARD camera "+c+" sections="+count+" ready="+coverage);
        var f=new CompletableFuture<String>();
        saved=f;
        Screenshot.grab(m.gameDirectory,c.name+".png",m.getMainRenderTarget(),msg->f.complete(msg.getString()));
        return false;
    }
}
