package cn.crownatlas;

import static cn.crownatlas.WindshipRendererMesh.*;
import static cn.crownatlas.MooringMesh.*;
import static cn.crownatlas.MooringRig.*;
import static java.lang.Math.*;

/** No game or GPU. Test both detail levels and continuous rig motion at the
 * beam. The throw and the load each have to clear the main ship's rail. */
public final class MooringMeshCheck {
    private static void require(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    private static double distance(P a,P b){return hypot(hypot(a.x()-b.x(),a.z()-b.z()),a.y()-b.y());}
    private static void geometry(Face[] mesh,boolean boat){
        double beam=0,bow=0,stern=0,high=0;boolean floor=false;
        for(var face:mesh){
            double n=face.nx()*face.nx()+face.ny()*face.ny()+face.nz()*face.nz();
            require(abs(n-1)<.0001&&(face.argb()>>>24)==255,"normal or alpha");
            for(var v:new Vertex[]{face.a(),face.b(),face.c(),face.d()}){
                require(Float.isFinite(v.x()+v.y()+v.z())&&v.u()>=0&&v.v()>=0&&v.u()<=1&&v.v()<=1,"sheet bounds");
                beam=max(beam,abs(v.x()));bow=max(bow,v.z());stern=min(stern,v.z());high=max(high,v.y());
                if(boat&&abs(v.z()-SAILOR)<.33&&abs(v.x())<.33)require(v.y()<=DECK+.001,"sailor clearance");
            }
            if(boat&&face.ny()>.999&&abs(face.a().y()-DECK)<.001&&face.a().z()>SAILOR+.31&&
                    face.c().z()<SAILOR-.31&&face.a().x()<-.31&&face.c().x()>.31)floor=true;
        }
        if(boat)require(floor&&beam>.91&&beam<=1&&bow>2.55&&bow<=2.70&&stern< -2.56&&stern>=-2.70&&high>4.5,
                "boat envelope "+floor+" "+beam+" "+bow+" "+stern+" "+high);
    }
    private static void cast(boolean fish,int side,int yaw,int heading){
        var ship=ShipFrame.of(-14003.5,16777.5,yaw);
        var boat=ShipFrame.of(ship.wx(side*17.5,.6),ship.wz(side*17.5,.6),heading);
        var hand=fairlead(boat,ship,side);
        double eye=fish?FISH_EYE:BALE_EYE;
        require(abs(ship.u(boat.wx(hand.x(),hand.z()),boat.wz(hand.x(),hand.z()))-side*3.6)<.001,"launch origin");
        require(at(fish,side,null,.5f,0).hook()==null,"lost ship");
        var last=at(fish,side,hand,-1,0);var idle=last.base();
        require(last.hook()==null,"idle cable");
        double peak=0;
        for(int k=0;k<=800;k++){
            float t=k/400f;
            var pose=at(fish,side,hand,t,0);
            var hook=pose.hook();var base=pose.base();
            require(abs(pose.trail())<=.20001&&(t<1||pose.trail()==0),"loop under tension");
            require(pose.width(1)==.5f&&pose.width(STEPS)<=1,"taper");
            require(distance(pose.line(0),hand)<.001&&distance(pose.line(1),hook)<.001,"line discontinuity");
            require(distance(last.base(),base)<.11,"parcel jump");
            if(last.hook()!=null)require(distance(last.hook(),hook)<.1,"hook jump");
            if(k<=400){
                require(distance(base,idle)<.001,"early haul");
                peak=max(peak,hook.y());
            }
            if(k>=400)require(abs(hook.y()-base.y()-eye)<.001,"lost catch");
            double u=side*ship.u(boat.wx(base.x(),base.z()),boat.wz(base.x(),base.z()));
            if(abs(u-4.47)<(fish?.37:.64))require(base.y()>4.07,"parcel hit rail");
            for(int i=0;i<=STEPS;i++){
                var q=pose.line((double)i/STEPS);
                if(i>1)require(pose.width(i)>=pose.width(i-1),"cable taper reversed");
                double across=side*ship.u(boat.wx(q.x(),q.z()),boat.wz(q.x(),q.z()));
                if(abs(across-4.47)<.09)require(q.y()>3.98,"line hit rail");
            }
            last=pose;
        }
        require(peak>6&&distance(last.hook(),hand)<.001,"low throw or incomplete return");
    }
    // Both logged first-person casts put the camera near v=.60. Project
    // the actual segmented cable onto the plane through the sailor's feet.
    // The throw should pass aft of the entire silhouette, not across his face.
    private static void sight(int side,double u,float phase){
        var ship=ShipFrame.of(0,0,0);
        double gap=1.945+6*(.5-phase),eyeX=17.5-u,eyeZ=.60-gap;
        var boat=ShipFrame.of(side*17.5,gap,0);
        var pose=at(true,side,fairlead(boat,ship,side),phase,0);
        int crossings=0;
        double r=abs(LINE[0].a().y());
        require(r*2*pose.width(1)>=.02&&pose.width(STEPS)>=(pose.gap()>=5.7?1:.8),"rope diameter");
        for(int i=1;i<=STEPS;i++){
            var a=pose.line((i-1.)/STEPS);var b=pose.line((double)i/STEPS);
            for(int k=0;k<24;k++){
                double t=k/24.,scale=eyeX/(eyeX+side*(a.x()+t*(b.x()-a.x())));
                double y=4.62+(a.y()+t*(b.y()-a.y())-4.62)*scale;
                if(y<DECK-.1||y>DECK+1.94)continue;
                double edge=eyeZ+(a.z()+t*(b.z()-a.z())-eyeZ+r*pose.width(i))*scale;
                require(edge<SAILOR-.35,"sailor obscured at phase "+phase+" edge="+edge);
                crossings++;
            }
        }
        require(crossings>0,"no near-field samples");
    }
    public static void main(String[] args){
        for(int i=0;i<2;i++){
            geometry(SKIFF[i],true);
            for(var part:new Face[][]{WOOD[i],SAILS[i],BALE[i],BASKET[i]})geometry(part,false);
        }
        for(var part:new Face[][]{HOOK,LINE,TAIL,BOW,FLARE})geometry(part,false);
        for(int side:new int[]{-1,1})for(double u:new double[]{3.08,3.13})
            for(int t=4;t<=7;t++)sight(side,u,t/12f);
        int runs=0;
        for(int side:new int[]{-1,1})for(int yaw:new int[]{0,27,90,173,255,359})
            for(int heading:new int[]{yaw,yaw+180})for(boolean fish:new boolean[]{true,false}){
                cast(fish,side,yaw,heading);runs++;
            }
        int full=SKIFF[0].length+SAILS[0].length+BOW.length+BASKET[0].length;
        int low=SKIFF[1].length+SAILS[1].length+BOW.length+BASKET[1].length;
        require(full<600&&low<220&&WOOD[0].length<160&&low<full/2,"detail budget "+full+"/"+low);
        System.out.println("MOORING_MESH_OK runs="+runs+" poses="+(runs*801)+" full="+full+" low="+low+
                " float="+(WOOD[0].length+TAIL.length+FLARE.length+BALE[0].length)+" line="+(STEPS*LINE.length));
    }
}
