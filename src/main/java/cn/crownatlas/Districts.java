package cn.crownatlas;

import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.world.level.biome.*;
import java.util.List;
import java.util.stream.Stream;

final class Districts extends BiomeSource {
    static final Codec<Districts> CODEC = Biome.CODEC.listOf().fieldOf("regions")
            .xmap(Districts::new, d -> d.regions).codec();
    private final List<Holder<Biome>> regions;
    Districts(List<Holder<Biome>> source) {
        if (source.size()!=11) throw new IllegalArgumentException("Crown Atlas requires 11 regional biomes");
        regions=List.copyOf(source);
    }
    protected Codec<? extends BiomeSource> codec() { return CODEC; }
    protected Stream<Holder<Biome>> collectPossibleBiomes(){ return regions.stream(); }
    public Holder<Biome> getNoiseBiome(int x,int y,int z, Climate.Sampler sampler) {
        return regions.get(Relief.district(x<<2,z<<2,y<<2));
    }
}
