package cn.crownatlas;

import java.util.Arrays;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import static cn.crownatlas.StreetLifeRoutes.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** A customer branch of the existing fletcher's walk. One dry workday,
 * one cut shaft fetched from the toolmaker, one finished arrow collected
 * from the fletcher. Hand props only. No stock, drops or player accounts. */
final class CounterErrand {
    static final String TOOLS="stall/2/1",FEATHERS="stall/2/0";
    static final int FORK=6, WOOD=11, ARROW=12;
    static final int OPEN=5000, LAST=8300, STOP=10200;
    private static final int HOLD=43;
    private long day=-1;
    private int joined,delay,blocked;

    // Append without renumbering old homes, tools or night stops. The
    // customer stays on x=-44, one metre outside the shopkeepers' lane.
    // Crossing further north or south would step through a real display.
    static Route branch(Route route){
        var path=Arrays.copyOf(route.stops(),ARROW+1);
        path[6]=new Stop(-40,163,-1542,1);
        path[7]=new Stop(-44,164,-1542,6);
        path[8]=new Stop(-44,163,-1538,7);
        path[9]=new Stop(-44,162,-1534,8);
        path[10]=new Stop(-44,162,-1530,9);
        path[WOOD]=new Stop(-44,162,-1528,10,-90);
        path[ARROW]=new Stop(-44,164,-1547,7,-90);
        return new Route(route.id(),route.role(),path,route.night(),route.outward());
    }
    static boolean shop(int goal){return goal==WOOD||goal==ARROW;}
    static boolean inLane(StreetLife.Resident r){return r.node>=FORK||r.leg>=FORK;}
    static boolean prop(String id){
        return TOOLS.equals(id)||FEATHERS.equals(id)||MarketLife.Job.FLETCHER.id.equals(id);
    }
    boolean due(long time){
        int clock=floorMod(time,24000);
        return clock>=OPEN&&clock<LAST&&floorDiv(time,24000)>day;
    }
    void start(long time){day=floorDiv(time,24000);delay=blocked=joined=0;}
    boolean valid(long time){
        return floorDiv(time,24000)==day&&floorMod(time,24000)>=OPEN&&floorMod(time,24000)<STOP;
    }
    void write(CompoundTag tag){
        if(day>=0)tag.putLong("shaftDay",day);
    }
    void read(CompoundTag tag){
        long n=tag.contains("shaftDay",Tag.TAG_LONG)?tag.getLong("shaftDay"):-1;
        day=n<0||n>Long.MAX_VALUE/24000?-1:n;
    }
    static boolean initial(StreetLife.Resident r,ServerLevel level){
        if(r.order==null||r.node!=r.route.outward()||!r.order.due(level.getDayTime()))return false;
        var district=StreetLife.counters(level);
        if(district==null||district.present(TOOLS)==null||district.present(FEATHERS)==null)return false;
        r.order.start(level.getDayTime());
        return true;
    }
    private static void show(Wayfarer actor,Item item){
        if(!actor.getMainHandItem().is(item))
            actor.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(item));
    }
    private static void turn(Wayfarer actor,Wayfarer other){
        float face=(float)toDegrees(atan2(actor.getX()-other.getX(),other.getZ()-actor.getZ()));
        float yaw=Mth.approachDegrees(actor.getYRot(),face,13);
        actor.setYRot(yaw);actor.setYBodyRot(yaw);actor.setYHeadRot(yaw);
    }
    void cancel(StreetLife.Resident r,Wayfarer buyer){
        joined=delay=blocked=0;
        r.gait.stop(buyer);
        r.goal=0;r.leg=r.node;r.wait=0;r.yielding=false;r.serving=0;
        buyer.setActivity(IDLE);
    }
    // The same walking controls used on narrow piers yield to the player
    // and other pedestrians instead of sidestepping through the counter.
    boolean advance(ServerLevel level,StreetLife.Resident r,Wayfarer buyer,Stop dest,boolean fleeing){
        boolean moving=r.gait.onSteps(level,buyer,new PilgrimWay.Point(dest.x()+.5,dest.z()+.5));
        if(shop(r.goal)&&!fleeing){
            if(buyer.activity()==WALK)blocked=0;
            else if(++blocked>180){cancel(r,buyer);return true;}
            if(buyer.activity()==WALK)show(buyer,r.goal==WOOD?Items.ARROW:Items.STICK);
        }
        return moving;
    }
    void waitAt(ServerLevel level,StreetLife.Resident r,Wayfarer buyer){
        r.gait.stop(buyer);buyer.setActivity(IDLE);
        boolean wood=r.goal==WOOD;
        Item sample=wood?Items.ARROW:Items.STICK,stock=wood?Items.STICK:Items.ARROW;
        if(joined==0){
            float yaw=Mth.approachDegrees(buyer.getYRot(),r.route.stops()[r.goal].facing(),10);
            buyer.setYRot(yaw);buyer.setYBodyRot(yaw);buyer.setYHeadRot(yaw);
        }
        if(++delay>460){cancel(r,buyer);return;}
        if(joined==0&&delay%5!=1)return;
        var district=StreetLife.counters(level);
        var vendor=district==null?null:district.present(wood?TOOLS:FEATHERS);
        var seller=vendor==null?null:vendor.body.get();
        long now=level.getGameTime();
        if(seller==null||seller.isRemoved()||!seller.isAlive()||seller.busy()||
                vendor.node!=vendor.keeper.counter()||vendor.node!=vendor.leg||vendor.node!=vendor.goal||
                vendor.wait<=0||vendor.yielding||vendor.fleeUntil>now||
                !level.isPositionEntityTicking(seller.blockPosition())||
                (seller.activity()!=WORK&&!(joined>0&&seller.activity()==IDLE&&vendor.serving==now))||
                !buyer.onGround()||!seller.onGround()||buyer.distanceToSqr(seller)>1.96||
                seller.getBoundingBox().intersects(buyer.getBoundingBox())||!buyer.hasLineOfSight(seller)){
            if(joined>0)buyer.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
            joined=0;
            return;
        }
        if(joined>0&&(vendor.serving!=now||seller.activity()!=IDLE))joined=0;
        // Keep the stall clock paused for exactly the next tick, refreshed
        // only while both people remain. An interrupted handoff never pins
        // a stall. A completed one leaves a short beat to inspect the goods.
        vendor.serving=now+1;
        vendor.gait.stop(seller);seller.setActivity(IDLE);
        turn(buyer,seller);turn(seller,buyer);
        if(++joined>=9)show(buyer,sample);
        if(joined>=18)show(seller,stock);
        if(joined<HOLD)return;
        show(buyer,stock);show(seller,sample);
        r.serving=vendor.serving=now+13;
        r.goal=wood?ARROW:0;r.wait=0;
        joined=delay=blocked=0;
    }
}
