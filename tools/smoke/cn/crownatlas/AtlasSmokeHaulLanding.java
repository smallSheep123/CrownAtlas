package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.*;
import static java.lang.Math.*;
import static org.lwjgl.glfw.GLFW.*;

/** One signed departure and one live endpoint. Only the middle of this
 * journey is projected, by AtlasSmokeRejoin on its closed scratch save. */
final class AtlasSmokeHaulLanding {
    private static final HarbourPlan PIER=HarbourPlan.ALL[6];
    private static final String ID="harbour/6";
    private UUID worker;
    private long opening=-1,run,revision=-1,unloadTick=-1,payTick=-1,placed=-1;
    private volatile int departure;
    private volatile boolean unloaded,paid,stored;
    private boolean projected,seenHand,seenLoad,emptyHand;
    private int laden,steps;
    private double prior=Double.NaN,peak;
    private static double u(Wayfarer w){return (w.getX()-PIER.x-.5)*PIER.ux;}
    private static double v(Wayfarer w){return (w.getZ()-PIER.z-.5)*PIER.vz;}

    long departure(ServerPlayer p,Windship ship,ShipRecord v,VoyageBook book){
        if(opening<0)opening=book.coins(p.getUUID());
        check(book.coins(p.getUUID())==opening&&ship.cargo()==v.load,"fare or cargo changed");
        if(v.free())return opening;
        check(v.owns(p)&&v.job==ShipRecord.Job.HAND&&v.course.from()==7&&v.course.to()==6&&v.delivered==0,
                "wrong incoming contract");
        if(!seenHand){
            check(v.stage==ShipRecord.Stage.SIGNED&&v.load==0,"no empty manifest");
            run=v.run;seenHand=true;
        }
        if(v.load==1)seenLoad=true;
        check(v.run==run&&v.load<=1&&!v.onDuty()||v.run==run&&seenLoad&&v.load==1,"invalid cargo");
        departure=v.onDuty()?3:seenLoad?2:1;
        return opening;
    }
    void stage(CompoundTag entry,ShipRecord approach){
        check(!projected&&departure==3&&approach.run==run,"departure or fixture repeated");
        projected=true;
        var before=entry.copy();
        var projectedShip=approach.write();
        for(String key:new String[]{"along","x","z","yaw","speed","rudder","manual","sail","anchor","helm","time"}){
            entry.put(key,projectedShip.get(key).copy());
            before.put(key,entry.get(key).copy());
        }
        var after=new ShipRecord(entry);
        check(before.equals(entry)&&after.run==run&&after.revision==approach.revision&&after.load==1&&
                after.delivered==0&&after.job==ShipRecord.Job.HAND&&after.onDuty()&&after.remaining()>43&&
                after.remaining()<=44,"manifest changed by endpoint fixture");
    }
    boolean sample(ServerPlayer p,Windship ship,ShipRecord v,VoyageBook book){
        var level=p.serverLevel();
        long now=level.getGameTime();
        check(projected&&v.run==run&&ship.cargo()==v.load,"lost fixture cargo or voyage");
        if(worker==null)worker=Wayfarer.stableId(level,ID);
        if(v.free()){
            check(unloaded&&book.contract(p.getUUID())==null&&book.coins(p.getUUID())==opening+7&&
                    v.revision==revision+1&&v.port()==6&&v.load==0&&v.delivered==0,"wages repeated or not paid");
            if(!paid){
                payTick=now;
                check(now-unloadTick<=15,"settlement too late to test early payout");
                log("HAUL_LANDING_PAY elapsed="+(now-unloadTick)+" credit=7 balance="+(opening+7));
                paid=true;
            }
        }else if(v.delivered!=0){
            check(v.stage==ShipRecord.Stage.ARRIVAL&&v.load==0&&v.delivered==1&&v.wage()==7&&
                    book.coins(p.getUUID())==opening,"invalid unload");
            if(!unloaded){
                revision=v.revision;unloadTick=now;unloaded=true;
                log("HAUL_LANDING_UNLOAD worker="+worker+" count=1 wageDue=7");
            }
        }
        if(!(level.getEntity(worker) instanceof Wayfarer w)){
            check(laden==0,"worker lost the parcel");
            return paid;
        }
        check(w.role()==Wayfarer.Role.FOREMAN&&w.isAlive()&&!ship.aboard(w),"wrong foreman");
        double x=u(w),z=v(w);
        if(!unloaded){
            check(!w.hauling(),"inbound parcel before unload");
            return false;
        }
        if(w.hauling()){
            check(paid&&placed<0&&w.getMainHandItem().isEmpty()&&w.onGround()&&!w.isInWaterOrBubble()&&
                    abs(w.getY()-66)<.05&&x>=-28.55&&x<=-23.45&&abs(z-202)<.65,"invalid shore transfer");
            if(laden++==0){
                check(abs(x+24)<.55,"parcel not collected at rail "+x);
                log("HAUL_LANDING_PICK afterPay="+(now-payTick)+" u="+x+" v="+z);
            }
            if(Double.isFinite(prior)){
                peak=max(peak,abs(x-prior));
                if(x<prior-.01)steps++;
            }
            prior=x;
        }else if(laden>0&&placed<0){
            check(abs(x+28)<.50&&abs(z-202)<.55&&abs(w.getY()-66)<.05,"parcel lost en route");
            placed=now;
            log("HAUL_LANDING_STORE u="+x+" v="+z+" laden="+laden+" steps="+steps);
        }
        if(placed>=0&&now-placed>=45){emptyHand=!w.hauling();stored=true;}
        return paid;
    }

