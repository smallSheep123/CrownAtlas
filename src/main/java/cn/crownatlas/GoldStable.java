package cn.crownatlas;

import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.common.util.BlockSnapshot;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Goldvale East Post. The main ridge runs away from the road, the low
 * fletcher's wing along it. All timber and masonry belong to ONE chunk.
 * The three original sale positions are on the native ground out front. */
final class GoldStable {
    private GoldStable(){}
    static final int X=9536,Z=8928,LOW=82,HIGH=92;
    private static final int SIZE=(HIGH-LOW+1)*256;

    // Delayed state lookups let the geometry survey use this exact plan
    // without booting Forge or constructing a world.
    enum Piece {
        FOOT(()->CUT_RED_SANDSTONE.defaultBlockState()),
        PLINTH(()->CHISELED_RED_SANDSTONE.defaultBlockState()),
        MUD(()->MUD_BRICKS.defaultBlockState()),
        HALF(()->MUD_BRICK_SLAB.defaultBlockState()),
        CLAY(()->PACKED_MUD.defaultBlockState()),
        SOIL(()->COARSE_DIRT.defaultBlockState()),
        LIME(()->WHITE_TERRACOTTA.defaultBlockState()),
        DARK(()->DARK_OAK_LOG.defaultBlockState()),
        BEAM(()->HouseFrame.axis(DARK_OAK_LOG,EAST)),
        TIE(()->HouseFrame.axis(DARK_OAK_LOG,SOUTH)),
        OAK(()->STRIPPED_OAK_LOG.defaultBlockState()),
        RAIL(()->HouseFrame.rail(OAK_FENCE,SOUTH)),
        PEG(()->OAK_FENCE.defaultBlockState()),
        SLAT(()->HouseFrame.rail(DARK_OAK_FENCE,EAST)),
        JOIST(()->HouseFrame.axis(STRIPPED_SPRUCE_LOG,EAST)),
        BOARD(()->OAK_PLANKS.defaultBlockState()),
        CAP(()->DARK_OAK_SLAB.defaultBlockState()),
        BENCH(()->HouseFrame.top(SPRUCE_SLAB)),
        HAY(()->HouseFrame.axis(HAY_BLOCK,EAST)),
        BIN(()->WATER_CAULDRON.defaultBlockState().setValue(BlockStateProperties.LEVEL_CAULDRON,3)),
        ARROWS(()->FLETCHING_TABLE.defaultBlockState()),
        BUTT(()->TARGET.defaultBlockState()),
        GOLD(()->YELLOW_WOOL.defaultBlockState()),
        CREAM(()->WHITE_WOOL.defaultBlockState()),
        LAMP(()->LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING,true)),
        EAVE_E(()->RoofTile.lay(DARK_OAK_STAIRS,EAST,RoofTile.Profile.LOW)),
        EAVE_W(()->RoofTile.lay(DARK_OAK_STAIRS,WEST,RoofTile.Profile.LOW)),
        FOOT_E(()->RoofTile.lay(BAMBOO_MOSAIC_STAIRS,EAST,RoofTile.Profile.HIGH)),
        FOOT_W(()->RoofTile.lay(BAMBOO_MOSAIC_STAIRS,WEST,RoofTile.Profile.HIGH)),
        STRAW_E(()->RoofTile.pitch(BAMBOO_MOSAIC_STAIRS,EAST)),
        STRAW_W(()->RoofTile.pitch(BAMBOO_MOSAIC_STAIRS,WEST)),
        RAKE_E(()->RoofTile.pitch(DARK_OAK_STAIRS,EAST)),
        RAKE_W(()->RoofTile.pitch(DARK_OAK_STAIRS,WEST)),
        TILE_S(()->RoofTile.pitch(SMOOTH_RED_SANDSTONE_STAIRS,SOUTH)),
        TILE_N(()->RoofTile.pitch(SMOOTH_RED_SANDSTONE_STAIRS,NORTH)),
        RAKE_S(()->RoofTile.pitch(DARK_OAK_STAIRS,SOUTH)),
        RAKE_N(()->RoofTile.pitch(DARK_OAK_STAIRS,NORTH));

