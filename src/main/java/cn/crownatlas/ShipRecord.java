package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;

/** Saved on the server alongside the cash account. No player inventory,
 * simulated ship entity or client event owns a second copy of this manifest. */
final class ShipRecord {
    enum Job { PASSAGE, HAND, WATCH, CAPTAIN }
    enum Stage { BERTH, SIGNED, SAILING, ARRIVAL }
    final UUID id;
    final DeckHands crew=new DeckHands();
    final ShipLine line=new ShipLine();
    final CrewWork assist=new CrewWork();
    final Escort escort=new Escort();
    final EscortWork guard=new EscortWork();
    final MooringRun mooring=new MooringRun();
    final FairwayRun fairway=new FairwayRun();
    final SoundingWork sounding=new SoundingWork();
    int shoalsSeen;
    int salvaged;
    // 0 clear, 1 underway, 2 outran, 3 cut, 4 yielded, 5 defended, 6 broke contact.
    final RaidRun raid=new RaidRun();
    int raidState;
    static final int PROTECTION_PAY=6;
    boolean protection;
    private VesselCourse coastMotion;
    VesselCourse course;
    Stage stage=Stage.BERTH;
    Job job=Job.PASSAGE;
    UUID customer;
    long revision,run,sailingTicks;
    int load,delivered,stations,work,lookout,patch,atWheel;
    int guardHits,hostileHits;
    int windup,counter,parries,blockedStrikes;
    long lastGuard=-100;
    boolean guarding;
    long drillStart=-1,lastStrike=-1;
    boolean drillPassed;
    PassageClearance.Status clearance=PassageClearance.Status.CLEAR;
    int idle,wait;
    ShipRecord(int port){
        id=UUID.randomUUID();
        course=VesselCourse.start(port,defaultTo(port));
    }
    private static int defaultTo(int port){
        return switch(port){case 4->5;case 5->4;case 6,8->7;case 7->6;default->throw new IllegalArgumentException("unknown port");};
    }
    boolean owns(ServerPlayer p){return p.getUUID().equals(customer);}
    int port(){return stage==Stage.ARRIVAL?course.to():course.from();}
    boolean docked(){return stage!=Stage.SAILING;}
    boolean training(){return drillStart>=0&&!drillPassed;}
    boolean reserved(int port){return docked()&&port()==port||(stage==Stage.SAILING||stage==Stage.SIGNED)&&course.to()==port;}
    boolean onDuty(){return stage==Stage.SAILING&&customer!=null;}
    boolean free(){return stage==Stage.BERTH;}
    double remaining(){return SailingLane.between(course.from(),course.to()).length()-course.progress();}
    void commission(UUID player,Job position,int to){
        course=VesselCourse.start(port(),to);
        stage=Stage.SIGNED;
        job=position;
        customer=player;
        run++;
        shoalsSeen=0;
        sounding.reset();
        fairway.reset();
        protection=false;coastMotion=null;
        raid.clear();raidState=0;
        mooring.dismiss();salvaged=0;
        escort.dismiss();guard.reset();
        assist.reset(crew);
        sailingTicks=0;
        work=stations=load=delivered=lookout=patch=atWheel=0;
        stopDrill();
        drillPassed=false;
    }
    void stopDrill(){
        drillStart=lastStrike=-1;
        guardHits=hostileHits=windup=counter=parries=blockedStrikes=0;
        lastGuard=-100;guarding=false;
    }
    void release(){
        shoalsSeen=0;
        sounding.reset();
        fairway.reset();
        protection=false;coastMotion=null;
        raid.clear();raidState=0;
        mooring.dismiss();salvaged=0;
        escort.dismiss();guard.reset();
        assist.reset(crew);
        int current=port();
        stage=Stage.BERTH;
        sailingTicks=0;idle=wait=0;
        clearance=PassageClearance.Status.CLEAR;
        customer=null;
        course=VesselCourse.start(current,defaultTo(current));
        job=Job.PASSAGE;
        work=stations=load=delivered=lookout=patch=atWheel=0;
        stopDrill();drillPassed=false;
    }
    boolean eligibleProtection(){
        return (job==Job.WATCH||job==Job.CAPTAIN)&&OffingCourse.station(course.from(),course.to(),true)>0;
    }
    boolean guardingCoast(){
        return protection&&raidState==0&&onDuty()&&course.progress()<OffingCourse.station(course.from(),course.to(),true)+.5;
    }
    // A stop needs 31 m to regain .5 m/t. Preserve automatic headway
    // passage immediately before this contract's half-block trigger.
    private boolean approach(VesselCourse c){
        if(!guardingCoast()||!eligibleProtection()||sailingTicks<2*c.progress())return false;
        double left=OffingCourse.station(c.from(),c.to(),true)-c.progress();
        if(left<=0||left>32||c.speed()<=0||c.manual()||c.anchor()||c.sail()!=2||
                c.rudder()!=0||c.helm()!=0)return false;
        var route=SailingLane.between(c.from(),c.to()).at(c.progress());
        return !route.astern()&&Double.compare(c.x(),route.x())==0&&Double.compare(c.z(),route.z())==0&&
                Math.abs(Math.IEEEremainder((double)c.yaw()-route.yaw(),360))<.001;
    }
    boolean parkApproach(){
        if(coastMotion==null){
            if(!approach(course))return false;
            coastMotion=course;
        }
        course=course.halt();
        return true;
    }
    void park(){
        if(!parkApproach())course=course.halt();
    }
    // An obstruction is a real stop, just like leaving the deck. Pending
    // chunks only postpone the probe and must never consume held headway.
    boolean awaitClearance(PassageClearance.Status status){
        clearance=status;
        if(status==PassageClearance.Status.CLEAR)return false;
        wait=10;
        if(status!=PassageClearance.Status.UNLOADED)park();
        return true;
    }
    boolean heldApproach(){return coastMotion!=null;}
    VesselCourse proposedMotion(){
        if(coastMotion==null)return course.tick();
        // Only the owner's normal RESUME order can match this state.
        if(!course.equals(coastMotion.halt().order(false,2,0,false)))return course;
        return coastMotion.tick();
    }
    void moved(VesselCourse next){
        coastMotion=null;course=next;
    }
    int protectionPay(){
        return protection&&(raidState==2||raidState==3||raidState==5)?PROTECTION_PAY:0;
    }
    int wage(){
        if(stage!=Stage.ARRIVAL)return 0;
        return assist.pay()+guard.wage()+protectionPay()+sounding.pay()+switch(job){
            case PASSAGE -> 0;
            case HAND -> 4+work+delivered*3;
            case WATCH -> 5+(drillPassed?14:0)+work;
            case CAPTAIN -> 6+Math.min(12,atWheel/400)+delivered*2+work;
        };
    }
    ShipRecord(CompoundTag t){
        // A partial save must not become an empty hold, an unexpected role or
        // another chance to collect wages through a numeric default.
        for(String key:new String[]{"revision","run","time"})
            if(!t.contains(key,net.minecraft.nbt.Tag.TAG_LONG))throw new IllegalArgumentException(key);
        for(String key:new String[]{"from","to","sail","load","delivered","stations","work","helmTicks"})
            if(!t.contains(key,net.minecraft.nbt.Tag.TAG_INT))throw new IllegalArgumentException(key);
        for(String key:new String[]{"manual","anchor","drilled"})
            if(!t.contains(key,net.minecraft.nbt.Tag.TAG_BYTE)||t.getByte(key)<0||t.getByte(key)>1)
                throw new IllegalArgumentException(key);
        for(String key:new String[]{"x","z","speed","along"})
            if(!t.contains(key,net.minecraft.nbt.Tag.TAG_DOUBLE))throw new IllegalArgumentException(key);
        for(String key:new String[]{"yaw","rudder","helm"})
            if(!t.contains(key,net.minecraft.nbt.Tag.TAG_FLOAT))throw new IllegalArgumentException(key);
        if(!t.hasUUID("ship"))throw new IllegalArgumentException("missing ship");
        id=t.getUUID("ship");
        stage=Stage.valueOf(t.getString("stage"));
        job=Job.valueOf(t.getString("job"));
        if(stage!=Stage.BERTH){
            if(!t.hasUUID("crew"))throw new IllegalArgumentException("missing crew");
            customer=t.getUUID("crew");
        }
        revision=t.getLong("revision");
        run=t.getLong("run");
        sailingTicks=t.getLong("time");
        course=new VesselCourse(t.getInt("from"),t.getInt("to"),t.getDouble("along"),
                t.getDouble("x"),t.getDouble("z"),t.getFloat("yaw"),t.getDouble("speed"),
                t.getFloat("rudder"),t.getBoolean("manual"),t.getInt("sail"),t.getBoolean("anchor"),t.getFloat("helm"));
        var expected=SailingLane.between(course.from(),course.to()).at(course.progress());
        if(Math.hypot(course.x()-expected.x(),course.z()-expected.z())>100||
                (stage==Stage.ARRIVAL)!=course.arrived()||
                (stage==Stage.BERTH||stage==Stage.SIGNED)&&
                (course.progress()!=0||course.speed()!=0||Math.hypot(course.x()-expected.x(),course.z()-expected.z())>.01))
            throw new IllegalArgumentException("unreachable passage");
        load=t.getInt("load");delivered=t.getInt("delivered");
        stations=t.getInt("stations");work=t.getInt("work");
        atWheel=t.getInt("helmTicks");
        drillPassed=t.getBoolean("drilled");
        if(load<0||load>6||delivered<0||delivered>6-load||stations<0||stations>3||
                work!=(stations&1)*4+(stations>>1)*5||atWheel<0||atWheel>sailingTicks||
                (job==Job.PASSAGE||job==Job.WATCH)&&(load!=0||delivered!=0)||
                job==Job.PASSAGE&&(work!=0||drillPassed)||job==Job.WATCH&&(stations&2)!=0||
                job!=Job.CAPTAIN&&atWheel!=0||
                stage==Stage.SIGNED&&(sailingTicks!=0||drillPassed||stations!=0)||
                run<0||revision<0||sailingTicks<0||stage!=Stage.ARRIVAL&&delivered!=0||
                revision>Long.MAX_VALUE/2||run>Long.MAX_VALUE/2||sailingTicks>Long.MAX_VALUE/2||
                atWheel==Integer.MAX_VALUE||job!=Job.CAPTAIN&&course.manual())
            throw new IllegalArgumentException("invalid voyage account");
        if(t.contains("protection")){
            if(!t.contains("protection",net.minecraft.nbt.Tag.TAG_BYTE)||t.getByte("protection")!=1||
                    stage==Stage.BERTH||!eligibleProtection())throw new IllegalArgumentException("invalid coast agreement");
            protection=true;
        }
        if(t.contains("pursuit")){
            raidState=t.getInt("pursuit");
            if(!t.contains("pursuit",net.minecraft.nbt.Tag.TAG_INT)||raidState<1||raidState>6||
                    stage==Stage.SIGNED||stage==Stage.BERTH||stage==Stage.ARRIVAL&&raidState==1||
                    sailingTicks<OffingCourse.station(course.from(),course.to(),protection))
                throw new IllegalArgumentException("bad pursuit record");
        }
        fairway.passed=t.getBoolean("lighterPassed");
        // Optional visual cue only. Missing or damaged data must never
        // refuse a manifest or a player's balance from an older world.
        if(onDuty()&&t.contains("shoalsSeen",net.minecraft.nbt.Tag.TAG_BYTE)){
            int mask=t.getByte("shoalsSeen");
            if((mask&~7)==0)shoalsSeen=mask;
        }
        if(t.contains("salvaged")){
            salvaged=t.getInt("salvaged");
            if(!t.contains("salvaged",net.minecraft.nbt.Tag.TAG_INT)||stage==Stage.BERTH||stage==Stage.SIGNED||
                    !MooringPass.valid(course,salvaged,sailingTicks))throw new IllegalArgumentException("invalid line receipt");
        }
        assist.load(t,this);guard.load(t,this);
        sounding.load(t,this);
        crew.guest.load(t,this);
        // A crew drill is voluntary and may be abandoned. Never persist a live
        // sparring opponent, but preserve completed, unpaid work.
        if(t.contains("coastSpeed")){
            if(!t.contains("coastSpeed",net.minecraft.nbt.Tag.TAG_DOUBLE)||
                    course.speed()!=0||course.manual()||course.rudder()!=0||course.helm()!=0||
                    course.sail()!=(course.anchor()?0:2))
                throw new IllegalArgumentException("bad saved approach");
            coastMotion=new VesselCourse(course.from(),course.to(),course.progress(),course.x(),course.z(),
                    course.yaw(),t.getDouble("coastSpeed"),0,false,2,false);
            if(!approach(coastMotion))throw new IllegalArgumentException("wrong coast approach");
        }
        if(stage==Stage.SAILING)park();
        raid.load(this,t);
    }
    CompoundTag write(){
        var t=new CompoundTag();
        t.putUUID("ship",id);
        t.putString("stage",stage.name());t.putString("job",job.name());
        if(customer!=null)t.putUUID("crew",customer);
        t.putLong("revision",revision);t.putLong("run",run);t.putLong("time",sailingTicks);
        t.putInt("from",course.from());t.putInt("to",course.to());
        t.putDouble("along",course.progress());t.putDouble("x",course.x());t.putDouble("z",course.z());
        t.putFloat("yaw",course.yaw());t.putDouble("speed",course.speed());t.putFloat("rudder",course.rudder());
        t.putBoolean("manual",course.manual());t.putInt("sail",course.sail());t.putBoolean("anchor",course.anchor());
        t.putFloat("helm",course.helm());
        t.putInt("load",load);t.putInt("delivered",delivered);t.putInt("stations",stations);
        t.putInt("work",work);t.putInt("helmTicks",atWheel);t.putBoolean("drilled",drillPassed);
        if(protection)t.putBoolean("protection",true);
        if(coastMotion!=null)t.putDouble("coastSpeed",coastMotion.speed());
        if(raidState!=0)t.putInt("pursuit",raidState);
        raid.write(this,t);
        if(salvaged!=0)t.putInt("salvaged",salvaged);
        if(fairway.passed)t.putBoolean("lighterPassed",true);
        if(onDuty()&&shoalsSeen!=0)t.putByte("shoalsSeen",(byte)shoalsSeen);
        assist.save(t);guard.save(t);
        sounding.save(t);
        crew.guest.save(t,this);
        return t;
    }
}
