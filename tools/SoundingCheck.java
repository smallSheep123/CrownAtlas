package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.Sounding.*;

/** Pure vessel motion and real atlas columns, plus shaped test shoals.
 * No world, player, filesystem, chunk lookup or Minecraft process. */
public final class SoundingCheck {
    private static int casts,shoals,deep,limited,samples,maximum,lo=100,hi;
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    private static int measured(int x,int z,int cap){
        samples++;
        return min(cap,max(0,Relief.SEA-Atlas.at(x,z).bed()));
    }
    private static boolean room(VesselCourse c){
        for(int side:new int[]{-1,1}){
            var turn=c;
            for(int i=0;i<138;i++){
                if(i==78)turn=turn.order(true,2,side,false);
                turn=turn.tick();
                if(turn.anchor())return false;
            }
        }
        return true;
    }
    private static void station(VesselCourse c,boolean turn){
        var f=ShipFrame.of(c.x(),c.z(),c.yaw());
        check(waters(c),"no measurement");
        for(int side:new int[]{-1,1}){
            check(Sounding.station(f,f.wx(3*side,7),f.wz(3*side,7))==side,"bow");
            check(Sounding.station(f,f.wx(3*side,-7),f.wz(3*side,-7))==0,"aft");
            check(aimed(f,side,f.c()*side*.80,-.6,f.s()*side*.80),"aim");
            check(!aimed(f,-side,f.c()*side*.80,-.6,f.s()*side*.80),"wrong gunwale");
            int before=samples;
            var lead=cast(f,side,SoundingCheck::measured);
            check(lead!=null&&lead.depth()>0&&!lead.ready(lead.fall()-1)&&lead.ready(lead.fall())&&
                    lead.ready(lead.fall()+SLACK)&&!lead.ready(lead.fall()+SLACK+1),"lead timing");
            lo=min(lo,lead.depth());hi=max(hi,lead.depth());
            check(cast(f,side,(x,z,n)->UNKNOWN)==null&&cast(f,side,(x,z,n)->0)==null,"dry or unobserved");
            check(reel(lead,c,(x,z,n)->UNKNOWN)==null,"unloaded cast");
            var n=c;
            for(int t=0;t<lead.fall()+7;t++)n=n.tick();
            if(lead.clear(ShipFrame.of(n.x(),n.z(),n.yaw()))){
                var answer=reel(lead,n,SoundingCheck::measured);
                check(answer!=null&&answer.depth()==lead.depth(),"moved depth");
                if(answer.advice()!=Advice.DEEP)shoals++;else deep++;
            }else limited++;
            casts++;
            maximum=max(maximum,samples-before);
            if(!turn)continue;
            for(int deeper:new int[]{-1,0,1}){
                Columns shelf=(x,z,k)->{
                    double u=f.u(x+.5,z+.5),v=f.v(x+.5,z+.5);
                    return min(k,v>=67&&u*deeper<2?3:21);
                };
                var mark=cast(f,side,shelf);
                var result=reel(mark,c,shelf);
                Advice expected=deeper==0?Advice.SHOAL:deeper>0?Advice.PORT:Advice.STARBOARD;
                check(result.advice()==expected&&result.ahead()==3,"wrong helm "+c+" "+result+" expected "+expected);
                Columns near=(x,z,k)->min(k,f.v(x+.5,z+.5)>=20?2:21);
                check(reel(cast(f,side,near),c,near).advice()==Advice.SHOAL,"late turn");
                Columns lost=(x,z,k)->abs(f.u(x+.5,z+.5))>5&&f.v(x+.5,z+.5)>46?UNKNOWN:shelf.depth(x,z,k);
                check(reel(cast(f,side,lost),c,lost).advice()==Advice.SHOAL,"blind advice");
            }
        }
    }
    public static void main(String[] args){
        for(int leg:new int[]{45,54,67,76,78,87}){
            int from=leg/10,to=leg%10;
            var lane=SailingLane.between(from,to);
            check(!waters(VesselCourse.start(from,to)),"berth");
            boolean clear=false;
            for(int at=MIN;at<=lane.length()-MIN;at+=96){
                var p=lane.at(at);
                var c=new VesselCourse(from,to,at,p.x(),p.z(),p.yaw(),.5,0,false,2,false);
                boolean straight=!clear&&lane.curvatureLimit(at,at+75)==0&&at>3000&&Tidewater.reach((int)p.x(),(int)p.z())==null;
                if(leg==67&&at==7005){
                    var f=ShipFrame.of(c.x(),c.z(),c.yaw());
                    Columns marker=(x,z,cap)->min(cap,f.v(x+.5,z+.5)>=67&&abs(f.u(x+.5,z+.5))<2?2:21);
                    check(!room(c)&&reel(cast(f,1,marker),c,marker).advice()==Advice.SHOAL,"turn into light");
                }
                if(straight)straight=room(c);
                station(c,straight);
                clear|=straight;
            }
            check(clear,"no tested turning window "+leg);
        }
        check(maximum<=174&&limited<casts/20&&deep>1700,"coverage");
        System.out.printf("SOUNDING_OK casts=%d deep=%d shoals=%d shifts=%d min=%d max=%d maxColumns=%d%n",casts,deep,shoals,limited,lo,hi,maximum);
    }
}
