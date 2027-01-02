package cn.crownatlas;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeMap.click;
import static cn.crownatlas.AtlasSmokeMap.key;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;
import static java.lang.Math.*;

/** Same southbound start, westward strides, field observations and world clock
 * as the dawn fight. Only the map gestures and their evidence are new. */
final class AtlasSmokeWestBearing implements AtlasSmokeRegional {
    private static final String ROUTE=AtlasSmokePreflight.WEST_BEARING;
    private static final List<String> SHOTS=List.of("pin","flags","map","ridge","ranks","clear","arrows","contact","rest")
            .stream().map(s->ROUTE+"_"+s).toList();
    private enum Step { START,PIN,WALK,MAP,CLEAR }
    private final AtlasSmokeWestDawn walk;
    private volatile BlockPos pin;
    private volatile boolean pinned;
    private volatile long now,war;
    private Step step=Step.START;
    private int age,miniPixels,mapPixels;
    private long deadline,arrival;
    private boolean lastApproach,clear;

    AtlasSmokeWestBearing(ServerPlayer p){
        check(SurveyMap.pin(p)==null&&!SurveyMap.known(p,11460,8024),"not a fresh chart");
        walk=new AtlasSmokeWestDawn(p);
    }
    @Override public List<String> frames(){return SHOTS;}
    @Override public void sample(ServerPlayer p){
        walk.sample(p);
        var map=SurveyMap.get(p);
        check(!map.locked()&&map.intel()==null,"unexpected stored news");
        if(pin!=null&&pin.equals(map.pin()))pinned=true;
        check(!pinned||pin.equals(map.pin()),"server overwrote personal pin");
        var f=SandFront.get(p.serverLevel());
        if(f.batch()!=null){
            check(pinned,"left home before saving pin");
            war=f.opened()+SandFront.MUSTER;
        }
        now=p.serverLevel().getGameTime();
    }
    private void open(Minecraft mc,Step next){key(mc,GLFW_KEY_M);step=next;age=0;}
    private void close(Minecraft mc){key(mc,GLFW_KEY_M);step=Step.WALK;age=0;}
    private void pin(Minecraft mc,ChartScreen ui,BiPredicate<Minecraft,String> shot){
        check(ui.dawn()==null&&ui.source.dawn()==null&&war==0,"premature rally");
        if(pin==null){
            for(int dx:new int[]{-18,-23,17,24})for(int dz:new int[]{13,18,-14}){
                var at=new BlockPos(11721+dx,0,8124+dz);
                var v=ui.view();double x=v.screenX(at.getX()+.5),y=v.screenY(at.getZ()+.5);
                if(v.contains(x,y)&&ui.destination(x,y)==null&&ui.source.known(at.getX(),at.getZ())){
                    pin=at;click(ui,at,0);return;
                }
            }
            return;
        }
        if(!pinned||!pin.equals(ui.source.pin())||!shot.test(mc,SHOTS.get(0)))return;
        log("BEARING_PIN pin="+pin.asLong()+" at="+now+" order=false");
        close(mc);
    }
    // Verify the saved frame, not just the state of the map controls.
    static int amber(Minecraft mc,String route,String label,DawnBearing.Mark mark){
        var file=mc.gameDirectory.toPath().resolve("screenshots")
                .resolve("atlas-pack_"+AtlasSmokeSeries.photo(route,label)+".png");
        try(var in=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)){
            var image=javax.imageio.ImageIO.read(in);check(image!=null,"no map frame");
            double sx=(double)image.getWidth()/mc.getWindow().getGuiScaledWidth();
            double sy=(double)image.getHeight()/mc.getWindow().getGuiScaledHeight();
            int pixels=0;
            for(int x=max(0,(int)((mark.x()-6)*sx));x<min(image.getWidth(),(mark.x()+7)*sx);x++)
                for(int y=max(0,(int)((mark.y()-6)*sy));y<min(image.getHeight(),(mark.y()+7)*sy);y++){
                    int c=image.getRGB(x,y);
                    if((c>>16&255)>=251&&abs((c>>8&255)-178)<5&&abs((c&255)-54)<5)pixels++;
                }
            check(pixels>=5*sx*sy,"order hidden on "+label+" at "+mark+" pixels="+pixels);
            return pixels;
        }catch(IOException ex){throw new UncheckedIOException(ex);}
    }
    private int seen(Minecraft mc,String label,DawnBearing.Mark mark,BattleInk.Mark site){
        check(mark!=null&&mark.metres()>=330&&mark.metres()<=345&&
                (mark.edge()==null||mark.edge().x()<0&&mark.edge().y()<0)&&
                (site==null||site.report().site()==BattleSight.SAND)&&!ChartClient.known(11460,8024)&&
                pin.equals(ChartClient.pin()),"distant report, incorrect direction or moved pin "+mark);
        int n=amber(mc,ROUTE,label,mark);
        log("BEARING_SEEN view="+(mc.screen==null?"HUD":"MAP")+" pin="+pin.asLong()+
                " metres="+mark.metres()+" amber="+n+" at="+now+" fog=true");
        return n;
    }
    private void paper(Minecraft mc,ChartScreen ui,BiPredicate<Minecraft,String> shot){
        check(pin.equals(ui.source.pin())&&ui.source.intel()==null,"map replaced pin or revealed unseen intelligence");
        if(step==Step.MAP){
            check(ui.source.dawn()!=null,"order gone before departure");
            var label=SHOTS.get(2);
            if(!shot.test(mc,label))return;
            deadline=ui.source.dawn().until();
            mapPixels=seen(mc,label,ui.dawn(),ui.battle());
        }else{
            check(step==Step.CLEAR&&arrival>0&&ui.source.dawn()==null&&ui.dawn()==null,
                    "order still present at the west camp");
            if(!shot.test(mc,SHOTS.get(5)))return;
            clear=true;
            log("BEARING_CLEAR pin="+pin.asLong()+" at="+now+" hud=false map=false");
        }
        close(mc);
    }
    private boolean scene(Minecraft mc,String dawn,BiPredicate<Minecraft,String> shot){
        String frame=dawn.substring(AtlasSmokePreflight.WEST_DAWN.length()+1);
        String label=ROUTE+"_"+frame;
        if(!shot.test(mc,label))return false;
        if(frame.equals("flags")){
            check(ChartClient.miniMode()==0&&ChartClient.miniDawn()!=null&&ChartClient.miniDawn().edge()!=null,
                    "no westward arrow on mini");
            miniPixels=seen(mc,label,ChartClient.miniDawn(),ChartClient.miniBattle());
            open(mc,Step.MAP);
        }else if(frame.equals("ranks")){
            check(arrival>0&&ChartClient.miniDawn()==null,"stale arrival marker");
            open(mc,Step.CLEAR);
        }
        return true;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(now==0||mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        if(step!=Step.WALK){
            check(++age<180,"map input timed out "+step);
            if(step==Step.START){
                if(age>=14&&ChartClient.range()>0&&mc.player.onGround()){
                    check(ChartClient.miniDawn()==null&&ChartClient.pin()==null,"old map data");
                    open(mc,Step.PIN);
                }
            }else if(age>=6&&mc.screen instanceof ChartScreen ui&&ui.view()!=null){
                if(step==Step.PIN)pin(mc,ui,shot);else paper(mc,ui,shot);
            }
            return false;
        }
        check(pin.equals(ChartClient.pin()),"lost pin on foot");
        if(deadline!=0&&mc.screen==null){
            double d=mc.player.position().subtract(WestRoute.CENTER).horizontalDistance();
            if(d>34&&d<46&&ChartClient.miniDawn()!=null)lastApproach=true;
            if(arrival==0&&d<31&&ChartClient.miniDawn()==null){
                long local=mc.level.getGameTime();
                check(lastApproach&&now<war&&local<deadline,"expired before reaching ridge");
                arrival=now;
                log("BEARING_ARRIVE pin="+pin.asLong()+" at="+now+" war="+war+" metres="+d+
                        " left="+(deadline-local));
            }
            if(arrival>0)check(ChartClient.miniDawn()==null,"reappeared at camp");
        }
        return walk.drive(mc,(m,label)->scene(m,label,shot));
    }
    @Override public void verify(ServerPlayer p){
        walk.verify(p);
        check(pinned&&pin.equals(SurveyMap.pin(p))&&miniPixels>0&&mapPixels>0&&arrival>0&&arrival<war&&clear,
                "missing natural journey or incomplete maps");
        log("REGIONAL_WEST_BEARING_OK pin="+pin.asLong()+" amber="+miniPixels+","+mapPixels+
                " arrival="+arrival+" war="+war+" natural=true");
    }
}
