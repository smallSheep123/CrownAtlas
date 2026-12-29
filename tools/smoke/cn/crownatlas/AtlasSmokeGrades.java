package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraftforge.client.model.data.ModelData;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Check the actual vertex data including winding, orientation and shared
 * centre height. This also detects a silently substituted missing model. */
final class AtlasSmokeGrades {
    static void inspect(Minecraft mc){
        var water=mc.getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS)
                .apply(net.minecraft.resources.ResourceLocation.tryParse("minecraft:block/water_still"));
        var waterFile=net.minecraft.resources.ResourceLocation.tryParse("minecraft:textures/block/water_still.png");
        var origin=mc.getResourceManager().getResource(waterFile).orElseThrow().sourcePackId();
        boolean margin=water instanceof StillWater.Surface;
        long frames=water.contents().getUniqueFrames().count();
        float border=water instanceof StillWater.Surface w?w.border():0;
        log("SEA_SAMPLING source="+origin+" padded="+margin+" border="+border+
                " mip="+mc.options.mipmapLevels().get()+" frames="+frames);
        if("vanilla".equals(origin)) {
            check(frames==32&&margin==Boolean.getBoolean("atlas.weave")&&
                    water.contents().width()==(margin?32:16)&&abs(border-(margin?8:0))<.002&&
                    water.getU0()==water.getU(0)&&water.getU1()==water.getU(16)&&
                    water.getV0()==water.getV(0)&&water.getV1()==water.getV(16),"still water animation or UV bounds");
        }
        int count=0,quads=0,tops=0,miss=0;
        var random=RandomSource.create(73);
        for(var b:BuiltInRegistries.BLOCK)if(b instanceof SlopingStreet){
            for(var state:b.getStateDefinition().getPossibleStates()){
                var model=mc.getBlockRenderer().getBlockModel(state);
                int edges=0,up=0;
                int code=SlopingStreet.code(state);
                for(int d=-1;d<6;d++)for(var q:model.getQuads(state,d<0?null:Direction.values()[d],random,ModelData.EMPTY,null)){
                    quads++;
                    if(q.getSprite().contents().name().getPath().contains("missingno"))miss++;
                    int[] data=q.getVertices();
                    boolean isTop=false;
                    double err=0;
                    for(int i=0;i<4;i++){
                        int start=i*(data.length/4);
                        double x=Float.intBitsToFloat(data[start]),y=Float.intBitsToFloat(data[start+1]),z=Float.intBitsToFloat(data[start+2]);
                        check(min(x,min(y,z))>=-.001&&max(x,max(y,z))<=1.001,"oversized pavement "+state);
                        if(abs(x-.5)<.001&&abs(z-.5)<.001)isTop=true;
                        err=max(err,abs(SlopingStreet.heightAt(code,x,z)-y));
                    }
                    if(isTop){
                        check(err<.001,"wrong street slope "+state+" "+err);
                        up++;tops++;
                    }else edges++;
                }
                check(edges>=3&&up==4,"incomplete pavement "+state+" edges="+edges+" top="+up);
                count++;
            }
        }
        log("PAVING states="+count+" triangles="+tops+" faces="+quads+" missing="+miss);
        check(count==34*SlopingStreet.COUNT&&miss==0,"paving model coverage");
        int boards=0;
        var motifs=new java.util.HashSet<String>();
        for(var b:BuiltInRegistries.BLOCK)if(b instanceof ShopBoard){
            for(var state:b.getStateDefinition().getPossibleStates()){
                var model=mc.getBlockRenderer().getBlockModel(state);
                var directions=java.util.EnumSet.noneOf(Direction.class);
                for(var q:model.getQuads(state,null,random,ModelData.EMPTY,null)){
                    var name=q.getSprite().contents().name().getPath();
                    check(!name.contains("missingno"),"missing shop sign sprite "+state);
                    if(!name.startsWith("block/sign/"))continue;
                    directions.add(q.getDirection());
                    motifs.add(name);
                }
                check(directions.size()==2&&directions.contains(directions.iterator().next().getOpposite()),
                        "sign must be double sided "+state);
                boards++;
            }
        }
        check(boards==24&&motifs.size()==12,"merchant signs "+boards+" "+motifs.size());
        log("SIGNS states="+boards+" motifs="+motifs.size()+" doubleSided=true");
    }
}
