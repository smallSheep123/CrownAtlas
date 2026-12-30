package cn.crownatlas;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;

/** Two zero-hardness blocks on an otherwise untouched road. The client
 * sends real clicks. Only the integrated server can change the charter. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeCharter implements AtlasSmokeRegional {
    private static volatile AtlasSmokeCharter current;
    private final ServerLevel level;
    private final UUID host;
    private final BlockPos floor,lower,upper;
    private final BlockState pavement;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private int guests;
    private volatile int saved,laid,broken,refusedBreak,refusedPlace,blocks,held;
    private volatile boolean enabled;
    private int phase,age;

    private static boolean scratch(ServerPlayer p){
        var l=p.serverLevel();
        var server=l.getServer();
        var world=server.getWorldData().getLevelName();
        return Boolean.getBoolean("atlas.smoke")&&server.isSameThread()&&server.getPlayerCount()==1&&
                server.isSingleplayer()&&!server.isPublished()&&server.overworld()==l&&
                world.matches("AtlasQA-[a-f0-9-]{36}")&&
                server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().endsWith(world);
    }
    private static BlockPos pavement(ServerPlayer p){
        var level=p.serverLevel();
        for(int z:new int[]{-2,2,-3,3})for(int x:new int[]{0,1,-1}){
            var base=p.blockPosition().offset(x,-1,z);
            var high=base.above(2);
            if(!level.getBlockState(base).isFaceSturdy(level,base,Direction.UP)||
                    !level.isEmptyBlock(base.above())||!level.isEmptyBlock(high))continue;
            if(LandCharterSites.at(base.getX(),base.getY(),base.getZ())==LandCharterSites.Site.ROAD&&
                    LandCharter.protectedAt(base.above())&&LandCharter.protectedAt(high))return base;
        }
        throw new IllegalStateException("no protected full road at spawn");
    }
    AtlasSmokeCharter(ServerPlayer p){
        level=p.serverLevel();host=p.getUUID();
        check(scratch(p)&&level.getServer().isSingleplayerOwner(p.getGameProfile())&&
                !p.hasPermissions(2)&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.getInventory().isEmpty()&&!LandCharter.enabled(level),"expected fresh non-op survival");
        floor=pavement(p);lower=floor.above();upper=lower.above();
        pavement=level.getBlockState(floor);
        check(drops().isEmpty(),"pre-existing loose fixture");
        guest(false);
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.SLIME_BLOCK,2));
        p.inventoryMenu.broadcastChanges();
        current=this;
        log("CHARTER_START defaultOff=true op=false floor="+floor+" road="+pavement);
    }
    @Override public List<String> frames(){
        return List.of("regional_charter_off","regional_charter_break","regional_charter_place","regional_charter_clear");
    }
    // A forged lower permission on the real owner would still be the
    // single-player owner. Use Forge's separate, unlisted guest identity.
    private void guest(boolean on){
        var server=level.getServer();
        var guest=new FakePlayer(level,new GameProfile(new UUID(201,37),"QAVisitor"));
        var source=guest.createCommandSourceStack().withSuppressedOutput();
        check(!source.hasPermission(2)&&!server.isSingleplayerOwner(guest.getGameProfile()),"privileged guest");
        var dispatcher=server.getCommands().getDispatcher();
        try{
            check(dispatcher.execute("landcharter",source)==(on?1:0),"guest query");
        }catch(CommandSyntaxException ex){throw new IllegalStateException("missing charter command",ex);}
        try{
            dispatcher.execute("landcharter "+(on?"off":"on"),source);
            throw new IllegalStateException("unprivileged toggle accepted");
        }catch(CommandSyntaxException denied){
            check(LandCharter.enabled(level)==on,"guest changed charter");
            guests++;
        }
    }
    private void disk(boolean on){
        // Read an independent storage instance, never the already loaded Setting.
        level.getDataStorage().save();
        var server=level.getServer();
        var dir=server.getWorldPath(LevelResource.ROOT).resolve("data");
        var disk=new DimensionDataStorage(dir.toFile(),server.getFixerUpper());
        var copy=disk.get(LandCharter.Setting::new,"crownatlas_land_charter");
        check(copy!=null&&copy.enabled()==on&&!copy.isDirty(),"lost charter switch on disk");
        saved++;
        log("CHARTER_SAVED enabled="+on+" disk="+copy.enabled());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST,receiveCanceled=true)
    public static void place(BlockEvent.EntityPlaceEvent event){
        var a=current;
        if(a==null||event.getLevel()!=a.level||!(event.getEntity() instanceof ServerPlayer p)||
                !a.host.equals(p.getUUID()))return;
        if(event.isCanceled())a.refusedPlace++;else a.laid++;
        log("CHARTER_PLACE at="+event.getPos()+" canceled="+event.isCanceled());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST,receiveCanceled=true)
    public static void mine(BlockEvent.BreakEvent event){
        var a=current;
        if(a==null||event.getLevel()!=a.level||!a.host.equals(event.getPlayer().getUUID()))return;
        if(event.isCanceled())a.refusedBreak++;else a.broken++;
        log("CHARTER_BREAK at="+event.getPos()+" canceled="+event.isCanceled());
    }
    @Override public void sample(ServerPlayer p){
        check(host.equals(p.getUUID())&&p.isAlive()&&!p.hasPermissions(2)&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&level.getBlockState(floor)==pavement,
                "player mode or permanent road changed");
        boolean on=LandCharter.enabled(level);
        if(on!=enabled){
            check(scratch(p)&&saved==(on?0:1),"unexpected toggle");
            if(on)guest(true);
            disk(on);
            enabled=on;
        }
        held=p.getInventory().countItem(Items.SLIME_BLOCK);
        blocks=(level.getBlockState(lower).is(Blocks.SLIME_BLOCK)?1:0)+
                (level.getBlockState(upper).is(Blocks.SLIME_BLOCK)?2:0);
    }
    private boolean seen(Minecraft mc,int mask,int remaining){
        return held==remaining&&blocks==mask&&mc.player.getInventory().countItem(Items.SLIME_BLOCK)==remaining&&
                mc.level.getBlockState(lower).is((mask&1)==0?Blocks.AIR:Blocks.SLIME_BLOCK)&&
                mc.level.getBlockState(upper).is((mask&2)==0?Blocks.AIR:Blocks.SLIME_BLOCK);
    }
    private boolean click(Minecraft mc,BlockPos block,boolean place){
        double y=place?1:.5;
        if(!walk.face(mc,block.getX()+.5,block.getY()+y,block.getZ()+.5)||
                !(mc.hitResult instanceof BlockHitResult hit)||hit.getType()!=HitResult.Type.BLOCK||
                !hit.getBlockPos().equals(block))return false;
        if(place){
            if(hit.getDirection()!=Direction.UP)return false;
            check(mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit).consumesAction(),"placement ignored");
        }else{
            check(mc.level.getBlockState(block).is(Blocks.SLIME_BLOCK)&&
                    mc.gameMode.startDestroyBlock(block,hit.getDirection()),"break ignored");
        }
        return true;
    }
    private void next(){age=0;phase++;}
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        if(++age>340)throw new IllegalStateException("charter phase="+phase+" aim="+mc.hitResult+
                " held="+held+" blocks="+blocks+" enabled="+enabled+" denied="+refusedBreak+"/"+refusedPlace+
                " success="+broken+"/"+laid+" clientHeld="+mc.player.getInventory().countItem(Items.SLIME_BLOCK));
        switch(phase){
            case 0->{if(age>8&&seen(mc,0,2)&&click(mc,floor,true))next();}
            case 1->{
                if(age>10&&laid==1&&seen(mc,1,1)&&photo.test(mc,frames().get(0))){
                    mc.player.connection.sendCommand("landcharter on");next();
                }
            }
            case 2->{if(enabled&&saved==1&&click(mc,lower,false))next();}
            case 3->{if(age>10&&refusedBreak==1&&seen(mc,1,1)&&photo.test(mc,frames().get(1)))next();}
            case 4->{if(click(mc,lower,true))next();}
            case 5->{
                if(age>10&&refusedPlace==1&&seen(mc,1,1)&&photo.test(mc,frames().get(2))){
                    mc.player.connection.sendCommand("landcharter off");next();
                }
            }
            case 6->{if(!enabled&&saved==2&&click(mc,lower,true))next();}
            case 7->{if(age>10&&laid==2&&seen(mc,3,0)&&click(mc,upper,false))next();}
            case 8->{if(age>10&&broken==1&&blocks==1&&click(mc,lower,false))next();}
            case 9->{
                if(age>12&&broken==2&&blocks==0&&mc.level.isEmptyBlock(lower)&&mc.level.isEmptyBlock(upper)&&
                        photo.test(mc,frames().get(3)))return true;
            }
        }
        return false;
    }
    private List<ItemEntity> drops(){
        return level.getEntitiesOfClass(ItemEntity.class,new AABB(lower).inflate(6),
                e->e.isAlive()&&e.getItem().is(Items.SLIME_BLOCK));
    }
    @Override public void verify(ServerPlayer p){
        current=null;
        check(scratch(p)&&phase==9&&guests==2&&saved==2&&refusedBreak==1&&refusedPlace==1&&
                laid==2&&broken==2&&!LandCharter.enabled(level)&&level.getBlockState(floor)==pavement&&
                level.isEmptyBlock(lower)&&level.isEmptyBlock(upper),"incomplete charter proof");
        var loose=drops();
        var bag=p.getInventory();
        check(bag.countItem(Items.SLIME_BLOCK)+loose.stream().mapToInt(e->e.getItem().getCount()).sum()==2,
                "fixture loss or duplication");
        for(var e:loose)e.discard();
        for(int i=0;i<bag.getContainerSize();i++)if(bag.getItem(i).is(Items.SLIME_BLOCK))bag.setItem(i,ItemStack.EMPTY);
        bag.setChanged();p.inventoryMenu.broadcastChanges();
        check(bag.isEmpty()&&drops().isEmpty(),"remaining fixture");
        log("REGIONAL_CHARTER_OK defaultOff=true toggles=2 guestDenied=2 saved=2 denied=2 restored=true floor="+floor);
    }
}
