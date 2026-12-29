package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.client.model.data.ModelData;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Verify the actual baked mesh in both art configurations. */
final class AtlasSmokeRoof {
    static void inspect(Minecraft mc){
        int count=0,quads=0,slope=0,miss=0;
        var random=RandomSource.create(61);
        for(var b:BuiltInRegistries.BLOCK)if(b instanceof RoofTile){
            for(var state:b.getStateDefinition().getPossibleStates()){
                var model=mc.getBlockRenderer().getBlockModel(state);
                boolean pitched=false;
                int faces=0;
                var up=state.getValue(BlockStateProperties.HORIZONTAL_FACING);
                for(int d=-1;d<6;d++)for(var q:model.getQuads(state,d<0?null:Direction.values()[d],random,ModelData.EMPTY,null)){
                    faces++;quads++;
                    if(q.getSprite().contents().name().getPath().contains("missingno"))miss++;
                    int[] data=q.getVertices();
                    double hi=-2,lo=2,highest=0,lowest=0,left=2,right=-2;
                    for(int i=0;i<4;i++){
                        int start=i*(data.length/4);
                        double x=Float.intBitsToFloat(data[start]),y=Float.intBitsToFloat(data[start+1]),z=Float.intBitsToFloat(data[start+2]);
                        double along=x*up.getStepX()+z*up.getStepZ();
                        double across=x*up.getStepZ()-z*up.getStepX();
                        left=min(left,across);right=max(right,across);
                        check(min(x,min(y,z))>=-.001&&max(x,max(y,z))<=1.001,"oversized tile "+state);
                        if(along>hi){hi=along;highest=y;}
                        if(along<lo){lo=along;lowest=y;}
                    }
                    if(hi-lo>.45&&highest-lowest>.45&&right-left>.9)pitched=true;
                    if(hi-lo>.45&&highest-lowest>.45&&q.getDirection()!=up)pitched=true;
                }
                if(pitched)slope++;
                check(faces>=5,"missing roof faces "+state);
                count++;
            }
        }
        log("ROOF states="+count+" inclined="+slope+" faces="+quads+" missing="+miss);
        check(count==200&&slope==count&&miss==0,"bad roof model coverage");
    }
}
