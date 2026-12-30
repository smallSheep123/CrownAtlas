package cn.crownatlas;

import cn.crownatlas.trade.TradeLedger;
import cn.crownatlas.trade.TradeLedger.Account;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Private goods at the five seaports. No chunk, player object or copy of a
 * player's silver lives here. Use the same purse as the fare and the wage.
 * A proposal is committed by VoyageBook on the owning level's server thread. */
final class Freight {
    static final int FIRST=4,PORTS=5,QUANTITY=12,CASH=36,TURN=12000;
    static final long LIMIT=Long.MAX_VALUE/2;
    enum Good {
        // One premium order outlasts the ordinary return and outward trip,
        // even when filled just before a half-day boundary. See FreightLedgerCheck.
        CANVAS(4,5,2,10),FISH(5,4,2,10),SALT(6,7,2,7),WICK(7,6,2,7),CANDLES(7,8,2,6),AMBER(8,7,3,6);
        final int home,buyer,cost,orderTurns;
        Good(int home,int buyer,int cost,int orderTurns){
            this.home=home;this.buyer=buyer;this.cost=cost;this.orderTurns=orderTurns;
        }
    }
    enum Cord { RED,BLUE,GREEN }
    enum Result { OPEN,BOUGHT,SOLD,RETURNED,FULL,POOR,WAIT,STALE,AWAY }
    static final Good[] GOODS=Good.values();
    static final Cord[] CORDS=Cord.values();
    static boolean port(int n){return n>=FIRST&&n<FIRST+PORTS;}
    record Bale(long serial,Good good,Cord cord,int rumour){
        Bale {
            if(serial<1||serial>LIMIT)throw new IllegalArgumentException("parcel identifier");
            Objects.requireNonNull(good);Objects.requireNonNull(cord);
            if(rumour<good.cost||rumour>good.cost+3)throw new IllegalArgumentException("unquoted price");
        }
        int stamp(){return good.ordinal()+1|(cord.ordinal()<<3);}
    }
    static int stamp(List<Bale> pack){
        return pack.isEmpty()?0:pack.get(0).stamp()|(pack.size()==2?pack.get(1).stamp()<<5:0);
    }
    static Good kind(int code,int slot){
        int g=(code>>(5*slot))&7;
        return g>0&&g<=GOODS.length?GOODS[g-1]:null;
    }
    static Cord cord(int code,int slot){
        int c=(code>>(5*slot+3))&3;
        return c<CORDS.length?CORDS[c]:Cord.RED;
    }
    record Offer(Good good,int at,int available,int unit,int rumour) {}
    record Proposal(Freight after,long cash,Result result) {}
    private static final List<Bale> EMPTY=List.of();
    // Each good has exactly one preferred buyer. Existing stock already
    // lowers bids. Remember a filled order separately only after that stock
    // has cleared, so neither unloading nor selling a second bale counts twice.
    record Order(long opened,boolean cleared) {}
    final Map<Good,Order> orders;
    final long revision,period;
    private final Account[] counters;
    final Map<UUID,List<Bale>> packs;
    // A mounted row has a horse UUID, never a purse. It is still the one
    // real cargo record, counted with every other carrier during restore.
    final Set<UUID> mounted;
    private final int reserved;
    // Separate ownership lane. It never enters hand/ship capacity, stamps or offers.
    final Map<UUID,Bale> custody;
    private static int ix(Good g,int port){
        if(!port(port))throw new IllegalArgumentException("not a trading port");
        return g.ordinal()*PORTS+port-FIRST;
    }
    Account counter(Good g,int port){return counters[ix(g,port)];}
    static boolean carrier(UUID id){
        return id!=null&&(id.getLeastSignificantBits()|id.getMostSignificantBits())!=0;
    }
    List<Bale> pack(UUID player){return packs.getOrDefault(player,EMPTY);}
    int stamp(UUID player){return stamp(pack(player));}
    // The low ten bits are the visible colours and goods. The rest is
    // the owner's own purchase-day note and is never broadcast to bystanders.
    int receipt(UUID player,boolean stowed){
        var lots=pack(player);
        if(lots.isEmpty())return 0;
        int code=stamp(lots)|(stowed?1<<16:0);
        for(int i=0;i<lots.size();i++)code|=lots.get(i).rumour()<<(10+3*i);
        return code;
    }
    static int note(int receipt,int slot){return receipt>>(10+3*slot)&7;}
    static int worn(int receipt){return (receipt&(1<<16))!=0?0:receipt&1023;}
    static Freight open(){
        var counters=new Account[GOODS.length*PORTS];
        for(var g:GOODS)for(int i=FIRST;i<FIRST+PORTS;i++)
            counters[ix(g,i)]=i==g.home?new Account(QUANTITY,QUANTITY,0):new Account(0,QUANTITY,CASH);
        return new Freight(0,0,counters,Map.of(),Map.of(),Map.of(),Set.of());
    }
    private Freight(long revision,long period,Account[] counters,Map<UUID,List<Bale>> packs,Map<Good,Order> orders,
                    Map<UUID,Bale> custody,Set<UUID> mounted){
        this.orders=orders;
        this.custody=custody;
        this.revision=revision;
        this.period=period;
        this.counters=counters;
        this.packs=packs;
        this.mounted=mounted;
        int due=custody.size();
        for(UUID id:mounted)due+=packs.get(id).size();
        reserved=due;
        if(revision>LIMIT-reserved)throw new IllegalArgumentException("unreturnable parcel");
    }
    static Freight restore(long revision,long period,Account[] bins,Map<UUID,List<Bale>> packs,Map<Good,Order> orders){
        return restore(revision,period,bins,packs,orders,Map.of());
    }
    static Freight restore(long revision,long period,Account[] bins,Map<UUID,List<Bale>> packs,
                           Map<Good,Order> orders,Map<UUID,Bale> custody){
        return restore(revision,period,bins,packs,orders,custody,Set.of());
    }
    static Freight restore(long revision,long period,Account[] bins,Map<UUID,List<Bale>> packs,
                           Map<Good,Order> orders,Map<UUID,Bale> custody,Set<UUID> mounted){
        if(revision<0||revision>LIMIT-custody.size()||period<0||period>Long.MAX_VALUE/TURN||
                bins.length!=GOODS.length*PORTS)throw new IllegalArgumentException("bad port records");
        if(!packs.keySet().containsAll(mounted)||mounted.stream().anyMatch(custody::containsKey))
            throw new IllegalArgumentException("invalid pack animal");
        if(!packs.keySet().stream().allMatch(Freight::carrier)||!custody.keySet().stream().allMatch(Freight::carrier))
            throw new IllegalArgumentException("unassigned carrier");
        var ids=new HashSet<Long>();
        int[] totals=new int[GOODS.length];
        Map<UUID,List<Bale>> dry=new HashMap<>();
        for(var e:packs.entrySet()){
            var goods=List.copyOf(e.getValue());
            if(goods.isEmpty()||goods.size()>2)throw new IllegalArgumentException("load");
            for(var bale:goods){
                if(!ids.add(bale.serial)||bale.serial>revision||mounted.contains(e.getKey())&&bale.serial==revision)
                    throw new IllegalArgumentException("repeated or unmoved goods");
                totals[bale.good.ordinal()]++;
            }
            dry.put(e.getKey(),goods);
        }
        for(var bale:custody.values()){
            if(!ids.add(bale.serial)||bale.serial>=revision)throw new IllegalArgumentException("duplicate or unsigned cargo");
            totals[bale.good.ordinal()]++;
        }
        for(var g:GOODS){
            for(int i=FIRST;i<FIRST+PORTS;i++){
                Account box=bins[ix(g,i)];
                if(box.capacity()!=QUANTITY||(i==g.home?
                        box.coins()<(QUANTITY-box.units())*g.cost||box.coins()>LIMIT:
                        box.coins()>CASH))throw new IllegalArgumentException("invalid market");
                totals[g.ordinal()]+=Math.toIntExact(box.units());
            }
            if(totals[g.ordinal()]!=QUANTITY)throw new IllegalArgumentException("missing goods");
        }
        if(revision<2L*orders.size())throw new IllegalArgumentException("orders without sales");
        orders.forEach((g,o)->{
            if(o.opened<0||o.opened>period||period-o.opened>=g.orderTurns||
                    (o.cleared?o.opened==period:bins[ix(g,g.buyer)].units()==0))
                throw new IllegalArgumentException("invalid buyer order");
        });
        return new Freight(revision,period,bins.clone(),Map.copyOf(dry),Map.copyOf(orders),Map.copyOf(custody),Set.copyOf(mounted));
    }

