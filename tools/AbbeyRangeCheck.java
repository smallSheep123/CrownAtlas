package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.BowLesson.*;
import static cn.crownatlas.BowLesson.Result.*;

/** The exact three existing surfaces, stamped player NBT and one-way promotion. */
public final class AbbeyRangeCheck {
    private static int assertions;
    private static void check(boolean ok){if(!ok)throw new AssertionError("range check "+assertions);assertions++;}
    private static CompoundTag reload(CompoundTag row) throws Exception{
        var out=new ByteArrayOutputStream();
        NbtIo.writeCompressed(row,out);
        return NbtIo.readCompressed(new ByteArrayInputStream(out.toByteArray()));
    }
    public static void main(String[] args)throws Exception{
        var owner=UUID.randomUUID();
        var other=UUID.randomUUID();
        var claim=new AbbeyClaim();
        var root=new CompoundTag();
        root.putString("existing","inventory");
        check(progress(null,owner)==-1&&progress(root,owner)==-1);
        check(claim.use(owner,root,false,5,null,()->false)==AbbeyClaim.Result.INSPECT);
        check(claim.use(owner,root,true,6,5L,()->true)==AbbeyClaim.Result.FOUND);
        check(progress(root,owner)==0&&progress(root,other)==-1);
        check(at(NEAR.block().above())==NEAR&&at(MIDDLE.block())==MIDDLE&&at(FAR.block().north())==FAR);
        check(at(FAR.block().south())==FAR&&at(FAR.block().north(2))==null&&at(FAR.block().below())==null);
        check(at(NEAR.block().above(2))==null&&at(MIDDLE.block().below())==null&&at(AbbeyTrail.RACK)==null);
        check(!lane(new Vec3(11582,98,8310))&&!lane(new Vec3(11587,98,8318)));
        for(int n=0;n<3;n++){
            var target=next(n);
            var p=target.face().add((target.min()+target.max())/2.,-3,0);
            var frozen=root.copy();
            var shot=new Shot(owner,n,p,40);
            check(impact(root,owner,shot,target,40)==IGNORE&&impact(root,owner,shot,target,91)==IGNORE);
            check(impact(root,other,shot,target,51)==IGNORE&&impact(root,owner,new Shot(other,n,p,40),target,51)==IGNORE);
            check(impact(root,owner,new Shot(owner,n,p.add(0,0,14),40),target,51)==IGNORE);
            check(impact(root,owner,shot,next((n+1)%3),51)==WRONG);
            for(double d:new double[]{target.min()-.01,target.min(),target.max(),target.max()+.01}){
                var from=target.face().add(d,-4,0);
                var trial=new Shot(owner,n,from,40);
                boolean valid=d>=target.min()&&d<=target.max();
                check(impact(root.copy(),owner,trial,target,51)==(valid?(n==2?LEARN:HIT):RANGE));
                check((target.shown(from)>=target.min()&&target.shown(from)<=target.max())==valid);
            }
            check(root.equals(frozen));
            check(impact(root,owner,shot,target,51)==(n==2?LEARN:HIT));
            root=reload(root);
            check(progress(root,owner)==n+1&&progress(root,other)==-1);
            var after=root.copy();
            check(impact(root,owner,shot,target,52)==IGNORE&&root.equals(after));
            for(String key:new String[]{"hits","owner","version","extra"}){
                var bad=root.copy();
                var row=bad.getCompound(Player.PERSISTED_NBT_TAG).getCompound(KEY);
                if(key.equals("owner"))row.putUUID(key,other);else row.putInt(key,4);
                check(progress(bad,owner)==-1&&impact(bad,owner,shot,target,53)==IGNORE);
            }
        }
        check(AbbeyClaim.stamped(root,owner)&&root.getString("existing").equals("inventory"));
        check(AbbeyClaim.read(reload(claim.save(new CompoundTag()))).use(owner,root,true,11,6L,
                ()->{throw new AssertionError("second kit");})==AbbeyClaim.Result.CLAIMED);
        check(next(progress(root.copy(),owner))==null);
        var bad=root.copy();
        bad.getCompound(Player.PERSISTED_NBT_TAG).remove(AbbeyClaim.STAMP);
        check(progress(bad,owner)==-1);
        System.out.println("ABBEY_RANGE_OK checks="+assertions);
    }
}
