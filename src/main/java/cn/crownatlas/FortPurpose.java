package cn.crownatlas;

import java.util.concurrent.ConcurrentHashMap;
import static cn.crownatlas.Routes.*;

/** Per-city assignment from the completed road survey. Shared with headless
 * gazetteer tools. Do not query this during Routes construction. */
enum FortPurpose {
    STATE, MARKET, HARBOUR, MARCH, POSTERN, WATCH;
    private static final ConcurrentHashMap<CityPlan,FortPurpose[]> plans=new ConcurrentHashMap<>();

    static FortPurpose of(CityPlan c,int d){
        return plans.computeIfAbsent(c,FortPurpose::survey)[d];
    }
    /** The second blind approach of a two-road city supports the first
     * watchtower with a flat battery rather than another tower. */
    static boolean battery(CityPlan c,int d){
        if(of(c,d)!=WATCH)return false;
        for(int i=0;i<d;i++)if(of(c,i)==WATCH)return true;
        return false;
    }
    static String label(CityPlan c,int d){
        return switch(of(c,d)){
            case WATCH -> battery(c,d)?"城防弩台":"城防瞭台";
            case STATE -> !c.capital()?provincialName(PalacePlan.of(c)):switch(c.style){
                case RED -> "钟楼正门";
                case RIVER -> "绞盘正门";
                case FIR -> "双尖塔正门";
                case IRON -> "铁闸正门";
                case FROST -> "兽首长屋正门";
                case BAY -> "灯塔三拱正门";
                case SAND -> "穹顶正门";
                case MAPLE -> "重檐正门";
                case GRAIN -> "双仓正门";
            };
            case MARKET -> FortTradePlan.of(c).title;
            case HARBOUR -> switch(c.t.id()){
                case 19 -> "盐仓绞盘门";
                case 40 -> "船肋吊架门";
                case 50 -> "秤斗港门";
                case 94 -> "吊笼港门";
                default -> "港口吊运门";
            };
            case MARCH -> switch(c.t.id()){
                case 2 -> "红瓦前堡";
                case 19 -> "盐仓前堡";
                case 37 -> "翘角前堡";
                case 39 -> "尖顶前堡";
                case 50 -> "灯塔前堡";
                case 53 -> "绿窗前堡";
                case 76 -> "盾楼前堡";
                case 77 -> "炉道前堡";
                case 94 -> "叉梁前堡";
                case 104 -> "双钟前堡";
                case 105 -> "闸梁前堡";
                case 115 -> "三阁前堡";
                case 129 -> "白廊前堡";
                case 130 -> "高塔前堡";
                case 139 -> "花窗前堡";
                case 142 -> "明廊前堡";
                case 153 -> "旗讯前堡";
                case 163 -> "射廊前堡";
                case 164 -> "风塔前堡";
                default -> "前堡关门";
            };
            case POSTERN -> switch(c.t.id()){
                case 39 -> "船头巡夜门";
                case 40 -> "雪棚巡夜门";
                case 77 -> "铁齿巡夜门";
                case 86 -> "钟架巡夜门";
                case 94 -> "蓝盾巡夜门";
                case 105 -> "水尺巡夜门";
                case 115 -> "粮阁巡夜门";
                case 135 -> "铜铃巡夜门";
                case 139 -> "蜂窗巡夜门";
                case 142 -> "悬锚巡夜门";
                case 163 -> "垂旗巡夜门";
                default -> "巡夜小门";
            };
        };
    }
    private static String provincialName(PalacePlan p){
        return switch(p){
            case SALT -> "盐栈吊楼正门";
            case SHIP -> "船坞桅楼正门";
            case AMBER -> "琥珀灯亭正门";
            case REFUGE -> "悬灯廊桥正门";
            case ASSAY -> "铜印铸坊正门";
            case ABBEY -> "白塔钟楼正门";
            case CLOTH -> "织坊轮楼正门";
            case SHEAF -> "三仓正门";
            case LIBRARY -> "学宫拱廊正门";
            case GARRISON -> "黑垒弩台正门";
            case CARAVAN -> "驼铃风塔正门";
            case APIARY -> "蜂房花窗正门";
            case EXCHANGE -> "金锚会馆正门";
            case STARS -> "星盘观象正门";
            case SIGNAL -> "烽火旗台正门";
        };
    }
    private static FortPurpose[] survey(CityPlan c){
        FortPurpose[] result=new FortPurpose[4];
        int[] roads=new int[4],rise=new int[4];
        int available=0;
        for(int d=0;d<4;d++){
            if(!c.hasGate(d)){result[d]=WATCH;continue;}
            if(d==c.market&&Tidewater.city(c.t.x(),c.t.z())!=null){result[d]=HARBOUR;continue;}
            available++;
            rise[d]=(int)Math.round(c.height(c.gateX(d,0),c.gateZ(d,0))-c.t.y());
        }
        // gateLegs keep the unbent survey axes even when a road has many
        // detailed sections. This one linear scan is paid once per city.
        for(Leg road:Atlas.graph.gateLegs){
            if(road.a().x()!=c.t.x()||road.a().z()!=c.t.z())continue;
            int d=Math.abs(road.dx())>Math.abs(road.dz())?(road.dx()>0?E:W):(road.dz()>0?S:N);
            roads[d]=switch(road.type()){case KING -> 4;case CART -> 3;case BOARD -> 2;default -> 1;};
        }
        // Favour the broadest arterial, then the approach facing the court.
        if(available>0){
            int best=Integer.MIN_VALUE,main=0;
            for(int d=0;d<4;d++)if(result[d]==null){
                int score=roads[d]*64+(d==c.market?0:16)+(d==((c.turn+1)&3)?8:0)-Math.abs(rise[d]);
                if(score>best){best=score;main=d;}
            }
            result[main]=STATE;
            available--;
        }
        if(result[c.market]==null||available>=3){
            int best=Integer.MIN_VALUE,gate=0;
            for(int d=0;d<4;d++)if(result[d]==null){
                int score=(d==c.market?128:0)+roads[d]*12-Math.abs(rise[d]);
                if(score>best){best=score;gate=d;}
            }
            result[gate]=MARKET;
            available--;
        }
        // An exposed uphill or narrow approach gets the projecting bastion.
        // A spare lowland exit has a small patrol lodge instead.
        if(available>0){
            int best=Integer.MIN_VALUE,gate=0;
            for(int d=0;d<4;d++)if(result[d]==null){
                int score=rise[d]-roads[d]*3;
                if(score>best){best=score;gate=d;}
            }
            result[gate]=available>1||rise[gate]>=3||roads[gate]<=1?MARCH:POSTERN;
            for(int d=0;d<4;d++)if(result[d]==null)result[d]=POSTERN;
        }
        return result;
    }
}
