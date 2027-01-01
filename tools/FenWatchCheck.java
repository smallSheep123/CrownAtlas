package cn.crownatlas;

import java.nio.file.Path;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import static cn.crownatlas.HarbourSlip.*;
import static java.lang.Math.*;

/** Walk both sill passages in the real terrain plan. An optional QA region
 * directory checks the actual top water block, overhead, arches and tower. */
public final class FenWatchCheck {
    private static final int[] IN={558,72,561,85,561,175,562,211,554,235,550,242,549,244,534,267,520,292,520,318,514,342,513,360};
    private static final int[] OUT={513,360,515,338,531,316,531,294,544,278,566,272,586,270,610,282};
    private final HashSet<BlockPos> cells=new HashSet<>();
    private final SouthLandingCheck.Saved saved;
    private int checks,shallow;
    private FenWatchCheck(String... args){
        saved=args.length==0?null:new SouthLandingCheck.Saved(Path.of(args[0]));
    }
    private void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);
        checks++;
    }
    private void block(int x,int y,int z,String name){
        if(saved!=null)check(saved.at(x,y,z).equals(name),"expected "+name+" at "+x+","+y+","+z);
    }
    private void water(int x,int z){
        var at=new BlockPos(x,63,z);
        if(!cells.add(at))return;
        var c=Atlas.at(x,z);
        check(c.water()&&!c.road()&&!c.span()&&!c.spur()&&!c.reserved()&&!c.quay()&&
                !CreekLanding.buoy(x,z)&&CreekLanding.tread(x,z)==0,"not open "+at);
        check(CreekLanding.waterway(x,z),"lily "+at);
        check(c.district()==5&&Outflow.near(x,z)==null,"shipping "+at);
        if(c.bed()==62)shallow++;
        block(x,63,z,"water");
        for(int y=64;y<=66;y++)block(x,y,z,"air");
    }
    private double row(int[] line,int gate){
        int gates=0;
        double distance=0;
        for(int i=2;i<line.length;i+=2){
            int a=line[i-2],b=line[i-1],dx=line[i]-a,dz=line[i+1]-b,n=max(abs(dx),abs(dz));
            distance+=hypot(dx,dz);
            for(int k=0;k<n;k++){
                int x=a+(int)round(k*dx/(double)n),z=b+(int)round(k*dz/(double)n);
                int w=z<80||z>346||x>=602?1:2;
                for(int u=-w;u<=w;u++)for(int v=-w;v<=w;v++)water(x+u,z+v);
                if(z==FenWatch.GATE){check(x==gate,"wrong arch");gates++;}
            }
        }
        check(gates==1,"missed gate");
        return distance;
    }
    private void site(){
        var dock=WATCH;var pos=dock.post();
        check(target(pos)==dock&&target(pos.above(3))==null&&approach(515,360)==dock&&
                approach(513,360)==null&&target(HUT.post())==HUT&&target(FEN.post())==FEN,"loan overlap");
        check(CreekLanding.patrolled(524,68,360)&&!CreekLanding.patrolled(524,42,360),"wrong patrol");
        check(pos.getX()>>4==FenWatch.CASK.getX()>>4&&pos.getZ()>>4==FenWatch.CASK.getZ()>>4,"split cache");
        for(int x=512;x<=514;x++)for(int z=359;z<=361;z++){
            var c=Atlas.at(x,z);
            check(c.water()&&c.bed()<=61,"berth too shallow");
            water(x,z);block(x,62,z,"water");
        }
        for(int x=515;x<=527;x++)for(int z=355;z<=365;z++){
            var c=Atlas.at(x,z);
            check(c.bed()<=64&&!c.road()&&!c.reserved()&&!c.spur()&&
                    CreekLanding.leaveOpen(x,z),"tower cut "+x+","+z);
        }
        for(int x=515;x<=524;x++){
            int h=min(136,129+max(0,x-516)),y=(h-1)/2;
            block(x,y,360,x==515?"dark_oak_slab/bottom":x==516?"spruce_slab/bottom":
                    (h&1)==1?"stone_brick_slab/bottom":x>=523?"stone_bricks":"mossy_stone_bricks");
            for(int j=1;j<=3;j++)block(x,y+j,360,"air");
        }
        block(516,66,362,"spruce_wall_sign/east");block(524,68,362,"barrel");
        block(524,69,362,"spruce_wall_sign/north");
        // At the bend, keep the 5x5 swept footprint clear of the first yellow stake.
        block(546,64,242,"stripped_dark_oak_log");block(546,65,242,"yellow_wool");block(546,66,242,"lantern");
        block(550,68,221,"yellow_wool");block(550,69,221,"lantern");
        for(int x:new int[]{520,531}){
            for(int u=x-3;u<=x+4;u++)for(int z=304;z<=306;z++)water(u,z);
            block(x,67,305,"lantern");block(x,68,305,"chain");block(x,69,305,"stone_bricks");
        }
        for(int x:new int[]{515,526,537})block(x,66,305,"stone_bricks");
    }
    public static void main(String... args){
        var t=new FenWatchCheck(args);
        t.site();
        double a=t.row(IN,520),b=t.row(OUT,531);
        t.check(a>292&&b>130&&t.shallow>150,"missing natural shallows");
        System.out.println("FEN_WATCH_OK checks="+t.checks+" cells="+t.cells.size()+" shallow="+t.shallow+
                " west="+round(a)+" east="+round(b)+" survey="+(args.length==0?"terrain":"saved"));
    }
}
