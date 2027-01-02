package cn.crownatlas;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.AtlasSmokeMap.click;
import static cn.crownatlas.AtlasSmokeMap.key;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;

/** Take the paid first coach to Goldvale. Everything after the west
 * stop is on foot, using the same directional needle shown to players. */
final class AtlasSmokeCairn implements AtlasSmokeRegional {
    private static final String ROUTE=AtlasSmokePreflight.CAIRN,NOTE="mile_9681_8928";
    private static final String PIN=ROUTE+"_pin",ASK=ROUTE+"_ask",MAP=ROUTE+"_map",
            ROAD=ROUTE+"_road",SIGN=ROUTE+"_sign";
    private enum Step { RIDE,LAND,WALK,PIN,TALK,ASK,OPEN,MAP,RETRY,REPEAT,ROAD,PHOTO,NEAR,READ }
    private final AtlasSmokeSoutheast first;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final CoachMotion.Stop stop=CoachMotion.station(123,134);
    private volatile Step step=Step.RIDE;
    private volatile BlockPos pin;
    private volatile boolean landed,pinned,board;
    private Vec3 previous;
    private double distance;
    private int age,asked,pixels;
    private boolean cancelled;

    AtlasSmokeCairn(ServerPlayer p){
        check(SurveyMap.pin(p)==null&&!SurveyMap.known(p,11460,7999),"not a fresh map");
        first=new AtlasSmokeSoutheast(p,true);
    }
    @Override public List<String> frames(){
        return Stream.concat(first.frames().stream(),Stream.of(PIN,ASK,MAP,ROAD,SIGN)).toList();
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.RIDE){first.sample(p);return;}
        if(!landed){
            first.verify(p);
            previous=p.position();landed=true;
        }
        var l=p.serverLevel();var b=VoyageBook.get(l);var map=SurveyMap.get(p);
        check(!b.locked()&&b.coins(p.getUUID())==3&&!b.charts(p.getUUID()).any()&&
                !map.locked()&&map.intel()==null&&!SurveyMap.known(p,11460,7999)&&
                !SurveyMap.known(p,11601,7996),"charged for advice or revealed the far road");
        if(pin!=null&&pin.equals(map.pin()))pinned=true;
        check(!pinned||pin.equals(map.pin()),"guide overwrote the server pin");
        var stride=p.position().subtract(previous).horizontalDistance();
        check(p.isAlive()&&!p.getAbilities().mayfly&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.isPassenger()&&!p.isInWall()&&!p.isInWaterOrBubble()&&stride<1.2&&
                abs(previous.y-p.getY())<1.5,"unsafe stride "+p.position()+" from "+previous);
        previous=p.position();distance+=stride;
        if(!board&&hypot(p.getX()-9681.5,p.getZ()-8928.5)<6){
            check(l.hasChunk(9680>>4,8928>>4)&&l.hasChunk(9682>>4,8928>>4),"unloaded post");
            AtlasSmokeRoadNotes.verify(l,NOTE);
            board=true;
        }
    }

    private void next(){step=Step.values()[step.ordinal()+1];age=0;}
    private void mark(Minecraft mc,ChartScreen ui,BiPredicate<Minecraft,String> photo){
        check(ui.source.cairn()==null&&ui.cairnX()<0,"followed without asking");
        if(pin==null){
            for(int dx:new int[]{-18,-23,-14})for(int dz:new int[]{13,-14,18}){
                var at=new BlockPos(9543+dx,0,8926+dz);
                var v=ui.view();double x=v.screenX(at.getX()+.5),y=v.screenY(at.getZ()+.5);
                if(v.contains(x,y)&&ui.destination(x,y)==null&&ui.source.known(at.getX(),at.getZ())){
                    pin=at;click(ui,at,0);return;
                }
            }
            return;
        }
        if(!pinned||!pin.equals(ui.source.pin())||!photo.test(mc,PIN))return;
        log("CAIRN_PIN at="+pin.asLong()+" auto=false silver=3");
        key(mc,GLFW_KEY_M);next();
    }
    private void ask(Minecraft mc,WaystationClient.Desk ui,BiPredicate<Minecraft,String> photo){
        var button=ui.guideRow(134);
        check(ui.offer.from()==123&&ui.offer.to()==134&&ui.offer.cash()==3&&ui.offer.fare()==3&&
                button!=null&&button.active&&ui.ride().active&&ui.newsButton().active&&ui.guideRow(115).active&&
                button!=ui.ride()&&button!=ui.newsButton()&&ChartClient.cairn()==null,"route choice missing");
        if(step==Step.ASK&&!photo.test(mc,ASK))return;
        press(ui,button);
        var turn=ChartClient.cairn();
        check(mc.screen==null&&ChartClient.guide()==null&&turn!=null&&!turn.pastPass()&&
                abs(turn.metres()-2228)<6&&turn.pointer().getX()>=9564,"wrong first bearing "+turn);
        log("CAIRN_ASK count="+(++asked)+" metres="+turn.metres()+" pin="+pin.asLong());
        next();
    }
    private void cancel(Minecraft mc,ChartScreen ui,BiPredicate<Minecraft,String> photo){
        int x=ui.cairnX(),y=ui.view().top()-17;
        check(x>0&&ui.source.cairn()!=null&&pin.equals(ui.source.pin())&&!ui.source.known(11460,7999)&&
                !ui.source.roads().any()&&ui.source.intel()==null,"map changed on asking");
        if(!photo.test(mc,MAP))return;
        check(ui.mouseClicked(x,y,0),"no stop control");ui.mouseReleased(x,y,0);
        check(ui.source.cairn()==null&&ui.cairnX()<0&&pin.equals(ui.source.pin()),"did not cancel");
        log("CAIRN_CANCEL pin="+pin.asLong()+" fog=true news=false");
        cancelled=true;key(mc,GLFW_KEY_M);next();
    }

    // Read the teal needle on the east edge of the captured HUD. The
    // personal pin is behind us and the map itself is still unpurchased.
    private int needle(Minecraft mc){
        var file=mc.gameDirectory.toPath().resolve("screenshots").resolve("atlas-pack_"+AtlasSmokeSeries.photo(ROUTE,ROAD)+".png");
        int w=mc.getWindow().getGuiScaledWidth(),h=mc.getWindow().getGuiScaledHeight();
        int t=mc.player.getActiveEffects().isEmpty()?10:58;
        int span=min(min(132,w/4),min(h/3,(h-32-t)/2))&~1;
        var at=ChartClient.cairn().pointer();
        var edge=PostDirections.edge(span,at.getX()+.5-mc.player.getX(),at.getZ()+.5-mc.player.getZ());
        check(ChartClient.miniMode()==0&&edge!=null&&edge.x()>0,"missing east needle");
        int cx=w-10-span/2+edge.x(),cy=t+span/2+edge.y();
        try(var stream=Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS)){
            var shot=javax.imageio.ImageIO.read(stream);
            check(shot!=null,"empty guide frame");
            double sx=(double)shot.getWidth()/w,sy=(double)shot.getHeight()/h;
            int n=0;
            for(int x=(int)((cx-6)*sx);x<(cx+7)*sx;x++)
                for(int y=(int)((cy-6)*sy);y<(cy+7)*sy;y++){
                    int c=shot.getRGB(x,y);
                    if(abs((c>>16&255)-128)<=4&&abs((c>>8&255)-244)<=4&&abs((c&255)-240)<=4)n++;
                }
            check(n>=3*sx*sy,"invisible pointer "+cx+","+cy+" pixels="+n);
            return n;
        }catch(IOException ex){throw new UncheckedIOException(ex);}
    }
    private void forward(Minecraft mc,double x,double z){
        walk.go(mc,x,z,.4);
        if(mc.options.keyUp.isDown()&&mc.player.horizontalCollision&&mc.player.onGround())mc.options.keyJump.setDown(true);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.RIDE){
            check(ChartClient.cairn()==null,"auto guide on coach");
            if(first.drive(mc,photo))next();
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        var p=mc.player;
        check(++age<(step==Step.WALK?2400:900),"guide timeout "+step+" feet="+p.position());
        if(pinned)check(pin.equals(ChartClient.pin())&&!ChartClient.known(11460,7999)&&
                !ChartClient.roads().any(),"lost personal pin or opened fog");
        switch(step){
            case LAND->{if(landed)next();}
            case WALK->{
                if(hypot(p.getX()-stop.x(),p.getZ()-stop.z())<.55&&p.onGround()){
                    key(mc,GLFW_KEY_M);next();
                }else forward(mc,stop.x(),stop.z());
            }
            case PIN->{if(age>6&&mc.screen instanceof ChartScreen ui)mark(mc,ui,photo);}
            case TALK,RETRY->{
                if(age>15&&AtlasSmokeMarchRide.approach(mc,walk,Waystation.id(123,134))!=null)next();
            }
            case ASK,REPEAT->{if(age>10&&mc.screen instanceof WaystationClient.Desk ui)ask(mc,ui,photo);}
            case OPEN->{if(age>8&&mc.screen==null){key(mc,GLFW_KEY_M);next();}}
            case MAP->{if(age>6&&mc.screen instanceof ChartScreen ui)cancel(mc,ui,photo);}
            case ROAD,NEAR->{
                var turn=ChartClient.cairn();
                check(turn!=null&&!turn.pastPass(),"lost lane at "+p.position());
                if(p.getX()>=(step==Step.ROAD?9605:9681))next();
                else forward(mc,turn.pointer().getX()+.5,turn.pointer().getZ()+.5);
            }
            case PHOTO->{
                if(age>12&&p.onGround()&&photo.test(mc,ROAD)){
                    pixels=needle(mc);
                    log("CAIRN_ROAD pixels="+pixels+" metres="+ChartClient.cairn().metres()+" pin="+pin.asLong());
                    next();
                }
            }
            case READ->{
                if(hypot(p.getX()-9681.5,p.getZ()-8928.5)>4.45){
                    forward(mc,9681.5,8925.5);break;
                }
                if(!walk.face(mc,9681.5,74.5,8928.5)||age<18||!board)break;
                var turn=ChartClient.cairn();
                check(turn!=null&&turn.pointer().getX()>9697&&abs(turn.metres()-2090)<7,
                        "lost bearing at the post "+turn);
                if(!photo.test(mc,SIGN))break;
                AtlasSmokeRoadNotes.width(NOTE);
                return true;
            }
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(landed&&pinned&&cancelled&&asked==2&&pixels>0&&board&&distance>374&&distance<396&&
                p.onGround()&&hypot(p.getX()-9681.5,p.getZ()-8928.5)<6&&pin.equals(SurveyMap.pin(p))&&
                VoyageBook.get(p.serverLevel()).coins(p.getUUID())==3,"incomplete road walk "+distance);
        log("CAIRN_OK pin="+pin.asLong()+" silver=3 coach=1 asks=2 cancelled=true maps=0 fog=true news=false "+
                "walked="+distance+" post=9681,8928 fixture=false");
    }
}
