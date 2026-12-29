package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import static cn.crownatlas.Relief.SEA;
import static java.lang.Math.*;

/** Freshwater clearance includes the submerged slab beneath each landmark.
 * Distances for guidance are along the printed polylines, in either direction.
 * A circle of horizontal proximity is not a visibility or fog simulation. */
final class LakeAudit {
    private static final int VIEW=192;
    private static final int GRID=8, W=1152, H=896;
    private final byte[] relief=new byte[W*H];
    private final List<int[]> hints=new ArrayList<>();
    private double before,after,minimum=1e9;
    private int id,lines,changed,touches,sites,columns,samples;

    private static void require(boolean ok,String why){
        if(!ok)throw new IllegalStateException(why);
    }
    private void hint(int x,int z){
        if(Inland.within(x,z))hints.add(new int[]{x,z});
    }
    private boolean original(double x,double z){
        for(var h:hints)if(hypot(h[0]-x,h[1]-z)<=VIEW)return true;
        int cx=(int)round((x-1200)/GRID),cz=(int)round((z+4032)/GRID);
        int r=VIEW/GRID+1;
        for(int u=cx-r;u<=cx+r;u++)for(int v=cz-r;v<=cz+r;v++){
            int px=u*GRID+1200,pz=v*GRID-4032;
            if((px-x)*(px-x)+(pz-z)*(pz-z)>VIEW*VIEW)continue;
            require(u>=0&&u<W&&v>=0&&v<H,"lake chart extent");
            int k=v*W+u;
            if(relief[k]==0)relief[k]=(byte)(Atlas.at(px,pz).y()>=64?2:1);
            if(relief[k]==2)return true;
        }
        return false;
    }
    private void course(SkiffLines.Edge e){
        var line=e.pts();
        double prev=0,now=0,old=0,best=0;
        boolean seen=false;
        for(int k=2;k<line.size();k+=2){
            int x=line.get(k-2),z=line.get(k-1),dx=line.get(k)-x,dz=line.get(k+1)-z;
            double length=hypot(dx,dz);
            int n=(int)ceil(length/12.);
            for(int j=0;j<n;j++){
                double t=(j+.5)/n,a=x+t*dx,b=z+t*dz;
                boolean existing=original(a,b),near=existing;
                samples++;
                for(var s:LakeSpot.ALL){
                    double distance=hypot(a-s.x,b-s.z);
                    if(distance<=VIEW){near=true;seen=true;}
                    if(distance<=135)sites|=1<<(s.id-1);
                }
                prev=existing?0:prev+length/n;
                now=near?0:now+length/n;
                old=max(old,prev);best=max(best,now);
            }
            // Include corners and bound displacement from the nearest sample
            // by half the longitudinal step. SkiffLines also checks each
            // rounded block and the 5-wide swath used by the chart.
            int m=(int)ceil(length);
            for(int j=0;j<=m;j++){
                double t=j/(double)m,a=x+t*dx,b=z+t*dz;
                for(var s:LakeSpot.ALL){
                    double p=max(0,abs(a-s.x)-LakeSpot.EDGE),q=max(0,abs(b-s.z)-LakeSpot.EDGE);
                    minimum=min(minimum,hypot(p,q)-.5);
                }
            }
        }
        require(best<=old+.01&&best<=2100,"unmarked lake course "+e.a()+"-"+e.b()+" gap="+best);
        before=max(before,old);after=max(after,best);lines++;
        if(best<old-.5)changed++;
        if(seen)touches++;
        System.out.println("LAKE_REACH "+e.a()+"-"+e.b()+" open="+round(old)+".."+round(best));
    }
    private void check(List<SkiffLines.Edge> edges){
        for(var b:Outflow.lights())hint(b.x(),b.z());
        for(var b:Atlas.graph.places)hint(b.x(),b.z());
        for(var b:Atlas.graph.spans)hint(b.x,b.z);
        // Project the outer heads and the platform, not the coordinates
        // of the settlement at the landward end of the quay.
        for(var h:HarbourPlan.ALL)if(h.id<4){
            for(int side:new int[]{-1,1}){
                int u=h.tip(side),v=h.end(side);
                hints.add(new int[]{h.x(u,v),h.z(u,v)});
            }
            hints.add(new int[]{h.x(0,170),h.z(0,170)});
        }
        for(var s:LakeSpot.ALL){
            require(s.id==++id&&s.turn>=0&&s.turn<4,"lake site id");
            int r=LakeSpot.EDGE;
            for(int u=-r;u<=r;u++)for(int v=-r;v<=r;v++){
                int x=s.x(u,v),z=s.z(u,v);
                var c=Atlas.at(x,z);
                require(c.water()&&!c.road()&&!c.quay()&&!c.span()&&!c.spur()&&!c.reserved(),"protected lake floor "+s.id);
                require(s.u(x,z)==u&&s.v(x,z)==v,"rotated lake site "+s.id);
                int y=s.bed(u,v,c.bed());
                require(y>=c.bed()&&y<=SEA+4&&SEA-c.bed()>=10,"lake foundation "+s.id);
                if(abs(u)==r||abs(v)==r)require(y==c.bed(),"lake seam "+s.id);
                if(s.type==LakeSpot.Type.MILL&&abs(u)<=6&&v>=-1&&v<=3)
                    require(y==SEA-1,"grounded keel "+u+"/"+v);
                columns++;
            }
        }
        for(var e:edges)if(e.kind()==8)course(e);
        System.out.printf(Locale.ROOT,"SHALLOWS %d sites, %d columns, %d routes, %d samples, links=%d improved=%d open=%d..%d spare>=%.2f%n",
                id,columns,lines,samples,touches,changed,round(before),round(after),minimum);
        require(id==8&&sites==255&&lines==21&&minimum>=30,"shallow coverage or clearance");
    }
    static void verify(List<SkiffLines.Edge> edges){new LakeAudit().check(edges);}
}
