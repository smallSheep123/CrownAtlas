package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.CapeConvoy.*;
import static cn.crownatlas.DeckArrow.*;

/** Live arrows for the player, blunt practice bolts for the escort.
 * A side's loss is a function of the ship clock and the two saved
 * interceptions. A halted clock freezes the shot, including across rejoin. */
final class CapeGuard {
    private CapeGuard(){}
    static final int EAST=FORM+175,FLIGHT=12;
    static final double RAIL=4.10,HEIGHT=1.50;
    static final String KEY="crownatlas:cape_guard";
    private static final int DUE=1,PAID=2;
    static int opens(int lane){return lane==1?FORM:EAST;}
    static int fires(int lane){return opens(lane)+140;}
    static boolean valid(int score,int n){
        return n>=0&&n<LAST&&score>=0&&score<=BOTH&&
                (n>=FORM||(score&1)==0)&&(n>=EAST||(score&2)==0);
    }
    static boolean saved(int score,int lane){return (score&bit(lane))!=0;}
    static int board(int score,int lane,int tick){
        if(bit(lane)==0||tick<opens(lane)||tick>=BREAK)return 0;
        return saved(score,lane)?2:tick<fires(lane)?1:3;
    }
    static int phase(int score,int lane,int tick){
        int age=tick-fires(lane);
        if(saved(score,lane)||age>=10)return 3;
        return age>=0?2:age>=-36?1:0;
    }
    /** Bits 0 and 1 hold damaged bales. The high bits encode a single
     * flight and its age. The same byte on the other hulls drives boards. */
    static int display(int score,int tick){
        if(score<0||tick<START||tick>=STOP)return 0;
        int hit=0,step=0;
        for(int lane=1;lane<=2;lane++){
            if(saved(score,lane))continue;
            int age=tick-fires(lane);
            if(age>=FLIGHT)hit|=bit(lane);
            else if(age>=0)step=(lane-1)*FLIGHT+age+1;
        }
        return 1+hit+4*step;
    }
    static Vec3 localBolt(int lane,double age){
        double t=Math.max(0,Math.min(1,age/FLIGHT));
        double start=20-WingBowman.NOCK;
        return new Vec3(-side(lane)*(start+(RAIL-start)*t),
                WingBowman.HEIGHT+(HEIGHT-WingBowman.HEIGHT)*t+2.6*t*(1-t),WingBowman.V);
    }
    static Vec3 worldBolt(ShipFrame frame,int lane,int age){
        var v=localBolt(lane,age);
        return new Vec3(frame.wx(v.x,v.z),LakeCourse.DECK_Y+v.y,frame.wz(v.x,v.z));
    }
    static Component msg(String key,Object... args){
        return Component.translatable("journey.crownatlas.cape_guard."+key,args);
    }
    static boolean requested(Player p,Windship hull){
        return p.getMainHandItem().is(Items.BOW)&&hull.frame().v(p.getX(),p.getZ())>=3;
    }
    static boolean ready(ServerPlayer p){
        if(p.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL||CapeRange.progress(p)!=BOTH){
            p.sendSystemMessage(msg("need"));return false;
        }
        var root=CapeRange.record(p);
        int current=stamp(root,p.getUUID());
        if(current<0){p.sendSystemMessage(msg("bad"));return false;}
        if(current==DUE){collect(p,root);return false;}
        if(p.getInventory().countItem(Items.ARROW)<2){
            p.sendSystemMessage(msg("empty"));return false;
        }
        return true;
    }
    /** Called on the tick the motion-compensated arrow hits the board.
     * A long shot launched before a board was raised cannot count. */
    static void contact(LakeLaunch trip,ServerPlayer p,Windship wing,int lane,int fired){
        if(fired<opens(lane)||!trip.intercept(p.getUUID(),lane))return;
        wing.setTargetBoard(2);
        String k=lane==1?"safe":trip.guard()!=BOTH?"spared":
                stamp(CapeRange.record(p),p.getUUID())==PAID?"again":"win";
        p.sendSystemMessage(msg(k));
    }
    /** Run once per committed ship tick. No pickup entity or damage to
     * participants. The bolt uses the same rail and arc as the renderer. */
    static void advance(ServerLevel level,LakeLaunch trip,ServerPlayer p){
        int n=trip.tick();
        if(n==FORM||n==EAST)p.sendSystemMessage(msg(n==FORM?"west":"east"));
        for(int lane=1;lane<=2;lane++){
            if(saved(trip.guard(),lane))continue;
            int age=n-fires(lane);
            if(age<0||age>FLIGHT)continue;
            var pos=worldBolt(trip.pose().frame(),lane,age);
            if(age==0||age==FLIGHT){
                level.playSound(null,pos.x,pos.y,pos.z,age==0?SoundEvents.ARROW_SHOOT:SoundEvents.ARROW_HIT,
                        SoundSource.NEUTRAL,1.4f,age==0?.96f:.75f);
            }
            if(age==FLIGHT){
                p.sendSystemMessage(msg(lane==1?"lostWest":"lostEast"));
                level.sendParticles(ParticleTypes.CRIT,pos.x,pos.y,pos.z,20,.23,.23,.23,.18);
            }else level.sendParticles(ParticleTypes.CRIT,pos.x,pos.y,pos.z,2,.04,.04,.04,.01);
        }
    }
    private static CompoundTag row(UUID owner,int stage){
        var t=new CompoundTag();
        t.putInt("v",1);t.putUUID("who",owner);t.putInt("shield",stage);
        return t;
    }
    static int stamp(CompoundTag root,UUID owner){
        if(root==null||!Freight.carrier(owner))return -1;
        if(!root.contains(KEY))return 0;
        var t=root.getCompound(KEY);
        int stage=t.getInt("shield");
        return (stage==DUE||stage==PAID)&&row(owner,stage).equals(t)?stage:-1;
    }
    static boolean earn(CompoundTag root,UUID owner){
        if(stamp(root,owner)!=0||marks(root,owner)!=BOTH)return false;
        root.put(KEY,row(owner,DUE));return true;
    }
    static boolean claim(CompoundTag root,UUID owner){
        if(stamp(root,owner)!=DUE||marks(root,owner)!=BOTH)return false;
        root.put(KEY,row(owner,PAID));return true;
    }
    static void landed(ServerPlayer p){
        var root=CapeRange.record(p);
        if(!earn(root,p.getUUID()))return;
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG,root);
        collect(p,root);
    }
    private static void collect(ServerPlayer p,CompoundTag root){
        var bag=p.getInventory();
        int slot=bag.getFreeSlot();
        if(slot<0){p.sendSystemMessage(msg("space"));return;}
        if(!claim(root,p.getUUID()))return;
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG,root);
        bag.setItem(slot,new ItemStack(Items.SHIELD));bag.setChanged();
        p.inventoryMenu.broadcastChanges();
        p.sendSystemMessage(msg("reward"));
    }
}
