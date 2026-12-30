package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import static cn.crownatlas.AtlasSmoke.check;
import static cn.crownatlas.AtlasSmoke.log;

/** Check the baked cords, the two ties to timber, and the weighted lower hem.
 * The three shore racks are surveyed independently of the placement code. */
final class AtlasSmokeNets {
    private AtlasSmokeNets(){}
    static void inspect(Minecraft mc){
        int count=0;
        for(var axis:new Axis[]{Axis.X,Axis.Z})for(boolean top:new boolean[]{true,false}){
            var state=DryingNet.panel(axis,top);
            var baked=mc.getBlockRenderer().getBlockModel(state);
            var quads=baked.getQuads(state,null,RandomSource.create(191));
            check(quads.size()==66,"missing net cords "+state+" "+quads.size());
            for(var face:quads)check(!face.getSprite().contents().name().toString().contains("missingno"),"net texture");
            count+=quads.size();
        }
        log("NET_MODEL states=4 quads="+count);
    }
    static void visit(ServerLevel level,String name){
        if(name.equals("net_east")){
            rack(level,2307,-636,Axis.Z);
            rack(level,5164,2269,Axis.X);
            rack(level,7229,-1668,Axis.Z);
            log("NET_RACK pass=true sites=3 panels=18 posts=6");
        }
        if(name.equals("harbour_1")){
            var h=HarbourPlan.ALL[1];
            Axis axis=h.vx!=0?Axis.X:Axis.Z;
            for(int j=-4;j<=4;j++){
                var p=new BlockPos(h.x(-44,192+j),73,h.z(-44,192+j));
                check(level.getBlockState(p.above()).is(Blocks.STRIPPED_OAK_LOG),"hanging beam "+p);
                pair(level,p,axis);
            }
            log("NET_DECK pass=true panels=18");
        }
    }
    private static void pair(ServerLevel level,BlockPos p,Axis axis){
        check(level.getBlockState(p)==DryingNet.panel(axis,true),"headrope "+p);
        check(level.getBlockState(p.below())==DryingNet.panel(axis,false),"sinker line "+p);
    }
    private static void rack(ServerLevel level,int x,int z,Axis axis){
        int y=64;
        while(y<=79&&level.getBlockState(new BlockPos(x,y,z))!=DryingNet.panel(axis,true))y++;
        check(y<80,"no shore gear "+x+","+z);
        for(int i=-2;i<=2;i++){
            var p=new BlockPos(x+(axis==Axis.X?i:0),y,z+(axis==Axis.Z?i:0));
            if(Math.abs(i)<2)pair(level,p,axis);
            else for(int k=0;k<3;k++)
                check(level.getBlockState(p.below(k)).is(Blocks.STRIPPED_SPRUCE_LOG),"shore post "+p);
        }
    }
}
