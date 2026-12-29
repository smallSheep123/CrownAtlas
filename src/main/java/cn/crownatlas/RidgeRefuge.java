package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HANGING;
import static cn.crownatlas.HouseFrame.*;

/** One sheltered lookout over the southern hollow beyond Reed Bay.
 * The footpath leaves the road at its high shoulder. The west wall retains
 * the bank; the east end of the floor rests on short piers over falling ground. */
final class RidgeRefuge {
    private RidgeRefuge(){}
    private static final int X=1593; // path centre and gable ridge
    private static final int FLOOR=136; // feet at 137, on the natural saddle

    // Skip whole tree anchors, including the two in the sightline below
    // the balcony. Adjacent chunks must agree on whether to paint a crown.
    static boolean leaveOpen(int x,int z){
        if(x<1584||x>1605||z<41||z>82)return false;
        if(z<56)return Math.abs(x-X)<=5;
        if(z<=75)return x>=1585&&x<=1602;
        return x>=1593&&x<=1598;
    }

    static void paint(Painter p){
        if(!p.intersects(1588,41,1599,70))return;
        path(p);
        if(!p.intersects(1588,58,1599,70))return;
        ledge(p);
        roof(p);
        furniture(p);
    }

    // Feet in half-blocks. The centre climbs 4.5 blocks over varied lengths
    // of tread. Each sloped block shares both lower corners with the north.
    private static int tread(int z){
        if(z<46)return 265;
        if(z<51)return 266;
        if(z<52)return 267;
        if(z<54)return 268;
        if(z<55)return 269;
        if(z<57)return 270;
        if(z<58)return 271;
        if(z<60)return 272;
        return z==60?273:274;
    }
    private static void path(Painter p){
        for(int z=41;z<=61;z++){
            int left=z<=43||z>=57?2:z>=50&&z<=52?0:1;
            int right=z<=42||z>=60?2:z>=46&&z<=48?0:1;
            int h=tread(z),y=(h-1)/2;
            for(int x=X-left;x<=X+right;x++){
                if(!p.intersects(x,z,x,z))continue;
                var c=p.cell(x,z);
                if(c.road()||c.spur()||c.reserved())continue;
                int roll=Relief.hash(3557,x,z)%9;
                Block stone=roll<3?ANDESITE:roll==3?MOSSY_STONE_BRICKS:roll==4?COBBLESTONE:TUFF;
                if(y>c.y())p.box(x,c.y(),z,x,y-1,z,TUFF);
                p.box(x,y+1,z,x,y+3,z,AIR);
                if(h!=tread(z-1))p.set(x,y,z,SlopingStreet.ramp(stone,h,3,0));
                else if((h&1)==1)p.set(x,y,z,roll<3?MOSSY_COBBLESTONE_SLAB:ANDESITE_SLAB);
                else p.set(x,y,z,z<54&&roll<5?COARSE_DIRT:stone);
            }
        }
        // A timber crook at the fork repeats the colour of the porch.
        p.box(1590,132,44,1590,133,44,MOSSY_COBBLESTONE);
        p.box(1590,134,44,1590,135,44,SPRUCE_LOG);
        p.set(1590,136,44,axis(STRIPPED_SPRUCE_LOG,EAST));
        p.set(1591,136,44,SPRUCE_SLAB);
        p.set(1590,137,44,DARK_OAK_SLAB);
        p.set(1591,135,44,LANTERN.defaultBlockState().setValue(HANGING,true));
        p.set(1590,135,43,flap(ACACIA_TRAPDOOR,NORTH));
        p.set(1596,132,45,COBBLESTONE);
        p.set(1596,133,45,MOSSY_COBBLESTONE_SLAB);
        // Rough steps have a low broken curb on the uphill side.
        for(int z=51;z<=60;z++)if(z!=54&&z!=57){
            int x=z<55?1591:1590;
            int y=p.ground(x,z);
            p.set(x,y,z,z%3==1?MOSSY_COBBLESTONE:ANDESITE);
            p.set(x,y+1,z,z%4==0?MOSS_BLOCK:COBBLESTONE_SLAB);
        }
    }

