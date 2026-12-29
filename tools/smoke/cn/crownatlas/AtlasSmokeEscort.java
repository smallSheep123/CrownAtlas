package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortCourse.Phase.*;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.*;

/** Guard passage via the live board. Only the hooks variant steps in
 * to work the rail, using normal walking and the bound use key. */
final class AtlasSmokeEscort {
    static boolean matches(String name){return name.equals("voyage_escort")||name.equals("voyage_recall")||
            name.equals("voyage_hooks")||name.equals("voyage_rails");}
    private final AtlasSmokeHooks hooks;
    private record Read(UUID hull,UUID partner,EscortCourse.Phase phase,Vec3 pos,int elapsed){}
    private volatile Read read;
    private final boolean recall;
    private volatile boolean requested,called;
    private int serverFrames,phaseAge,seen,clearTicks,legacy;
    private double initial,ending,gap=100,maxMove,bodyError;
    private Read last;
    private int tick,keyAt=-100,clickedAt,panelAge,first,visible,clientClear,photos,viewMask,openCount,late;
    private Vec3 previous;
    private double maxStride,clientError,clientLag,clientGap=100;
    private String picture;
    private boolean gotHull,gotRider,boardShot,recallShot,clearShot;
    AtlasSmokeEscort(String mode){
        recall=mode.equals("voyage_recall");
        hooks=mode.equals("voyage_rails")?new AtlasSmokeRails():mode.equals("voyage_hooks")?new AtlasSmokeHooks():null;
    }
    void used(){if(hooks!=null)hooks.used();}
    String prefix(){return hooks instanceof AtlasSmokeRails?"rails_":hooks!=null?"hooks_":recall?"recall_":"escort_";}
    boolean stepBack(){return recall&&read!=null&&read.elapsed>45&&read.elapsed<175&&!called;}
    private static double clearance(Windship ship,EscortBoat b){
        var host=new SailingLane.Pose(ship.getX(),ship.getZ(),ship.getYRot(),false);
        return EscortCourse.separation(host,new EscortCourse.Pose(b.getX(),b.getZ(),b.getYRot(),BEAM));
    }
    private static double station(EscortBoat b,Wayfarer w){
        var f=b.frame();
        return max(abs(w.getY()-EscortCourse.DECK),hypot(f.u(w.getX(),w.getZ())+b.side()*.52,
                f.v(w.getX(),w.getZ())-1.2));
    }
    void sample(ServerPlayer player,Windship ship,ShipRecord v,long coins,int crew){
        var level=player.serverLevel();
        check(v.owns(player)&&v.job==ShipRecord.Job.WATCH&&v.load==0&&VoyageBook.get(level).coins(player.getUUID())==coins,
                "guard manifest changed");
        var e=v.escort;
        if(hooks!=null)hooks.sample(player,ship,v);
        else check(v.guard.wage()==0,"observer received rail pay");
        if(!e.active()){
            if(last==null)return;
            if(++clearTicks==1){
                ending=v.course.progress();
                log("ESCORT_OFF at="+ending+" phase="+last.phase+" elapsed="+last.elapsed);
            }
            check(e.boat()==null&&e.rival()==null&&level.getEntity(last.hull)==null&&level.getEntity(last.partner)==null,
                    "retired actors retained");
            if(v.training()&&crew==5)legacy++;
            read=null;
            return;
        }
        check(requested&&clearTicks==0&&!v.training()&&crew==4,"unexpected side boat or duel overlap");
        var b=e.boat();var w=e.rival();
        check(b!=null&&w!=null&&b.level()==level&&w.level()==level&&!b.isRemoved()&&w.isAlive()&&
                w.getVehicle()==b&&b.getPassengers().size()==1&&w.role()==Wayfarer.Role.RAIDER&&
                w.identity().startsWith("deck/escort/")&&w.isInvulnerable()&&!ship.aboard(w),"missing or wrong rider");
        check(level.getEntity(b.getUUID())==b&&level.getEntity(w.getUUID())==w,"hidden skiff on server");
        if(serverFrames%20==0){
            var area=ship.getBoundingBox().inflate(65);
            check(level.getEntitiesOfClass(EscortBoat.class,area).size()==1&&
                    level.getEntitiesOfClass(Wayfarer.class,area,a->a.identity().startsWith("deck/escort/")).size()==1,
                    "duplicate escort");
        }
        var phase=e.phase();
        if(last==null){
            initial=v.course.progress();
            var f=ship.frame();
            double u=f.u(player.getX(),player.getZ()),z=f.v(player.getX(),player.getZ());
            check(phase==OVERTAKE&&hypot(u,z-8)<2.75,"not at lookout on entry u="+u+" v="+z);
        }else{
            check(last.hull.equals(b.getUUID())&&last.partner.equals(w.getUUID()),"actor identity changed");
            maxMove=max(maxMove,last.pos.distanceTo(b.position()));
            check(phase==last.phase||phase.ordinal()==last.phase.ordinal()+1||called&&phase==RETIRE,
                    "discontinuous phase "+phase);
        }
        gap=min(gap,clearance(ship,b));bodyError=max(bodyError,station(b,w));
        check(gap>=EscortCourse.GAP-.01&&bodyError<.001&&maxMove<.93,"boat contact, jump or detached rider");
        seen|=1<<phase.ordinal();
        if(last==null||phase!=last.phase)phaseAge=0;
        if(++phaseAge==1||phaseAge%80==0)log("ESCORT_POSE t="+serverFrames+" m="+v.course.progress()+
                " stage="+phase+" side="+b.side()+" yaw="+b.getYRot()+" xyz="+b.position()+
                " feet="+w.position()+" gap="+clearance(ship,b)+" hp="+player.getHealth());
        read=last=new Read(b.getUUID(),w.getUUID(),phase,b.position(),++serverFrames);
    }
    private boolean choose(Minecraft mc,SailOrder op,BiPredicate<Minecraft,String> photo){
        if(mc.screen==null){
            panelAge=0;
            if(tick-keyAt>=24){
                AtlasSmokeMap.key(mc,GLFW_KEY_B);
                openCount++;keyAt=tick;
            }
            return false;
        }
        check(mc.screen instanceof SailClientPanel&&!mc.screen.isPauseScreen(),"not the live sailing board");
        if(++panelAge<5)return false;
        var panel=mc.screen;
        var label=SailText.action(op);
        for(var child:panel.children())if(child instanceof AbstractWidget button&&button.visible&&button.active&&
                button.getMessage().getString().equals(label.getString())){
            int x=button.getX()+button.getWidth()/2,y=button.getY()+button.getHeight()/2;
            check(x>=0&&y>=0&&x<panel.width&&y<panel.height&&button.isMouseOver(x,y),"off-screen offer "+op);
            boolean start=op==SailOrder.ESCORT;
            if(!(start?boardShot:recallShot)){
                if(!photo.test(mc,start?"offer":"recall"))return false;
                if(start)boardShot=true;else recallShot=true;
            }
            if(start)requested=true;else called=true;
            check(panel.mouseClicked(x,y,0),"button rejected "+op);
            panel.mouseReleased(x,y,0);
            log("ESCORT_CLICK action="+op+" screen="+panel.width+"x"+panel.height+" button="+x+","+y+" tick="+tick);
            if(mc.screen==panel)panel.keyPressed(GLFW_KEY_ESCAPE,0,0);
            clickedAt=tick;
            return true;
        }
        if(panelAge>32){
            panel.keyPressed(GLFW_KEY_ESCAPE,0,0);
            keyAt=tick;
        }
        return false;
    }
    private void inspect(Minecraft mc,Windship ship,Read state,EscortBoat boat,Wayfarer rival,boolean moving){
        if(first==0)first=tick;
        check(mc.player.onGround()&&ship.aboard(mc.player)&&abs(mc.player.getY()-67)<.02,"unsupported observer");
        if(boat==null||rival==null||rival.getVehicle()!=boat){
            check(tick-first<18&&!gotRider||state.phase==RETIRE&&++late<=3,"missing client escort");
            return;
        }
        check(boat.getUUID().equals(state.hull)&&rival.getUUID().equals(state.partner)&&boat.getPassengers().size()==1&&
                rival.role()==Wayfarer.Role.RAIDER&&boat.missedFrames()==0,"mismatched or discontinuous client actor");
        gotHull=gotRider=true;visible++;
        if(previous!=null)maxStride=max(maxStride,previous.distanceTo(boat.position()));
        previous=boat.position();
        clientLag=max(clientLag,previous.distanceTo(state.pos));
        clientGap=min(clientGap,clearance(ship,boat));
        if(visible>4)clientError=max(clientError,station(boat,rival));
        check(maxStride<=1.02&&clientError<.12&&clientLag<6&&clientGap>.8,"client skiff geometry step="+
                maxStride+" lag="+clientLag+" error="+clientError+" gap="+clientGap);
        if(!moving){
            var p=mc.player;
            double dx=boat.getX()-p.getX(),dz=boat.getZ()-p.getZ();
            float yaw=(float)toDegrees(atan2(-dx,dz));
            p.setYRot(yaw);p.setYHeadRot(yaw);
            p.setXRot((float)toDegrees(atan2(p.getEyeY()-boat.getY()-1.05,hypot(dx,dz))));
        }
    }
    boolean drive(Minecraft mc,Windship ship,VesselCourse course,boolean moving,AtlasSmokeHooks.Walker walk,
                  BiPredicate<Minecraft,String> photo){
        tick++;
        var state=read;
        EscortBoat b=null;Wayfarer rival=null;
        for(var actor:mc.level.entitiesForRendering()){
            if(actor instanceof EscortBoat boat){check(b==null,"second skiff");b=boat;}
            if(actor instanceof Wayfarer w&&w.identity().startsWith("deck/escort/")){
                check(rival==null,"second raider");rival=w;
            }
        }
        if(state==null&&first==0){
            check(b==null||requested,"unrequested cutter visible");
            if(course.progress()<325)return false;
            if(!requested)choose(mc,SailOrder.ESCORT,photo);
            else check(tick-clickedAt<60,"no accepted guard exercise");
            return false;
        }
        if(state==null){
            if(b!=null||rival!=null){check(clientClear==0,"reappearing actor");return false;}
            check(mc.screen==null,"board still open");
            if(++clientClear<24)return false;
            if(!clearShot)clearShot=photo.test(mc,"clear");
            return clearShot;
        }
        inspect(mc,ship,state,b,rival,moving);
        if(recall&&!called&&state.elapsed>=190){
            if(choose(mc,SailOrder.RECALL,photo))check(hypot(ship.frame().u(mc.player.getX(),mc.player.getZ()),
                    ship.frame().v(mc.player.getX(),mc.player.getZ())-8)>4,"still at lookout");
            return false;
        }
        if(called&&state.phase!=RETIRE)check(tick-clickedAt<36,"recall rejected");
        int bit=1<<state.phase.ordinal();
        if(hooks!=null&&state.phase==BEAM){
            if(b!=null&&hooks.beam(mc,ship,b.side(),walk,photo)&&(viewMask&bit)==0){photos++;viewMask|=bit;}
            return false;
        }
        if(hooks instanceof AtlasSmokeRails rails&&state.phase==BREAK&&!rails.home(mc,walk,photo))return false;
        if(visible>12&&!moving&&b!=null&&rival!=null&&(viewMask&bit)==0&&mc.screen==null){
            if(picture==null)picture=state.phase.name().toLowerCase(java.util.Locale.ROOT);
            if(photo.test(mc,picture)){picture=null;photos++;viewMask|=bit;}
        }
        return false;
    }
    boolean verify(ServerPlayer p,ShipRecord v){
        int all=recall?(1<<OVERTAKE.ordinal())|(1<<RETIRE.ordinal()):62;
        boolean pass=initial>=325&&ending>initial+100&&gotHull&&gotRider&&requested&&boardShot&&openCount>0&&clearTicks>20&&
                clientClear>=24&&clearShot&&visible>=serverFrames-30&&legacy>0&&!v.training()&&!v.drillPassed&&
                (viewMask&all)==all&&(seen&all)==all&&v.escort.phase()==IDLE&&
                p.serverLevel().getEntity(last.hull)==null&&p.serverLevel().getEntity(last.partner)==null&&
                (recall?serverFrames<430&&called&&recallShot:serverFrames>=570&&!called);
        if(hooks!=null)pass&=hooks.verify(v);
        log("ESCORT_END pass="+pass+" recall="+recall+" activeTicks="+serverFrames+" visible="+visible+
                " metres="+(ending-initial)+" gap="+gap+" clientGap="+clientGap+" step="+maxMove+" clientStep="+maxStride+
                " feet="+bodyError+" clientFeet="+clientError+" lag="+clientLag+" legacy="+legacy+
                " cleared="+clearTicks+" screens="+openCount+" stages="+seen+" shots="+photos+" hp="+p.getHealth());
        return pass;
    }
}
