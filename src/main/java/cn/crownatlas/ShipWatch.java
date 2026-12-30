package cn.crownatlas;

import static java.lang.Math.*;

/** Presentation on a moving deck. There are no orders, coins, inventory changes
 * or saved fields in this state machine. A voyage runs identically without it. */
final class ShipWatch {
    enum Task {
        NONE(0),LINES(1.85),TRIM(5),EYES(8),SPLICE(-5),REEF(5);
        private final double v;
        Task(double v){this.v=v;}
        double u(int port){return this==LINES?((port&1)==0?-2.65:2.65):0;}
        double v(){return v;}
    }
    enum Gear { EMPTY,LINE,SHEARS,COMPASS,GLASS,LOG,SWORD,LANTERN }
    enum Pose { IDLE,WALK,WORK,REST,GUARD,HELM,SHELTER,TALK }
    private enum Stage { BERTH,CAST,OPEN,RETURN,STOP,DRILL }
    private static final int MATE=0,PILOT=1,HAND=2,WATCH=3;
    private static final int MIN_WINDOW=420,ASSIST=70;
    private static final Task[] ROUND={Task.TRIM,Task.EYES,Task.SPLICE,Task.EYES};
    static int segment(double progress,double voyageLength){
        if(!Double.isFinite(progress)||!Double.isFinite(voyageLength)||voyageLength<=0)return 0;
        return min(7,max(0,(int)floor(8*progress/voyageLength)));
    }
    static final class Hand {
        final WatchDeck.Feet feet;
        Pose pose=Pose.IDLE;
        Gear gear=Gear.EMPTY;
        float yaw,pitch;
        boolean swing,busy;
        private double x,z;
        private boolean placed;
        Hand(WatchDeck.Feet feet){this.feet=feet;}
        double u(){return feet.u;}
        double v(){return feet.v;}
    }
    private final WatchDeck deck=new WatchDeck();
    private final Hand[] crew=new Hand[4];
    private int shift,round,sailingSide=-1,elapsed,active,help,rest,wind,lastSail,gearTime;
    private Stage stage;
    private int flank;
    void flank(int side){flank=Integer.signum(side);}
    // One shared local bearing, refreshed by the ship. The crew do not
    // acquire targets, chase them or decide the result of the encounter.
    static final class Alarm {
        int side;
        double boatU,boatV,u,v;
        boolean aboard,cover,spent;
        void set(int side,double boatU,double boatV,boolean aboard,double u,double v){
            this.side=side;this.boatU=boatU;this.boatV=boatV;spent=false;
            this.aboard=side!=0&&aboard;
            this.u=this.aboard?u:boatU;this.v=this.aboard?v:boatV;
        }
        double bearing(double x,double z){return -toDegrees(atan2(u-x,v-z));}
    }
    final Alarm alarm=new Alarm();
    /** Positive: a real flotsam/skiff entity. Negative: a landmark verified
     * against its built blocks. All offsets are in this tick's ship frame. */
    static final class Bearing {
        private int key,age,step;
        private double u,v,drop;
        private boolean dim;
        void clear(){key=0;}
        void set(int id,double x,double z,double y,boolean dusk,int action){
            age=key==id?min(250,age+1):0;
            key=id;u=x;v=z;drop=68.5-y;dim=dusk;step=action;
        }
        boolean sight(){return key!=0&&age<150&&v>0;}
        boolean ready(){return key>0&&(step!=-1||age<178&&v>-4);}
        boolean taking(){return key>0&&step>=0;}
        int side(){return u>0?1:-1;}
        int face(Hand h){return (int)round(-toDegrees(atan2(u-h.u(),v-h.v())));}
        int pitch(Hand h){return (int)round(toDegrees(atan2(drop,hypot(u-h.u(),v-h.v()))));}
    }
    final Bearing bearing=new Bearing();
    // A negative bearing only reuses the lookout's head and hand pose.
    // It cannot offer a task, move a deckhand or accept a tow.
    boolean showShoal(Shoal bar,int seen,ShipFrame f,boolean dim){
        int id=-100-bar.bit;
        var hand=crew[WATCH];
        if(stage!=Stage.OPEN||help!=0||hand.busy||!hand.placed)return false;
        if(bearing.key==id){
            if(bearing.age>=88)return false;
        }else if((bar.bit&seen)!=0||hand.pose==Pose.WORK)return false;
        bearing.set(id,f.u(bar.x+.5,bar.z+.5),f.v(bar.x+.5,bar.z+.5),StormWake.SURFACE,dim,-1);
        return true;
    }
    int pointedShoal(){
        var h=crew[WATCH];
        return bearing.key< -100&&h.pose==Pose.WORK&&h.gear==Gear.GLASS&&bearing.age>=22&&bearing.age<66
                ?-100-bearing.key:0;
    }
    private Task job=Task.NONE,offer=Task.NONE;
    private boolean stoodBy,reefed,rigChanged;
    ShipWatch(){for(int i=0;i<crew.length;i++)crew[i]=new Hand(deck.feet(i));}
    Hand hand(int i){return crew[i];}
    int searches(){return deck.searches;}
    void parcels(int mask){deck.parcels(mask);}
    Task task(){return offer;}
    Task available(){return stoodBy?Task.NONE:offer;}
    boolean help(Task t){
        if(t==null||t==Task.NONE||t!=offer||help>0||stoodBy)return false;
        help=ASSIST;stoodBy=true;return true;
    }
    boolean helping(Task t){return t!=Task.NONE&&t==offer&&help>0;}
    void cancelHelp(){help=0;stoodBy=false;}
    void clearVisitors(){deck.clear();}
    void avoid(double u,double v){deck.avoid(u,v);}
    private void assign(Task next){
        job=next;offer=Task.NONE;
        elapsed=active=help=gearTime=0;stoodBy=false;
        if(next==Task.REEF){sailingSide=-sailingSide;reefed=true;}
        else sailingSide=-1;
        if(next==Task.TRIM)rigChanged=false;
    }
    private void openWater(boolean wet){
        if(wet&&!reefed)assign(Task.REEF);
        else if(rigChanged)assign(Task.TRIM);
        else assign(ROUND[round++%ROUND.length]);
    }
    private void change(Stage next,boolean wet){
        stage=next;rest=0;
        if(next==Stage.OPEN){openWater(wet);return;}
        if(next==Stage.BERTH||next==Stage.CAST){round=0;rigChanged=reefed=false;}
        assign(next==Stage.CAST||next==Stage.RETURN?Task.LINES:Task.NONE);
    }
    private boolean needed(int i){
        return switch(job){
            case EYES->i==WATCH;
            case REEF,TRIM->i==HAND||i==WATCH;
            case SPLICE,LINES->i==HAND;
            default->false;
        };
    }
    private boolean interrupted(){
        for(int i=0;i<4;i++)if(needed(i)&&crew[i].busy)return true;
        return false;
    }
    // Called once per simulated ship tick. Weather never operates the helm or sets sail.
    void tick(boolean sailing,boolean manual,boolean anchor,boolean drill,
              boolean rain,boolean storm,int port,int sail,double progress,double length){
        shift=(shift+1)%18000;
        wind=rain||storm?min(200,wind+(storm?8:2)):max(0,wind-1);
        if(wind==0)reefed=false;
        boolean wet=wind>=40;
        if(lastSail!=sail&&stage==Stage.OPEN&&sail!=0)rigChanged=true;
        lastSail=sail;
        if(alarm.aboard)deck.avoid(alarm.u,alarm.v);
        Stage next=drill||alarm.side!=0?Stage.DRILL:!sailing?Stage.BERTH:anchor||sail==0?Stage.STOP:
                progress<130?Stage.CAST:length-progress<=210?Stage.RETURN:Stage.OPEN;
        if(help>0)--help;
        if(interrupted()){offer=Task.NONE;cancelHelp();active=elapsed=0;}
        if(stage!=next&&(help==0||next==Stage.DRILL||next==Stage.STOP||next==Stage.BERTH))change(next,wet);
        if(stage==Stage.OPEN){
            if(rest>0&&--rest==0)openWater(wet);
            else if(job!=Task.NONE&&help==0){
                if((active>=MIN_WINDOW||active==0)&&((wet&&!reefed)||rigChanged&&job!=Task.REEF))openWater(wet);
                else if(active>=520||active==0&&elapsed>=420){
                    assign(Task.NONE);rest=120+(round%3)*30;
                }
            }
        }
        elapsed++;
        postPilot(manual);
        int side=(port&1)==0?-1:1;
        switch(stage){
            case DRILL -> {
                if(alarm.side!=0){
                    // Track the pursuer from aft. Leave the entire waist for
                    // the passenger, the hook and the boarder's return.
                    int lee=-alarm.side;
                    sentry(MATE,lee*1.5,-6.5,Pose.GUARD,alarm.boatV< -17?Gear.GLASS:Gear.EMPTY);
                    sentry(HAND,lee*2.75,3.5,Pose.SHELTER,Gear.EMPTY);
                    // The watch holds the same side of the bow throughout.
                    // After the wooden blade breaks, protect the sword arm.
                    boolean spent=alarm.aboard&&alarm.spent;
                    sentry(WATCH,lee*1.5,6.5,spent?Pose.SHELTER:Pose.GUARD,
                            alarm.cover&&!spent?Gear.SWORD:Gear.EMPTY);
                    break;
                }
                if(flank!=0){
                    // Clear the entire working rail before the cutter draws
                    // alongside. Keep the crew facing the approaching boat.
                    post(MATE,-flank*1.75,-5.75,Pose.GUARD,Gear.COMPASS,-flank*81,6);
                    post(HAND,-flank*2.75,.25,Pose.IDLE,Gear.LINE,-flank*87,8);
                    post(WATCH,-flank*2.25,5.25,Pose.GUARD,Gear.GLASS,-flank*98,2);
                    break;
                }
                // Yield to the nearest gunwale instead of crossing a running bout.
                post(MATE,2.75,crew[MATE].v()>-.5?.5:-6.5,Pose.IDLE,Gear.EMPTY,33,0);
                int a=crew[HAND].u()<=0?-1:1,b=crew[WATCH].u()<0?-1:1;
                post(HAND,a*2.75,crew[HAND].v()<-1?-6:2.75,Pose.IDLE,Gear.EMPTY,90*a,0);
                post(WATCH,b*2.75,6.5,Pose.IDLE,Gear.EMPTY,90*b,0);
            }
            case BERTH,CAST,RETURN -> {
                if(stage==Stage.BERTH)post(MATE,1.5,-3.25,Pose.WORK,Gear.LOG,-90,13);
                else post(MATE,1.5,-6.5,Pose.WORK,Gear.COMPASS,20*side,3);
                post(HAND,side*3,2.5,stage==Stage.BERTH?Pose.IDLE:Pose.WORK,Gear.LINE,-side*109,19);
                post(WATCH,1.75,7.75,Pose.GUARD,stage==Stage.BERTH?Gear.SWORD:Gear.GLASS,-10,0);
            }
            case STOP -> {
                post(MATE,1.5,-6.25,Pose.IDLE,Gear.COMPASS,0,0);
                post(HAND,-1.5,-5,Pose.REST,Gear.EMPTY,-75,12);
                post(WATCH,2.5,6.5,Pose.GUARD,Gear.SWORD,-34,0);
            }
            case OPEN -> passage(wet);
        }
        boolean ready=job!=Task.NONE&&!interrupted()&&(job!=Task.SPLICE||gearTime>35);
        for(int i=0;i<4;i++)if(needed(i)&&!crew[i].placed)ready=false;
        if(ready||help>0){
            // An already recognised job survives a helper moving close enough
            // to make its partner take a short sidestep.
            if(active==0&&stage==Stage.OPEN&&length-progress<425)return;
            if(active==0&&stage==Stage.RETURN&&length-progress<90)return;
            if(active==0&&stage==Stage.CAST&&progress>53)return;
            active++;offer=job;
        }else if(active==0)offer=Task.NONE;
        else if(job!=Task.NONE)active++;
    }
    private void sentry(int i,double u,double v,Pose pose,Gear gear){
        var h=crew[i];
        double angle=i==MATE?-toDegrees(atan2(alarm.boatU-h.u(),alarm.boatV-h.v())):alarm.bearing(h.u(),h.v());
        post(i,u,v,pose,gear,(int)round(angle),alarm.aboard?2:7);
    }
    private void postPilot(boolean manual){
        if(manual)post(PILOT,-1,-9.25,Pose.WORK,Gear.COMPASS,-65,12);
        else if(stage==Stage.BERTH)post(PILOT,0,-9.25,Pose.REST,Gear.EMPTY,15,0);
        else post(PILOT,0,-9.25,Pose.HELM,Gear.EMPTY,0,0);
    }
    private void passage(boolean wet){
        // The mate is never a required partner for paid work. Stand inboard
        // of the fairlead, leaving the working rail for the player's throw.
        if(bearing.ready()){
            var mate=crew[MATE];
            boolean haul=bearing.taking();
            post(MATE,bearing.side()*1.5,-.5,haul?Pose.WORK:Pose.GUARD,
                    haul?Gear.LINE:bearing.dim?Gear.LANTERN:Gear.EMPTY,bearing.face(mate),bearing.pitch(mate));
        // Read the compass just behind the foremast. Both rail approaches
        // and the passenger's sightline from the port fairlead stay clear.
        }else if(job==Task.EYES)post(MATE,1.5,2.75,Pose.WORK,Gear.COMPASS,-28,-8);
        else if(job==Task.SPLICE)post(MATE,1.5,-5,Pose.WORK,Gear.LOG,90,16);
        else if(job==Task.NONE)post(MATE,1.5,-6.5,Pose.REST,Gear.EMPTY,0,6);
        else post(MATE,1.5,-5.75,Pose.GUARD,wet?Gear.LANTERN:Gear.COMPASS,8,-9);
        switch(job){
            case TRIM -> {
                post(HAND,-1.5,5,Pose.WORK,Gear.LINE,-90,-17);
                post(WATCH,2.75,6.5,Pose.GUARD,Gear.GLASS,40,-21);
            }
            case REEF -> {
                int s=sailingSide;
                post(HAND,s*1.5,5,Pose.WORK,Gear.LINE,90*s,-15);
                post(WATCH,-s*1.5,5,Pose.WORK,elapsed%160<82?Gear.LINE:Gear.SHEARS,-90*s,8);
            }
            case EYES -> {
                post(HAND,-2.75,2.75,Pose.REST,Gear.EMPTY,-120,5);
                post(WATCH,1.5,7.75,Pose.GUARD,Gear.GLASS,(int)(30*sin(elapsed*.025)), -4);
            }
            case SPLICE -> {
                // Retrieve the cutters from the cargo side before kneeling at the shroud.
                if(gearTime<35){
                    post(HAND,-1.5,-3.25,Pose.WORK,gearTime<12?Gear.LINE:Gear.SHEARS,90,18);
                    if(crew[HAND].placed)gearTime++;
                }else{
                    gearTime=36;
                    post(HAND,-1.5,-5,Pose.WORK,active%170<60?Gear.SHEARS:Gear.LINE,-90,18);
                }
                post(WATCH,1.75,7.75,Pose.GUARD,Gear.SWORD,-29,0);
            }
            default -> {
                post(HAND,-2.75,3,wet?Pose.SHELTER:Pose.REST,Gear.EMPTY,-65,6);
                post(WATCH,2.75,6.75,wet?Pose.SHELTER:Pose.REST,Gear.EMPTY,103,7);
            }
        }
    }
    private void post(int i,double x,double z,Pose pose,Gear gear,int face,int pitch){
        var h=crew[i];
        h.swing=h.placed=false;
        if(h.busy){h.pose=Pose.TALK;return;}
        h.x=x;h.z=z;
        double u=h.u(),v=h.v();
        // Separate the two crossing lanes before a paired change of watch.
        // A line hand passes aft of the mast. A lookout passes ahead of it.
        if((i==HAND||i==WATCH)&&x*u<0){
            double cross=i==HAND?3.25:6.75;
            // A detour around a traveller may briefly leave this row.
            // Keep aiming across the deck, never back to the near side.
            if(stage==Stage.DRILL&&(flank!=0||alarm.side!=0))x=0;
            else x=copySign(1.25,x);
            z=cross;
        }
        // Once the line is taut keep the nearest safe foothold. An empty
        // place half a metre ahead is not a reason to turn away mid-pull.
        // Still yield to somebody stepping in, sidestepping toward the
        // fairlead with the target in sight instead of swinging round.
        boolean atLine=i==MATE&&stage==Stage.OPEN&&bearing.ready()&&hypot(x-u,z-v)<=1.04;
        boolean braced=atLine&&bearing.taking()&&(h.pose==Pose.GUARD||h.pose==Pose.WORK)&&deck.free(h.feet,u,v);
        boolean moved=!braced&&deck.move(i,x,z);
        h.gear=gear;
        if(moved){
            h.yaw=atLine?bearing.face(h):(float)-toDegrees(atan2(h.u()-u,h.v()-v));
            h.pitch=atLine?bearing.pitch(h):0;h.pose=Pose.WALK;
            return;
        }
        h.placed=hypot(h.u()-h.x,h.v()-h.z)<=1.04;
        h.pose=h.placed?pose:Pose.IDLE;
        h.yaw=face;h.pitch=h.placed?pitch:0;
        if(h.placed&&needed(i)&&help>0){
            h.pitch=help>45?2:12;
            if(i==WATCH&&job==Task.EYES)h.pose=Pose.WORK;
        }else if(h.placed&&stage==Stage.OPEN&&bearing.sight()&&pose!=Pose.WORK){
            if(i==WATCH){
                h.yaw=bearing.face(h);h.pitch=bearing.pitch(h);h.gear=Gear.GLASS;
                // Sight through the glass, lower it and point once. Do not
                // repeat when a player passes without stopping.
                h.pose=bearing.age>=22&&bearing.age<66?Pose.WORK:Pose.GUARD;
            }else if(i==MATE&&!bearing.ready()&&bearing.dim){
                h.yaw=bearing.face(h);h.pitch=bearing.pitch(h);
                h.gear=Gear.LANTERN;h.pose=Pose.GUARD;
            }
        }
        h.swing=h.pose==Pose.WORK&&gear!=Gear.LOG&&gear!=Gear.COMPASS&&
                !(stage==Stage.OPEN&&(i==MATE&&bearing.taking()||i==WATCH&&h.gear==Gear.GLASS&&bearing.sight()&&help==0))&&
                (shift+17*i)%(help>0?31:83)==0;
    }
}
