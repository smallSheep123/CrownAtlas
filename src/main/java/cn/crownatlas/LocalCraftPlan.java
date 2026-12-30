package cn.crownatlas;

import java.util.LinkedHashMap;
import java.util.Map;
import static cn.crownatlas.LocalCraftPlan.Part.*;
import static cn.crownatlas.Routes.*;
import static java.lang.Math.abs;

/** Small working yards, laid out in local metres. V points to the street.
 * Each yard belongs to a single chunk, including eaves and hanging cargo. */
enum LocalCraftPlan {
    GRANARY(0,-11,84,91,E,4,3,10),
    BEACON(1,-100,108,-676,E,2,2,17),
    DERRICK(3,708,70,51,N,4,3,12),
    BOATSHED(8,1004,76,811,E,4,3,9),
    SAWYER(9,-677,88,774,N,4,3,9);

    final int town,x,y,z,face,width,depth,height;
    LocalCraftPlan(int town,int x,int y,int z,int face,int width,int depth,int height){
        this.town=town;this.x=x;this.y=y;this.z=z;this.face=face;
        this.width=width;this.depth=depth;this.height=height;
    }
    int x(int u,int v){return x+DZ[face]*u+DX[face]*v;}
    int z(int u,int v){return z-DX[face]*u+DZ[face]*v;}
    boolean owns(int x0,int z0){return (x&~15)==x0&&(z&~15)==z0;}
    private static final LocalCraftPlan[] SITES=values();
    static LocalCraftPlan at(int x0,int z0){
        for(var site:SITES)if(site.owns(x0,z0))return site;
        return null;
    }

    enum Part {
        STONE, BRICK, POST, BARK, WHITEWOOD, AXLE, JOIST, LOG, CUT, PLANK, DECK,
        SHINGLE, LEFT, RIGHT, FORE, AFT, KEEL, TRAY, SPAR, CORD, RAIL, NET,
        LIGHT, RUNG, BALE, GRAIN, LIME, OCHRE, RUSSET, BLUE, WHITE, GREEN, REED, TEAL
    }
    record Spot(int u,int h,int v){}
    private static final class Frame {
        final Map<Spot,Part> cells=new LinkedHashMap<>();
        void put(int u,int h,int v,Part p){cells.put(new Spot(u,h,v),p);}
        void span(int left,int right,int h,int v,Part p){
            for(int u=left;u<=right;u++)put(u,h,v,p);
        }
        void run(int u,int h,int back,int front,Part p){
            for(int v=back;v<=front;v++)put(u,h,v,p);
        }
        void pole(int u,int v,int low,int high,Part p){
            for(int h=low;h<=high;h++)put(u,h,v,p);
        }
        void upright(int u,int v,int top,Part p){
            put(u,1,v,STONE);
            pole(u,v,2,top,p);
        }
    }
    Map<Spot,Part> build(){
        var m=new Frame();
        switch(this){
            case GRANARY->granary(m);
            case BEACON->beacon(m);
            case DERRICK->derrick(m);
            case BOATSHED->boat(m);
            case SAWYER->sawyer(m);
        }
        return m.cells;
    }

