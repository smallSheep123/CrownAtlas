package cn.crownatlas;

import static java.lang.Math.*;

public final class StreetAttentionCheck {
    private static int n;
    private static void check(boolean ok,String reason){
        n++;
        if(!ok)throw new AssertionError(reason);
    }
    public static void main(String... args){
        for(int yaw=-720;yaw<=720;yaw+=3){
            double x=-sin(toRadians(yaw)),z=cos(toRadians(yaw));
            check(StreetAttention.inView(5.49*x,0,5.49*z,yaw,false,true),"missed passer");
            check(!StreetAttention.inView(5.51*x,0,5.51*z,yaw,false,true),"acquired early");
            check(StreetAttention.inView(6.99*x,0,6.99*z,yaw,true,true),"released early");
            check(!StreetAttention.inView(7.01*x,0,7.01*z,yaw,true,true),"watched too far");
            check(!StreetAttention.inView(-x,0,-z,yaw,true,true),"head turned behind");
            check(!StreetAttention.inView(z,0,-x,yaw,false,true),"peripheral start");
            check(StreetAttention.inView(z,0,-x,yaw,true,true),"lost passing target");
            check(!StreetAttention.inView(4.01*x,0,4.01*z,yaw,true,false),"long-distance chatter");
            check(!StreetAttention.inView(x,2.6,z,yaw,true,true),"watched another floor");
            check(!StreetAttention.inView(0,0,0,yaw,false,true),"coincident head");
        }
        boolean[] holds=new boolean[36];
        for(int id:new int[]{0,-1,1,-111,Integer.MIN_VALUE,Integer.MAX_VALUE})
            for(int t=1;t<24000;t+=19){
                int h=StreetAttention.hold(id,t,true);
                int g=StreetAttention.hold(id,t,false);
                int pause=StreetAttention.pause(id,t);
                check(h>=17&&h<=35&&g>=11&&g<=19,"duration");
                check(pause>=83&&pause<=171,"no break between looks");
                holds[h]=true;
            }
        for(int i=17;i<=35;i++)check(holds[i],"same beat");
        check(!StreetAttention.inView(Double.NaN,0,5,0,false,true),"non-finite");
        System.out.println("STREET_ATTENTION_OK checks="+n+" hold=17..35");
    }
}
