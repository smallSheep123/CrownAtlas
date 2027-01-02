package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import static cn.crownatlas.Routes.*;
import static java.lang.Math.abs;

/** R1a: arc-length positions and travel frames on a directed road polyline.
 * Covers east-west, north-south, bends, reversing sections, duplicates, empty
 * and invalid input, both ends, reversal, parallel neighbours, and the two
 * survey roads in both directions. Pure arithmetic; no game is launched. */
public final class MarchLineCheck {
    private static int checks,pitfalls;
    private static void check(boolean good,Object reason){checks++;if(!good)throw new AssertionError(reason);}
    private static void near(double a,double b,double eps,Object why){check(abs(a-b)<=eps,why+" "+a+" vs "+b);}
    private static List<Point> line(double...xz){
        var l=new ArrayList<Point>();
        for(int i=0;i<xz.length;i+=2)l.add(new Point(xz[i],xz[i+1]));
        return l;
    }
    /** Unit tangent, and right = tangent rotated clockwise seen from above. */
    private static void perpendicular(MarchLine.Frame f){
        check(abs(Math.hypot(f.tx(),f.tz())-1)<1e-9||f.tx()==0&&f.tz()==0,"unit tangent "+f);
        check(abs(f.rx()+f.tz())<1e-12&&abs(f.rz()-f.tx())<1e-12,"right is tangent rotated "+f);
    }
    private static MarchLine dot0(){return new MarchLine(line(2,2));}
    private static MarchLine.Frame on(MarchLine m,double metres){
        var f=m.at(metres);
        perpendicular(f);
        check(abs(f.metres()-Math.max(0,Math.min(m.length,metres)))<1e-12,"clamped mileage "+f);
        return f;
    }
    private static void liesOn(List<Point> l,MarchLine.Frame f){
        var p=new Point(f.x(),f.z());
        boolean on=false;
        for(int i=1;i<l.size();i++){
            var a=l.get(i-1);var b=l.get(i);
            if(a.dist(p)+b.dist(p)-a.dist(b)<1e-6){on=true;break;}
        }
        check(on,"frame off its own line "+f);
    }

