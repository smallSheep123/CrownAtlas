package cn.crownatlas;

import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** A personal receipt, never an inventory item. Money and the receipt
 * change in the same VoyageBook save. Only handover consumes today's run. */
final class MarchDelivery {
    private static final String KEY="marchParcels",PREVIOUS="beforeMarchParcels";
    private static final int VERSION=18;
    private static final long DAY=24000;
    enum Kind {
        SEED("seed",115,123,7,6000), PAD("pad",135,136,8,4000),
        CANVAS("canvas",158,107,5,4000,"coach/158/3","coach/107/115");
        final String key,stall,driver;
        final int city,destination,pay,grams;
        Kind(String key,int city,int destination,int pay,int grams){
            this(key,city,destination,pay,grams,"stall/"+city+"/0","coach/"+destination+"/"+city);
        }
        Kind(String key,int city,int destination,int pay,int grams,String stall,String driver){
            this.key=key;this.city=city;this.destination=destination;this.pay=pay;this.grams=grams;
            this.stall=stall;this.driver=driver;
        }
        static Kind seller(String id){
            return SEED.stall.equals(id)?SEED:PAD.stall.equals(id)?PAD:CANVAS.stall.equals(id)?CANVAS:null;
        }
        static boolean coach(String id){
            return SEED.driver.equals(id)||PAD.driver.equals(id)||CANVAS.stall.equals(id)||CANVAS.driver.equals(id);
        }
    }
    enum Action {
        TAKE,RETURN,DELIVER,BUSY,CLOSED,DONE,OVERFLOW;
        boolean enabled(){return this==TAKE||this==RETURN||this==DELIVER;}
    }
    record Ticket(Kind kind,int pay){
        Ticket {
            // A historical quote has its own value. Never compare to the current tariff.
            if(kind==null||pay<=0||pay>1_000_000)throw invalid();
        }
    }
    record Quote(UUID owner,long revision,long day,Ticket ticket,Action action){}
    private record Record(long revision,long seed,long pad,long canvas,long issued,Ticket held){
        long last(Kind kind){return switch(kind){case SEED->seed;case PAD->pad;case CANVAS->canvas;};}
    }
    private static final Record EMPTY=new Record(0,-1,-1,-1,-1,null);
    private final Map<UUID,Record> rows=new TreeMap<>();
    Ticket ticket(UUID who){return who==null?null:rows.getOrDefault(who,EMPTY).held;}
    boolean carrying(UUID who){return ticket(who)!=null;}
    int grams(UUID who){var t=ticket(who);return t==null?0:t.kind.grams;}

    private static boolean busy(VoyageBook b,UUID who){
        return b.contract(who)!=null||b.escorts.active(who)||who.equals(b.packWork.helper())||
                b.whiteSail.carried(who)!=null||b.rations.ticket(who)!=null||b.market().pack(who).size()>=2||
                b.land.carryingFeed(b.mounts.owned(who));
    }
    Quote quote(VoyageBook b,UUID who,String actor,boolean open,long clock){
        if(b==null||b.parcels!=this||b.locked()||!Freight.carrier(who)||b.mounts.issued(who)||clock<0)return null;
        var row=rows.getOrDefault(who,EMPTY);
        var seller=Kind.seller(actor);
        long day=Math.max(clock/DAY,row.issued);
        if(seller==null){
            if(row.held==null||!row.held.kind.driver.equals(actor)||!open)return null;
            return new Quote(who,row.revision,day,row.held,
                    b.coins(who)>Long.MAX_VALUE-row.held.pay?Action.OVERFLOW:Action.DELIVER);
        }
        var ticket=row.held!=null?row.held:new Ticket(seller,seller.pay);
        Action act;
        if(row.held!=null)act=ticket.kind==seller?Action.RETURN:Action.BUSY;
        else if(!open)act=Action.CLOSED;
        else if(day<=row.last(seller))act=Action.DONE;
        else if(row.revision>=Long.MAX_VALUE-2||busy(b,who))act=Action.BUSY;
        else act=Action.TAKE;
        return new Quote(who,row.revision,day,ticket,act);
    }
    boolean commit(VoyageBook b,UUID who,String actor,boolean open,long clock,Quote seen){
        if(seen==null||!seen.action.enabled()||!seen.equals(quote(b,who,actor,open,clock)))return false;
        var old=rows.getOrDefault(who,EMPTY);
        boolean take=seen.action==Action.TAKE,paid=seen.action==Action.DELIVER;
        var after=new Record(old.revision+1,
                paid&&seen.ticket.kind==Kind.SEED?seen.day:old.seed,
                paid&&seen.ticket.kind==Kind.PAD?seen.day:old.pad,
                paid&&seen.ticket.kind==Kind.CANVAS?seen.day:old.canvas,
                take?seen.day:-1,take?seen.ticket:null);
        // Even a player's first no-deposit job opens their own purse.
        b.credit(who,paid?seen.ticket.pay:0);
        rows.put(who,after);
        return true;
    }

