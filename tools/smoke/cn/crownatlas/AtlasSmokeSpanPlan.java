package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import static java.lang.Math.*;

/** Sail the short leg beside White Sail in full. Only skip the long,
 * uneventful portions and always witness each island while under way. */
record AtlasSmokeSpanPlan(boolean back) {
    FirstStop preset(){return back?FirstStop.SOUTHBAY:FirstStop.WHITEPORT;}
    int last(){return LakeSpanCourse.last(back);}
    int mark(int i){return LakeSpanCourse.mark(back,i);}
    int sight(int i){return LakeSpanCourse.sight(back,i);}
    String name(int i){return switch(sight(i)){case 0->"fort";case 1->"willow";default->"reeds";};}
    LakeCourse.Pose at(int n){return LakeSpanCourse.at(back,n);}
    // i indexes the three rests, not the three landmarks.
    int hold(int i){return back&&i==0?112:mark(i-(back?1:0))+185;}
    int wake(int i){return !back&&i==2?last()-360:mark(i+(back?0:1))-240;}
    boolean before(int leg){return back?leg<3:leg>0;}
    int rest(int leg){return back?leg:leg-1;}
    String prefix(){return back?"regional_span_back_":"regional_span_out_";}
    List<String> shots(){
        var names=new ArrayList<>(List.of("pier","cast"));
        for(int leg=0;leg<=3;leg++){
            if(before(leg)){
                int n=rest(leg)+1;
                names.add("bunk"+n);names.add("wake"+n);
                if(n==1)names.add("login");
            }
            if(leg<3)names.add(name(leg));
        }
        names.addAll(List.of("approach","land","transfer","board"));
        return names.stream().map(k->prefix()+k).toList();
    }

    // Use the real collision strips for both walks, including late key
    // delivery. No client, NBT or world loading required.
    public static void main(String... ignored){
        var floor=new DeckFloor();
        for(boolean back:new boolean[]{false,true}){
            var a=new AtlasSmokeSpanPlan(back);
            int elapsed=0,steps=0;
            if(a.shots().size()!=16)throw new AssertionError("missing evidence");
            for(int i=0;i<3;i++){
                int start=a.hold(i),end=a.wake(i);
                if(start<80||end-start-15<900||i>0&&a.wake(i-1)>=start)
                    throw new AssertionError("bad pause "+i);
                for(int j=0;j<3;j++)if(a.mark(j)>=start&&a.mark(j)<=end)
                    throw new AssertionError("skipped "+a.name(j));
                elapsed+=end-start;
                for(int k=0;k<=16;k++){
                    var f=a.at(k==16?end:start+k).frame();
                    for(int v=0;v<=67;v++){
                        double d=v/67.,u=-2.1-.6*d,w=-6.65*d,x=f.wx(u,w),z=f.wz(u,w);
                        if(!f.covers(x,z,-.36)||!floor.slice(f,(int)round(z-f.z()))||x<floor.minX||x>floor.maxX||
                                v==67&&!BerthPassage.berth(f.u(x,z),f.v(x,z)))throw new AssertionError("bunk walk "+i+" "+k);
                        steps++;
                    }
                }
                var s=a.at(a.mark(i));
                System.out.printf(Locale.ROOT,"SPAN_PLAN back=%b mark=%s tick=%d x=%.2f z=%.2f pause=%d..%d%n",
                        back,a.name(i),a.mark(i),s.x(),s.z(),start,end);
            }
            System.out.printf("SPAN_PLAN_OK back=%b last=%d elapsed=%d physical=%d steps=%d shots=%d%n",
                    back,a.last(),elapsed,a.last()-elapsed,steps,a.shots().size());
        }
    }
}
