package cn.crownatlas;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.UUID;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import static java.lang.Math.*;

/** One pair of panniers, one volunteer. The receipt and the purse belong
 * to the same SavedData, not a client flag or a physical inventory item. */
final class PackWork {
    static final String KEY="packWork";
    static final int PRICE=2,STEP=12,SECTIONS=6,GRACE=240;
    private static final int RANGE=STEP*SECTIONS;
    enum Choice { TAKE, LEAVE, CLAIM }
    enum Notice { NONE, TRAILING, PROGRESS, READY, LOST }
    record Offer(long leg,Choice choice,int remaining){}
    private Tag unsupported;
    // Closed is the last completed trip, paid is the latest one paid out.
    // Earlier owners can collect in any order, even during someone else's job.
    // The next conversation collects before offering another job to that owner.
    private long paid,closed,leg,seen;
    private final LinkedHashMap<UUID,Long> due=new LinkedHashMap<>();
    private int start,sections,walked,front;
    private UUID owner;
    private boolean warned;
    private long visitors;
    final Foot foot=new Foot();

    UUID helper(){return owner;}
    boolean owes(UUID who){return due.containsKey(who);}
    boolean mayCall(UUID who){return who!=null&&(who.equals(owner)||owes(who));}
    int left(){return (SECTIONS-sections)*STEP;}
    boolean busyFor(UUID who){return owner!=null&&!owner.equals(who);}
    boolean brief(UUID who,long now){
        if(!busyFor(who))return true;
        if(now<visitors)return false;
        visitors=now+400;return true;
    }
    private static int sign(long leg){return (leg&1)==1?1:-1;}
    static boolean room(long leg,int x){
        return leg>0&&(sign(leg)==1?x>=4050&&x<=64000:x>=15100&&x<=74300);
    }
    Offer offer(UUID who,long journey,int x,boolean moving){
        if(who==null||unsupported!=null||journey<=0)return null;
        var earned=due.get(who);
        if(earned!=null)return journey>=earned?new Offer(earned,Choice.CLAIM,0):null;
        if(journey<=closed)return null;
        if(owner==null)return moving&&room(journey,x)?new Offer(journey,Choice.TAKE,RANGE):null;
        if(!who.equals(owner)||journey!=leg)return null;
        return new Offer(leg,Choice.LEAVE,left());
    }
    boolean choose(UUID who,Offer offer,int x,long now,Runnable pay){
        if(offer==null||now<0||!offer.equals(offer(who,offer.leg,x,true)))return false;
        if(offer.choice==Choice.TAKE){
            owner=who;leg=offer.leg;start=x;seen=now;foot.reset();return true;
        }
        if(offer.choice==Choice.CLAIM){
            if(!due.remove(who,offer.leg))return false;
            try{pay.run();}
            catch(RuntimeException failure){due.put(who,offer.leg);throw failure;}
            paid=max(paid,offer.leg);
            return true;
        }
        clear();return true;
    }
    private void finish(){
        due.put(owner,leg);
        closed=leg;
        clear();
    }
    private void clear(){
        owner=null;leg=seen=visitors=0;start=sections=walked=front=0;warned=false;foot.reset();
    }
    int seconds(long now){return max(0,(int)((GRACE-(now-seen)+19)/20));}
    Notice observe(long now,long journey,boolean near,int guide,int player,int centimetres){
        return observe(now,journey,near,guide,player,centimetres,false,false);
    }
    Notice observe(long now,long journey,boolean near,int guide,int player,int centimetres,boolean siding,boolean parked){
        if(owner==null)return Notice.NONE;
        if(now<seen||now-seen>=GRACE||journey!=0&&journey!=leg){
            clear();return Notice.LOST;
        }
        if(!near||journey==0){
            foot.reset();
            if(!warned&&now-seen>=40){warned=true;return Notice.TRAILING;}
            return Notice.NONE;
        }
        boolean back=warned;
        seen=now;warned=false;
        if(parked)return back?Notice.PROGRESS:Notice.NONE;
        // Count only the common forward distance. Sideways steps to the
        // feed bay, circling the bags and waiting cannot earn a checkpoint.
        int advance=(guide-start)*sign(leg),away=(player-start)*sign(leg);
        if(siding)centimetres=min(centimetres,min(advance,away)-walked);
        walked=min(RANGE*100,walked+max(0,min(centimetres,260)));
        int next=(sections+1)*STEP*100;
        // A handler walks in front and the mule reaches the same mark
        // 36 ticks later. Allow the helper to follow several steps behind.
        if(advance>=next&&away>=next-340&&away-front>=600&&walked>=next){
            front=away;sections++;
            if(left()==0){finish();return Notice.READY;}
            return Notice.PROGRESS;
        }
        return back?Notice.PROGRESS:Notice.NONE;
    }