    // Grain stays above the damp ground. The timber floor is high enough
    // to walk underneath. A projecting hoist feeds the red loft shutters.
    private static void granary(Frame m){
        for(int v=-2;v<=1;v++)m.span(-3,1,3,v,DECK);
        for(int u:new int[]{-3,1}){
            for(int v:new int[]{-2,1})m.upright(u,v,6,POST);
            m.run(u,3,-2,1,JOIST);
            m.run(u,6,-2,1,JOIST);
            m.run(u,4,-1,0,PLANK);
            m.run(u,5,-1,0,NET);
        }
        for(int v:new int[]{-2,1}){
            m.span(-3,1,3,v,AXLE);
            for(int h=4;h<=5;h++)m.span(-2,0,h,v,PLANK);
            m.span(-3,1,6,v,AXLE);
            m.span(-2,0,7,v,LIME);
            m.put(-1,8,v,RAIL);
        }
        for(int u=-4;u<=2;u++){
            int h=10-abs(u+1);
            m.run(u,h,-3,2,u==-1?SHINGLE:u< -1?RIGHT:LEFT);
            if(h>7)for(int v:new int[]{-2,1})m.put(u,h-1,v,JOIST);
        }
        m.pole(-1,1,4,5,OCHRE);
        m.pole(-2,1,4,5,RUSSET);m.pole(0,1,4,5,RUSSET);
        // The back stair remains open when the street shutters are closed.
        m.upright(-1,-2,2,POST);
        m.pole(-1,-3,1,3,RUNG);
        m.cells.remove(new Spot(-1,4,-2));m.cells.remove(new Spot(-1,5,-2));
        m.put(-2,4,0,GRAIN);m.put(0,4,-1,GRAIN);
        m.run(-1,7,1,3,JOIST);
        m.pole(-1,3,5,6,CORD);
        m.put(-1,4,3,BALE);
        m.put(1,7,2,JOIST);m.put(1,6,2,LIGHT);
        // Parallel racks hold sheaves at different stages of drying.
        for(int v:new int[]{-2,2})m.upright(3,v,5,POST);
        m.run(3,5,-2,2,JOIST);
        m.run(3,2,-2,2,JOIST);
        for(int v=-1;v<=1;v++)m.pole(3,v,3,v==1?3:4,v==0?OCHRE:GRAIN);
        m.run(4,1,-1,1,GRAIN);
        m.put(4,2,-1,BALE);
    }
    // A white timber climb, exposed signal chamber, dark hip roof and
    // forked blue pennant. The rear ladder comes out on the landing.
    private static void beacon(Frame m){
        for(int u:new int[]{-1,1})for(int v:new int[]{-1,1}){
            m.upright(u,v,11,WHITEWOOD);
            m.put(u,2,v,BRICK);m.put(u,7,v,POST);
        }
        for(int h:new int[]{4,8,11}){
            for(int v:new int[]{-1,1})m.span(-1,1,h,v,AXLE);
            for(int u:new int[]{-1,1})m.run(u,h,-1,1,JOIST);
        }
        for(int v=-1;v<=1;v++)m.span(-2,2,8,v,DECK);
        m.span(-2,2,8,2,AXLE);
        m.span(0,2,8,-2,AXLE);
        m.pole(-1,-2,1,9,RUNG);
        m.span(-2,2,9,2,RAIL);
        m.span(1,2,9,-2,RAIL);
        for(int u:new int[]{-2,2}){
            m.put(u,7,1,LIGHT);m.put(u,7,-1,LIGHT);
        }
        m.put(0,11,0,LIGHT);
        for(int v=-2;v<=2;v++)for(int u=-2;u<=2;u++){
            if(abs(v)==2)m.put(u,12,v,v<0?FORE:AFT);
            else if(abs(u)==2)m.put(u,12,v,u<0?RIGHT:LEFT);
            else {m.put(u,12,v,DECK);m.put(u,13,v,SHINGLE);}
        }
        m.put(0,13,0,POST);m.pole(0,0,14,17,SPAR);
        m.put(1,16,0,BLUE);m.put(2,16,0,BLUE);
        m.put(1,15,0,WHITE);m.put(1,14,0,BLUE);m.put(2,14,0,BLUE);
    }
    // A timber derrick with offset counterweight, tackle and a lifted
    // wicker fish trap. The low transverse frame is the net drying rack.
    private static void derrick(Frame m){
        for(int u:new int[]{-3,-1})for(int v:new int[]{-2,0})m.upright(u,v,5,BARK);
        for(int v=-2;v<=0;v++)m.span(-3,-1,5,v,DECK);
        m.pole(-2,-1,1,11,POST);
        m.run(-2,8,-2,0,JOIST);
        m.span(-4,-2,8,-1,AXLE);
        m.pole(-4,-1,6,7,BRICK);
        for(int u=-2;u<=3;u++)m.span(u-1,u,u+8,-1,AXLE);
        m.span(2,4,12,-1,AXLE);
        m.put(-2,11,-1,TEAL);
        m.pole(3,-1,6,11,CORD);
        for(int v=-2;v<=0;v++){
            m.span(2,4,3,v,TRAY);
            m.span(2,4,4,v,NET);
            m.span(2,4,5,v,AXLE);
        }
        for(int u:new int[]{-4,1})m.upright(u,2,5,BARK);
        m.span(-4,1,5,2,AXLE);
        for(int u=-3;u<=0;u++){
            m.pole(u,2,u==0||u==-3?2:3,4,NET);
            m.put(u,u==0||u==-3?1:2,2,u%2==0?WHITE:TEAL);
        }
        m.put(1,5,3,JOIST);m.put(1,4,3,LIGHT);
    }
    // A clinker hull is upside down on two cradles, leaving the keel and
    // both raked ends visible below a narrow woven, striped canopy.
    private static void boat(Frame m){
        for(int u:new int[]{-3,3})for(int v:new int[]{-2,2})m.upright(u,v,6,BARK);
        for(int u:new int[]{-2,2}){
            for(int v:new int[]{-1,1})m.put(u,1,v,STONE);
            m.run(u,2,-2,2,JOIST);
        }
        for(int u=-4;u<=4;u++){
            if(abs(u)<3){
                m.put(u,3,-1,FORE);m.put(u,3,1,AFT);m.put(u,3,0,PLANK);
                m.put(u,4,0,KEEL);
            }else if(abs(u)==3)m.pole(u,0,3,4,POST);
            else m.pole(u,0,2,4,BARK);
            for(int v=-3;v<=3;v++){
                int h=8-(abs(v)+1)/2;
                m.put(u,h,v,abs(v)==3?SHINGLE:u%3==0?GREEN:u%3==1?WHITE:REED);
            }
        }
        for(int u:new int[]{-3,3}){
            m.run(u,6,-2,2,JOIST);
            m.put(u,7,0,POST);
        }
        m.span(-4,4,9,0,KEEL);
        for(int u:new int[]{-2,2})m.put(u,6,2,LIGHT);
        m.span(-1,1,1,-3,LOG);
    }
    // Paired A-frames on stone footings carry a sawn trunk over stacked
    // roundwood. The exposed log ends face traffic coming up the hill.
    private static void sawyer(Frame m){
        for(int u:new int[]{-3,3}){
            for(int s:new int[]{-1,1}){
                m.put(u,1,3*s,STONE);
                for(int i=0;i<3;i++)m.pole(u,(3-i)*s,2+i*2,4+i*2,BARK);
                m.put(u,8,s,POST);
            }
            m.run(u,5,-2,2,JOIST);
            m.put(u,8,0,POST);
        }
        m.span(-4,4,9,0,AXLE);
        for(int u:new int[]{-2,2})m.pole(u,0,6,8,CORD);
        m.span(-2,2,5,0,CUT);
        for(int v=-1;v<=1;v++)m.span(-4,2,1,v,LOG);
        m.span(-4,1,2,-1,LOG);m.span(-4,2,2,0,CUT);
        m.span(-2,1,3,0,LOG);
        for(int u:new int[]{-1,1})m.put(u,1,3,BARK);
        m.span(-1,1,2,3,KEEL);
        m.put(4,1,2,BARK);m.put(4,2,2,PLANK);
        m.put(4,8,0,LIGHT);
    }
}