    private int tick,last=-25,press=-25,signing,landing;
    private boolean board(Minecraft mc){
        if(mc.screen==null){
            if(tick-press>=20){press=tick;AtlasSmokeMap.key(mc,GLFW_KEY_B);}
            return false;
        }
        check(mc.screen instanceof SailClientPanel&&!mc.isPaused(),"invalid manifest screen");
        return tick-last>=5;
    }
    private boolean click(Minecraft mc,SailOrder action){
        if(!board(mc))return false;
        var screen=mc.screen;
        for(var c:screen.children())if(c instanceof AbstractWidget b&&b.visible&&b.active&&
                b.getMessage().getString().equals(SailText.action(action).getString())){
            int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
            check(b.isMouseOver(x,y)&&screen.mouseClicked(x,y,0),"click failed "+action);
            screen.mouseReleased(x,y,0);last=tick;
            log("HAUL_LANDING_CLICK order="+action+" xy="+x+","+y+" tick="+tick);
            return true;
        }
        return false;
    }
    private static void close(Minecraft mc){
        if(mc.screen instanceof SailClientPanel panel)panel.keyPressed(GLFW_KEY_ESCAPE,0,0);
        check(mc.screen==null,"manifest did not close");
    }
    boolean launch(Minecraft mc,Windship ship){
        check(++tick<250,"cannot sign and load "+signing);
        if(tick<12)return false;
        switch(signing){
            case 0 -> {if(click(mc,HAND))signing++;}
            case 1 -> {if(departure==1&&click(mc,LOAD))signing++;}
            case 2 -> {if(departure==2&&ship.cargo()==1&&click(mc,CAST))signing++;}
            default -> {if(departure==3){close(mc);return true;}}
        }
        return false;
    }
    boolean landing(Minecraft mc,BiPredicate<Minecraft,String> photo){
        check(++tick<1550,"shore handover timeout "+landing+" laden="+laden+" worker="+worker);
        switch(landing){
            case 0 -> {if(board(mc)&&photo.test(mc,"unload"))landing++;}
            case 1 -> {if(click(mc,UNLOAD))landing++;}
            case 2 -> {if(unloaded&&click(mc,SETTLE))landing++;}
            case 3 -> {
                if(paid&&tick-last>=4&&photo.test(mc,"paid")){close(mc);landing++;}
            }
            default -> {
                for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&ID.equals(w.identity())){
                    var p=mc.player;
                    double dx=w.getX()-p.getX(),dz=w.getZ()-p.getZ();
                    float yaw=(float)toDegrees(atan2(-dx,dz));
                    p.setYRot(yaw);p.setYHeadRot(yaw);
                    p.setXRot((float)toDegrees(atan2(p.getEyeY()-w.getY()-1,hypot(dx,dz))));
                    if(landing==4&&w.hauling()&&u(w)<-24.6&&photo.test(mc,"inbound"))landing++;
                    if(landing==5&&!w.hauling()&&abs(u(w)+28)<.6&&photo.test(mc,"stored"))landing++;
                    break;
                }
            }
        }
        return stored&&landing==6;
    }
    void verify(ServerPlayer p){
        boolean pass=stored&&emptyHand&&paid&&steps>=12&&peak>.02&&peak<.5&&landing==6&&
                VoyageBook.get(p.serverLevel()).coins(p.getUUID())==opening+7;
        log("HAUL_LANDING_END endpointOnly=true pass="+pass+" run="+run+" wage=7 worker="+worker+
                " laden="+laden+" steps="+steps+" peak="+peak+" elapsed="+(payTick-unloadTick));
        check(pass,"incomplete incoming freight");
    }
}
