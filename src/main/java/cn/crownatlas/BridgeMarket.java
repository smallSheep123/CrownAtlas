package cn.crownatlas;

import net.minecraft.nbt.CompoundTag;

/** Local grain pressure from the bridge road. Nothing here owns a player,
 * purse or personal receipt. All quotes are read-only projections. */
final class BridgeMarket {
    private static final long DAY=24_000;
    private static final int LOAD=64;
    private final long serial,clock,pending;
    private final int today;

    private BridgeMarket(long serial,long clock,int today,long pending){
        this.serial=serial;this.clock=clock;this.today=today;this.pending=pending;
    }
    static BridgeMarket open(){return new BridgeMarket(0,0,0,0);}
    long serial(){return serial;}
    long clock(){return clock;}

    // Keep the signed number of bags until dawn. Opposite outcomes can
    // cancel exactly, and one stray bag cannot change the whole board.
    private int pressure(){return pending>=2?1:pending<=-2?-1:0;}
    private long elapsed(long dayTime){return Math.max(clock,dayTime)/DAY-clock/DAY;}
    private int shift(long days){return days==0?today:days==1?pressure():0;}
    private static int price(int personal,int change){
        int base=personal>=1&&personal<=3?personal:2;
        return Math.max(1,Math.min(3,base+change));
    }
    int quote(long dayTime,int personalQuote){
        return price(personalQuote,shift(elapsed(dayTime)));
    }
    int tomorrow(long dayTime,int personalQuote){
        return price(personalQuote,shift(elapsed(dayTime)+1));
    }

    // Resolve this day's shortage from the last wagon's unspent remainder.
    // The trip is already settled. Keep its serial, day and today's price.
    BridgeMarket relief(long dayTime,long returned){
        if(serial==0||dayTime<clock||elapsed(dayTime)!=0||returned!=pending||pressure()!=1)return this;
        return new BridgeMarket(serial,clock,today,0);
    }
    boolean balanced(){return pending==0;}

    BridgeMarket finish(long number,long dayTime,int sent,int stored,int lost,int returned){
        if(number<=0||number-1!=serial||dayTime<clock||sent<=0||sent>LOAD||
                stored<0||lost<0||returned<0||(long)stored+lost+returned!=sent)return this;
        long days=elapsed(dayTime);
        long balance=days==0?pending:0;
        try{
            return new BridgeMarket(number,dayTime,shift(days),Math.addExact(balance,lost-stored));
        }catch(ArithmeticException overflow){return this;}
    }

    CompoundTag save(){
        var t=new CompoundTag();
        t.putInt("v",1);
        t.putLong("serial",serial);t.putLong("clock",clock);
        t.putInt("today",today);t.putLong("pending",pending);
        return t;
    }
    private boolean possible(){
        if(serial==0)return clock==0&&today==0&&pending==0;
        if(serial<0||clock<0||today< -1||today>1)return false;
        // An active price consumed at least one earlier trip. Every other
        // trip could have contributed at most LOAD bags to the new balance.
        if(today!=0&&(clock<DAY||serial<2))return false;
        long trips=serial-(today==0?0:1);
        return trips>Long.MAX_VALUE/LOAD||pending>=-trips*LOAD&&pending<=trips*LOAD;
    }
    static BridgeMarket read(CompoundTag t){
        if(t!=null){
            var market=new BridgeMarket(t.getLong("serial"),t.getLong("clock"),t.getInt("today"),t.getLong("pending"));
            // Exact canonical NBT equality also rejects numeric coercion,
            // missing zeroes, unknown versions and unexpected extra keys.
            if(market.possible()&&market.save().equals(t))return market;
        }
        throw new IllegalArgumentException("invalid bridge grain board");
    }
}
