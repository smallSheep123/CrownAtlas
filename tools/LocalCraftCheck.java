package cn.crownatlas;

import java.util.*;
import static cn.crownatlas.LocalCraftPlan.*;
import static cn.crownatlas.LocalCraftPlan.Part.*;
import static java.lang.Math.*;

/** Check the real block plans without loading Minecraft or generating chunks. */
public final class LocalCraftCheck {
    private static int count;
    private static final int[][] SIDES={{1,0,0},{-1,0,0},{0,1,0},{0,-1,0},{0,0,1},{0,0,-1}};
    private static void check(boolean ok,Object why){
        if(!ok)throw new AssertionError(why);
        count++;
    }
    private static int distance(LocalCraftPlan site,int x,int z){
        return max(abs(site.x-x),abs(site.z-z));
    }
    private static void ground(LocalCraftPlan s){
        int x0=s.x&~15,z0=s.z&~15;
        check(at(x0,z0)==s,s);
        var t=Atlas.graph.towns.get(s.town);
        check(distance(s,t.x(),t.z())>=86&&distance(s,t.x(),t.z())<=95,t);
        int x=s.x(0,s.depth),z=s.z(0,s.depth);
        int dx=Routes.DX[s.face],dz=Routes.DZ[s.face];
        check(Atlas.at(x,z).dist()<Atlas.at(s.x,s.z).dist(),"yard faces away from road "+s);
        int road=0;
        while(road<16&&!Atlas.at(x+road*dx,z+road*dz).road())road++;
        check(road>=3&&road<16,"inaccessible "+s);
        for(int u=-s.width;u<=s.width;u++)for(int v=-s.depth;v<=s.depth;v++){
            x=s.x(u,v);z=s.z(u,v);
            check((x&~15)==x0&&(z&~15)==z0,"seam "+s);
            var c=Atlas.at(x,z);
            check(c.y()==s.y&&c.reserved()&&!c.spur()&&!c.road()&&!c.quay()&&!c.water()&&!c.span()&&c.dist()>=6,s);
            for(int a=-1;a<=1;a++)for(int b=-1;b<=1;b++)
                check(Atlas.at(x+a,z+b).y()==s.y,"sloping kerb "+s+" "+x+" "+z);
        }
        for(var plot:SettlementPlan.get(t.id()).plots)
            check(distance(s,plot.x(),plot.z())>max(plot.a(),plot.b())+7,plot);
        for(var m:Atlas.graph.markers)check(distance(s,m.x(),m.z())>28,m);
        for(var p:Atlas.graph.places)
            check(distance(s,p.x(),p.z())>40&&distance(s,p.footX(),p.footZ())>37,p);
        for(var stop:CoachStand.ALL)check(distance(s,stop.x(),stop.z())>16,stop);
        check(distance(s,72,-568)>24&&distance(s,96,12)>24,"hunting lodge or camp "+s);
    }
    private static int model(LocalCraftPlan s){
        var cells=s.build();
        check(cells.equals(s.build()),"non-deterministic "+s);
        int highest=0;
        var supported=new HashSet<Spot>();
        var queue=new ArrayDeque<Spot>();
        for(var e:cells.entrySet()){
            var p=e.getKey();
            check(abs(p.u())<=s.width&&abs(p.v())<=s.depth&&p.h()>0&&p.h()<=s.height,p);
            highest=max(highest,p.h());
            if(p.h()==1&&e.getValue()!=RUNG){supported.add(p);queue.add(p);}
            if(e.getValue()==LIGHT){
                var top=cells.get(new Spot(p.u(),p.h()+1,p.v()));
                check(top==JOIST||top==AXLE||top==DECK||top==GREEN||top==WHITE||top==REED,p);
            }
            if(e.getValue()==RUNG){
                var backing=cells.get(new Spot(p.u(),p.h(),p.v()+1));
                check(backing==WHITEWOOD||backing==JOIST||backing==AXLE||backing==POST||backing==BRICK||
                      backing==STONE||backing==DECK,p);
            }
        }
        check(highest==s.height&&cells.size()>70,s);
        if(s==GRANARY||s==BEACON){
            int h=s==GRANARY?3:8,u=s==GRANARY?-1:0;
            check(cells.containsKey(new Spot(u,h,-2))&&!cells.containsKey(new Spot(u,h+1,-2))&&
                  !cells.containsKey(new Spot(u,h+2,-2)),"ladder exit "+s);
        }
        while(!queue.isEmpty()){
            var p=queue.removeFirst();
            for(var d:SIDES){
                var q=new Spot(p.u()+d[0],p.h()+d[1],p.v()+d[2]);
                if(cells.containsKey(q)&&supported.add(q))queue.addLast(q);
            }
        }
        if(supported.size()!=cells.size()){
            var loose=new HashSet<>(cells.keySet());loose.removeAll(supported);
            throw new AssertionError(s+" floating "+loose);
        }
        check(cells.containsValue(LIGHT)&&switch(s){
            case GRANARY->cells.containsValue(GRAIN)&&cells.containsValue(RUSSET)&&Collections.frequency(cells.values(),BALE)==2;
            case BEACON->cells.containsValue(WHITEWOOD)&&cells.containsValue(RUNG)&&cells.containsValue(BLUE);
            case DERRICK->cells.containsValue(NET)&&cells.containsValue(CORD)&&cells.containsValue(TEAL)&&
                    Collections.frequency(cells.values(),TRAY)==9;
            case BOATSHED->cells.containsValue(KEEL)&&cells.containsValue(REED)&&cells.containsValue(GREEN);
            case SAWYER->cells.containsValue(LOG)&&cells.containsValue(CUT)&&cells.containsValue(CORD);
        },s);
        return cells.size();
    }
    public static void main(String... args){
        var towns=new HashSet<Integer>();
        int blocks=0;
        for(var site:LocalCraftPlan.values()){
            check(towns.add(site.town),"duplicate "+site);
            ground(site);
            int n=model(site);
            System.out.printf("%s %d,%d,%d blocks=%d peak=%d%n",site,site.x,site.y,site.z,n,site.y+site.height);
            blocks+=n;
        }
        check(towns.equals(Set.of(0,1,3,8,9))&&at(0,0)==null,"coverage");
        System.out.printf("LOCAL_CRAFT_OK sites=%d blocks=%d checks=%d%n",towns.size(),blocks,count);
    }
}
