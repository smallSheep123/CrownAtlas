package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;

import static cn.crownatlas.ShipWatch.Task;
import static cn.crownatlas.ShipWatch.Task.NONE;

/** A deckhand completes each job on their own. A player may join a short
 * operation. Partial work and NPC poses never survive a reload; pay does. */
final class CrewWork {
    static final int DURATION=60;
    static final double START=2.3;
    private static final double STAY=2.9;
    private static final String TAG="extraHands";
    record View(Task task,int leg,long since,int ticks,int pennies,boolean near) {
        static final View QUIET=new View(NONE,0,0,0,0,false);
        void write(FriendlyByteBuf b){
            b.writeEnum(task).writeByte(leg);b.writeVarLong(since).writeByte(ticks).writeByte(pennies).writeBoolean(near);
        }
        static View read(FriendlyByteBuf b){
            return new View(b.readEnum(Task.class),b.readUnsignedByte(),b.readVarLong(),
                    b.readUnsignedByte(),b.readUnsignedByte(),b.readBoolean());
        }
    }
    private int credits,elapsed,section;
    private long since;
    private Task task=NONE;
    boolean assigned(){return elapsed>0;}
    int pay(){return Integer.bitCount(credits);}
    private boolean paid(int slot){return (credits&(1<<slot))!=0;}
    private static int section(ShipRecord v){
        var c=v.course;
        return ShipWatch.segment(c.progress(),SailingLane.between(c.from(),c.to()).length());
    }
    void load(CompoundTag t,ShipRecord v){
        if(!t.contains(TAG))return;
        if(!t.contains(TAG,Tag.TAG_INT))throw new IllegalArgumentException("Malformed watch tally");
        int value=t.getInt(TAG);
        if(!valid(value,v))throw new IllegalArgumentException("Invalid watch wages");
        credits=value;
    }
    static boolean valid(int bits,ShipRecord v){
        if(bits==0)return true;
        if((bits&~255)!=0||v.job==ShipRecord.Job.PASSAGE||v.sailingTicks<(long)Integer.bitCount(bits)*DURATION)return false;
        if(v.stage==ShipRecord.Stage.ARRIVAL)return true;
        if(!v.onDuty())return false;
        if((bits>>>(section(v)+1))==0)return true;
        // VesselCourse can reverse briefly to clear a corner, crossing
        // a work boundary. Keep earned pay even when reloading mid-turn.
        int high=31-Integer.numberOfLeadingZeros(bits);
        double length=SailingLane.between(v.course.from(),v.course.to()).length();
        return v.sailingTicks*.5+1e-6>=length*high/8;
    }
    void save(CompoundTag t){if(credits!=0)t.putInt(TAG,credits);}
    void clear(DeckHands crew){
        if(elapsed>0)crew.cancelHelp();
        elapsed=0;task=NONE;since=0;
    }
    void reset(DeckHands crew){clear(crew);credits=0;section=0;}
    private boolean free(ShipRecord v){
        return v.onDuty()&&!v.guardingCoast()&&v.raidState!=1&&v.job!=ShipRecord.Job.PASSAGE&&!v.training()&&!v.escort.active()&&!v.course.manual()&&
                !v.course.anchor()&&(v.clearance==PassageClearance.Status.CLEAR||
                elapsed>0&&v.clearance==PassageClearance.Status.UNLOADED);
    }
    private static boolean present(ShipRecord v,Windship ship,ServerPlayer p){
        return p!=null&&p.isAlive()&&!p.isRemoved()&&!p.hasDisconnected()&&!p.isSpectator()&&v.owns(p)&&
                ship.aboard(p)&&!p.getAbilities().flying&&!p.isSleeping()&&!p.isPassenger()&&!p.isInWater();
    }
    private boolean close(ShipRecord v,Windship ship,ServerPlayer p,double radius){
        return inReach(task,v.remaining()<=210?v.course.to():v.course.from(),ship,p,radius);
    }
    static boolean inReach(Task task,int port,Windship ship,net.minecraft.world.entity.player.Player p,double radius){
        var f=ship.frame();
        double dx=f.u(p.getX(),p.getZ())-task.u(port);
        double dz=f.v(p.getX(),p.getZ())-task.v();
        return Math.abs(p.getY()-ship.getY())<.45&&dx*dx+dz*dz<=radius*radius;
    }
    View view(ShipRecord v,Windship ship,ServerPlayer p){
        if(!v.owns(p)||v.job==ShipRecord.Job.PASSAGE)return View.QUIET;
        if(!free(v)||task==NONE||!present(v,ship,p))return new View(NONE,0,0,0,pay(),false);
        return new View(task,section,since,elapsed,pay(),close(v,ship,p,START));
    }
    boolean start(ShipRecord v,Windship ship,ServerPlayer p,Task wanted,int leg,long window){
        if(!free(v)||!present(v,ship,p)||elapsed!=0||task==NONE||wanted!=task||since!=window||
                leg!=section||leg!=section(v)||paid(leg)||!close(v,ship,p,START)||!v.crew.help(task))return false;
        elapsed=1;
        if(p.getMainHandItem().isEmpty()&&task!=Task.EYES)p.swing(InteractionHand.MAIN_HAND,true);
        return true;
    }
    void tick(ServerLevel world,VoyageBook book,Windship ship,ShipRecord v){
        if(!free(v)||!(world.getEntity(v.customer) instanceof ServerPlayer p)||!present(v,ship,p)){
            clear(v.crew);
            return;
        }
        if(elapsed!=0){
            if(!v.crew.helping(task)||!close(v,ship,p,STAY)){
                clear(v.crew);
                offer(v);
                Voyages.workerUpdate(p,ship,v,book);
                return;
            }
            if(elapsed%18==0&&p.getMainHandItem().isEmpty()&&task!=Task.EYES)p.swing(InteractionHand.MAIN_HAND,true);
            if(elapsed++<DURATION)return;
            // The section is the one accepted, even if a boundary passed
            // while the player and hand were already hauling together.
            if(!paid(section)){
                credits|=1<<section;
                v.revision++;
                book.setDirty();
            }
            elapsed=0;task=NONE;since=0;
            Voyages.workerUpdate(p,ship,v,book);
            return;
        }
        offer(v);
    }
    private void offer(ShipRecord v){
        int now=section(v);
        Task next=paid(now)?NONE:v.crew.available();
        if(task!=next||section!=now){
            task=next;section=now;since=v.sailingTicks;
        }
    }
}