    private static void ledge(Painter p){
        for(int z=62;z<=69;z++){
            int edge=z==62||z==69?1596:1597;
            for(int x=1590;x<=edge;x++){
                if(!p.intersects(x,z,x,z))continue;
                int ground=p.ground(x,z);
                p.box(x,137,z,x,141,z,AIR);
                if(x<=1592){
                    if(ground<FLOOR)p.box(x,ground,z,x,135,z,COBBLESTONE);
                    p.set(x,FLOOR,z,(x+z)%3==0?MOSSY_COBBLESTONE:TUFF);
                }else {
                    p.set(x,FLOOR,z,x==edge||z==69?axis(STRIPPED_SPRUCE_LOG,x==edge?SOUTH:EAST)
                            :SPRUCE_PLANKS.defaultBlockState());
                    if(z==62||z==65||z==69)p.set(x,135,z,axis(DARK_OAK_LOG,EAST));
                }
            }
        }
        for(int z=62;z<=69;z++){
            p.set(1596,134,z,axis(SPRUCE_LOG,SOUTH));
            if(z==62||z==65||z==69){
                p.box(1596,Math.min(133,p.ground(1596,z)),z,1596,133,z,COBBLESTONE);
            }
            // Uneven courses of the original stone retaining wall.
            int top=z==62||z==69?138:139;
            for(int y=136;y<=top;y++){
                int r=Relief.hash(419,y,z)%7;
                p.set(1590,y,z,r<2?MOSSY_COBBLESTONE:r<4?TUFF:r==4?STONE_BRICKS:COBBLESTONE);
            }
        }
        // A seat carved into the windward wall and two low viewing sills.
        for(int z=64;z<=67;z++)p.set(1591,137,z,stair(SPRUCE_STAIRS,WEST,false));
        p.box(1591,137,69,1595,137,69,SPRUCE_SLAB);
        p.box(1597,137,63,1597,137,68,SPRUCE_SLAB);
        // A recessed footboard gives a better view down over the birches.
        p.box(1592,137,69,1594,137,69,SPRUCE_TRAPDOOR);
    }

    private static void roof(Painter p){
        // Two widely spaced timber bents leave the valley side open.
        for(int z=62;z<=69;z+=7){
            for(int x=X-3;x<=X+3;x+=6){
                p.set(x,137,z,STONE_BRICKS);
                p.box(x,138,z,x,140,z,STRIPPED_SPRUCE_LOG);
                p.set(x+(x<X?1:-1),139,z,stair(DARK_OAK_STAIRS,x<X?WEST:EAST,true));
            }
            p.box(1590,140,z,1596,140,z,axis(DARK_OAK_LOG,EAST));
            p.box(X,141,z,X,143,z,STRIPPED_OAK_LOG);
            p.set(1591,141,z,stair(SPRUCE_STAIRS,EAST,false));
            p.set(1595,141,z,stair(SPRUCE_STAIRS,WEST,false));
            p.set(1592,142,z,stair(SPRUCE_STAIRS,EAST,false));
            p.set(1594,142,z,stair(SPRUCE_STAIRS,WEST,false));
        }
        for(int x=X-5;x<=X+5;x++){
            int dist=Math.abs(x-X),height=145-dist;
            // The overhanging peak projects one block past the drip line.
            int lip=dist<=2?60:61;
            // Flatten just the last two courses above the east opening.
            // This lifts the soffit a metre without raising the ridge.
            boolean valley=x>=X+4;
            if(valley)height=141;
            p.box(x,height-1,lip,x,height-1,70,axis(dist==0?DARK_OAK_LOG:SPRUCE_LOG,SOUTH));
            if(dist==0){
                p.box(X,height,lip,X,height,70,WAXED_WEATHERED_CUT_COPPER_SLAB);
                continue;
            }
            var slope=!valley?RoofTile.Profile.PITCH:dist==5?RoofTile.Profile.LOW:RoofTile.Profile.HIGH;
            p.box(x,height,lip,x,height,70,RoofTile.lay(DEEPSLATE_TILE_STAIRS,x<X?EAST:WEST,slope));
            p.set(x,height,lip,RoofTile.lay(SPRUCE_STAIRS,x<X?EAST:WEST,slope));
        }
        // A hanging lantern glows below the projecting gable.
        p.box(X,142,60,X,143,60,CHAIN);
        p.set(X,141,60,LANTERN.defaultBlockState().setValue(HANGING,true));
    }

    private static void furniture(Painter p){
        // A split-log rack set against the dry end, and a rain collector
        // just outside the east eave. No inventories or ticking machinery.
        p.box(1591,137,62,1592,137,63,axis(STRIPPED_OAK_LOG,SOUTH));
        p.box(1591,138,62,1591,138,63,axis(SPRUCE_LOG,SOUTH));
        p.set(1591,139,62,LANTERN);
        p.set(1596,139,61,flap(ACACIA_TRAPDOOR,NORTH));
        p.set(1590,139,61,flap(ACACIA_TRAPDOOR,NORTH));
        p.set(1591,137,68,CRAFTING_TABLE);
        p.set(1591,138,68,LANTERN);
        // A rack for drying coats, a bundle of hay and a low woven runner.
        p.box(1591,140,64,1591,140,67,axis(STRIPPED_DARK_OAK_LOG,SOUTH));
        for(int z=64;z<=67;z+=3)p.set(1591,139,z,TRIPWIRE_HOOK.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,EAST));
        p.set(1591,138,63,axis(HAY_BLOCK,SOUTH));
        p.box(1594,137,64,1595,137,66,BROWN_CARPET);
        p.box(1594,137,65,1595,137,65,RED_CARPET);
        int y=p.ground(1599,65);
        p.set(1599,y,65,ANDESITE);
        p.set(1599,y+1,65,CAULDRON);
    }
}
