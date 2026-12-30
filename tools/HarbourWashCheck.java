package cn.crownatlas;

import static cn.crownatlas.StormWake.*;
import static java.lang.Math.*;

public final class HarbourWashCheck {
    private static final class Bay implements HarbourWash.Sounding,StormWake.Ink {
        final HarbourPlan h;
        boolean lit,loaded=true,missing;
        int probes,quads,points,amber,foam,spray;
        Bay(HarbourPlan h){this.h=h;}
        @Override public int sample(int x,int z){
            probes++;
            if(!loaded)return -1;
            int u=h.u(x,z),v=h.v(x,z),side=u<0?-1:1;
            if(missing&&(u&3)==0)return -1;
            var span=MoleSection.at(h,side,v);
            int e=span.edge(abs(u));
            return e<=0||e<=3&&span.batter(abs(u),e)?1:0;
        }
        @Override public boolean light(int x,int y,int z){
            probes++;
            return loaded&&lit;
        }
        @Override public boolean ready(int x,int z){return loaded&&(!missing||(h.u(x,z)&3)!=0);}
        @Override public void tile(int index){require(index>=0&&index<16,"texture");}
        @Override public void point(double x,double y,double z,int tone,double alpha){
            require(loaded&&Double.isFinite(x+y+z+alpha)&&alpha>=0&&alpha<=1,"unsafe vertex");
            if(tone>=HarbourWash.AMBER){require(lit&&y>64,"floating lamp");amber++;}
            else if(tone==SPRAY){require(y>=SURFACE&&y<65,"spray height");spray++;}
            else{require(y>SURFACE&&y<64,"on water");foam++;}
            points++;
            if(points%4==0)quads++;
        }
    }
    private static void require(boolean b,String why){if(!b)throw new AssertionError(why);}
    public static void main(String... args){
        int frames=0,maximum=0,peak=0,worst=0,visible=0;
        for(var h:HarbourPlan.ALL){
            for(int side:new int[]{-1,1}){
                int end=h.end(side),tip=h.tip(side);
                int x=h.x(tip,end+26),z=h.z(tip,end+26);
                require(HarbourWash.near(x,67,z)==h&&HarbourWash.near(x,62,z)==null,"locality");
                for(int quality:new int[]{FULL,LOW}){
                    Bay bay=new Bay(h);
                    var tide=new HarbourWash(h);
                    int before=0;
                    for(int i=0;i<840;i++){
                        if(i==120)bay.lit=true;
                        if(i==330)bay.missing=true;
                        if(i==465)bay.loaded=false;
                        if(i==565){bay.loaded=true;bay.missing=false;}
                        bay.probes=0;
                        tide.tick(bay,x,z,i,i<235?0:1,i>=275?1:0,quality);
                        require(tide.readings==bay.probes&&bay.probes<=(quality==FULL?48:21),"scan burst");
                        worst=max(worst,bay.probes);
                        int quads=bay.quads;
                        tide.emit(bay,bay,quality,.25,i<120?1:.2,x,67,z,-h.vx,0,-h.vz);
                        int total=bay.quads-quads;
                        require(bay.points%4==0&&total==tide.foam+tide.spray+2*tide.lampCount,"partial strip");
                        require(total<=(quality==FULL?HarbourWash.FULL_LIMIT:HarbourWash.LOW_LIMIT),"limit");
                        if(!bay.loaded||i<120)require(tide.lampCount==0,"unlit glow");
                        if(!bay.loaded)require(total==0,"unloaded");
                        if(i>15&&i<120)before+=tide.foam;
                        if(i>120&&i<300)visible+=tide.lampCount;
                        maximum=max(maximum,total);
                        if(quality==LOW){peak=max(peak,total);require(tide.spray==0,"low detail");}
                        frames++;
                    }
                    require(before>0&&bay.amber>0&&bay.foam>0,"never seen "+h.id+" "+side);
                    tide.emit(bay,bay,NONE,.75,1,x,67,z,0,0,1);
                    require(tide.foam+tide.spray+tide.lampCount==0,"minimal");
                }
            }
        }
        require(!PierLights.add(-24,174)&&!PierLights.lime(-24,192)&&!PierLights.add(-24,192)&&!PierLights.add(-24,204)
                &&!PierLights.add(-24,210)&&!PierLights.add(26,198),"occupied post");
        require(HarbourWash.near(0,70,64)==null,"inland");
        System.out.println("HarbourWashCheck frames="+frames+" max="+maximum+" low="+peak+
                " peakProbes="+worst+" lights="+visible);
    }
}
