package cn.crownatlas;

import net.minecraft.world.level.block.Block;

/** Streets double as places to trade. The travel band narrows into back
 * alleys and divides at the market islands and the town's local landmark. */
final class ForumSurface {
    private ForumSurface(){}
    static void paint(Painter p,SettlementPlan plan){
        var f=plan.forum;
        var c=plan.streets.city;
        var t=plan.t;
        int tx=t.x(),tz=t.z();
        Block trim=StreetPaving.trim(c.style);
        if(!p.intersects(tx-66,tz-66,tx+66,tz+66))return;
        int x=tx+f.x,z=tz+f.z;
        if(p.intersects(x-2,z-2,x+2,z+2)){
            int y=p.ground(x,z)+1;
            p.box(x-2,y-2,z-2,x+2,y,z+2,trim);
            ForumLandmark.paint(p,c,x,y,z);
        }
        int rx=(f.gate&1)==0?3:1,rz=4-rx;
        for(int i=0;i<f.stands.size();i++){
            int[] island=f.stands.get(i);
            int u=tx+island[0],v=tz+island[1];
            if(!p.intersects(u-rx,v-rz,u+rx,v+rz))continue;
            RelicSite site=new RelicSite(p,u,v,f.gate,t.id());
            site.pad(0,0,3,1,0,trim);
            MarketStalls.paint(site,c.style,f.procession.get(i));
        }
    }
}
