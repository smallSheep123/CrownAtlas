package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/** A rear post sends one pad to its western file, not an extra fighter.
 * Keep the dispatch for the next muster distinct from the last battle's
 * result: both can be visible in the same truce. Neither pays anything. */
final class SandSupply {
    private static final String OUTBOUND="outboundCloth",ISSUED="westPadding";
    private static final float THRESHOLD=16,CAP=4;
    private final SandFront front;
    private Shipment queued,current;
    private Use use;

    SandSupply(SandFront front){this.front=front;}
    record Shipment(int post,FleeceOrder.Receipt source){
        Shipment {
            require((post==123||post==135)&&source!=null);
        }
        int side(){return post==123?1:2;}
        long earliest(){return source.ceased()+SandFront.REST;}
        boolean matches(SandFront f){
            return f.phase()==Phase.TRUCE&&f.owner()!=side()&&source.field().equals(f.world())&&
                    source.batch().equals(f.batch())&&source.opened()==f.opened()&&source.ceased()==f.tick();
        }
        CompoundTag write(){
            var t=new CompoundTag();
            t.putInt("post",post);t.put("receipt",source.write());
            return t;
        }
        static Shipment read(CompoundTag t){
            return new Shipment(t.getInt("post"),FleeceOrder.Receipt.read(t.getCompound("receipt")));
        }
    }

    /** Values are health before contact, unpadded remainder and final
     * remainder. The hit always costs health, including for wage evidence. */
    record Use(int slot,float before,float raw){
        Use {
            require(slot>=0&&slot<6&&before<=20&&before>raw&&raw>0&&raw<=THRESHOLD&&
                    raw+padding(before,raw)<before&&raw+padding(before,raw)>raw);
        }
        private static float padding(float before,float raw){return Math.min(CAP,(before-raw)*.5f);}
        float after(){return raw+padding(before,raw);}
    }

    Shipment queued(){return queued;}
    Shipment current(){return current;}
    Use use(){return use;}
    long earliest(){return queued==null?0:queued.earliest();}
    // FleeceOrder calls only after validating the exact post, truce,
    // balance and quoted delivery. A camp sale has no dispatch.
    boolean send(int post,FleeceOrder.Receipt receipt){
        var next=new Shipment(post,receipt);
        if(front.locked()||queued!=null||!next.matches(front))return false;
        queued=next;
        front.setDirty();
        return true;
    }
    void open(){
        current=queued;queued=null;use=null;
    }
    void end(){current=null;use=null;}
    float resolve(int i,float before,float raw){
        if(current==null||use!=null||i<0||i>=6||SandFront.side(i)!=current.side()||
                !(before>raw&&raw>0&&raw<=THRESHOLD)||front.phase()!=Phase.WAR)return raw;
        // A sub-ulp reduction must not cancel a blow or burn the only pad.
        float after=raw+Use.padding(before,raw);
        if(!(raw<after&&after<before))return raw;
        use=new Use(i,before,raw);
        return after;
    }
    void save(CompoundTag root){
        if(queued!=null)root.put(OUTBOUND,queued.write());
        if(current==null)return;
        var t=current.write();
        t.putUUID("battle",front.batch());
        if(use!=null){
            t.putInt("slot",use.slot);
            t.putFloat("before",use.before);
            t.putFloat("raw",use.raw);
        }
        root.put(ISSUED,t);
    }
    void restore(CompoundTag root){
        if(root.contains(OUTBOUND)){
            queued=Shipment.read(root.getCompound(OUTBOUND));
            require(front.phase()==Phase.PEACE||queued.matches(front));
        }
        if(!root.contains(ISSUED))return;
        var t=root.getCompound(ISSUED);
        current=Shipment.read(t);
        require(front.phase()!=Phase.PEACE&&front.batch().equals(t.getUUID("battle"))&&
                !current.source.batch().equals(front.batch())&&front.opened()>=current.earliest());
        if(!t.contains("slot"))return;
        use=new Use(t.getInt("slot"),t.getFloat("before"),t.getFloat("raw"));
        var aid=front.dressing();
        require((front.phase()==Phase.WAR||front.phase()==Phase.TRUCE)&&
                SandFront.side(use.slot)==current.side()&&(front.hp(use.slot)<=use.after()||
                aid!=null&&aid.patient()==use.slot&&aid.before()<=use.after()&&front.hp(use.slot)<=aid.after()));
    }
    private static void require(boolean ok){
        if(!ok)throw new IllegalArgumentException("invalid Sandford supply");
    }
}
