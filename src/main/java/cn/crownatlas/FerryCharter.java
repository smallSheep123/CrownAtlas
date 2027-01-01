package cn.crownatlas;

import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.common.util.BlockSnapshot;
import static cn.crownatlas.FerryTrail.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Extra bounds only for a complete, generated landing in a chartered
 * world. A matching coordinate alone never claims a player's old build. */
final class FerryCharter {
    private FerryCharter(){}
    private static final String KEY="crownatlas:ferry_post_v1";
    enum Part { POST,COPPER,LAMP,SIGN,PILE,LIP,BOARD,WATERWAY,SPACE }

    static void mark(CompoundTag sign,Dock d){
        var data=sign.getCompound("ForgeData");
        data.putLong(KEY,d.post().asLong());
        sign.put("ForgeData",data);
    }

    // One sign, a seven-block post, 24 deck columns and exactly the
    // boarding and launch clearances used by StoneFerry. No bank claim.
    static Part part(Dock d,BlockPos pos){
        int u=(pos.getX()-d.lip())*d.side(),v=(pos.getZ()-d.z())*d.side(),y=pos.getY();
        if(u< -4||u>3||v< -2||v>2||y<61||y>67)return null;
        if(u==0&&v==2)return y==65?Part.COPPER:y==67?Part.LAMP:Part.POST;
        if(u==-1&&v==2&&y==65)return Part.SIGN;
        if(u<=0){
            if(y==63)return Part.PILE;
            if(y==64)return u==0?Part.LIP:Part.BOARD;
            return (y==65||y==66)&&d.board(pos.getX(),pos.getZ())?Part.SPACE:null;
        }
        if(Math.abs(v)>1||y<62||y>66)return null;
        return y<64?Part.WATERWAY:Part.SPACE;
    }
    static boolean intact(Dock d,CompoundTag sign,BiPredicate<BlockPos,Part> matches){
        var marker=sign.getCompound("ForgeData");
        if(!marker.contains(KEY,Tag.TAG_LONG)||marker.getLong(KEY)!=d.post().asLong())return false;
        var post=d.post();
        for(int y=61;y<=67;y++){
            var pos=post.atY(y);
            if(!matches.test(pos,part(d,pos)))return false;
        }
        if(!matches.test(d.placard(),Part.SIGN))return false;
        for(int i=0;i<=4;i++)for(int dz=-2;dz<=2;dz++){
            if(i==0&&dz==2*d.side())continue;
            var slab=new BlockPos(d.lip()-i*d.side(),64,d.z()+dz);
            if(!matches.test(slab,part(d,slab))||!matches.test(slab.below(),Part.PILE))return false;
        }
        return true;
    }

    private static boolean matches(Dock d,Part part,BlockState state){
        return switch(part){
            case POST -> state==STRIPPED_DARK_OAK_LOG.defaultBlockState();
            case COPPER -> state.is(WAXED_WEATHERED_CUT_COPPER);
            case LAMP -> state==LANTERN.defaultBlockState();
            case SIGN -> state==SPRUCE_WALL_SIGN.defaultBlockState().setValue(HORIZONTAL_FACING,
                    d.side()>0?Direction.WEST:Direction.EAST);
            case PILE -> state==STRIPPED_SPRUCE_LOG.defaultBlockState();
            case LIP -> state==DARK_OAK_SLAB.defaultBlockState();
            case BOARD -> state==SPRUCE_SLAB.defaultBlockState();
            case WATERWAY -> state.is(WATER)&&state.getFluidState().isSource();
            case SPACE -> state.isAir();
        };
    }

    static boolean protects(ServerLevel level,BlockPos pos,List<BlockSnapshot> before){
        var d=pos.getZ()<0?WEST:EAST;
        var target=part(d,pos);
        if(target==null)return false;
        var signPos=d.placard();
        var chunk=level.getChunkSource().getChunkNow(signPos.getX()>>4,signPos.getZ()>>4);
        if(chunk==null||!(chunk.getBlockEntity(signPos,LevelChunk.EntityCreationType.CHECK)
                instanceof SignBlockEntity sign)||!sign.isWaxed())return false;
        // Forge fires placement after writes. Consult the pre-use blocks
        // even for a merged slab or a multi-block placement. Never load
        // the neighbouring half of the east landing to settle a claim.
        BiPredicate<BlockPos,Part> original=(at,kind)->{
            for(var change:before)if(at.equals(change.getPos()))
                return matches(d,kind,change.getReplacedBlock());
            var loaded=level.getChunkSource().getChunkNow(at.getX()>>4,at.getZ()>>4);
            return loaded!=null&&matches(d,kind,loaded.getBlockState(at));
        };
        // An existing obstruction remains removable by its owner.
        return original.test(pos,target)&&intact(d,sign.saveWithoutMetadata(),original);
    }
}
