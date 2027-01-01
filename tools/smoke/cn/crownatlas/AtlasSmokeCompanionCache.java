package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.BirchCache.*;
import static java.lang.Math.*;

/** Only the first eleven published trail views. At the porch we turn west
 * instead of eating the cake. No inventory, creature or player injection. */
final class AtlasSmokeCompanionCache implements AtlasSmokeRegional {
    private enum Step { TRAIL, START, PORCH, ASK, BANK, WEST, TURN, SIDE, SEE, IDENTIFY, CHEST, OPEN, TAKE,
        EMPTY, NORTH, TREE, REAR, GATEWAY, UNLATCH, ENTER, SHEAR, PICK, FOLD, LEAVE, SAFE, SAVE, BACK }
    private final List<String> slides=List.of("wood","side","cache","open","empty","fold","shear","wool","back")
            .stream().map(s->"regional_cache_"+s).toList();
    private final List<String> frames;
    private final Path save;
    private final long seed;
    private final String scratch;
    private final UUID owner,guest;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private AtlasSmokeCompanionTrail trail;
    private AtlasSmokeFreeMarchSave reload;
    private volatile Step step=Step.TRAIL;
    private volatile UUID sheep;
    private volatile boolean ready,raised,taken,opened,snipped,returned;
    private volatile int picked;
    private int age,frame,asks;
    private boolean writing;
    private volatile boolean sent;
    private int traveller,animal;
    private Vec3 feet;
    private double walked;
    private long clock;

