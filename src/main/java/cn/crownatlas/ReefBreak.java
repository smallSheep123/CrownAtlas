package cn.crownatlas;

import static cn.crownatlas.StormWake.*;
import static java.lang.Math.*;

/** The tide runs up a stone face, then breaks back into the next free
 * water cell. The sampled shoreline follows actual blocks, including
 * variations of old save files and holes through a rock arch. */
final class ReefBreak {
    private static final int R=SeaOutlook.R+2,D=2*R+1,N=D*D;
    static final int HIGH_LIMIT=144,LOW_LIMIT=54;
    private static final int[] STEP={1,D,-1,-D},DX={1,0,-1,0},DZ={0,1,0,-1};
    final SeaOutlook.Site site;
    private final byte[] sample=new byte[N];
    private final int[] edges=new int[4*N];
    private int cursor,count;
    private boolean dirty;
    private double angle,time,storm;
    int probes,foam,spray;
    ReefBreak(SeaOutlook.Site site){
        this.site=site;
        java.util.Arrays.fill(sample,(byte)-1);
    }
    void tick(HarbourWash.Sounding level,int mode,double clock,double rain,double thunder){
        time=clock;angle=bearing(time);storm=squall(rain,thunder);
        probes=0;
        if(mode==NONE)return;
        int n=mode==LOW?16:32;
        while(probes<n){
            int i=cursor;
            // Coprime with the square width. Never read a patch all at once.
            cursor=(cursor+83)%N;
            byte k=(byte)level.sample(site.x()+i%D-R,site.z()+i/D-R);
            probes++;
            if(k!=sample[i]){sample[i]=k;dirty=true;}
        }
        if(!dirty)return;
        count=0;dirty=false;
        for(int row=2;row<D-2;row++)for(int col=2;col<D-2;col++){
            int i=row*D+col;
            if(sample[i]!=1)continue;
            for(int d=0;d<4;d++){
                int j=i+STEP[d];
                if(sample[j]==0)edges[count++]=(i<<2)|d;
            }
        }
    }
    private static int bit(int x,int z,int minX,int minZ){
        return 1<<(((x>>4)-minX)+3*((z>>4)-minZ));
    }
    private int loaded(HarbourWash.Sounding level,int minX,int minZ){
        int mask=0;
        for(int z=minZ;z<=(site.z()+R)>>4;z++)for(int x=minX;x<=(site.x()+R)>>4;x++)
            if(level.ready(x<<4,z<<4))mask|=1<<(x-minX+3*(z-minZ));
        return mask;
    }
    void emit(HarbourWash.Sounding level,Ink ink,int mode,double partial,double x,double y,double z,
              double lookX,double lookY,double lookZ){
        foam=spray=0;
        if(mode==NONE||y<=SURFACE||count==0)return;
        int budget=mode==LOW?LOW_LIMIT:HIGH_LIMIT;
        int minX=(site.x()-R)>>4,minZ=(site.z()-R)>>4;
        int mask=loaded(level,minX,minZ);
        if(mask==0)return;
        double windX=cos(angle),windZ=sin(angle),now=time+partial;
        double swell=now*.044+site.id()*.93;
        for(int k=0;k<count&&budget>0;k++){
            int i=edges[k]>>2,d=edges[k]&3;
            int bx=site.x()+i%D-R,bz=site.z()+i/D-R;
            int ux=DX[d],uz=DZ[d],wx=bx+ux,wz=bz+uz;
            if((bit(bx,bz,minX,minZ)&mask)==0||(bit(wx,wz,minX,minZ)&mask)==0)continue;
            double dx=wx+.5-x,dz=wz+.5-z,dy=SURFACE-y;
            if(dx*lookX+dz*lookZ+dy*lookY< -1)continue;
            // The far face of the rock cannot break a visible wave.
            if(dx*ux+dz*uz>3)continue;
            double r=sqrt(dx*dx+dz*dz+dy*dy);
            if(r>=91)continue;
            double a=wx+.5-ux*.483,c=wz+.5-uz*.483;
            int seed=i*41+d*357+site.id()*323;
            double facing=(1-ux*windX-uz*windZ)*.5;
            double phase=swell-.33*((wx-site.x())*windX+(wz-site.z())*windZ)+.24*sin(seed);
            double pulse=.5+.5*sin(phase);
            double impact=pulse*pulse;
            double fade=PierLights.fade(r,91,19);
            double force=fade*(.29+.71*facing)*(.54+.40*impact+.06*storm);
            if(force<.078||(facing<.26&&(seed&1)==0&&impact<.4))continue;
            boolean open=sample[i+STEP[d]*2]==0&&(bit(wx+ux,wz+uz,minX,minZ)&mask)!=0;
            double w=.28+.34*facing+(.16+.58*facing+.45*storm)*pulse;
            w=min(open?1.88:.96,w);
            ink.tile(8+((seed>>>1)&3));
            double span=.28+.15*facing+.06*impact;
            HarbourWash.quad(ink,a,SURFACE+.018,c,uz*span,-ux*span,ux*w,0,uz*w,FROTH,min(1,force*1.31));
            budget--;foam++;
            if(budget==0||mode==LOW||r>53||impact<.11)continue;
            ink.tile(12+((seed>>>2)&3));
            double f=.49*w;
            HarbourWash.quad(ink,a+f*ux,SURFACE+.035,c+f*uz,uz*.44,-ux*.44,
                    ux*f,0,uz*f,CREST,force*impact*PierLights.fade(r,53,12));
            budget--;foam++;
            if(budget==0||r>31||facing<.38||impact<.71||(seed&3)==1)continue;
            // A short parabolic burst of separate pixel clusters. Never stretch
            // a single sprite all the way from the tide mark to the apex.
            double flight=max(0,min(1,(cos(phase)+.74)*.68));
            double arc=(.35+.28*facing+.54*storm)*4*flight*(1-flight);
            ink.tile(3);
            for(int j=0;j<2&&budget>0;j++){
                double out=.1+flight*(.34+.22*j);
                double bias=(j==0?-.18:.18)*flight;
                double lift=arc*(j==0?.83:.54);
                double size=.118+.038*j;
                HarbourWash.quad(ink,a+out*ux+bias*uz,SURFACE+.05+lift,c+out*uz-bias*ux,
                        size*uz,-size*ux,.042*ux,2*size,.042*uz,SPRAY,
                        (impact-.71)/.29*force*PierLights.fade(r,31,9));
                budget--;spray++;
            }
        }
    }
}
