package cn.crownatlas;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.ModList;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;

@Mod("crownatlas")
public final class CrownAtlas {
    public CrownAtlas(FMLJavaModLoadingContext context) {
        var bus = context.getModEventBus();
        DeferredRegister<Codec<? extends ChunkGenerator>> generators =
                DeferredRegister.create(Registries.CHUNK_GENERATOR, "crownatlas");
        DeferredRegister<Codec<? extends BiomeSource>> biomes =
                DeferredRegister.create(Registries.BIOME_SOURCE, "crownatlas");
        generators.register("terrain", () -> MapGenerator.CODEC);
        biomes.register("districts", () -> Districts.CODEC);
        generators.register(bus);
        RoofTile.register(bus);
        SlopingStreet.register(bus);
        CliffFace.register(bus);
        ShopBoard.register(bus);
        DryingNet.register(bus);
        Travellers.register(bus);
        Voyages.register(bus);
        SurveyWalk.register();
        biomes.register(bus);
        bus.addListener(CrownAtlas::packs);
        MinecraftForge.EVENT_BUS.addListener(CrownAtlas::spawn);
        MinecraftForge.EVENT_BUS.addListener(CrownAtlas::redridgeFacing);
    }

    // Kept outside the mod's assets tree: existing profiles keep their art
    // until the player explicitly chooses the pack in the resource pack list.
    static final String WEAVE="crownatlas:wayfarer";
    private static void packs(AddPackFindersEvent event){
        if(event.getPackType()!=PackType.CLIENT_RESOURCES)return;
        event.addRepositorySource(receiver->{
            var root=ModList.get().getModFileById("crownatlas").getFile()
                    .findResource("resourcepacks","wayfarer");
            var pack=Pack.readMetaAndCreate(WEAVE,Component.literal("山河行记 · 石灰与亚麻"),false,
                    id->new PathPackResources(id,root,true),PackType.CLIENT_RESOURCES,
                    Pack.Position.TOP,PackSource.BUILT_IN);
            if(pack!=null)receiver.accept(pack);
        });
    }

    // Unroofed andesite on the southern approach, before the arch.
    private static final BlockPos REDRIDGE=new BlockPos(-71,152,-1336);

    // ServerPlayer.fudgeSpawnLocation uses a zero yaw in 1.20.1.
    // Preserve the chosen heading in the first login packet only. Position
    // remains entirely in vanilla's hands, including all future respawns.
    private static void redridgeFacing(net.minecraftforge.event.OnDatapackSyncEvent event){
        var p=event.getPlayer();
        if(p==null||!(p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator map)||
                !map.redridgeStart||!p.blockPosition().equals(REDRIDGE)||
                p.getPersistentData().getBoolean("crownatlas:redridge_seen"))return;
        var stats=p.getStats();
        if(stats.getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.PLAY_TIME))!=0||
                stats.getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.LEAVE_GAME))!=0)return;
        p.setYRot(180);p.setYHeadRot(180);p.setYBodyRot(180);
        p.getPersistentData().putBoolean("crownatlas:redridge_seen",true);
    }

    private static void spawn(LevelEvent.CreateSpawnPosition event) {
        if (event.getLevel() instanceof ServerLevel level
                && level.getChunkSource().getGenerator() instanceof MapGenerator generator) {
            if(generator.quayStart)level.setDefaultSpawnPos(SeaBerth.start(),-90);
            else if(generator.redridgeStart)level.setDefaultSpawnPos(REDRIDGE,180);
            else level.setDefaultSpawnPos(new BlockPos(0, Atlas.at(0,64).y()+1,64), 180);
            level.getGameRules().getRule(GameRules.RULE_SPAWN_RADIUS).set(0,level.getServer());
            event.setCanceled(true);
        }
    }
}
