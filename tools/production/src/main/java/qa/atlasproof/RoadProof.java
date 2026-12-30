package qa.atlasproof;

import com.mojang.blaze3d.platform.InputConstants;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import org.lwjgl.glfw.GLFW;
import static java.lang.Math.*;

/** A normal survival walk on the installed release. Only native controls
 * drive it. Read the two live saved records on the local server thread. */
final class RoadProof {
    private RoadProof(){}
    private static final BlockPos START=new BlockPos(0,84,64);
    private static final AABB CAMP=new AABB(48,65,-32,138,107,44);
    private static final String JOB="journey.crownatlas.roadJob.",KIT="journey.crownatlas.kit.";
    private static final UUID MARTIN=UUID.nameUUIDFromBytes(
            "crownatlas/resident/minecraft:overworld/rye/merchant".getBytes(StandardCharsets.UTF_8));
    private enum Step {
        STARTING, DESK, MARTIN_IN, WEAPONS, SWORD, ARMOUR, SHIELD, EQUIPPED, LEAVE,
        CROSSING, ROAD, LOOK, ADVANCE, FACE, FIGHT, FORD, DISTANT, APPROACH_FIRE,
        ROLL, CHOICE, TAKE, RECOVERED, CLOSE, REOPEN, RETRACE, CENTRE, SOUTH,
        MARTIN_OUT, COUNTER, SELL, PAID, CHECK_SALE, DONE
    }
    private enum Audit { SPAWN, GEAR, WATCH, CLEAR, CLAIM, REOPEN, SOLD }
    private static Step step=Step.STARTING;
    private static int age,ticks,shots,attacks,defending,wear;
    private static double walked;
    private static float lowest=20;
    private static boolean holding,fightPhoto;
    private static Vec3 previous;
    private static final Map<Integer,UUID> observed=new LinkedHashMap<>();
    private static UUID victory;
    private static long relief,revision;
    private static CompletableFuture<Void> inspection;
    private static CompletableFuture<String> image;
    private static String file;