    // Local households consume at most one lot of each import per half day
    // of actual server time. Each consumed lot funds its replacement at the
    // producer. No turnover of goods currently on someone's back or aboard.
    Freight atOpening(long gameTime){
        if(revision!=0||gameTime/TURN<=period)return this;
        return new Freight(0,gameTime/TURN,counters,packs,orders,custody,mounted);
    }
    @FunctionalInterface interface Reserved {int held(Good good,int port);}
    Freight advance(long gameTime){return advance(gameTime,(g,p)->0);}
    Freight advance(long gameTime,Reserved deliveries){
        long next=gameTime/TURN;
        if(next<=period||revision>=LIMIT-reserved)return this;
        long elapsed=Math.min(QUANTITY,next-period);
        var revised=counters.clone();
        var active=new EnumMap<Good,Order>(Good.class);
        for(var g:GOODS){
            int origin=ix(g,g.home);
            for(int port=FIRST;port<FIRST+PORTS;port++){
                if(port==g.home)continue;
                int i=ix(g,port);
                Account sale=counters[i],local=revised[origin];
                long free=sale.units()-deliveries.held(g,port);
                if(free<0)throw new IllegalStateException("unsold goods assigned to a workshop");
                long count=Math.min(free,elapsed);
                if(count==0)continue;
                revised[origin]=new Account(local.units()+count,QUANTITY,local.coins()-count*g.cost);
                revised[i]=new Account(sale.units()-count,QUANTITY,Math.min(CASH,sale.coins()+count*(g.cost+3)));
            }
            var order=orders.get(g);
            if(order!=null&&next-order.opened<g.orderTurns){
                if(!order.cleared&&revised[ix(g,g.buyer)].units()==0)order=new Order(order.opened,true);
                active.put(g,order);
            }
        }
        return new Freight(revision+1,next,revised,packs,Map.copyOf(active),custody,mounted);
    }
    int price(Good g,int port){
        if(port==g.home)return g.cost-1;
        var order=orders.get(g);
        int premium=g.buyer==port?3:1;
        if(g.buyer==port&&order!=null&&order.cleared)premium--;
        return g.cost+Math.max(0,premium-(int)counter(g,port).units());
    }
    Offer ask(Good g,int port,boolean buying){
        var a=counter(g,port);
        if(buying){
            if(g.home!=port)throw new IllegalArgumentException("not produced here");
            return new Offer(g,port,(int)a.units(),g.cost,price(g,g.buyer));
        }
        int bid=price(g,port);
        long capacity=a.capacity()-a.units(),money=a.coins();
        int accept=0;
        while(accept<capacity){
            int value=port==g.home?bid:Math.max(g.cost,bid-accept);
            if(money<value)break;
            money-=value;accept++;
        }
        return new Offer(g,port,accept,bid,0);
    }
    // A hand-off never mints a new serial or opens a sale. Keep enough
    // revisions for every held and loaded bale to be taken back separately.
    Freight shift(UUID rider,UUID horse,long serial,boolean load,int handSlots){
        if(!carrier(rider)||!carrier(horse)||rider.equals(horse)||mounted.contains(rider)||custody.containsKey(horse)||
                handSlots<1||handSlots>2||serial<1||load&&revision>LIMIT-reserved-2||
                !mounted.contains(horse)&&(!load||!pack(horse).isEmpty()))return this;
        UUID from=load?rider:horse,to=load?horse:rider;
        var bag=new ArrayList<>(pack(from));
        var target=new ArrayList<>(pack(to));
        if(target.size()>=(load?2:handSlots))return this;
        var selected=bag.stream().filter(b->b.serial==serial).findFirst().orElse(null);
        if(selected==null)return this;
        bag.remove(selected);target.add(selected);
        var after=new HashMap<>(packs);
        if(bag.isEmpty())after.remove(from);else after.put(from,List.copyOf(bag));
        after.put(to,List.copyOf(target));
        var animals=new HashSet<>(mounted);
        if(load)animals.add(horse);else if(bag.isEmpty())animals.remove(horse);
        return new Freight(revision+1,period,counters,Map.copyOf(after),orders,custody,Set.copyOf(animals));
    }

