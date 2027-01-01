package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

/** A single sealed dispatch travels from the victor to Bernard. Its receipt
 * and the courier's silver live together. A later truce can replace a signed
 * receipt, never an undelivered letter or a more recent battle. */
final class ReedPost {
    static final int FEE=4;
    private static final int VERSION=20;
    private static final String KEY="reedPost",PREVIOUS="beforeReedPost";
    enum Result { PAID,FULL,STALE }
    record View(int winner,int ranks,int redLoss,int bayLoss,int pay){
        View {
            if(winner<1||winner>2||ranks!=2&&ranks!=3&&ranks!=6&&ranks!=7||
                    redLoss<0||redLoss>ranks||bayLoss<0||bayLoss>ranks||
                    (winner==1?redLoss:bayLoss)==ranks||pay<=0||pay>1_000_000)throw invalid();
        }
        static void write(FriendlyByteBuf b,View view){
            b.writeByte(view.winner).writeByte(view.ranks).writeByte(view.redLoss).writeByte(view.bayLoss);
            b.writeVarInt(view.pay);
        }
        static View read(FriendlyByteBuf b){
            return new View(b.readUnsignedByte(),b.readUnsignedByte(),b.readUnsignedByte(),b.readUnsignedByte(),b.readVarInt());
        }
    }
    record Letter(UUID world,UUID battle,long opened,UUID courier,View view){
        Letter {
            if(!Freight.carrier(world)||!Freight.carrier(battle)||!Freight.carrier(courier)||view==null||
                    opened<0||opened>=Long.MAX_VALUE-ReedFront.MUSTER-ReedFront.BATTLE-ReedFront.REST||
                    !battle.equals(ReedFront.battleId(world,opened)))throw invalid();
        }
    }
    private Letter last;
    private boolean signed;

    Letter held(UUID who){return last!=null&&!signed&&last.courier.equals(who)?last:null;}
    boolean delivered(UUID who,UUID battle){
        return last!=null&&signed&&last.courier.equals(who)&&last.battle.equals(battle);
    }
    Letter offer(VoyageBook b,ReedFront f,UUID who,int side){
        if(b==null||b.post!=this||b.locked()||f==null||!Freight.carrier(who)||b.mounts.issued(who)||
                last!=null&&(!signed||!f.after(last)))return null;
        return f.dispatch(who,side);
    }
    boolean take(VoyageBook b,ReedFront f,UUID who,int side,Letter seen){
        if(seen==null||!seen.equals(offer(b,f,who,side)))return false;
        b.credit(who,0);
        last=seen;
        signed=false;
        return true;
    }
    Result deliver(VoyageBook b,ReedFront f,UUID who,UUID battle){
        var letter=held(who);
        if(letter==null||!letter.battle.equals(battle)||b==null||b.post!=this||b.locked()||
                !b.account(who)||f==null||!f.recognises(letter))return Result.STALE;
        int pay=letter.view.pay;
        if(b.coins(who)>Long.MAX_VALUE-pay)return Result.FULL;
        b.credit(who,pay);
        signed=true;
        return Result.PAID;
    }

    private CompoundTag receipt(){
        var t=new CompoundTag();
        t.putUUID("world",last.world);t.putUUID("battle",last.battle);
        t.putLong("opened",last.opened);t.putUUID("courier",last.courier);
        var v=last.view;
        t.putInt("winner",v.winner);t.putInt("ranks",v.ranks);
        t.putInt("redLoss",v.redLoss);t.putInt("bayLoss",v.bayLoss);t.putInt("pay",v.pay);
        t.putBoolean("signed",signed);
        return t;
    }
    void wrap(CompoundTag t){
        if(last==null){t.remove(KEY);t.remove(PREVIOUS);return;}
        t.putInt(PREVIOUS,t.getInt("version"));t.putInt("version",VERSION);t.put(KEY,receipt());
    }
    int unwrap(CompoundTag t,int current){
        if(current!=VERSION){
            if(t.contains(KEY)||t.contains(PREVIOUS))throw invalid();
            return current;
        }
        int previous=t.getInt(PREVIOUS);
        if(!t.contains("version",Tag.TAG_INT)||!t.contains(PREVIOUS,Tag.TAG_INT)||previous<1||previous>=VERSION)
            throw invalid();
        var r=t.getCompound(KEY);
        var view=new View(r.getInt("winner"),r.getInt("ranks"),r.getInt("redLoss"),r.getInt("bayLoss"),r.getInt("pay"));
        last=new Letter(r.getUUID("world"),r.getUUID("battle"),r.getLong("opened"),r.getUUID("courier"),view);
        signed=r.getBoolean("signed");
        if(!receipt().equals(r))throw invalid();
        return previous;
    }
    void verify(VoyageBook b){
        if(last!=null&&(!b.account(last.courier)||b.mounts.issued(last.courier)))throw invalid();
    }
    void clear(){last=null;signed=false;}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("invalid Reed dispatch");}
}
