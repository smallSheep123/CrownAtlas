package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.PostDirections.Place.STABLE;

/** Reuse the M-key pin and the walk to Greenfields' map seller. At the
 * real desk, ask for the north stable instead of choosing a coach stop. */
final class AtlasSmokeAsking implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_asking_pin","regional_asking_menu",
            "regional_asking_guide","regional_asking_arrive");
    private static final BlockPos FLAG=new BlockPos(6,0,68);
    private static final Vec3 POST=new Vec3(3.5,79,-114.5);
    private final AtlasSmokeGuide opening;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner,seller;
    private volatile boolean flagged,spoke,released;
    private volatile int phase;
    private int age,steps;
    private Vec3 last;
    private double walked,atDesk,cleared=-1;
    private boolean pinShot;

    AtlasSmokeAsking(ServerPlayer p){
        opening=new AtlasSmokeGuide(p);
        last=p.position();owner=p.getUUID();
        seller=Wayfarer.stableId(p.serverLevel(),Waystation.id(0,-1));
        check(FirstStop.MAIN.feet().equals(p.blockPosition())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.getInventory().isEmpty(),"unexpected map customer");
    }
    @Override public List<String> frames(){return SHOTS;}
    private void account(ServerPlayer p){
        var book=VoyageBook.get(p.serverLevel());
        check(!book.locked()&&book.coins(owner)==6&&!book.charts(owner).any()&&
                owner.equals(p.getUUID())&&p.getInventory().isEmpty(),"charge, map purchase, or changed customer");
        var pin=SurveyMap.pin(p);
        if(pin!=null||flagged){check(FLAG.equals(pin),"server flag changed");flagged=true;}
    }
    @Override public void sample(ServerPlayer p){
        if(phase==0)opening.sample(p);
        account(p);
        double stride=p.position().subtract(last).horizontalDistance();
        check(p.isAlive()&&!p.isPassenger()&&!p.getAbilities().mayfly&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                stride<1&&(flagged||stride<=.001),"unsafe or discontinuous walk "+p.position());
        last=p.position();walked+=stride;
        if(p.serverLevel().getEntity(seller) instanceof Wayfarer w){
            if(w.speakingTo(p)){spoke=true;atDesk=walked;}
            else if(spoke)released=true;
        }
    }
    private void next(){age=0;phase++;}
    // A selected target alone cannot tell us whether it was drawn. At
    // z=10.5 the stable is almost due north; only the upper bezel counts.
    private static void marker(Minecraft mc,int index,boolean expected){
        var label=AtlasSmokeSeries.photo("regional_asking",SHOTS.get(index));
        var path=mc.gameDirectory.toPath().resolve("screenshots").resolve("atlas-pack_"+label+".png");
        try(var stream=java.nio.file.Files.newInputStream(path,java.nio.file.LinkOption.NOFOLLOW_LINKS)){
            var image=javax.imageio.ImageIO.read(stream);
            check(image!=null,"missing asking frame "+label);
            int width=mc.getWindow().getGuiScaledWidth(),height=mc.getWindow().getGuiScaledHeight();
            int span=Math.min(132,Math.min(width/4,height/3))&~1,mid=width-span/2-10;
            int top=mc.player.getActiveEffects().isEmpty()?10:58;
            double scale=(double)image.getWidth()/width;
            int n=0,north=0;
            for(int y=(int)(top*scale);y<(top+span)*scale;y++)for(int x=(int)((mid-span/2)*scale);x<(mid+span/2)*scale;x++){
                int c=image.getRGB(x,y);
                if(Math.abs((c>>16&255)-128)>2||Math.abs((c>>8&255)-244)>2||Math.abs((c&255)-240)>2)continue;
                n++;
                if(Math.abs(x/scale-mid)<10&&y/scale<top+24)north++;
            }
            log("ASKING_HUD expected="+expected+" pixels="+n+" north="+north);
            check(expected?north>=3*scale*scale:n<3*scale*scale,"wrong minimap direction "+label);
        }catch(java.io.IOException e){throw new IllegalStateException("reading "+label,e);}
    }
    private void observe(Minecraft mc){
        check(pinShot&&flagged&&FLAG.equals(ChartClient.pin())&&!ChartClient.roads().any()&&
                ChartClient.guide()==null,"asked directions replaced the flag or selected a coach");
        var target=ChartClient.asking();
        if(phase<3){check(target==null,"premature stable marker");return;}
        check(mc.screen==null&&ChartClient.miniMode()==0,"desk did not close into the minimap");
        double gap=mc.player.position().distanceTo(POST);
        if(target==null){
            // Rendering and the tick driver may be one walking step apart.
            check(gap<6.35,"guide disappeared early, gap="+gap);
            if(cleared<0){cleared=gap;log("ASKING_CLEARED metres="+gap+" feet="+mc.player.position());}
        }else{
            check(target==STABLE&&cleared<0&&gap>5.65,"wrong or stale direction "+target+" at "+gap);
            steps++;
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        if(phase==0){
            if(mc.screen instanceof WaystationClient.Desk){next();return false;}
            opening.drive(mc,(client,label)->{
                check(label.equals(opening.frames().get(0)),"unexpected coach route frame "+label);
                pinShot=capture.test(client,SHOTS.get(0));return pinShot;
            });
            return false;
        }
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(++age>850)throw new IllegalStateException("asking phase="+phase+" at="+mc.player.position()+
                " menu="+mc.screen+" target="+ChartClient.asking());
        observe(mc);
        switch(phase){
            case 1->{
                if(age<10||!spoke||!(mc.screen instanceof WaystationClient.Desk desk))break;
                var o=desk.offer;
                check(o.from()==0&&o.to()==-1&&seller.equals(o.npc())&&o.cash()==6&&!o.owned()&&desk.map().active&&
                        desk.ride()==null&&desk.places()!=desk.map(),"not the map seller");
                press(desk,desk.places());next();
            }
            case 2->{
                if(age<8||!(mc.screen instanceof WaystationClient.Desk desk))break;
                var row=desk.place(STABLE);
                check(row!=null&&row.visible&&row.active&&row!=desk.map(),"no independent stable row");
                if(capture.test(mc,SHOTS.get(1))){
                    press(desk,row);
                    check(mc.screen==null&&ChartClient.asking()==STABLE,"direction click did not close the desk");
                    log("ASKING_START place=STABLE silver=6 map=false pin=6,68");
                    next();
                }
            }
            case 3->{if(released&&walk.go(mc,.5,45.5,.32))next();}
            case 4->{if(walk.go(mc,.5,10.5,.35))next();}
            case 5->{
                if(age>=8&&walk.face(mc,POST.x,POST.y+1,POST.z)&&capture.test(mc,SHOTS.get(2))){
                    marker(mc,2,true);next();
                }
            }
            case 6->{
                if(walk.go(mc,.5,-113.5,.32)&&mc.player.onGround())next();
                else if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
                    mc.options.keyJump.setDown(true);
            }
            case 7->{
                if(age>14&&cleared>0&&walk.face(mc,3.5,79.8,-115.5)&&capture.test(mc,SHOTS.get(3))){
                    marker(mc,3,false);next();
                }
            }
            case 8->{return age>=8;}
            default->throw new IllegalStateException("unexpected asking phase "+phase);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        account(p);
        check(phase==8&&flagged&&spoke&&released&&steps>650&&cleared>5.6&&cleared<6.35&&
                atDesk>17&&walked-atDesk>150&&p.onGround()&&p.position().distanceTo(POST)<=6,"incomplete stable walk");
        log("REGIONAL_ASKING_OK place=STABLE silver=6 map=false pin=6,68 cleared=true autoClosed=true"+
                " clearedAt="+cleared+" steps="+steps+" walked="+walked+" feet="+p.position());
    }
}
