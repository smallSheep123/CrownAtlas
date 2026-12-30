package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import static cn.crownatlas.SaddleFreight.*;
import static cn.crownatlas.SaddleFreightWire.*;

/** Round-trip the real packets, including duplicate-looking lots, stale
 * offers and closing the screen while the latest receipt is still in flight. */
public final class SaddleFreightWireCheck {
    private static int checks,packets;
    private static final UUID RIDER=new UUID(45,1),HORSE=new UUID(45,2),OTHER=new UUID(45,3);
    private static final int ACTOR=4321;
    private static void check(boolean ok){if(!ok)throw new AssertionError();checks++;}
    private static Page round(Page p){
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try{
            p.write(b);var received=Page.read(b);
            check(!b.isReadable()&&received.equals(p));
            packets++;return received;
        }finally{b.release();}
    }
    private static Choice round(Choice c){
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try{
            c.write(b);var received=Choice.read(b);
            check(!b.isReadable()&&received.equals(c));
            packets++;return received;
        }finally{b.release();}
    }
    private static void bad(Page p){
        try{round(p);throw new AssertionError("accepted invalid page");}
        catch(IllegalArgumentException ok){checks++;}
    }
    private static void pair(Freight.Good g,Freight.Cord cord){
        long revision=Freight.LIMIT-3;
        var a=new Freight.Bale(revision-3,g,cord,g.cost);
        var b=new Freight.Bale(revision-2,g,cord,g.cost);
        var c=new Freight.Bale(revision-1,g,cord,g.cost+3);
        long token=Long.MAX_VALUE-4;
        var v=new View(RIDER,HORSE,ACTOR,revision,2,List.of(a,b),List.of(c));
        var initial=round(new Page(token,0,null,v));
        var q=new Pending(initial,1020);
        var load=round(new Choice(token,ACTOR,HORSE,revision,b.serial(),true));
        var unload=round(new Choice(token,ACTOR,HORSE,revision,c.serial(),false));
        check(q.permits(RIDER,load,1019)&&q.permits(RIDER,unload,1019));
        check(!q.permits(OTHER,load,1019)&&!q.permits(RIDER,load,1020));
        check(!q.permits(RIDER,new Choice(token,ACTOR+1,HORSE,revision,b.serial(),true),1019));
        check(!q.permits(RIDER,new Choice(token,ACTOR,OTHER,revision,b.serial(),true),1019));
        check(!q.permits(RIDER,new Choice(token,ACTOR,HORSE,revision+1,b.serial(),true),1019));
        check(!q.permits(RIDER,new Choice(token,ACTOR,HORSE,revision,1,true),1019));
        check(!q.permits(RIDER,new Choice(token,ACTOR,HORSE,revision,c.serial(),true),1019));
        check(!q.permits(RIDER,new Choice(token,ACTOR,HORSE,revision,b.serial(),false),1019));
        check(!q.permits(RIDER,round(new Choice(token,ACTOR,HORSE,revision,0,false)),1019));
        var after=new View(RIDER,HORSE,ACTOR,revision+1,2,List.of(a),List.of(c,b));
        var next=round(new Page(token+1,token,Result.MOVED,after));
        var newer=new Pending(next,1700);
        check(!newer.permits(RIDER,load,1019)&&!newer.permits(RIDER,unload,1019));
        check(!newer.permits(RIDER,new Choice(token,ACTOR,HORSE,revision+1,b.serial(),false),1019));
        check(newer.permits(RIDER,round(new Choice(token+1,ACTOR,HORSE,revision+1,b.serial(),false)),1019));
        round(new Page(token+2,token+1,Result.FULL,after));
        round(new Page(0,token+2,Result.STALE,null));
        round(new Page(0,token+2,Result.AWAY,null));
        round(new Page(0,token+2,Result.LOCKED,null));
        bad(new Page(token,token,Result.STALE,v));
        bad(new Page(token,0,null,new View(RIDER,HORSE,ACTOR,revision,1,List.of(a,b),List.of(c))));
        bad(new Page(token,0,null,new View(RIDER,HORSE,ACTOR,revision,1,List.of(a),List.of(a))));
        bad(new Page(token,0,null,new View(RIDER,HORSE,ACTOR,revision,1,List.of(a),List.of(c,c))));
        bad(new Page(token,0,null,new View(RIDER,HORSE,ACTOR,revision,1,List.of(),List.of(a,b,c))));
        bad(new Page(token,0,null,new View(RIDER,HORSE,ACTOR,1,1,List.of(),List.of(a))));
    }
    public static void main(String...args){
        for(var g:Freight.GOODS)for(var cord:Freight.CORDS)pair(g,cord);
        round(new Page(17,0,null,new View(RIDER,HORSE,ACTOR,0,2,List.of(),List.of())));
        round(new Page(19,0,null,new View(RIDER,HORSE,ACTOR,0,1,List.of(),List.of())));
        System.out.println("SADDLE_FREIGHT_WIRE_OK checks="+checks+" packets="+packets);
    }
}
