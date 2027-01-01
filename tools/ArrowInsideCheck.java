package cn.crownatlas;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Pure geometry. No level, actors, tickets or damage simulation. */
public final class ArrowInsideCheck {
    private static int checks;
    private static void check(boolean ok,String what){
        if(!ok)throw new AssertionError(what);
        checks++;
    }
    private static AABB soldier(double x,double z){
        return new AABB(x-.3F,78.5,z-.3F,x+.3F,78.5+1.83F,z+.3F);
    }
    public static void main(String[] args){
        // Screen148d. The moving footman stepped into the padded box between samples.
        var previous=new Vec3(1038.4016256067455,80.03326964595354,39.678728162011545);
        var origin=new Vec3(1036.7276418749907,79.63836613145344,39.29361331557447);
        var end=new Vec3(1035.0703979645891,79.19741164758719,38.912349613929024);
        var before=soldier(1036.036346565494,39.165700545888676);
        var after=soldier(1036.2224648493802,39.12551531241842);
        check(RoadArcher.contact(before,previous,origin).isEmpty(),"no early hit");
        check(after.inflate(.3F).contains(origin)&&!after.contains(origin),"stepped into margin");
        check(after.inflate(.3F).clip(origin,end).isEmpty(),"entry-only clip misses");
        var actual=after.clip(origin,end);
        check(actual.isPresent()&&RoadArcher.contact(after,origin,end).equals(actual),"true body crossing");
        check(RoadArcher.contact(after,origin,origin.lerp(end,.08)).isEmpty(),"wall before body");
        var shortened=RoadArcher.contact(after,origin,origin.lerp(end,.16));
        check(shortened.orElseThrow().distanceToSqr(actual.orElseThrow())<1e-18,"wall after body");
        check(RoadArcher.contact(after,origin,previous).isEmpty(),"moving away in padding");
        check(RoadArcher.contact(after,origin,origin.add(0,0,2)).isEmpty(),"sideways near miss");
        check(RoadArcher.contact(after,origin,origin).isEmpty(),"empty segment");

        var box=new AABB(-1,-1,-1,1,1,1);
        for(var axis:new Vec3[]{new Vec3(1,0,0),new Vec3(0,1,0),new Vec3(0,0,1)}){
            for(int sign:new int[]{-1,1}){
                var start=axis.scale(1.2*sign);
                var far=axis.scale(-3*sign);
                check(RoadArcher.contact(box,start,far).equals(box.clip(start,far)),"both directions");
                check(RoadArcher.contact(box,start,start.scale(2)).isEmpty(),"no outward graze");
                check(RoadArcher.contact(box,Vec3.ZERO,far).orElseThrow().equals(Vec3.ZERO),"body overlap");
                check(RoadArcher.contact(box,Vec3.ZERO,Vec3.ZERO).isEmpty(),"stationary inside");
                check(RoadArcher.contact(box,far,start).equals(box.inflate(.3F).clip(far,start)),"normal entry");
            }
        }
        // Outside the entry box every ordinary clip, including grazing contacts, is unchanged.
        for(int y=-160;y<=160;y++)for(int z=-160;z<=160;z+=5){
            var a=new Vec3(3,y/100.,z/100.);
            var b=a.add(-5,-.5,.25);
            check(RoadArcher.contact(box,a,b).equals(box.inflate(.3F).clip(a,b)),"ordinary sweep");
        }
        System.out.println("ARROW_INSIDE_OK checks="+checks+" entry="+actual.orElseThrow());
    }
}
