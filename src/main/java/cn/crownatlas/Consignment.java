package cn.crownatlas;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import static cn.crownatlas.Freight.*;

/** One owner, one live order, one last receipt. All calls run on the same
 * server thread as VoyageBook. The caller installs the returned market and
 * marks the ledger dirty on a revision change, including a pending return. */
final class Consignment {
    static final int GRACE=600;
    enum Stage { OUT, BACK, READY, DUE, PAID, TAKEN }
    // Full sail, including departure, turns, astern and final mooring.
    // ConsignmentCheck measures both directions with the production pilot.
    static int duration(Good good){
        return switch(good){
            case CANVAS,FISH->45356;
            case SALT,WICK->31887;
            case CANDLES,AMBER->26183;
        };
    }
    record Entry(UUID owner,long number,Bale bale,long signed,Stage stage,int price,boolean cancelled){
        int home(){return bale.good().home;}
        int buyer(){return bale.good().buyer;}
        long depart(){return signed+GRACE;}
        long arrival(){return depart()+duration(bale.good());}
        long back(){return arrival()+duration(bale.good());}
        int fee(){return price>0?1:0;}
        int loss(){
            // The original serial travels with a returned bale. Cancelling
            // and handing the same lot back cannot roll a different outcome.
            long x=bale.serial()*0x9e3779b97f4a7c15L+bale.good().ordinal();
            x=(x^(x>>>30))*0xbf58476d1ce4e5b9L;
            x=(x^(x>>>27))*0x94d049bb133111ebL;
            return price>0&&Math.floorMod(x^(x>>>31),6)==0?1:0;
        }
        int payout(){return price-fee()-loss();}
        boolean cancellable(long now){return stage==Stage.OUT&&now>=signed&&now<depart();}
        private Entry move(Stage next,int sold,boolean recalled){
            return new Entry(owner,number,bale,signed,next,sold,recalled);
        }
    }
    private final Map<UUID,Entry> pending=new HashMap<>(),reports=new HashMap<>();
    private long revision;
    private long next=Long.MAX_VALUE;
    Consignment(){}
    Consignment(long revision,Map<UUID,Entry> live,Map<UUID,Entry> last){
        this.revision=revision;
        pending.putAll(live);reports.putAll(last);
        schedule(0);
    }
    long revision(){return revision;}
    boolean used(){return revision!=0;}
    Entry active(UUID who){return pending.get(who);}
    Entry report(UUID who){return reports.get(who);}
    long next(){return next;}
    Iterable<Entry> entries(){return pending.values();}
    Iterable<Entry> receipts(){return reports.values();}

    private void schedule(long retry){
        next=Long.MAX_VALUE;
        for(var e:pending.values()){
            long at=switch(e.stage){
                case OUT->e.arrival();
                case BACK->e.back();
                case DUE->retry;
                default->Long.MAX_VALUE;
            };
            next=Math.min(next,at);
        }
    }
    private void change(Entry e){
        if(e.stage==Stage.PAID||e.stage==Stage.TAKEN){
            pending.remove(e.owner);reports.put(e.owner,e);
        }else pending.put(e.owner,e);
        revision++;
    }
    private boolean current(VoyageBook b,Freight f,UUID owner,long expected,long now){
        return owner!=null&&b.consignment==this&&b.market()==f&&!b.locked()&&b.contract(owner)==null&&
                revision==expected&&now>=f.period*TURN;
    }
    private boolean room(VoyageBook b,Freight f,UUID owner){
        return f.pack(owner).size()<(b.rations.ticket(owner)==null?2:1);
    }
    Freight sign(VoyageBook b,Freight f,UUID owner,int port,long serial,long expectedRevision,long now){
        if(!current(b,f,owner,expectedRevision,now)||active(owner)!=null||serial<=0||
                revision>Long.MAX_VALUE-4L*(pending.size()+1)||now>Long.MAX_VALUE-GRACE-2L*45356-1)return f;
        for(var lot:f.pack(owner)){
            if(lot.serial()!=serial||lot.good().home!=port)continue;
            Freight after=f.transfer(owner,lot,true);
            if(after==f)return f;
            var e=new Entry(owner,after.revision,lot,now,Stage.OUT,0,false);
            change(e);next=Math.min(next,e.arrival());
            return after;
        }
        return f;
    }
    Freight cancel(VoyageBook b,Freight f,UUID owner,int port,long number,long expectedRevision,long now){
        var e=active(owner);
        if(e==null||e.number!=number||!e.cancellable(now)||e.home()!=port||
                !current(b,f,owner,expectedRevision,now)||!e.bale.equals(f.custody.get(owner)))return f;
        var after=room(b,f,owner)?f.transfer(owner,e.bale,false):f;
        change(e.move(after==f?Stage.READY:Stage.TAKEN,0,true));
        schedule(0);
        return after;
    }
    Freight claim(VoyageBook b,Freight f,UUID owner,int port,long number,long expectedRevision,long now){
        var e=active(owner);
        if(e==null||e.number!=number||e.stage!=Stage.READY||e.home()!=port||
                !current(b,f,owner,expectedRevision,now)||!room(b,f,owner))return f;
        var after=f.transfer(owner,e.bale,false);
        if(after!=f)change(e.move(Stage.TAKEN,0,e.cancelled));
        return after;
    }
    Freight advance(VoyageBook b,Freight f,long now){return advance(b,f,now,null);}
    /** Call before regular market turnover so a delayed tick or a long rest
     * executes all bids at their own arrival times, including ties. The
     * optional observer only collects completed immutable entries. */
    Freight advance(VoyageBook b,Freight f,long now,Consumer<Entry> completed){
        if(now<next||pending.isEmpty()||b.locked()||b.consignment!=this||b.market()!=f)return f;
        var due=new ArrayList<Entry>();
        for(var e:pending.values())if(e.stage==Stage.OUT&&e.arrival()<=now)due.add(e);
        due.sort(Comparator.comparingLong(Entry::arrival).thenComparingLong(Entry::number));
        for(var e:due){
            f=f.advance(e.arrival(),b.goods::held);
            var sale=f.consign(e.owner,e.bale);
            // Same stock reservation as a hand sale. Only the quay worker or
            // the existing off-site timer can release it for consumption.
            if(sale.result()==Result.SOLD)b.goods.accept(e.buyer(),e.bale,e.arrival());
            f=sale.after();
            change(e.move(Stage.BACK,Math.toIntExact(sale.cash()),false));
        }
        due.clear();
        for(var e:pending.values())if((e.stage==Stage.BACK||e.stage==Stage.DUE)&&e.back()<=now)due.add(e);
        due.sort(Comparator.comparingLong(Entry::back).thenComparingLong(Entry::number));
        for(var e:due){
            if(e.price>0&&b.coins(e.owner)>Long.MAX_VALUE-e.payout()){
                if(e.stage!=Stage.DUE)change(e.move(Stage.DUE,e.price,false));
                continue;
            }
            if(e.price>0)b.credit(e.owner,e.payout());
            var result=e.move(e.price>0?Stage.PAID:Stage.READY,e.price,false);
            change(result);
            if(completed!=null)completed.accept(result);
        }
        schedule(now>Long.MAX_VALUE-40?Long.MAX_VALUE:now+40);
        return f;
    }
}
