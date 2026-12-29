package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.phys.AABB;
import static cn.crownatlas.AtlasSmoke.log;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** Disposable inspection of neighbours in the completed world, not the
 * pre-generation object graph. Includes the seam halfway along the causeway. */
final class AtlasSmokeWoods {
    static void visit(ServerLevel level,String name){
        switch(name){
            case "reed_edge" -> stone(level);
            case "sail_in" -> sail(level);
            default -> {
                if(name.startsWith("woodlot_"))yard(level,Integer.parseInt(name.substring(8)));
            }
        }
    }
    private static void stone(ServerLevel level){
        int slabs=0,gaps=0,links=0,lamps=0,old=0;
        for(int x=921;x<=947;x++)for(int z=35;z<=41;z++){
            int y=Atlas.at(x,z).y()+1;
            var below=level.getBlockState(new BlockPos(x,y,z));
            var cap=level.getBlockState(new BlockPos(x,y+1,z));
            if(x>=934&&x<=945&&z>35&&z<41){
                if(below.getBlock() instanceof SlabBlock&&below.getValue(SLAB_TYPE)==SlabType.BOTTOM)slabs++;
                if(level.getBlockCollisions(null,new AABB(x+.1,y+.51,z+.1,x+.9,y+3,z+.9)).iterator().hasNext())gaps++;
            }
            if(x>=937&&x<=942&&z==35&&cap.is(STONE_BRICK_WALL)&&cap.getValue(WEST_WALL)==WallSide.LOW&&
                    cap.getValue(EAST_WALL)==WallSide.LOW&&!cap.getValue(UP))links++;
            if(x>=934&&level.getBlockState(new BlockPos(x,y+2,z)).is(LANTERN))lamps++;
            if(x>=924&&x<=926&&z==41&&below.is(STONE_BRICK_WALL)&&
                    (below.getValue(WEST_WALL)!=WallSide.NONE||below.getValue(EAST_WALL)!=WallSide.NONE))old++;
        }
        log("REED pass="+(slabs==60&&gaps==0&&links==6&&lamps==2&&old>=2)+
                " slabs="+slabs+" blocked="+gaps+" links="+links+" lamps="+lamps+" west="+old);
    }
    private static void sail(ServerLevel level){
        int cloth=0,mast=0;
        var h=HarbourPlan.ALL[0];
        var pos=new BlockPos.MutableBlockPos();
        for(int i=-48;i<=-32;i++)for(int j=183;j<=189;j++)for(int y=67;y<=93;y++){
            var at=level.getBlockState(pos.set(h.x(i,j),y,h.z(i,j)));
            if(y>=79&&(at.is(WHITE_WOOL)||at.is(WHITE_CONCRETE)||at.is(LIGHT_GRAY_WOOL)))cloth++;
            if(i==-40&&j==188&&!at.isAir())mast++;
        }
        log("LOFT_SAIL pass="+(cloth>=109&&mast==27)+" panels="+cloth+" mast="+mast);
    }
    private static void yard(ServerLevel level,int id){
        int x=new int[]{1230,1408,1624,1811,2377}[id],z=new int[]{40,25,43,55,-1848}[id];
        var p=Atlas.tile(x,z).clearings.stream().filter(g->g.x()==x&&g.z()==z).findFirst().orElseThrow();
        int foliage=0,limbs=0,base=0,work=0;
        var pos=new BlockPos.MutableBlockPos();
        if(p.oak()){
            int floor=Atlas.at(p.oakX(),p.oakZ()).y();
            for(int i=-6;i<=6;i++)for(int j=-6;j<=6;j++)for(int y=1;y<=15;y++){
                var block=level.getBlockState(pos.set(p.oakX()+i,floor+y,p.oakZ()+j));
                if(block.is(OAK_LEAVES)&&block.getValue(PERSISTENT))foliage++;
                if(block.is(OAK_LOG)||block.is(OAK_WOOD)){
                    limbs++;
                    if(i==0&&j==0&&y<=6)base++;
                }
            }
        }
        for(int i=-2;i<=2;i++)for(int j=-3;j<=3;j++){
            int a=p.px()+i,b=p.pz()+j,floor=Atlas.at(a,b).y();
            for(int y=1;y<=5;y++){
                var s=level.getBlockState(pos.set(a,floor+y,b));
                if(switch(p.kind()){
                    case Coppice.LOGS -> s.is(SPRUCE_LOG)||s.is(STRIPPED_OAK_LOG)||s.is(STRIPPED_SPRUCE_LOG);
                    case Coppice.RIDGE -> s.is(ANDESITE)||s.is(TUFF);
                    case Coppice.SNAG -> s.is(BIRCH_LOG)||s.is(STRIPPED_BIRCH_LOG);
                    case Coppice.MEADOW -> s.is(AZALEA_LEAVES);
                    default -> false;
                })work++;
            }
        }
        boolean clear=(!p.oak()||limbs>26&&base==6&&foliage>180)&&work>=(p.kind()==2?5:10);
        log("WOODLOT id="+id+" pass="+clear+" kind="+p.kind()+" oak="+p.oak()+
                " leaves="+foliage+" limbs="+limbs+" trunk="+base+" work="+work);
    }
}
