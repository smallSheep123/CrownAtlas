package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** The local captain can accept one suggestion from a returning volunteer.
 * The two existing rear infantry remain in their files until the signal.
 * A receipt retained here is a reference only, never a claim on the purse. */
final class SandReserve {
    static final int AUTO=400;
    private final SandFront field;
    private final Map<UUID,SandWages.Entry[]> citations=new TreeMap<>();
    private long earliest;
    private record Order(UUID batch,UUID who,int side,long sent){}
    private Order order;
    private SandFlank flank;

    SandReserve(SandFront field){this.field=field;}
    long earliest(){return earliest;}
    int side(){return order==null?0:order.side;}
    long signalTick(){return order==null?-1:order.sent;}
    boolean sponsor(UUID who,int side){
        return order!=null&&order.who.equals(who)&&order.side==side;
    }
    private SandWages.Entry citation(UUID who,int side){
        var rows=citations.get(who);
        return rows==null?null:rows[side-1];
    }
    private void add(UUID who,SandWages.Entry win){
        require(win.victory());
        var rows=citations.computeIfAbsent(who,k->new SandWages.Entry[2]);
        require(rows[win.side()-1]==null);
        var other=rows[2-win.side()];
        require(other==null||!win.batch().equals(other.batch())&&
                (win.opened()>=other.closed()+SandFront.REST||other.opened()>=win.closed()+SandFront.REST));
        rows[win.side()-1]=win;
        earliest=Math.max(earliest,win.closed()+SandFront.REST);
    }
    // Called only when accepting a proposal or superseding a wage. Merely
    // examining a flag must not migrate either of the two old save files.
    void remember(VoyageBook b,UUID who){
        var win=b.wages.previous(b,field,who);
        if(win==null||!win.victory()||citation(who,win.side())!=null)return;
        var other=citation(who,3-win.side());
        if(other!=null&&win.opened()<other.closed()+SandFront.REST)return;
        add(who,win);field.setDirty();
    }
    boolean eligible(VoyageBook b,UUID who,int side,long now){
        if(field.phase()!=Phase.STANDOFF||now<field.opened()||field.remaining(now)==0||
                side<1||side>2||field.sideOf(who)!=side||b==null||order!=null&&!sponsor(who,side))return false;
        var previous=b.wages.previous(b,field,who);
        if(previous==null)return false;
        var win=citation(who,side);
        if(win!=null)return previous.equals(win)||previous.opened()>=win.closed()+SandFront.REST;
        var other=citation(who,3-side);
        return previous.victory()&&previous.side()==side&&
                (other==null||previous.opened()>=other.closed()+SandFront.REST);
    }
    boolean propose(VoyageBook b,UUID who,UUID batch,int side,long now,boolean hold){
        if(!eligible(b,who,side,now)||!field.batch().equals(batch)||hold==(order!=null))return false;
        if(hold){
            remember(b,who);
            order=new Order(batch,who,side,-1);
        }else order=null;
        field.setDirty();return true;
    }
    void withdraw(UUID who){
        if(order!=null&&order.who.equals(who))order=null;
    }
    void clear(){order=null;flank=null;}
    private static int west(int side){return side==1?1:5;}
    boolean survivors(){
        if(order==null)return false;
        int first=west(order.side);
        return field.hp(first)>0||field.hp(first+6)>0;
    }
    int remaining(long now){
        if(order==null||order.sent>=0||field.phase()!=Phase.WAR||now<field.tick()||!survivors())return 0;
        long elapsed=SandFront.BATTLE-field.remaining(now);
        return (int)Math.max(0,AUTO-elapsed);
    }
    private boolean assigned(int i){
        return order!=null&&(i==west(order.side)||i==west(order.side)+6)&&field.hp(i)>0;
    }
    boolean holding(int i,long now){
        return assigned(i)&&remaining(now)>0;
    }
    // A sent signal is final for living actors, even if level.dat lags its
    // saved tick. Catch-up must still honour the hold in earlier intervals.
    boolean heldAtStart(int i,long at){
        return assigned(i)&&field.phase()==Phase.WAR&&at>=field.tick()&&
                at<(order.sent<0?field.tick()+AUTO:order.sent);
    }
    boolean release(UUID who,UUID batch,int side,long now){
        if(!sponsor(who,side)||!order.batch.equals(batch)||order.sent>=0||
                field.sideOf(who)!=side||!field.signalWindow(now)||remaining(now)==0)return false;
        order=new Order(batch,who,side,now);
        field.setDirty();return true;
    }
    SandFlank flank(){return flank;}
    boolean canFlank(UUID who,int side,long now){
        return sponsor(who,side)&&remaining(now)>0&&field.signalWindow(now)&&
                new SandFlank(side,now).possible(field);
    }
    boolean flank(UUID who,UUID batch,int side,long now){
        if(!canFlank(who,side,now)||!release(who,batch,side,now))return false;
        flank=new SandFlank(side,now);
        return true;
    }

    void save(CompoundTag t){
        if(citations.isEmpty())return;
        t.putInt("v",flank==null?2:3);
        var list=new ListTag();
        citations.forEach((who,rows)->{
            for(var win:rows)if(win!=null)list.add(SandWages.row(who,win));
        });
        t.put("citations",list);
        if(order==null)return;
        var o=new CompoundTag();
        o.putUUID("batch",order.batch);o.putUUID("who",order.who);
        o.putInt("side",order.side);o.putLong("sent",order.sent);
        if(flank!=null)o.put("west",flank.save());
        t.put("reserve",o);
    }
    private static void require(boolean ok){
        if(!ok)throw new IllegalArgumentException("invalid Sandford reserve");
    }
    void restore(CompoundTag t){
        int version=t.getInt("v");
        if(version!=2&&version!=3)return;
        for(var value:t.getList("citations",Tag.TAG_COMPOUND)){
            var row=(CompoundTag)value;
            var win=SandWages.receipt(row);
            require(!win.batch().equals(field.batch()));
            add(row.getUUID("player"),win);
        }
        require(!citations.isEmpty()&&(field.batch()==null||earliest<=field.opened()));
        if(!t.contains("reserve"))return;
        var o=t.getCompound("reserve");
        var batch=o.getUUID("batch");var who=o.getUUID("who");
        int side=o.getInt("side");long sent=o.getLong("sent");
        require(batch.equals(field.batch())&&side>0&&side<=2&&field.sideOf(who)==side&&citation(who,side)!=null);
        require(sent==-1||field.phase()==Phase.WAR&&sent>=field.tick()&&sent<field.tick()+AUTO&&
                sent<=field.signalThrough());
        order=new Order(batch,who,side,sent);
        if(version==3)flank=SandFlank.read(field,side,sent,o.getCompound("west"));
    }
}
