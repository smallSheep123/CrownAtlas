package cn.crownatlas;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.AnimationMetadataSection;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterTextureAtlasSpriteLoadersEvent;
import net.minecraftforge.client.textures.ForgeTextureMetadata;
import net.minecraftforge.client.textures.ITextureAtlasSpriteLoader;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Wayfarer metadata opts the original animated still-water sprite in.
 * Keep stitching, tickers, frame pixels, fluid colour and the flowing
 * sprite intact. No render event, world reference or global GL setting. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class StillWater implements ITextureAtlasSpriteLoader {
    private static final ResourceLocation WATER=ResourceLocation.tryParse("minecraft:block/water_still");
    private static final ResourceLocation BLOCKS=ResourceLocation.tryParse("minecraft:textures/atlas/blocks.png");

    @SubscribeEvent public static void register(RegisterTextureAtlasSpriteLoadersEvent event){
        event.register("still_water",new StillWater());
    }

    @Override public SpriteContents loadContents(ResourceLocation id,Resource source,FrameSize frame,
            NativeImage pixels,AnimationMetadataSection animation,ForgeTextureMetadata metadata){
        if(!WATER.equals(id))return null;
        // The overlay intentionally has no animation section. Until we know
        // which pack supplied the pixels, no frame shape may be assumed.
        var open=source.source().getResource(PackType.CLIENT_RESOURCES,
                ResourceLocation.tryParse("minecraft:textures/block/water_still.png.mcmeta"));
        try{
            ResourceMetadata meta=ResourceMetadata.EMPTY;
            if(open!=null)try(var in=open.get()){meta=ResourceMetadata.fromJsonStream(in);}
            animation=meta.getSection(AnimationMetadataSection.SERIALIZER).orElse(AnimationMetadataSection.EMPTY);
            frame=animation.calculateFrameSize(pixels.getWidth(),pixels.getHeight());
            if(!"vanilla".equals(source.sourcePackId())||frame.width()!=16||frame.height()!=16||
                    pixels.getWidth()!=16||pixels.getHeight()!=512){
                var forge=meta.getSection(ForgeTextureMetadata.SERIALIZER).orElse(ForgeTextureMetadata.EMPTY);
                var loader=forge.getLoader();
                if(loader!=null&&!(loader instanceof StillWater)){
                    var saved=meta;
                    var original=new Resource(source.source(),source::open,()->saved);
                    var result=loader.loadContents(id,original,frame,pixels,animation,forge);
                    if(result!=null)return result;
                }
                return new SpriteContents(id,frame,pixels,animation,ForgeTextureMetadata.EMPTY);
            }
        }catch(java.io.IOException unreadable){
            return null;
        }
        // Each frame stays independent. A tiled half-frame gutter at every
        // edge keeps even the smallest mip footprints on water at grazing angles.
        var padded=new NativeImage(32,1024,false);
        try{
            for(int i=0;i<32;i++)for(int y=0;y<32;y++)for(int x=0;x<32;x++)
                padded.setPixelRGBA(x,i*32+y,pixels.getPixelRGBA((x+8)&15,i*16+((y+8)&15)));
            return new SpriteContents(id,new FrameSize(32,32),padded,animation,metadata);
        }catch(RuntimeException|Error error){
            padded.close();
            throw error;
        }finally{
            pixels.close();
        }
    }

    @Override public TextureAtlasSprite makeSprite(ResourceLocation atlas,SpriteContents contents,
            int width,int height,int x,int y,int mip){
        if(!BLOCKS.equals(atlas)||!WATER.equals(contents.name()))return null;
        return new Surface(atlas,contents,width,height,x,y);
    }

    // The central 16x16 texels retain the exact native scale. Include direct
    // bounds and the inverse mappings as well as interpolated vertex calls.
    static final class Surface extends TextureAtlasSprite {
        Surface(ResourceLocation atlas,SpriteContents contents,int width,int height,int x,int y){
            super(atlas,contents,width,height,x,y);
        }
        @Override public float getU0(){return super.getU(4);}
        @Override public float getU1(){return super.getU(12);}
        @Override public float getV0(){return super.getV(4);}
        @Override public float getV1(){return super.getV(12);}
        @Override public float getU(double u){return super.getU(4+u*.5);}
        @Override public float getV(double v){return super.getV(4+v*.5);}
        @Override public float getUOffset(float u){return (super.getUOffset(u)-4)*2;}
        @Override public float getVOffset(float v){return (super.getVOffset(v)-4)*2;}
        float border(){return 32*(getU0()-super.getU0())/(super.getU1()-super.getU0());}
    }
}
