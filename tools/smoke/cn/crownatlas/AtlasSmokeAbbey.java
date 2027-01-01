package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AbbeyTrail.*;
import static cn.crownatlas.AtlasSmoke.*;

/** Walk out of Sandford without a kit. No quest flag, kit, teleport,
 * intervention in the battle or clock override. Shoot at the back wall. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeAbbey implements AtlasSmokeRegional {
    private static final String TEXT="journey.crownatlas.abbey.",PREFIX="regional_abbey_bow_";
    private enum Step { WALK,EARLY,INSPECT,TAKE,STOW,SAVE,REPEAT,DRAW,SHOT }
    private static volatile AtlasSmokeAbbey active;
    private static final int[][] STOPS={
            {11721,8214},{11724,8260},{11728,8292},{11713,8288},{11713,8280},
            {11695,8280},{11665,8280},{11665,8310},{11637,8310},{11583,8310}};
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final AtlasSmokeRange range;
    private final AtlasSmokeStalk stalk;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private AtlasSmokeFreeMarchSave reload;
    private volatile Step step=Step.WALK;
    private volatile boolean shift,claimed,seen,shot;
    private volatile long now;
    private int stage,age,clicks;
    private long clicked=-1;
    private String reply;
    private boolean writing;
    private Vec3 feet;
    private double walked;
    private int drawn;

    AtlasSmokeAbbey(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,false);
    }
    AtlasSmokeAbbey(ServerPlayer p,Path save,String scratch,long seed,boolean practice){
        this(p,save,scratch,seed,practice,null);
    }
    AtlasSmokeAbbey(ServerPlayer p,Path save,String scratch,long seed,AtlasSmokeStalk stalk){
        this(p,save,scratch,seed,false,stalk);
    }
    private AtlasSmokeAbbey(ServerPlayer p,Path save,String scratch,long seed,boolean practice,AtlasSmokeStalk stalk){
        this.stalk=stalk;
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();feet=p.position();
        range=practice?new AtlasSmokeRange(owner,save,scratch,seed):null;
        check(active==null&&p.blockPosition().equals(FirstStop.SANDFORD.feet())&&
                p.getInventory().isEmpty()&&!SurveyMap.known(p,RACK.getX(),RACK.getZ()),"wrong abbey start");
        active=this;
    }
    @Override public List<String> frames(){
        if(stalk!=null)return stalk.frames();
        if(range!=null)return range.frames();
        return List.of("window","wind","ridge","inspect","bow","again","draw","shot")
                .stream().map(n->PREFIX+n).toList();
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active;
        if(a==null||!(e.getMessage().getContents() instanceof TranslatableContents t))return;
        if(a.range!=null)a.range.message(t.getKey());
        if(!t.getKey().startsWith(TEXT))return;
        String key=t.getKey().substring(TEXT.length());
        if(key.equals("sighting"))a.seen=true;
        else if(a.clicked>=0)a.reply=key;
    }
    private static void kit(ItemStack bow,ItemStack arrows,boolean used){
        check(bow.is(Items.BOW)&&bow.getCount()==1&&bow.hasCustomHoverName()&&
                bow.getHoverName().getContents() instanceof TranslatableContents c&&c.getKey().equals(TEXT+"bow")&&
                bow.getMaxDamage()-bow.getDamageValue()==(used?63:64)&&arrows.is(Items.ARROW)&&
                arrows.getCount()==(used?11:12),"wrong hunt equipment "+bow+" / "+arrows);
    }
    static CompoundTag equipped(ServerPlayer p){
        var b=VoyageBook.get(p.serverLevel());
        var bag=p.getInventory();
        var record=AbbeyClaim.get(p.serverLevel());
        var owner=p.getUUID();
        check(!b.locked()&&b.coins(owner)==6&&bag.selected==2&&bag.countItem(Items.BOW)==1&&
                bag.countItem(Items.ARROW)==12&&owner.equals(record.owner())&&AbbeyClaim.stamped(p.getPersistentData(),owner)&&
                SurveyMap.known(p,WINDOW.getX(),WINDOW.getZ())&&SurveyMap.known(p,RACK.getX(),RACK.getZ()),"lost find");
        kit(bag.getItem(0),bag.getItem(1),false);
        return record.save(new CompoundTag());
    }
    static void disk(CompoundTag p,UUID owner,CompoundTag row){
        var bag=p.getList("Inventory",Tag.TAG_COMPOUND);
        check(owner.equals(AbbeyClaim.read(row).owner())&&AbbeyClaim.stamped(p.getCompound("ForgeData"),owner)&&
                bag.size()==2&&bag.getCompound(0).getByte("Slot")==0&&bag.getCompound(1).getByte("Slot")==1&&
                p.getInt("SelectedItemSlot")==2,"wrong disk receipts or gear");
        kit(ItemStack.of(bag.getCompound(0)),ItemStack.of(bag.getCompound(1)),false);
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.STOW&&stalk!=null){stalk.sample(p);return;}
        if(step==Step.STOW&&range!=null){range.sample(p);return;}
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();
        var b=VoyageBook.get(l);
        var here=p.position();
        now=l.getGameTime();shift=p.isShiftKeyDown();
        check(owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.isAlive()&&
                !p.isPassenger()&&!p.getAbilities().mayfly&&!p.isInWaterOrBubble()&&!p.isInWall()&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==now&&
                !b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&
                SandFront.get(l).allegiance(owner)==0,"unexpected help or pledge "+here);
        double d=here.subtract(feet).horizontalDistance();
        // Like the Sandford volunteer route, accept several walking inputs
        // delivered together on a single integrated server tick.
        check(d<1.6&&Math.abs(here.y-feet.y)<1.6,"trip interrupted "+feet+" -> "+here);
        walked+=d;feet=here;
        var bag=p.getInventory();
        int arrows=bag.countItem(Items.ARROW);
        if(bag.isEmpty()){check(!claimed&&step.ordinal()<=Step.TAKE.ordinal(),"lost pack");return;}
        if(!claimed){
            check(step==Step.TAKE&&clicks==3&&RACK.closerToCenterThan(here,4.5)&&
                    generated(l,RACK)&&l.getBlockState(RACK).is(Blocks.FLETCHING_TABLE)&&
                    AbbeyClaim.stamped(p.getPersistentData(),owner)&&owner.equals(AbbeyClaim.get(l).owner()),
                    "picked up away from the rack");
            claimed=true;
        }
        boolean used=arrows==11;
        kit(bag.getItem(0),bag.getItem(1),used);
        check(bag.countItem(Items.BOW)==1&&arrows==(used?11:12),"duplicate bundle");
        if(p.isUsingItem()&&p.getUseItem().is(Items.BOW))drawn++;
        if(used&&!shot){
            check(step==Step.SHOT&&drawn>=18&&!l.getEntitiesOfClass(AbstractArrow.class,
                    p.getBoundingBox().inflate(9),a->a.getOwner()==p).isEmpty(),"missing fired arrow");
            shot=true;
        }
    }
    private void next(Step value){step=value;age=0;clicked=-1;reply=null;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> capture,String name,boolean ready){
        if(!writing&&!ready)return false;
        writing=!capture.test(mc,(stalk!=null?AtlasSmokeStalk.PREFIX:range==null?PREFIX:AtlasSmokeRange.PREFIX)+name);
        return !writing;
    }
    private void approach(Minecraft mc,BiPredicate<Minecraft,String> capture){
        var p=mc.player;
        var point=STOPS[stage];
        if(!writing&&(!walk.go(mc,point[0]+.5,point[1]+.5,.3)||!p.onGround())){
            if(p.horizontalCollision&&p.onGround())mc.options.keyJump.setDown(true);
            return;
        }
        if(stage==2){
            if(!photo(mc,capture,"window",walk.face(mc,11681.5,86.5,8307.5)))return;
            log("ABBEY_SPUR marker=ruin feet="+p.position());
        }else if(stage==5){
            if(!photo(mc,capture,"wind",walk.face(mc,WINDOW.getX()+.5,78,WINDOW.getZ()+.5)&&seen))return;
            log("ABBEY_SIGHT vane=1 hint=true feet="+p.position());
        }else if(stage==8){
            if(!photo(mc,capture,"ridge",walk.face(mc,RACK.getX()+.5,102,RACK.getZ()+.5)))return;
            log("ABBEY_SIGHT vane=2 feet="+p.position());
        }
        age=0;
        if(++stage==STOPS.length)next(Step.EARLY);
    }
    private void click(Minecraft mc,BiPredicate<Minecraft,String> capture){
        var p=mc.player;
        boolean low=step==Step.EARLY||step==Step.TAKE||step==Step.REPEAT;
        mc.options.keyShift.setDown(low);
        boolean ready=walk.face(mc,RACK.getX()+.5,RACK.getY()+.5,RACK.getZ()+.5);
        if(clicked<0){
            if(age<10||!ready||shift!=low||p.isShiftKeyDown()!=low||!p.getMainHandItem().isEmpty()||
                    !(mc.hitResult instanceof BlockHitResult h)||!RACK.equals(h.getBlockPos()))return;
            clicked=now;clicks++;
            mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,h);
            return;
        }
        if(reply==null||now-clicked<8)return;
        var expected=switch(step){
            case EARLY->"take";case INSPECT->"inspect";case TAKE->"found";default->"claimed";};
        check(expected.equals(reply)&&claimed==(clicks>=3),"unexpected rack response "+reply);
        String frame=switch(step){case INSPECT->"inspect";case TAKE->"bow";default->"again";};
        if(step!=Step.EARLY&&!photo(mc,capture,frame,ready))return;
        log("ABBEY_RACK n="+clicks+" shift="+low+" reply="+reply+" claimed="+claimed);
        next(switch(step){case EARLY->Step.INSPECT;case INSPECT->Step.TAKE;case TAKE->Step.STOW;default->Step.DRAW;});
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(step==Step.STOW&&stalk!=null)return stalk.drive(mc,capture);
        if(step==Step.STOW&&range!=null)return range.drive(mc,capture);
        if(step==Step.SAVE){if(reload.rejoin(mc))next(Step.REPEAT);return false;}
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(false);
        walk.stop(mc);
        if(++age%160==0)log("ABBEY_WAIT step="+step+" node="+stage+" feet="+p.position()+" reply="+reply);
        check(age<950,"lost trail "+step+" at "+p.position()+" stop "+stage);
        switch(step){
            case WALK->approach(mc,capture);
            case EARLY,INSPECT,TAKE,REPEAT->click(mc,capture);
            case STOW->{
                if(p.getInventory().selected!=2){
                    if(age%8==1)KeyMapping.click(mc.options.keyHotbarSlots[2].getKey());
                }else if(!p.isShiftKeyDown()&&!shift){
                    reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.ABBEY);
                    next(Step.SAVE);
                }
            }
            case DRAW->{
                if(p.getInventory().selected!=0){
                    if(age%8==1)KeyMapping.click(mc.options.keyHotbarSlots[0].getKey());
                    break;
                }
                if(!walk.face(mc,RACK.getX()-2.5,RACK.getY()+2.3,RACK.getZ()+.5))break;
                mc.options.keyUse.setDown(true);
                if(photo(mc,capture,"draw",p.isUsingItem()&&p.getTicksUsingItem()>=22)){
                    mc.options.keyUse.setDown(false);next(Step.SHOT);
                }
            }
            case SHOT->{
                mc.options.keyUse.setDown(false);
                return photo(mc,capture,"shot",shot&&age>12);
            }
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        if(stalk!=null){
            check(claimed&&seen&&clicks==3&&walked>315&&walked<400,"incomplete hunting walk "+walked);
            stalk.verify(p);active=null;return;
        }
        if(range!=null){
            check(claimed&&seen&&clicks==3&&walked>315&&walked<400,"incomplete walk "+walked);
            range.verify(p);active=null;return;
        }
        check(shot&&claimed&&seen&&clicks==4&&walked>315&&walked<400&&reload.done()&&
                owner.equals(AbbeyClaim.get(p.serverLevel()).owner())&&p.onGround(),"incomplete abbey trip "+walked);
        kit(p.getInventory().getItem(0),p.getInventory().getItem(1),true);
        log("REGIONAL_ABBEY_OK owner="+owner+" bow=1 arrows=11 left=63 silver=6 reload=true neutral=true walked="+walked);
        active=null;
    }
}
