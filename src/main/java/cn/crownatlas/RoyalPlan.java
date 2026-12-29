package cn.crownatlas;

import static java.lang.Math.*;

/** Local coordinates in blocks, u east of the old centre, v towards the back
 * of the estate. Approach heights start at the street. Beyond the threshold
 * all waypoints (including side visits) use the court's walking surface. */
enum RoyalPlan {
    RED("赤脊裁判堡","文书厅",-49,46,57,126,
        "23 5 0,23 30 10,-19 30 19,-19 57 26",
        "-19 80 0,-8 80 0,-8 90 3,-8 115 6","-19 79 0,-40 79 1"),
    RIVER("水闸议院","治水署",-52,45,53,120,
        "-67 26 0,-28 26 1,-28 53 2",
        "-28 80 0,2 80 0,2 104 0","2 80 0,33 80 0"),
    FIR("银杉誓堂","侧殿",-30,41,48,128,
        "5 5 0,5 48 23",
        "5 88 0,5 110 0","5 88 0,-21 88 0,-21 109 0"),
    IRON("暮砧双堡","西堡",-43,39,60,123,
        "-67 34 0,-8 34 21,-8 60 33",
        "-8 87 0,22 87 3,22 113 6","-8 87 0,-27 87 3"),
    FROST("霜隘长屋","内寝",-52,52,68,115,
        "-36 5 0,-36 26 5,23 26 5,23 68 11",
        "23 85 2,-19 85 2,-19 104 4","-19 95 2,-41 95 2"),
    BAY("碧湾总督院","总督寝阁",-40,54,56,127,
        "-23 5 0,-23 31 4,30 31 4,30 56 11",
        "30 80 0,-12 80 0,-12 106 0","30 80 0,30 101 0"),
    SAND("琥砂水宫","西宅",-50,49,47,122,
        "0 5 0,0 47 5",
        "0 65 0,0 78 0,0 85 0,0 104 0","0 78 0,34 78 0"),
    MAPLE("枫原水榭","内宅",-50,50,54,123,
        "-67 18 0,-32 18 3,-32 54 4",
        "-32 69 0,24 69 0,24 96 0","-32 69 0,-32 106 0"),
    GRAIN("金穗领庄","收租院",-52,46,51,113,
        "17 5 0,17 51 3",
        "17 71 0,-7 71 0,-7 96 0,-17 96 0","17 71 0,31 71 0,31 89 0");

    record Stop(int u,int v,int h){}
    final String name,annex;
    final int left,right,front,back,rise;
    final Stop[] approach,audience,side;
    final Stop entry,door,seat,room;
    static RoyalPlan of(CityPlan c){return valueOf(c.style.name());}
    RoyalPlan(String name,String annex,int a,int b,int f,int k,String route,String hall,String wing){
        this.name=name;this.annex=annex;left=a;right=b;front=f;back=k;
        approach=parse(route);audience=parse(hall);side=parse(wing);
        entry=approach[0];door=approach[approach.length-1];rise=door.h;
        seat=audience[audience.length-1];room=side[side.length-1];
    }
    private static Stop[] parse(String route){
        String[] raw=route.split(",");
        Stop[] result=new Stop[raw.length];
        for(int i=0;i<raw.length;i++){
            String[] p=raw[i].split(" ");
            result[i]=new Stop(Integer.parseInt(p[0]),Integer.parseInt(p[1]),Integer.parseInt(p[2]));
        }
        return result;
    }
    static int x(CityPlan c,Stop p){return c.t.x()+c.rx(p.u+72,-p.v);}
    static int z(CityPlan c,Stop p){return c.t.z()+c.rz(p.u+72,-p.v);}
    int datum(CityPlan c){
        return (int)floor(c.height(c.rx(entry.u+72,-entry.v),c.rz(entry.u+72,-entry.v)));
    }
    int floorY(CityPlan c){return datum(c)+rise;}
    boolean inside(int u,int v){return u>=left&&u<=right&&v>=front&&v<=back;}
    // The banks extend beyond each occupied envelope. All of them stay
    // inside the land set aside by the planner, including the gabled ends.
    int bank(int u,int v){
        int x=max(0,max(left-u,u-right)),z=max(0,max(front-v,v-back));
        int r=switch(this){
            case RED -> 3+max(0,8-abs(abs(u)-35)-abs(v-front));
            case FIR -> 3+max(0,12-abs(v-87)/2);
            case IRON -> 4+(v>88?4:0);
            case FROST -> 3+max(0,9-abs(u)/3);
            case RIVER -> 2;
            case SAND -> 4;
            case BAY -> 3+max(0,7-abs(u+18)/3);
            case MAPLE -> 2+max(0,6-abs(u-29)/3);
            case GRAIN -> 3+max(0,10-abs(u+16)/2);
        };
        return min(min(u+64,61-u),min(133-v,r-x-z));
    }
    int width(){return switch(this){
        case IRON,MAPLE,RIVER -> 3;
        case SAND,FIR -> 6;
        default -> 4;
    };}
    int landing(){return width()+1;}
    int offsetY(int part,int at){
        Stop a=approach[part],b=approach[part+1];
        int length=abs(b.u-a.u)+abs(b.v-a.v);
        int run=length-2*landing();
        int pos=max(0,min(run,at-landing()));
        return a.h+((b.h-a.h)*pos+run/2)/run;
    }
}
