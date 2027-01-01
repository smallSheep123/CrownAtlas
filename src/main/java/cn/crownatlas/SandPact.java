package cn.crownatlas;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import static cn.crownatlas.SandColors.msg;

/** A civilian courier can stop a costly, indecisive clash. One commander's
 * word is short lived. Only a countersigned agreement enters the save. */
record SandPact(UUID batch,UUID broker,int first,long offered,int wheat,int copper){
    private static final Map<ServerPlayer,SandPact> letters=new WeakHashMap<>();

    static boolean even(int a,int b,int strength){
        return a>0&&b>0&&a<strength&&b<strength&&Math.abs(a-b)<=2;
    }
    static SandPact propose(SandFront f,UUID who,int side,long now){
        if((side!=1&&side!=2)||!f.talkable(who,now))return null;
        return new SandPact(f.batch(),who,side,now,f.alive(1),f.alive(2));
    }
    boolean accepts(SandFront f,UUID who,int side,long now){
        return f.batch()!=null&&f.batch().equals(batch)&&who!=null&&who.equals(broker)&&
                (first==1||first==2)&&side==3-first&&offered>=f.tick()&&
                now>offered&&now-offered<=300&&even(wheat,copper,f.count()/2)&&
                f.alive(1)<=wheat&&f.alive(2)<=copper;
    }
    CompoundTag save(){
        var t=new CompoundTag();
        t.putUUID("battle",batch);t.putUUID("by",broker);t.putInt("first",first);t.putLong("offered",offered);
        t.putInt("wheat",wheat);t.putInt("copper",copper);return t;
    }
    static SandPact read(CompoundTag t){
        return new SandPact(t.getUUID("battle"),t.getUUID("by"),t.getInt("first"),
                t.getLong("offered"),t.getInt("wheat"),t.getInt("copper"));
    }
    static void learn(ServerPlayer p,SandFront f,long now){
        SurveyWalk.learn(p,f.agreed()?new SandIntel(SandIntel.Source.FLAG,SandIntel.News.PACT,now,0,0):
                SandIntel.flag(f.phase(),f.owner(),now));
    }
    /** The flag desk already checked range, real blocks, empty hand and sight. */
    static void approach(ServerPlayer p,SandFront f,VoyageBook b,int side,long now){
        var old=letters.remove(p);
        if(!f.scene.active()||b.locked()||ReedGateDesk.occupied(p,b)||p.containerMenu!=p.inventoryMenu){
            p.sendSystemMessage(Waystation.msg("coach.busy"));return;
        }
        var who=p.getUUID();
        if(f.allegiance(who)!=0){p.sendSystemMessage(msg("pact.denied"));return;}
        if(!f.talkable(who,now)){p.sendSystemMessage(msg("pact.even"));return;}
        if(!p.isShiftKeyDown()){
            letters.put(p,propose(f,who,side,now));
            p.sendSystemMessage(msg("pact.carry"));
        }else if(f.agree(old,who,side,now)){
            learn(p,f,now);
        }else p.sendSystemMessage(msg("pact.retry"));
    }
}
