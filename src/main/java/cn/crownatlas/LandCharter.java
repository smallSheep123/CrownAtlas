package cn.crownatlas;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.FillBucketEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;

/** Opt-in public works protection for one Crown Atlas level. No global game rules. */
final class LandCharter {
    private LandCharter(){}
    private static final String KEY="crownatlas_land_charter",TEXT="journey.crownatlas.charter.";

    static void register(){
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(LandCharter::commands);
        bus.addListener(LandCharter::breaking);
        bus.addListener(LandCharter::placing);
        bus.addListener(LandCharter::bucket);
        bus.addListener(LandCharter::blast);
    }

    static final class Setting extends SavedData {
        private boolean enabled;
        Setting(){}
        Setting(CompoundTag data){enabled=data.contains("enabled",Tag.TAG_BYTE)&&data.getByte("enabled")==1;}
        boolean enabled(){return enabled;}
        void set(boolean value){
            if(enabled!=value){enabled=value;setDirty();}
        }
        @Override public CompoundTag save(CompoundTag tag){
            tag.putBoolean("enabled",enabled);
            return tag;
        }
    }
    private static boolean atlas(ServerLevel level){
        return level.getChunkSource().getGenerator() instanceof MapGenerator;
    }
    static boolean enabled(ServerLevel level){
        if(!atlas(level))return false;
        var data=level.getDataStorage().get(Setting::new,KEY);
        return data!=null&&data.enabled();
    }
    private static boolean canChange(CommandSourceStack src){
        return src.hasPermission(2)||src.getEntity() instanceof ServerPlayer p&&
                src.getServer().isSingleplayerOwner(p.getGameProfile());
    }
    private static void commands(RegisterCommandsEvent event){
        var root=Commands.literal("landcharter").requires(src->atlas(src.getLevel()))
                .executes(ctx->report(ctx.getSource()));
        for(boolean value:new boolean[]{true,false}){
            root.then(Commands.literal(value?"on":"off").requires(LandCharter::canChange)
                    .executes(ctx->change(ctx.getSource(),value)));
        }
        event.getDispatcher().register(root);
    }
    private static int change(CommandSourceStack src,boolean value){
        var level=src.getLevel();
        if(!atlas(level)||!canChange(src))return 0;
        if(enabled(level)!=value)level.getDataStorage().computeIfAbsent(Setting::new,Setting::new,KEY).set(value);
        return report(src);
    }
    private static int report(CommandSourceStack src){
        boolean on=enabled(src.getLevel());
        src.sendSuccess(()->Component.translatable(TEXT+(on?"on":"off")),false);
        return on?1:0;
    }

    static boolean governed(GameType mode,boolean operator){
        return mode==GameType.SURVIVAL&&!operator;
    }
    private static ServerPlayer subject(Entity actor,LevelAccessor level){
        if(!(actor instanceof ServerPlayer p)||p.serverLevel()!=level||
                !governed(p.gameMode.getGameModeForPlayer(),p.hasPermissions(2)))return null;
        return enabled(p.serverLevel())?p:null;
    }
    static boolean protectedAt(BlockPos pos){
        return SandColors.flagBlocks(pos)||LandCharterSites.at(pos.getX(),pos.getY(),pos.getZ())!=LandCharterSites.Site.OPEN;
    }
    private static boolean protectedAt(ServerPlayer player,BlockPos pos){
        return protectedAt(player.serverLevel(),pos,java.util.List.of());
    }
    private static boolean protectedAt(ServerLevel level,BlockPos pos,
                                       java.util.List<net.minecraftforge.common.util.BlockSnapshot> before){
        return protectedAt(pos)||FerryCharter.protects(level,pos,before)||CreekLanding.protects(level,pos,before)||
                GoldStable.protects(level,pos,before)||
                SpindleLanding.protects(level,pos,before)||
                DeltaLanding.protects(level,pos,before)||LakeSpanLanding.protects(level,pos,before)||
                BayKit.protects(level,pos,before)||
                EastQuay.protects(level,pos,before)||ShoalTrail.protects(level,pos,before)||
                BirchCache.protects(level,pos)||RidgeBeacon.protects(level,pos)||Belfry.protects(level,pos);
    }
    private static void deny(ServerPlayer player,net.minecraftforge.eventbus.api.Event event){
        event.setCanceled(true);
        // Forge has already restored the pre-use stack for the placement event.
        // Undo a client's predicted consumption without giving or removing items.
        if(!(event instanceof BlockEvent.BreakEvent))player.inventoryMenu.sendAllDataToRemote();
        player.displayClientMessage(Component.translatable(TEXT+"protected"),true);
    }

    private static void breaking(BlockEvent.BreakEvent event){
        var p=subject(event.getPlayer(),event.getLevel());
        if(p!=null&&protectedAt(p,event.getPos()))deny(p,event);
    }
    private static void placing(BlockEvent.EntityPlaceEvent event){
        var p=subject(event.getEntity(),event.getLevel());
        if(p==null)return;
        // Forge rolls back the entire placement on cancellation. Inspect actual writes,
        // not the adjacent face guessed from a click (in-place slabs, beds, doors).
        var changes=event instanceof BlockEvent.EntityMultiPlaceEvent multi?
                multi.getReplacedBlockSnapshots():java.util.List.of(event.getBlockSnapshot());
        for(var change:changes){
            var pos=change.getPos();
            if(protectedAt(p.serverLevel(),pos,changes)){deny(p,event);return;}
        }
    }
    static BlockPos bucketTarget(BlockHitResult hit,boolean pickup,boolean acceptsLiquid){
        return pickup||acceptsLiquid?hit.getBlockPos():hit.getBlockPos().relative(hit.getDirection());
    }
    private static void bucket(FillBucketEvent event){
        var p=subject(event.getEntity(),event.getLevel());
        if(p==null||!(event.getTarget() instanceof BlockHitResult hit)||hit.getType()!=HitResult.Type.BLOCK||
                !(event.getEmptyBucket().getItem() instanceof BucketItem item))return;
        var level=p.serverLevel();
        var at=hit.getBlockPos();
        if(!level.getChunkSource().hasChunk(at.getX()>>4,at.getZ()>>4))return;
        var state=level.getBlockState(at);
        var fluid=item.getFluid();
        boolean accepts=fluid!=Fluids.EMPTY&&state.getBlock() instanceof LiquidBlockContainer container&&
                container.canPlaceLiquid(level,at,state,fluid);
        var target=bucketTarget(hit,fluid==Fluids.EMPTY,accepts);
        if(!protectedAt(p,target))return;
        deny(p,event);
        if(level.getChunkSource().hasChunk(target.getX()>>4,target.getZ()>>4))
            p.connection.send(new ClientboundBlockUpdatePacket(level,target));
    }
    private static void blast(ExplosionEvent.Detonate event){
        // Only attributed player blasts. Keep entity damage and every unprotected block.
        var p=subject(event.getExplosion().getIndirectSourceEntity(),event.getLevel());
        if(p!=null)event.getAffectedBlocks().removeIf(pos->protectedAt(p,pos));
    }
}
