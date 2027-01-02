package cn.crownatlas;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.Util;
import net.minecraft.core.*;
import net.minecraft.util.random.WeightedRandomList;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.*;
import net.minecraft.world.level.biome.*;
import net.minecraft.world.level.chunk.*;
import net.minecraft.world.level.levelgen.*;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.stream.Stream;
import static net.minecraft.world.level.block.Blocks.*;

public final class MapGenerator extends ChunkGenerator {
    static final Codec<MapGenerator> CODEC=RecordCodecBuilder.create(instance->instance.group(
            BiomeSource.CODEC.fieldOf("biome_source").forGetter(MapGenerator::getBiomeSource),
            Codec.BOOL.optionalFieldOf("quay_start",false).forGetter(g->g.start==FirstStop.SALT),
            Codec.BOOL.optionalFieldOf("redridge_start",false).forGetter(g->g.start==FirstStop.REDRIDGE),
            FirstStop.CODEC.optionalFieldOf("first_stop",FirstStop.MAIN).forGetter(g->
                    g.start==FirstStop.SALT||g.start==FirstStop.REDRIDGE?FirstStop.MAIN:g.start)
    ).apply(instance,MapGenerator::new));
    final FirstStop start;
    public MapGenerator(BiomeSource source){this(source,false,false,FirstStop.MAIN);}
    private MapGenerator(BiomeSource source,boolean quayStart,boolean redridgeStart,FirstStop choice){
        super(source,h->BiomeGenerationSettings.EMPTY);
        // Keep the two original booleans readable and round-trip old saves.
        start=quayStart?FirstStop.SALT:redridgeStart?FirstStop.REDRIDGE:choice;
    }
    @Override protected Codec<? extends ChunkGenerator> codec(){return CODEC;}
    @Override public ChunkGeneratorStructureState createState(HolderLookup<StructureSet> structures,RandomState state,long seed){
        return ChunkGeneratorStructureState.createForFlat(state,seed,biomeSource,Stream.empty());
    }
    @Override public int getSeaLevel(){return Relief.SEA;}
    @Override public int getMinY(){return -64;}
    @Override public int getGenDepth(){return 576;}
    @Override public void applyCarvers(WorldGenRegion r,long s,RandomState a,BiomeManager m,StructureManager structures,ChunkAccess c,GenerationStep.Carving v){}
    @Override public void buildSurface(WorldGenRegion r,StructureManager m,RandomState a,ChunkAccess c){}
    @Override public void applyBiomeDecoration(WorldGenLevel l,ChunkAccess c,StructureManager m){}
    @Override public void spawnOriginalMobs(WorldGenRegion r){SandStalk.seed(r);BirchCache.seed(r);}
    private static final WeightedRandomList<MobSpawnSettings.SpawnerData> WATCHED=WeightedRandomList.create();
    @Override public WeightedRandomList<MobSpawnSettings.SpawnerData> getMobsAt(
            Holder<Biome> biome,StructureManager structures,MobCategory kind,BlockPos pos){
        // Stop the ambient roll *before* a monster appears at the night coach.
        // Wanderers, existing attackers and encounters still use normal combat.
        if(kind==MobCategory.MONSTER&&WatchGround.patrolled(pos.getX(),pos.getY(),pos.getZ()))return WATCHED;
        return super.getMobsAt(biome,structures,kind,pos);
    }
    @Override public int getBaseHeight(int x,int z,Heightmap.Types type,LevelHeightAccessor level,RandomState state) {
        var c=Atlas.at(x,z);
        int y=c.y()+((c.road()||c.spur())&&c.grade()>=.5?1:0);
        return 1+(type==Heightmap.Types.OCEAN_FLOOR||type==Heightmap.Types.OCEAN_FLOOR_WG?y:Math.max(y,Relief.SEA));
    }
    @Override public NoiseColumn getBaseColumn(int x,int z,LevelHeightAccessor level,RandomState state) {
        var c=Atlas.at(x,z);
        var column=new net.minecraft.world.level.block.state.BlockState[576];
        Arrays.fill(column,AIR.defaultBlockState());
        Arrays.fill(column,0,c.bed()+64,STONE.defaultBlockState());
        column[0]=BEDROCK.defaultBlockState();
        column[c.bed()+64]=Surface.skin(c,x,z).defaultBlockState();
        if(c.water())Arrays.fill(column,c.bed()+65,128,WATER.defaultBlockState());
        if(c.road())column[c.y()+64]=Surface.paving(c,x,z).defaultBlockState();
        else if(c.spur()){
            if(c.span())column[c.y()+64]=SPRUCE_PLANKS.defaultBlockState();
            if(c.grade()>=.5)column[c.y()+65]=(c.span()?SPRUCE_SLAB:MUD_BRICK_SLAB).defaultBlockState();
        }
        if(c.step())column[c.y()+65]=Surface.step(c).defaultBlockState();
        return new NoiseColumn(-64,column);
    }
    @Override public void addDebugScreenInfo(List<String> lines,RandomState a,BlockPos p){
        var c=Atlas.at(p.getX(),p.getZ());
        lines.add("Crown Atlas   "+c.y()+" m   "+(c.road()?new String[]{"Highway","Cart track","Pass","Towpath","Trail"}[c.route()]:""));
    }
    @Override public CompletableFuture<ChunkAccess> fillFromNoise(Executor executor,Blender b,RandomState a,StructureManager s,ChunkAccess chunk) {
        return CompletableFuture.supplyAsync(()->{
            Painter p=new Painter(chunk);
            Surface.fill(p);
            Woodland.paint(p);
            LakeShore.paint(p);
            RiverBanks.paint(p);
            Waymarks.paint(p);
            OldBridge.paint(p);
            ReedBridge.paint(p);
            var tile=Atlas.tile(p.x0,p.z0);
            for(var v:tile.places){
                RelicVerge.paint(p,v);
                SpurSigns.paint(p,v);
                if(v.kind()>=10&&v.kind()<14)Signature.paint(p,v.x(),v.z(),v.kind()-10,v.turn(),v.variant());
                else Landmarks.paint(p,v.x(),v.z(),v.kind(),v.turn(),v.variant());
            }
            for(var h:Inland.ports)if(p.intersects(h.x()-248,h.z()-248,h.x()+248,h.z()+248))
                Port.paint(p,h.x(),h.z(),h.dir(),h.id());
            for(var h:Tidewater.cities)if(p.intersects(h.x()-80,h.portZ()-248,h.x()+80,h.portZ()+248))
                Port.paint(p,h.x(),h.portZ(),h.dir(),h.style());
            for(var mark:tile.lights)ChannelMarks.paint(p,mark.x(),mark.z(),mark.kind(),mark.id());
            SeaMarks.paint(p);
            for(var t:tile.towns) {
                int x=t.x(),z=t.z();
                int housing=t.kind()==4?t.edge():95;
                if(!p.intersects(x-housing,z-housing,x+housing,z+housing))continue;
                if(t.kind()==4){
                    CityGardens.paint(p,t);
                    OuterWard.paint(p,t);
                    ForumSurface.paint(p,SettlementPlan.get(t.id()));
                    StreetFurniture.paint(p,SettlementPlan.get(t.id()));
                }
                Villages.paint(p,x,z,t.kind(),t.id());
                if(t.kind()==4){
                    var local=p.facing(CityPlan.of(t));
                    Civic.paint(p,t);
                    EstateGrounds.paint(local,CityPlan.of(t));
                    if(CityPlan.of(t).capital())RoyalApproach.paint(local,CityPlan.of(t));
                    else Palace.paint(local,CityPlan.of(t));
                    Fortifications.paint(p,x,z,t.id());
                }
            }
            PortShore.paint(p);
            SlopingStreet.shoulders(p);
            for(var t:tile.towns){
                if(t.kind()==4)SlopingStreet.banks(p,CityPlan.of(t));
                else if(p.intersects(t.x()-183,t.z()-183,t.x()+183,t.z()+183))SlopingStreet.pasture(p,t);
            }
            FenLanding.paint(p);
            CreekLanding.paint(p);
            ReedLane.paint(p);
            RidgeRefuge.paint(p);
            PackWayhouse.paint(p);
            GoldStable.paint(p);
            RedWorkshops.paint(p);
            LocalCraft.paint(p);
            WildReach.paint(p);
            ReedBeacon.paint(p);
            RidgeBeacon.paint(p);
            ReedVault.paint(p);
            FerryTrail.paint(p);
            IsleWatch.paint(p);
            SouthLanding.paint(p);
            SandColors.paint(p);
            SpindleLanding.paint(p);
            DeltaLanding.paint(p);
            AbbeyTrail.paint(p);
            Quarry.paint(p);
            SandStalk.paint(p);
            LakeSpanLanding.paint(p);
            EastQuay.paint(p);
            ShoalTrail.paint(p);
            Heightmap.primeHeightmaps(chunk,EnumSet.of(Heightmap.Types.OCEAN_FLOOR_WG,Heightmap.Types.WORLD_SURFACE_WG));
            return chunk;
        },Util.backgroundExecutor());
    }
}
