package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EastQuay.*;
import static cn.crownatlas.HarbourSlip.AMBER;
import static cn.crownatlas.HarbourSlip.EAST;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_M;

/** Paddle from the actual Amberford pier. Verify both lamps, the turn,
 * first river bridge, both dry steps and a chart copy across a reload.
 * The second, local loan tests the return pilot without repeating 3 km. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeEastSkiff implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("quay","post","lights","lake","mouth","reach","bridge","roof",
            "pavilion","table","chart","rejoin","back","turn","dry").stream().map(n->"regional_amber_"+n).toList();
    private static final String PREFIX="journey.crownatlas.skiff.";
    private static final double[][] WALK={{9351.5,-469.5},{9351.5,-484.5},{9341.5,-484.5}};
    private static final double[][] LOCAL={{9464.5,-2273.5},{9464.5,-2294.5}};
    private static final double[][] DOCK={{9464.5,-2294.5},{9464.5,-2272.48}};
    private static final double[][] RUN=line();
    private static double[][] line(){
        var points=EastPassage.course();
        var line=new double[points.size()][2];
        for(int i=0;i<line.length;i++){
            var fix=points.get(i);
            line[i][0]=fix.x()+.5;line[i][1]=fix.z()+.5;
        }
        line[0]=new double[]{9339.5,-484.5};line[line.length-1]=DOCK[0];
        return line;
    }
    private static volatile AtlasSmokeEastSkiff active;
    private final Path save;
    private final String scratch;
    private final long seed,start;
    private final UUID owner;
    private final BridgeSkiff[] boats=new BridgeSkiff[2];
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokeHarbourSkiff.Rudder rudder=new AtlasSmokeHarbourSkiff.Rudder();
    private enum Step { QUAY,WALK,POST,BOARD,ROW,DOCK,TIE,LAND,PATH,TABLE,COPY,CHART,MAP,SAVE,RESUME,
        REPEAT,HOME,DRY }
    private volatile Step step=Step.QUAY;
    private volatile int mounted,landed,hints,steps,notices,copies,looks;
    private volatile boolean copied,rejoined;
    private Vec3 previous,hull;
    // A stalled server can consume several vanilla vehicle packets in one tick.
    // Require a continuous, independently observed local paddle track between
    // both server endpoints before accepting a batch larger than four strokes.
    private final Vec3[] trail=new Vec3[64];
    private long samples;
    private volatile Vec3 discontinuity;
    private UUID loan;
    @SubscribeEvent public static void paddle(net.minecraftforge.event.TickEvent.ClientTickEvent e){
        var r=active;
        if(r==null||e.phase!=net.minecraftforge.event.TickEvent.Phase.END)return;
        var p=Minecraft.getInstance().player;
        if(p!=null&&p.getUUID().equals(r.owner)&&p.getVehicle() instanceof BridgeSkiff b)
            r.observe(b.getUUID(),b.position());
    }
    private synchronized void observe(UUID id,Vec3 at){
        if(!id.equals(loan)){loan=id;samples=0;}
        if(samples>0&&at.subtract(trail[(int)(samples-1)&63]).horizontalDistance()>=.52)discontinuity=at;
        trail[(int)samples++&63]=at;
    }
    private synchronized boolean batch(UUID id,Vec3 from,Vec3 to){
        if(!id.equals(loan))return false;
        long first=-1;
        for(long i=Math.max(0,samples-64);i<samples;i++){
            var at=trail[(int)i&63];
            if(at.subtract(from).horizontalDistance()<.03)first=i;
            if(first>=0&&i-first>=4&&at.subtract(to).horizontalDistance()<.03){
                log("AMBER_BATCH strokes="+(i-first)+" from="+from+" to="+to);
                return true;
            }
        }
        return false;
    }
    private int strokes,sites;
    private double metres,walked,leg;
    private int shot,age,point,tied;
    private boolean writing;
    private AtlasSmokeFreeMarchSave reload;

    AtlasSmokeEastSkiff(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();previous=p.position();start=p.serverLevel().getGameTime();
        check(p.getInventory().isEmpty()&&VoyageBook.get(p.serverLevel()).coins(owner)==6&&
                !VoyageBook.get(p.serverLevel()).charts(owner).any(),"wrong Amberford start");
        active=this;
    }
    @Override public List<String> frames(){return SHOTS;}
    static boolean sheets(RoadCharts c){return c.ids().length==2&&c.bought(PORT)&&c.bought(KEEP);}
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System event){
        var r=active;
        if(r==null||!(event.getMessage().getContents() instanceof TranslatableContents t)||!t.getKey().startsWith(PREFIX))return;
        switch(t.getKey().substring(PREFIX.length())){
            case "amberford"->r.notices|=1;
            case "east_post"->r.notices|=2;
            case "east_step"->r.steps++;
            case "east_look"->r.looks++;
            case "east_copied"->r.copies++;
            case "east_bearing"->{
                var args=t.getArgs();
                if(event.isOverlay()&&args.length==3&&args[1] instanceof Component c&&
                        c.getContents() instanceof TranslatableContents mark){
                    var key=mark.getKey();
                    if(key.startsWith(PREFIX+"east_")){
                        int bit=List.of("lights","lake","mouth","arch","landing").indexOf(key.substring(PREFIX.length()+5));
                        if(bit>=0)r.hints|=r.mounted==1?1<<bit:bit==3?32:0;
                    }
                }
            }
        }
    }
    private void landmark(ServerLevel l,Vec3 at){
        if(sites==0&&at.x<=9260.5){
            check(abs(at.z+469.5)<5&&l.getBlockState(new BlockPos(9260,66,-449)).is(SHROOMLIGHT)&&
                    l.getBlockState(new BlockPos(9260,66,-491)).is(VERDANT_FROGLIGHT),"missed western lights "+at);
        }else if(sites==1&&at.x<=8800.5){
            var light=new BlockPos(TURN_X,68,TURN_Z);
            check(abs(at.z+899.5)<9&&l.getBlockState(light).is(OCHRE_FROGLIGHT)&&
                    protects(l,light,List.of()),"missing spar "+at);
        }else if(sites==2&&at.x<8279){
            check(abs(at.z-Outflow.channels[2].z(8270))<15,"skipped mouth "+at);
        }else if(sites==3&&at.x>=8444.5){
            check(at.z> -1189&&at.z< -1095&&l.getBlockState(new BlockPos(8444,66,-1189)).is(SHROOMLIGHT)&&
                    l.getBlockState(new BlockPos(8444,66,-1095)).is(VERDANT_FROGLIGHT),"missed river lights "+at);
        }else if(sites==4&&at.x>=9345.5){
            check(abs(at.z+2231.5)<6,"missed arch "+at);
            int y=64;
            while(y<=105&&l.getBlockState(new BlockPos(9345,y,-2232)).isAir())y++;
            check(y>=87&&y<=105&&l.getBlockState(new BlockPos(9345,y,-2232)).blocksMotion(),"bridge underside "+y);
        }else return;
        log("AMBER_MARK mark="+(++sites)+" metres="+metres+" feet="+at);
    }
    private void afloat(ServerPlayer p,BridgeSkiff boat){
        var l=p.serverLevel();var at=boat.position();
        check(boat.getFirstPassenger()==p&&boat.getPassengers().size()==1&&!boat.shouldBeSaved()&&
                boat.getPickResult().isEmpty()&&abs(at.y-64)<1.1,"wrong skiff "+at);
        if(mounted==landed){
            var d=mounted==0?AMBER:EAST;
            check(mounted<2&&previous.distanceToSqr(d.x()+.5,64.5,d.z()+.5)<.5&&
                    at.distanceToSqr(Vec3.atBottomCenterOf(d.berth()))<.8&&d.intact(l)&&
                    (mounted==0?walked>33:rejoined&&copies==2&&boats[0].isRemoved()&&
                            !boats[0].getUUID().equals(boat.getUUID())&&protects(l,d.berth().below(),List.of())),
                    "bad loan at "+at+" after "+previous);
            boats[mounted++]=boat;leg=0;
            log("AMBER_BOARD leg="+mounted+" empty=true silver=6 feet="+at);
        }else{
            double advance=at.subtract(hull).horizontalDistance();
            check(boat==boats[mounted-1]&&(advance<1.65||batch(boat.getUUID(),hull,at)),"jump or loan replaced "+hull+" -> "+at);
            metres+=advance;leg+=advance;
            if(mounted==1)landmark(l,at);
        }
        if(boat.getPaddleState(0)&&boat.getPaddleState(1))strokes++;
        hull=at;
    }
    @Override public void sample(ServerPlayer p){
        check(discontinuity==null,"skiff discontinuity on client "+discontinuity);
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var at=p.position();var b=VoyageBook.get(l);
        check(owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                p.isAlive()&&!p.isInWall()&&!p.isUnderWater()&&l.getGameTime()==l.getDayTime()&&
                p.getInventory().isEmpty()&&!b.locked()&&b.coins(owner)==6,"unsafe east crossing "+at);
        var sheets=b.charts(owner);
        if(sheets.any()){
            check(sheets(sheets)&&!SurveyMap.known(p,9480,-2810),"wrong chart or fog removed");
            if(!copied){
                check(step==Step.COPY&&landed==1&&boats[0].isRemoved()&&table(l)&&
                        at.distanceToSqr(9464.5,66,-2263.5)<.35&&p.onGround()&&protects(l,TABLE,List.of()),"remote chart");
                copied=true;
                log("AMBER_COPY sheets=2 fog=true silver=6 feet="+at);
            }
        }else check(!copied,"lost sheets");
        if(step==Step.RESUME&&!rejoined){
            check(copied&&reload.done()&&l.getSeed()==seed&&previous.distanceToSqr(at)<.04&&table(l)&&
                    l.getEntity(boats[0].getUUID())==null,"bad pavilion reload");
            rejoined=true;
        }
        if(p.getVehicle() instanceof BridgeSkiff boat)afloat(p,boat);
        else if(mounted>landed){
            check(step==Step.LAND&&sites==5&&!p.isPassenger()&&EAST.board(l,p.getBlockX(),p.getBlockZ())&&
                    hull.distanceToSqr(at)<3.1&&abs(at.y-64.5)<.1&&!p.isInWater()&&
                    (mounted==1?leg>3040&&leg<3150:leg>38&&leg<54),"missed dock "+at+" distance="+leg);
            log("AMBER_LAND leg="+(++landed)+" dry=true metres="+leg+" feet="+at);
        }else{
            double moved=at.subtract(previous).horizontalDistance();
            check(moved<1.5&&!p.isPassenger(),"unexpected travel "+at);walked+=moved;
        }
        previous=at;
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();long elapsed=l.getGameTime()-start;
        check(step==Step.DRY&&shot==SHOTS.size()&&mounted==2&&landed==2&&sites==5&&
                notices==3&&hints==63&&steps>=2&&looks>=1&&strokes>6500&&metres>3080&&metres<3204&&
                walked>50&&elapsed>7650&&copied&&rejoined&&copies==2&&p.onGround()&&!p.isInWater()&&!p.isPassenger()&&
                sheets(VoyageBook.get(l).charts(owner))&&VoyageBook.get(l).coins(owner)==6,
                "incomplete crossing surfaces="+sites+" notices="+notices+" hints="+hints+" steps="+steps+
                        " looks="+looks+" strokes="+strokes+" m="+metres+" walked="+walked+" clicks="+copies);
        for(var b:boats){
            check(b.isRemoved()&&l.getEntity(b.getUUID())==null,"skiff not returned");
            check(l.getEntitiesOfClass(ItemEntity.class,b.getBoundingBox().inflate(2)).isEmpty(),"drop at pavilion");
        }
        active=null;
        log("REGIONAL_EAST_SKIFF_OK board=2 marks=5 dry=2 pilot=both sheets=2 copies=2 reload=true fog=true"+
                " silver=6 ghost=false fixture=false walked="+walked+" metres="+metres+" strokes="+strokes+" ticks="+elapsed);
    }

    private void set(Step next){step=next;age=0;}
    private boolean go(Minecraft mc,double x,double z){
        boolean stop=walk.go(mc,x,z,.245);
        return stop&&mc.player.onGround();
    }
    private boolean aim(Minecraft mc,BlockPos pos){
        return walk.face(mc,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)&&age>=12&&
                mc.hitResult instanceof BlockHitResult hit&&pos.equals(hit.getBlockPos());
    }
    private void use(Minecraft mc,BlockPos pos){
        check(mc.player.getMainHandItem().isEmpty()&&mc.player.onGround()&&aim(mc,pos),"lost target "+pos);
        mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,(BlockHitResult)mc.hitResult);
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> write,boolean ready){
        if(!writing&&!ready)return false;
        writing=!write.test(mc,SHOTS.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private void lens(Minecraft mc,BridgeSkiff boat,BiPredicate<Minecraft,String> write){
        var x=boat.getX();var z=boat.getZ();
        // Looking up from behind a low skiff puts the camera underwater.
        boolean clear=(z< -710||x<9326)&&!(x>9248&&x<9353&&z< -2100);
        mc.options.setCameraType(clear?CameraType.THIRD_PERSON_BACK:CameraType.FIRST_PERSON);
        // Pitch up on approach, relax it inside the span. Do not yaw the hull.
        if(x>9250&&x<9350&&z< -2100)mc.player.setXRot((float)(5-18*min(1,min(x-9250,9350-x)/17)));
        if(shot>=2&&shot<=8){
            boolean ready=switch(shot){
                case 2->x<9296;
                case 3->x<8842;
                case 4->x<8320;
                case 5->x>8550&&z< -1180;
                case 6->x>9301&&z< -2100;
                case 7->x>9343&&z< -2200;
                case 8->x>9460&&z> -2310;
                default->false;
            };
            photo(mc,write,ready);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> write){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))set(Step.RESUME);
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keyShift.setDown(false);
        mc.options.keyLeft.setDown(false);mc.options.keyRight.setDown(false);
        if(++age%480==0)log("AMBER_WAIT step="+step+" feet="+p.position()+" shot="+shot+" hints="+hints+" steps="+steps);
        check(age<(step==Step.ROW?10300:570),"east timeout "+step+" feet="+p.position()+" hit="+mc.hitResult);
        switch(step){
            case QUAY->{
                boolean ready=walk.face(mc,9338.5,65.5,-469.5);
                if(photo(mc,write,ready&&age>18))set(Step.WALK);
            }
            case WALK->{
                if(go(mc,WALK[point][0],WALK[point][1])&&++point==WALK.length)set(Step.POST);
            }
            case POST->{
                var pos=(rejoined?EAST:AMBER).post().above();
                if(photo(mc,write,aim(mc,pos)&&age>18)){use(mc,pos);set(Step.BOARD);}
            }
            case BOARD->{
                if(p.getVehicle() instanceof BridgeSkiff boat&&mounted==(rejoined?2:1)&&age>12){
                    rudder.start(boat);set(Step.ROW);
                }
            }
            case ROW,DOCK->{
                check(p.getVehicle() instanceof BridgeSkiff,"lost skiff");
                var boat=(BridgeSkiff)p.getVehicle();
                boolean dock=step==Step.DOCK;
                boolean stopped=rudder.row(mc,boat,dock?DOCK:rejoined?LOCAL:RUN,!dock&&age==2,dock);
                if(dock)mc.options.setCameraType(CameraType.FIRST_PERSON);
                else if(!rejoined)lens(mc,boat,write);
                else if(shot==13)photo(mc,write,boat.getZ()< -2288);
                if(stopped){
                    check(shot==(rejoined?14:9),"missed view "+shot);
                    if(!dock){
                        rudder.start(boat);tied=steps;set(Step.DOCK);
                    }else{
                        var lip=new BlockPos(boat.getBlockX(),64,EAST.z());
                        check(abs(lip.getX()-X)<=1&&boat.position().distanceToSqr(lip.getCenter())<2.9,
                                "missed dry step "+boat.position());
                        set(Step.TIE);
                    }
                }
            }
            case TIE->{
                check(p.getVehicle() instanceof BridgeSkiff,"stepped off too early");
                if(age>=14&&steps>tied)set(Step.LAND);
            }
            case LAND->{
                if(p.isPassenger())mc.options.keyShift.setDown(true);
                else if(p.onGround()&&landed==(rejoined?2:1))set(rejoined?Step.DRY:Step.PATH);
            }
            case PATH->{if(go(mc,9464.5,-2263.5))set(Step.TABLE);}
            case TABLE->{
                if(photo(mc,write,age>24&&aim(mc,TABLE))){
                    check(!ChartClient.roads().any()&&looks>=1,"missing directions or map already visible");
                    set(Step.COPY);
                    mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,(BlockHitResult)mc.hitResult);
                }
            }
            case COPY->{
                if(copied&&copies==1&&sheets(ChartClient.roads())&&age>18){
                    AtlasSmokeMap.key(mc,GLFW_KEY_M);set(Step.CHART);
                }
            }
            case CHART->{
                if(!(mc.screen instanceof ChartScreen chart)||age<8)break;
                check(chart.source.canPin(9480,-2810)&&!chart.source.known(9480,-2810)&&sheets(chart.source.roads()),
                        "missing Capekeep roads or removed fog");
                var view=chart.view();
                double x=view.left()+115,y=view.top()-16;
                check(chart.mouseClicked(x,y,0),"cannot unfold chart");
                chart.mouseReleased(x,y,0);set(Step.MAP);
            }
            case MAP->{
                if(!photo(mc,write,age>12&&mc.screen instanceof ChartScreen))break;
                AtlasSmokeMap.key(mc,GLFW_KEY_M);
                reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.AMBER);
                set(Step.SAVE);
            }
            case RESUME->{
                if(rejoined&&sheets(ChartClient.roads())&&photo(mc,write,age>21&&aim(mc,TABLE))){
                    use(mc,TABLE);set(Step.REPEAT);
                }
            }
            case REPEAT->{
                if(copies==2&&age>18&&sheets(ChartClient.roads()))set(Step.HOME);
            }
            case HOME->{if(go(mc,9464.5,-2271.5))set(Step.POST);}
            case DRY->{
                if(photo(mc,write,walk.face(mc,9464.5,70,-2261.5)&&age>25))return true;
            }
        }
        return false;
    }
}
