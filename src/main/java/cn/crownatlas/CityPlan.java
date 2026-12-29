package cn.crownatlas;

import static cn.crownatlas.Routes.*;
import static cn.crownatlas.Routes.E;
import static java.lang.Math.*;
import java.util.concurrent.ConcurrentHashMap;

/** City coordinates are east/south. Each side is surveyed separately in
 * the untouched relief. No chunk or settlement lookup during graph assembly. */
final class CityPlan {
    enum Rank {
        KEEP("小城",172), CITY("大城",194), CAPITAL("王都",222);
        final String label;
        final int edge;
        Rank(String label,int edge){this.label=label;this.edge=edge;}
    }
    enum Ward {
        COURT("宫城"), MANORS("贵族区"), COMMON("平民区"), LOW("贫民区"), SHOPS("商业街");
        final String label;
        Ward(String label){this.label=label;}
    }
    private static final ConcurrentHashMap<Town,CityPlan> PLANS=new ConcurrentHashMap<>();
    static CityPlan of(Town t){return PLANS.computeIfAbsent(t,CityPlan::new);}
    static Rank rank(int id){
        return switch(id){
            case 2,37,39,76,86,94,105,163,164 -> Rank.CAPITAL;
            case 19,40,77,104,107,129,142,144 -> Rank.CITY;
            default -> Rank.KEEP;
        };
    }
    final Town t;
    final Tidewater.Haven port;
    final Rank rank;
    final Tradition style;
    final int[] radius=new int[4],cut=new int[4];
    final double[] hills=new double[4];
    final double gx,gz;
    final int turn,market,wealth,slum;
    final int limit;
    final int[] coreX=new int[4],coreZ=new int[4];
    final int[] bx=new int[4],bz=new int[4];
    final Perimeter[] outline=new Perimeter[4];
    final Estate estate;
    final CityStreets streets;
    private final CityRelief contours;
    final java.util.List<SettlementPlan.Plot> plots;
    // Direction d grows outwards, positive lateral offsets run clockwise.
    // Only the completed road graph knows which sides really have exits.
    int gateShift(int d){return streets.offset(d,radius[d]);}
    int gateX(int d,int depth){return DX[d]*(radius[d]+depth)-DZ[d]*gateShift(d);}
    int gateZ(int d,int depth){return DZ[d]*(radius[d]+depth)+DX[d]*gateShift(d);}
    boolean hasGate(int d){return Atlas.graph.gateOpen(t,d);}
    boolean capital(){return rank==Rank.CAPITAL;}
    static int quadrant(int dx,int dz){return dx>=0?(dz<0?0:1):(dz<0?3:2);}
    static int sx(int q){return q<2?1:-1;}
    static int sz(int q){return q==1||q==2?1:-1;}
    int rx(int dx,int dz){return dx*DX[turn]-dz*DZ[turn];}
    int rz(int dx,int dz){return dz*DX[turn]+dx*DZ[turn];}
    int ux(int dx,int dz){return dx*DX[turn]+dz*DZ[turn];}
    int uz(int dx,int dz){return dz*DX[turn]-dx*DZ[turn];}
    boolean high(int dx,int dz){
        int x=ux(dx,dz),z=uz(dx,dz);
        return estate.inside(x-72,-z);
    }
    boolean reserved(int dx,int dz){
        int x=ux(dx,dz),z=uz(dx,dz);
        return x>=6&&x<=135&&z>=-135&&z<=-6;
    }
    private CityPlan(Town t){
        this.t=t;
        rank=rank(t.id());style=Tradition.region(t.x(),t.z());limit=rank.edge;
        double[] slopes=new double[4],heights=new double[4];
        for(int d=0;d<4;d++){
            for(int r:new int[]{72,126,174}){
                int x=DX[d]*r,z=DZ[d]*r;
                heights[d]+=(raw(x,z)*2+raw(x-z/3,z+x/3)+raw(x+z/3,z-x/3))/12;
            }
            slopes[d]=abs(heights[d]-t.y());
            hills[d]=(raw(80*sx(d),80*sz(d))+raw(130*sx(d),120*sz(d)))/2;
        }
        port=Tidewater.city(t.x(),t.z());
        double grade=t.y()<89?.033:.061;
        gx=grade*tanh((heights[E]-heights[W])/29.);
        gz=port==null?grade*tanh((heights[S]-heights[N])/29.):-port.sign()*.038;
        int high=0;
        for(int i=1;i<4;i++)if(hills[i]>hills[high])high=i;
        turn=t.id()==2?0:high;
        int rich=(turn+1)&3,poor=rich;
        for(int q=0;q<4;q++)if(q!=turn){
            if(hills[q]>hills[rich])rich=q;
            if(hills[q]<hills[poor])poor=q;
        }
        wealth=rich;slum=poor==rich?(((rich+1)&3)==turn? (rich+2)&3:(rich+1)&3):poor;
        int gate=0;
        for(int d=1;d<4;d++)if(slopes[d]<slopes[gate])gate=d;
        market=port!=null?(port.sign()<0?N:S):gate;
        int longAxis=switch(style){
            case FROST,IRON,FIR -> abs(gx)<abs(gz)?0:1;
            case RIVER,BAY -> gate%2;
            case SAND,GRAIN -> 0;
            case MAPLE,RED -> 1;
        };
        for(int d=0;d<4;d++){
            int maxRadius=limit-17;
            int penalty=(int)min(28,slopes[d]*.41)+(d%2==longAxis?0:17);
            int desired=maxRadius-penalty-Relief.hash(202+t.id(),d,t.z())%13;
            if(d==market)desired=maxRadius;
            boolean palace=d==turn||d==((turn+3)&3);
            radius[d]=max(palace?min(maxRadius,rank==Rank.KEEP?153:161):106,desired);
        }
        for(int q=0;q<4;q++){
            int a=radius[sx(q)>0?E:W],b=radius[sz(q)>0?S:N];
            int bevel=switch(style){
                case IRON,RED -> 55;
                case BAY,RIVER -> 82;
                case FIR,FROST -> 99;
                case MAPLE -> 91;
                case GRAIN -> 67;
                case SAND -> 110;
            };
            int depth=bevel+Relief.hash(t.id(),q,531)%26-14+(int)min(22,abs(hills[q]-t.y())*.35);
            if(q==turn)depth=min(depth,a+b-289);
            cut[q]=max(14,min(min(a,b)-79,depth));
            bx[q]=sx(q)*(a-cut[q]/2);
            bz[q]=sz(q)*(b-(cut[q]+1)/2);
        }
        estate=new Estate(this);
        contours=new CityRelief(this);
        var parcels=new java.util.ArrayList<SettlementPlan.Plot>();
        streets=new CityStreets(this,parcels,SettlementPlan.mix(t.id(),t.x(),t.z()));
        plots=java.util.List.copyOf(parcels);
        for(int q=0;q<4;q++)outline[q]=new Perimeter(this,q,plots);
    }
    double raw(int x,int z){return Relief.natural(t.x()+x,t.z()+z);}
    // Initial buildable envelope, before following the terrain on the outer slopes.
    double envelope(int dx,int dz){
        int x=abs(dx)-radius[dx>=0?E:W],z=abs(dz)-radius[dz>=0?S:N];
        return max(max(x,z),(x+z+cut[quadrant(dx,dz)])*.7071067811865476);
    }
    double wall(int dx,int dz){
        if(min(abs(dx),abs(dz))<=77)return envelope(dx,dz);
        return outline[quadrant(dx,dz)].distance(abs(dx),abs(dz));
    }
    double foothill(int dx,int dz){
        return outline[quadrant(dx,dz)].foothill(abs(dx),abs(dz));
    }
    double plane(double dx,double dz){
        return t.y()+dx*gx+dz*gz;
    }
    double height(int dx,int dz){
        return contours.surface(dx,dz);
    }
    int axis(Ward w){
        return switch(w){
            case MANORS->wealth;
            case LOW->slum;
            case COURT->turn;
            default->6-turn-wealth-slum;
        };
    }
    Ward district(int dx,int dz){
        int q=quadrant(dx,dz);
        if(reserved(dx,dz))return Ward.COURT;
        int across=abs(dx*DZ[market]-dz*DX[market]);
        int along=dx*DX[market]+dz*DZ[market];
        if(max(abs(dx),abs(dz))<=28)return Ward.SHOPS;
        int trade=axis(Ward.COMMON);
        int scale=style==Tradition.BAY||style==Tradition.GRAIN?31:23;
        // Trade reaches into the side streets around the exchange yard.
        if((along>0&&across<=scale+floorMod(along/24+market,3)*3)
            ||max(abs(dx-coreX[trade]),abs(dz-coreZ[trade]))<=25)return Ward.SHOPS;
        if(q==turn)return Ward.MANORS;
        int closest=q;
        double best=Double.POSITIVE_INFINITY;
        for(int i=0;i<4;i++)if(i!=turn){
            double x=dx-coreX[i],z=dz-coreZ[i];
            double dzHill=(dx*gx+dz*gz)-(coreX[i]*gx+coreZ[i]*gz);
            double dist=x*x+z*z+20*dzHill*dzHill;
            if(dist<best){best=dist;closest=i;}
        }
        if(closest==wealth)return Ward.MANORS;
        return closest==slum?Ward.LOW:Ward.COMMON;
    }
}
