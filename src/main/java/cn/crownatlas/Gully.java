package cn.crownatlas;

import java.io.*;
import java.util.*;
import java.util.zip.InflaterInputStream;
import static java.lang.Math.*;
import static cn.crownatlas.Relief.*;

/**
 * Resolve only the steepest roadside cuts. The survey reads the immutable
 * field (no chunks), keeps the deck, entrance, foundations and channels in
 * place and can turn a solid embankment into piers over a valley.
 */
final class Gully {
    static final int R=92;
    private static final int SIDE=2*R+1,N=SIDE*SIDE;
    private static final float GRADE=2.25f;
    private static final short[] NONE={};
    final Routes.Place site;
    private volatile short[] profile;
    Gully(Routes.Place site){this.site=site;}

    static final int MAGIC=0x41544c31; // ATL1
    static final String RESOURCE="/cn/crownatlas/roadbanks.dat";
    private static int loaded;
    static int loadedProfiles(){return loaded;}
    private volatile byte[] baked;
    static List<Gully> open(List<Routes.Place> places){
        var out=new ArrayList<Gully>();
        // Source-only utilities can calculate the same profile on demand.
        // The distributed map always carries the precomputed cut and fill.
        var data=Gully.class.getResourceAsStream(RESOURCE);
        if(data==null){
            for(var p:places)out.add(new Gully(p));
            return out;
        }
        try(var in=new DataInputStream(new BufferedInputStream(data))){
            if(in.readInt()!=MAGIC||in.readInt()!=R||in.readInt()!=places.size())
                throw new IOException("Road survey header does not match this map");
            for(var site:places){
                if(in.readInt()!=site.x()||in.readInt()!=site.z()||in.readInt()!=site.y())
                    throw new IOException("Road survey site mismatch "+site);
                int n=in.readInt();
                if(n<0||n>N*3)throw new IOException("Bad bank size "+n);
                if(n==0)continue;
                var g=new Gully(site);
                g.baked=new byte[n];
                in.readFully(g.baked);
                out.add(g);
            }
            if(in.read()!=-1)throw new IOException("Unexpected extra survey data");
            loaded=out.size();
            return out;
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    private short[] decode(){
        try(var in=new DataInputStream(new BufferedInputStream(new InflaterInputStream(new ByteArrayInputStream(baked))))){
            var values=new short[N];
            for(int i=0;i<N;i++)values[i]=in.readShort();
            if(in.read()!=-1)throw new IOException("Unexpected extra bank data");
            return values;
        }catch(IOException e){throw new UncheckedIOException(e);}
    }
    static short[] unpack(Routes.Place site,byte[] bytes){
        Gully g=new Gully(site);g.baked=bytes;return g.decode();
    }
    short[] compute(){
        return risk()?solve():NONE;
    }
    private static boolean fixed(int x,int z,Atlas.Cell c){
        // A marsh leg tags the entire wet valley as a possible quay.
        // Protect its deck, not dry spoil beyond the outermost pile.
        if(c.water()||c.quay()&&(c.road()||c.span()))return true;
        if(c.reserved()||c.spur()||c.road()){
            var b=Atlas.tile(x,z);
            for(int i=0;i<b.places.size();i++){
                var p=b.places.get(i);
                if(max(abs(x-p.x()),abs(z-p.z()))<=19)return true;
                if(p.kind()>=10&&p.kind()<14&&c.road()&&!c.span()
                        &&max(abs(x-p.footX()),abs(z-p.footZ()))<=1)return true;
            }
            if(!c.spur()&&c.reserved())for(int k=0;k<b.towns.size();k++){
                var town=b.towns.get(k);
                if(max(abs(x-town.x()),abs(z-town.z()))<=town.edge()+2)return true;
            }
        }
        return false;
    }
    static Atlas.Cell adjust(int x,int z,Atlas.Cell c){
        var groups=Atlas.tile(x,z).gullies;
        if(groups.isEmpty()||fixed(x,z,c))return c;
        int lo=0,hi=0;
        for(int k=0;k<groups.size();k++){
            Gully g=groups.get(k);
            int u=x-g.site.x(),v=z-g.site.z();
            if(max(abs(u),abs(v))>=R)continue;
            short[] q=g.profile;
            if(q==null)q=g.read();
            if(q.length==0)continue;
            int delta=q[(v+R)*SIDE+(u+R)];
            lo=min(lo,delta);hi=max(hi,delta);
        }
        if(lo+hi==0)return c;
        double delta=(lo+hi)/64.;
        if(c.spur()||c.span()||c.road()){
            if(!c.span()&&delta>=-1.25)return c;
            int bed=max(SEA,min(c.y()-1,(int)round(c.bed()+delta)));
            if(bed>=c.y()||bed==c.bed())return c;
            return new Atlas.Cell(c.y(),bed,c.district(),c.route(),c.dist(),c.along(),c.grade(),c.reserved(),true,c.quay(),c.spur());
        }
        double h=max(SEA,c.y()+c.grade()+delta);
        int y=(int)floor(h);
        return new Atlas.Cell(y,y,district(x,z,y),c.route(),c.dist(),c.along(),h-y,c.reserved(),false,c.quay(),false);
    }
    private synchronized short[] read(){
        if(profile==null){
            profile=baked==null?compute():decode();
            baked=null;
        }
        return profile;
    }
    private static float level(Atlas.Cell c){
        return c.span()?c.bed():(float)(c.y()+c.grade());
    }
    // Cheap coarse pass. Ordinary ground needs neither a solve nor a cache.
    private boolean risk(){
        var deck=Atlas.surveyed(site.footX(),site.footZ());
        if(deck.span()&&deck.y()-deck.bed()>4)return true;
        float[] row=new float[25];
        for(int v=-72;v<=72;v+=6){
            int idx=0;
            float last=0;
            for(int u=-72;u<=72;u+=6,idx++){
                var c=Atlas.surveyed(site.x()+u,site.z()+v);
                float h=level(c);
                if(c.span()&&c.y()-c.bed()>5||idx>0&&abs(h-last)>16.5||v>-72&&abs(h-row[idx])>16.5)return true;
                last=row[idx]=h;
            }
        }
        return false;
    }
    private short[] solve(){
        float[] h=new float[N],hi=new float[N],lo=new float[N],floor=new float[N],ceil=new float[N];
        boolean[] pinned=new boolean[N];
        int i=0;float peak=0;
        for(int v=-R;v<=R;v++)for(int u=-R;u<=R;u++,i++){
            int x=site.x()+u,z=site.z()+v;
            var c=Atlas.surveyed(x,z);float y=level(c);
            boolean pin=pinned[i]=fixed(x,z,c);
            h[i]=hi[i]=y;lo[i]=-y;
            floor[i]=pin?y:-1000;ceil[i]=pin||c.road()||c.spur()?-y:-1000;
            if(u>-R)peak=max(peak,abs(h[i]-h[i-1]));
            if(v>-R)peak=max(peak,abs(h[i]-h[i-SIDE]));
        }
        if(peak<=GRADE)return NONE;
        envelope(hi);envelope(lo);envelope(floor);envelope(ceil);
        int[] relax=new int[N];int count=0;
        for(i=0;i<N;i++){
            if(pinned[i])hi[i]=h[i];
            else if(floor[i]+ceil[i]<=0)hi[i]=max(floor[i],min(-ceil[i],.5f*(hi[i]-lo[i])));
            else{
                hi[i]=max(-ceil[i],min(floor[i],.5f*(hi[i]-lo[i])));
                if(i>=SIDE&&i<N-SIDE&&i%SIDE!=0&&i%SIDE!=SIDE-1)relax[count++]=i;
            }
        }
        for(int pass=0;pass<128&&count>0;pass++){
            float delta=0;
            for(int k=0;k<count;k++){
                int j=relax[(pass&1)==0?k:count-k-1];
                float a=hi[j-1],b=hi[j+1],c=hi[j-SIDE],d=hi[j+SIDE];
                float mid=(max(max(a,b),max(c,d))+min(min(a,b),min(c,d)))*.5f;
                delta=max(delta,abs(hi[j]-mid));
                hi[j]=mid;
            }
            if(delta<.01)break;
        }
        short[] result=null;
        for(i=0;i<N;i++){
            if(pinned[i])continue;
            int edge=R-max(abs(i/SIDE-R),abs(i%SIDE-R));
            int change=(int)round((hi[i]-h[i])*64.*fade(edge/21.));
            if(change==0)continue;
            if(result==null)result=new short[N];
            result[i]=(short)change;
        }
        return result==null?NONE:result;
    }
    private static void envelope(float[] a){
        for(int dir=1;dir>=-1;dir-=2)for(int i=0;i<N;i++){
            int j=dir>0?i:N-1-i;
            if(i>=SIDE)a[j]=max(a[j],a[j-dir*SIDE]-GRADE);
            if(i%SIDE!=0)a[j]=max(a[j],a[j-dir]-GRADE);
        }
    }
}
