package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;
import static java.lang.Math.*;

import static cn.crownatlas.Routes.*;

/** Straight gate bays occupy the middle 155 columns of each side. u is
 * transverse, increasing along (-DZ,DX), with zero at the shifted gateway.
 * v is signed distance outward from the wall. Heights use world Y. */
final class Fortifications {
    private static final Direction[] SIDES={Direction.EAST,Direction.SOUTH,Direction.WEST,Direction.NORTH};
    static final int INNER=-12,OUTER=15,PLATEAU=34;
    final Painter p;
    final Direction out,along;
    final int cx,cz,d,lo,hi,left,right,seed,shift,line,h;
    final int west,east,lowDeck,highDeck;
    final CityPlan city;
    final FortMasonry m;
    final FortPurpose purpose;
    final boolean open;
    final int importance;
    final BlockState beam,rafter,up,down,inverted,lamp;
    static void paint(Painter p,int cx,int cz,int variant){
        var city=CityPlan.of(Atlas.graph.towns.get(variant));
        FortMasonry style=FortMasonry.valueOf(city.style.name());
        for(int d=0;d<4;d++){
            Direction face=SIDES[d];
            int v=origin(p,cx,cz,face)-city.radius[d];
            if(v>OUTER||v+15<INNER)continue;
            int u=origin(p,cx,cz,face.getClockWise());
            if(u>77||u+15< -77)continue;
            new Fortifications(p,city,style,d,u,v).build();
        }
        if(abs(p.x0+8-cx)>68&&abs(p.z0+8-cz)>68)FortRampart.bends(p,city,style);
    }
    private static int origin(Painter p,int cx,int cz,Direction axis){
        int n=(p.x0-cx)*axis.getStepX()+(p.z0-cz)*axis.getStepZ();
        return axis.getStepX()+axis.getStepZ()<0?n-15:n;
    }
    private Fortifications(Painter p,CityPlan city,FortMasonry m,int d,int u,int v){
        this.city=city;this.p=p;this.d=d;this.m=m;
        out=SIDES[d];along=out.getClockWise();
        shift=city.gateShift(d);line=city.radius[d];
        cx=city.t.x()+DX[d]*line-DZ[d]*shift;
        cz=city.t.z()+DZ[d]*line+DX[d]*shift;
        west=77+shift;east=77-shift;
        left=max(-77,u)-shift;right=min(77,u+15)-shift;
        lo=max(v,INNER);hi=min(v+15,OUTER);
        seed=city.t.id()*179+out.ordinal()*2017;
        purpose=FortPurpose.of(city,d);
        open=purpose!=FortPurpose.WATCH;
        importance=(city.capital()?4:city.rank==CityPlan.Rank.CITY?2:0)+(purpose==FortPurpose.STATE?2:0);
        beam=m.post.defaultBlockState().setValue(AXIS,along.getAxis());
        rafter=m.post.defaultBlockState().setValue(AXIS,out.getAxis());
        Block steps=switch(m){
            case IRON -> DEEPSLATE_BRICK_STAIRS;
            case SAND,BAY -> SMOOTH_SANDSTONE_STAIRS;
            case RIVER,FROST -> SPRUCE_STAIRS;
            case MAPLE -> DARK_OAK_STAIRS;
            default -> STONE_BRICK_STAIRS;
        };
        up=stair(steps,along,false);down=stair(steps,along.getOpposite(),false);
        inverted=stair(m.eave,out.getOpposite(),true);
        lamp=LANTERN.defaultBlockState().setValue(HANGING,true);
        int height=m.height(city.rank);
        lowDeck=datum(-west)+height;highDeck=datum(east)+height;
        // On a strongly shifted gate there can be as few as three blocks
        // between the short flank and the corner. Raise/lower the entire
        // level platform if needed to keep every riser at most one block.
        int loH=max(lowDeck-west+PLATEAU,highDeck-east+PLATEAU);
        int hiH=min(lowDeck+west-PLATEAU,highDeck+east-PLATEAU);
        h=max(loH,min(hiH,datum(0)+height));
    }
    static BlockState stair(Block b,Direction facing,boolean ceiling){
        return b.defaultBlockState().setValue(HORIZONTAL_FACING,facing)
                .setValue(HALF,ceiling?net.minecraft.world.level.block.state.properties.Half.TOP:
                    net.minecraft.world.level.block.state.properties.Half.BOTTOM);
    }
    int x(int u,int v){return cx-DZ[d]*u+DX[d]*v;}
    int z(int u,int v){return cz+DX[d]*u+DZ[d]*v;}
    int datum(int u){return (int)floor(city.height(x(u,0)-city.t.x(),z(u,0)-city.t.z()));}
    int ground(int u,int v){return p.ground(x(u,v),z(u,v));}
    boolean hit(int a,int b,int c,int e){return a<=right&&b<=hi&&c>=left&&e>=lo;}
    void b(int u,int y,int v,Block block){if(hit(u,v,u,v))p.set(x(u,v),y,z(u,v),block);}
    void b(int u,int y,int v,BlockState block){if(hit(u,v,u,v))p.set(x(u,v),y,z(u,v),block);}
    void post(int u,int v,int low,int high,Block block){
        if(high>=low&&hit(u,v,u,v))p.box(x(u,v),low,z(u,v),x(u,v),high,z(u,v),block);
    }
    void box(int u,int y,int v,int a,int k,int w,Block block){
        int i=max(left,min(u,a)),j=min(right,max(u,a)),s=max(lo,min(v,w)),t=min(hi,max(v,w));
        if(k>=y&&j>=i&&t>=s)p.box(x(i,s),y,z(i,s),x(j,t),k,z(j,t),block);
    }
    void light(int u,int v,int at,int anchor){
        post(u,v,at+1,anchor,CHAIN);b(u,at,v,lamp);
    }
    void facing(int u,int v,int g,int top){
        for(int y=g+1;y<=top;y++){
            int n=u*1327+v*257+y*67+seed;
            n=(n^(n>>>13))*0x45d9f3b;
            int r=(n^(n>>>16))&63;
            b(u,y,v,y<=g+3?(r<15?m.worn:r<45?m.field:m.stone):(r<4?m.worn:r<12?m.field:m.stone));
        }
    }
    static int ramp(int a,int b,int at,int run){return a+Math.floorDiv((b-a)*at+run/2,run);}
    int deck(int u){
        if(abs(u)<=PLATEAU)return h;
        int end=u<0?west:east;
        return ramp(h,u<0?lowDeck:highDeck,min(end,abs(u))-PLATEAU,end-PLATEAU);
    }
    private void build(){
        if(!open&&FortPurpose.battery(city,d))FortOutwork.battery(this);
        else if(purpose==FortPurpose.STATE&&!city.capital())FortCityGate.paint(this);
        else if(purpose==FortPurpose.STATE||purpose==FortPurpose.WATCH)principal();
        else FortOutwork.paint(this);
        if(hi>=-12&&lo<=-4){
            if(left<=-32)flight(-1,west);
            if(right>=32)flight(1,east);
        }
    }
    private void principal(){
        int port=m.portal(),r=m.towerRadius();
        int ca=port+r+1;
        for(int u=left;u<=right;u++){
            int a=abs(u),sign=u<0?-1:1;
            int top=deck(u);
            for(int v=lo;v<=hi;v++){
                if(open){
                    if(a<=port){FortGate.portal(this,u,v);continue;}
                    if(a<=ca+r&&FortTower.flank(this,u,v,ca*sign,r,false))continue;
                }else if(a<=10&&FortTower.flank(this,u,v,0,10,true))continue;
                FortRampart.curtain(this,u,v,top);
            }
        }
        if(open&&hit(-port-2,INNER,port+2,OUTER))FortGate.details(this);
        if(open){
            if(hit(-ca-r,-12,-ca+r,15))FortTower.finish(this,-ca,r,false);
            if(hit(ca-r,-12,ca+r,15))FortTower.finish(this,ca,r,false);
        }else if(hit(-11,-12,11,15))FortTower.finish(this,0,10,true);
    }
    /** Select one long or two regular flights according to the available
     * runs. A short flank still has access across the full-width deck. */
    private void flight(int sign,int room){
        if(room<59)return;
        int end=min(76,room-1);
        // The long side of an off-axis gate may descend much farther than
        // the short one. Follow the foot of the hill until there is space for
        // full risers and a few level treads, always within the straight bay.
        while(end<room-1&&h-ground(sign*end,-8)>end-PLATEAU-4)end++;
        int run=end-PLATEAU;
        int floor=ground(sign*end,-8);
        if(h-floor>run-1)return;
        for(int a=max(32,sign>0?left:-right);a<=min(end,sign>0?right:-left);a++){
            int u=a*sign,at=max(0,a-PLATEAU);
            int level=ramp(h,floor,at,run),previous=ramp(h,floor,max(0,at-1),run);
            for(int v=max(lo,-12);v<=min(hi,-4);v++){
                int g=ground(u,v);
                if(v==-4){
                    if(a>=32&&a<=34)post(u,v,h+1,h+4,AIR);
                    continue;
                }
                if(v==-5||v==-12){
                    if(a==end-5){
                        int top=max(level,g)+4;
                        post(u,v,g+1,top-2,m.stone);
                        b(u,top-1,v,m.carving);b(u,top,v,m.trim);
                        b(u,top+1,v,LANTERN);
                        continue;
                    }
                    if(at>0&&level-g<=2)continue;
                    facing(u,v,g,level);
                    if(v==-5&&a>=32&&a<=34)continue;
                    b(u,level+1,v,m.trim);
                    if(at==0){
                        if(a!=33)post(u,v,h+2,h+5,m.post);
                        else light(u,v,h+3,h+5);
                        b(u,h+6,v,beam);
                        b(u,h+7,v,m.tile);
                    }else if(at%11==0)b(u,level+2,v,LANTERN);
                }else{
                    if(g>level)post(u,v,level+1,g+1,AIR);
                    post(u,v,g,level,m.stone);
                    if(previous>level)b(u,level+1,v,sign>0?down:up);
                }
            }
        }
    }
    Block device(int u,int row){
        int a=abs(u);
        boolean mark=switch(m){
            case RED -> row==a+2||row==a+5;
            case RIVER -> row==3+u||row==6+u;
            case FIR -> row==a+1||row==a+3||a==0&&row<8;
            case IRON -> row==2||row==3||a==0&&row<7||row==6&&a==1;
            case FROST -> a+abs(row-4)==2||a==0&&row%4==0;
            case BAY -> row==2||row==5||a==0&&row<6;
            case SAND -> a+abs(row-4)<=2;
            case MAPLE -> row==4||row==4-a||a==0&&row>=2&&row<=7;
            case GRAIN -> a==0&&row>=1||a==1&&(row==2||row==4||row==6);
        };
        return mark?m.thread:m.cloth;
    }
    void standard(int u,int v,int floor,int dir){
        post(u,v,floor+1,floor+8,DARK_OAK_FENCE);b(u,floor+9,v,m.thread);
        for(int i=1;i<=6;i++){
            int y=floor+8-(i>=4?1:0);
            for(int j=0;j<5;j++)if(i<6||j!=2)b(u+dir*i,y-j,v,device(j-2,i));
        }
    }
}
