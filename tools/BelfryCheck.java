package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.Belfry.*;
import static cn.crownatlas.BelfrySeal.*;
import static cn.crownatlas.BelfrySeal.Reply.*;

/** No world or player fixtures. Exercise both physical orientations, damaged
 * rows, inventory failure and either side of an interrupted save. */
public final class BelfryCheck {
    private static final UUID ONE=new UUID(5,1),TWO=new UUID(8,1);
    private static final String DATA=Player.PERSISTED_NBT_TAG;
    private static final BooleanSupplier NO=()->{throw new AssertionError("unexpected handover");};
    private static int n;
    private static void check(boolean ok){if(!ok)throw new AssertionError("belfry #"+n);n++;}
    private static CompoundTag disk(CompoundTag t)throws Exception{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(t,bytes);
        return NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray()));
    }
    private static void locked(CompoundTag bad){
        var b=read(bad);
        check(b.locked()&&b.claimant()==null&&b.echo()==0&&b.ring(3)==LOCKED&&!b.isDirty());
        check(b.press(1,ONE,new CompoundTag(),NO)==LOCKED&&b.save(new CompoundTag()).equals(bad));
    }
    private static void exercise(int side,long seed)throws Exception{
        var empty=new BelfrySeal();
        var stash=new CompoundTag();stash.putString("old","persistent");
        var bag=new CompoundTag();bag.put(DATA,stash);
        check(empty.echo()==0&&empty.claimant()==null&&empty.press(side,ONE,bag,NO)==SILENT);
        check(empty.press(0,ONE,bag,NO)==LOCKED&&!empty.isDirty()&&!marked(bag,ONE));
        check(empty.ring(seed)==ECHO&&empty.isDirty()&&empty.echo()==side);
        var row=disk(empty.save(new CompoundTag()));
        var state=read(row);
        check(!state.locked()&&!state.isDirty()&&state.echo()==side&&state.claimant()==null);
        check(state.ring(seed^1)==ECHO&&state.echo()==side&&!state.isDirty());
        check(state.press(-side,ONE,bag,NO)==DULL&&!marked(bag,ONE));
        check(state.press(side,ONE,bag,()->false)==FULL&&!state.isDirty()&&state.echo()==side);
        int[] grants={0};
        check(state.press(side,ONE,bag,()->{
            check(state.press(side,TWO,new CompoundTag(),NO)==LOCKED&&state.ring(seed)==LOCKED);
            grants[0]++;return true;
        })==OPEN);
        check(state.echo()==0&&state.isDirty()&&ONE.equals(state.claimant())&&grants[0]==1&&marked(bag,ONE));
        var who=disk(bag);
        check(who.getCompound(DATA).getString("old").equals("persistent")&&!marked(who,TWO));
        var taken=disk(state.save(new CompoundTag()));
        for(var tested:new BelfrySeal[]{state,read(taken),read(row),new BelfrySeal()}){
            check(tested.press(side,ONE,who,NO)==EMPTY&&ONE.equals(tested.claimant()));
            check(tested.press(-side,TWO,new CompoundTag(),NO)==EMPTY&&tested.ring(seed)==EMPTY);
            check(read(tested.save(new CompoundTag())).echo()==0);
        }
        check(read(taken).press(side,ONE,new CompoundTag(),NO)==EMPTY);
        check(read(row).press(side,TWO,who,NO)==LOCKED);
        var corrupt=who.copy();corrupt.putInt(DATA,1);
        check(read(row).press(side,ONE,corrupt,NO)==LOCKED);
        corrupt=who.copy();corrupt.getCompound(DATA).putString(STAMP,"bad");
        check(read(row).press(side,ONE,corrupt,NO)==LOCKED);
        for(String key:new String[]{"taken","echo","opened","version"}){
            var partial=taken.copy();partial.remove(key);locked(partial);
        }
        var partial=row.copy();partial.putInt("version",2);locked(partial);
        partial=row.copy();partial.putInt("echo",0);locked(partial);
        partial=row.copy();partial.putInt("echo",2);locked(partial);
        partial=row.copy();partial.putString("echo","1");locked(partial);
        partial=row.copy();partial.putBoolean("opened",true);locked(partial);
        partial=taken.copy();partial.putUUID("taken",new UUID(0,0));locked(partial);
        partial=taken.copy();partial.putInt("new",1);locked(partial);
    }
    private static void place(){
        var site=Atlas.graph.places.stream().filter(s->s.x()==-307&&s.z()==6).findFirst().orElseThrow();
        check(site.kind()==8&&site.turn()==0&&WaysidePlan.kind(site)==WaysidePlan.Kind.ORIGINAL);
        var sign=SpurSurvey.of(site);var y=Atlas.at(site.x(),site.z()).y();
        check(sign.mark()==SpurSurvey.Mark.RUIN&&sign.x()==FLAG.getX()&&sign.z()+1==FLAG.getZ());
        check(y==82&&Atlas.at(sign.x(),sign.z()).y()+8==FLAG.getY());
        check(Atlas.at(site.footX(),site.footZ()).road()&&site.footX()==-304&&site.footZ()==45);
        var tower=new BlockPos(site.x()-11,y,site.z()+2);
        check(RUNG.equals(tower.north(3).above(2))&&BELL.equals(tower.above(20))&&LIP.equals(tower.above(19)));
        var vault=new BlockPos(site.x()+2,y-6,site.z()-8);
        check(WEST.equals(vault.west(2).north(2).above(2))&&EAST.equals(vault.east(2).north(2).above(2)));
        check(WINDOW.equals(vault.north(4).above(3)));
        var at=Vec3.atBottomCenterOf(vault.above());
        check(chamber(at)&&!chamber(at.add(0,6,0))&&!deck(at));
        check(!deck(at.add(0,23,0))&&deck(Vec3.atBottomCenterOf(tower.north(2).above(18))));
        check(WEST.closerToCenterThan(at,4.5)&&EAST.closerToCenterThan(at,4.5));
        for(int i=0;i<=16;i++)check(!deck(Vec3.atBottomCenterOf(tower.north(3).above(i))));
    }
    public static void main(String[] args)throws Exception{
        place();exercise(-1,0);exercise(1,1);locked(new CompoundTag());
        check(missing(Path.of("tools/BelfryCheck.java")).locked());
        check(!missing(Path.of("tools/belfry-missing-"+UUID.randomUUID())).locked());
        System.out.println("BELFRY_RULES_OK checks="+n+" west=true east=true broken=23 old=true unique=true");
    }
}
