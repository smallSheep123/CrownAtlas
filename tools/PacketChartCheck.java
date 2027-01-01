package cn.crownatlas;

import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import static cn.crownatlas.PacketChart.Stop.*;
import static java.lang.Math.*;

/** Run without a client. Public route ink is not a source of visits. */
public final class PacketChartCheck {
    private static int checks;
    private static void check(boolean ok,String message){
        checks++;
        if(!ok)throw new AssertionError(message);
    }
    private record Paper(RoadCharts roads,Set<PacketChart.Stop> visits) implements ChartScreen.Source {
        public boolean valid(){return true;}
        public boolean sailing(){return false;}
        public boolean known(int x,int z){return visits.stream().anyMatch(p->p.x==x&&p.z==z);}
        public void paint(GuiGraphics g,ChartView view){throw new AssertionError("paint");}
        public List<ChartScreen.Symbol> symbols(){return List.of();}
        public BlockPos pin(){return null;}
        public void pin(BlockPos point){throw new AssertionError("pin");}
    }
    public static void main(String...args){
        var legs=PacketChart.legs();
        check(legs.size()==5&&PacketChart.stops.equals(List.of(BAY,VINEYARD,SPINDLE,WEST,CAPE,WHITE,LAKE)),"termini");
        int dots=0;
        int[] out={4,14,5,14},back={4,14,6,12};
        for(int i=0;i<4;i++){
            var leg=legs.get(i);
            check(leg.from()==PacketChart.stops.get(i)&&leg.to()==PacketChart.stops.get(i+1)&&
                    leg.fromStop(leg.from())==out[i]&&leg.fromStop(leg.to())==back[i],"wrong packet");
            int last=i<2?(i==0?SouthCourse.last(false):SpindleCourse.last(false)):DeltaCourse.last(i==3,false);
            var path=leg.track();
            for(int j=0;j<path.size();j++){
                int tick=min(j*32,last);
                var p=i<2?(i==0?SouthCourse.at(false,tick):SpindleCourse.at(false,tick)):DeltaCourse.at(i==3,false,tick);
                check(p.x()==path.get(j).x()&&p.z()==path.get(j).z(),"interpolated shortcut");
                dots++;
            }
            var a=path.get(0);var b=path.get(path.size()-1);
            check(a.x()==leg.from().x+(leg.from()==WEST?-4.875:5.875)&&a.z()==leg.from().z+.5&&
                    b.x()==leg.to().x+(leg.to()==WEST?-4.875:5.875)&&b.z()==leg.to().z+.5,"missed actual deck");
            var reverse=i<2?(i==0?SouthCourse.at(true,0):SpindleCourse.at(true,0)):DeltaCourse.at(i==3,true,0);
            check(reverse.x()==b.x()&&reverse.z()==b.z(),"no return");
        }
        var crossing=legs.get(4);
        check(crossing.from()==WHITE&&crossing.to()==LAKE&&crossing.fromStop(WHITE)==12&&
                crossing.fromStop(LAKE)==12,"lake schedule");
        int index=0;
        for(var dot:crossing.track()){
            int t=min(index++*32,LakeSpanCourse.last(false));
            var pos=LakeSpanCourse.at(false,t);
            check(dot.x()==pos.x()&&dot.z()==pos.z(),"island route chord");
            dots++;
        }
        check(PacketChart.tip(LAKE,new Paper(RoadCharts.empty(),Set.of(LAKE))).size()==4&&
                PacketChart.tip(WHITE,new Paper(RoadCharts.empty(),Set.of(WHITE))).size()==4,"cross-lake transfer");
        var blank=new Paper(RoadCharts.empty(),Set.of());
        var atPier=new Paper(RoadCharts.empty(),Set.of(VINEYARD));
        var sheet=new Paper(RoadCharts.empty().add(BAY.town),Set.of());
        check(PacketChart.tip(VINEYARD,atPier).size()==5&&PacketChart.tip(BAY,blank).size()==2,
                "transfer or single stop");
        for(var p:PacketChart.stops){
            check(!blank.canPin(p.x,p.z)&&!p.named(blank)&&p.named(atPier)==(p==VINEYARD),"fog");
            check(p.named(sheet)==sheet.roads().lists(p.town)&&!sheet.canPin(p.x,p.z),"paper is not a visit");
            for(var l:PacketChart.tip(p,blank))
                check(!l.equals(p.title()),"undiscovered name");
        }
        check(!atPier.known(BAY.x,BAY.z)&&!atPier.known(SPINDLE.x,SPINDLE.z)&&BAY.named(sheet),"changed paper");
        check(!CAPE.named(sheet)&&CAPE.named(new Paper(RoadCharts.empty(),Set.of(CAPE))),"cape visit");
        System.out.println("PACKET_CHART_OK checks="+checks+" dots="+dots+" legs=5 docks=7");
    }
}
