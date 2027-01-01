package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.entity.player.Player;
import static cn.crownatlas.AbbeyClaim.*;
import static cn.crownatlas.AbbeyClaim.Result.*;
import static cn.crownatlas.AbbeyTrail.*;
import static java.lang.Math.*;

/** No registry boot. Exercise the actual cliff field and both persistent
 * receipts with a handover counter in place of a running server inventory. */
public final class AbbeyBowCheck {
    private static final UUID PLAYER=new UUID(12,14);
    private static void expect(boolean b){if(!b)throw new AssertionError();}
    private static CompoundTag disk(CompoundTag root)throws Exception{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(root,bytes);
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
    }
    private static void checkLocked(CompoundTag damaged)throws Exception{
        var current=read(disk(damaged));
        expect(current.locked()&&damaged.equals(current.save(new CompoundTag())));
        expect(current.use(PLAYER,new CompoundTag(),true,81,70L,()->true)==LOCKED);
    }
    private static void receipts()throws Exception{
        var bag=new CompoundTag();
        var data=new AbbeyClaim();
        int[] gifts={0};
        java.util.function.BooleanSupplier hand=()->{gifts[0]++;return true;};
        expect(data.use(PLAYER,bag,true,75,null,hand)==TAKE);
        expect(data.use(PLAYER,bag,false,75,null,hand)==INSPECT);
        for(long t:new long[]{74,75,276,Long.MAX_VALUE})
            expect(data.use(PLAYER,bag,true,t,75L,hand)==TAKE);
        expect(data.use(PLAYER,bag,true,275,75L,()->false)==FULL);
        expect(gifts[0]==0&&!data.isDirty()&&bag.isEmpty()&&data.owner()==null);
        expect(data.use(PLAYER,bag,true,81,75L,()->{
            expect(data.use(PLAYER,bag,true,81,75L,hand)==LOCKED);
            return hand.getAsBoolean();
        })==FOUND);
        expect(data.isDirty()&&PLAYER.equals(data.owner())&&stamped(bag,PLAYER));
        var file=disk(data.save(new CompoundTag()));
        var saved=disk(bag);
        var loaded=read(file);
        expect(!loaded.locked()&&PLAYER.equals(loaded.owner()));
        for(var old:new AbbeyClaim[]{data,loaded,new AbbeyClaim()}){
            expect(old.use(PLAYER,saved,true,91,89L,hand)==CLAIMED);
            expect(old.use(PLAYER,new CompoundTag(),true,91,89L,hand)==CLAIMED);
            expect(old.use(new UUID(7,8),new CompoundTag(),false,91,null,hand)==CLAIMED);
        }
        var bad=saved.copy();bad.getCompound(Player.PERSISTED_NBT_TAG).putString(STAMP,"broken");
        expect(new AbbeyClaim().use(PLAYER,bad,true,91,89L,hand)==LOCKED);
        bad.putInt(Player.PERSISTED_NBT_TAG,0);
        expect(new AbbeyClaim().use(PLAYER,bad,true,91,89L,hand)==LOCKED);
        expect(gifts[0]==1);
        bad=file.copy();bad.remove("who");checkLocked(bad);
        bad=file.copy();bad.putUUID("who",new UUID(0,0));checkLocked(bad);
        bad=file.copy();bad.putString("who",PLAYER.toString());checkLocked(bad);
        bad=file.copy();bad.putInt("version",2);checkLocked(bad);
        bad=file.copy();bad.putByte("version",(byte)1);checkLocked(bad);
        bad=file.copy();bad.putBoolean("extra",false);checkLocked(bad);
        checkLocked(new CompoundTag());
    }
    private static void visible(BlockPos eye,BlockPos post){
        double dx=post.getX()-eye.getX(),dz=post.getZ()-eye.getZ();
        int steps=(int)ceil(10*hypot(dx,dz));
        expect(steps<760);
        for(int k=1;k<steps;k++){
            double p=(double)k/steps;
            int x=eye.getX()+(int)round(p*dx),z=eye.getZ()+(int)round(p*dz);
            double y=eye.getY()+1.62+p*(post.getY()+4-eye.getY()-1.62);
            expect(Atlas.at(x,z).y()+1<y);
        }
    }
    private static void sites(){
        var place=Atlas.graph.places.stream().filter(p->p.x()==11691&&p.z()==8307).findFirst().orElseThrow();
        expect(WaysidePlan.kind(place)==WaysidePlan.Kind.ABBEY&&place.turn()==3);
        var spur=SpurSurvey.of(place);
        expect(spur.x()==11722&&spur.z()==8297&&spur.mark()==SpurSurvey.Mark.RUIN);
        for(var a:new BlockPos[]{WINDOW,RIDGE,RACK}){
            expect(Atlas.at(a.getX(),a.getZ()).y()==a.getY()-1);
            expect(part(a)==a&&part(a.below(2))==a&&part(a.below(3))==null);
            for(int x=-4;x<=4;x++)for(int z=-4;z<=4;z++)for(int y=-2;y<10;y++){
                var p=a.offset(x,y,z);
                if(part(p)==a)expect(p.getX()>>4==a.getX()>>4&&p.getZ()>>4==a.getZ()>>4);
            }
        }
        expect(part(RACK.east(4))==null&&part(WINDOW.south(2))==null);
        double x=RACK.getX(),z=RACK.getZ();
        double road=sqrt(Atlas.graph.legs.stream().mapToDouble(r->r.distanceSq(x,z,r.factor(x,z))).min().orElseThrow());
        expect(road>140&&road<152);
        int y=75;
        for(int a=11665;a>=11580;a--){
            var c=Atlas.at(a,8310);
            expect(!c.water()&&abs(c.y()+1-y)<=1&&!c.road());
            y=c.y()+1;
        }
        expect(y==98);
        visible(new BlockPos(11693,75,8284),RIDGE);
        visible(new BlockPos(11635,92,8310),RACK.north(2));
    }
    public static void main(String[] args)throws Exception{
        sites();receipts();
        System.out.println("ABBEY_BOW_CHECK spur=ruin approach=west receipts=2 handovers=1 locked=7");
    }
}
