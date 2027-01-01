package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AbbeyTrail.RACK;
import static java.lang.Math.*;

/** The narrow lane faces away from the road. Distance is horizontal at
 * release, never the shooter's position when the arrow eventually lands. */
final class BowLesson {
    private BowLesson(){}
    static final String KEY="crownatlas:abbey_range";
    static final int LEARNED=3;
    record Target(String key,BlockPos block,int min,int max){
        Vec3 face(){return Vec3.atLowerCornerOf(block).add(1,key.equals("far")?.5:1,.5);}
        double range(Vec3 from){return from.subtract(face()).horizontalDistance();}
        int shown(Vec3 from){
            double d=range(from);
            return (int)(d<min?floor(d):d>max?ceil(d):round(d));
        }
        boolean matches(BlockPos pos){
            int dx=pos.getX()-block.getX(),dy=pos.getY()-block.getY(),dz=pos.getZ()-block.getZ();
            return dx==0&&(key.equals("far")?dy==0&&abs(dz)<=1:dz==0&&(dy==0||dy==1));
        }
    }
    // Facing west, the south pillar is on the archer's left.
    static final Target NEAR=new Target("near",RACK.offset(2,1,3),8,12);
    static final Target MIDDLE=new Target("middle",RACK.offset(2,1,-3),16,20);
    static final Target FAR=new Target("far",RACK.offset(-3,2,0),28,34);
    static Target next(int hits){
        return switch(hits){case 0->NEAR;case 1->MIDDLE;case 2->FAR;default->null;};
    }
    static Target at(BlockPos pos){
        return NEAR.matches(pos)?NEAR:MIDDLE.matches(pos)?MIDDLE:FAR.matches(pos)?FAR:null;
    }
    static boolean lane(Vec3 pos){
        return pos.x>=RACK.getX()+3&&pos.x<=RACK.getX()+40&&abs(pos.z-RACK.getZ()-.5)<=7&&
                pos.y>=RACK.getY()-6&&pos.y<=RACK.getY()+1;
    }

    private static CompoundTag lesson(UUID owner,int hits){
        var row=new CompoundTag();
        row.putInt("version",1);row.putUUID("owner",owner);row.putInt("hits",hits);
        return row;
    }
    static int progress(CompoundTag root,UUID owner){
        if(owner==null||root==null||owner.equals(new UUID(0,0))||!AbbeyClaim.stamped(root,owner))return -1;
        var data=root.getCompound(Player.PERSISTED_NBT_TAG);
        if(!data.contains(KEY))return 0;
        var row=data.getCompound(KEY);
        int hits=row.getInt("hits");
        return hits>=1&&hits<=LEARNED&&lesson(owner,hits).equals(row)?hits:-1;
    }
    record Shot(UUID owner,int stage,Vec3 origin,long fired){}
    enum Result { IGNORE, WRONG, RANGE, HIT, LEARN }
    static Result impact(CompoundTag root,UUID player,Shot shot,Target target,long now){
        if(shot==null||target==null||!shot.owner.equals(player)||!lane(shot.origin)||shot.fired<0||
                now<=shot.fired||now-shot.fired>50)return Result.IGNORE;
        int hits=progress(root,player);
        var expected=next(hits);
        if(expected==null||hits!=shot.stage)return Result.IGNORE;
        if(target!=expected)return Result.WRONG;
        double d=target.range(shot.origin);
        if(d<target.min||d>target.max)return Result.RANGE;
        root.getCompound(Player.PERSISTED_NBT_TAG).put(KEY,lesson(player,hits+1));
        return hits+1==LEARNED?Result.LEARN:Result.HIT;
    }
}
