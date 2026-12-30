package cn.crownatlas;

import java.io.IOException;
import java.util.Arrays;
import java.util.Random;
import java.util.UUID;
import static cn.crownatlas.Rations.*;

/**
 * Optional standalone workload. Run rationSoak separately from the regular checks.
 * A reference ledger keeps the receipt day and delivery day separate, without
 * reading production counters or consuming random numbers in the assertions.
 * No Minecraft client, level, wall clock, threads, files or network.
 */
public final class RationSoak {
    private static final int SIZE=24,STEPS=65_000,PER_STALL=4;
    private static final long SEED=0x12345678L;
    private static final Kind[] KINDS=Kind.values();
    private final UUID[] owners=new UUID[SIZE];
    private final int[] wallet=new int[SIZE];
    private final Kind[] bags=new Kind[SIZE];
    private final long[] bought=new long[SIZE],serial=new long[SIZE];
    private final long[][] delivered=new long[SIZE][2];
    private final int[] left=new int[2];
    private int operation,purchases,returns,payments,restores,denied,rewinds;
    private int soldOut,oldRefund,oldDelivery,turnaways;
    private long batch,revision;
    private VoyageBook book=new VoyageBook();

    private RationSoak(){
        for(int i=0;i<SIZE;i++){
            owners[i]=new UUID(334,i+1);wallet[i]=6;
            Arrays.fill(delivered[i],-1);
        }
        Arrays.fill(left,PER_STALL);
    }
    private void require(boolean ok,String test){
        if(!ok)throw new AssertionError(test+" seed="+SEED+" operation="+operation+" batch="+batch+" rev="+revision);
    }
    private int shelf(int k,long day){return day==batch?left[k]:PER_STALL;}
    private Action expected(int person,Kind kind,boolean dock,boolean open,long day){
        if(!open)return Action.CLOSED;
        if(bags[person]!=null)return dock?Action.GIVE:bags[person]==kind?Action.RETURN:Action.CARRY;
        int k=kind.ordinal();
        if(delivered[person][k]==day)return Action.DONE;
        if(shelf(k,day)==0)return Action.EMPTY;
        return wallet[person]<1?Action.POOR:Action.BUY;
    }
    private void completed(int person,Kind kind,long day,Action action){
        if(day>batch)Arrays.fill(left,PER_STALL);
        batch=day;revision++;
        switch(action){
            case BUY->{
                purchases++;wallet[person]--;
                bags[person]=kind;bought[person]=day;serial[person]=revision;
                left[kind.ordinal()]--;
            }
            case RETURN->{
                returns++;wallet[person]++;bags[person]=null;
                if(bought[person]==day)left[kind.ordinal()]++;
                else oldRefund++;
            }
            case GIVE->{
                payments++;wallet[person]+=3;
                delivered[person][bags[person].ordinal()]=day;
                if(bought[person]<day)oldDelivery++;
                bags[person]=null;
            }
            default->throw new AssertionError(action);
        }
    }
    private void compare(long clock,long day){
        var r=book.rations;
        require(!book.locked()&&r.revision()==revision&&r.day(clock)==day,"revision");
        for(var kind:KINDS){
            int stock=r.left(kind,clock);
            require(stock>=0&&stock<=PER_STALL&&stock==shelf(kind.ordinal(),day),"shared inventory");
        }
        int outstanding=0,balance=0;
        for(int i=0;i<SIZE;i++){
            var id=owners[i];
            var order=r.ticket(id);
            require(book.coins(id)==wallet[i],"wrong purse");
            require(parcel(r.emblem(id))==bags[i],"wrong shoulder");
            if(bags[i]!=null){
                outstanding++;
                require(order!=null&&order.kind()==bags[i]&&order.serial()==serial[i]&&order.batch()==bought[i],
                        "ticket changed");
            }else require(order==null,"extra ticket");
            for(Kind kind:KINDS)require(r.served(id,kind,clock)==(delivered[i][kind.ordinal()]==day),"day flags");
            balance+=wallet[i];
        }
        require(balance+outstanding==6*SIZE+payments*2&&outstanding==purchases-returns-payments,"money conservation");
    }
    private void run()throws IOException{
        var random=new Random(SEED);
        long elapsed=0;
        var original=RationCheck.save(book);
        require(original.getInt("version")==1&&!original.contains(KEY),"pre-order schema");
        book=VoyageBook.read(original);
        for(operation=0;operation<STEPS;operation++){
            int i=random.nextInt(SIZE);
            var id=owners[i];
            boolean open=random.nextInt(12)!=0;
            elapsed+=random.nextInt(620);
            long clock=elapsed;
            if((operation&31)==1){clock=Math.max(0,elapsed-30_000);rewinds++;}
            var r=book.rations;
            long day=Math.max(batch,clock/24_000);
            var kind=KINDS[random.nextInt(2)];
            boolean dock=bags[i]!=null&&random.nextBoolean();
            var target=dock?DESTINATION:kind.seller;
            var action=expected(i,kind,dock,open,day);
            require(r.check(book,id,target,open,clock)==action,"offer");
            if(action==Action.BUY||action==Action.RETURN||action==Action.GIVE){
                long old=revision,cash=wallet[i];
                require(r.commit(book,id,target,open,clock,action,old,day,cash)==action,"checkout");
                completed(i,kind,day,action);
                require(r.commit(book,id,target,open,clock,action,old,day,cash)==Action.STALE,"replay");
            }else{
                denied++;
                if(action==Action.EMPTY)soldOut++;
                if(action==Action.DONE)turnaways++;
                // A caller deliberately ignoring the disabled option can't charge.
                var attempt=dock?Action.GIVE:bags[i]==null?Action.BUY:Action.RETURN;
                require(!r.commit(book,id,target,open,clock,attempt,revision,day,wallet[i]).enabled(),"disabled action");
            }
            if(operation%53==0){
                book=RationCheck.reload(book);restores++;
                var tag=RationCheck.save(book);
                require(revision==0?tag.getInt("version")==1:
                        tag.getInt("version")==7&&tag.getInt("shipping")==1,"lost shipping version");
            }
            compare(clock,day);
        }
        require(purchases==9158&&returns==3072&&payments==6083&&denied==46687&&batch==841&&
                rewinds==2032&&restores==1227&&oldRefund>0&&oldDelivery>0&&soldOut>0&&turnaways>0,"coverage drift");
        System.out.printf("RATION_SOAK_OK seed=%d users=%d calls=%d days=%d purchase=%d refund=%d give=%d "+
                        "denied=%d replays=%d rewind=%d binary=%d soldOut=%d served=%d oldRefund=%d oldGive=%d%n",
                SEED,SIZE,STEPS,batch,purchases,returns,payments,denied,revision,rewinds,restores,
                soldOut,turnaways,oldRefund,oldDelivery);
    }
    public static void main(String[] args)throws IOException{new RationSoak().run();}
}
