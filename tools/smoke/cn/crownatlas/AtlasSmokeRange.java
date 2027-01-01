package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.BowLesson.*;

/** Continuation of the unassisted abbey walk. No inventory, progress,
 * projectile, movement or clock writes. Aim manually above the rear beam. */
final class AtlasSmokeRange {
    static final String PREFIX="regional_abbey_range_";
    private static final String TEXT="journey.crownatlas.range.";
    private static final int[] MARK={11587,11592,11600,11608};
    private static final double[] ELEVATION={100.14,100.33,100.94,103.20};
    private static final String[] FRAMES={"short","near","middle","far"};
    private static final String[] ANSWER={"short","hit","hit","learned"};
    private enum Step{WALK,DRAW,WAIT,SAVE,POST,BEAM}
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private AtlasSmokeFreeMarchSave reload;
    private volatile Step step=Step.WALK;
    private volatile int fired,hits;
    private volatile AbbeyRange.Reading reading;
    private int index,age,drawn,views;
    private boolean invite,writing;
    private String reply;
    private Vec3 feet;

    AtlasSmokeRange(UUID owner,Path save,String scratch,long seed){
        this.owner=owner;this.save=save;this.scratch=scratch;this.seed=seed;
    }
    List<String> frames(){
        return List.of("window","wind","ridge","inspect","bow","short","near","middle","far","column","beam")
                .stream().map(n->PREFIX+n).toList();
    }
    void message(String key){
        if(!key.startsWith(TEXT))return;
        var value=key.substring(TEXT.length());
        // System also carries transient action-bar hints for the next shot.
        switch(value){
            case "invite"->invite=true;
            case "short","wrong","hit","learned","locked"->reply=value;
        }
    }
    private static void kit(ItemStack bow,ItemStack arrows){
        check(bow.is(Items.BOW)&&bow.getCount()==1&&bow.hasCustomHoverName()&&
                bow.getHoverName().getContents() instanceof TranslatableContents t&&t.getKey().equals("journey.crownatlas.abbey.bow")&&
                arrows.is(Items.ARROW)&&arrows.getCount()>=1&&arrows.getCount()<=8&&
                bow.getMaxDamage()-bow.getDamageValue()==52+arrows.getCount(),"range ammunition changed");
    }
    static CompoundTag equipped(ServerPlayer p){
        var owner=p.getUUID();
        var b=VoyageBook.get(p.serverLevel());
        var found=AbbeyClaim.get(p.serverLevel());
        var bag=p.getInventory();
        check(owner.equals(found.owner())&&progress(p.getPersistentData(),owner)==LEARNED&&
                !b.locked()&&b.coins(owner)==6&&bag.selected==0&&bag.countItem(Items.BOW)==1&&
                bag.countItem(Items.ARROW)==bag.getItem(1).getCount(),"lost claim or skill");
        kit(bag.getItem(0),bag.getItem(1));
        return found.save(new CompoundTag());
    }
    static int disk(CompoundTag p,UUID owner,CompoundTag row){
        var bag=p.getList("Inventory",Tag.TAG_COMPOUND);
        check(owner.equals(AbbeyClaim.read(row).owner())&&progress(p.getCompound("ForgeData"),owner)==LEARNED&&
                bag.size()==2&&bag.getCompound(0).getByte("Slot")==0&&bag.getCompound(1).getByte("Slot")==1&&
                p.getInt("SelectedItemSlot")==0,"wrong range disk receipt");
        var arrows=ItemStack.of(bag.getCompound(1));
        kit(ItemStack.of(bag.getCompound(0)),arrows);
        return arrows.getCount();
    }
    void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var b=VoyageBook.get(l);var bag=p.getInventory();
        int left=bag.countItem(Items.ARROW),n=12-left;
        var bow=bag.getItem(0);
        var here=p.position();
        check(p.isAlive()&&owner.equals(p.getUUID())&&!p.isPassenger()&&!p.isInWall()&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&
                l.getDayTime()==l.getGameTime()&&b.coins(owner)==6&&SandFront.get(l).allegiance(owner)==0&&
                bag.selected==0&&bow.is(Items.BOW)&&bag.countItem(Items.BOW)==1&&left>0&&
                bow.getMaxDamage()-bow.getDamageValue()==64-n&&lane(here)&&
                (feet==null||here.subtract(feet).horizontalDistance()<1.6&&Math.abs(here.y-feet.y)<1.6),
                "unexpected range travel or gear "+here+" ammo="+left);
        feet=here;
        if(p.isUsingItem()&&p.getUseItem().is(Items.BOW))drawn++;
        if(fired!=n){
            check(fired+1==n&&drawn>=18&&step==Step.WAIT&&!l.getEntitiesOfClass(AbstractArrow.class,
                    p.getBoundingBox().inflate(4),a->a.getOwner()==p&&a.tickCount<=1).isEmpty(),"not a fresh arrow");
            drawn=0;fired=n;
        }
        hits=progress(p.getPersistentData(),owner);
        reading=p.isShiftKeyDown()&&hits==LEARNED?AbbeyRange.read(p):null;
    }
    private static boolean overlay(Minecraft mc,AbbeyRange.Reading value){
        try{
            var msg=Gui.class.getDeclaredField("overlayMessageString");
            var time=Gui.class.getDeclaredField("overlayMessageTime");
            if(!msg.trySetAccessible()||!time.trySetAccessible()||time.getInt(mc.gui)<=0||
                    !(msg.get(mc.gui) instanceof Component c))return false;
            return c.getString().equals(Component.translatable(TEXT+"measure",value.metres(),
                    (value.rise()>0?"+":"")+value.rise()).getString());
        }catch(ReflectiveOperationException ex){throw new IllegalStateException("range HUD",ex);}
    }
    private void next(Step value){age=0;step=value;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> capture,String name,boolean ready){
        if(!writing&&!ready)return false;
        writing=!capture.test(mc,PREFIX+name);
        return !writing;
    }
    private boolean measure(Minecraft mc,BiPredicate<Minecraft,String> capture){
        boolean front=step==Step.POST;
        var t=front?NEAR:FAR;
        var face=FAR.face();
        mc.options.keyShift.setDown(true);
        // Both rays end on the same rear wall. The first aims through
        // the southern post at x=11583, the second through the doorway.
        boolean aimed=walk.face(mc,face.x,front?100.12:face.y,front?8313.75:face.z);
        var value=reading;
        boolean seen=aimed&&age>15&&value!=null&&value.block()!=null&&t.matches(value.block())&&
                Math.abs(value.metres()-(front?26:31))<=1&&value.rise()==(front?2:3)&&overlay(mc,value);
        if(!photo(mc,capture,front?"column":"beam",seen))return false;
        check(seen,"lost surface "+value);
        log("RANGE_VIEW surface="+(front?"column":"beam")+" metres="+value.metres()+" rise="+value.rise()+" hud=true");
        views++;
        if(front){next(Step.BEAM);return false;}
        mc.options.keyShift.setDown(false);
        return true;
    }
    boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(step==Step.SAVE){if(reload.rejoin(mc))next(Step.POST);return false;}
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        if(++age%120==0)log("RANGE_WAIT step="+step+" index="+index+" feet="+p.position()+
                " hits="+hits+" fired="+fired+" reply="+reply+" view="+reading);
        check(age<480,"stuck at range "+step);
        if(step==Step.POST||step==Step.BEAM)return measure(mc,capture);
        mc.options.keyShift.setDown(false);
        mc.options.keyJump.setDown(false);
        var t=nextTarget(index);
        switch(step){
            case WALK->{
                if(walk.go(mc,MARK[index]+.5,8310.5,.27)&&p.onGround()&&!p.isShiftKeyDown()&&invite)next(Step.DRAW);
            }
            case DRAW->{
                if(!walk.face(mc,t.face().x,ELEVATION[index],t.face().z)||age<14||!p.onGround())break;
                mc.options.keyUse.setDown(true);
                if(p.isUsingItem()&&p.getTicksUsingItem()>=22&&
                        (retry||photo(mc,capture,FRAMES[index],true))){
                    next(Step.WAIT);mc.options.keyUse.setDown(false);
                }
            }
            case WAIT->{
                mc.options.keyUse.setDown(false);
                if(reply==null&&age>48&&fired==attempts+1&&fired<9){
                    log("RANGE_MISS target="+FRAMES[index]+" shot="+fired);
                    attempts++;retry=true;next(Step.DRAW);break;
                }
                if(reply==null||age<16||fired!=attempts+1)break;
                check(reply.equals(ANSWER[index])&&hits==index,"unexpected practice result "+reply+" hits="+hits);
                log("RANGE_SHOT target="+FRAMES[index]+" shot="+fired+" metres="+t.shown(p.position())+
                        " reply="+reply+" hits="+hits+" arrows="+(12-fired));
                attempts++;retry=false;reply=null;
                if(++index<MARK.length)next(Step.WALK);
                else{
                    reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.RANGE);
                    next(Step.SAVE);
                }
            }
            default->throw new IllegalStateException("bad range stage");
        }
        return false;
    }
    private boolean retry;
    private int attempts;
    private static Target nextTarget(int index){return index<2?NEAR:index==2?MIDDLE:FAR;}
    void verify(ServerPlayer p){
        equipped(p);
        check(invite&&index==4&&hits==LEARNED&&views==2&&fired==attempts&&reload.done()&&
                p.onGround()&&p.getInventory().countItem(Items.ARROW)==12-fired,"unverified practice");
        log("REGIONAL_RANGE_OK owner="+owner+" shots="+fired+" hits=3 arrows="+(12-fired)+
                " left="+(64-fired)+" silver=6 reload=true neutral=true views=2");
    }
}
