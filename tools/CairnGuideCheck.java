package cn.crownatlas;

import net.minecraft.core.BlockPos;
import java.nio.file.Files;
import java.nio.file.Path;
import com.google.gson.JsonParser;
import static cn.crownatlas.CairnGuide.Change.*;
import static java.lang.Math.*;

/** Trace the physical 123 -> 134 road, including all bends to the two destinations. */
public final class CairnGuideCheck {
    private static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
    }
    private static void labels(String locale)throws java.io.IOException{
        var words=JsonParser.parseString(Files.readString(Path.of("src/main/resources/assets/crownatlas/lang/"+locale+".json"))).getAsJsonObject();
        for(String id:new String[]{"ask","tip","start","pass","stop","gate","west"}){
            var text=words.get("journey.crownatlas.cairn."+id).getAsString();
            check(!text.isBlank()&&text.contains("%1$s")==(id.equals("start")||id.equals("tip"))&&
                    text.contains("%2$s")==id.equals("start")&&!text.replace("%1$s","").replace("%2$s","").contains("%"),
                    "wrong arguments "+locale+" "+id);
        }
    }
    public static void main(String[] args)throws java.io.IOException{
        labels("zh_cn");labels("en_us");
        var trail=new ChartTrail();
        var directions=new CairnGuide(trail);
        var line=CoachMotion.services().stream().filter(CairnGuide::serves).findFirst().orElseThrow();
        var trip=CoachMotion.route(123,134);
        int x=9543,z=8926;
        check(line.from()==123&&line.to()==134&&directions.current()==null,"unexpected starting guide");
        for(var other:CoachMotion.services())if(other!=line)
            check(!CairnGuide.serves(other)&&directions.ask(other,x,z)==NONE,"offered at "+other);
        check(directions.ask(line,9303,z)==NONE&&directions.current()==null,"asked at west station");
        check(directions.ask(line,x,z)==START&&directions.ask(line,x,z)==CANCEL&&
                directions.current()==null,"repeat ask did not cancel");
        for(int i=0;i<2;i++){
            check(directions.ask(line,x,z)==START,"did not reactivate");
            directions.tick(x,i==0?z:z-20,i==0);
            directions.tick(x+10,z,false);
            check(directions.current()==null,"resumed after carriage or departure");
        }
        var wheat=RoadCharts.town(115);
        var pin=new BlockPos(wheat.x(),0,wheat.z());
        var old=trail.step(pin,x,z);
        var seed=CoachMotion.route(115,123).at(115,620);
        int sx=(int)floor(seed.x()),sz=(int)floor(seed.z());
        var parcel=trail.delivery(MarchDelivery.Kind.SEED,sx,sz);
        check(old!=null&&parcel!=null,"missing route for compatibility check");
        check(directions.ask(line,x,z)==START,"ask");
        int pass=-1,arrived=-1,first=directions.current().metres();
        check(abs(first-2228)<5,"initial bearing "+first);
        for(int i=0;i<=ceil(trip.length());i++){
            var q=trip.at(123,min(i,trip.length()));
            var change=directions.tick((int)floor(q.x()),(int)floor(q.z()),false);
            var turn=directions.current();
            if(change==GATE){arrived=i;check(turn==null&&pass>0,"premature arrival");break;}
            check(turn!=null&&turn.metres()>0,"lost the lane at "+i);
            if(change==PASS){
                check(pass<0&&hypot(q.x()-11460.5,q.z()-7999.5)<2,"missed West Pass");
                pass=i;
            }
            var ahead=trip.at(123,min(i+24,trip.length()));
            var target=turn.pointer();
            check(hypot(target.getX()+.5-ahead.x(),target.getZ()+.5-ahead.z())<2.2,
                    "left a road bend at "+i+" "+target+" expected "+ahead);
            check(turn.pastPass()==(pass>=0)&&abs(turn.metres()-((pass<0?first:trip.length())-i))<4,
                    "wrong stop or range "+i+" "+turn);
        }
        check(pass>0&&abs(trip.length()-arrived-6)<1.5,"did not arrive");
        check(directions.ask(line,x,z)==START&&new CairnGuide(trail).current()==null,"persisted into a new session");
        check(trail.step(pin,x,z)==old&&trail.delivery(MarchDelivery.Kind.SEED,sx,sz)==parcel,
                "changed saved capital or delivery directions");
        System.out.println("CAIRN_GUIDE_OK first="+first+" pass="+pass+" arrival="+arrived+" services="+CoachMotion.services().size());
    }
}
