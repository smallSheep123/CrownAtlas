package cn.crownatlas;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.DirectoryLock;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;
import static java.lang.Math.*;

/** A single normal-survival save, one owner and one starting purse. The only
 * file written by this controller is an ownership marker in the QA world. */
final class AtlasSmokeRoadDay implements AtlasSmokeRegional {
    private static final List<String> PHOTOS=List.of(
            "regional_day_desk","regional_day_guide","regional_day_ticket","regional_day_ride","regional_day_exit",
            "regional_day_armed","regional_day_watch","regional_day_fight","regional_day_far","regional_day_choice",
            "regional_day_taken","regional_day_resale","regional_day_paid","regional_day_rejoin","regional_day_cold");
    private enum Step {
        TO_DESK,ASK,CHOOSE,GUIDE,STREET,NORTH,COACHMAN,TICKET,RIDE,EXIT,STAND,BACK,
        PICKET,CHECK,ROAD,CENTRE,SELLER,TRADE,GEAR,OFFER,PAID,SAVE,TITLE,LOGIN,
        AGAIN,QUOTE,RETURN,FORK,COLD
    }
    private final UUID owner,clerk,coachman,martin;
    private final Path save,marker;
    private final String scratch,token;
    private final long seed;
    private final Thread original;
    private final CoachMotion.Service north=CoachMotion.services(0).stream().filter(s->s.to()==1).findFirst().orElseThrow();
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Step step=Step.TO_DESK;
    private volatile AtlasSmokePicket battle;
    private volatile boolean left,shift,victory,sold,before,back;
    private Vec3 last,feet;
    private CoachEntity car;
    private double walked,driven;
    private int riding,observed;
    private UUID recovery;
    private long relief,revision;
    private int wear;
    private EscortWire.View sale;
    private int age,idle,guided;
    private boolean marked,cleared,rideShot,accepted,inspected,confirmed;

