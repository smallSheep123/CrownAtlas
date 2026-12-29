package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import static cn.crownatlas.AtlasSmoke.log;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Inspect placed blocks (including other generators running after Port).
 * Verify decks over open water, not a height map that sees the roof above
 * the walk. Independently sweep the harbour mouth above and below water. */
final class AtlasSmokeMole {
    private final HarbourPlan h;
    private final ServerLevel level;
    private int bad,deck,open,light,water;
    private final BlockPos.MutableBlockPos pos=new BlockPos.MutableBlockPos();
    private AtlasSmokeMole(ServerLevel level,HarbourPlan plan){this.level=level;h=plan;}
    static void verify(ServerLevel level,HarbourPlan plan){new AtlasSmokeMole(level,plan).inspect();}
    private Block at(int u,int y,int v){
        return level.getBlockState(pos.set(h.x(u,v),y,h.z(u,v))).getBlock();
    }
    private void fail(String reason,int u,int y,int v){
        if(++bad<=5)log("MOLE_PROBLEM id="+h.id+" reason="+reason+" local="+u+","+y+","+v+" block="+at(u,y,v));
    }
    private void inspect(){
        for(int side:new int[]{-1,1})for(int v=MoleSection.FOOT;v<=247;v++){
            var s=MoleSection.at(h,side,v);
            if(s.hole()==0)open++;
            for(int x=22;x<=76;x++){
                if(s.edge(x)>0)continue;
                int u=x*side;
                boolean tray=h.id==6&&u>=-70&&u<=-67&&
                        ((v>=182&&v<=188)||(v>=194&&v<=200));
                var block=level.getBlockState(pos.set(h.x(u,v),66,h.z(u,v)));
                if(tray?!block.is(WATER):block.getCollisionShape(level,pos).isEmpty())fail("deck",u,66,v);
                if(s.hole()==0&&(at(u,63,v)!=WATER||at(u,64,v)!=AIR||at(u,65,v)!=AIR))fail("arch",u,64,v);
                deck++;
            }
        }
        // The largest legacy hull extends just over 7 blocks either side.
        // Cover the whole turning basin with a 25-wide swept rectangle.
        for(int v=185;v<=247;v++)for(int u=-12;u<=12;u++){
            int x=h.x(u,v),z=h.z(u,v);
            boolean source=true;
            for(int y=60;y<=63;y++){
                var water=level.getFluidState(pos.set(x,y,z));
                source&=water.is(FluidTags.WATER)&&water.isSource();
            }
            if(!source||level.getBlockCollisions(null,new AABB(x,60,z,x+1,80,z+1)).iterator().hasNext())
                fail("fairway",u,64,v);
            water++;
        }
        if(h.id<4)for(var b:Inland.lights())if(b.id()==h.id){
            int u=h.u(b.x(),b.z()),v=h.v(b.x(),b.z());
            boolean red=b.kind()==0;
            if(at(u,63,v)!=DARK_OAK_WOOD||at(u,66,v)!=(red?SHROOMLIGHT:VERDANT_FROGLIGHT)
                    ||at(u,67,v)!=(red?RED_CONCRETE:GREEN_CONCRETE)||at(u,red?68:69,v)!=LANTERN)
                fail("mark",u,67,v);
            light++;
        }
        boolean ok=bad==0&&deck>550&&water==1575&&light==(h.id<4?2:0)&&open==(h.id==0?6:h.id==3?3:0);
        log("MOLE id="+h.id+" pass="+ok+" deck="+deck+" arches="+open+" lights="+light+" clear="+water+" errors="+bad);
    }
}