    /** Sample only server travel. Missing samples, warp distances and a
     * restart create a baseline, never a credit. Include sprint-jumping. */
    static final class Foot {
        private double x,y,z;
        private long time=-1,stat,jumpUntil;
        private int jumps;
        void reset(){time=-1;jumpUntil=0;}
        int read(long at,double px,double py,double pz,long onFoot,int jumped,boolean ground){
            long dt=at-time;
            double move=hypot(px-x,pz-z);
            int cm=0;
            if(time>=0&&dt>0&&dt<=4&&move<=.65*dt&&abs(py-y)<=2.15){
                if(jumped>jumps)jumpUntil=at+16;
                if(onFoot>stat||!ground&&at<jumpUntil)
                    cm=(int)round(100*move);
            }
            time=at;stat=onFoot;jumps=jumped;x=px;y=py;z=pz;return cm;
        }
    }
    void write(CompoundTag into){
        if(unsupported!=null){into.put(KEY,unsupported.copy());return;}
        if(closed==0&&owner==null){into.remove(KEY);return;}
        var t=new CompoundTag();t.putInt("v",due.isEmpty()?1:2);t.putLong("paid",paid);
        if(!due.isEmpty()){
            var rows=new ListTag();
            due.forEach((id,trip)->{
                var row=new CompoundTag();row.putUUID("who",id);row.putLong("trip",trip);rows.add(row);
            });
            t.putLong("closed",closed);t.put("due",rows);
        }
        if(owner!=null){
            t.putUUID("owner",owner);t.putLong("leg",leg);t.putLong("seen",seen);
            t.putInt("start",start);t.putInt("sections",sections);t.putInt("walked",walked);t.putInt("front",front);
            t.putBoolean("warned",warned);
        }
        into.put(KEY,t);
    }
    static PackWork read(CompoundTag root){
        var w=new PackWork();
        if(!root.contains(KEY))return w;
        var t=root.getCompound(KEY);
        int v=t.getInt("v"),fields=v==2?4:2;
        boolean valid=t.contains("v",Tag.TAG_INT)&&(v==1||v==2)&&t.contains("paid",Tag.TAG_LONG);
        w.closed=w.paid=t.getLong("paid");
        if(v==2){
            var rows=t.getList("due",Tag.TAG_COMPOUND);
            var trips=new HashSet<Long>();
            for(int i=0;i<rows.size();i++){
                var row=rows.getCompound(i);
                long trip=row.getLong("trip");
                if(row.size()!=2||!row.hasUUID("who")||!row.contains("trip",Tag.TAG_LONG)||
                        trip<=0||trip==w.paid||!trips.add(trip)||w.due.put(row.getUUID("who"),trip)!=null){
                    valid=false;break;
                }
                w.closed=max(w.closed,trip);
            }
            valid&=!rows.isEmpty()&&t.contains("closed",Tag.TAG_LONG)&&t.getLong("closed")==w.closed;
        }
        if(t.hasUUID("owner")){
            w.owner=t.getUUID("owner");w.leg=t.getLong("leg");w.seen=t.getLong("seen");
            w.start=t.getInt("start");w.sections=t.getInt("sections");w.walked=t.getInt("walked");w.front=t.getInt("front");
            w.warned=t.getBoolean("warned");
            valid&=t.size()==fields+8&&!w.owes(w.owner)&&t.contains("leg",Tag.TAG_LONG)&&t.contains("seen",Tag.TAG_LONG)&&
                    t.contains("start",Tag.TAG_INT)&&t.contains("sections",Tag.TAG_INT)&&
                    t.contains("walked",Tag.TAG_INT)&&t.contains("warned",Tag.TAG_BYTE)&&
                    w.leg>w.closed&&room(w.leg,w.start)&&w.seen>=0&&w.sections>=0&&w.sections<=SECTIONS&&
                    t.contains("front",Tag.TAG_INT)&&w.front>=max(0,w.sections*STEP*100-340)&&w.front<=80000&&
                    w.walked>=w.sections*STEP*100&&w.walked<=RANGE*100;
            // Version 1 kept a finished walk in the active slot. Preserve
            // the earned wage even when its old grace period has expired.
            if(w.sections==SECTIONS){
                if(v==1&&valid)w.finish();
                else valid=false;
            }
        }else valid&=t.size()==fields&&w.closed>0;
        if(!valid||w.paid<0){
            w.clear();w.due.clear();w.unsupported=root.get(KEY).copy();
        }
        return w;
    }
}