    private static CompoundTag write(UUID who,Record row){
        var data=new CompoundTag();
        data.putUUID("player",who);
        data.putLong("revision",row.revision);
        data.putLong("seed",row.seed);data.putLong("pad",row.pad);
        // Keep old v18 rows byte-for-byte compatible until this route is
        // used. Older readers reject an unfamiliar kind or extra paid day.
        if(row.canvas>=0)data.putLong("canvas",row.canvas);
        if(row.held!=null){
            data.putLong("issued",row.issued);
            data.putString("kind",row.held.kind.key);data.putInt("pay",row.held.pay);
        }
        return data;
    }
    void wrap(CompoundTag t){
        if(rows.isEmpty()){t.remove(KEY);t.remove(PREVIOUS);return;}
        var list=new ListTag();
        rows.forEach((who,row)->list.add(write(who,row)));
        t.putInt(PREVIOUS,t.getInt("version"));t.putInt("version",VERSION);t.put(KEY,list);
    }
    int unwrap(CompoundTag t,int current){
        if(current!=VERSION){
            if(t.contains(KEY)||t.contains(PREVIOUS))throw invalid();
            return current;
        }
        int previous=t.getInt(PREVIOUS);
        if(!t.contains("version",Tag.TAG_INT)||!t.contains(PREVIOUS,Tag.TAG_INT)||previous<1||previous>=VERSION||
                !t.contains(KEY,Tag.TAG_LIST))throw invalid();
        var list=t.getList(KEY,Tag.TAG_COMPOUND);
        if(list.isEmpty())throw invalid();
        for(var v:list){
            var a=(CompoundTag)v;
            var who=a.getUUID("player");
            long rev=a.getLong("revision"),seed=a.getLong("seed"),pad=a.getLong("pad");
            long canvas=a.contains("canvas")?a.getLong("canvas"):-1;
            Ticket held=null;
            if((rev&1)!=0){
                var kind=switch(a.getString("kind")){
                    case "seed"->Kind.SEED;
                    case "pad"->Kind.PAD;
                    case "canvas"->Kind.CANVAS;
                    default->throw invalid();
                };
                held=new Ticket(kind,a.getInt("pay"));
            }
            var row=new Record(rev,seed,pad,canvas,held==null?-1:a.getLong("issued"),held);
            if(!Freight.carrier(who)||rev<1||rev==Long.MAX_VALUE||seed< -1||pad< -1||
                    seed>Long.MAX_VALUE/DAY||pad>Long.MAX_VALUE/DAY||
                    canvas< -1||canvas>Long.MAX_VALUE/DAY||
                    rev/2<(seed>=0?1:0)+(pad>=0?1:0)+(canvas>=0?1:0)||
                    held!=null&&(row.issued<=row.last(held.kind)||row.issued>Long.MAX_VALUE/DAY)||
                    !a.equals(write(who,row))||rows.put(who,row)!=null)throw invalid();
        }
        return previous;
    }
    void verify(VoyageBook b){
        rows.forEach((who,row)->{
            if(!b.account(who)||b.mounts.issued(who)||row.held!=null&&busy(b,who))throw invalid();
        });
    }
    void clear(){rows.clear();}
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("invalid march parcel");}
}
