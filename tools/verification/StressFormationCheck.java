package cn.crownatlas;

import java.nio.file.Path;
import java.util.*;

/** No client or server. Optional argument: region directory of a closed
 * Sandford QA world. Reuse the existing read-only block palette reader. */
public final class StressFormationCheck {
    private static void expect(boolean b,String message){if(!b)throw new AssertionError(message);}
    private static void inspect(SandFieldCheck surface,int size){
        var at=new HashSet<Long>();
        int north=0,bows=0;
        double grade=0;
        for(int i=0;i<size;i++){
            int x=StressFormation.x(i),start=StressFormation.z(i,true),end=StressFormation.z(i,false);
            int dir=StressFormation.wheat(i)?1:-1;
            if(dir==1)north++;
            if(SandFront.bow(i%SandFront.MAX))bows++;
            expect(dir*(end-start)==10,"wrong advance "+i);
            double previous=surface.marchFeet(x,start);
            for(int d=0;d<=10;d++){
                int z=start+d*dir;
                long key=(((long)d<<32)|(x<<16)|z);
                expect(at.add(key),"overlap "+i+" at "+x+","+z);
                double sole=surface.marchFeet(x,z);
                grade=Math.max(grade,Math.abs(sole-previous));
                expect(Math.abs(sole-previous)<=1.01,"cliff "+i+" at "+x+","+z);
                expect(Math.abs(sole-Atlas.at(x,z).y()-1)<=1.01,"unsupported "+i+" at "+x+","+z);
                previous=sole;
            }
        }
        expect(north*2==size&&bows*3==size&&at.size()==size*11,"wrong roster");
        System.out.printf(Locale.ROOT,"STRESS_TOPOLOGY_OK side=%d footfalls=%d grade=%.2f%n",north,at.size(),grade);
    }
    public static void main(String[] args){
        var surface=new SandFieldCheck(args.length==0?null:new SandFieldCheck.Saved(Path.of(args[0])));
        inspect(surface,96);inspect(surface,192);
        // An interval cannot be assigned to the wrong completed tick.
        var w=new StressWindow("quiet",-4,3);
        for(int i=0;i<3;i++){
            w.observe(i-4,new StressWindow.Tick(StressFormation.Count.EMPTY,1,1,1,0,1));
            w.frame(100+i,0,0);w.interval(i-4,1);
        }
        w.close();w.validate(96);
        boolean rejected=false;
        try{w.interval(-2,1);}catch(IllegalStateException expected){rejected=true;}
        expect(rejected,"duplicate interval");
    }
}
