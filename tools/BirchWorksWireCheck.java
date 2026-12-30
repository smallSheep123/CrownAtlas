package cn.crownatlas;

import io.netty.buffer.Unpooled;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.BirchWorks.*;
import static cn.crownatlas.BirchWorksWire.*;

/** The doorway, conversation and old balance are part of every approval.
 * Buttons that never send a purchase are covered by the client survey. */
public final class BirchWorksWireCheck {
    private static final UUID OWNER=new UUID(47,1),SMITH=new UUID(47,2),OTHER=new UUID(47,3);
    private static final int ACTOR=204,SESSION=7;
    private static int checks,packets,orders,steps;
    private static void check(boolean value,String why){
        if(!value)throw new AssertionError(why);
        checks++;
    }
    private static Page round(Page page){
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try{
            page.write(buf);var copy=Page.read(buf);
            check(!buf.isReadable()&&copy.equals(page),"offer roundtrip");
            packets++;return copy;
        }finally{buf.release();}
    }
    private static Choice round(Choice c){
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try{
            c.write(buf);var copy=Choice.read(buf);
            check(!buf.isReadable()&&copy.equals(c),"order roundtrip");
            packets++;return copy;
        }finally{buf.release();}
    }
    private static void bad(Page page){
        try{round(page);throw new AssertionError("accepted invalid offer");}
        catch(IllegalArgumentException expected){checks++;}
    }
    private static void room(){
        var plan=new HouseholdPlan(1,SettlementPlan.Use.FORGE);
        check(plan.floor==114&&plan.id.equals(HouseholdPlan.SMITH),"smith moved");
        var visitor=new Vec3(-108.5,114,-783.5);
        var eye=visitor.add(0,1.62,0);
        var last=plan.circuit.get(0).feet();
        for(var s:plan.circuit){
            var a=new Vec3(last.x(),114,last.z());
            var b=new Vec3(s.feet().x(),114,s.feet().z());
            for(int n=0;n<=40;n++){
                var pos=a.lerp(b,n/40.);
                check(inside(visitor,pos),"shop aisle rejected "+pos);
                check(!inside(visitor.add(0,1,0),pos)&&!inside(visitor,pos.add(0,1,0))&&
                        !inside(pos.add(5.01,0,0),pos),"outside shop");
                var look=pos.add(0,1.28,0).subtract(eye).normalize();
                var body=new AABB(pos.x-.3,pos.y,pos.z-.3,pos.x+.3,pos.y+1.83,pos.z+.3);
                check(facing(eye,look,body)&&!facing(eye,look.reverse(),body),"back to smith");
                steps++;
            }
            last=s.feet();
        }
        var smith=new Vec3(last.x(),114,last.z());
        for(int sign:new int[]{-1,1}){
            var wall=new Vec3(plan.x(sign*plan.lot.a(),0)+.5,114,plan.z(sign*plan.lot.a(),0)+.5);
            check(!inside(wall,smith),"sale through wall");
        }
        check(HouseholdPlan.daytime(12499)&&!HouseholdPlan.daytime(12500)&&
                !HouseholdPlan.daytime(22999)&&HouseholdPlan.daytime(23000),"outside business hours");
    }
    private static View quote(VoyageBook b,long clock){
        return b.works.view(OWNER,clock,b.ironSupply(),b.grainPrice(clock));
    }
    private static Page packet(long token,long cash,View v){
        return new Page(token,token-1,OWNER,ACTOR,SMITH,SESSION,cash,v,1);
    }
    private static void forecastCheck(){
        var b=new VoyageBook();
        var j=b.bridge.journey;
        check(forecast(b,1500)==1&&j.schedule(540,1500,3,false),"ordinary supply");
        for(int t=560;!j.finished()&&t<6000;t+=20)j.tick(t,t+960L,3,false,false);
        check(j.finished()&&j.trip().stolen()==2&&j.trip().sold()==0,"lost grain");
        var loss=round(new Page(5,4,OWNER,ACTOR,SMITH,SESSION,b.coins(OWNER),quote(b,7000),forecast(b,7000)));
        check(loss.view().local()==1&&loss.tomorrow()==0&&b.tomorrowGrain(7000)==3,"tomorrow's shortage");
        var recovery=round(new Page(6,5,OWNER,ACTOR,SMITH,SESSION,b.coins(OWNER),quote(b,31000),forecast(b,31000)));
        check(recovery.view().local()==0&&recovery.tomorrow()==1&&b.tomorrowGrain(31000)==2,"today's shortage");
        bad(new Page(7,6,OWNER,ACTOR,SMITH,SESSION,b.coins(OWNER),quote(b,31000),2));
        check(j.schedule(30100,31000,3,false),"forest detour");
        for(int t=30120;!j.finished()&&t<35000;t+=20)j.tick(t,t+900L,3,false,false);
        check(j.finished()&&j.trip().sold()==4&&b.tomorrowGrain(36000)==1&&
                forecast(b,36000)==1&&quote(b,36000).local()==0,"detour restores supply only tomorrow");
    }
    private static void order(VoyageBook b,long at,Act act){
        long cash=b.coins(OWNER),token=orders+1L;
        var v=quote(b,at);
        var q=new Pending(round(packet(token,cash,v)),900);
        var c=round(new Choice(token,ACTOR,SMITH,SESSION,v.revision(),act));
        check(q.permits(OWNER,c,899)&&q.current(v,cash),"unavailable "+act);
        check(!q.current(v,cash+1)&&!q.current(quote(b,at+24000),cash),"purse or date changed");
        check(!q.permits(OTHER,c,899)&&!q.permits(OWNER,c,900)&&
                !q.permits(OWNER,new Choice(token+1,ACTOR,SMITH,SESSION,v.revision(),act),8)&&
                !q.permits(OWNER,new Choice(token,ACTOR+1,SMITH,SESSION,v.revision(),act),8)&&
                !q.permits(OWNER,new Choice(token,ACTOR,OTHER,SESSION,v.revision(),act),8)&&
                !q.permits(OWNER,new Choice(token,ACTOR,SMITH,SESSION+1,v.revision(),act),8)&&
                !q.permits(OWNER,new Choice(token,ACTOR,SMITH,SESSION,v.revision()+1,act),8),"changed conversation");
        check(b.works.act(b,OWNER,at,v,cash,act),"refused "+act);
        var next=quote(b,at);
        check(!q.current(next,b.coins(OWNER))&&!b.works.act(b,OWNER,at,v,cash,act)&&
                !new Pending(packet(token+1,b.coins(OWNER),next),1600).permits(OWNER,c,901),"replayed "+act);
        orders++;
    }
    private static void shop(){
        var b=new VoyageBook();
        var preview=quote(b,1500);
        check(preview.owner()==null&&preview.price()==36&&preview.stock()==2&&preview.revision()==0,"price");
        for(var a:Act.values()){
            check(!allowed(round(packet(1,35,preview)),a),"unfunded");
            check(allowed(round(packet(1,36,preview)),a)==(a==Act.BUY),"no deed");
        }
        check(b.works.owner()==null&&!b.account(OWNER)&&!b.isDirty(),"preview created an account");
        b.credit(OWNER,30);
        order(b,1500,Act.BUY);
        check(OWNER.equals(b.works.owner())&&b.coins(OWNER)==0,"charge");
        var v=quote(b,1500);
        check(!allowed(packet(2,36,v),Act.BUY)&&!allowed(packet(2,0,v),Act.COLLECT)&&
                !allowed(packet(2,0,v),Act.TOOLS),"empty till or same order");
        var stranger=new Page(2,1,OTHER,ACTOR,SMITH,SESSION,999,v,1);
        for(var a:Act.values())check(!allowed(stranger,a),"stranger");
        order(b,1500,Act.ARMS);
        v=quote(b,25500);
        check(v.mode()==Mode.ARMS&&v.till()==5&&v.stock()==1&&v.made()==1,"arms projection");
        check(!allowed(packet(4,Long.MAX_VALUE,v),Act.COLLECT),"overflow payout");
        order(b,25500,Act.COLLECT);
        order(b,25500,Act.PAUSE);
        v=quote(b,49500);
        check(b.coins(OWNER)==5&&v.mode()==Mode.PAUSE&&v.till()==0&&v.stock()==2&&v.made()==1,"pause");
        order(b,49500,Act.TOOLS);
        order(b,73500,Act.COLLECT);
        check(b.coins(OWNER)==7&&quote(b,73500).till()==0&&quote(b,73500).made()==2,"net total");
        var due=quote(b,97500);
        check(Act.SELL.ordinal()==5&&due.till()==2&&allowed(packet(7,Long.MAX_VALUE-26,due),Act.SELL)&&
                !allowed(packet(7,Long.MAX_VALUE-25,due),Act.SELL),"full sale price and overflow");
        order(b,97500,Act.SELL);
        var vacant=round(packet(orders+1,b.coins(OWNER),quote(b,97500)));
        check(vacant.previous()==orders&&vacant.view().owner()==null&&vacant.cash()==33&&
                vacant.view().revision()==due.revision()+1&&vacant.view().stock()==2&&
                vacant.view().till()==0&&vacant.view().made()==0,"vacant page after transfer");
        for(var a:Act.values())check(!allowed(vacant,a),"no sale or free buyback on a vacant page");
        b.credit(OWNER,3);
        order(b,97500,Act.BUY);
        order(b,97500,Act.SELL);
        check(quote(b,97500).owner()==null&&b.coins(OWNER)==24,"no second profit");
        round(new Page(0,5,OWNER,ACTOR,SMITH,SESSION,0,null,0));
        bad(new Page(0,0,OWNER,ACTOR,SMITH,SESSION,0,null,0));
        bad(new Page(5,5,OWNER,ACTOR,SMITH,SESSION,0,v,1));
        bad(packet(5,-1,v));
        bad(packet(5,30,new View(10,OWNER,Mode.PAUSE,7,0,0,0,0,PRICE,1,5,2)));
    }
    public static void main(String... args){
        room();shop();forecastCheck();
        System.out.println("BIRCH_WORKS_WIRE_OK checks="+checks+" steps="+steps+" packets="+packets+" orders="+orders);
    }
}
