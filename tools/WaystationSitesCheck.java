package cn.crownatlas;

import java.util.*;
import static cn.crownatlas.Routes.DX;
import static cn.crownatlas.Routes.DZ;
import static cn.crownatlas.WaystationSites.*;
import static java.lang.Math.*;

/** Exercise every clerk, every fallback and the standing space facing it.
 * No chunk generation. SettlementPlan is used only in this offline audit. */
public final class WaystationSitesCheck {
    private static int checks,addresses,cities,graded;
    private static void check(boolean ok,Object why){
        if(!ok)throw new AssertionError(why);
        ++checks;
    }
    // At x+.5,z+.5 a .62-wide sole intersects all four quarter-width
    // columns. Its top is the highest corner of the SlopingStreet profile.
    private static int half(Atlas.Cell c){return 2*c.y()+(c.grade()>=.5?1:0);}
    private static double height(int x,int z){
        var c=Atlas.at(x,z);
        if(!c.road())return c.y()+1;
        int top=half(c),least=2;
        for(int dx:new int[]{-1,1})for(int dz:new int[]{-1,1}){
            int drop=0;
            double low=c.grade(),high=c.grade();
            boolean equal=true;
            for(var n:new Atlas.Cell[]{Atlas.at(x+dx,z),Atlas.at(x,z+dz),Atlas.at(x+dx,z+dz)}){
                int difference=n.span()||n.quay()||n.water()?2:half(n)-top;
                if(difference==-1)drop=2;
                if(difference!=0)equal=false;
                low=min(low,n.grade());high=max(high,n.grade());
            }
            if(equal&&high-low>.001&&low-(top&1)*.5<.216)drop=1;
            least=min(least,drop);
        }
        return top*.5+1-least*.25;
    }
    private static void street(SettlementPlan plan,int x,int z){
        var t=plan.t;
        int dx=x-t.x(),dz=z-t.z();
        var c=Atlas.at(x,z);
        check(c.reserved()&&!c.water()&&!c.span()&&!c.quay()&&!c.spur(),t);
        check(c.road()||t.id()==0&&x==-4&&z>=44&&z<=48,t);
        if(t.kind()==4){
            var f=plan.forum;
            check(f.tile(dx,dz)>0&&plan.streets.street(dx,dz)>0&&!plan.streets.city.reserved(dx,dz),t);
            check(max(abs(dx-f.x),abs(dz-f.z))>2,"monument "+t);
            for(var stall:f.stands)
                check(max(abs(dx-stall[0]),abs(dz-stall[1]))>4,"counter "+t);
            for(var court:plan.streets.courts)
                check(max(abs(dx-court.x()),abs(dz-court.z()))>18,"court "+t);
        }else{
            // HouseGardens leaves the eleven-wide inner strip free.
            check(abs(dx)<=5,t);
        }
        for(var lot:plan.plots){
            int u=x-lot.x(),v=z-lot.z(),fx=DX[lot.face()],fz=DZ[lot.face()];
            int along=u*fx+v*fz,across=abs(u*fz-v*fx);
            check(across>lot.a()+2||abs(along)>lot.b()+2,"house "+t+" "+lot);
            check(across>2||along<lot.b()||along>lot.b()+lot.approach(),"door "+t+" "+lot);
        }
    }
    private static void office(Routes.Town t){
        var plan=SettlementPlan.get(t.id());
        if(t.kind()==4)cities++;
        var start=primary(t);
        if(t.id()==0)check(start.equals(new Spot(-3.5,83,45.5,-90)),"first desk moved");
        else check(start.x()==t.x()+3.5&&start.z()==t.z()+6.5&&start.yaw()==90,t);
        var order=new ArrayList<Spot>();
        check(locate(t,p->{order.add(p);return Double.NaN;})==null,"absent terrain "+t);
        check(order.size()==5&&new HashSet<>(order).size()==order.size(),"missing desk "+t);
        check(locate(t,p->p.y()+1)==null&&locate(t,p->p.y()+.5)==null&&
              locate(t,p->p.y()-1)==null&&locate(t,p->Double.POSITIVE_INFINITY)==null,"raised or lost floor "+t);
        for(int i=0;i<order.size();i++){
            var p=order.get(i);
            check(i!=0||start.x()==p.x()&&start.z()==p.z(),t);
            int x=(int)floor(p.x()),z=(int)floor(p.z()),front=(int)floor(p.front());
            street(plan,x,z);street(plan,front,z);
            double y=height(x,z);
            if(y!=p.y())graded++;
            check(abs(y-height(front,z))<=.501,"customer step "+t);
            check(pow(start.x()-p.x(),2)+pow(start.y()-y,2)+pow(start.z()-p.z(),2)<25,"out of range "+t);
            // Obstruct every earlier candidate. A new roof or a fence is
            // not a reason to place a clerk on top of it.
            var result=locate(t,q->p.equals(q)?y:q.y()+1);
            check(result!=null&&result.x()==p.x()&&result.z()==p.z()&&result.y()==y,t);
            addresses++;
        }
    }
    private static void station(int from,int to,int gate,int next,String key){
        var shared=CoachMotion.services(from);
        var before=List.copyOf(shared);
        var board=Waystation.Board.at(from,to);
        var local=board.here();
        check(local!=null&&local==board.rows().get(0)&&local.dir()==gate&&local.from()==from&&
                local.to()==to&&local.stop()==CoachMotion.station(from,to),"wrong driver "+from+" -> "+to);
        check(shared.equals(before)&&board.rows().size()==shared.size()&&board.rows().containsAll(shared),
                "moved or lost a public stand");
        var transfer=board.transfer();
        var hint=board.advice();
        if(next<0){
            check(transfer==null&&hint==null,"invented transfer");return;
        }
        // Sandford's public street turns south at the crossing.
        int other=from==134?(gate==Routes.W?Routes.S:Routes.W):(gate+2)%4;
        check(transfer!=null&&transfer==board.rows().get(1)&&transfer.from()==from&&transfer.to()==next&&
                transfer.dir()==other&&shared.stream().anyMatch(s->s==transfer),"wrong transfer");
        var a=local.stop();var b=transfer.stop();
        var gap=hypot(a.x()-b.x(),a.z()-b.z());
        check(gap>150&&gap<510&&DX[gate]*(a.x()-b.x())+DZ[gate]*(a.z()-b.z())>100,"bad guide "+gap);
        var expected=key.equals("coach.relay")?Waystation.msg(key,Waystation.msg("roads."+RegionalRoads.direction(other)),
                Waystation.coachName(next),Waystation.fare(from,next)):from==1?Waystation.msg(key):Waystation.msg(key,Waystation.town(next));
        check(hint!=null&&hint.equals(expected),"wrong transfer advice "+from+" -> "+to);
        System.out.printf("WAYSTATION_CHANGE from=%d here=%d gate=%d next=%d other=%d metres=%.2f%n",
                from,to,gate,next,transfer.dir(),gap);
    }
    private static void coaches(){
        station(1,0,Routes.S,2,"coach.nextNorth");station(1,2,Routes.N,0,"coach.nextSouth");
        station(5,0,Routes.E,78,"coach.crossWest");station(5,78,Routes.W,0,"coach.crossEast");
        station(0,1,Routes.N,-1,null);station(0,5,Routes.W,-1,null);
        station(0,3,Routes.E,-1,null);station(158,3,Routes.W,-1,null);
        station(3,0,Routes.W,158,"coach.changeReed");station(3,158,Routes.E,0,"coach.changeReed");
        check(Waystation.fare(0,3)==1&&Waystation.fare(3,0)==1&&Waystation.fare(3,158)==2&&
                Waystation.fare(158,3)==2&&Waystation.fare(0,158)==0,"east fare and no direct shortcut");
        station(2,1,Routes.S,-1,null);station(78,5,Routes.E,-1,null);
        station(107,115,Routes.E,-1,null);station(136,135,Routes.N,-1,null);
        station(115,107,Routes.W,123,"coach.relay");station(115,123,Routes.E,107,"coach.relay");
        check(Waystation.fare(107,115)==4&&Waystation.fare(115,107)==4&&
                Waystation.coachName(107).equals(Waystation.msg("coach.spindleQuay"))&&
                !Waystation.coachName(107).equals(Waystation.town(107))&&
                Waystation.coachName(115).equals(Waystation.town(115)),"Spindle landing or fare");
        station(123,115,Routes.W,134,"coach.relay");station(123,134,Routes.E,115,"coach.relay");
        station(134,123,Routes.W,135,"coach.relay");station(134,135,Routes.S,123,"coach.relay");
        station(135,134,Routes.N,136,"coach.relay");station(135,136,Routes.S,134,"coach.relay");
        check(Waystation.fare(115,123)==3&&Waystation.fare(123,115)==3&&
                Waystation.fare(135,136)==3&&Waystation.fare(136,135)==3,"two separate local returns");
        check(Waystation.fare(123,134)==3&&Waystation.fare(134,123)==3&&
                Waystation.fare(134,135)==4&&Waystation.fare(135,134)==4,"separate relay fares");
        for(int from:new int[]{123,135}){
            var total=Waystation.Board.at(from,134).onward();
            check(Waystation.msg("coach.via",7,Waystation.town(134),Waystation.town(from==123?135:123)).equals(total)
                    &&Waystation.Board.at(134,from).onward()==null,"show the onward cost before Sandford");
        }
        int[] towns={107,115,123,134,135,136};
        for(int i=0;i<towns.length;i++)for(int j=0;j<towns.length;j++)if(Math.abs(i-j)!=1)
            check(Waystation.fare(towns[i],towns[j])==0&&Waystation.Board.at(towns[i],towns[j]).here()==null,
                    "no through ticket");
        for(var t:Atlas.graph.towns){
            var seller=Waystation.Board.at(t.id(),-1);
            check(seller.here()==null&&seller.transfer()==null&&seller.advice()==null&&seller.onward()==null&&
                    seller.rows().equals(CoachMotion.services(t.id())),"map seller claimed a stand "+t);
        }
        for(int id:new int[]{1,3,5,123,134,135})check(Waystation.Board.at(id,77).here()==null&&
                Waystation.Board.at(id,77).transfer()==null,"unknown coach filled in");
    }
    public static void main(String... args){
        coaches();
        var badOldFallback=new HashSet<Integer>();
        for(var t:Atlas.graph.towns){
            office(t);
            if(t.kind()==4&&SettlementPlan.get(t.id()).forum.tile(3,2)==CityForum.ISLAND)
                badOldFallback.add(t.id());
        }
        check(badOldFallback.equals(Set.of(37,135)),"unrecognised central island change");
        check(Atlas.graph.towns.size()==168&&cities==24&&addresses==840,"coverage");
        System.out.printf("WAYSTATION_SITES_OK towns=168 cities=%d slots=%d graded=%d checks=%d%n",
                cities,addresses,graded,checks);
    }
}
