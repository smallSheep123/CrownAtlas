package cn.crownatlas;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;

/** A fresh local QA world only. Buy the actual north horse and accept feed
 * on its manifest. The extra 48 silver and remote forge purchase are fixtures.
 * The unmodified house walk supplies its own 24 silver after the poor quote. */
final class AtlasSmokeHouseEstate implements AtlasSmokeRegional {
    private static final String QUOTE="regional_house_estate_quote",LOAD="regional_house_estate_loaded",
            BACK="regional_house_estate_horse",BAGS="regional_house_estate_bags";
    private enum Step { NORTH,MARK,CREDIT,ASK,QUOTE,SOLD,DESK,ORDER,LOADED,WORKS,
        SOUTH,HOUSE,VERIFY,EXIT,RETURN,LOOK,BAGS,DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokeHouse house;
    private final AtlasSmokeSaddle saddle;
    private final UUID owner;
    private final Path save,marker;
    private final String scratch,token;
    private final long seed;
    private final Thread original;
    private volatile Step step=Step.NORTH;
    private volatile boolean funded,bought,works,verified,back;
    private volatile UUID horse;
    private volatile Vec3 stable;
    private volatile int actor=-1;
    private Vec3 previous;
    private double walked;
    private int age,waypoint,settled;
    private long orderToken;

    AtlasSmokeHouseEstate(ServerPlayer p,Path save,String scratch,long seed){
        house=new AtlasSmokeHouse(p,save,scratch,seed);
        saddle=new AtlasSmokeSaddle(p,save,scratch,seed);
        this.save=save;this.scratch=scratch;this.seed=seed;
        marker=save.resolve(".atlas-house-estate");
        owner=p.getUUID();original=p.serverLevel().getServer().getRunningThread();
        token=scratch+" "+owner+" "+UUID.randomUUID();
        previous=p.position();
    }
    @Override public List<String> frames(){
        var all=new ArrayList<>(List.of(QUOTE,LOAD));
        all.addAll(house.frames());all.add(BACK);all.add(BAGS);
        return List.copyOf(all);
    }