        final Supplier<BlockState> state;
        Piece(Supplier<BlockState> state){this.state=state;}
    }

    // Keep other chunks and ordinary break events allocation-free.
    static void paint(Painter p){
        if(p.x0!=X||p.z0!=Z)return;
        for(int i=0;i<SIZE;i++){
            var piece=Plan.tiles[i];
            if(piece!=null)p.set(X+(i&15),LOW+(i>>8),Z+(i>>4&15),piece.state.get());
        }
    }

    static Piece at(int x,int y,int z){
        if(((x-X|z-Z)&~15)!=0||y<LOW||y>HIGH)return null;
        return Plan.tiles[((y-LOW)<<8)|((z-Z)<<4)|(x-X)];
    }
    private static final class Plan {
        static final Piece[] tiles=new Piece[SIZE];
        static {
            stable();
            roof();
            workshop();
        }
        private static void put(int u,int y,int v,Piece b){
            if(((u|v)&~15)!=0||y<LOW||y>HIGH)throw new IllegalArgumentException("outside Goldvale");
            tiles[(y-LOW)<<8|v<<4|u]=b;
        }
        private static void row(int a,int b,int y,int v,Piece block){
            for(int u=a;u<=b;u++)put(u,y,v,block);
        }
        private static void post(int u,int v,int base,int top){
            put(u,base-1,v,Piece.FOOT);
            put(u,base,v,Piece.PLINTH);
            for(int y=base+1;y<=top;y++)put(u,y,v,Piece.DARK);
        }
        private static void stable(){
            // Follow the two natural half steps from the forecourt to
            // the raised feed bays. No cutting into the public verge.
            for(int u=2;u<=6;u++){
                for(int v=4;v<=5;v++)put(u,82,v,(u+v)%3==0?Piece.SOIL:Piece.CLAY);
                for(int v=6;v<=7;v++){
                    put(u,82,v,Piece.MUD);
                    put(u,83,v,Piece.HALF);
                }
                for(int v=8;v<=10;v++)put(u,83,v,(u+v)%3==0?Piece.CLAY:Piece.SOIL);
            }
            for(int u:new int[]{1,7}){
                for(int v=3;v<=12;v++)put(u,87,v,Piece.TIE);
                for(int v=5;v<=10;v++){
                    int base=v<8?83:84;
                    put(u,base-1,v,Piece.FOOT);
                    put(u,base,v,Piece.MUD);
                    put(u,base+1,v,Piece.RAIL);
                }
                post(u,4,83,87);post(u,7,83,87);post(u,11,84,87);
                int tie=u==1?0:8;
                // Set these back behind the two outer dismount pads.
                put(tie,82,4,Piece.FOOT);put(tie,83,4,Piece.OAK);
                put(tie,84,4,Piece.PEG);
                put(tie,86,4,Piece.LAMP);put(tie,87,4,Piece.TIE);
            }
            row(1,7,87,7,Piece.BEAM);
            row(1,7,87,11,Piece.BEAM);
            row(2,6,83,11,Piece.FOOT);
            row(2,6,84,11,Piece.MUD);
            row(2,6,85,11,Piece.LIME);
            row(2,6,86,11,Piece.SLAT);
            put(4,85,11,Piece.OAK);put(4,86,11,Piece.OAK);
            // A partition, a tied stack and the water trough, all behind
            // the horse. Keep the centre entrance open for a mounted player.
            for(int v=8;v<=10;v++)put(4,84,v,Piece.TIE);
            put(4,85,8,Piece.OAK);put(4,85,9,Piece.RAIL);put(4,85,10,Piece.RAIL);
            row(2,3,84,10,Piece.HAY);put(2,85,10,Piece.HAY);
            put(2,84,9,Piece.HAY);put(2,83,5,Piece.HAY);
            put(2,84,5,Piece.HAY);
            row(5,6,84,9,Piece.BIN);
            put(6,84,8,Piece.BENCH);
            put(4,87,10,Piece.TIE);put(4,86,10,Piece.LAMP);
        }
        private static void roof(){
            row(0,8,87,3,Piece.BEAM);
            for(int v=3;v<=12;v++){
                boolean edge=v==3||v==12;
                put(0,88,v,Piece.EAVE_E);put(8,88,v,Piece.EAVE_W);
                put(1,88,v,Piece.FOOT_E);put(7,88,v,Piece.FOOT_W);
                put(2,89,v,edge?Piece.RAKE_E:Piece.STRAW_E);
                put(6,89,v,edge?Piece.RAKE_W:Piece.STRAW_W);
                put(3,90,v,edge?Piece.RAKE_E:Piece.STRAW_E);
                put(5,90,v,edge?Piece.RAKE_W:Piece.STRAW_W);
                put(4,90,v,Piece.TIE);put(4,91,v,Piece.CAP);
                for(int u:new int[]{2,6})put(u,88,v,Piece.TIE);
                for(int u:new int[]{3,5})put(u,89,v,Piece.TIE);
                if(v==4||v==11){
                    row(3,5,88,v,Piece.LIME);
                    put(4,89,v,Piece.SLAT);
                }
            }
            put(4,88,3,Piece.OAK);put(4,89,3,Piece.OAK);
        }
        private static void workshop(){
            // Low clay-tiled side wing, a step above the horse yard.
            for(int u=9;u<=14;u++){
                put(u,82,4,Piece.MUD);put(u,83,4,Piece.HALF);
                for(int v=5;v<=10;v++)put(u,83,v,Piece.FOOT);
                put(u,84,10,Piece.MUD);put(u,85,10,Piece.LIME);
            }
            for(int u:new int[]{9,14}){
                post(u,5,84,86);post(u,10,84,86);
                for(int v=5;v<=10;v++)put(u,86,v,Piece.TIE);
                for(int v=6;v<=9;v++){
                    put(u,84,v,Piece.MUD);
                    put(u,85,v,Piece.RAIL);
                    put(u,87,v,Piece.BOARD);
                }
                put(u,88,7,Piece.OAK);
            }
            row(9,14,86,5,Piece.BEAM);row(9,14,86,10,Piece.BEAM);
            row(9,15,86,4,Piece.BEAM);
            row(10,13,84,5,Piece.JOIST);
            put(11,84,5,Piece.ARROWS);put(12,84,5,Piece.BENCH);
            put(13,85,5,Piece.BUTT);
            put(10,85,5,Piece.LAMP);
            put(12,84,9,Piece.HAY);put(13,84,9,Piece.HAY);
            for(int u=9;u<=15;u++){
                boolean edge=u==9||u==15;
                put(u,87,4,Piece.RAKE_S);put(u,87,10,Piece.RAKE_N);
                put(u,88,5,edge?Piece.RAKE_S:Piece.TILE_S);
                put(u,88,9,edge?Piece.RAKE_N:Piece.TILE_N);
                put(u,89,6,edge?Piece.RAKE_S:Piece.TILE_S);
                put(u,89,8,edge?Piece.RAKE_N:Piece.TILE_N);
                put(u,89,7,Piece.BEAM);put(u,90,7,Piece.CAP);
                put(u,87,5,Piece.BEAM);put(u,87,9,Piece.BEAM);
                put(u,88,6,Piece.BEAM);put(u,88,8,Piece.BEAM);
            }
            post(8,7,84,87);
            for(int y=88;y<=92;y++)put(8,y,7,Piece.OAK);
            put(9,92,7,Piece.GOLD);put(10,92,7,Piece.GOLD);
            put(9,91,7,Piece.CREAM);
        }
    }

    // One original roof spine, door stone and tie beam. The same parcel
    // in an older world has neither this seal nor a new protected box.
    static boolean protectedPart(BlockPos pos,Predicate<BlockPos> matches){
        return at(pos.getX(),pos.getY(),pos.getZ())!=null&&matches.test(pos)&&
                matches.test(new BlockPos(X+4,90,Z+8))&&matches.test(new BlockPos(X+1,83,Z+4))&&
                matches.test(new BlockPos(X+4,87,Z+3));
    }
    static boolean protects(ServerLevel level,BlockPos at,List<BlockSnapshot> before){
        if(at(at.getX(),at.getY(),at.getZ())==null)return false;
        var chunk=level.getChunkSource().getChunkNow(X>>4,Z>>4);
        if(chunk==null)return false;
        Predicate<BlockPos> same=pos->{
            var actual=chunk.getBlockState(pos);
            for(var change:before)if(change.getPos().equals(pos)){actual=change.getReplacedBlock();break;}
            return actual.is(at(pos.getX(),pos.getY(),pos.getZ()).state.get().getBlock());
        };
        return protectedPart(at,same);
    }
}
