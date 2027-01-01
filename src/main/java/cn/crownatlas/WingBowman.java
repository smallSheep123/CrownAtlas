package cn.crownatlas;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** One bow station with hull-relative feet. The passage controller owns
 * shots and damage. The Cape practice crew remains unpickable. */
final class WingBowman {
    private static final String PREFIX="deck/cape-bow/";
    static final double U=3.1,V=3.1,NOCK=3.72,HEIGHT=1.52;
    static final int STEPS=16,LIFT=8;
    private Windship wing;
    private Wayfarer actor;
    private int side,steps,draw;
    static boolean is(String id){return id.startsWith(PREFIX)||RiverDuel.foe(id);}
    static String id(UUID hull,int lane){
        if(hull==null||DeckArrow.bit(lane)==0)throw new IllegalArgumentException("bow station");
        return PREFIX+hull+"/"+lane;
    }
    static double u(int side,int steps){return side*(U-1.40*steps/STEPS);}
    static double v(int steps){return V+.48*steps/STEPS;}
    static int step(int current,boolean retiring,boolean underway){
        if(!underway)return current;
        return retiring?Math.min(STEPS,current+1):Math.max(0,current-1);
    }
    static Vec3 point(ShipFrame f,double height,int side){
        return new Vec3(f.wx(side*NOCK,V),height+HEIGHT,f.wz(side*NOCK,V));
    }
    static Wayfarer.Activity action(int phase){
        return switch(phase){
            case 0->Wayfarer.Activity.GUARD;
            case 1->Wayfarer.Activity.WINDUP;
            case 2->Wayfarer.Activity.OPENING;
            case 3->Wayfarer.Activity.REST;
            default->throw new IllegalArgumentException("bow phase");
        };
    }
    record Arms(float raised,float pulled,float release,float stride){}
    private static float ease(float t){
        t=Math.max(0,Math.min(1,t));
        return t*t*(3-2*t);
    }
    static Arms arms(Wayfarer.Activity activity,float age){
        return switch(activity){
            case WINDUP->new Arms(ease(age/LIFT),ease((age-LIFT)/20f),0,0);
            case OPENING->new Arms(1-ease((age-2)/8),1-ease(age/3),
                    ease(age/2)*(1-ease((age-2)/7)),0);
            case REST->new Arms(0,0,0,age>=STEPS?0:(float)Math.sin(age*Math.PI/8));
            default->new Arms(0,0,0,0);
        };
    }

    void pose(ServerLevel l,Windship ship,int lane,int phase){
        pose(l,ship,lane,phase,false);
    }
    void raider(ServerLevel l,Windship ship,int lane,int phase){
        place(l,ship,lane,phase,true,true);
    }
    void pose(ServerLevel l,Windship ship,int lane,int phase,boolean hostile){
        place(l,ship,lane,phase,hostile,false);
    }
    private void place(ServerLevel l,Windship ship,int lane,int phase,boolean hostile,boolean offshore){
        if(ship==null||l==null||ship.level()!=l||ship.isRemoved()||DeckArrow.bit(lane)==0||
                ship.wingLane()!=lane||phase<0||phase>3){clear();return;}
        if(wing!=ship||actor!=null&&(!actor.isAlive()||RiverDuel.foe(actor.identity())!=hostile||
                CapeRaid.foe(actor.identity())!=offshore))clear();
        var f=ship.frame();
        boolean fresh=actor==null;
        if(fresh){
            var name=offshore?CapeRaid.id(ship.getUUID()):hostile?RiverDuel.id(ship.getUUID()):id(ship.getUUID(),lane);
            var existing=l.getEntity(Wayfarer.stableId(l,name));
            if(existing!=null){
                if(!(existing instanceof Wayfarer w)||!w.isAlive()||!name.equals(w.identity()))return;
                actor=w;
            }else actor=Wayfarer.create(l,hostile?Wayfarer.Role.RAIDER:Wayfarer.Role.WATCH,name);
            wing=ship;
            side=DeckArrow.side(lane);
            steps=phase==3?STEPS:0;
            actor.setNoAi(true);actor.setNoGravity(true);actor.noPhysics=true;
            actor.setSilent(true);actor.setInvulnerable(!hostile);
            actor.moveTo(f.wx(u(side,steps),v(steps)),ship.getY(),f.wz(u(side,steps),v(steps)),
                    ship.getYRot()-90*side,0);
            if(existing==null&&!l.addFreshEntity(actor)){clear();return;}
        }
        boolean underway=ship.lakeUnderWay();
        steps=step(steps,phase==3,underway);
        double a=u(side,steps),b=v(steps);
        actor.deckFoot(ship,a,b);
        actor.setPos(f.wx(a,b),ship.getY(),f.wz(a,b));
        actor.setDeltaMovement(Vec3.ZERO);
        float yaw=ship.getYRot()-side*(90-26f*steps/STEPS);
        actor.setYRot(yaw);actor.setYBodyRot(yaw);actor.setYHeadRot(yaw);
        actor.setXRot(phase==3?9:phase==0?3:0);
        if(phase!=1){
            draw=0;
            // stopUsingItem cancels the vanilla action. releaseUsingItem
            // would run the item's shot callback in addition to the drill.
            if(actor.isUsingItem())actor.stopUsingItem();
        }
        actor.setActivity(action(phase));
        boolean stow=phase==3&&steps>=LIFT;
        if(stow&&!actor.getMainHandItem().isEmpty())actor.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        if(!stow&&!actor.getMainHandItem().is(Items.BOW))actor.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.BOW));
        if(phase==1&&underway&&++draw>=LIFT&&!actor.isUsingItem())
            actor.startUsingItem(InteractionHand.MAIN_HAND);
    }
    Wayfarer actor(){return actor;}
    Vec3 muzzle(){
        if(actor==null||!actor.isAlive()||wing.isRemoved()||steps!=0||
                actor.activity()==Wayfarer.Activity.REST)return null;
        return point(wing.frame(),wing.getY(),side);
    }
    void clear(){
        if(actor!=null&&!actor.isRemoved()){
            if(actor.isUsingItem())actor.stopUsingItem();
            actor.deckFoot(null,0,0);
            actor.discard();
        }
        actor=null;wing=null;side=steps=draw=0;
    }
}