    AtlasSmokeCompanionCache(ServerPlayer p,Path save,String scratch,long seed){
        owner=p.getUUID();guest=Wayfarer.stableId(p.serverLevel(),Companion.ID);
        this.save=save;this.scratch=scratch;this.seed=seed;
        trail=new AtlasSmokeCompanionTrail(p,save,scratch,seed);
        var list=new ArrayList<>(trail.approachFrames());list.addAll(slides);
        frames=List.copyOf(list);
    }
    @Override public List<String> frames(){return frames;}
    private static boolean used(ItemStack s){return s.is(Items.SHEARS)&&s.getCount()==1&&s.getDamageValue()==1;}
    private static boolean fleece(ItemStack s,int wool){return SandArms.plain(s)&&s.getCount()==wool&&wool>=1&&wool<=3;}
    private boolean account(Companion c,VoyageBook b){
        return !c.locked()&&!c.onWatch(owner)&&c.pact().equals(new CompanionPact(owner,1))&&
                !b.locked()&&b.escorts.live(owner)==null&&b.coins(owner)==4;
    }
    private static Sheep only(ServerPlayer p){
        var animals=p.serverLevel().getEntitiesOfClass(Sheep.class,new AABB(PEN).inflate(26),BirchCache::nativeSheep);
        check(animals.size()==1,"generated grazers "+animals.size());
        return animals.get(0);
    }
    CompoundTag receipt(ServerPlayer p){
        var l=p.serverLevel();var s=only(p);var bag=p.getInventory();var box=barrel(l);
        check(owner.equals(p.getUUID())&&account(Companion.get(l),VoyageBook.get(l))&&
                s.isAlive()&&s.getHealth()==s.getMaxHealth()&&s.getUUID().equals(sheep)&&s.getColor()==DyeColor.BROWN&&
                box!=null&&box.isEmpty()&&!stocked(l)&&bag.countItem(Items.SHEARS)==1&&used(bag.getItem(0))&&
                bag.countItem(Items.BROWN_WOOL)==picked&&fleece(bag.getItem(1),picked),"changed harvest, sheep or traveller");
        var tag=new CompoundTag();tag.putUUID("sheep",s.getUUID());tag.putInt("wool",picked);return tag;
    }
    void disk(CompoundTag player,Companion c,VoyageBook book){
        var items=player.getList("Inventory",Tag.TAG_COMPOUND);
        check(account(c,book)&&items.size()==2&&items.getCompound(0).getByte("Slot")==0&&
                items.getCompound(1).getByte("Slot")==1&&used(ItemStack.of(items.getCompound(0)))&&
                fleece(ItemStack.of(items.getCompound(1)),picked),"wrong persisted equipment or pact");
    }
    private void start(ServerPlayer p,Wayfarer w,Sheep s){
        trail.handOver(p);trail=null;
        var l=p.serverLevel();var c=Companion.get(l);
        int grass=0;
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)if(l.getBlockState(PEN.offset(i,-1,j)).is(Blocks.GRASS_BLOCK))grass++;
        check(Companion.ID.equals(w.identity())&&c.present(w)&&stocked(l)&&
                l.getBlockState(GATE).is(Blocks.SPRUCE_FENCE_GATE)&&!l.getBlockState(GATE).getValue(BlockStateProperties.OPEN)&&
                l.canSeeSky(PEN.north().above())&&
                grass>0&&!s.isNoAi()&&s.readyForShearing()&&
                s.getColor()==DyeColor.BROWN&&s.distanceToSqr(Vec3.atCenterOf(PEN))<4&&
                !SandStalk.nativeSheep(s),"wrong barrel, grass or grazing sheep");
        traveller=w.getId();animal=s.getId();feet=p.position();
        log("CACHE_FOLD sheep="+s.getUUID()+" grass=true sealed=true at="+s.position());
        sheep=s.getUUID();
    }
    @Override public void sample(ServerPlayer p){
        var phase=step;
        if(phase==Step.TRAIL){trail.sample(p);return;}
        if(phase==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var ledger=VoyageBook.get(l);var c=Companion.get(l);
        var w=(Wayfarer)l.getEntity(guest);
        if(sheep==null){
            check(phase==Step.START&&w!=null,"unexpected lodge handoff");
            start(p,w,only(p));
        }
        var s=(Sheep)l.getEntity(sheep);
        if(phase==Step.BACK&&(s==null||w==null)&&!returned)return;
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.getAbilities().mayfly&&!p.isPassenger()&&
                !p.isInWaterOrBubble()&&!p.isInWall()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==l.getGameTime()&&
                l.getGameTime()>=clock&&account(c,ledger)&&w!=null&&c.present(w)&&w.isAlive()&&
                s!=null&&s.isAlive()&&s.getHealth()==s.getMaxHealth()&&s.getColor()==DyeColor.BROWN,
                "lost company, grazer or daylight at "+phase);
        clock=l.getGameTime();
        if(phase==Step.BACK){
            check(reload.done()&&w.getId()!=traveller&&s.getId()!=animal,"original live bodies survived disconnect");
            returned=true;
        }else check(w.getId()==traveller&&s.getId()==animal,"actor replaced");
        double stride=feet.subtract(p.position()).horizontalDistance();
        check(stride<2&&abs(feet.y-p.getY())<1.5,"unwalked step "+feet+" -> "+p.position());
        walked+=stride;feet=p.position();
        if((phase==Step.BANK||phase==Step.WEST||phase==Step.TURN||phase==Step.SIDE)&&clock%15==0)
            log("CACHE_ROUTE step="+phase+" feet="+p.position()+" guest="+w.position());
        if(phase==Step.ASK||phase==Step.IDENTIFY){
            var target=phase==Step.ASK?STUMP:CASK;
            ready=p.onGround()&&w.onGround()&&!w.busy()&&p.hasLineOfSight(w)&&p.distanceToSqr(w)<=25&&
                    target.equals(trace(p,w))&&sees(p,CASK)==(phase==Step.IDENTIFY);
            if(!ready&&clock%80==0)
                log("CACHE_SIGHT step="+phase+" guest="+w.position()+" gap="+p.distanceTo(w)+" busy="+w.busy()+
                        " together="+p.hasLineOfSight(w)+" playerView="+sees(p,target)+" guestView="+sees(w,target));
            if(ready&&sent&&w.activity()==Wayfarer.Activity.WORK){
                var d=Vec3.atCenterOf(target).subtract(w.position());
                double yaw=toDegrees(atan2(-d.x,d.z));
                if(abs(Mth.wrapDegrees(w.getYHeadRot()-yaw))<20)raised=true;
            }
        }
        var bag=p.getInventory();var shears=bag.getItem(0);
        if(!taken&&!bag.isEmpty()){
            check(phase==Step.TAKE&&untouched(shears)&&sees(p,CASK)&&barrel(l).isEmpty()&&
                    trace(p,w)==null&&p.distanceToSqr(Vec3.atCenterOf(CASK))<16,"unexpected cache transfer");
            log("CACHE_TAKE shears=1 wear=0 empty=true hint=false silver=4");
            taken=true;
        }
        if(!taken){check(stocked(l),"supplies missing before transfer");return;}
        check(barrel(l)!=null&&barrel(l).isEmpty()&&bag.countItem(Items.SHEARS)==1,"restocked or copied tools");
        if(!opened&&l.getBlockState(GATE).getValue(BlockStateProperties.OPEN)){
            check(phase==Step.UNLATCH&&p.distanceToSqr(Vec3.atCenterOf(GATE))<16,"uninvited entrance");
            opened=true;
        }
        if(!snipped&&used(shears)){
            var drops=l.getEntitiesOfClass(ItemEntity.class,s.getBoundingBox().inflate(3),e->SandArms.plain(e.getItem()));
            int wool=drops.stream().mapToInt(e->e.getItem().getCount()).sum();
            check(phase==Step.SHEAR&&sent&&opened&&s.isSheared()&&s.distanceToSqr(p)<12&&p.hasLineOfSight(s)&&
                    wool>=1&&wool<=3&&bag.countItem(Items.BROWN_WOOL)==0,"missing physical drops after shearing");
            log("CACHE_SHEAR sheep="+sheep+" health="+s.getHealth()+" wear=1 drops="+wool+" at="+s.position());
            snipped=true;
        }
        int wool=bag.countItem(Items.BROWN_WOOL);
        check((snipped?used(shears):untouched(shears))&&wool>=picked&&wool<=3&&
                (wool==0||snipped&&fleece(bag.getItem(1),wool)),"invalid fleece or tool wear");
        picked=wool;
    }
    private void next(Step s){age=0;sent=ready=raised=false;step=s;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> put,boolean ok){
        if(!writing&&!ok)return false;
        writing=!put.test(mc,slides.get(frame));
        if(!writing)frame++;
        return !writing;
    }
    private boolean move(Minecraft mc,double x,double z){
        boolean there=walk.go(mc,x,z,.28);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return there&&mc.player.onGround();
    }
    private boolean face(Minecraft mc,BlockPos at){
        return walk.face(mc,at.getX()+.5,at.getY()+.52,at.getZ()+.5);
    }
    private boolean sight(Minecraft mc,BlockPos at){
        return face(mc,at)&&mc.hitResult instanceof BlockHitResult hit&&at.equals(hit.getBlockPos());
    }
    private void ask(Minecraft mc,BiPredicate<Minecraft,String> put){
        boolean wood=step==Step.ASK;
        var at=wood?STUMP:CASK;
        if(!sent){
            if(face(mc,at)&&ready&&age>=14&&mc.screen==null){
                sent=true;asks++;KeyMapping.click(EscortClient.PARTY.getKey());
            }
            return;
        }
        if(!(mc.screen instanceof EscortClient.Panel ui))return;
        var note=ui.offer.message();
        String key=wood?"wood":"cache";
        check(ui.offer.place()==EscortLedger.Place.FIELD&&ui.offer.cash()==4&&ui.offer.team().count()==0&&
                note!=null&&note.getString().contains(Component.translatable("journey.crownatlas.companion.trail."+key).getString()),
                "expected "+key+" note, got "+note);
        if(!photo(mc,put,raised&&age>=30))return;
        log("CACHE_ASK n="+asks+" mark="+key+" visible="+!wood+" pointing=true");
        ui.onClose();next(wood?Step.BANK:Step.CHEST);
    }
    private Sheep clientSheep(Minecraft mc){
        for(var e:mc.level.entitiesForRendering())if(e instanceof Sheep s&&s.getUUID().equals(sheep))return s;
        return null;
    }
    private void shear(Minecraft mc,BiPredicate<Minecraft,String> put,Sheep s){
        var p=mc.player;
        if(snipped){next(Step.PICK);return;}
        if(sent||s==null)return;
        if(p.distanceToSqr(s)>5.7&&!writing){move(mc,s.getX(),s.getZ());return;}
        boolean view=walk.face(mc,s.getX(),s.getEyeY()-.2,s.getZ());
        boolean aim=view&&p.onGround()&&mc.hitResult instanceof EntityHitResult hit&&hit.getEntity()==s;
        if(frame==6&&!photo(mc,put,aim&&s.readyForShearing()&&untouched(p.getMainHandItem())))return;
        if(!aim||!s.readyForShearing()||!untouched(p.getMainHandItem()))return;
        sent=true;
        mc.gameMode.interact(p,s,InteractionHand.MAIN_HAND);
    }
    private void gather(Minecraft mc,BiPredicate<Minecraft,String> put,Sheep s){
        var p=mc.player;
        var drops=mc.level.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(6),e->SandArms.plain(e.getItem()));
        if(!writing&&!drops.isEmpty()&&(picked==0||age<70)){
            var item=drops.get(0);move(mc,item.getX(),item.getZ());return;
        }
        boolean look=s!=null&&walk.face(mc,s.getX(),s.getEyeY(),s.getZ());
        if(photo(mc,put,look&&age>15&&fleece(p.getInventory().getItem(1),picked)&&used(p.getMainHandItem()))){
            next(Step.FOLD);
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> put){
        if(step==Step.TRAIL){
            trail.drive(mc,put);
            if(trail.atLodge())next(Step.START);
            return false;
        }
        if(step==Step.SAVE){
            if(reload==null)reload=AtlasSmokeFreeMarchSave.afterShearing(mc,save,scratch,seed,this);
            if(reload.rejoin(mc))next(Step.BACK);
            return false;
        }
        var p=mc.player;
        if(mc.level==null||p==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        mc.options.keyShift.setDown(false);
        var s=clientSheep(mc);
        if(++age%120==0)log("CACHE_WAIT step="+step+" at="+p.position()+" sheep="+s+" hit="+mc.hitResult+
                " ready="+ready+" pointing="+raised+" taken="+taken+" wool="+picked);
        check(age<420,"cache timeout "+step+" at="+p.position()+" sheep="+s+" hit="+mc.hitResult);
        switch(step){
            case START->{if(sheep!=null)next(Step.PORCH);}
            case PORCH->{if(move(mc,71.5,-563.5))next(Step.ASK);}
            case ASK,IDENTIFY->ask(mc,put);
            // The diagonal towards the woodpile clips the raised corner at
            // (67,101,-565). Walk over the turf first. Both changes of level
            // now have real dry footprints on the straight, clear aisle.
            case BANK->{if(move(mc,70.5,-562.5))next(Step.WEST);}
            case WEST->{if(move(mc,67.55,-562.5))next(Step.TURN);}
            case TURN->{if(move(mc,67.55,-567.5))next(Step.SIDE);}
            case SIDE->{if(move(mc,66.5,-570.5))next(Step.SEE);}
            case SEE->{if(photo(mc,put,sight(mc,CASK)&&age>13))next(Step.IDENTIFY);}
            case CHEST->{
                if(age>10&&sight(mc,CASK)){
                    next(Step.OPEN);
                    mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,(BlockHitResult)mc.hitResult);
                }
            }
            case OPEN->{
                if(!(mc.screen instanceof ContainerScreen screen)||age<8)break;
                var menu=screen.getMenu();
                check(menu.getRowCount()==3&&menu.getCarried().isEmpty()&&untouched(menu.getSlot(0).getItem()),"not the cache");
                for(int i=1;i<27;i++)check(!menu.getSlot(i).hasItem(),"extra stock");
                if(photo(mc,put,true)){
                    next(Step.TAKE);
                    mc.gameMode.handleInventoryMouseClick(menu.containerId,0,0,ClickType.SWAP,p);
                }
            }
            case TAKE->{
                if(taken&&mc.screen instanceof ContainerScreen screen&&age>=9){
                    if(!photo(mc,put,!screen.getMenu().getSlot(0).hasItem()&&untouched(p.getMainHandItem())))break;
                    screen.onClose();next(Step.EMPTY);
                }
            }
            case EMPTY->{if(age>7)next(Step.NORTH);}
            case NORTH->{if(move(mc,67.5,-571.5))next(Step.TREE);}
            case TREE->{if(move(mc,67.5,-573.5))next(Step.REAR);}
            case REAR->{if(move(mc,71.5,-574.5))next(Step.GATEWAY);}
            case GATEWAY->{if(move(mc,76.5,-574.5))next(Step.UNLATCH);}
            case UNLATCH->{
                if(!sent){
                    if(!photo(mc,put,age>14&&s!=null&&s.readyForShearing()&&sight(mc,GATE)))break;
                    sent=true;mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,(BlockHitResult)mc.hitResult);
                }else if(opened&&mc.level.getBlockState(GATE).getValue(BlockStateProperties.OPEN))next(Step.ENTER);
            }
            case ENTER->{
                if(move(mc,76.5,-571.7)||p.getZ()>-572.1&&s!=null&&p.distanceToSqr(s)<4)next(Step.SHEAR);
            }
            case SHEAR->shear(mc,put,s);
            case PICK->gather(mc,put,s);
            case FOLD->{if(move(mc,76.5,-571.7))next(Step.LEAVE);}
            case LEAVE->{if(move(mc,76.5,-574.5))next(Step.SAFE);}
            case SAFE->{
                if(!sent&&age<35&&sight(mc,GATE)&&mc.level.getBlockState(GATE).getValue(BlockStateProperties.OPEN)){
                    sent=true;mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,(BlockHitResult)mc.hitResult);
                }
                if(age>=35&&move(mc,74.5,-574.5)){
                    log("CACHE_WOOL sheep="+sheep+" wool="+picked+" alive=true trade=true silver=4");
                    next(Step.SAVE);
                }
            }
            case BACK->{
                if(returned&&s!=null&&photo(mc,put,age>27&&used(p.getMainHandItem())&&
                        fleece(p.getInventory().getItem(1),picked)&&walk.face(mc,s.getX(),s.getEyeY(),s.getZ())))return true;
            }
            default->throw new AssertionError(step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        receipt(p);
        check(frame==slides.size()&&asks==2&&taken&&opened&&snipped&&returned&&reload.done()&&
                walked>22&&walked<60&&p.serverLevel().getEntity(guest) instanceof Wayfarer w&&Companion.get(p.serverLevel()).present(w),
                "incomplete detour "+walked);
        log("REGIONAL_COMPANION_CACHE_OK sheep="+sheep+" wool="+picked+
                " shears=1 wear=1 empty=true guest="+guest+" silver=4 reload=true metres="+walked);
    }
}
