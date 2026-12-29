package cn.crownatlas;

import java.util.ArrayDeque;

/** Only positions the player occupied while physically on a moving deck.
 * Dots are never joined across land, interruptions, deaths or fast changes. */
final class SurveyWake {
    static final int CAP=1024;
    private static final int GAP=24;
    private final ArrayDeque<Integer> points=new ArrayDeque<>();
    boolean note(int x,int z){
        if(!SurveySheet.inside(x,z))return false;
        var prev=points.peekLast();
        if(prev!=null){
            int dx=SurveySheet.x(prev)-x,dz=SurveySheet.z(prev)-z;
            if(Math.abs(dx)<GAP&&Math.abs(dz)<GAP&&dx*dx+dz*dz<GAP*GAP)return false;
        }
        if(points.size()==CAP)points.removeFirst();
        points.addLast(SurveySheet.key(x,z));
        return true;
    }
    boolean empty(){return points.isEmpty();}
    int[] snapshot(){
        int[] out=new int[points.size()];
        int i=0;
        for(int p:points)out[i++]=p;
        return out;
    }
    void restore(int[] entries,SurveySheet sheet){
        if(entries.length>CAP||!empty())throw new IllegalArgumentException("Bad sailing history");
        for(int p:entries){
            int x=SurveySheet.x(p),z=SurveySheet.z(p);
            if(!sheet.known(x,z)||!note(x,z))throw new IllegalArgumentException("Bad sea position");
        }
    }
}
