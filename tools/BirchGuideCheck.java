package cn.crownatlas;

import java.util.HashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.phys.Vec3;

/** Check the existing route, ground and real WildReach block plan. No client, world or registry. */
public final class BirchGuideCheck {
    private static int checks;
    private static void check(boolean ok,Object why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static void leg(Vec3 feet,BlockPos target){
        var actual=BirchGuide.next(feet);
        check(target.equals(actual),feet+" expected "+target+" got "+actual);
        var words=(TranslatableContents)BirchGuide.bearing(feet,target).getContents();
        check(words.getKey().equals("journey.crownatlas.companion.trail."+
                (target.equals(BirchGuide.LAMP)?"roof":"cloth"))&&words.getArgs().length==2,words);
        var dir=(TranslatableContents)((Component)words.getArgs()[0]).getContents();
        double x=target.getX()+.5-feet.x,z=target.getZ()+.5-feet.z;
        check(dir.getKey().endsWith("."+CompanionBearing.octant(x,z))&&
                words.getArgs()[1].equals(Math.round(Math.hypot(x,z))),"direction and distance");
    }
    public static void main(String[] args){
        var marks=WildReach.TRAIL.stream().map(b->new BlockPos(b.x(),Atlas.at(b.x(),b.z()).y()+2,b.z())).toList();
        var map=new HashMap<BlockPos,WildReach.Part>();
        for(int x=0;x<=64;x+=16)for(int z=-576;z<=-480;z+=16)
            WildReach.draw(x,z,(u,v)->Atlas.at(u,v).y(),(a,b,c,d)->map.put(new BlockPos(a,b,c),d));
        check(marks.size()==8&&map.get(BirchGuide.LAMP)==WildReach.Part.LAMP&&
                map.get(BirchGuide.LAMP.above(2))==WildReach.Part.CLOTH&&
                map.get(BirchGuide.TABLE)==WildReach.Part.RATIONS&&
                map.get(BirchGuide.TABLE.below().north())==WildReach.Part.BENCH,"existing shelter");
        for(var m:marks)check(map.get(m)==WildReach.Part.CLOTH&&map.get(m.below())==WildReach.Part.FOOTING,m);
        // The path is also reachable by walking south with a traveller from Birchpost.
        var route=RegionalRoads.at(1,Routes.S);
        check(route.to()==0&&Atlas.at(-5,-481).road()&&Companion.meeting().equals(new Vec3(-82.5,113,-788.5)),"fork");
        double[][] line={{-4.5,-480.5},{2.5,-485.5},{6.5,-491.5},{18.5,-503.5},{26.5,-517.5},
                {36.5,-527.5},{44.5,-540.5},{53.5,-546.5},{59.5,-557.5},{68.5,-558.5},{71.5,-562.5}};
        Vec3 last=null;int furthest=0;
        for(int i=0;i<line.length;i++){
            var row=line[i];double x=row[0],z=row[1];
            var here=new Vec3(x,Atlas.at((int)Math.floor(x),(int)Math.floor(z)).y()+1,z);
            if(i<10)leg(here,i<8?marks.get(i):BirchGuide.LAMP);
            if(last!=null)for(int n=0;n<40;n++){
                var p=last.lerp(here,n/40.);
                var aim=BirchGuide.next(p);
                int j=BirchGuide.LAMP.equals(aim)?8:aim==null?-1:marks.indexOf(aim);
                check(j>=furthest&&j<=furthest+1,"reverse or skipped "+p+" -> "+aim);
                furthest=j;
            }
            last=here;
        }
        check(furthest==8,"lamp");
        for(var p:List.of(Companion.meeting(),new Vec3(0,83,64),new Vec3(2.5,103,-484),
                new Vec3(38.5,87,-527),new Vec3(65,99,-497),new Vec3(71.5,101,-570.5),new Vec3(Double.NaN,0,0)))
            check(BirchGuide.next(p)==null,p);
        check(BirchGuide.inside(new Vec3(71.5,101,-570.5))&&!BirchGuide.inside(new Vec3(71.5,103,-570.5))
                &&!BirchGuide.inside(new Vec3(71.5,101,-565.5)),"no cake hints through the roof or outside the doorway");
        for(int step:new int[]{-1,1})for(int floor=60;floor<150;floor++){
            check(StreetLifeGround.supportedStep(floor,floor+step,floor+step),"walk a bank");
            check(!StreetLifeGround.supportedStep(floor,floor+step,floor),"unrelated obstacle");
            check(!StreetLifeGround.supportedStep(floor,floor+step,Double.NaN),"other NPCs");
            check(StreetLifeGround.supportedStep(floor,floor+step*.5,Double.NaN),"normal half-block");
            check(!StreetLifeGround.supportedStep(floor,floor+step*1.5,floor+step*1.5),"fence or drop");
        }
        System.out.println("BIRCH_GUIDE_OK checks="+checks+" road=1-0 cloth=8 lamp=1 cake=1");
    }
}
