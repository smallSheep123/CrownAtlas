package cn.crownatlas;

import java.nio.file.Path;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import static cn.crownatlas.CreekLanding.*;
import static cn.crownatlas.HarbourSlip.*;
import static java.lang.Math.*;

/** Optional argument: region directory of a newly saved QA world.
 * Check the pre-existing survey as well as both real door-to-door courses. */
public final class CreekLandingCheck {
    private static final int[] OLD={569,60,561,75,561,175,564,235,586,270,605,280};
    private static final int[] OUT={558,72,561,85,561,175,564,235,586,270,610,282};
    private static final int[] BACK={610,282,586,270,564,235,561,175,561,85,558,72};
    private final SouthLandingCheck.Saved saved;
    private final HashSet<BlockPos> water=new HashSet<>();
    private int checks,path;
    private CreekLandingCheck(String...args){saved=args.length==0?null:new SouthLandingCheck.Saved(Path.of(args[0]));}
    private void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        checks++;
    }
    private void block(int x,int y,int z,String name){
        if(saved!=null)check(saved.at(x,y,z).equals(name),"missing "+name+" at "+x+","+y+","+z);
    }
    private void water(int x,int z,boolean course){
        if(course)check(waterway(x,z),"pad "+x+","+z);
        if(!water.add(new BlockPos(x,63,z)))return;
        var c=Atlas.at(x,z);
        check(c.bed()<=61&&c.water()&&!c.span()&&!c.road()&&!c.spur()&&!c.reserved()&&
                !buoy(x,z)&&Outflow.near(x,z)==null&&tread(x,z)==0,"bad sounding "+x+","+z);
        check(c.district()==5&&Relief.district(x>>2<<2,z>>2<<2,64)==5,"outside the swamp");
        if(saved!=null){
            for(int y=62;y<=63;y++)block(x,y,z,"water");
            for(int y=64;y<=66;y++){
                if(!course&&y==64&&saved.at(x,y,z).equals("lily_pad"))continue;
                block(x,y,z,"air");
            }
        }
    }
    private double row(int[] marks){
        double length=0;
        for(int j=2;j<marks.length;j+=2){
            int x=marks[j-2],z=marks[j-1],dx=marks[j]-x,dz=marks[j+1]-z,n=max(abs(dx),abs(dz));
            length+=hypot(dx,dz);
            for(int i=0;i<=n;i++){
                int a=x+(int)round(dx*i/(double)n),b=z+(int)round(dz*i/(double)n);
                int w=marks!=OLD&&(b<=80||a>=602)?1:2;
                for(int u=a-w;u<=a+w;u++)for(int v=b-w;v<=b+w;v++)water(u,v,marks!=OLD);
            }
        }
        return length;
    }
    private void raft(HarbourSlip d){
        var a=d.post();
        check(target(a)==d&&target(a.above(2))==d&&target(a.above(3))==null&&
                approach(d.x(),d.z())==d&&approach(d.berth().getX(),d.berth().getZ())==null,"wrong pole");
        check(patrolled(d.x(),64,d.z())&&!patrolled(d.x(),43,d.z()),"patrol");
        for(int u=-1;u<=1;u++)for(int v=-1;v<=3;v++){
            int x=d.x()+u*d.ux()+v*d.vx(),z=d.z()+u*d.uz()+v*d.vz();
            check((a.getX()>>4)==(x>>4)&&(a.getZ()>>4)==(z>>4),"split landing");
            if(v>0)water(x,z,true);
            else{
                block(x,64,z,(v==0?"dark_oak":"spruce")+"_slab/bottom");
                block(x,65,z,"air");block(x,66,z,"air");
            }
        }
        block(a.getX(),65,a.getZ(),"stripped_spruce_log");
        block(a.getX()-d.vx(),66,a.getZ()-d.vz(),d==FEN?"spruce_wall_sign/west":"spruce_wall_sign/south");
        block(a.getX(),70,a.getZ(),"lantern");
    }
    private void walkway(){
        check(track(610)==297&&track(704)==350,"missing seam");
        for(int x=610;x<=704;x++){
            int mid=track(x);
            if(x>610)check(abs(mid-track(x-1))<=(x<635?2:1),"narrow bend "+x);
            for(int z=mid-2;z<=mid+2;z++){
                int h=tread(x,z);
                var c=Atlas.at(x,z);
                if(x==699&&z==350)check(!c.road()&&h==138,"final raised board outside walk");
                if(h==0||c.road())continue;
                check(h>=130&&h<=138&&h/2>c.bed()&&!c.span()&&!c.spur()&&!c.reserved()&&
                        leaveOpen(x,z)&&patrolled(x,h/2,z),"bad board "+x+","+z);
                int n=tread(x+1,z);
                check(n==0||abs(n-h)<=1,"jump");
                int head=(h+1)/2;
                if((h&1)!=0)block(x,h/2,z,"spruce_slab/bottom");
                block(x,h/2-1,z,z==mid||x%6==0?"spruce_planks":"dark_oak_planks");
                block(x,head,z,"air");block(x,head+1,z,"air");
                path++;
            }
        }
        for(int z=349;z<=351;z++){
            var c=Atlas.at(705,z);
            check(c.road()&&c.route()==Routes.BOARD&&c.span()&&c.y()==68&&!c.step(),"no boardwalk "+z);
        }
        for(int x=623;x<=627;x++)for(int z=289;z<=293;z++)water(x,z,true);
        block(612,65,292,"barrel");block(612,66,292,"spruce_wall_sign/west");
        block(700,70,352,"stripped_spruce_log");block(551,70,59,"stripped_spruce_log");
        block(553,64,73,"dark_oak_planks");
        block(701,70,352,"spruce_wall_sign/east");block(551,70,58,"spruce_wall_sign/north");
    }
    public static void main(String...args){
        var t=new CreekLandingCheck(args);
        t.raft(FEN);t.raft(HUT);t.walkway();
        double out=t.row(OUT),back=t.row(BACK),old=t.row(OLD);
        t.check(round(out)==232&&abs(out-back)<1.e-8&&round(old)==240&&t.path>=285,"short course");
        System.out.println("FEN_CREEK_OK rows="+round(out+back)+" old="+round(old)+" wet="+t.water.size()+
                " path="+t.path+" checks="+t.checks+" survey="+(args.length==0?"plan":"saved"));
    }
}
