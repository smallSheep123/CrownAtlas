package cn.crownatlas;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import static java.lang.Math.*;

/** A short-lived direction from a dispatch. It owns no survey data, pin or army report. */
record DawnBearing(long heard,long until) {
    private static final BattleSight.Site WEST=BattleSight.WEST;
    static final double X=WEST.x()+.5,Z=WEST.z()+.5;
    static final int AMBER=0xffffb236;
    private static final int ARRIVAL=32;
    static DawnBearing hear(String key,Object[] args,long now,double x,double y,double z){
        if(!"journey.crownatlas.west.dawn.order".equals(key)||args==null||args.length!=2||
                !BattleSight.SAND.contains(x,y,z,80)||now<0)return null;
        // Vanilla's component encoder can turn integral arguments into strings.
        try{
            int range=Integer.parseInt(String.valueOf(args[0])),seconds=Integer.parseInt(String.valueOf(args[1]));
            if(abs(range-hypot(X-x,Z-z))>12||seconds<1||seconds>(SandFront.MUSTER+19)/20)return null;
            return new DawnBearing(now,now+20L*seconds);
        }catch(NumberFormatException e){return null;}
    }
    boolean active(long now,double x,double y,double z){
        // Include the northern road via West Station as well as the direct ridge path.
        return now>=heard&&now<until&&!WEST.contains(x,y,z,ARRIVAL)&&
                x>=X-96&&x<=BattleSight.SAND.x()+96&&z>=Z-96&&z<=BattleSight.SAND.z()+96;
    }
    static Component caption(int metres){
        return Component.translatable("journey.crownatlas.west.dawn.bearing",metres);
    }
    record Mark(int x,int y,int metres,PostDirections.Offset edge){
        void draw(GuiGraphics g){
            if(edge!=null){
                TravellerMap.direction(g,x,y,edge,AMBER);
                return;
            }
            // An empty amber lozenge marks the location, never two opposing flags.
            for(int j=-5;j<=5;j++){
                int w=5-abs(j);
                g.fill(x-w,y+j,x+w+1,y+j+1,0xff39251b);
                if(w>0)g.fill(x-w+1,y+j,x+w,y+j+1,AMBER);
                if(w>=3)g.fill(x-w+3,y+j,x+w-2,y+j+1,0xff39251b);
            }
        }
    }
    Mark place(ChartView v,double px,double pz,boolean mini,BattleInk.Space free){
        if(v.scale()>16||v.width()<24||v.height()<24)return null;
        int metres=(int)round(hypot(X-px,Z-pz));
        int mx=v.left()+v.width()/2,my=v.top()+v.height()/2;
        int x=(int)floor(v.screenX(X)),y=(int)floor(v.screenY(Z));
        if(!mini&&v.contains(x-5,y-5)&&v.contains(x+5,y+5)){
            // Never move the actual destination onto a different landmark.
            if(!free.free(x-5,y-5,x+6,y+6))return null;
            return new Mark(x,y,metres,null);
        }
        PostDirections.Offset edge;
        if(mini)edge=PostDirections.edge(v.width(),X-px,Z-pz);
        else{
            if(!v.contains(v.screenX(px),v.screenY(pz)))return null;
            double dx=X-v.centerX(),dz=Z-v.centerZ();
            double factor=max(abs(dx)/(v.width()/2.-6),abs(dz)/(v.height()/2.-6));
            edge=new PostDirections.Offset((int)round(dx/factor),(int)round(dz/factor));
        }
        if(edge==null)return null;
        // If another mark owns the rim, move inward along the same ray.
        int extent=max(abs(edge.x()),abs(edge.y()));
        for(int r=extent;r>=14&&r>=extent-36;r-=12){
            int a=mx+(int)round(edge.x()*(double)r/extent),b=my+(int)round(edge.y()*(double)r/extent);
            if(free.free(a-5,b-5,a+6,b+6))return new Mark(a,b,metres,edge);
        }
        return null;
    }
}
