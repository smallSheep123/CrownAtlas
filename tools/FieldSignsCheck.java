package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.FieldSigns.*;

/** The hunter's arrows, learned skill and all other player data must remain independent. */
public final class FieldSignsCheck {
    private static final String KEY="crownatlas:read_tracks", RECEIPT="crownatlas:grey_arrows";
    private static final String DATA=Player.PERSISTED_NBT_TAG;
    private static final UUID OWNER=new UUID(10,20), OTHER=new UUID(98,51);
    private static int checks, saves;
    private static void check(boolean ok, String message) {
        checks++;
        if (!ok) throw new AssertionError(message);
    }
    private static CompoundTag reload(CompoundTag tag) throws IOException {
        var buf=new ByteArrayOutputStream();
        NbtIo.writeCompressed(tag,buf);
        var back=NbtIo.readCompressed(new ByteArrayInputStream(buf.toByteArray()));
        saves++;
        check(tag.equals(back),"compressed round trip");
        return back;
    }
    private static void locked(CompoundTag root) throws IOException {
        var original=reload(root);
        for (var who:new UUID[]{OWNER,OTHER}) {
            check(!learned(root,who),"accepted invalid lesson");
            check(!learn(root,who),"claimed over unknown data");
            check(original.equals(root),"modified unknown data");
        }
    }
    private static void attention() {
        var eye=new Vec3(0,4,0);
        var down=new Vec3(0,-1,0);
        check(aimed(eye,down,Vec3.ZERO),"four block limit");
        check(!aimed(eye,down,new Vec3(0,-.000001,0)),"remote sign");
        check(aimed(eye,down,new Vec3(.4,1,0)),"lateral edge");
        check(!aimed(eye,down,new Vec3(Math.nextUp(.4),1,0)),"outside reticle");
        check(!aimed(eye,down,eye),"same point");
        check(!aimed(eye,down,new Vec3(0,5,0)),"behind");
        check(!aimed(eye,new Vec3(1,0,0),new Vec3(2,4,0)),"horizontal ray");
        check(!aimed(eye,new Vec3(0,1,0),new Vec3(0,6,0)),"looking up");
        for (var bad:new Vec3[]{null,new Vec3(-1,Double.NaN,0),new Vec3(0,0,Double.POSITIVE_INFINITY)}) {
            check(!aimed(bad,down,Vec3.ZERO) && !aimed(eye,bad,Vec3.ZERO) && !aimed(eye,down,bad),"bad ray");
        }
        var foot=new GroundTrail.Foot(89.5,84,5.5);
        var mark=new GroundTrail.Print(OTHER,890,foot,GroundTrail.Heading.SE);
        var seen=Report.observe(null,OWNER,mark,910);
        check(seen!=null && seen.made()==890 && seen.examined()==910 && seen.heading()==GroundTrail.Heading.SE,
                "observation must keep both ticks");
        check(Report.observe(seen,OWNER,mark,1400)==seen,"re-reading refreshed a clue");
        check(Report.observe(null,OWNER,mark,889)==null,"future");
        check(Report.observe(null,OTHER,mark,911)==null,"own tracks");
        check(Report.observe(null,null,mark,911)==null && Report.observe(null,OWNER,null,911)==null,"unknown");
        var newer=new GroundTrail.Print(OTHER,900,foot,GroundTrail.Heading.N);
        check(Report.observe(seen,OWNER,newer,909)==seen,"clock went back");
        check(Report.observe(seen,new UUID(1,1),newer,912)==seen,"wrong owner");
        var next=Report.observe(seen,OWNER,newer,912);
        check(next.made()==900 && next.examined()==912 && next.heading()==GroundTrail.Heading.N,"new print");
        check(Report.observe(next,OWNER,mark,999)==next,"older sighting displaced result");
    }

    public static void main(String[] args) throws IOException {
        GroundTrailCheck.main(args);
        attention();
        for (boolean paid:new boolean[]{false,true}) {
            var data=new CompoundTag();
            data.putInt("other",22);
            if(paid)data.putBoolean(RECEIPT,true);
            var player=new CompoundTag();
            player.put(DATA,data);
            var before=player.copy();
            check(!learned(player,OWNER)&&before.equals(player),"learn on query");
            check(learn(player,OWNER) && !learn(player,OWNER),"repeated training");
            var back=reload(player);
            check(learned(back,OWNER)&&!learned(back,OTHER),"wrong ownership");
            check(!learn(back,OTHER)&&!learn(back,OWNER)&&back.equals(player),"reclaim on load");
            var keep=back.getCompound(DATA);
            keep.remove(KEY);
            check(before.equals(back),"other player state changed");
            for(int i=0;i<9;i++) {
                var damaged=player.copy();
                var outer=damaged.getCompound(DATA);
                var skill=outer.getCompound(KEY);
                switch (i) {
                    case 0 -> skill.putInt("version",2);
                    case 1 -> skill.remove("version");
                    case 2 -> skill.putLong("version",1);
                    case 3 -> skill.putUUID("owner",new UUID(0,0));
                    case 4 -> skill.putIntArray("owner",new int[]{1,2,3});
                    case 5 -> skill.putString("extra","preserve");
                    case 6 -> skill.remove("owner");
                    case 7 -> outer.putBoolean(KEY,true);
                    case 8 -> damaged.putString(DATA,"foreign data");
                    default -> throw new AssertionError();
                }
                locked(damaged);
            }
        }
        var empty=new CompoundTag();
        for(var bad:new UUID[]{null,new UUID(0,0)}) {
            check(!learned(empty,bad)&&!learn(empty,bad)&&empty.isEmpty(),"nil player");
        }
        check(!learned(null,OWNER)&&!learn(null,OWNER),"null root");
        check(learn(empty,OWNER) && learned(reload(empty),OWNER),"fresh player");
        check(!empty.getCompound(DATA).contains(RECEIPT),"training grants no arrows");
        System.out.println("FieldSignsCheck "+checks+" checks, "+saves+" compressed round trips");
    }
}