    public static void main(String[] args){
        // East-west and north-south: position, heading and the right-hand side.
        var ew=new MarchLine(line(0,0,10,0));
        near(ew.length,10,0,"ew length");
        var f=on(ew,3);
        near(f.x(),3,0,"ew x");near(f.z(),0,0,"ew z");near(f.tx(),1,0,"ew tx");near(f.tz(),0,0,"ew tz");
        check(f.heading().equals("e"),"east heading "+f.heading());
        near(f.bearing(),90,1e-9,"east bearing");
        // Facing east the right hand points south (+z).
        near(f.offsetX(2,0),3,0,"right x");near(f.offsetZ(2,0),2,0,"right z");
        near(f.offsetX(0,1),4,0,"ahead x");near(f.offsetZ(0,1),0,0,"ahead z");
        var ns=new MarchLine(line(0,0,0,-8));
        f=on(ns,2);
        near(f.x(),0,0,"ns x");near(f.z(),-2,0,"ns z");near(f.tx(),0,0,"ns tx");near(f.tz(),-1,0,"ns tz");
        check(f.heading().equals("n"),"north heading "+f.heading());
        near(f.bearing(),0,1e-9,"north bearing");
        near(new MarchLine(line(0,0,0,9)).at(1).bearing(),180,1e-9,"south bearing");
        near(new MarchLine(line(0,0,-9,0)).at(1).bearing(),270,1e-9,"west bearing");
        check(Double.isNaN(dot0().at(0).bearing()),"still bearing");
        // Facing north the right hand points east (+x).
        near(f.offsetX(1.5,0),1.5,0,"north right x");near(f.offsetZ(1.5,0),-2,0,"north right z");

        // Bend: the outgoing segment owns the vertex; each side keeps its own tangent.
        var bend=new MarchLine(line(0,0,4,0,4,3));
        near(bend.length,7,1e-9,"bend length");
        var before=on(bend,4-1e-6);var at=on(bend,4);var after=on(bend,4+1e-6);
        check(before.heading().equals("e")&&after.heading().equals("s"),"bend sides "+before+" "+after);
        check(at.heading().equals("s"),"vertex takes outgoing segment "+at);
        near(at.x(),4,0,"vertex x");near(at.z(),0,0,"vertex z");
        near(after.x(),4,1e-5,"after x");near(after.z(),1e-6,1e-9,"after z");

        // Reversing section: mileage grows while the position comes back; the
        // two passes over the same ground must be told apart by their frames.
        var back=new MarchLine(line(0,0,10,0,4,0));
        near(back.length,16,0,"reversing length");
        var out=on(back,6);var home=on(back,14);
        near(out.x(),6,0,"out x");near(home.x(),6,0,"home x");
        check(out.heading().equals("e")&&home.heading().equals("w"),"passes differ "+out+" "+home);
        check(out.rx()==0&&out.rz()==1&&home.rx()==0&&home.rz()==-1,"right flips with travel");
        var turn=on(back,10);
        check(turn.heading().equals("w"),"turn vertex takes the return leg "+turn);

        // Reversal keeps the point and redefines right as the new traveller's right.
        var r=out.reversed();
        near(r.x(),out.x(),0,"rev x");near(r.z(),out.z(),0,"rev z");
        near(r.tx(),-out.tx(),0,"rev tx");near(r.tz(),-out.tz(),0,"rev tz");
        near(r.rx(),-out.rx(),0,"rev rx");near(r.rz(),-out.rz(),0,"rev rz");
        perpendicular(r);
        check(r.reversed().equals(out),"double reversal");
        near(r.offsetX(1,0),out.offsetX(-1,0),1e-12,"reversed right was left");
        near(r.offsetZ(1,0),out.offsetZ(-1,0),1e-12,"reversed right was left z");

        // Ends, negative and beyond-the-end mileage are clamped; frames stay finite.
        var first=on(ew,-5);near(first.x(),0,0,"negative clamps to start");near(first.metres(),0,0,"start metres");
        var last=on(ew,99);near(last.x(),10,0,"beyond clamps to end");near(last.metres(),10,0,"end metres");
        check(first.heading().equals("e")&&last.heading().equals("e"),"end headings");
        check(first.segment()==0&&last.segment()==0,"end segments");

        // Duplicates are dropped; an empty-segment line keeps its length.
        var dup=new MarchLine(line(0,0,0,0,3,0,3,0,3,0,3,4,3,4));
        near(dup.length,7,0,"duplicate length");check(dup.vertices()==3,"duplicate vertices "+dup.vertices());
        var atDup=on(dup,1);near(atDup.x(),1,0,"dup x");check(atDup.heading().equals("e"),"dup heading");
        // A single point, or nothing, is a legal zero-length line.
        var dot=new MarchLine(line(5,7));near(dot.length,0,0,"dot length");
        var dotF=on(dot,3);near(dotF.x(),5,0,"dot x");near(dotF.z(),7,0,"dot z");
        check(dotF.heading().equals("?")&&dotF.segment()==0,"dot frame");
        check(on(new MarchLine(List.of()),1).x()==0,"empty line");
        // Invalid input.
        int rejected=0;
        for(double bad:new double[]{Double.NaN,Double.POSITIVE_INFINITY,Double.NEGATIVE_INFINITY})
            try{ew.at(bad);}catch(IllegalArgumentException e){rejected++;}
        check(rejected==3,"non-finite mileage accepted");
        try{new MarchLine(null);check(false,"null line accepted");}catch(IllegalArgumentException e){checks++;}
        try{new MarchLine(line(0,Double.NaN));check(false,"NaN vertex accepted");}catch(IllegalArgumentException e){checks++;}
        try{MarchLine.of(null);check(false,"null exit accepted");}catch(IllegalArgumentException e){checks++;}
        near(dot.vertexMetres(0),0,0,"dot vertex zero is valid");
        try{new MarchLine(List.of()).vertexMetres(0);check(false,"vertex on empty accepted");}catch(IndexOutOfBoundsException e){checks++;}
        try{ew.vertexMetres(2);check(false,"vertex past end accepted");}catch(IndexOutOfBoundsException e){checks++;}

        // Parallel neighbour: positions never leave their own line, however close.
        var road=new MarchLine(line(0,0,100,0));var lane=new MarchLine(line(0,3,100,3));
        for(double m=0;m<=100;m+=7){near(road.at(m).z(),0,0,"road z");near(lane.at(m).z(),3,0,"lane z");near(lane.at(m).x(),road.at(m).x(),0,"same mileage");}
        // Projection back onto the line recovers mileage, including past a bend.
        near(road.nearest(40,5),40,1e-9,"nearest straight");
        near(bend.nearest(4,2),6,1e-9,"nearest after bend");
        near(bend.nearest(-3,0),0,1e-9,"nearest clamps to start");
        near(back.nearest(8,0),8,1e-9,"nearest picks the smaller mileage on overlap");
        near(bend.nearest(3.9,-0.2),3.9,1e-9,"nearest inside segment");

        // The cache hands back the same line for the same exit.
        var north=RegionalRoads.at(0,N);var back0=RegionalRoads.at(1,S);
        check(north!=null&&back0!=null,"green-birch exits");
        int before2=MarchLine.cached();
        var a=MarchLine.of(north);var b=MarchLine.of(north);
        check(a==b,"cache identity");check(MarchLine.cached()==before2+1,"one entry per exit");
        check(MarchLine.of(back0)!=a,"reverse exit is its own line");

        // Survey road 1: Green village north to Birch Post, then back.
        int samples=survey(north,"green->birch",0,0,-88,-766);
        samples+=survey(back0,"birch->green",-88,-766,0,0);
        // Survey road 2: Birch Post east to Deer Creek Mill, then back.
        var east=RegionalRoads.at(1,E);var west=RegionalRoads.at(4,W);
        check(east!=null&&west!=null&&east.to()==4&&west.to()==1,"birch-lea exits");
        samples+=survey(east,"birch->lea",-88,-766,778,-747);
        samples+=survey(west,"lea->birch",778,-747,-88,-766);

        // Projection contract (Codex review, round 1): a fold keeps the smaller
        // mileage, a vertex projects to its own length and so to its outgoing
        // segment, and every internal vertex of every directed exit does too.
        var fold=new MarchLine(line(0,0,22,0,0,0));
        near(fold.nearest(15,0),15,1e-9,"fold tie keeps smaller mileage");
        check(fold.at(fold.nearest(15,0)).segment()==0,"fold tie stays on the first pass");
        var turnV=new MarchLine(line(0,0,0.1,2.1,3,2.1));
        near(turnV.nearest(0.1,2.1),turnV.vertexMetres(1),0,"vertex projects to its own length");
        check(turnV.at(turnV.nearest(0.1,2.1)).segment()==1,"vertex takes outgoing segment");
        near(fold.nearest(15,0.5),15,1e-9,"off-line point above the fold picks first pass");
        int corners=projection();
        check(corners>0,"no internal vertices scanned");
        check(pitfalls>0,"naive length-minus-mileage never mis-segments; mirror rule undocumented");

        System.out.printf("MARCH_LINE_OK checks=%d cached=%d samples=%d corners=%d naiveMisseg=%d north=%.1f east=%.1f%n",
                checks,MarchLine.cached(),samples,corners,pitfalls,a.length,MarchLine.of(east).length);
    }