    private void mark(Minecraft mc)throws IOException{
        var home=mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(mc.isLocalServer()&&mc.getCurrentServer()==null&&mc.getSingleplayerServer()!=null&&
                mc.getSingleplayerServer().getRunningThread()==original&&owner.equals(mc.player.getUUID())&&
                scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                home.getParent().endsWith(".localbuild")&&home.equals(home.toRealPath())&&
                home.resolve("saves").equals(mc.getLevelSource().getBaseDir().toRealPath())&&
                save.equals(home.resolve("saves").resolve(scratch))&&save.equals(save.toRealPath())&&
                Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS),"wrong estate scratch world");
        Files.writeString(marker,token,StandardOpenOption.CREATE_NEW);
    }
    private void authenticate(ServerPlayer p,boolean rejoined){
        var l=p.serverLevel();var s=l.getServer();
        check(Boolean.getBoolean("atlas.smoke")&&s.isSameThread()&&(s.getRunningThread()!=original)==rejoined&&
                s.isSingleplayerOwner(p.getGameProfile())&&s.getPlayerCount()==1&&l==s.overworld()&&
                s.getWorldData().getLevelName().equals(scratch)&&l.getSeed()==seed&&
                s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                l.getChunkSource().getGenerator() instanceof MapGenerator g&&g.start==FirstStop.MAIN&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&l.getDifficulty()==Difficulty.NORMAL&&
                RoadCamp.single(l)&&owner.equals(p.getUUID())&&p.onGround()&&p.containerMenu==p.inventoryMenu&&
                p.getInventory().isEmpty(),"unsafe estate fixture");
        try{
            check(save.equals(save.toRealPath())&&Files.isRegularFile(marker,LinkOption.NOFOLLOW_LINKS)&&
                    marker.equals(marker.toRealPath())&&Files.size(marker)==token.length()&&
                    Files.readString(marker).equals(token),"wrong estate QA marker");
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    private void fund(ServerPlayer p,VoyageBook b,Horse h){
        authenticate(p,false);
        check(!funded&&!bought&&!works&&SaddleYard.local(p,h)&&SaddleYard.available(p,b)&&
                b.coins(owner)==6&&!b.house.sold()&&b.works.owner()==null&&b.escorts.live(owner)==null&&
                b.land.count(horse)==0&&b.land.delivered()==0&&b.market().pack(horse).isEmpty(),
                "unexpected estate start");
        b.credit(owner,48L);
        check(b.coins(owner)==54,"wrong estate credit");
        log("ESTATE_CREDIT localQA=true from=6 delta=48 to=54 horse="+horse+" source=VoyageBook.credit world="+scratch);
        funded=true;
    }
    private void forge(ServerPlayer p,VoyageBook b){
        authenticate(p,false);
        long now=p.serverLevel().getDayTime();
        var offer=b.works.view(owner,now,b.ironSupply(),b.grainPrice(now));
        check(!works&&funded&&bought&&HouseholdPlan.daytime(now)&&!b.house.sold()&&b.escorts.live(owner)==null&&
                b.works.owner()==null&&b.coins(owner)==42&&offer.price()==36&&
                b.works.act(b,owner,now,offer,42,BirchWorks.Act.BUY),"estate QA forge purchase");
        holdings(b,now,false);
        log("ESTATE_WORKS localQA=true visitedForge=false price=36 silver=6 horse="+horse+" feed=1 source=BirchWorks.act");
        works=true;
    }
    private void holdings(VoyageBook b,long now,boolean deed){
        var v=b.works.view(owner,now,b.ironSupply(),b.grainPrice(now));
        check(!b.locked()&&b.house.sold()==deed&&b.ownsHouse(owner)==deed&&b.coins(owner)==(deed?0:6)&&
                horse.equals(b.mounts.owned(owner))&&b.land.count(horse)==1&&b.land.carryingFeed(horse)&&
                b.land.delivered()==0&&b.market().pack(horse).isEmpty()&&owner.equals(v.owner())&&
                v.revision()==1&&v.mode()==BirchWorks.Mode.TOOLS&&v.stock()==2&&v.made()==0&&v.till()==0,
                "estate holdings changed horse="+horse+" deed="+deed+" forge="+v);
    }
    private void disk(ServerPlayer p,VoyageBook b){
        authenticate(p,true);
        house.verify(p);
        long now=p.serverLevel().getDayTime();
        holdings(b,now,true);
        try{
            var file=save.resolve("data/crownatlas_voyages_v1.dat");
            check(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.equals(file.toRealPath()),"wrong ledger path");
            var raw=NbtIo.readCompressed(file.toFile()).getCompound("data");
            check(raw.getInt("version")==15&&raw.getInt("beforeBirchWorks")==14&&
                    raw.getInt("beforeHouseDeed")==13,"missing layers around road cargo");
            holdings(VoyageBook.read(raw),now,true);
        }catch(IOException e){throw new UncheckedIOException(e);}
        log("ESTATE_DISK versions=15/14/13 deed=true works=true stock=2 silver=0 horse="+horse+" feed=1 owner="+owner);
        previous=p.position();
        verified=true;
    }
    private void manifest(SaddleFreight.View v,int feed){
        check(v!=null&&v.actor()==actor&&horse.equals(v.horse())&&owner.equals(v.owner())&&
                v.hand().isEmpty()&&v.cargo().isEmpty()&&v.feed()==feed&&v.iron()==0&&v.used()==feed,
                "wrong horse manifest "+v);
    }
    private void local(ServerPlayer p,Horse h){
        check(LandTradeWire.station(p.position(),h.position())==LandLedger.Stop.NORTH&&
                stable.distanceToSqr(h.position())<=25,"missing horse at north post");
        manifest(SaddleFreight.inspect(p,h),1);
    }

    @Override public void sample(ServerPlayer p){
        var phase=step;
        if(phase==Step.HOUSE){house.sample(p);return;}
        if(p.isRemoved())return;
        var l=p.serverLevel();var b=VoyageBook.get(l);
        check(owner.equals(p.getUUID())&&!b.locked()&&p.isAlive()&&!p.isPassenger()&&!p.isInWall()&&
                !p.getAbilities().mayfly&&p.getInventory().isEmpty(),"wrong estate walk");
        if(phase==Step.VERIFY){
            if(!verified)disk(p,b);
            return;
        }
        var delta=p.position().subtract(previous);
        check(delta.lengthSqr()<4,"estate jump "+previous+" -> "+p.position());
        walked+=delta.horizontalDistance();previous=p.position();
        var sale=SaddleYard.stock(l);
        var owned=b.mounts.owned(owner);
        if(owned==null){
            check(!bought&&b.coins(owner)==(funded?54:6)&&!b.house.sold(),"wrong estate purse or lost horse");
            if(sale!=null){
                if(horse==null){horse=sale.getUUID();actor=sale.getId();stable=sale.position();}
                check(horse.equals(sale.getUUID())&&actor==sale.getId()&&!sale.isTamed()&&!sale.isSaddled()&&
                        !sale.shouldBeSaved()&&!sale.isVehicle(),"sale horse changed");
                if(phase==Step.CREDIT&&!funded)fund(p,b,sale);
            }
            return;
        }
        check(owned.equals(horse)&&sale==null&&funded,"substituted or duplicate horse");
        if(works)holdings(b,l.getDayTime(),verified);
        else check(b.coins(owner)==42&&!b.house.sold(),"wrong horse charge");
        if(!(l.getEntity(owned) instanceof Horse h)){
            check(works&&!back,"horse absent from stable");
            return; // Keep the stable chunk unloaded while away.
        }
        check(h.isAlive()&&!h.isInWall()&&h.isTamed()&&h.isSaddled()&&owner.equals(h.getOwnerUUID())&&
                SaddleYard.owned(owner,h),"wrong live horse, owner or saddle");
        if(!bought){
            check(phase==Step.SOLD&&actor==h.getId()&&stable.distanceToSqr(h.position())<.04,"sale replaced horse");
            manifest(SaddleFreight.inspect(p,h),0);
            log("ESTATE_MOUNT price=12 silver=42 horse="+horse+" actor="+actor+" feet="+h.position());
            bought=true;
        }
        if(phase==Step.WORKS&&!works){local(p,h);forge(p,b);}
        if(phase==Step.RETURN&&!back&&p.distanceToSqr(h)<16&&p.onGround()){
            actor=h.getId();
            local(p,h);
            log("ESTATE_BACK same=true saddled=true horse="+horse+" feed=1 actor="+actor+
                    " feet="+h.position()+" player="+p.position());
            back=true;
        }
    }
    private void next(){age=waypoint=settled=0;step=Step.values()[step.ordinal()+1];}
    private boolean go(Minecraft mc,double x,double z){
        boolean there=walk.go(mc,x,z,.27);
        if(!there&&mc.options.keyUp.isDown()&&mc.player.horizontalCollision&&mc.player.onGround())
            mc.options.keyJump.setDown(true);
        return there&&mc.player.onGround();
    }
    private void north(Minecraft mc){
        if(waypoint<2){
            if(go(mc,.5,waypoint==0?47.5:.5))waypoint++;
        }else if(go(mc,.5,stable==null?-115.5:stable.z)&&
                (step==Step.NORTH||back)&&mc.level.getEntity(actor) instanceof Horse h&&horse.equals(h.getUUID()))next();
    }
    private void exit(Minecraft mc){
        var pos=HouseSite.door();
        var door=mc.level.getBlockState(pos);
        check(door.getValue(DoorBlock.OPEN),"exit door closed");
        double z=door.getShape(mc.level,pos).bounds().getCenter().z<.5?47.6:47.4;
        boolean reached=switch(waypoint){
            case 0->go(mc,-19.5,47.5);
            case 1->go(mc,-15.5,47.5);
            default->go(mc,-11.5,z);
        };
        if(reached&&++waypoint==3)next();
    }
    private void desk(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.screen==null){
            mc.options.keyShift.setDown(true);
            if(age%20==8&&mc.player.isShiftKeyDown()&&mc.player.getMainHandItem().isEmpty())saddle.talk(mc,actor);
            return;
        }
        check(mc.screen instanceof SaddleFreightClient,"wrong estate pannier screen "+mc.screen);
        var ui=(SaddleFreightClient)mc.screen;
        if(ui.waiting()||++settled<7)return;
        manifest(ui.snapshot(),back?1:0);
        if(!back){saddle.press(ui,ui.roadButton());next();}
        else if(photo.test(mc,BAGS)){ui.onClose();next();}
    }
    private void road(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(!(mc.screen instanceof LandTradeClient ui)||ui.waiting()||ui.token()==orderToken||++settled<8)return;
        var v=ui.snapshot();int feed=step==Step.ORDER?0:1;
        check(v.stop()==LandLedger.Stop.NORTH&&owner.equals(v.owner())&&horse.equals(v.horse())&&
                v.revision()==feed&&v.feed()==feed&&v.iron()==0&&v.portSlots()==0&&ui.cash()==42,
                "wrong estate road quote "+v);
        var button=ui.action(LandLedger.Action.ACCEPT);
        if(feed==0){orderToken=ui.token();saddle.press(ui,button);next();}
        else if(photo.test(mc,LOAD)){
            check(!button.active,"duplicate feed offered");
            log("ESTATE_LOAD station=NORTH feed=1 revision=1 silver=42 horse="+horse);
            ui.onClose();next();
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.HOUSE){
            if(house.drive(mc,photo))next();
            return false;
        }
        walk.stop(mc);mc.options.keyShift.setDown(false);mc.options.keyJump.setDown(false);
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        check(++age<2300,"estate phase="+step+" way="+waypoint+" feet="+mc.player.position()+" screen="+mc.screen);
        if(age%300==0)log("ESTATE_WAIT step="+step+" way="+waypoint+" feet="+mc.player.position()+" actor="+actor);
        switch(step){
            case NORTH,RETURN->{if(age>16)north(mc);}
            case MARK->{
                if(age<8)break;
                try{mark(mc);}catch(IOException e){throw new UncheckedIOException(e);}
                next();
            }
            case CREDIT->{if(funded)next();}
            case ASK->{if(age>8&&saddle.talk(mc,actor))next();}
            case QUOTE->{
                if(mc.screen instanceof SaddleClient bill&&age>10&&photo.test(mc,QUOTE)){
                    next();saddle.press(bill,bill.buy());
                }
            }
            case SOLD->{if(bought&&mc.screen==null&&age>10)next();}
            case DESK,BAGS->desk(mc,photo);
            case ORDER,LOADED->road(mc,photo);
            case WORKS->{if(works&&mc.screen==null)next();}
            case SOUTH->{
                if(go(mc,.5,waypoint==0?.5:waypoint==1?47.5:64.5)&&++waypoint==3)next();
            }
            case VERIFY->{if(verified)next();}
            case EXIT->exit(mc);
            case LOOK->{
                if(mc.level.getEntity(actor) instanceof Horse h&&horse.equals(h.getUUID())&&h.isAlive()&&h.isSaddled()&&
                        walk.face(mc,h.getX(),h.getY()+1.12,h.getZ())&&age>12&&photo.test(mc,BACK))next();
            }
            case DONE->{return mc.screen==null&&age>10;}
            default->throw new IllegalStateException("estate phase "+step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        authenticate(p,true);
        var l=p.serverLevel();var b=VoyageBook.get(l);
        check(step==Step.DONE&&works&&verified&&back&&walked>480&&SaddleYard.stock(l)==null&&
                l.getEntity(horse) instanceof Horse,"incomplete estate walk "+walked);
        holdings(b,l.getDayTime(),true);
        local(p,(Horse)l.getEntity(horse));
        log("REGIONAL_HOUSE_ESTATE_OK horse="+horse+" feed=1 deed=true works=true silver=0 rejoin=true same=true"+
                " localQA=48+24 remoteForge=true walked="+walked+" owner="+owner);
    }
}
