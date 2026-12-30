package cn.crownatlas;

import java.util.*;
import static cn.crownatlas.ReefFoot.*;
import static cn.crownatlas.SeaOutlook.*;
import static cn.crownatlas.Relief.SEA;
import static java.lang.Math.*;

/** Bound actual overburden and examine both sides of every chunk edge. */
public final class ReefFootCheck {
    private static void require(boolean ok,String what,int id){
        if(!ok)throw new AssertionError(what+" at "+id);
    }
    public static void main(String[] args){
        int outer=0,writes=0,maxChunk=0,lo=Integer.MAX_VALUE,slopes=0;
        Set<Integer> profile=new HashSet<>();
        for(var s:sites()){
            var bedrock=ReefFoot.of(s);
            var chunks=new HashMap<Long,Integer>();
            int run=0,neck=0,mid=0,total=0,hash=0;
            for(int u=-REACH;u<=REACH;u++)for(int v=-REACH;v<=REACH;v++){
                int x=s.wx(u,v),z=s.wz(u,v),i=column(u,v);
                require(chunk(x>>4,z>>4)==s&&s.u(x,z)==u&&s.v(x,z)==v,"lookup",s.id());
                var a=Atlas.at(x,z);
                int b=a.bed(),y=bedrock.top(i,b);
                require(y>=b&&y<=max(b,SEA-4)&&bedrock.top(i,SEA)==SEA,"crown",s.id());
                require(y==b||a.water()&&!a.span()&&!a.spur()&&!a.reserved()&&!a.quay()&&!a.road(),"overlap",s.id());
                if(u*u+v*v>=REACH*REACH||s.form()==Form.ARCH&&abs(u)<=3)
                    require(y==b,"exposed edge or passage",s.id());
                if(y==b)continue;
                int cost=y-b;
                chunks.merge(((long)(x>>4)<<32)^((z>>4)&0xffffffffL),cost,Integer::sum);
                total+=cost;
                hash=31*hash+i*37+cost;
                if(abs(u)>R||abs(v)>R){
                    lo=min(lo,SEA-y);
                    require(y<=SEA-10,"navigable depth",s.id());
                    outer++;
                }
                if(y>=SEA-8)neck++;
                if(cost*2>=SEA-b)mid++;
                if(cost>=2&&y<SEA-11){slopes++;run++;}
            }
            System.out.println("SLOPE "+s.id()+" vol="+total+" shallow="+neck+" mid="+mid+" deep="+run);
            require(total>600&&neck>5&&mid>0&&run>=32,"no sloped bed "+total+" neck="+neck+" mid="+mid,s.id());
            require(profile.add(hash),"duplicate base",s.id());
            writes+=total;maxChunk=max(maxChunk,Collections.max(chunks.values()));
        }
        require(maxChunk<=256*(SEA-4-17)&&outer>33000&&slopes>30000,"budget",0);
        System.out.println("REEF_FOOT_OK outcrops="+profile.size()+" outside="+outer+" water="+lo+" slopes="+slopes+
                " writes="+writes+" maxChunk="+maxChunk);
    }
}