    /** Every internal vertex of every directed exit must project back onto its own
     * length, hence its outgoing segment; the reverse line's vertex n-1-i is the
     * same ground. Returns the number of internal vertices scanned. */
    private static int projection(){
        int directions=0,corners=0;
        for(int town=0;town<Atlas.graph.towns.size();town++)for(int dir=0;dir<4;dir++){
            var exit=RegionalRoads.at(town,dir);
            if(exit==null)continue;
            directions++;
            var m=MarchLine.of(exit);
            var reverse=MarchLine.of(RegionalRoads.at(exit.to(),exit.back()));
            check(m.vertices()==reverse.vertices(),"opposite vertex count "+town+" "+dir);
            near(reverse.length,m.length,1e-7,"opposite length "+town+" "+dir);
            for(int i=1;i<m.vertices();i++){
                double walked=m.vertexMetres(i);
                var expected=m.at(walked);
                var projected=m.at(m.nearest(expected.x(),expected.z()));
                check(expected.segment()==projected.segment(),
                        "projection at "+town+"->"+exit.to()+" vertex "+i+" expected seg "+expected.segment()+" got "+projected.segment());
                // R1b rule: reverse vertex n-1-i is the same ground as forward vertex i.
                // Index by vertex, not by segment: the last vertex has segment n-2 but
                // index n-1. Never use length-minus-mileage, which can land a segment early.
                int mirror=reverse.vertices()-1-i;
                var known=reverse.at(reverse.vertexMetres(mirror));
                int knownSegment=Math.min(mirror,reverse.vertices()-2);
                check(known.segment()==knownSegment&&Math.hypot(known.x()-expected.x(),known.z()-expected.z())<1e-7,
                        "mirrored vertex "+town+" "+dir+" i="+i+" fwd="+expected+" rev="+known);
                // Diagnostic: how often the naive length-minus-mileage lands a segment early.
                if(reverse.at(reverse.length-walked).segment()!=knownSegment)pitfalls++;
                corners++;
            }
        }
        check(directions>400,"directed exits scanned "+directions);
        return corners;
    }