    // Use the same replacement rule as a consumed import. Each lost lot
    // spends one original production cost. No buyer or player is credited.
    Freight loseHorse(UUID horse){
        if(!mounted.contains(horse))return this;
        var revised=counters.clone();
        for(var bale:pack(horse)){
            var g=bale.good;
            int home=ix(g,g.home);
            var source=revised[home];
            revised[home]=new Account(source.units()+1,QUANTITY,source.coins()-g.cost);
        }
        var after=new HashMap<>(packs);
        after.remove(horse);
        var animals=new HashSet<>(mounted);
        animals.remove(horse);
        return new Freight(revision+1,period,revised,Map.copyOf(after),orders,custody,Set.copyOf(animals));
    }

    // Reserve one final transfer for each held bale even at the revision cap.
    Freight transfer(UUID owner,Bale bale,boolean handIn){
        if(!carrier(owner)||mounted.contains(owner))return this;
        var row=new java.util.ArrayList<>(pack(owner));
        var held=new HashMap<>(custody);
        if(handIn){
            if(revision>LIMIT-reserved-2||held.putIfAbsent(owner,bale)!=null||!row.remove(bale))return this;
        }else{
            if(row.size()>=2||!held.remove(owner,bale))return this;
            row.add(bale);
        }
        var changed=new HashMap<>(packs);
        if(row.isEmpty())changed.remove(owner);else changed.put(owner,List.copyOf(row));
        return new Freight(revision+1,period,counters,Map.copyOf(changed),orders,Map.copyOf(held),mounted);
    }
    // Use the ordinary bid and ledger. The carrier has one real owner's lot
    // and collects its proceeds; the owner's purse is credited only on return.
    Proposal consign(UUID who,Bale lot){
        if(!lot.equals(custody.get(who))||price(lot.good,lot.good.buyer)<=lot.good.cost)
            return new Proposal(this,0,Result.WAIT);
        return trade(who,0,revision,lot.good.buyer,lot.good,lot.serial,lot.cord,lot);
    }

