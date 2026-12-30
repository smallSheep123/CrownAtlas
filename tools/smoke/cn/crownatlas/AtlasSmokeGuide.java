package cn.crownatlas;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;

/** Walk a public route without buying either the map or a ride. Both the
 * personal pin and the temporary directions come from actual GUI clicks. */
final class AtlasSmokeGuide implements AtlasSmokeRegional {
    private static final BlockPos FLAG=new BlockPos(6,0,68);
    private static final List<String> SHOTS=List.of("regional_guide_pin","regional_guide_desk",
            "regional_guide_marked","regional_guide_road","regional_guide_clear","regional_guide_fare");
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final CoachMotion.Service west=CoachMotion.services(0).stream().filter(s->s.to()==5).findFirst().orElseThrow();
    private final UUID mapSeller,driver;
    private final Routes.Town stone=RoadCharts.town(5);
    private Vec3 last;
    private double walked,deskWalk,peak,clearedAt=-1;
    private volatile boolean pinned,sellerSeen,sellerFree,driverSeen,driverFree;
    private int phase,age,steps;

    AtlasSmokeGuide(ServerPlayer p){
        last=p.position();
        mapSeller=Wayfarer.stableId(p.serverLevel(),Waystation.id(0,-1));
        driver=Wayfarer.stableId(p.serverLevel(),Waystation.id(0,5));
        check(west.from()==0&&west.dir()==Routes.W&&Waystation.fare(0,5)==2&&
                SurveyMap.pin(p)==null,"wrong starting route");
    }
    @Override public List<String> frames(){return SHOTS;}
    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();
        var book=VoyageBook.get(l);
        var id=p.getUUID();
        check(p.isAlive()&&!p.isPassenger()&&!p.getAbilities().mayfly&&!p.isInWall()&&!p.isInWaterOrBubble(),
                "unsafe west walk "+p.position());
        check(!book.locked()&&book.coins(id)==6&&!book.charts(id).any(),"a free direction changed the purse or charts");
        check(!SurveyMap.known(p,stone.x(),stone.z()),"Stonepine terrain disclosed");
        var pin=SurveyMap.pin(p);
        if(pinned||pin!=null){
            check(FLAG.equals(pin),"server pin changed "+pin);
            pinned=true;
        }
        double stride=p.position().subtract(last).horizontalDistance();
        check(stride<1&&(pinned||stride<=.001),"unexpected movement "+stride);
        last=p.position();
        walked+=stride;
        peak=max(peak,stride);
        if(l.getEntity(mapSeller) instanceof Wayfarer seller){
            if(seller.speakingTo(p)){
                sellerSeen=true;
                deskWalk=walked;
            }else if(sellerSeen)sellerFree=true;
        }
        if(l.getEntity(driver) instanceof Wayfarer w){
            if(w.speakingTo(p))driverSeen=true;
            else if(driverSeen)driverFree=true;
        }
    }
    private static Wayfarer actor(Minecraft mc,UUID id){
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&id.equals(w.getUUID()))return w;
        return null;
    }
    private boolean look(Minecraft mc,Wayfarer w){
        return w!=null&&walk.face(mc,w.getX(),w.getY()+1.3,w.getZ())&&mc.player.hasLineOfSight(w);
    }
    private boolean talk(Minecraft mc,UUID id){
        var w=actor(mc,id);
        if(w==null)return false;
        if(w.distanceToSqr(mc.player)>7.6){walk.go(mc,w.getX(),w.getZ(),2.2);return false;}
        if(!look(mc,w)||!(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=w)return false;
        check(mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction(),"no answer");
        return true;
    }
    private static void button(WaystationClient.Desk desk,Button b,boolean click){
        check(b!=null&&b.active&&b.visible,"missing active button");
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(b.getX()>=0&&b.getY()>=0&&b.getX()+b.getWidth()<=desk.width&&
                b.getY()+b.getHeight()<=desk.height&&desk.getChildAt(x,y).orElse(null)==b,"covered button");
        if(click){
            check(desk.mouseClicked(x,y,0),"unhandled station row");
            desk.mouseReleased(x,y,0);
        }
    }
    private void next(){phase++;age=0;}
    // Check the saved frame as well as the active service. A correct route
    // hidden behind the paper or drawn off the minimap would not be useful.
    private static void canopy(Minecraft mc,int shot,boolean expected){
        var label=AtlasSmokeSeries.photo("regional_guide",SHOTS.get(shot));
        var path=mc.gameDirectory.toPath().resolve("screenshots").resolve("atlas-pack_"+label+".png");
        try(var stream=Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS)){
            var image=javax.imageio.ImageIO.read(stream);
            check(image!=null,"unreadable minimap "+label);
            int n=0,w=image.getWidth(),h=image.getHeight();
            for(int y=0;y<h*2/5;y++)for(int x=w*7/10;x<w;x++){
                int rgb=image.getRGB(x,y);
                if(abs((rgb>>16&255)-128)<=2&&abs((rgb>>8&255)-244)<=2&&abs((rgb&255)-240)<=2)n++;
            }
            double scale=(double)w/mc.getWindow().getGuiScaledWidth();
            log("GUIDE_CANOPY label="+label+" pixels="+n);
            check((n>=10*scale*scale)==expected,"wrong minimap canopy "+label+" pixels="+n);
        }catch(IOException e){throw new IllegalStateException("reading "+label,e);}
    }
    private void observe(Minecraft mc,double gap){
        var guide=ChartClient.guide();
        check(pinned&&FLAG.equals(ChartClient.pin())&&!ChartClient.roads().any()&&
                !ChartClient.known(stone.x(),stone.z()),"directions overwrote player map");
        if(phase<6){check(guide==null,"premature station guide");return;}
        if(guide==null){
            check(gap<6.51,"lost directions "+gap+" m from station");
            if(clearedAt<0){
                clearedAt=gap;
                log("GUIDE_CLEARED metres="+gap+" pin="+ChartClient.pin());
            }
        }else{
            // The HUD and this observer can be one client tick apart.
            check(clearedAt<0&&gap>5.95&&west.equals(guide)&&ChartClient.miniMode()==0,
                    "stale or wrong station "+guide+" at "+gap);
            if(mc.screen==null)steps++;
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);
        mc.options.hideGui=false;
        var p=mc.player;
        var s=west.stop();
        double gap=sqrt(p.distanceToSqr(s.x(),s.y(),s.z()));
        if(++age>750)throw new IllegalStateException("guide phase="+phase+" feet="+p.position()+
                " menu="+mc.screen+" goal="+ChartClient.guide()+" pin="+ChartClient.pin()+" hit="+mc.hitResult);
        if(phase>=3)observe(mc,gap);
        switch(phase){
            case 0->{
                if(age<15||!ChartClient.known(FLAG.getX(),FLAG.getZ()))break;
                check(ChartClient.pin()==null&&ChartClient.guide()==null,"old client marks");
                AtlasSmokeMap.key(mc,GLFW_KEY_M);next();
            }
            case 1->{
                if(age>6&&mc.screen instanceof ChartScreen map){AtlasSmokeMap.click(map,FLAG,0);next();}
            }
            case 2->{
                if(!pinned||age<8||!FLAG.equals(ChartClient.pin()))break;
                if(shot.test(mc,SHOTS.get(0))){AtlasSmokeMap.key(mc,GLFW_KEY_M);next();}
            }
            case 3->{if(walk.go(mc,.5,45.5,.33))next();}
            case 4->{if(talk(mc,mapSeller))next();}
            case 5->{
                if(!(mc.screen instanceof WaystationClient.Desk desk)||!sellerSeen||age<10)break;
                var o=desk.offer;
                check(o.from()==0&&o.to()==-1&&o.npc().equals(mapSeller)&&o.cash()==6&&!o.owned()&&
                        desk.ride()==null&&desk.map().active,"wrong seller");
                var westRow=desk.guideRow(5);
                button(desk,desk.guideRow(1),false);
                check(westRow!=desk.guideRow(1)&&westRow!=desk.map(),"west row is not independent");
                if(shot.test(mc,SHOTS.get(1))){button(desk,westRow,true);next();}
            }
            case 6->{
                if(mc.screen instanceof WaystationClient.Desk desk&&age>3)desk.onClose();
                if(mc.screen==null&&sellerFree&&age>16&&shot.test(mc,SHOTS.get(2))){canopy(mc,2,true);next();}
            }
            case 7->{if(walk.go(mc,.5,45.5,.32))next();}
            case 8->{if(walk.go(mc,.5,.5,.35))next();}
            case 9->{
                walk.go(mc,s.x(),s.z(),.32);
                if(gap<48&&shot.test(mc,SHOTS.get(3))){canopy(mc,3,true);next();}
            }
            case 10->{if(walk.go(mc,s.x(),s.z(),.32)&&p.onGround())next();}
            case 11->{
                if(age>8&&look(mc,actor(mc,driver))&&shot.test(mc,SHOTS.get(4))){canopy(mc,4,false);next();}
            }
            case 12->{if(talk(mc,driver))next();}
            case 13->{
                if(!(mc.screen instanceof WaystationClient.Desk desk)||!driverSeen||age<12)break;
                var o=desk.offer;
                check(o.from()==0&&o.to()==5&&o.npc().equals(driver)&&o.fare()==2&&o.cash()==6&&
                        !o.owned()&&!o.busy()&&desk.map().active,"wrong Stonepine quote "+o);
                button(desk,desk.ride(),false);
                if(shot.test(mc,SHOTS.get(5))){desk.onClose();next();}
            }
            case 14->{return age>10&&mc.screen==null&&driverFree;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(phase==14&&steps>650&&deskWalk>17&&walked-deskWalk>162&&walked>182&&
                clearedAt>5.95&&clearedAt<6.51&&sellerFree&&driverFree&&p.onGround()&&
                FLAG.equals(SurveyMap.pin(p)),"incomplete guide "+walked+" from desk="+deskWalk+" clear="+clearedAt);
        log("REGIONAL_GUIDE_OK from=0 to=5 fare=2 silver=6 bought=false privatePin=true fog=true guidedTicks="+
                steps+" clearedAt="+clearedAt+" walkFromDesk="+(walked-deskWalk)+" walked="+walked+" peak="+peak);
    }
}
