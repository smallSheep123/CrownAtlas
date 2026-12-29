package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraftforge.client.model.data.ModelData;
import static java.lang.Math.*;
import static cn.crownatlas.AtlasSmoke.*;

/** Check the real rotated Forge models against the unrotated hill survey.
 * Include clipped triangles on each side of a block boundary. */
final class AtlasSmokeCliffs {
    private record Slice(int a,int b,int c,int d,int j) {
        double y(double x,double z){
            double raw;
            if(max(max(a,b),max(c,d))==1?abs(a-c)>abs(b-d):abs(a-c)<abs(b-d))
                raw=a+(b-a)*x+(d-a)*z+min(x,z)*(a+c-b-d);
            else raw=a+(b-a)*x+(d-a)*z+max(0,x+z-1)*(a+c-b-d);
            return min(1,max(0,raw-j));
        }
    }
    static void inspect(Minecraft mc){
        var cuts=new Slice[CliffFace.COUNT];
        int size=0,count=0,faces=0,samples=0,inclined=0;
        for(int a=0;a<=5;a++)for(int b=0;b<=5;b++)for(int c=0;c<=5;c++)for(int d=0;d<=5;d++){
            int peak=max(max(a,b),max(c,d));
            if(peak<1||min(min(a,b),min(c,d))!=0||abs(a+c-b-d)>1)continue;
            for(int j=0;j<peak;j++)cuts[size++]=new Slice(a,b,c,d,j);
        }
        check(size==cuts.length,"rock cut count");
        var random=RandomSource.create(211);
        for(var b:BuiltInRegistries.BLOCK)if(b instanceof CliffFace){
            for(var state:b.getStateDefinition().getPossibleStates()){
                var cut=cuts[state.getValue(CliffFace.FACET)];
                var model=mc.getBlockRenderer().getBlockModel(state);
                boolean found=false;
                for(int k=-1;k<6;k++)for(var q:model.getQuads(state,k<0?null:Direction.values()[k],random,ModelData.EMPTY,null)){
                    faces++;
                    check(!q.isShade(),"axial lighting left on a rock "+state);
                    check(!q.getSprite().contents().name().getPath().contains("missingno"),"missing rock "+state);
                    var data=q.getVertices();
                    double minY=1,maxY=0,err=0;
                    double[] xs=new double[4],zs=new double[4];
                    for(int i=0;i<4;i++){
                        int start=i*(data.length/4);
                        double x=xs[i]=Float.intBitsToFloat(data[start]),y=Float.intBitsToFloat(data[start+1]),
                               z=zs[i]=Float.intBitsToFloat(data[start+2]);
                        check(min(x,min(y,z))>=-.001&&max(x,max(y,z))<=1.001,"oversized rock "+state);
                        minY=min(y,minY);maxY=max(y,maxY);err=max(err,abs(cut.y(x,z)-y));
                    }
                    double area=0;
                    for(int i=0;i<4;i++)area+=zs[i]*xs[(i+1)%4]-xs[i]*zs[(i+1)%4];
                    if(abs(area)>.0001&&maxY-minY>.001){
                        check(area>0&&err<.0001,"wrong rock rotation "+state+" "+cut+" "+area+" "+err);
                        inclined++;found=true;
                    }
                }
                check(found,"no inclined face "+state);
                var shape=state.getCollisionShape(EmptyBlockGetter.INSTANCE,BlockPos.ZERO);
                double[] heights=new double[64];
                shape.forAllBoxes((x,y,z,u,v,w)->{
                    for(int i=(int)round(x*8);i<round(u*8);i++)
                    for(int j=(int)round(z*8);j<round(w*8);j++)heights[i*8+j]=max(heights[i*8+j],v);
                });
                for(int i=0;i<8;i++)for(int j=0;j<8;j++){
                    double high=0;
                    for(int s=0;s<2;s++)for(int t=0;t<2;t++)high=max(high,cut.y((i+s)/8.,(j+t)/8.));
                    check(abs(heights[i*8+j]-high)<.0001,"rock collision "+state);
                    samples++;
                }
                count++;
            }
        }
        log("CLIFF states="+count+" samples="+samples+" faces="+faces+" inclined="+inclined);
        check(count==8*660&&samples==8*660*64,"rock model coverage");
    }
    static void exposure(Minecraft mc,String view){
        // Measure actual slices in loaded terrain; an intact model set alone
        // would pass even if a later generator accidentally buried the cliff.
        if(!view.equals("scree_2")&&!view.equals("rock_153"))return;
        int cx=view.equals("scree_2")?-81:16968,cz=view.equals("scree_2")?-1821:1917;
        int columns=0,blocks=0,tall=0,lips=0;
        var p=new BlockPos.MutableBlockPos();
        for(int z=cz-60;z<=cz+60;z++)for(int x=cx-60;x<=cx+60;x++){
            var here=Atlas.at(x,z);
            int n=0;
            for(int y=here.y()-3;y<=here.y()+3;y++)if(mc.level.getBlockState(p.set(x,y,z)).getBlock() instanceof CliffFace)n++;
            if(n==0)continue;
            check(!here.road()&&!here.spur()&&!here.span()&&!here.water()&&!here.reserved(),"misplaced cliff "+p);
            if(n==1)lips++;
            columns++;blocks+=n;tall=max(tall,n);
        }
        log("CLIFF_SITE view="+view+" columns="+columns+" pieces="+blocks+" tallest="+tall+" tips="+lips);
        check(columns-lips>100&&tall>=3&&lips>0,"missing mountainside "+view);
    }
}