    // The server selects the price, physical stop, actor, purse and capacity.
    // A positive parcel serial selects an exact sale. Zero requests a purchase.
    Proposal trade(UUID player,long cash,long expected,int port,Good g,long serial,Cord cord){
        return trade(player,cash,expected,port,g,serial,cord,null);
    }
    private Proposal trade(UUID player,long cash,long expected,int port,Good g,long serial,Cord cord,Bale delegated){
        Objects.requireNonNull(player);Objects.requireNonNull(g);Objects.requireNonNull(cord);
        if(!carrier(player)||expected!=revision||revision>=LIMIT-(delegated==null?reserved:0)||serial<0||cash<0||mounted.contains(player))
            return new Proposal(this,cash,Result.STALE);
        boolean buy=serial==0;
        if(!port(port)||buy&&port!=g.home)return new Proposal(this,cash,Result.AWAY);
        var pack=delegated==null?pack(player):List.of(delegated);
        if(buy&&pack.size()>=2)return new Proposal(this,cash,Result.FULL);
        Bale selected=null;int copies=0;
        for(var b:pack)if(b.good==g){
            copies++;
            if(b.serial==serial)selected=b;
        }
        if(!buy&&selected==null)return new Proposal(this,cash,Result.STALE);
        int source=buy||port!=g.home?g.home:g.buyer;
        int destination=buy?g.buyer:port;
        int unit=buy?g.cost:price(g,port);
        var key=new TradeLedger.Key("port/"+source,player.toString(),"port/"+destination,g.name());
        var data=new TradeLedger(key,revision,revision,counter(g,source),
                new Account(copies,2-pack.size()+copies,cash),counter(g,destination));
        var q=new TradeLedger.Quote(key,revision+1,revision,buy?TradeLedger.Side.BUY_AT_SOURCE:
                TradeLedger.Side.SELL_AT_DESTINATION,1,unit);
        if(!buy&&cash>Long.MAX_VALUE-unit||buy&&data.source().coins()>LIMIT-unit)
            return new Proposal(this,cash,Result.WAIT);
        var proposal=data.propose(q,buy?TradeLedger.Stop.SOURCE:TradeLedger.Stop.DESTINATION);
        if(proposal.status()!=TradeLedger.Status.ACCEPTED)
            return new Proposal(this,cash,buy&&proposal.status()==TradeLedger.Status.SHORT_CASH?Result.POOR:Result.WAIT);
        var result=proposal.after();
        var changed=counters.clone();
        changed[ix(g,source)]=result.source();
        changed[ix(g,destination)]=result.destination();
        var carried=new HashMap<>(packs);
        var waiting=custody;
        if(delegated!=null){
            var held=new HashMap<>(custody);
            held.remove(player);
            waiting=Map.copyOf(held);
        }else if(buy){
            var b=new Bale(revision+1,g,cord,price(g,g.buyer));
            carried.put(player,pack.isEmpty()?List.of(b):List.of(pack.get(0),b));
        }else if(pack.size()==1)carried.remove(player);
        else carried.put(player,List.of(pack.get(0)==selected?pack.get(1):pack.get(0)));
        // Further deliveries cannot postpone the next premium order.
        var active=orders;
        if(!buy&&port==g.buyer&&!orders.containsKey(g)){
            var opened=new EnumMap<Good,Order>(Good.class);
            opened.putAll(orders);
            opened.put(g,new Order(period,false));
            active=Map.copyOf(opened);
        }
        return new Proposal(new Freight(result.revision(),period,changed,Map.copyOf(carried),active,waiting,mounted),result.cart().coins(),
                buy?Result.BOUGHT:port==g.home?Result.RETURNED:Result.SOLD);
    }
}
