package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** One managed smithy at Birch Post. Time is the world's day clock, never wall time.
 * The owner's personal silver stays in the voyage ledger. */
final class BirchWorks {
    static final int PRICE=36,SALE=24;
    private static final int CAP=6,INITIAL=2,TOOLS=2,ARMS=5;
    private static final long DAY=24_000L;
    private static final int VERSION=15;
    private static final String KEY="birchWorks",PREVIOUS="beforeBirchWorks";
    enum Act {BUY,TOOLS,ARMS,PAUSE,COLLECT,SELL,TAKE,LEAVE,FIT,RELIEVE}
    enum Mode {TOOLS,ARMS,PAUSE}
    record View(long revision,UUID owner,Mode mode,int stock,long till,long made,long day,
                long supplied,int price,int local,int arms,int tools){}

    // 'opening' is the northern station's total on the day the deed changed hands.
    // 'days' counts complete 24,000-tick periods since that exact instant.
    private record Shop(UUID owner,long since,long opening,long revision,long days,long supplied,
                        Mode mode,int stock,long till,long made){
        Shop change(Mode next,long balance){
            return new Shop(owner,since,opening,revision+1,days,supplied,next,stock,balance,made);
        }
    }
    private Shop shop;
    final BirchOffice office=new BirchOffice();
    // A second purchase on the same day must not revive the first deed's
    // quote, even if the new owner, stock, mode and purse all match.
    private long soldRevision;
    UUID owner(){return shop==null?null:shop.owner;}
    void clear(){shop=null;soldRevision=0;office.clear();}
    static boolean canSell(long cash,long till){
        return cash>=0&&till>=0&&cash<=Long.MAX_VALUE-SALE-till;
    }

    private static int local(int grain){return grain==3?0:1;}
    private Shop project(long clock,long supplied,int grain){
        var s=shop;
        if(s==null||s.revision>=Freight.LIMIT)return s;
        long days=Math.max(s.days,(clock-s.since)/DAY);
        long elapsed=days-s.days;
        long fresh=Math.max(0,supplied-s.supplied);
        if(elapsed==0&&fresh==0)return s;
        int cost=s.mode==Mode.TOOLS?1:2;
        long batches=s.mode==Mode.PAUSE?0:Math.min(elapsed,s.stock/cost);
        long profit=batches*(s.mode==Mode.TOOLS?TOOLS:ARMS);
        // A large clock jump has no evidence of grain conditions on missed days.
        // Only existing iron may be worked. Credit the current delivery afterwards,
        // consuming even the part of a full wagon that did not fit the store.
        int stock=(int)Math.min(CAP,s.stock-batches*cost+Math.min(CAP,fresh)+(elapsed>0?local(grain):0));
        return new Shop(s.owner,s.since,s.opening,s.revision+1,days,s.supplied+fresh,s.mode,
                stock,s.till+profit,s.made+batches);
    }
    boolean settle(long clock,long supplied,int grain){
        if(clock<0||supplied<0||grain<1||grain>3)return false;
        var next=project(clock,supplied,grain);
        if(next==shop)return false;
        shop=next;
        return true;
    }
    private View describe(Shop s,long clock,long supplied,int grain){
        if(s==null)return new View(soldRevision,null,Mode.TOOLS,INITIAL,0,0,clock/DAY,supplied,PRICE,local(grain),ARMS,TOOLS);
        return new View(s.revision,s.owner,s.mode,s.stock,s.till,s.made,
                Math.max(clock/DAY,s.since/DAY+s.days),s.supplied,PRICE,local(grain),ARMS,TOOLS);
    }
    View view(UUID who,long dayTime,long supplied,int grainPrice){
        return describe(project(dayTime,supplied,grainPrice),dayTime,supplied,grainPrice);
    }
    boolean act(VoyageBook book,UUID who,long clock,View offer,long cash,Act act){
        if(book==null||book.works!=this||book.locked()||!Freight.carrier(who)||book.mounts.issued(who)||
                clock<0||act==null||offer==null||book.coins(who)!=cash)return false;
        long supplied=book.ironSupply();
        int grain=book.grainPrice(clock);
        var s=project(clock,supplied,grain);
        if(!describe(s,clock,supplied,grain).equals(offer))return false;
        if(act==Act.BUY){
            if(s!=null||cash<PRICE||soldRevision>=Freight.LIMIT)return false;
            book.credit(who,-PRICE);
            shop=new Shop(who,clock,supplied,soldRevision+1,0,supplied,Mode.TOOLS,INITIAL,0,0);
            soldRevision=0;
            return true;
        }
        if(s==null||!s.owner.equals(who)||s.revision>=Freight.LIMIT)return false;
        if(act==Act.SELL){
            // The same server-side quote includes any newly closed day.
            // Transfer the stock with the shop and pay its till exactly once.
            if(!canSell(cash,s.till))return false;
            book.credit(who,SALE+s.till);
            soldRevision=s.revision+1;
            office.relinquish();
            shop=null;
        }else if(act==Act.RELIEVE){
            if(!office.relieve(book,who,clock))return false;
            shop=s.change(s.mode,s.till);
        }else if(act==Act.TAKE||act==Act.LEAVE||act==Act.FIT){
            if(!office.order(book,who,offer,act))return false;
            shop=new Shop(s.owner,s.since,s.opening,s.revision+1,s.days,s.supplied,s.mode,
                    s.stock-(act==Act.FIT?1:0),s.till,s.made);
            book.setDirty();
        }else if(act==Act.COLLECT){
            if(s.till==0||cash>Long.MAX_VALUE-s.till)return false;
            book.credit(who,s.till);
            shop=s.change(s.mode,0);
        }else{
            Mode next=switch(act){
                case TOOLS->Mode.TOOLS;
                case ARMS->Mode.ARMS;
                case PAUSE->Mode.PAUSE;
                default->throw new IllegalStateException();
            };
            if(next==s.mode)return false;
            shop=s.change(next,s.till);
            book.setDirty();
        }
        return true;
    }