    private static void log(String text){System.out.println("ATLAS_PROOF ROAD "+text);}
    private static void check(boolean ok,String reason){
        if(!ok)throw new IllegalStateException("road "+step+" at "+ticks+": "+reason);
    }
    private static void next(Step to){step=to;age=0;}
    private static boolean type(Entity e,String key){
        var id=ForgeRegistries.ENTITY_TYPES.getKey(e.getType());
        return id!=null&&id.getNamespace().equals("crownatlas")&&id.getPath().equals(key);
    }
    private static boolean named(Component c,String key){
        return c!=null&&c.getContents() instanceof TranslatableContents t&&t.getKey().equals(key);
    }
    private static boolean fighter(Entity e){
        return e instanceof LivingEntity&&type(e,"road_fighter")&&named(e.getCustomName(),JOB+"bandit");
    }
    private static void photo(Minecraft mc,String label){
        check(image==null,"unfinished photograph");
        file="road_"+label+".png";
        var task=new CompletableFuture<String>();
        image=task;
        Screenshot.grab(mc.gameDirectory,file,mc.getMainRenderTarget(),m->task.complete(m.getString()));
    }
    private static boolean pending(Minecraft mc)throws Exception{
        if(inspection!=null){
            if(!inspection.isDone())return true;
            inspection.join();inspection=null;
        }
        if(image!=null){
            // Taking a picture during the approach must not pause combat.
            if(!image.isDone())return step!=Step.FIGHT;
            var path=mc.gameDirectory.toPath().resolve("screenshots").resolve(file);
            check(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)&&Files.size(path)>23000,"image "+image.join());
            image=null;shots++;
        }
        return false;
    }
    private static CompoundTag live(ServerLevel level,String key){
        SavedData data=level.getDataStorage().get(tag->{throw new IllegalStateException("not loaded "+key);},key);
        check(data!=null,"missing "+key);
        return data.save(new CompoundTag());
    }
    private static boolean equipped(Player p){
        return p.getInventory().countItem(Items.IRON_SWORD)==1&&p.getOffhandItem().is(Items.SHIELD)&&
                p.getInventory().countItem(Items.SHIELD)==1;
    }
    private static boolean oldBow(Player p){
        var bag=p.getInventory();
        if(bag.countItem(Items.BOW)!=1||bag.countItem(Items.ARROW)!=0||bag.countItem(Items.STONE_SWORD)!=0)return false;
        for(var stack:bag.items)if(stack.is(Items.BOW))return stack.getMaxDamage()-stack.getDamageValue()==64;
        return false;
    }
    private static void inspect(Minecraft mc,Audit stage){
        var server=mc.getSingleplayerServer();
        var owner=mc.player.getUUID();
        var pos=mc.player.position();
        check(inspection==null&&server!=null&&mc.isLocalServer()&&mc.getCurrentServer()==null,"not the local world");
        inspection=CompletableFuture.runAsync(()->{
            var level=server.overworld();
            var p=server.getPlayerList().getPlayer(owner);
            check(server.getPlayerCount()==1&&p!=null&&server.isSingleplayerOwner(p.getGameProfile())&&
                    p.serverLevel()==level&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                    level.getDifficulty()==Difficulty.NORMAL&&level.getSeed()==143748L&&
                    level.getSharedSpawnPos().equals(START)&&p.isAlive()&&p.onGround()&&
                    !p.isPassenger()&&p.position().distanceToSqr(pos)<.09,"wrong world, mode or position");
            if(stage==Audit.SPAWN){
                check(p.getInventory().isEmpty()&&p.blockPosition().equals(START),"spawned with equipment");
                log("spawn feet="+pos+" survival=true difficulty=NORMAL");
                return;
            }
            var ledger=live(level,"crownatlas_voyages_v1");
            var accounts=ledger.getList("purses",Tag.TAG_COMPOUND);
            var members=ledger.getCompound("ryeEscort").getList("records",Tag.TAG_COMPOUND);
            check(accounts.size()==1&&members.size()==1,"multiple parties");
            var money=accounts.getCompound(0);var company=members.getCompound(0);
            boolean paid=stage==Audit.SOLD;
            check(owner.equals(money.getUUID("player"))&&money.getLong("silver")== (paid?1:0)&&
                    owner.equals(company.getUUID("owner"))&&company.getString("stage").equals("HOME")&&
                    !company.contains("run")&&!company.contains("spoilsFor")&&company.getInt("success")==0&&
                    company.getInt("failed")==0&&company.getInt("dead")==0&&company.getInt("food")==0&&
                    Arrays.equals(company.getIntArray("roll"),new int[3])&&equipped(p),"unexpected job, recruit or purse");
            for(int i=0;i<3;i++)check(company.getFloat("hp"+i)==0,"a hired fighter took part");
            if(stage==Audit.GEAR||paid){
                var farmer=level.getEntity(MARTIN);
                check(farmer!=null&&p.distanceToSqr(farmer)<25&&p.hasLineOfSight(farmer),"remote purchase");
            }
            boolean carrying=stage==Audit.CLAIM||stage==Audit.REOPEN;
            check(carrying?oldBow(p):p.getInventory().countItem(Items.BOW)==0,"wrong number or kind of weapons");
            check(p.getInventory().countItem(Items.STONE_SWORD)==0&&p.getInventory().countItem(Items.ARROW)==0,"extra loot");
            if(stage==Audit.GEAR){
                log("gear sword=1 shield=1 silver=0 militia=0");
                return;
            }
            var camp=live(level,"crownatlas_green_picket");
            var fighters=level.getEntitiesOfClass(LivingEntity.class,CAMP,e->e.isAlive()&&type(e,"road_fighter"));
            if(stage==Audit.WATCH){
                int bows=0,blades=0;
                for(var f:fighters){
                    check(fighter(f)&&f.getUUID().equals(observed.get(f.getId()))&&p.hasLineOfSight(f)&&
                            f.getHealth()==20,"the sentries changed");
                    if(f.getMainHandItem().is(Items.BOW))bows++;
                    if(f.getMainHandItem().is(Items.STONE_SWORD))blades++;
                }
                check(blades==2&&bows==1&&fighters.size()==3&&p.getX()<72,"not the original three");
                log("watch feet="+p.position()+" seen=3 blades=2 bows=1");
                return;
            }
            check(fighters.isEmpty()&&p.getMainHandItem().is(Items.IRON_SWORD)&&p.getMainHandItem().getDamageValue()>=3,
                    "no sword fight or survivors left");
            for(int i=0;i<3;i++)check(camp.contains("guard"+i,Tag.TAG_FLOAT)&&camp.getFloat("guard"+i)==0,
                    "camp not cleared");
            var goods=company.getList("recovered",Tag.TAG_COMPOUND);
            if(stage==Audit.CLEAR){
                check(owner.equals(camp.getUUID("scout"))&&camp.hasUUID("cleared")&&goods.isEmpty()&&
                        company.getLong("finds")==0&&p.distanceToSqr(96.5,85,12.5)>36,"premature recovery");
                victory=camp.getUUID("cleared");relief=camp.getLong("relief");
                // The receipt identifies the same three bodies observed before contact.
                for(int i=3;i<=5;i++)check(observed.containsValue(UUID.nameUUIDFromBytes(
                        ("crownatlas/company/minecraft:overworld/"+victory+"/"+i).getBytes(StandardCharsets.UTF_8))),
                        "substituted sentry "+i);
                check(relief>level.getGameTime()&&relief-level.getGameTime()<=48000,"cold camp clock");
                log("clear killed=3 damage="+p.getStats().getValue(Stats.CUSTOM.get(Stats.DAMAGE_TAKEN))/10.0+
                        " blocked="+p.getStats().getValue(Stats.CUSTOM.get(Stats.DAMAGE_BLOCKED_BY_SHIELD))/10.0+
                        " swordWear="+p.getMainHandItem().getDamageValue()+" run="+victory);
                return;
            }
            var stamp=p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound("crownatlas:picket_spoils");
            check(!camp.contains("scout")&&!camp.contains("cleared")&&camp.getLong("relief")==relief&&
                    relief>level.getGameTime()&&company.getLong("finds")==1&&company.getLong("lastField")==relief&&
                    owner.equals(stamp.getUUID("owner"))&&victory.equals(stamp.getUUID("run"))&&
                    stamp.getLong("attempt")==relief,"world, roster and traveller receipts disagree");
            if(stage==Audit.CLAIM)revision=company.getLong("revision");
            check(company.getLong("revision")==revision+(paid?1:0),"repeated receipt");
            if(carrying){
                check(p.distanceToSqr(96.5,85,12.5)<=36&&goods.size()==1&&
                        goods.getCompound(0).getByte("kind")==2&&victory.equals(goods.getCompound(0).getUUID("run")),
                        "missing or duplicate entitlement");
                for(var stack:p.getInventory().items)if(stack.is(Items.BOW)){
                    var origin=stack.getTagElement("crownatlas:recovered");
                    check(origin!=null&&origin.getUUID("run").equals(victory)&&origin.getUUID("owner").equals(owner),
                            "wrong bow stamp");
                }
                log((stage==Audit.CLAIM?"claim":"reopen")+" bow=1 durability=64 silver=0 finds=1");
            }else{
                check(paid&&goods.isEmpty()&&!company.contains("recovered"),"unredeemed weapon");
                log("sold bow=0 silver=1 finds=1 deliveries=0");
            }
        },server);
    }

    private static boolean menu(Minecraft mc){
        return mc.screen!=null&&named(mc.screen.getTitle(),JOB+"title")&&!mc.screen.isPauseScreen();
    }
    private static AbstractButton button(Minecraft mc,String key){
        if(menu(mc))for(var child:mc.screen.children())
            if(child instanceof AbstractButton b&&b.visible&&named(b.getMessage(),key))return b;
        return null;
    }
    private static boolean available(Minecraft mc,String key){
        var b=button(mc,key);
        check(b!=null,"missing "+key);
        return b.active;
    }
    private static void click(Minecraft mc,String key){
        var screen=mc.screen;
        var b=button(mc,key);
        check(b!=null&&b.active,"missing or disabled "+key);
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(x>=0&&x<screen.width&&y>=0&&y<screen.height&&screen.getChildAt(x,y).orElse(null)==b&&
                screen.mouseClicked(x,y,0),"covered "+key);
        screen.mouseReleased(x,y,0);
        log("click key="+key+" at="+x+","+y);
    }
    private static boolean roster(Minecraft mc){
        if(mc.screen==null&&age%16==1)KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_K));
        return menu(mc)&&age>=10;
    }
    private static void close(Minecraft mc){
        check(menu(mc)&&mc.screen.keyPressed(GLFW.GLFW_KEY_K,0,0),"cannot close K");
    }
    private static boolean aim(Player p,double x,double y,double z,float tolerance){
        double dx=x-p.getX(),dz=z-p.getZ();
        float yaw=(float)toDegrees(atan2(-dx,dz)),pitch=(float)toDegrees(atan2(p.getEyeY()-y,hypot(dx,dz)));
        p.turn(Mth.clamp(Mth.wrapDegrees(yaw-p.getYRot()),-15f,15f)/.15,
                Mth.clamp(pitch-p.getXRot(),-10f,10f)/.15);
        return abs(Mth.wrapDegrees(yaw-p.getYRot()))<tolerance&&abs(pitch-p.getXRot())<tolerance;
    }
    private static boolean go(Minecraft mc,double x,double z,double within){
        check(mc.screen==null,"menu during travel");
        var p=mc.player;
        double gap=hypot(x-p.getX(),z-p.getZ());
        if(gap<=within)return true;
        if(aim(p,x,p.getEyeY()-.09*gap,z,7)){
            mc.options.keyUp.setDown(true);
            mc.options.keyJump.setDown(p.horizontalCollision&&p.onGround());
        }
        return false;
    }
    private static boolean stopped(Player p){
        return p.onGround()&&p.getDeltaMovement().horizontalDistance()<.01;
    }
    private static boolean talk(Minecraft mc){
        if(mc.screen!=null||!stopped(mc.player))return false;
        for(var e:mc.level.entitiesForRendering())if(e.getUUID().equals(MARTIN)){
            check(e.isAlive()&&type(e,"wayfarer")&&named(e.getCustomName(),JOB+"hirer")&&
                    e.distanceToSqr(4.5,83,45.5)<4,"wrong seller");
            if(!aim(mc.player,e.getX(),e.getY()+1.17,e.getZ(),1)||age<10||
                    !(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=e)return false;
            check(mc.player.distanceToSqr(e)<16&&mc.player.hasLineOfSight(e),"seller out of reach");
            KeyMapping.click(mc.options.keyUse.getKey());
            return true;
        }
        return false;
    }
    private static void defend(Minecraft mc,boolean up){
        if(up&&!holding)KeyMapping.click(mc.options.keyUse.getKey());
        mc.options.keyUse.setDown(up);
        holding=up;
    }
    private static boolean observe(Minecraft mc){
        var p=mc.player;
        if(!aim(p,96.5,85.95,8.5,.6f)||age<16||!stopped(p))return false;
        var actors=mc.level.getEntitiesOfClass(LivingEntity.class,CAMP,e->e.isAlive()&&fighter(e));
        if(actors.size()<3)return false;
        check(actors.size()==3,"extra sentries");
        for(var f:actors)if(!p.hasLineOfSight(f))return false;
        for(var f:actors)observed.put(f.getId(),f.getUUID());
        check(observed.size()==3,"duplicate sentries");
        inspect(mc,Audit.WATCH);photo(mc,"watch");return true;
    }
    private static void fight(Minecraft mc){
        var p=mc.player;
        check(mc.screen==null&&p.getMainHandItem().is(Items.IRON_SWORD)&&equipped(p),"lost equipment");
        LivingEntity foe=null;
        int alive=0;
        for(var e:observed.entrySet()){
            var entity=mc.level.getEntity(e.getKey());
            if(entity==null||!entity.isAlive())continue;
            check(e.getValue().equals(entity.getUUID())&&fighter(entity),"sentry replaced");
            alive++;
            if(p.hasLineOfSight(entity)&&(foe==null||p.distanceToSqr(entity)<p.distanceToSqr(foe)))foe=(LivingEntity)entity;
        }
        if(alive==0){
            defend(mc,false);
            check(fightPhoto&&attacks>=3&&p.getMainHandItem().getDamageValue()>=3,"no real engagement");
            if(!p.isUsingItem())next(Step.FORD);
            return;
        }
        if(foe==null){defend(mc,false);go(mc,96.5,2.5,.5);return;}
        double d=p.distanceTo(foe);
        if(!fightPhoto&&d<=5){
            photo(mc,"fight");fightPhoto=true;
            log("fight feet="+p.position()+" enemy="+foe.getId()+" range="+d);
        }
        if(d>3.06){defend(mc,false);go(mc,foe.getX(),foe.getZ(),1.8);return;}
        aim(p,foe.getX(),foe.getEyeY()-.35,foe.getZ(),1);
        float charge=p.getAttackStrengthScale(.5f);
        defend(mc,charge<.90f);
        if(charge>=.97f&&!p.isUsingItem()&&mc.hitResult instanceof EntityHitResult hit){
            var actual=hit.getEntity();
            if(actual.isAlive()&&actual.getUUID().equals(observed.get(actual.getId()))&&p.hasLineOfSight(actual)){
                KeyMapping.click(mc.options.keyAttack.getKey());
                attacks++;
            }
        }
        if(d<2.45&&p.getX()>79)mc.options.keyDown.setDown(true);
        else if(d>2.8)mc.options.keyUp.setDown(true);
    }

    static String tick(Minecraft mc)throws Exception{
        if(mc.level==null||mc.player==null)return null;
        var p=mc.player;var pos=p.position();
        ticks++;age++;
        if(ticks%100==0)log("step="+step+" at="+pos+" hp="+p.getHealth()+" attacks="+attacks+" walked="+walked+
                " screen="+(mc.screen==null?"none":mc.screen.getTitle().getString()));
        check(ticks<3200&&age<(step==Step.FIGHT?1100:600),"timeout");
        mc.options.keyUp.setDown(false);mc.options.keyDown.setDown(false);mc.options.keyJump.setDown(false);
        if(step!=Step.FIGHT)defend(mc,false);
        if(step==Step.STARTING&&(age<55||!p.onGround()||mc.screen!=null||mc.getOverlay()!=null||
                mc.levelRenderer.countRenderedChunks()<6))return null;
        check(p.isAlive()&&!p.isInWaterOrBubble()&&!p.isInWall()&&!p.getAbilities().mayfly&&
                !p.isPassenger(),"lost survival traveller");
        if(previous!=null){
            var d=pos.subtract(previous);
            check(d.horizontalDistance()<3&&abs(d.y)<2,"discontinuous travel "+d);
            walked+=d.horizontalDistance();
        }
        previous=pos;lowest=min(lowest,p.getHealth());
        if(p.isBlocking())defending++;
        if(p.getOffhandItem().is(Items.SHIELD))wear=max(wear,p.getOffhandItem().getDamageValue());
        if(pending(mc)||mc.getOverlay()!=null)return null;
        switch(step){
            case STARTING->{
                check(pos.distanceToSqr(Vec3.atBottomCenterOf(START))<.001&&abs(Mth.wrapDegrees(p.getYRot()-180))<.5&&
                        mc.level.getBlockState(START.below()).is(Blocks.GRAVEL)&&p.getInventory().isEmpty(),
                        "not at the northern-facing main spawn");
                inspect(mc,Audit.SPAWN);next(Step.DESK);
            }
            case DESK->{if(go(mc,2.34,47.35,.35)&&stopped(p))next(Step.MARTIN_IN);}
            case MARTIN_IN->{if(talk(mc))next(Step.WEAPONS);}
            case WEAPONS->{
                if(menu(mc)&&age>=8){
                    check(button(mc,JOB+"hire")!=null&&available(mc,JOB+"quote"),"no fresh counter offer");
                    click(mc,KIT+"open");next(Step.SWORD);
                }
            }
            case SWORD->{if(age>=8){click(mc,KIT+"blade");next(Step.ARMOUR);}}
            case ARMOUR->{
                if(age>=10&&button(mc,KIT+"open")!=null&&p.getInventory().countItem(Items.IRON_SWORD)==1){
                    check(p.getOffhandItem().isEmpty(),"unexpected second purchase");
                    click(mc,KIT+"open");next(Step.SHIELD);
                }
            }
            case SHIELD->{if(age>=8){click(mc,KIT+"shield");next(Step.EQUIPPED);}}
            case EQUIPPED->{
                if(age>=12&&button(mc,KIT+"open")!=null&&equipped(p)){
                    check(!available(mc,JOB+"hire"),"money remained after both purchases");
                    inspect(mc,Audit.GEAR);photo(mc,"armed");next(Step.LEAVE);
                }
            }
            case LEAVE->{click(mc,JOB+"close");next(Step.CROSSING);}
            case CROSSING->{
                if(mc.screen!=null||age<6)break;
                if(!p.getMainHandItem().is(Items.IRON_SWORD)){
                    int slot=0;
                    while(slot<9&&!p.getInventory().getItem(slot).is(Items.IRON_SWORD))slot++;
                    check(slot<9,"blade outside the hotbar");
                    if(age%15==6)KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
                }else if(go(mc,.5,.5,.35))next(Step.ROAD);
            }
            case ROAD->{if(go(mc,69,2.10,.38))next(Step.LOOK);}
            case LOOK->{if(observe(mc))next(Step.ADVANCE);}
            case ADVANCE->{if(go(mc,84.85,2.25,.35))next(Step.FACE);}
            case FACE->{if(aim(p,89.5,86.2,5.5,.6f))next(Step.FIGHT);}
            case FIGHT->fight(mc);
            case FORD->{
                if(go(mc,96.5,1.5,.45)&&stopped(p)){
                    inspect(mc,Audit.CLEAR);next(Step.DISTANT);
                }
            }
            case DISTANT->{
                if(roster(mc)){
                    var b=button(mc,KIT+"salvage");
                    check(b!=null&&!b.active&&button(mc,KIT+"tapBow")==null,"remote recovery was available");
                    close(mc);next(Step.APPROACH_FIRE);
                }
            }
            case APPROACH_FIRE->{if(go(mc,96.5,9.35,.4)&&stopped(p))next(Step.ROLL);}
            case ROLL->{if(roster(mc)){click(mc,KIT+"salvage");next(Step.CHOICE);}}
            case CHOICE->{
                if(age>=10){
                    var blade=button(mc,KIT+"tapBlade");var bow=button(mc,KIT+"tapBow");
                    check(blade!=null&&blade.active&&bow!=null&&bow.active&&p.getInventory().countItem(Items.BOW)==0,
                            "missing one of the camp choices");
                    photo(mc,"choice");next(Step.TAKE);
                }
            }
            case TAKE->{click(mc,KIT+"tapBow");next(Step.RECOVERED);}
            case RECOVERED->{
                if(age>=12&&menu(mc)&&oldBow(p)&&button(mc,KIT+"tapBow")==null){
                    check(button(mc,KIT+"tapBlade")==null&&button(mc,KIT+"salvage")==null,"second weapon after collection");
                    inspect(mc,Audit.CLAIM);photo(mc,"taken");next(Step.CLOSE);
                }
            }
            case CLOSE->{close(mc);next(Step.REOPEN);}
            case REOPEN->{
                if(roster(mc)){
                    check(oldBow(p)&&button(mc,KIT+"salvage")==null&&button(mc,KIT+"tapBow")==null&&
                            button(mc,KIT+"tapBlade")==null,"claim returned on a fresh K screen");
                    inspect(mc,Audit.REOPEN);close(mc);next(Step.RETRACE);
                }
            }
            case RETRACE->{if(go(mc,96.5,1.5,.36))next(Step.CENTRE);}
            case CENTRE->{if(go(mc,.5,.5,.35))next(Step.SOUTH);}
            case SOUTH->{if(go(mc,2.34,47.35,.35)&&stopped(p))next(Step.MARTIN_OUT);}
            case MARTIN_OUT->{if(talk(mc))next(Step.COUNTER);}
            case COUNTER->{
                if(menu(mc)&&age>=10){
                    check(oldBow(p)&&button(mc,JOB+"hire")!=null,"wrong return counter");
                    click(mc,KIT+"open");next(Step.SELL);
                }
            }
            case SELL->{if(age>=10){click(mc,KIT+"sell");next(Step.PAID);}}
            case PAID->{
                if(age>=12&&button(mc,KIT+"open")!=null&&p.getInventory().countItem(Items.BOW)==0){
                    check(available(mc,JOB+"hire"),"sale did not restore one affordable recruit");
                    inspect(mc,Audit.SOLD);photo(mc,"sold");next(Step.CHECK_SALE);
                }
            }
            case CHECK_SALE->{
                click(mc,KIT+"open");
                check(button(mc,KIT+"sell")==null&&button(mc,KIT+"blade")!=null,"same item offered again");
                close(mc);next(Step.DONE);
            }
            case DONE->{
                if(age<10||mc.screen!=null)break;
                check(shots==6&&observed.size()==3&&walked>300&&p.getMainHandItem().is(Items.IRON_SWORD)&&
                        equipped(p)&&p.getInventory().countItem(Items.BOW)==0,"incomplete field proof");
                log("return shots="+shots+" ticks="+ticks+" shieldTicks="+defending+" swordWear="+p.getMainHandItem().getDamageValue());
                return "road=true survival=true blade=true shield=true hired=0 seen=3 killed=3 pickedBow=1 duplicate=false sold=1 silver=1 deliveries=0 shots=6"+
                        " walked="+walked+" attacks="+attacks+" lowest="+lowest+" wear="+wear;
            }
        }
        return null;
    }
}
