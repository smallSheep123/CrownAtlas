package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import static cn.crownatlas.EscortLedger.*;
import static cn.crownatlas.FreeMarchRoster.Change.*;

/** Uses the real purse/roster, compressed NBT and
 * movement decisions without starting a client or installing any listener. */
public final class FreeMarchCheck {
    private static final UUID OWNER=new UUID(41,1), OTHER=new UUID(41,2);
    private static int checks,saves;
    private static void check(boolean ok,String why){
        checks++;
        if(!ok)throw new AssertionError(why);
    }
    private static void click(VoyageBook b,Act act,int slot){
        var c=b.escorts.view(OWNER);
        check(b.escorts.act(b,OWNER,Place.FARM,act,slot,c.revision,b.coins(OWNER),0,2,true)==Answer.OK,
                "could not place "+act);
    }
    private static VoyageBook restore(VoyageBook b)throws Exception{
        var out=new ByteArrayOutputStream();
        var data=b.save(new CompoundTag());
        NbtIo.writeCompressed(data,out);
        var copy=VoyageBook.read(NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray())));
        check(!copy.locked()&&copy.coins(OWNER)==b.coins(OWNER)&&copy.save(new CompoundTag()).equals(data),
                "unexpected ledger mutation");
        var c=copy.escorts.live(OWNER);
        check(c.stage==Stage.HOME&&c.run==null&&c.hp[MULE]==0&&c.metres==0&&c.last==Result.NONE&&
                c.delivered==0&&c.failed==0&&c.falling==0&&!c.spoils&&c.recovered.isEmpty()&&
                copy.escorts.quote(0)==2&&copy.escorts.tomorrow(0)==2,"march polluted the contract");
        for(int i=0;i<MULE;i++)check(c.feet[i]==null&&c.effort[i]==null,"local coordinates leaked into HOME");
        saves++;
        return copy;
    }
    private static void hires()throws Exception{
        var b=new VoyageBook();
        check(FreeMarchRoster.start(b,OWNER,0)==null&&b.escorts.live(OWNER)==null,"empty march");
        var disabled=new FreeMarch();
        check(!disabled.travelling(OWNER)&&disabled.present()==0,"activated without opt-in");
        for(int i=0;i<GUARDS;i++)click(b,Act.HIRE,i);
        var c=b.escorts.live(OWNER);
        check(FreeMarchRoster.start(b,OWNER,c.revision-1)==null&&FreeMarchRoster.start(b,OTHER,c.revision)==null,
                "wrong owner or old quote");
        var walk=FreeMarchRoster.start(b,OWNER,c.revision);
        var slot=walk.hire(1);
        check(slot!=null&&walk.rank(2)==2&&!slot.walkId().equals(walk.hire(2).walkId()),"slot identity");
        check(walk.damage(new FreeMarchRoster.Hire(OTHER,1,1),0)==NONE,"foreign casualty");
        for(float h:new float[]{Float.NaN,Float.NEGATIVE_INFINITY,-1,20,21})
            check(walk.damage(slot,h)==NONE&&c.hp[1]==20,"invalid damage");
        check(walk.damage(slot,7.5f)==WOUNDED&&walk.damage(slot,9)==NONE&&c.hp[1]==7.5f&&b.isDirty(),"lost wound");
        b=restore(b);c=b.escorts.live(OWNER);
        check(c.hp[1]==7.5f&&c.count()==3&&c.dead==0&&b.coins(OWNER)==3,"wound changed on reload");
        walk=FreeMarchRoster.start(b,OWNER,c.revision);
        check(slot.walkId().equals(walk.hire(1).walkId()),"changed hire on reload");
        click(b,Act.HEAL,1);
        check(c.hp[1]==FULL&&b.coins(OWNER)==2,"counter healing");
        check(walk.damage(slot,0)==DEAD&&walk.damage(slot,0)==NONE&&walk.hire(1)==null&&
                walk.rank(2)==1&&c.count()==2&&c.dead==1,"death counted twice");
        click(b,Act.HIRE,1);
        check(!slot.walkId().equals(walk.hire(1).walkId())&&walk.damage(slot,0)==NONE&&
                c.hp[1]==20&&c.dead==1&&b.coins(OWNER)==1,"stale body hit replacement");
        var replacement=walk.hire(1);
        click(b,Act.START,0);
        check(!walk.canWalk()&&walk.damage(replacement,0)==NONE&&c.hp[1]==20&&
                FreeMarchRoster.start(b,OWNER,c.revision)==null,"two controllers on a convoy");
        var book=new VoyageBook();
        click(book,Act.HIRE,2);click(book,Act.KIT,2);
        var live=book.escorts.live(OWNER);
        var one=FreeMarchRoster.start(book,OWNER,live.revision);
        check(one.rank(2)==0&&live.kit(2),"sparse armoured slot");
        check(one.damage(one.hire(2),0)==DEAD&&!live.kit(2)&&!one.canWalk(),"death kept armour");
        var saved=restore(book);
        check(saved.escorts.live(OWNER).dead==1&&saved.coins(OWNER)==1,"armour refunded");
    }
    private static void casualties()throws Exception{
        for(int mask=0;mask<8;mask++){
            var b=new VoyageBook();
            for(int i=0;i<GUARDS;i++)click(b,Act.HIRE,i);
            var c=b.escorts.live(OWNER);
            var r=FreeMarchRoster.start(b,OWNER,c.revision);
            for(int i=0;i<GUARDS;i++){
                boolean death=(mask&(1<<i))!=0;
                check(r.damage(r.hire(i),death?0:4.25f+i)==(death?DEAD:WOUNDED),"wrong wound");
            }
            var reload=restore(b);
            var saved=reload.escorts.live(OWNER);
            check(saved.dead==Integer.bitCount(mask)&&saved.dead+saved.count()==3&&reload.coins(OWNER)==3,
                    "wrong survivor count");
            for(int i=0;i<GUARDS;i++)check(saved.hp[i]==c.hp[i]&&saved.issue[i]==1&&saved.trips[i]==0,
                    "unexpected soldier growth");
        }
    }
    private static void handoff()throws Exception{
        for(int hires:new int[]{1,3}){
            var b=new VoyageBook();
            for(int i=0;i<hires;i++)click(b,Act.HIRE,i);
            var c=b.escorts.live(OWNER);
            var patrol=FreeMarchRoster.start(b,OWNER,c.revision);
            // Neither special K action may fall through to a priced ledger
            // action. The wire and live level validate the actual toggle.
            var before=b.save(new CompoundTag());
            for(var order:new Act[]{Act.FOLLOW,Act.STAND_DOWN})for(var place:Place.values()){
                check(b.escorts.act(b,OWNER,place,order,0,c.revision,b.coins(OWNER),0,2,true)==Answer.CHANGED&&
                        b.save(new CompoundTag()).equals(before),"wire-only order accepted by ledger");
            }
            long stale=c.revision;
            for(int i=0;i<hires;i++)check(patrol.damage(patrol.hire(i),15-i)==WOUNDED,"missed patrol wound");
            check(FreeMarchRoster.start(b,OWNER,stale)==null,"pre-wound quote remained valid");
            var old=patrol.hire(0);
            b=restore(b);c=b.escorts.live(OWNER);
            patrol=FreeMarchRoster.start(b,OWNER,c.revision);
            check(old.equals(patrol.hire(0)),"replaced the same recruit on a second outing");
            if(hires==1)click(b,Act.KIT,0);else click(b,Act.FOOD,0);
            check(c.kit(0)==(hires==1)&&b.coins(OWNER)==1,"wrong transfer price");
            click(b,Act.START,0);
            check(!patrol.canWalk()&&patrol.damage(old,0)==NONE,"retired guard could hurt an escort");
            var tag=b.save(new CompoundTag());
            var signed=VoyageBook.read(tag);
            var active=signed.escorts.live(OWNER);
            check(!signed.locked()&&tag.equals(signed.save(new CompoundTag()))&&active.stage==Stage.ROAD&&
                    c.run.equals(active.run)&&active.hp[MULE]==FULL&&active.count()==hires&&active.dead==0&&
                    active.kit(0)==(hires==1)&&active.food==(hires==1?0:3),"bad convoy after patrol");
            for(int i=0;i<hires;i++)check(active.hp[i]==15-i&&active.issue[i]==1&&active.trips[i]==0,
                    "lost wound or invented a prior delivery");
        }
    }
    private static void uphill(){
        // Sampled across the real west road at the width of a saddled horse.
        double[] tops={72.375,72.5,72.5,72.5,72.625,72.75,72.8125,72.9375,73,73,
                73.0625,73.1875,73.25,73.25,73.25,73.375,73.5,73.5,73.5,
                73.625,73.6875,73.8125,73.9375,74,74};
        var raw=new FreeMarchTrail();
        var fixed=new FreeMarchTrail();
        for(int i=0;i<tops.length;i++){
            double x=Math.max(11477.661,11488.25-.465*i),y=tops[i];
            var p=new Vec3(x,y,7997.89587-.055*(x-11477.661));
            var box=new AABB(x-.69824,y,p.z-.69824,x+.69824,y+1.6,p.z+.69824);
            var slab=Shapes.create(new AABB(x-.8,y-.25,p.z-.5,x-.5,y,p.z+.5));
            var side=Shapes.create(new AABB(x+.7,y-.5,p.z-.5,x+1,y+.25,p.z+.5));
            var terrain=List.of(side,slab);
            boolean hit=FreeMarch.restingOn(box,terrain);
            check(hit&&!FreeMarch.restingOn(box.move(0,.0005,0),terrain)&&
                    !FreeMarch.restingOn(box,List.of(side))&&!FreeMarch.restingOn(box,List.of()),
                    "only a supporting tread counts");
            boolean onGround=i==0||y<=tops[i-1];
            if(onGround)raw.mark(p);
            if(onGround||hit)fixed.mark(p);
        }
        for(int i=0;i<2;i++){
            var prior=new Vec3(11492+i*2,71.5,7997);
            check(raw.lead(i,-1,prior)==null,"uphill control should lose the trail");
            var m=fixed.lead(i,-1,prior);
            check(m!=null&&m.feet().x>11487,"both hires must find the start of the climb");
            for(int j=0;j<tops.length;j++)m=fixed.lead(i,m.sequence(),m.feet());
            check(m.feet().distanceTo(fixed.latest().feet())<6,"both return within gathering range");
        }
    }
    private static void trail(){
        var path=new FreeMarchTrail();
        var south=new Vec3(0,0,1);
        for(int i=0;i<4096;i++){
            var p=new Vec3(-24000,101+i%2*.5,18000+i*.7);
            check(path.mark(p)&&!path.mark(p)&&path.size()<=64,"duplicate or unbounded footprint");
            if(i<20)continue;
            var joined=new HashSet<Vec3>();
            for(int j=0;j<3;j++){
                var m=path.join(j,v->FreeMarchTrail.rear(p,south,v)&&
                        joined.stream().allMatch(a->FreeMarchTrail.apart(a,v)));
                check(m!=null&&joined.add(m.feet())&&m.feet().distanceToSqr(p)>=9&&
                        !FreeMarchTrail.rear(p,south.reverse(),m.feet()),"overlap or visible join");
                var next=path.lead(j,m.sequence(),m.feet());
                check(next!=null&&next.sequence()>=m.sequence()&&next.sequence()-m.sequence()<=2,"formation shortcut");
            }
        }
        check(path.join(0,v->false)==null,"spawned in blocked doorway");
        check(path.mark(new Vec3(24400,120,-19900))&&path.size()==1&&path.join(0,v->true)==null,
                "cross-map path");
        check(path.mark(new Vec3(24400,121.5,-19900))&&path.size()==1,"cliff shortcut");
        check(!path.mark(new Vec3(Double.NaN,0,0))&&path.size()==0,"invalid mark");
        for(int i=0;i<15;i++)path.mark(new Vec3(0,84,i));
        var mark=path.latest();
        for(int i=1;i<=8;i++)path.mark(new Vec3(i,84,14));
        var next=path.lead(0,mark.sequence()-1,new Vec3(0,84,13));
        check(next.feet().equals(mark.feet()),"cut a right angle");
        path.clear();
        check(path.size()==0&&path.latest()==null,"stale on dismount");
    }
    private static void stride(){
        for(int rank=0;rank<GUARDS;rank++){
            double last=1;
            for(int step=0;step<=320;step++){
                double d=step*.1,speed=FreeMarch.stride(rank,d,false);
                check(speed>=last&&speed<=1.34,"march pace outside limits");
                check(FreeMarch.stride(rank,d,true)==1,"combat speed boosted");
                last=speed;
            }
            check(FreeMarch.stride(rank,3.5+2*rank,false)==1.16,"rank spacing");
            check(FreeMarch.stride(rank,0,false)==1,"pushed the leader");
            // Ground acceleration on normal blocks, plus ground friction.
            // This estimate checks stability; regional_stride uses real physics.
            double gap=3.75+2*rank,v=0;
            for(int t=0;t<4000;t++){
                double input=.275*FreeMarch.stride(rank,gap,false);
                v=.546*v+.98*input*input;
                gap+=.21586-v;
                check(gap<10&&gap>=2.5+2*rank,"walking file lost a guard");
            }
        }
        check(FreeMarch.stride(3,16,false)==1&&FreeMarch.stride(1,Double.NaN,false)==1,"unsafe stride");
    }
    private static void woodland(){
        var path=EscortTrail.route(true);
        for(double d=path.fork();d<=path.merge();d+=.15)for(double side:new double[]{-1,0,1}){
            var p=path.at(d,side);
            check(!FreeMarch.intercept(RoadWatch.exposed(p.x(),p.z()),1,1,1),"pre-emptive forest attack");
        }
        check(FreeMarch.intercept(true,100,81,121),"failed close defence");
        check(!FreeMarch.intercept(true,101,1,1)&&!FreeMarch.intercept(true,1,82,1)&&
                !FreeMarch.intercept(true,1,1,122)&&!FreeMarch.intercept(false,1,1,1),"left owner to chase");
    }
    public static void main(String[] args)throws Exception{
        hires();casualties();handoff();trail();uphill();stride();woodland();
        System.out.println("FREE_MARCH_CHECK_OK checks="+checks+" snapshots="+saves+
                " masks=8 footprints=4096 activeByDefault=false liveForge=false");
    }
}
