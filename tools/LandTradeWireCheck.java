package cn.crownatlas;

import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.LandLedger.*;
import static cn.crownatlas.LandTradeWire.*;

/** Exercise the server's exact decision inputs, the packets crossing both
 * ways and the old port cargo screen when a horse also carries road freight. */
public final class LandTradeWireCheck {
    private static final UUID RIDER=new UUID(46,1),HORSE=new UUID(46,2),OTHER=new UUID(46,3);
    private static final int ACTOR=625;
    private static int checks,packets,orders;
    private static void check(boolean ok,String detail){
        if(!ok)throw new AssertionError(detail);
        checks++;
    }
    private static Page round(Page p){
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try{
            p.write(b);var copy=Page.read(b);
            check(copy.equals(p)&&!b.isReadable(),"quote roundtrip");
            packets++;return copy;
        }finally{b.release();}
    }
    private static Choice round(Choice order){
        var b=new FriendlyByteBuf(Unpooled.buffer());
        try{
            order.write(b);var copy=Choice.read(b);
            check(copy.equals(order)&&!b.isReadable(),"order roundtrip");
            packets++;return copy;
        }finally{b.release();}
    }
    private static void bad(Page p){
        try{round(p);throw new AssertionError("accepted "+p);}
        catch(IllegalArgumentException ok){checks++;}
    }
    private static void locations(){
        var north=new Vec3(3.5,79,-115.5);
        var inn=EscortTrail.RECEIVER;
        var bridge=new Vec3(inn.x(),inn.y(),inn.z());
        for(var pitch:SaddleYard.PITCHES)check(station(north,pitch)==Stop.NORTH,"missing horse pitch");
        for(var center:List.of(north,bridge)){
            var expected=center==north?Stop.NORTH:Stop.BRIDGE;
            var edge=center.add(12,0,0);var beyond=center.add(12.01,0,0);
            check(station(edge,edge)==expected&&station(edge,beyond)==Stop.ROAD&&
                    station(beyond,edge)==Stop.ROAD&&station(center,center.add(0,13,0))==Stop.ROAD,"station radius");
        }
        check(station(north,bridge)==Stop.ROAD&&station(bridge,north)==Stop.ROAD,"split station");
        var body=new AABB(-.7,0,0,.7,1.6,1.4);
        var eye=new Vec3(0,1.62,-2);var front=new Vec3(0,0,1);
        check(facing(eye,front,body)&&facing(eye.add(0,-.35,0),front,body),"release sneak");
        check(!facing(eye,front.reverse(),body)&&!facing(eye,new Vec3(1,0,0),body)&&
                !facing(eye.add(0,0,-5),front,body)&&!facing(new Vec3(0,1,-.03),front.reverse(),body),"backwards");
        check(SaddleFreight.near(25)&&!SaddleFreight.near(25.01),"walking range");
        // Longbridge after delivery. The player cannot move the camera in
        // the open quote while the horse can move out of the original ray.
        var player=new Vec3(129.93532639443882,84,1.6028224854339084);
        var horse=new Vec3(132.15,84,1.18);
        var eyes=player.add(0,1.62,0);
        var gaze=Vec3.directionFromRotation(3.8739502f,-135.94618f);
        var moved=new AABB(horse,horse.add(0,1.6,0)).inflate(.6982422,0,.6982422);
        check(station(player,horse)==Stop.BRIDGE&&SaddleFreight.near(player.distanceToSqr(horse)),"longbridge position");
        check(!facing(eyes,gaze,moved)&&attending(eyes,gaze,moved),"sidestep during repeat order");
        check(!attending(eyes,gaze.reverse(),moved)&&!attending(eyes,new Vec3(0,0,-1),moved)&&
                !attending(eyes,new Vec3(0,1,0),moved)&&!attending(eye.add(0,0,-5),front,body),"left interaction");
    }
    private static void bearing(Component line,String key,String direction,long distance){
        var text=(TranslatableContents)line.getContents();
        check(text.getKey().equals("journey.crownatlas.land."+key),"cargo goal "+key);
        Object[] args=text.getArgs();
        if(direction==null){
            check(args.length==0,"a generic hint must not contain a position");return;
        }
        check(args.length==2&&args[0].equals(CompanionWire.msg(direction))&&args[1].equals(distance),"station bearing");
    }
    private static void guidance(){
        var north=new Vec3(3.5,79,-115.5);
        var bridge=new Vec3(133.5,84,-2.5);
        var mid=new Vec3(3.5,84,-2.5);
        var feed=goal(mid,mid.add(0,1,0),1,0);
        bearing(feed,"goalFeed","e",130);
        bearing(goal(mid,mid.add(5,0,0),0,2),"goalIron","n",113);
        bearing(goal(north,north,1,0),"goalFeed","se",172);
        bearing(goal(bridge,bridge,0,1),"goalIron","nw",172);
        bearing(goal(mid,mid,1,1),"goalFeed","e",130);
        for(var target:List.of(north,bridge)){
            int grain=target==bridge?1:0;
            var edge=target.add(12,0,0);var outside=target.add(12.01,0,0);
            bearing(goal(edge,edge,grain,1-grain),"here",null,0);
            bearing(goal(edge,edge,1,1),"here",null,0);
            for(boolean rider:new boolean[]{true,false})
                bearing(goal(rider?edge:outside,rider?outside:edge,grain,1-grain),
                        grain==1?"goalFeed":"goalIron","w",12);
            bearing(goal(target,target.add(5.01,0,0),grain,1-grain),"ask",null,0);
            bearing(goal(target,mid,grain,1-grain),"ask",null,0);
        }
        check(goal(mid,mid,0,0)==null&&goal(mid,mid,2,0)==null&&goal(mid,mid,1,2)==null&&
                goal(mid,null,1,0)==null&&goal(mid,mid.add(0,Double.NaN,0),1,0)==null,"no valid cargo goal");
        var team=new EscortLedger.Company(RIDER);
        var field=EscortLedger.Place.FIELD;
        check(EscortWire.travelNotes(field,team,0,null)&&!EscortWire.travelNotes(field,team,0,feed),"feedback wins");
        for(var at:EscortLedger.Place.values())for(int salvage=0;salvage<=4;salvage++)
            check(EscortWire.travelNotes(at,team,salvage,null)==(at==field&&salvage==0),"post or salvage wins");
        team.start();
        check(!EscortWire.travelNotes(field,team,0,null),"escort wins");
        var last=CompanionBearing.note(mid,north,false);
        var both=EscortWire.notes(feed,last);
        check(EscortWire.notes(null,last)==last&&EscortWire.notes(feed,null)==feed&&
                both.getContents().equals(feed.getContents())&&both.getSiblings().equals(List.of(Component.literal("\n"),last))&&
                feed.getSiblings().isEmpty(),"cargo first, companion on its own line");
    }
    private static void manifest(int grain,int iron,int port){
        var a=new Freight.Bale(1,Freight.Good.SALT,Freight.Cord.RED,2);
        var b=new Freight.Bale(2,Freight.Good.SALT,Freight.Cord.BLUE,2);
        var v=new SaddleFreight.View(RIDER,HORSE,ACTOR,2,2,List.of(),List.of(a,b).subList(0,port),grain,iron);
        var packet=new SaddleFreightWire.Page(10,0,null,v);
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try{
            packet.write(buf);
            var parsed=SaddleFreightWire.Page.read(buf);
            check(!buf.isReadable()&&parsed.equals(packet)&&v.used()==port+iron+grain&&v.used()<=2,"horse slots");
            packets++;
        }catch(IllegalArgumentException invalid){check(port+grain+iron>2,"valid cargo refused");}
        finally{buf.release();}
    }
    private static void permissions(View v,long cash){
        var page=round(new Page(20,19,Result.OPEN,ACTOR,cash,v,false));
        var busy=new Pending(round(new Page(20,19,Result.OPEN,ACTOR,cash,v,true)),900,7);
        var q=new Pending(page,900,7);
        check(q.unchanged(v,cash,7)&&!q.unchanged(v,cash,8)&&!q.unchanged(v,cash^1,7),"cargo or purse changed");
        check(!q.permits(RIDER,round(new Choice(20,ACTOR,HORSE,v.revision(),null)),899),"cancelled");
        for(var action:Action.values()){
            var c=round(new Choice(20,ACTOR,HORSE,v.revision(),action));
            check(!busy.permits(RIDER,c,899),"escort not read only");
            boolean room=v.feed()+v.iron()+v.portSlots()<2;
            boolean valid=switch(v.stop()){
                case ROAD->false;
                case BRIDGE->action==Action.DELIVER&&v.feed()==1&&cash<=Long.MAX_VALUE-v.wage()||
                        action==Action.BUY_IRON&&room&&cash>=v.buy();
                case NORTH->action==Action.ACCEPT&&room&&v.feed()==0||
                        action==Action.RETURN&&v.feed()==1||
                        action==Action.SELL_IRON&&v.iron()>0&&cash<=Long.MAX_VALUE-v.sell();
            };
            check(q.permits(RIDER,c,899)==valid,"wrong button "+v+" "+action);
            check(!q.permits(RIDER,c,900)&&!q.permits(OTHER,c,899)&&
                    !q.permits(RIDER,new Choice(20,ACTOR,OTHER,v.revision(),action),899)&&
                    !q.permits(RIDER,new Choice(20,ACTOR+1,HORSE,v.revision(),action),899)&&
                    !q.permits(RIDER,new Choice(20,ACTOR,HORSE,v.revision()+1,action),899)&&
                    !q.permits(RIDER,new Choice(19,ACTOR,HORSE,v.revision(),action),899),"stale or foreign order");
        }
    }
    private static void trip(){
        var b=new VoyageBook();b.credit(RIDER,6);
        check(b.mounts.buy(b,RIDER,HORSE,12)&&b.coins(RIDER)==0,"real purchased horse");
        long token=90;var clock=1500L;
        for(var a:List.of(Action.ACCEPT,Action.RETURN,Action.ACCEPT,Action.DELIVER,Action.BUY_IRON,Action.SELL_IRON)){
            var here=a==Action.DELIVER||a==Action.BUY_IRON?Stop.BRIDGE:Stop.NORTH;
            var v=b.land.preview(RIDER,HORSE,here,clock,0,b.grainPrice(clock));
            long cash=b.coins(RIDER);
            var page=round(new Page(token,token-1,orders==0?Result.OPEN:Result.MOVED,ACTOR,cash,v,false));
            var q=new Pending(page,1900,b.market().revision);
            var order=round(new Choice(token,ACTOR,HORSE,v.revision(),a));
            check(q.permits(RIDER,order,1800)&&LandLedger.transaction(b,RIDER,HORSE,here,clock,v,cash,a),"order "+a);
            var live=b.land.preview(RIDER,HORSE,here,clock,0,b.grainPrice(clock));
            check(!q.unchanged(live,b.coins(RIDER),b.market().revision)&&
                    !LandLedger.transaction(b,RIDER,HORSE,here,clock,v,cash,a),"replay "+a);
            orders++;token++;
        }
        check(b.coins(RIDER)==7&&b.land.count(HORSE)==0&&b.land.delivered()==1&&b.land.supplied()==1,"round trip");
    }
    public static void main(String... args){
        locations();guidance();
        for(int g=0;g<=1;g++)for(int i=0;i<=2-g;i++)for(int p=0;p<=2;p++){
            manifest(g,i,p);
            for(var stop:Stop.values()){
                var v=new View(21,g,i,4,3,6,RIDER,HORSE,stop,1,p,2);
                var packet=new Page(9,8,Result.OPEN,ACTOR,0,v,false);
                if(g+i+p>2)bad(packet);
                else for(long cash:new long[]{0,2,3,6,Long.MAX_VALUE})permissions(v,cash);
            }
        }
        round(new Page(0,8,Result.AWAY,0,0,null,false));
        round(new Page(0,8,Result.STALE,0,0,null,false));
        bad(new Page(0,0,Result.STALE,0,0,null,false));
        bad(new Page(0,8,Result.MOVED,0,0,null,false));
        trip();
        System.out.println("LAND_TRADE_WIRE_OK checks="+checks+" packets="+packets+" orders="+orders);
    }
}
