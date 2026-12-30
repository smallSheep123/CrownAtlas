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
    int salvaged;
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
    int wage(){
        if(stage!=Stage.ARRIVAL)return 0;
        return assist.pay()+guard.wage()+switch(job){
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
        if(t.contains("salvaged")){
            salvaged=t.getInt("salvaged");
            if(!t.contains("salvaged",net.minecraft.nbt.Tag.TAG_INT)||stage==Stage.BERTH||stage==Stage.SIGNED||
                    !MooringPass.valid(course,salvaged,sailingTicks))throw new IllegalArgumentException("invalid line receipt");
        }
        assist.load(t,this);guard.load(t,this);
        crew.guest.load(t,this);
        // A crew drill is voluntary and may be abandoned. Never persist a live
        // sparring opponent, but preserve completed, unpaid work.
        if(stage==Stage.SAILING)course=course.halt();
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
        if(salvaged!=0)t.putInt("salvaged",salvaged);
        assist.save(t);guard.save(t);
        crew.guest.save(t,this);
        return t;
    }
}
