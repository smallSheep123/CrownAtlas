package cn.crownatlas;

import net.minecraft.core.BlockPos;
import java.util.UUID;
import static cn.crownatlas.MarchDelivery.*;
import static java.lang.Math.*;

/** Follow just the bearings in whole-block steps. Do not grant an extra
 * service, fare, marker, seed payment or distant chart to make the test pass. */
final class RallyRoadCheck {
    private static int checks;
    private static void check(boolean ok,String text){
        if(!ok)throw new AssertionError(text);
        checks++;
    }
    private static int follow(int start,int end,boolean delivery){
        var service=end<0?null:CoachMotion.services(start==134?134:115).stream()
                .filter(s->s.to()==end).findFirst().orElseThrow();
        var stall=PostDirections.Place.SEED.pos();
        var stop=delivery?null:CoachMotion.station(start==134?134:115,start==134?(end==123?135:123):start);
        double x=delivery?stall.getX()-2:floor(stop.x()),z=delivery?stall.getZ():floor(stop.z());
        int gx=service==null?stall.getX()-2:(int)service.stop().x(),gz=service==null?stall.getZ():(int)service.stop().z();
        boolean turn=false,square=false;
        for(int d=0;d<540;d++){
            int a=(int)round(x),b=(int)round(z);
            if(hypot(gx-x,gz-z)<5){
                check(start==134?turn:square,"skipped bend");
                return d;
            }
            BlockPos point;
            if(delivery){
                var arrow=RallyRoad.seed(a,b);
                check(arrow!=null&&arrow.next()==123&&arrow.metres()>=1573,"no delivery pointer at "+a+","+b);
                point=arrow.pointer();
            }else point=RallyRoad.turn(service,end<0?PostDirections.Place.SEED:null,a,b);
            check(point!=null,"lost the street at "+a+","+b);
            double dx=point.getX()-x,dz=point.getZ()-z,len=hypot(dx,dz);
            check(len>.5,"no forward bearing");
            if(start==134){
                check(min(abs(a-11721),abs(b-7996))<=2,"diagonal Sandford shortcut");
                turn|=hypot(a-11721,b-7996)<3;
            }else{
                check(abs(a-7567)>4||b>=8827,"walked through scales");
                square|=abs(a-7567)<=8&&b>=8827;
                var town=Atlas.graph.towns.get(115);
                int dist=abs(a-town.x());
                if(dist>12){
                    var city=CityPlan.of(town);int dir=a>town.x()?Routes.E:Routes.W;
                    int dzRoad=city.streets.offset(dir,min(city.limit,dist))*Routes.DX[dir];
                    check(abs(b-town.z()-dzRoad)<=2,"left carriageway "+a+","+b);
                }
            }
            x+=dx/len;z+=dz/len;
        }
        throw new AssertionError("bearing loops "+start+"/"+end+" at "+x+","+z);
    }
    public static void main(String[] args){
        int in=follow(107,-1,false),out=follow(107,123,true),direct=follow(107,123,false);
        follow(123,-1,false);follow(123,107,false);follow(134,135,false);follow(134,123,false);
        check(RallyRoad.turn(null,null,7390,8850)==null&&RallyRoad.seed(0,0)==null&&
                RallyRoad.turn(null,PostDirections.Place.SEED,0,0)==null,"overrode unrelated direction");
        var book=new VoyageBook();var p=UUID.randomUUID();
        book.credit(p,-2);
        int fare=Waystation.fare(115,123),next=Waystation.fare(123,134);
        check(RallyRoad.fare()==6&&fare==3&&next==3&&book.coins(p)==4,"not enough to go direct");
        var ledger=book.parcels;var k=Kind.SEED;
        var q=ledger.quote(book,p,k.stall,true,7000);
        check(q.action()==Action.TAKE&&q.ticket().pay()==7&&ledger.commit(book,p,k.stall,true,7000,q)&&
                RoadLoad.parcels(book,p)==6000&&book.coins(p)==4,"seed receipt");
        book.credit(p,-fare);
        var sale=ledger.quote(book,p,k.driver,true,13200);
        check(book.coins(p)==1&&sale.action()==Action.DELIVER&&ledger.commit(book,p,k.driver,true,13200,sale)&&
                !ledger.commit(book,p,k.driver,true,13200,sale)&&book.coins(p)==8,"handover");
        book.credit(p,-next);
        check(book.coins(p)==5&&book.coins(p)>=Waystation.fare(134,135)&&!ledger.carrying(p),"stranded at Sandford");
        System.out.println("RALLY_ROAD_OK checks="+checks+" toStall="+in+" toEast="+out+" direct="+direct+
                " silver=4,1,8,5 unassisted=true");
    }
}