    private static CompoundTag row(Shop s){
        var t=new CompoundTag();
        t.putInt("v",1);
        t.putUUID("owner",s.owner);
        t.putLong("since",s.since);t.putLong("opening",s.opening);
        t.putLong("revision",s.revision);t.putLong("days",s.days);
        t.putLong("supplied",s.supplied);t.putString("mode",s.mode.name());
        t.putInt("stock",s.stock);t.putLong("till",s.till);t.putLong("made",s.made);
        return t;
    }
    private static CompoundTag sold(long revision){
        var t=new CompoundTag();
        t.putInt("v",2);
        t.putLong("sold",revision);
        return t;
    }
    void wrap(CompoundTag t){
        if(shop==null&&soldRevision==0){t.remove(KEY);t.remove(PREVIOUS);return;}
        t.putInt(PREVIOUS,t.getInt("version"));
        t.putInt("version",VERSION);
        t.put(KEY,office.attach(shop==null?sold(soldRevision):row(shop)));
    }
    int unwrap(CompoundTag t,int version){
        if(version!=VERSION){
            if(t.contains(KEY)||t.contains(PREVIOUS))throw invalid();
            return version;
        }
        int previous=t.getInt(PREVIOUS);
        var tag=t.getCompound(KEY);
        if(!t.contains("version",Tag.TAG_INT)||!t.contains(PREVIOUS,Tag.TAG_INT)||
                previous<1||previous>=VERSION)throw invalid();
        office.read(tag);
        if(tag.contains("sold")){
            long revision=tag.getLong("sold");
            if(revision<2||revision>Freight.LIMIT||!office.attach(sold(revision)).equals(tag))throw invalid();
            soldRevision=revision;
            return previous;
        }
        if(!tag.hasUUID("owner"))throw invalid();
        var s=new Shop(tag.getUUID("owner"),tag.getLong("since"),tag.getLong("opening"),
                tag.getLong("revision"),tag.getLong("days"),tag.getLong("supplied"),
                Mode.valueOf(tag.getString("mode")),tag.getInt("stock"),tag.getLong("till"),tag.getLong("made"));
        if(!Freight.carrier(s.owner)||s.since<0||s.days<0||s.days>(Long.MAX_VALUE-s.since)/DAY||
                s.opening<0||s.supplied<s.opening||s.supplied>Freight.LIMIT||
                s.revision<1||s.revision>Freight.LIMIT||s.made<0||s.made>s.days||
                s.till<0||s.till>s.made*ARMS||s.stock<0||s.stock>CAP||
                s.stock+s.made+office.issued()>INITIAL+s.days+(s.supplied-s.opening)||
                s.revision==1&&(s.days!=0||s.supplied!=s.opening||s.mode!=Mode.TOOLS)||
                // An issued fitting can open room in an otherwise full
                // store. Excess iron received before that point stays lost.
                s.days==0&&s.stock+office.issued()<Math.min(CAP,INITIAL+s.supplied-s.opening)||
                !office.attach(row(s)).equals(tag))
            throw invalid();
        shop=s;
        return previous;
    }
    void verify(VoyageBook book){
        if(shop!=null&&(!book.account(shop.owner)||shop.supplied!=book.ironSupply()))throw invalid();
        office.verify(book,owner(),shop==null?soldRevision:shop.revision);
    }
    private static IllegalArgumentException invalid(){return new IllegalArgumentException("invalid smithy deed");}
}
