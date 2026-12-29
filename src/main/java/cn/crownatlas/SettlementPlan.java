package cn.crownatlas;

import java.util.*;
import static cn.crownatlas.SettlementPlan.Use.*;
import static cn.crownatlas.Routes.*;

/** Single source for the building lots, both in the generator and in the
 * traveller's directory. Directions rotate with the street plan, not the roof. */
final class SettlementPlan {
    enum Use {
        HOME("民居"), LODGE("酒馆和客房"), BAKE("面包坊"), FORGE("铁匠铺"),
        BARN("粮仓"), STABLE("马厩"), WEAVE("织坊"), HALL("议事厅"),
        MILL("风磨坊"), BELL("钟楼"), STORE("货栈"), FISH("鱼行"),
        ACADEMY("藏书院"), ARMOURY("军械库");
        final String label;
        Use(String label){this.label=label;}
    }
    enum Scale {
        VILLAGE("村落"), MARKET("小镇"), PORT("水岸镇"), BOROUGH("大镇"), CITY("城池");
        final String label;
        Scale(String label){this.label=label;}
    }
    record Plot(int x,int z,int face,Use use,int a,int b,int floors,boolean ridge,int approach,int seed){
        int doorX(){return x+DX[face]*(b+1);}
        int doorZ(){return z+DZ[face]*(b+1);}
    }
    final Town t;
    final Scale scale;
    final Tradition land;
    final int rotation,seed;
    final List<Plot> plots;
    private final ArrayList<Plot> sites=new ArrayList<>();
    final CityStreets streets;
    final CityForum forum;
    private static final java.util.concurrent.ConcurrentHashMap<Integer,SettlementPlan> index=new java.util.concurrent.ConcurrentHashMap<>();
    static SettlementPlan get(int id){return index.computeIfAbsent(id,n->new SettlementPlan(Atlas.graph.towns.get(n)));}
    static int mix(int seed,int x,int z){
        int n=seed^(x*0x45d9f3b)^(z*0x7feb352d);
        n=(n^(n>>>16))*0x27d4eb2d;
        return (n^(n>>>15))&Integer.MAX_VALUE;
    }
    private int dice(int u,int v,int by){return mix(seed,u,v)%by;}
    private SettlementPlan(Town t){
        this.t=t;
        seed=mix(t.id(),t.x(),t.z());
        land=Tradition.region(t.x(),t.z());
        rotation=t.id()==0?0:t.kind()==4?3:(t.id()+t.kind())&3;
        scale=switch(t.kind()){
            case 0->Scale.VILLAGE;case 1->Scale.BOROUGH;
            case 2->Scale.MARKET;case 3->Scale.PORT;case 4->Scale.CITY;
            default->throw new IllegalArgumentException(t.toString());
        };
        streets=scale==Scale.CITY?CityPlan.of(t).streets:null;
        forum=streets==null?null:new CityForum(streets);
        if(streets!=null)sites.addAll(streets.city.plots);
        switch(scale){
            case VILLAGE->village();
            case MARKET->market();
            case PORT,BOROUGH->town();
        }
        plots=List.copyOf(sites);
        sites.clear();
    }
    private void village(){
        boolean green=t.id()==0;
        boolean mill=green||land==Tradition.GRAIN||dice(2,6,4)==0;
        // Only the starting village is a coaching stop. A remote farm
        // does not get an inn, guilds or a council hall by default.
        lot(-18,19,E,green?LODGE:HOME,7,8,green?2:1,true,6);
        lot(18,19,W,HOME,6,7,1,false,6);
        lot(-18,-19,S,mill?MILL:BARN,6,6,1,true,6);
        lot(18,-19,S,green?BAKE:HOME,6,7,1,false,6);
        workshop(-18,47,E,HOME,1);
        workshop(20,49,W,mill?BARN:BAKE,1);
        workshop(-49,18,N,green?STABLE:HOME,1);
        if(green||dice(4,4,2)==0)workshop(48,-19,S,HOME,2);
        if(green||land==Tradition.GRAIN)yard(-1,1,HOME,1);
    }
    private void market(){
        lot(-18,19,E,LODGE,6,9,2,true,6);
        lot(18,19,W,FORGE,7,7,1,false,6);
        lot(-18,-19,S,HOME,7,8,2,true,6);
        lot(18,-19,W,land==Tradition.FIR||land==Tradition.FROST?BELL:STORE,7,8,1,true,6);
        workshop(-18,47,E,HOME,1);
        workshop(20,49,W,land==Tradition.IRON?STORE:WEAVE,2);
        workshop(-49,18,N,STABLE,1);
        workshop(48,-19,S,HOME,1);
        workshop(-19,-49,E,BAKE,1);
        workshop(17,-48,W,HOME,1);
        yard(-1,1,BARN,1);
        if(dice(8,6,2)==0)yard(-1,-1,HOME,2);
    }
    private void town(){
        boolean port=scale==Scale.PORT;
        boolean wharf=port||Tidewater.city(t.x(),t.z())!=null;
        boolean wind=!port&&land==Tradition.GRAIN;
        boolean north=wharf||dice(10,3,2)==0;
        lot(-18,19,north?N:E,LODGE,land==Tradition.FROST?6:7,9,3,true,6);
        lot(18,19,north?N:W,FORGE,7,7,1,false,6);
        lot(-18,-19,north&&!wind?E:S,wind?MILL:HALL,wind?6:land==Tradition.FROST?6:8,wind?6:9,wind?1:port?2:3,wind,6);
        lot(18,-19,north?W:S,BELL,7,8,1,true,6);
        workshop(-18,47,E,wharf?FISH:HOME,wharf?1:2);
        workshop(20,49,W,wharf?STORE:WEAVE,2);
        workshop(-49,18,N,STABLE,1);
        workshop(48,18,N,wharf?FISH:STORE,2);
        workshop(-49,-17,S,BAKE,1);
        workshop(48,-19,S,HOME,2);
        workshop(-19,-49,E,HOME,2);
        workshop(17,-48,W,wind?HALL:port?STORE:WEAVE,2);
        yard(-1,1,wharf?STORE:BARN,1);
        yard(1,1,HOME,2);
        yard(-1,-1,HOME,2);
        if(port||dice(-8,4,2)==0)yard(1,-1,HOME,2);
        if(port)return;
        for(int i=-1;i<=1;i+=2){
            lot(75,i*16,W,i>0?WEAVE:BAKE,6,6,2,i>0,61);
            lot(-75,i*17,E,i>0?HOME:STORE,7,7,2,i<0,61);
            lot(i*16,75,N,HOME,6,6,2,true,61);
            if(i<0||dice(1,7,2)==0)
                lot(i*17,-76,S,HOME,7,7,2,false,61);
        }
    }
    private void workshop(int x,int z,int front,Use use,int floors){
        int lane=dice(x,z,3);
        int a=use==STABLE?7:5+dice(z,x,2);
        int b=land==Tradition.FROST?8:6+dice(x+1,z,2);
        int offset=lane==0?16:18+dice(x,z+1,3);
        int along=47+dice(x-1,z,3);
        x=Integer.signum(x)*(DX[front]!=0?offset:along);
        z=Integer.signum(z)*(DX[front]!=0?along:offset);
        lot(x,z,lane==0?(front+2)&3:front,use,a,b,floors,dice(x,z,2)==0,lane==0?-33:6);
    }
    private void yard(int i,int j,Use use,int floors){
        int x=i*(46+dice(i*11,j*19,4)),z=j*(46+dice(i*7,j*13,4));
        int front=dice(x,z,2)==0?(i>0?W:E):(j>0?N:S);
        lot(x,z,front,use,5+dice(z,x,2),use==BARN?7:6,floors,dice(i,j,2)==0,33);
    }
    private void lot(int x,int z,int dir,Use use,int a,int b,int floors,boolean ridge,int road){
        int length=-DX[dir]*x-DZ[dir]*z-road-b;
        int i=t.x()+x*DX[rotation]-z*DZ[rotation];
        int k=t.z()+z*DX[rotation]+x*DZ[rotation];
        sites.add(new Plot(i,k,(dir+rotation)&3,use,a,b,floors,ridge,length,mix(seed,x,z)));
    }
}
