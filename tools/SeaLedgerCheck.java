package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.filter.AbstractFilter;

import static cn.crownatlas.ShipRecord.Job.*;
import static cn.crownatlas.ShipRecord.Stage.*;

/** Run on the Forge classpath. No world, client, network or mock NBT implementation. */
public final class SeaLedgerCheck {
    private SeaLedgerCheck(){}
    private static final UUID A=new UUID(0,101),B=new UUID(0,102);
    private static int checks,roundTrips,rejected,locked;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static CompoundTag binary(CompoundTag tag)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,bytes);
        var restored=NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
        check(restored.equals(tag),"binary NBT lost a field");
        roundTrips++;
        return restored;
    }
    private static VoyageBook reload(VoyageBook book)throws IOException{
        var next=VoyageBook.read(binary(book.save(new CompoundTag())));
        check(!next.locked(),"valid ledger refused");
        return next;
    }
    private static ShipRecord offered(VoyageBook book,int port){
        var v=new ShipRecord(port);
        check(book.offer(v)&&book.find(v.id)==v,"offer "+port);
        return v;
    }
    private static void tickets()throws IOException{
        var b=new VoyageBook();
        var v=offered(b,4);
        var w=offered(b,6);
        check(!b.offer(v)&&!b.offer(new ShipRecord(4)),"duplicate berth");
        check(!b.bookPassage(new ShipRecord(8),A,HAND,7),"unregistered vessel");
        check(!b.bookPassage(w,A,PASSAGE,8)&&b.coins(A)==6,"fare charged for nonexistent route");
        check(b.bookPassage(v,A,PASSAGE,5)&&b.coins(A)==3&&v.run==1,"ticket");
        check(b.occupied(4)&&b.occupied(5)&&!b.offer(new ShipRecord(5)),"signed berth reservation");
        check(!b.bookPassage(v,B,HAND,5)&&!b.bookPassage(w,A,PASSAGE,7)&&b.coins(A)==3,"double booking");
        check(b.bookPassage(w,B,WATCH,7)&&!b.offer(new ShipRecord(7)),"second independent booking");
        var original=v;
        b=reload(b);
        v=b.find(v.id);w=b.find(w.id);
        check(v.stage==SIGNED&&A.equals(v.customer)&&b.coins(A)==3&&w.job==WATCH,"signed reload");
        check(!b.cancel(original,A)&&!b.cancel(v,B)&&!b.settle(v,A),"stale owner, wrong player or early claim");
        b.credit(A,Long.MAX_VALUE-3);
        check(!b.cancel(v,A)&&v.stage==SIGNED&&b.coins(A)==Long.MAX_VALUE,"overflow lost ticket");
        b.credit(A,3-Long.MAX_VALUE);
        check(b.cancel(v,A)&&!b.cancel(v,A)&&b.coins(A)==6&&v.free()&&!b.occupied(5),"single refund");
        check(b.cancel(w,B)&&b.coins(B)==6,"no refund for crew");
        b.credit(A,-4);
        check(!b.bookPassage(v,A,PASSAGE,5)&&v.free()&&b.coins(A)==2,"insufficient funds");
        check(b.bookPassage(v,A,HAND,5)&&v.run==2&&b.cancel(v,A)&&b.coins(A)==2,"crew without fare");
        var clean=reload(b);
        check(clean.find(v.id)==null&&clean.find(w.id)==null&&clean.coins(A)==2,"idle ships are not contracts");
    }
    private static void lostContracts()throws IOException{
        for(var role:ShipRecord.Job.values()){
            var b=new VoyageBook();
            var hull=offered(b,6);
            check(b.bookPassage(hull,A,role,7),"depart "+role);
            check(!b.forfeit(hull,A),"must refund unused ticket through cancel");
            hull.stage=SAILING;
            if(role==HAND||role==CAPTAIN)hull.load=1;
            hull.course=hull.course.order(false,2,0,false);
            while(hull.course.progress()<150)advance(hull);
            var departed=hull;
            b=reload(b);
            hull=b.contract(A);
            check(hull!=null&&hull.id.equals(departed.id)&&b.occupied(7),"reopen at sea");
            check(!b.forfeit(departed,A)&&!b.forfeit(hull,B)&&!b.forfeit(hull,null),"invalid void");
            long purse=b.coins(A);
            check(b.forfeit(hull,A)&&b.find(hull.id)==null&&!b.occupied(7),"release lost ship");
            check(!b.forfeit(hull,A)&&!b.settle(hull,A)&&!b.cancel(hull,A),"no duplicate claim");
            b=reload(b);
            check(b.contract(A)==null&&b.coins(A)==purse&&purse==(role==PASSAGE?3:6),"no post-departure refund");
            hull=offered(b,6);
            check(b.bookPassage(hull,A,HAND,7),"rehire");
            hull.stage=SAILING;
            hull.load=1;
            hull.course=hull.course.order(false,2,0,false);
            while(!hull.course.arrived())advance(hull);
            hull.stage=ARRIVAL;
            check(b.forfeit(hull,A)&&hull.free()&&hull.port()==7&&b.occupied(7)&&hull.load==0&&b.coins(A)==purse,
                    "abandoned delivery is unpaid, public boat remains");
            check(!b.forfeit(hull,A)&&b.bookPassage(hull,B,WATCH,6),"another traveller can board");
        }
    }
    private static void stranded()throws IOException{
        for(var goods:Freight.Good.values())for(var role:ShipRecord.Job.values()){
            int port=goods.home,to=goods.buyer;
            var gangway=SailingLane.gangway(port);
            double dx=Math.signum(gangway.x()-SailingLane.berth(port).x());
            for(int offset=-1;offset<=12;offset++){
                double x=gangway.x()+dx*offset,z=gangway.z();
                check(QuayRelease.within(port,x,offset>=7?66:67,z)==(offset>=3&&offset<=10),"pier bounds");
                check(!QuayRelease.within(to,x,66,z)&&!QuayRelease.within(port,x,65,z)&&
                        !QuayRelease.within(port,x,66,z+1.51),"wrong pier");
            }
            var b=new VoyageBook();
            b.credit(A,8);
            for(var who:new UUID[]{A,B})check(b.trade(who,b.atMarket(200).revision,port,goods,0,Freight.Cord.GREEN)
                    ==Freight.Result.BOUGHT,"pack");
            var mine=b.market().pack(A);var theirs=b.market().pack(B);
            var v=offered(b,port);
            check(b.bookPassage(v,A,role,to)&&!QuayRelease.idle(v),"unsailed ticket");
            long purse=b.coins(A),other=b.coins(B);
            v.stage=SAILING;
            if(role==HAND||role==CAPTAIN)v.load=1;
            v.course=v.course.order(false,2,0,false);
            while(v.course.progress()<50)advance(v);
            check(!QuayRelease.clear(v.course,gangway.x()+9*dx,gangway.z()),"swimmable ship");
            while(v.course.progress()<150)advance(v);
            check(!QuayRelease.idle(v),"still sailing");
            b=reload(b);v=b.contract(A);
            check(QuayRelease.clear(v.course,gangway.x()+9*dx,gangway.z())&&
                    !QuayRelease.clear(v.course,v.course.x()+104,v.course.z()),"unload boundary");
            var t=QuayRelease.Ticket.offer(v,purse);
            var id=t.view().token();
            var skip=new QuayRelease.Choice(id,QuayRelease.NONE,SailOrder.ABANDON);
            var review=new QuayRelease.Choice(id,QuayRelease.NONE,SailOrder.OPEN);
            var confirm=t.review(review);
            var a=new QuayRelease.Choice(id,confirm.view().confirmation(),SailOrder.ABANDON);
            check(t.matches(v,A,purse)&&!t.matches(v,B,purse)&&!t.matches(v,A,purse+1)&&
                    !t.accepts(skip)&&!t.accepts(a)&&t.review(skip)==null,"single packet or bystander");
            check(confirm.review(review)==null&&confirm.accepts(a)&&!confirm.accepts(skip)&&
                    !confirm.accepts(new QuayRelease.Choice(id,a.proof(),SailOrder.CANCEL))&&
                    !confirm.accepts(new QuayRelease.Choice(B,a.proof(),SailOrder.ABANDON)),"invalid confirmation");
            v.revision++;check(!confirm.matches(v,A,purse),"stale revision");v.revision--;
            v.run++;check(!confirm.matches(v,A,purse),"stale run");v.run--;
            v.raidState=1;check(!confirm.matches(v,A,purse),"in combat");v.raidState=0;
            check(confirm.matches(v,A,purse)&&b.forfeit(v,A)&&!b.forfeit(v,A)&&!confirm.matches(v,A,purse),
                    "cannot forfeit once");
            b=reload(b);
            check(!b.occupied(to)&&b.contract(A)==null&&b.completed(A)==0&&b.coins(A)==purse&&b.coins(B)==other&&
                    mine.equals(b.market().pack(A))&&theirs.equals(b.market().pack(B))&&b.onFoot(A)!=0,"changed assets");
            var replacement=offered(b,port);
            check(b.bookPassage(replacement,A,role,to)&&!confirm.matches(replacement,A,purse),"rebook");
        }
    }
    private static void advance(ShipRecord v){
        v.course=v.course.tick();
        if(++v.sailingTicks>60_000)throw new AssertionError("passage stalled");
    }
    private static void passage(ShipRecord.Job job,int wage)throws IOException{
        var b=new VoyageBook();
        var v=offered(b,7);
        check(b.bookPassage(v,A,job,8),job+" commission");
        long initial=job==PASSAGE?3:6;
        if(job==HAND||job==CAPTAIN)v.load=6;
        v.stage=SAILING;
        v.course=v.course.order(false,2,0,false);
        while(v.course.progress()<210)advance(v);
        if(job==CAPTAIN){
            v.course=v.course.order(true,2,.4f,false);
            for(int i=0;i<15;i++){advance(v);v.atWheel++;}
            v.course=v.course.order(true,2,0,false);
            for(int i=0;i<390;i++){advance(v);v.atWheel++;}
            check(v.course.speed()>0,"manual course underway");
        }
        if(job!=PASSAGE){
            v.stations=job==WATCH?1:3;
            v.work=job==WATCH?4:9;
            if(job==WATCH)v.drillPassed=true;
            else{v.drillStart=v.sailingTicks;v.guardHits=2;v.hostileHits=1;}
        }
        v.revision=23;
        var before=v;
        b=reload(b);v=b.find(before.id);
        check(v.stage==SAILING&&v.course.equals(before.course.halt())&&v.sailingTicks==before.sailingTicks
                &&v.atWheel==before.atWheel&&v.revision==23&&v.run==1,job+" anchored at saved position");
        check(!v.training()&&v.guardHits==0&&v.hostileHits==0&&v.drillPassed==before.drillPassed
                &&v.work==before.work&&v.stations==before.stations&&v.load==before.load,job+" saved work");
        check(!b.occupied(7)&&b.occupied(8)&&v.wage()==0&&!b.cancel(v,A)&&!b.settle(v,A),"in transit");
        v.course=v.course.order(false,2,0,false);
        while(!v.course.arrived())advance(v);
        v.stage=ARRIVAL;
        if(v.load>0){
            v.load--;v.delivered++;
            b=reload(b);v=b.find(v.id);
            check(v.load==5&&v.delivered==1&&!b.settle(v,A),"partial delivery cannot pay");
            v.delivered+=v.load;v.load=0;
        }
        b=reload(b);v=b.find(v.id);
        check(v.stage==ARRIVAL&&v.port()==8&&v.wage()==wage&&b.coins(A)==initial,job+" unpaid wage");
        check(!b.settle(v,B)&&!b.cancel(v,A)&&!b.settle(new ShipRecord(v.write()),A),"unauthorized claim");
        if(wage>0){
            b.credit(A,Long.MAX_VALUE-initial);
            check(!b.settle(v,A)&&b.coins(A)==Long.MAX_VALUE&&v.wage()==wage,"overflow consumed wage");
            b.credit(A,initial-Long.MAX_VALUE);
        }
        check(b.settle(v,A)&&!b.settle(v,A)&&b.coins(A)==initial+wage,job+" paid once");
        check(v.free()&&v.port()==8&&v.customer==null&&v.work==0&&v.delivered==0&&!v.drillPassed,"release");
        b=reload(b);
        check(b.find(v.id)==null&&b.coins(A)==initial+wage&&!b.settle(v,A),"no second claim after reload");
    }
    private static void invalid(CompoundTag src,String why,Consumer<CompoundTag> edit){
        var bad=src.copy();edit.accept(bad);
        try{new ShipRecord(bad);}
        catch(IllegalArgumentException expected){rejected++;return;}
        throw new AssertionError("accepted invalid ship: "+why);
    }
    private static ListTag list(CompoundTag t,String key){return t.getList(key,Tag.TAG_COMPOUND);}
    private static void refuse(CompoundTag src,String why,Consumer<CompoundTag> edit)throws IOException{
        var bad=src.copy();edit.accept(bad);
        var original=binary(bad);
        var book=VoyageBook.read(bad);
        bad.putInt("version",-1);
        check(book.locked()&&!book.occupied(4)&&!book.offer(new ShipRecord(8)),why+" did not fail closed");
        try{book.credit(A,1);throw new AssertionError(why+" allowed credit after lock");}
        catch(IllegalStateException expected){/* no partial ledger can be used */}
        book.save(new CompoundTag()).putInt("version",-2);
        check(book.save(new CompoundTag()).equals(original),why+" would rewrite damaged data");
        locked++;
    }
    private static void malformed()throws IOException{
        var b=new VoyageBook();
        var first=offered(b,4);var second=offered(b,6);
        check(b.bookPassage(first,A,PASSAGE,5)&&b.bookPassage(second,B,HAND,7),"ledger setup");
        var t=second.write();
        for(String field:t.getAllKeys())invalid(t,"missing "+field,a->a.remove(field));
        for(String field:new String[]{"speed","x","z","along"})invalid(t,field,a->a.putDouble(field,Double.NaN));
        for(String field:new String[]{"yaw","rudder","helm"})invalid(t,field,a->a.putFloat(field,Float.POSITIVE_INFINITY));
        for(String field:new String[]{"run","revision","time"})invalid(t,field,a->a.putLong(field,-1));
        var sailing=t.copy();
        sailing.putString("stage","SAILING");sailing.putString("job","CAPTAIN");
        sailing.putLong("time",Integer.MAX_VALUE);
        for(String field:new String[]{"run","revision","time"})
            invalid(sailing,"overflow "+field,a->a.putLong(field,Long.MAX_VALUE/2+1));
        invalid(sailing,"wheel overflow",a->a.putInt("helmTicks",Integer.MAX_VALUE));
        invalid(t,"crew on helm",a->a.putBoolean("manual",true));
        invalid(t,"wrong numeric type",a->a.putInt("time",0));
        invalid(t,"invalid flag",a->a.putByte("manual",(byte)2));
        invalid(t,"wrong destination",a->a.putInt("to",8));
        invalid(t,"off chart",a->a.putDouble("x",a.getDouble("x")+102));
        invalid(t,"negative mileage",a->a.putDouble("along",-1));
        invalid(t,"overspeed",a->a.putDouble("speed",.51));
        invalid(t,"unknown role",a->a.putString("job","OTHER"));
        invalid(t,"premature arrival",a->a.putString("stage","ARRIVAL"));
        invalid(t,"excess cargo",a->a.putInt("load",7));
        invalid(t,"pre-delivery",a->a.putInt("delivered",1));
        invalid(t,"unearned work",a->a.putInt("work",4));
        invalid(t,"unearned helm time",a->a.putInt("helmTicks",1));
        invalid(first.write(),"passenger cargo",a->a.putInt("load",1));
        invalid(t,"watch repair",a->{
            a.putString("stage","SAILING");a.putString("job","WATCH");a.putInt("stations",2);a.putInt("work",5);
        });
        // Production logs every invalid save. Scope the mute to these intentional
        // failures in this test JVM. All valid load diagnostics stay visible.
        var logger=(Logger)LogManager.getLogger(VoyageBook.class);
        var mute=new AbstractFilter(){
            @Override public Result filter(LogEvent event){
                return VoyageBook.class.getName().equals(event.getLoggerName())
                        &&event.getThrown() instanceof IllegalArgumentException
                        &&event.getMessage().getFormattedMessage().startsWith("Cannot safely resume shipping.")
                        ?Result.DENY:Result.NEUTRAL;
            }
        };
        logger.addFilter(mute);
        try{
            brokenBooks(b.save(new CompoundTag()),first.id);
        }finally{logger.getContext().getConfiguration().getLoggerConfig(logger.getName()).removeFilter(mute);}
    }
    private static void brokenBooks(CompoundTag src,UUID id)throws IOException{
        refuse(src,"unknown version",a->a.putInt("version",2));
        refuse(src,"missing purses",a->a.remove("purses"));
        refuse(src,"wrong list type",a->{var l=new ListTag();l.add(StringTag.valueOf("bad"));a.put("vessels",l);});
        refuse(src,"unfunded passenger",a->list(a,"purses").clear());
        refuse(src,"missing owner",a->list(a,"purses").getCompound(0).remove("player"));
        refuse(src,"truncated balance",a->list(a,"purses").getCompound(0).putInt("silver",3));
        refuse(src,"negative balance",a->list(a,"purses").getCompound(0).putLong("silver",-1));
        refuse(src,"duplicate purse",a->list(a,"purses").add(list(a,"purses").getCompound(0).copy()));
        refuse(src,"duplicate vessel",a->list(a,"vessels").getCompound(1).putUUID("ship",id));
        refuse(src,"duplicate player",a->list(a,"vessels").getCompound(1).putUUID("crew",A));
        refuse(src,"duplicate destination",a->{
            var other=new ShipRecord(8);other.commission(new UUID(0,103),WATCH,7);
            list(a,"vessels").add(other.write());
        });
        refuse(src,"unpaid idle ship",a->list(a,"vessels").add(new ShipRecord(8).write()));
        refuse(src,"bad second record",a->list(a,"vessels").getCompound(1).remove("speed"));
    }
    /** Optional read-only inputs are vanilla SavedData files from game runs. */
    private static void savedData(String path)throws IOException{
        var source=NbtIo.readCompressed(new File(path)).getCompound("data");
        var b=VoyageBook.read(source);
        check(!b.locked(),"could not read "+path);
        b=reload(b);
        for(Tag tag:list(source,"vessels")){
            var record=new ShipRecord((CompoundTag)tag);
            var restored=b.find(record.id);
            check(restored!=null&&restored.write().equals(record.write()),"saved contract changed");
        }
        for(Tag tag:list(source,"purses")){
            var account=(CompoundTag)tag;
            check(b.coins(account.getUUID("player"))==account.getLong("silver"),"saved balance changed");
        }
    }
    // A fresh ledger and real course, with handoff and swim represented by
    // their committed ship states. No live player; open water is assumed.
    private static void returnToDuty(int from,int to,ShipRecord.Job job)throws IOException{
        var b=new VoyageBook();
        var v=offered(b,from);
        check(b.bookPassage(v,A,job,to)&&b.protect(v,A,true),"hire");
        v.stage=SAILING;
        if(job==CAPTAIN)v.load=1;
        int station=OffingCourse.station(from,to,true);
        v.course=v.course.order(false,2,0,false);
        while(v.course.progress()<station-16)advance(v);
        v.park();
        b=reload(b);v=b.contract(A);
        check(v.heldApproach()&&v.proposedMotion()==v.course&&v.wage()==0,"no automatic departure");
        v.course=v.course.order(false,2,0,false);
        while(v.course.progress()<station){v.moved(v.proposedMotion());v.sailingTicks++;}
        var pursuit=OffingCourse.begin(v.course,1,true,true,.97,1,q->true);
        check(pursuit!=null,"lost after break");
        while(!pursuit.hanging()){
            advance(v);
            check(pursuit.advance(v.course,true,-6,q->true)&&pursuit.elapsed()<800,"lost in storm");
        }
        check(pursuit.turnAside()&&!pursuit.turnAside(),"single hook");
        v.raidState=3;
        for(int i=0;i<3;i++){
            if(job==CAPTAIN){
                v.course=v.course.order(true,2,0,false);
                advance(v);v.atWheel++;
                v.course=v.course.handover(false);
            }
            v.park();v.revision++;
            var at=v.course;
            var t=QuayRelease.Ticket.offer(v,b.coins(A));
            b=reload(b);v=b.contract(A);
            check(v.course.equals(at)&&v.protectionPay()==6&&v.wage()==0&&b.coins(A)==6&&
                    !b.settle(v,A)&&!b.cancel(v,A)&&v.load==(job==CAPTAIN?1:0),"fall, reload or double pay");
            v.course=v.course.order(false,2,0,false);v.revision++;
            check(!t.matches(v,A,6),"old shore ticket");
            for(int j=0;j<140;j++)advance(v);
        }
        while(!v.course.arrived())advance(v);
        v.stage=ARRIVAL;
        if(job==CAPTAIN){
            check(!b.settle(v,A),"undeclared cargo");
            v.load--;v.delivered++;
        }
        b=reload(b);v=b.contract(A);
        long expected=6+(job==CAPTAIN?14:11);
        check(b.settle(v,A)&&!b.settle(v,A)&&b.coins(A)==expected&&b.completed(A)==1,"bad landing wage");
        b=reload(b);
        check(!b.settle(v,A)&&b.contract(A)==null&&b.coins(A)==expected&&b.completed(A)==1,"duplicate settlement");
    }
    private static final class Rail {
        private final ShipFrame f;
        private final java.util.List<AABB> deck=new java.util.ArrayList<>(),rails=new java.util.ArrayList<>();
        Rail(VesselCourse c){
            f=ShipFrame.of(c.x(),c.z(),c.yaw());
            var floor=new DeckFloor();
            for(int j=-DeckFloor.RADIUS;j<=DeckFloor.RADIUS;j++)if(floor.slice(f,j))
                deck.add(new AABB(floor.minX,62.15,floor.minZ,floor.maxX,67,floor.maxZ));
            // Actual broadside boxes in DeckParts. The test lane is along
            // the straight rails at |v| <= 7.5, inside the tapered ends.
            double dx=Math.abs(f.c())*.12+Math.abs(f.s())*.505;
            double dz=Math.abs(f.s())*.12+Math.abs(f.c())*.505;
            for(int side:new int[]{1,-1})for(int i=-8;i<=8;i++){
                double x=f.wx(4.38*side,i),z=f.wz(4.38*side,i);
                rails.add(new AABB(x-dx,67,z-dz,x+dx,68.08,z+dz));
            }
        }
        boolean rail(AABB box){
            for(var solid:rails)if(solid.intersects(box))return true;
            return false;
        }
        boolean open(AABB box){
            for(var solid:deck)if(solid.intersects(box))return false;
            return !rail(box);
        }
        boolean touch(int side,double v){
            // Swim in from the open side until 5 cm off the physical hull.
            double r=6;
            while(r>0){
                double x=f.wx(side*r,v),z=f.wz(side*r,v);
                if(!open(new AABB(x-.30001,62.2,z-.30001,x+.30001,64,z+.30001)))break;
                r-=.005;
            }
            double x=f.wx(side*(r+.055),v),z=f.wz(side*(r+.055),v),a=f.wx(side*2.55,v),b=f.wz(side*2.55,v);
            var p=new Vec3(x,62.2,z);
            var q=ShipLine.liftPoint(f,p,a,b,this::open,this::rail);
            check(q!=null&&q.distanceTo(p)<=1.400001&&f.covers(x,z,2.6),"refused open water");
            check(open(new AABB(q.x-.299999,62.205,q.z-.299999,q.x+.299999,70.85,q.z+.299999)),"under rail");
            if(q==p)return false;
            // Pier, second hull or blocked landing: never pull through it.
            check(ShipLine.liftPoint(f,p,a,b,this::open,box->false)==null,"went around foreign roof");
            var pier=new AABB(x-3,65,z-3,x+3,69,z+3);
            var hull=new AABB(q.x-.30,62,q.z-.30,q.x+.30,69,q.z+.30);
            var landing=new AABB(a-.35,67,b-.35,a+.35,70,b+.35);
            for(var wall:new AABB[]{pier,hull,landing})
                check(ShipLine.liftPoint(f,p,a,b,area->!wall.intersects(area)&&open(area),this::rail)==null,
                        "forced blocked hoist");
            return true;
        }
    }
    private static void lifeline()throws IOException{
        int rows=0,blocked=0;
        for(int leg:new int[]{45,54,67,76,78,87}){
            int from=leg/10,to=leg%10;
            for(var role:new ShipRecord.Job[]{CAPTAIN,WATCH})returnToDuty(from,to,role);
            var boat=VesselCourse.start(from,to).order(false,2,0,false);
            for(int at:new int[]{140,170,350,OffingCourse.station(from,to,true)}){
                while(boat.progress()<at)boat=boat.tick();
                var scene=new Rail(boat.halt());
                for(int side:new int[]{-1,1})for(int j=-75;j<=75;j++){
                    rows++;if(scene.touch(side,j*.1))blocked++;
                }
            }
        }
        check(rows==7248&&blocked>1000&&blocked<rows,"missing swimmer cases");
        System.out.printf("LIFELINE samples=%d overhangs=%d rejected=%d receipts=12%n",rows,blocked,blocked*4);
    }
    public static void main(String[] args)throws IOException{
        lifeline();
        tickets();
        lostContracts();
        stranded();
        passage(PASSAGE,0);
        passage(HAND,31);
        passage(WATCH,23);
        passage(CAPTAIN,28);
        malformed();
        for(String path:args)savedData(path);
        System.out.printf("SeaLedgerCheck PASS jobs=4 checks=%d NBT=%d malformedShips=%d lockedBooks=%d worldFiles=%d%n",
                checks,roundTrips,rejected,locked,args.length);
    }
}
