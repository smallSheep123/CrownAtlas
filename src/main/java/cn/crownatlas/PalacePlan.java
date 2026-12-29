package cn.crownatlas;

import static java.lang.Math.*;
import cn.crownatlas.RoyalPlan.Stop;

/** Provincial seats. Each entry is tied to a real settlement (not just a
 * culture). Same local coordinates and floor convention as RoyalPlan. */
enum PalacePlan {
    SALT(19,"盐崖关税院","盐课房",-50,46,50,125,
        "-31 5 0,-31 29 6,9 29 12,9 50 14",
        "9 68,9 113","9 68,-35 68",24,180),
    SHIP(40,"霜帆船政厅","船匠院",-50,52,62,124,
        "-67 28 0,36 28 5,36 62 9",
        "36 88,-32 88","36 88,36 111",36,90),
    AMBER(50,"琥珀秤院","验货房",-40,39,56,116,
        "-6 5 0,-6 56 6",
        "-6 92,27 92","-6 92,-27 92",18,-90),
    REFUGE(53,"杉谷济院","药房",-39,32,53,121,
        "21 5 0,21 26 4,-20 26 9,-20 53 12",
        "-20 66,-20 109","-20 66,14 66,14 94",20,180),
    ASSAY(77,"铁契公署","试金坊",-49,51,61,126,
        "-26 5 0,-26 61 22",
        "-26 74,-9 74,-9 92,35 92","-26 74,-26 113",25,-90),
    ABBEY(104,"松冠教座府","唱经室",-52,46,57,129,
        "-67 24 0,-30 24 9,-30 43 13,1 43 20,1 57 23",
        "1 93,1 118","1 93,-40 93",37,180),
    CLOTH(107,"染河织造院","织机房",-46,51,47,130,
        "-67 17 0,-2 17 4,-2 47 8",
        "-2 67,18 67,18 109,-30 109","-2 67,39 67",29,90),
    SHEAF(115,"谷仓议所","量谷房",-38,39,50,118,
        "33 5 0,33 28 4,19 28 6,19 50 10",
        "19 68,19 105","19 68,-24 68",17,180),
    LIBRARY(129,"银杉学宫","抄经馆",-54,46,46,129,
        "-19 5 0,-19 46 12",
        "-19 100,26 100","-19 100,-41 100",30,-90),
    GARRISON(130,"黑垒戍府","弩箭库",-35,37,56,124,
        "25 5 0,25 23 5,-8 23 14,-8 56 24",
        "-8 70,-8 111","-8 70,23 70",20,180),
    CARAVAN(135,"驼铃商邸","客舍",-41,37,54,117,
        "-67 31 0,17 31 2,17 54 4",
        "17 78,-29 78","17 78,17 103",15,90),
    APIARY(139,"蜜泉园邸","蜡烛坊",-36,28,52,121,
        "8 5 0,8 52 4",
        "8 69,8 110","8 69,-25 69",22,180),
    EXCHANGE(142,"百帆商会馆","票据所",-51,51,42,124,
        "12 5 0,12 42 7",
        "12 83,-35 83","12 83,12 101,38 101",31,90),
    STARS(144,"观星台府","历算馆",-49,49,59,130,
        "34 5 0,34 34 9,-20 34 21,-20 59 28",
        "-20 74,-20 107","-20 74,36 74",20,180),
    SIGNAL(153,"望风烽邸","旗语楼",-33,42,60,124,
        "-67 23 0,-17 23 9,-17 60 17",
        "-17 72,-5 72,-5 91,28 91","-17 72,-17 111",17,-90);

    final int id,left,right,front,back,rise,viewDist,viewYaw;
    final String name,annex;
    final Stop[] approach,audience,side;
    final Stop entry,door,seat,room;
    private static final PalacePlan[] BY_ID=new PalacePlan[256];
    static {for(var p:values())BY_ID[p.id]=p;}
    static PalacePlan of(CityPlan c){
        var p=BY_ID[c.t.id()];
        if(p==null)throw new IllegalArgumentException("No provincial seat for "+c.t);
        return p;
    }
    PalacePlan(int id,String name,String annex,int a,int b,int f,int k,String path,String hall,String wing,int dist,int yaw){
        this.id=id;this.name=name;this.annex=annex;left=a;right=b;front=f;back=k;
        approach=parse(path);audience=parse(hall);side=parse(wing);
        entry=approach[0];door=approach[approach.length-1];rise=door.h();
        seat=audience[audience.length-1];room=side[side.length-1];viewDist=dist;viewYaw=yaw;
    }
    private static Stop[] parse(String path){
        String[] tokens=path.split(",");
        Stop[] points=new Stop[tokens.length];
        for(int i=0;i<tokens.length;i++){
            String[] s=tokens[i].split(" ");
            points[i]=new Stop(Integer.parseInt(s[0]),Integer.parseInt(s[1]),s.length==3?Integer.parseInt(s[2]):0);
        }
        return points;
    }
    int datum(CityPlan c){
        return (int)floor(c.height(c.rx(72+entry.u(),-entry.v()),c.rz(72+entry.u(),-entry.v())));
    }
    int floorY(CityPlan c){return datum(c)+rise;}
    boolean inside(int u,int v){return u>=left&&u<=right&&v>=front&&v<=back;}
    int width(){return switch(this){
        case ASSAY,SHIP,LIBRARY,EXCHANGE -> 5;
        case SHEAF,CARAVAN,APIARY,AMBER,SIGNAL,REFUGE,GARRISON -> 3;
        default -> 4;
    };}
    int landing(){return width()+1;}
    int offsetY(int part,int at){
        Stop a=approach[part],b=approach[part+1];
        int run=abs(b.u()-a.u())+abs(b.v()-a.v())-2*landing();
        int pos=max(0,min(run,at-landing()));
        return a.h()+((b.h()-a.h())*pos+run/2)/run;
    }
}
