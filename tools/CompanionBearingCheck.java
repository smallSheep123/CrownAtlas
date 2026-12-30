package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.phys.Vec3;

public final class CompanionBearingCheck {
    private static int count;
    private static void check(boolean ok) {
        if(!ok) throw new AssertionError("bearing case "+count);
        count++;
    }
    private static Object[] inspect(Component note, String key, int args) {
        var body=(TranslatableContents)note.getContents();
        check(body.getKey().equals("journey.crownatlas.companion."+key));
        check(body.getArgs().length==args);
        return body.getArgs();
    }
    public static void main(String[] ignored) {
        String[] compass={"n","ne","e","se","s","sw","w","nw"};
        for(int i=0;i<360;i++){
            double a=Math.toRadians(i);
            String direction=compass[(i+22)/45%8];
            var result=inspect(CompanionBearing.note(Vec3.ZERO,
                    new Vec3(40*Math.sin(a),0,-40*Math.cos(a)),false),"far",2);
            inspect((Component)result[0],direction,0);
            check(result[1].equals(40L));
        }
        var origin=new Vec3(-82.5,113,-788.5);
        check(CompanionBearing.note(origin,null,false)==null);
        check(CompanionBearing.note(origin,new Vec3(Double.NaN,0,0),false)==null);
        inspect(CompanionBearing.note(origin,origin.add(2,2,0),false),"level",0);
        inspect(CompanionBearing.note(origin,origin.add(0,-8,0),false),"level",0);
        inspect(CompanionBearing.note(origin,origin.add(3,0,4),false),"near",1);
        inspect(CompanionBearing.note(origin,origin.add(3,0,4.01),false),"far",2);
        inspect(CompanionBearing.note(origin,origin.add(3,0,4),true),"station",1);
        var owner=new UUID(1,2);
        var tag=new Companion().save(new CompoundTag());
        check(Companion.load(tag).lastFootprint(owner)==null);
        tag.putUUID("owner",owner);
        tag.putLong("revision",1);
        var live=Companion.load(tag);
        check(live.lastFootprint(owner).equals(Companion.meeting()));
        check(live.lastFootprint(null)==null&&live.lastFootprint(new UUID(1,3))==null);
        check(!live.isDirty()&&live.save(new CompoundTag()).equals(tag));
        tag.putInt("version",99);
        check(Companion.load(tag).lastFootprint(owner)==null);
        System.out.println("Companion bearing checks "+count);
    }
}
