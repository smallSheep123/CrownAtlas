package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.SandStalk.*;
import static cn.crownatlas.SandStalk.Response.*;
import static java.lang.Math.*;

/** Only terrain and input rules here. Sheep AI, real loot and permanence
 * are exercised from a fresh survival world in regional_abbey_stalk. */
public final class SandStalkCheck {
    private static int checks;
    private static void check(boolean v){if(!v)throw new AssertionError("stalk "+checks);checks++;}
    public static void main(String... args){
        int homes=0;
        for(int cx=716;cx<=726;cx++)for(int cz=511;cz<=521;cz++)if(birthChunk(cx,cz))homes++;
        check(homes==1&&birthChunk(721,516));
        for(var a:new BlockPos[]{ORIGIN,OTHER}){
            check(birthChunk(a.getX()>>4,a.getZ()>>4));
            var c=Atlas.at(a.getX(),a.getZ());
            check(c.y()+1==a.getY()&&!c.road()&&!c.reserved()&&!c.spur()&&!c.water());
            for(int x=-2;x<=2;x++)for(int z=0;z<2;z++)check(birthChunk((a.getX()+x)>>4,(a.getZ()+z)>>4));
        }
        check(!BowLesson.lane(Vec3.atCenterOf(SIGN))&&AbbeyTrail.part(SIGN)==null&&
                !BowLesson.lane(Vec3.atCenterOf(SIGN.north()))&&
                (SIGN.getZ()>>4)==(SIGN.north().getZ()>>4));
        for(int dx=-GRAZE;dx<=GRAZE;dx++)for(int dz=-GRAZE;dz<=GRAZE;dz++){
            var p=ORIGIN.offset(dx,0,dz);
            var c=Atlas.at(p.getX(),p.getZ());
            check(!c.road()&&!c.spur()&&!c.water()&&!c.reserved()&&
                    !BowLesson.lane(Vec3.atCenterOf(p.atY(c.y()+1)))&&p.distSqr(AbbeyTrail.RACK)>25*25);
        }
        check(reaction(22*22,false,true,false,true)==NONE);
        check(reaction(21*21,false,true,false,true)==FLEE);
        check(reaction(16*16,false,false,false,true)==WATCH);
        check(reaction(16*16,false,true,false,false)==NONE);
        check(reaction(11*11,false,true,false,false)==FLEE);
        check(reaction(6*6,false,false,false,true)==FLEE);
        check(reaction(6*6,true,false,false,true)==NONE);
        check(reaction(2*2,true,false,false,true)==FLEE);
        check(reaction(2*2,false,false,true,true)==NONE);
        check(reaction(2*2,false,false,false,false)==NONE);
        check(reaction(Double.NaN,false,true,false,true)==NONE);
        var path=new Trail();
        var a=Vec3.atBottomCenterOf(ORIGIN);
        var rider=a.add(13,1,0);
        check(!escape(a,rider,null));
        check(!escape(a,rider,a.add(0,6,0)));
        check(!escape(a,rider,a.add(-1,0,-1)));
        check(!escape(a,rider,a.add(6,1,0)));
        check(!escape(a,rider,a.add(0,0,5)));
        check(escape(a,rider,a.add(-5,1,0)));
        check(escape(a,rider,a.add(-4,-2,3)));
        path.sample(a,10);path.sample(a,40);path.sample(a.add(0,0,-.2),60);
        check(path.read(a,60,false)==null);
        path.sample(a.add(-2,0,-2),80);
        check(path.read(a,80,false).direction().equals("nw"));
        check(path.read(a.add(6,0,0),80,false)==null&&path.read(a.add(6,0,0),80,true)!=null);
        check(path.read(a,79,false)==null&&path.read(a,981,false)==null);
        for(int i=2;i<=12;i++)path.sample(a.add(-2*i,0,-2*i),80+i);
        check(path.read(a,93,true)==null);
        path.sample(a,94);
        check(path.read(a,94,true)==null);
        var s=new CompoundTag();var id=UUID.randomUUID();
        check(!marked(s,id));s.putUUID("crownatlas:sand_flock",id);
        check(marked(s.copy(),id)&&!marked(s,UUID.randomUUID()));
        System.out.println("STALK_RULES_OK chunk=721,516 animals=2 rangeClear=true tracks=8 checks="+checks);
    }
}