    /** Samples a real exit; every frame lies on its own polyline, and turning
     * around here agrees with the opposite Exit at the mirrored mileage. */
    private static int survey(RegionalRoads.Exit e,String name,int fx,int fz,int tx,int tz){
        var m=MarchLine.of(e);
        check(abs(m.length-e.metres())<=1.0,name+" length "+m.length+" vs metres "+e.metres());
        var l=e.line();
        var opposite=RegionalRoads.at(e.to(),e.back());
        check(opposite!=null&&opposite.to()==e.from()&&opposite.back()==e.dir(),name+" opposite exit");
        var opp=MarchLine.of(opposite);
        near(opp.length,m.length,1e-9,name+" opposite length");
        var start=on(m,0);var end=on(m,m.length);
        near(start.x(),fx,1e-9,name+" start x");near(start.z(),fz,1e-9,name+" start z");
        near(end.x(),tx,1e-9,name+" end x");near(end.z(),tz,1e-9,name+" end z");
        liesOn(l,start);liesOn(l,end);
        // The opposite line's ends are this line's ends swapped.
        near(opp.at(0).x(),tx,1e-9,name+" opp start x");near(opp.at(opp.length).x(),fx,1e-9,name+" opp end x");
        int n=0;
        for(double s=0;s<=1.0;s+=1.0/24){
            double mileage=s*m.length;
            var f=on(m,mileage);liesOn(l,f);n++;
            // Same ground from the other Exit: position matches, heading is the
            // reverse, and its right is this frame's former left.
            var g=on(opp,m.length-mileage);n++;
            near(g.x(),f.x(),1e-9,name+" opposite x @"+mileage);
            near(g.z(),f.z(),1e-9,name+" opposite z @"+mileage);
            near(g.tx(),-f.tx(),1e-9,name+" opposite tx @"+mileage);
            near(g.tz(),-f.tz(),1e-9,name+" opposite tz @"+mileage);
            near(g.rx(),-f.rx(),1e-9,name+" opposite rx @"+mileage);
            near(g.rz(),-f.rz(),1e-9,name+" opposite rz @"+mileage);
            // Projection recovers the mileage on a road that never doubles back.
            near(m.nearest(f.x(),f.z()),mileage,1e-6,name+" projection @"+mileage);
        }
        // Heading diversity in 15-degree bins: the road really turns.
        var bins=new java.util.HashSet<Integer>();
        double lo=360,hi=0;
        for(double s=0;s<=1.0;s+=1.0/400){double b=m.at(s*m.length).bearing();bins.add((int)Math.floor(b/15));lo=Math.min(lo,b);hi=Math.max(hi,b);}
        check(bins.size()>=3,name+" turns "+bins);
        System.out.println("  "+name+" metres="+e.metres()+" line="+m.length+" vertices="+m.vertices()+" bearings="+String.format("%.0f..%.0f",lo,hi)+" bins="+bins.size());
        return n;
    }
}