    AtlasSmokeRoadDay(ServerPlayer p,Path save,String scratch,long seed){
        var l=p.serverLevel();
        owner=p.getUUID();
        clerk=Wayfarer.stableId(l,Waystation.id(0,-1));
        coachman=Wayfarer.stableId(l,Waystation.id(0,1));
        martin=Wayfarer.stableId(l,EscortMarch.FARM);
        this.save=save;this.scratch=scratch;this.seed=seed;
        original=l.getServer().getRunningThread();
        token=scratch+" "+owner+" "+UUID.randomUUID();
        marker=save.resolve(".atlas-road-day");
        last=p.position();
        host(p,false);
        var b=VoyageBook.get(l);
        check(p.getInventory().isEmpty()&&!b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&
                !b.charts(owner).any()&&SurveyMap.pin(p)==null&&RoadCamp.state(l)==3&&
                Waystation.fare(0,1)==2&&north.dir()==Routes.N,"not a fresh road day");
    }
    @Override public List<String> frames(){return PHOTOS;}
    private void host(ServerPlayer p,boolean reopened){
        var l=p.serverLevel();
        var s=l.getServer();
        check(Boolean.getBoolean("atlas.smoke")&&s.getPlayerCount()==1&&s.isSingleplayerOwner(p.getGameProfile())&&
                owner.equals(p.getUUID())&&l==s.overworld()&&l.getSeed()==seed&&s.getWorldData().getLevelName().equals(scratch)&&
                s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                l.getChunkSource().getGenerator() instanceof MapGenerator gen&&gen.start==FirstStop.MAIN&&
                l.getDifficulty()==Difficulty.NORMAL&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                (s.getRunningThread()!=original)==reopened,"different survival host");
    }
    private void ride(ServerPlayer p,double stride){
        if(p.getVehicle() instanceof CoachEntity c){
            if(car==null){
                var station=north.stop();
                check(!left&&c.from()==0&&c.to()==1&&c.travelled()<1&&
                        hypot(c.getX()-station.x(),c.getZ()-station.z())<1,"wrong departure");
                car=c;
            }
            double d=c.travelled();
            var pos=CoachMotion.route(0,1).at(0,d);
            check(!left&&c==car&&p==c.getFirstPassenger()&&d>=driven&&d-driven<=CoachMotion.STRIDE+.002&&
                    hypot(pos.x()-c.getX(),pos.z()-c.getZ())<.002&&
                    (riding==0||stride<=CoachMotion.STRIDE+.002),"unexpected coach motion "+d);
            riding++;driven=d;
        }else if(car!=null&&!left){
            check(shift&&driven>=20&&driven<=40&&stride<.7,"not a voluntary short ride "+driven);
            log("ROAD_DAY_EXIT walked="+walked+" driven="+driven+" feet="+p.position()+" silver=4");
            left=true;
        }else if(car!=null&&car.isRemoved()){
            check(p.serverLevel().getEntity(car.getUUID())==null,"abandoned coach");
            car=null;
        }
        check(p.getInventory().isEmpty()&&VoyageBook.get(p.serverLevel()).coins(owner)==
                (car==null&&!left?6:4),"unexpected starting inventory or fare");
    }
    private static ItemStack sword(Player p){
        for(var item:p.getInventory().items)if(item.is(Items.IRON_SWORD))return item;
        return ItemStack.EMPTY;
    }
    private void receipt(CompoundTag data){
        var stamp=data.getCompound(Player.PERSISTED_NBT_TAG).getCompound("crownatlas:picket_spoils");
        check(stamp.hasUUID("owner")&&stamp.hasUUID("run")&&stamp.getUUID("owner").equals(owner)&&
                stamp.getUUID("run").equals(recovery)&&stamp.getLong("attempt")==relief,"missing field stamp");
    }
    private void paid(VoyageBook b,RoadCamp camp){
        var c=b.escorts.live(owner);
        check(!b.locked()&&b.coins(owner)==1&&!b.charts(owner).any()&&c!=null&&!c.active()&&
                c.count()==0&&c.revision==revision&&c.finds==1&&c.lastField==relief&&
                c.delivered==0&&c.failed==0&&c.last==Result.NONE&&c.recovered.isEmpty()&&
                camp.count()==0&&camp.find()==null&&camp.save(new CompoundTag()).getLong("relief")==relief,
                "inconsistent victory, resale or cooldown");
    }
    private void account(ServerPlayer p,VoyageBook b){
        var c=b.escorts.live(owner);
        var bag=p.getInventory();
        check(c!=null&&!c.active()&&c.finds==1&&c.count()==0&&c.lastField==relief&&
                bag.countItem(Items.IRON_SWORD)==1&&sword(p).getDamageValue()==wear&&
                bag.countItem(Items.SHIELD)==0&&bag.countItem(Items.ARROW)==0,"wrong field kit");
        var lot=RoadResale.find(c,bag.items);
        if(!sold&&b.coins(owner)==0){
            check(lot!=null&&recovery.equals(lot.run())&&lot.kind()==2&&
                    c.recovered.size()==1&&c.revision==revision&&bag.countItem(Items.BOW)==1,
                    "bow lost before selling");
            return;
        }
        check(b.coins(owner)==1&&bag.countItem(Items.BOW)==0&&lot==null&&c.recovered.isEmpty()&&
                c.revision==revision+(sold?0:1),"duplicate or missing sale");
        if(!sold){
            revision=c.revision;
            paid(b,RoadCamp.get(p.serverLevel()));
            receipt(p.getPersistentData());
            log("ROAD_DAY_SALE recovery="+recovery+" silver=1 swordWear="+wear+" revision="+revision);
            sold=true;
        }
    }
    @Override public void sample(ServerPlayer p){
        var now=step;
        if(now==Step.TITLE||now==Step.LOGIN)return;
        var level=p.serverLevel();
        var b=VoyageBook.get(level);
        check(p.isAlive()&&!p.getAbilities().mayfly&&!p.isInWaterOrBubble()&&!p.isInWall()&&
                !b.locked()&&!b.charts(owner).any()&&SurveyMap.pin(p)==null,"invalid traveller at "+p.position());
        double stride=p.position().subtract(last).horizontalDistance();
        check(stride<3,"unexpected movement "+stride);
        if(!p.isPassenger()&&car==null)walked+=stride;
        last=p.position();
        if(now.ordinal()<Step.PICKET.ordinal()){ride(p,stride);return;}
        if(now==Step.PICKET){
            if(battle==null){
                check(left&&car==null&&riding>40&&p.distanceToSqr(.5,p.getY(),47.5)<1,"did not return on foot");
                battle=new AtlasSmokePicket(p,4);
            }
            battle.sample(p);return;
        }
        if(!victory){
            check(now==Step.CHECK&&battle!=null,"skipped east camp");
            battle.verify(p);
            var c=b.escorts.live(owner);
            var item=RoadResale.find(c,p.getInventory().items);
            check(item!=null&&item.kind()==2&&c.finds==1,"wrong camp receipt");
            recovery=item.run();relief=c.lastField;revision=c.revision;wear=sword(p).getDamageValue();
            receipt(p.getPersistentData());
            check(wear>0,"unused sword");
            victory=true;
        }
        account(p,b);
        if(now==Step.SAVE&&sold&&p.onGround()&&p.getDeltaMovement().horizontalDistance()<.006&&!before){
            host(p,false);
            paid(b,RoadCamp.get(level));receipt(p.getPersistentData());
            feet=p.position();before=true;
        }
        if(now.ordinal()>=Step.AGAIN.ordinal()&&!back){
            host(p,true);
            check(before&&inspected&&feet.distanceToSqr(p.position())<.04&&level.getGameTime()<relief,
                    "wrong rejoin position or timer");
            paid(b,RoadCamp.get(level));receipt(p.getPersistentData());
            log("ROAD_DAY_REJOIN silver=1 position="+p.position()+" cooldown="+(relief-level.getGameTime()));
            back=true;
        }
        if(now==Step.COLD&&p.getX()>67){
            check(RoadCamp.state(level)==0&&level.getEntitiesOfClass(RoadFighter.class,
                    new AABB(48,65,-32,138,107,44),RoadFighter::raider).isEmpty(),"picket respawned on load");
            observed++;
        }
    }
    private void identify(Minecraft mc,boolean marked)throws IOException{
        var home=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&home.getParent().endsWith(".localbuild")&&
                home.equals(home.toRealPath())&&home.resolve("saves").equals(mc.getLevelSource().getBaseDir().toRealPath())&&
                save.equals(home.resolve("saves").resolve(scratch))&&save.equals(save.toRealPath())&&
                Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS),"not the original scratch save");
        if(marked)check(Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&marker.equals(marker.toRealPath())&&
                Files.size(marker)==token.length()&&Files.readString(marker).equals(token),"missing road-day marker");
    }
    private void disk(Minecraft mc)throws IOException{
        identify(mc,true);
        Files.walkFileTree(save,new SimpleFileVisitor<>(){
            @Override public FileVisitResult preVisitDirectory(Path dir,BasicFileAttributes attributes)throws IOException{
                check(dir.equals(dir.toRealPath()),"redirected world directory");
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path file,BasicFileAttributes attributes)throws IOException{
                check(attributes.isRegularFile()&&file.equals(file.toRealPath()),"redirected world file");
                return FileVisitResult.CONTINUE;
            }
        });
        check(Files.isRegularFile(save.resolve("session.lock"),LinkOption.NOFOLLOW_LINKS)&&
                !DirectoryLock.isLocked(save),"world has not finished saving");
        var world=NbtIo.readCompressed(save.resolve("level.dat").toFile()).getCompound("Data");
        var player=world.getCompound("Player");
        var pos=player.getList("Pos",Tag.TAG_DOUBLE);
        check(scratch.equals(world.getString("LevelName"))&&world.getCompound("WorldGenSettings").getLong("seed")==seed&&
                owner.equals(player.getUUID("UUID"))&&player.getFloat("Health")>0&&pos.size()==3&&
                feet.distanceToSqr(pos.getDouble(0),pos.getDouble(1),pos.getDouble(2))<.04&&
                world.getLong("Time")<relief,"wrong saved player or world");
        receipt(player.getCompound("ForgeData"));
        var items=player.getList("Inventory",Tag.TAG_COMPOUND);
        check(items.size()==1,"unexpected saved pack "+items);
        var blade=ItemStack.of(items.getCompound(0));
        check(blade.is(Items.IRON_SWORD)&&blade.getCount()==1&&blade.getDamageValue()==wear,"lost or repaired sword");
        var purse=NbtIo.readCompressed(save.resolve("data/crownatlas_voyages_v1.dat").toFile()).getCompound("data");
        var camp=NbtIo.readCompressed(save.resolve("data/crownatlas_green_picket.dat").toFile()).getCompound("data");
        paid(VoyageBook.read(purse),RoadCamp.read(camp));
        inspected=true;
        log("ROAD_DAY_DISK silver=1 swordWear="+wear+" bows=0 cooldown="+(relief-world.getLong("Time"))+" stamp="+recovery);
    }
    private void rejoin(Minecraft mc)throws IOException{
        var s=mc.getSingleplayerServer();
        if(step==Step.SAVE){
            var p=mc.player;
            if(!before||p==null||mc.screen!=null||mc.getOverlay()!=null||!p.onGround()||
                    p.getDeltaMovement().horizontalDistance()>.006){idle=0;return;}
            if(++idle<12)return;
            check(s!=null&&mc.level!=null&&mc.isLocalServer()&&mc.getCurrentServer()==null&&
                    s.getRunningThread()==original&&feet.distanceToSqr(p.position())<.04,"unsafe exit");
            identify(mc,false);
            Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);
            identify(mc,true);
            move(Step.TITLE);
            mc.level.disconnect();mc.clearLevel();mc.setScreen(new TitleScreen());
        }else if(step==Step.TITLE){
            if(age<15||original.isAlive()||s!=null||mc.level!=null||mc.player!=null||mc.getOverlay()!=null)return;
            check(mc.screen instanceof TitleScreen&&mc.getCurrentServer()==null,"not at title");
            disk(mc);move(Step.LOGIN);
            mc.createWorldOpenFlows().loadLevel(mc.screen,scratch);
        }else{
            if(!accepted&&s==null&&mc.getCurrentServer()==null&&mc.screen instanceof ConfirmScreen prompt&&
                    prompt.getTitle().equals(Component.translatable("selectWorld.backupQuestion.experimental"))){
                identify(mc,true);
                for(var child:prompt.children())if(child instanceof Button b&&b.visible&&b.active&&
                        b.getMessage().equals(CommonComponents.GUI_PROCEED)){
                    accepted=true;b.onPress();return;
                }
            }
            if(s==null||mc.level==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null||
                    !mc.player.onGround()||mc.player.tickCount<16)return;
            identify(mc,true);
            check(s.getRunningThread()!=original&&mc.isLocalServer()&&owner.equals(mc.player.getUUID())&&
                    feet.distanceToSqr(mc.player.position())<.04&&mc.player.isAlive()&&
                    mc.player.getInventory().countItem(Items.BOW)==0&&sword(mc.player).is(Items.IRON_SWORD)&&
                    sword(mc.player).getDamageValue()==wear,"changed client after login");
            move(Step.AGAIN);
        }
    }
    private void move(Step next){age=0;step=next;}
    private boolean talk(Minecraft mc,UUID id){
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer w&&id.equals(w.getUUID())){
            if(mc.player.distanceToSqr(w)>7.7){walk.go(mc,w.getX(),w.getZ(),2.15);return false;}
            if(!mc.player.onGround()||!walk.face(mc,w.getX(),w.getY()+1.22,w.getZ())||
                    !(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=w)return false;
            check(mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction(),"interaction refused "+w.identity());
            return true;
        }
        return false;
    }
    private static void press(Screen screen,Button b){
        check(b!=null&&b.active&&b.visible,"missing action");
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(screen.getChildAt(x,y).orElse(null)==b&&screen.mouseClicked(x,y,0),"covered button");
        screen.mouseReleased(x,y,0);
    }
    private static void equipment(EscortClient.Panel ui){
        for(var c:ui.children())if(c instanceof Button b&&b.getMessage().getString().equals(RoadKit.msg("open").getString())){
            press(ui,b);return;
        }
        throw new IllegalStateException("no equipment option");
    }
    private boolean go(Minecraft mc,double x,double z){
        return walk.go(mc,x,z,.35)&&mc.player.onGround();
    }
    private void guide(Minecraft mc){
        var target=ChartClient.guide();
        var stop=north.stop();
        double d=sqrt(mc.player.distanceToSqr(stop.x(),stop.y(),stop.z()));
        if(target==null){
            check(d<6.51&&guided>600,"lost free directions "+d);
            cleared=true;
        }else{
            check(north.equals(target)&&!cleared&&d>5.9,"wrong guide "+target+" distance="+d);
            guided++;
        }
    }
    private static void camera(Minecraft mc,float yaw,float pitch){
        var p=mc.player;
        p.setYRot(Mth.approachDegrees(p.getYRot(),yaw,15));
        p.setYHeadRot(p.getYRot());
        p.setXRot(Mth.approachDegrees(p.getXRot(),pitch,8));
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(++age>2200)throw new IllegalStateException("road-day "+step+" screen="+mc.screen+
                " feet="+(mc.player==null?"-":mc.player.position())+" hit="+mc.hitResult);
        if(step==Step.SAVE||step==Step.TITLE||step==Step.LOGIN){
            try{rejoin(mc);}catch(IOException e){throw new UncheckedIOException(e);}
            return false;
        }
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        if(step==Step.PICKET){
            var run=battle;
            if(run!=null&&run.drive(mc,(game,key)->shot.test(game,key.replace("regional_picket_","regional_day_"))))
                move(Step.CHECK);
            return false;
        }
        walk.stop(mc);
        mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(false);
        if(age%300==0)log("ROAD_DAY_STEP phase="+step+" feet="+p.position()+" menu="+mc.screen);
        check(ChartClient.pin()==null&&!ChartClient.roads().any(),"unexpected flag or chart");
        if(step.ordinal()>=Step.GUIDE.ordinal()&&step.ordinal()<=Step.NORTH.ordinal())guide(mc);
        else check(ChartClient.guide()==null,"guide left active "+step);
        var desk=mc.screen instanceof WaystationClient.Desk d?d:null;
        var store=mc.screen instanceof EscortClient.Panel panel?panel:null;
        var s=north.stop();
        switch(step){
            case TO_DESK->{if(age>10&&go(mc,.5,45.5))move(Step.ASK);}
            case ASK->{if(talk(mc,clerk))move(Step.CHOOSE);}
            case CHOOSE->{
                if(desk==null||age<8)break;
                var o=desk.offer;
                check(o.from()==0&&o.to()==-1&&o.npc().equals(clerk)&&o.cash()==6&&!o.owned(),"wrong map seller");
                if(shot.test(mc,PHOTOS.get(0))){press(desk,desk.guideRow(1));move(Step.GUIDE);}
            }
            case GUIDE->{
                if(mc.screen==null&&age>15&&shot.test(mc,PHOTOS.get(1))){marked=true;move(Step.STREET);}
            }
            case STREET->{if(go(mc,.5,45.5))move(Step.NORTH);}
            case NORTH->{if(go(mc,s.x(),s.z()))move(Step.COACHMAN);}
            case COACHMAN->{if(age>6&&talk(mc,coachman))move(Step.TICKET);}
            case TICKET->{
                if(desk==null||age<8)break;
                var o=desk.offer;
                check(marked&&cleared&&o.from()==0&&o.to()==1&&o.fare()==2&&o.cash()==6&&!o.busy()&&
                        !o.owned()&&o.npc().equals(coachman),"wrong northbound quote "+o);
                if(shot.test(mc,PHOTOS.get(2))){press(desk,desk.ride());move(Step.RIDE);}
            }
            case RIDE->{
                if(!(p.getVehicle() instanceof CoachEntity c)||c.from()<0)break;
                check(c.from()==0&&c.to()==1,"wrong northbound coach");
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                camera(mc,c.heading(1)+53,20);
                if(!rideShot&&c.travelled()>=9)rideShot=shot.test(mc,PHOTOS.get(3));
                if(rideShot&&c.travelled()>=26){
                    shift=true;mc.options.keyShift.setDown(true);move(Step.EXIT);
                }
            }
            case EXIT->{
                if(p.isPassenger())mc.options.keyShift.setDown(true);
                else if(left&&p.onGround()){
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    if(walk.face(mc,s.x(),s.y()+1,s.z())&&age>=16&&shot.test(mc,PHOTOS.get(4)))move(Step.STAND);
                }
            }
            case STAND->{if(go(mc,s.x(),s.z()))move(Step.BACK);}
            case BACK->{if(go(mc,.5,47.5))move(Step.PICKET);}
            case CHECK->{if(victory)move(Step.ROAD);}
            case ROAD->{
                if(go(mc,96.5,1.5))move(Step.CENTRE);
                else mc.options.keyJump.setDown(p.horizontalCollision&&p.onGround());
            }
            case CENTRE->{if(go(mc,.5,.5))move(Step.SELLER);}
            case SELLER->{if(go(mc,2.34,47.35))move(Step.TRADE);}
            case TRADE->{if(talk(mc,martin))move(Step.GEAR);}
            case GEAR->{
                if(store==null||age<8)break;
                var o=store.offer;
                check(o.place()==Place.FARM&&o.npc().equals(martin)&&o.resale()==2&&o.cash()==0,"no bow offer");
                equipment(store);move(Step.OFFER);
            }
            case OFFER->{
                if(store==null||age<8)break;
                var sell=store.button(Act.SELL_SPOIL,0);
                check(sell!=null&&sell.active&&p.getInventory().countItem(Items.BOW)==1,"no bow to sell");
                if(shot.test(mc,PHOTOS.get(11))){sale=store.offer;press(store,sell);move(Step.PAID);}
            }
            case PAID->{
                if(!sold||store==null||age<12||store.offer.token()==sale.token()||p.getInventory().countItem(Items.BOW)!=0)break;
                var o=store.offer;
                check(o.npc().equals(martin)&&o.session()==sale.session()&&o.resale()==0&&o.cash()==1&&
                        o.load().grams()<sale.load().grams(),"wrong payment or weight");
                if(shot.test(mc,PHOTOS.get(12))){store.onClose();move(Step.SAVE);}
            }
            case AGAIN->{if(back&&age>=15&&talk(mc,martin))move(Step.QUOTE);}
            case QUOTE->{
                if(store==null||age<10)break;
                var o=store.offer;
                check(o.npc().equals(martin)&&o.place()==Place.FARM&&o.cash()==1&&o.resale()==0&&
                        o.load().grams()<sale.load().grams()&&o.token()!=sale.token(),"stale offer after rejoin");
                if(shot.test(mc,PHOTOS.get(13))){
                    equipment(store);
                    var again=store.button(Act.SELL_SPOIL,0);
                    check(again==null||!again.active,"redeemed bow still for sale");
                    confirmed=true;store.onClose();move(Step.RETURN);
                }
            }
            case RETURN->{if(go(mc,.5,.5))move(Step.FORK);}
            case FORK->{if(go(mc,69,2.10))move(Step.COLD);}
            case COLD->{
                if(age<30||!walk.face(mc,96.5,85.95,8.5))break;
                check(!RoadCampVisual.burning(),"camp relit after sale");
                return shot.test(mc,PHOTOS.get(14));
            }
            default->throw new IllegalStateException("unhandled step "+step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        host(p,true);
        var level=p.serverLevel();
        var b=VoyageBook.get(level);
        paid(b,RoadCamp.get(level));receipt(p.getPersistentData());account(p,b);
        check(step==Step.COLD&&observed>=20&&confirmed&&marked&&cleared&&left&&shift&&victory&&sold&&
                inspected&&before&&back&&p.onGround()&&walked>730&&driven>=20&&driven<=40&&
                level.getGameTime()<relief&&level.getEntity(coachman)==null,"incomplete road day "+walked+" / "+driven);
        log("REGIONAL_DAY_OK guide=true fare=2 voluntaryExit=true start=6 sword=4 shields=0 camp=3 bow=1 sold=1"+
                " silver=1 disk=true rejoin=true retired=true coldTicks="+observed+" swordWear="+wear+
                " walked="+walked+" driven="+driven+" guidedTicks="+guided+" stamp="+recovery);
    }
}
