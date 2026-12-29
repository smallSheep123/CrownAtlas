package cn.crownatlas;

import java.util.*;
import static cn.crownatlas.Routes.*;
import static cn.crownatlas.SettlementPlan.*;
import static cn.crownatlas.SettlementPlan.Use.*;
import static cn.crownatlas.CityPlan.Ward.*;
import static java.lang.Math.*;
import static cn.crownatlas.Routes.E;

/** The road, on its original grade, is the fixed point of every public door.
 * Sweeping cross streets meet the four gate roads. Lots face their closest
 * pavement. The same plan is used by the offline gazetteer and every chunk. */
final class CityStreets {
    record Court(int x,int z,int turn,int kind){}
    // Each address remains an ordinary plot for the gazetteer and road survey.
    // The centre-to-centre pitch is twice a plot's reserved half-width. Adjacent
    // houses have exactly one column in common, occupied by a party wall.
    record Row(int index,int count,int seed){}
    private final Map<Plot,Row> rows=new HashMap<>();
    Row row(Plot plot){return rows.get(plot);}
    final List<Court> courts=new ArrayList<>();
    final CityPlan city;
    final int r,n;
    final byte[] road;
    private byte[] used;
    private final BitSet verge=new BitSet();
    boolean verge(int u,int v){
        return abs(u)<=r&&abs(v)<=r&&verge.get(idx(u,v));
    }
    private final List<Plot> lots;
    private final Random rng;
    private final StreetPattern pattern;
    int offset(int d,int at){return pattern.offset(d,at);}
    int cross(int dx,int dz){
        int d=abs(dx)>abs(dz)?(dx>=0?E:W):(dz>=0?S:N);
        return abs(dz*DX[d]-dx*DZ[d]-offset(d,max(abs(dx),abs(dz))));
    }
    private final int spice;
    CityStreets(CityPlan c,List<Plot> output,int seed){
        city=c;lots=output;r=c.limit;n=2*r+1;spice=seed;
        rng=new Random(seed);
        road=new byte[n*n];used=new byte[n*n];
        pattern=new StreetPattern(this);
        for(int z=-r;z<=r;z++)for(int x=-r;x<=r;x++){
            if(c.envelope(x,z)>-15||c.reserved(x,z)||
                (min(abs(x),abs(z))>76&&abs(x)+abs(z)>c.radius[x>0?E:W]+c.radius[z>0?S:N]-c.cut[CityPlan.quadrant(x,z)]-30))used[idx(x,z)]=1;
            else if(cross(x,z)<=5)road[idx(x,z)]=3;
        }
        for(int q=0;q<4;q++)if(q!=c.turn){
            int sx=CityPlan.sx(q),sz=CityPlan.sz(q);
            int x=pattern.court(q,true),z=pattern.court(q,false);
            int kind=q==c.wealth?1:q==c.slum?3:2;
            while(c.envelope(x+sx*19,z+sz*19)>-21){
                if(abs(x)>=abs(z))x-=sx;else z-=sz;
            }
            c.coreX[q]=x;c.coreZ[q]=z;
            courts.add(new Court(x,z,q,kind));
            for(int u=x-17;u<=x+17;u++)for(int v=z-17;v<=z+17;v++)used[idx(u,v)]=2;
            // The two apron mouths face the public entrance; the rest
            // of each yard is only served by the local network.
            for(int j=-18;j<=18;j++){
                paint(x+j,z-18*sz,1,2);
                paint(x-18*sx,z+j,1,2);
            }
        }
        for(var yard:courts)pattern.lanes(yard);
        // Priority institutions take good, level frontages by the main road.
        int[] order={c.axis(SHOPS),c.wealth,c.slum};
        for(int q:order){
            int sx=CityPlan.sx(q),sz=CityPlan.sz(q);
            boolean frontX=((q+c.turn)&1)==0;
            Use u=q==c.wealth?HALL:q==c.slum?HOME:LODGE;
            int face=frontX?(sx>0?W:E):(sz>0?N:S);
            place(sx*20,sz*20,face,u,7,8,u==HOME?1:3,6,true);
        }
        if(c.rank!=CityPlan.Rank.KEEP){
            key(ACADEMY,c.wealth);key(ARMOURY,c.slum);
        }
        key(FORGE,c.slum);key(BAKE,c.axis(SHOPS));key(STORE,c.axis(SHOPS));key(WEAVE,c.wealth);
        if(Tidewater.city(c.t.x(),c.t.z())!=null)key(FISH,c.axis(SHOPS));
        // Scan frontages in seed order, with a different grain in each ward.
        ArrayList<Integer> anchors=new ArrayList<>();
        for(int z=1-r;z<r;z++)for(int x=1-r;x<r;x++){
            if(street(x,z)==0)continue;
            for(int d=0;d<4;d++)if(street(x-DX[d],z-DZ[d])==0)anchors.add(idx(x,z)*4+d);
        }
        Collections.shuffle(anchors,rng);
        int area=(c.radius[E]+c.radius[W])*(c.radius[N]+c.radius[S]);
        for(int depth:c.cut)area-=depth*depth/2;
        int target=switch(c.rank){
            case KEEP->max(46,min(66,(area-16000)/970));
            case CITY->max(82,min(118,(area-16000)/780));
            case CAPITAL->max(132,min(196,(area-16000)/605));
        };
        // Preserve the important sites on the approaches to the square. Put
        // long terraces on the wider streets, then fit shorter rows on lanes.
        int quarter=switch(c.rank){case KEEP->50;case CITY->56;case CAPITAL->60;};
        layRows(anchors,target*quarter/100);
        for(int pass=0;pass<3;pass++)for(int value:anchors){
            if(lots.size()>=target)break;
            int i=value/4,x=i%n-r,z=i/n-r,d=value&3;
            if(used[i]!=0)continue;
            var ward=c.district(x-DX[d]*12,z-DZ[d]*12);
            if(ward==COURT)continue;
            int key=mix(seed,x,z),k=key%10;
            Use use=switch(ward){
                case SHOPS -> switch(k){
                    case 0,1->LODGE;case 2,3->WEAVE;case 4,5->BAKE;case 6->FORGE;
                    default->c.style==Tradition.GRAIN?BARN:STORE;
                };
                case MANORS -> k==0?BELL:k==1?HALL:HOME;
                case LOW -> k==0?BARN:k==1?STORE:HOME;
                default -> k>6?industry(c.style,key):HOME;
            };
            int a=ward==MANORS?7+key%2:ward==LOW?5:5+key%3;
            int b=ward==MANORS?8:ward==LOW?6:6+(key/7)%3;
            if(use==LODGE||use==STABLE||use==BELL){a=7;b=8;}
            if(use==FORGE){a=7;b=7;}
            int length=(ward==MANORS?7:ward==LOW?4:5)+(key/11)%3;
            int cx=x-DX[d]*(length+b),cz=z-DZ[d]*(length+b);
            if(max(abs(cx),abs(cz))>=r-14)continue;
            if(pass==1){
                if(ward==MANORS||ward==SHOPS)continue;
                use=HOME;a=5;b=6;length=4;
                cx=x-DX[d]*10;cz=z-DZ[d]*10;
            }
            int floors=use==LODGE?3:use==BAKE||use==BARN||use==FORGE||use==STABLE||use==BELL?1:
                    ward==MANORS?3:ward==LOW?1:ward==SHOPS?2+(key/13)%2:1+(key/13)%2;
            place(cx,cz,d,use,a,b,floors,length,false);
        }
        // Short infill courts can use a side lane made by the first pass.
        if(lots.size()<target)infill(target);
        connectDoors();
        for(int i=0;i<used.length;i++)if(used[i]==0&&road[i]==0)verge.set(i);
        used=null;
    }
    private void layRows(List<Integer> anchors,int limit){
        for(int pass=0;pass<2;pass++)for(int value:anchors){
            if(rows.size()>=limit)return;
            int i=value/4,d=value&3,tx=i%n-r,tz=i/n-r;
            if(used[i]>0||road[i]<(pass==0?2:1))continue;
            var ward=city.district(tx-DX[d]*10,tz-DZ[d]*10);
            int hash=mix(spice+d,tx,tz);
            if(ward==COURT||ward==MANORS&&(pass==0||hash%4!=0))continue;
            int width=ward==MANORS||ward!=LOW&&(hash%3==1||city.style==Tradition.FROST)?4:3;
            int depth=ward==MANORS?8:ward==LOW?5:6+(hash/9)%2;
            int maxCount=city.capital()?5:city.rank==CityPlan.Rank.CITY?4:3;
            int count=pass==2?2:maxCount-(hash/19)%2;
            if(ward==MANORS||city.style==Tradition.MAPLE)count=min(pass==0?4:3,count);
            // Stagger the end that anchors this run to a bend in the street.
            int length=pass==0?4+(hash/17)%2:4;
            while(count>=(pass==2?2:3)){
                int at=(hash/41)%count;
                int offset=2*(width+2)*at;
                if(row(tx-DX[d]*(length+depth)-DZ[d]*offset,tz-DZ[d]*(length+depth)+DX[d]*offset,
                        d,width,depth,length,count,hash))break;
                count--;
            }
        }
    }
    private void infill(int target){
        ArrayList<Integer> edges=new ArrayList<>();
        for(int z=1-r;z<r;z++)for(int x=1-r;x<r;x++){
            int i=idx(x,z);
            if(road[i]==0)continue;
            for(int d=0;d<4;d++)if(street(x-DX[d],z-DZ[d])==0)edges.add(i*4+d);
        }
        Collections.shuffle(edges,rng);
        for(int value:edges){
            if(lots.size()+2>target)return;
            int i=value/4,d=value&3,x=i%n-r,z=i/n-r;
            if(road[i]==0)continue;
            int hash=mix(spice+17*d,x,z),s=(hash%2)*10;
            row(x-9*DX[d]-DZ[d]*s,z-9*DZ[d]+DX[d]*s,d,3,5,4,2,hash);
        }
    }
    private boolean row(int x,int z,int d,int a,int b,int approach,int count,int seed){
        int dx=DX[d],dz=DZ[d],pitch=2*(a+2),last=(count-1)*pitch;
        int hx=dx==0?a+2:b+2,hz=dz==0?a+2:b+2;
        int endX=x+dz*last,endZ=z-dx*last;
        int x1=min(x,endX)-hx,x2=max(x,endX)+hx;
        int z1=min(z,endZ)-hz,z2=max(z,endZ)+hz;
        if(x1<1-r||x2>=r-1||z1<1-r||z2>=r-1||x1<6&&x2>-6||z1<6&&z2>-6)return false;
        // Do not swallow a cross street in the middle of a long row. A few
        // fringe cells can move onto the pavement in front of the new doors.
        int swept=0;
        for(int v=z1;v<=z2;v++)for(int u=x1;u<=x2;u++){
            int i=idx(u,v);
            if(used[i]!=0||road[i]>=2||road[i]==1&&++swept>count*5)return false;
        }
        // Every downstairs door has three clear files, leading onto a common
        // paved walk. Its anchors can also be part of an existing junction.
        for(int j=b+3;j<=b+approach;j++)for(int k=-a-2;k<=last+a+2;k++){
            if(abs(x+dx*j+dz*k)>=r||abs(z+dz*j-dx*k)>=r)return false;
            int i=idx(x+dx*j+dz*k,z+dz*j-dx*k);
            if(used[i]>0&&used[i]<=3)return false;
        }
        double low=Double.MAX_VALUE,high=-Double.MAX_VALUE;
        for(int j=0;j<count;j++){
            int u=x+dz*pitch*j,v=z-dx*pitch*j;
            double y=city.height(u+dx*(b+1),v+dz*(b+1));
            low=min(low,y);high=max(high,y);
        }
        if(high-low>3.3)return false;
        for(int v=z1;v<=z2;v++)for(int u=x1;u<=x2;u++){
            used[idx(u,v)]=3;road[idx(u,v)]=0;
        }
        for(int j=b+3;j<=b+approach;j++)for(int k=-a-2;k<=last+a+2;k++)
            pavement(x+dx*j+dz*k,z+dz*j-dx*k);
        var ward=city.district(x+dz*last/2,z-dx*last/2);
        int floors=switch(ward){
            case MANORS->3;
            case SHOPS->city.capital()||seed%3==0?3:2;
            case LOW->seed%4==0?2:1;
            default->city.capital()&&seed%4==0?3:2;
        };
        for(int j=0;j<count;j++){
            int u=x+dz*pitch*j,v=z-dx*pitch*j;
            int key=mix(spice,u,v);
            Use use=HOME;
            if(city.district(u,v)==SHOPS&&key%5!=0)use=switch(key/5%4){
                case 0->WEAVE;case 1->BAKE;default->STORE;
            };
            var lot=new Plot(city.t.x()+u,city.t.z()+v,d,use,a,b,floors,true,approach,key);
            lots.add(lot);rows.put(lot,new Row(j,count,seed));
        }
        // A narrow public passage turns the exposed corner and, when space
        // permits, reaches the wicket gates in the rear court walls.
        int start=(seed&1)==0?-a-3:last+a+3;
        int side=start<0?-1:1;
        for(int j=b+3;j>=-b-4;j--){
            for(int i=start;i!=start+2*side;i+=side){
                int u=x+dx*j+dz*i,v=z+dz*j-dx*i;
                if(!canPave(u,v))return true;
            }
            for(int i=start;i!=start+2*side;i+=side)pavement(x+dx*j+dz*i,z+dz*j-dx*i);
        }
        int far=side<0?last+a+2:-a-2;
        for(int i=start-side;i!=far-side;i-=side){
            for(int j=-b-4;j<=-b-3;j++)if(!canPave(x+dx*j+dz*i,z+dz*j-dx*i))return true;
            for(int j=-b-4;j<=-b-3;j++)pavement(x+dx*j+dz*i,z+dz*j-dx*i);
        }
        return true;
    }
    private boolean canPave(int x,int z){
        if(abs(x)>=r||abs(z)>=r)return false;
        int type=used[idx(x,z)];
        return type==0||type==5;
    }
    private void pavement(int x,int z){
        int i=idx(x,z);
        if(road[i]==0)road[i]=1;
        used[i]=5;
    }
    // Rejoin doors left behind by bends in secondary streets to gate roads.
    private void connectDoors(){
        int[] q=new int[n*n],via=new int[n*n];
        int tail=1;
        q[0]=idx(0,0);via[q[0]]=q[0];
        int[] dirs={1,-1,n,-n};
        // First take the connected component of actual streets. Only
        // bridge the gaps, leaving courtyards and cul-de-sacs intact.
        for(int i=0;i<tail;i++)for(int d:dirs){
            int v=q[i]+d;
            if(via[v]!=0||road[v]==0||used[v]>0&&used[v]<=3)continue;
            via[v]=q[i];q[tail++]=v;
        }
        for(int i=0;i<tail;i++)for(int d:dirs){
            int v=q[i]+d;
            if(via[v]!=0||used[v]>0&&used[v]<=3)continue;
            via[v]=q[i];q[tail++]=v;
        }
        for(var lot:lots){
            int dx=lot.x()-city.t.x()+DX[lot.face()]*(lot.b()+3);
            int dz=lot.z()-city.t.z()+DZ[lot.face()]*(lot.b()+3);
            int v=idx(dx,dz);
            if(via[v]==0)throw new IllegalStateException("Unreachable stoop "+lot);
            while(road[v]<3 && v!=via[v]){
                paint(v%n-r,v/n-r,1,1);v=via[v];
            }
        }
        // A frontage can consume the middle of an old drive. Reuse the
        // reachability buffers to retire any strips left behind the lots.
        Arrays.fill(via,0);tail=1;q[0]=idx(0,0);via[q[0]]=1;
        for(int i=0;i<tail;i++)for(int d:dirs){
            int v=q[i]+d;
            if(via[v]!=0||road[v]==0)continue;
            via[v]=1;q[tail++]=v;
        }
        for(int i=0;i<road.length;i++)if(via[i]==0)road[i]=0;
    }
    private static Use industry(Tradition land,int k){
        return switch(land){
            case RIVER,BAY -> STORE;
            case FIR,RED -> WEAVE;
            case IRON -> FORGE;
            case FROST,MAPLE -> STABLE;
            case GRAIN -> BARN;
            case SAND -> k%2==0?BAKE:STORE;
        };
    }
    private void key(Use use,int preferred){
        for(int i=0;i<4;i++){
            int q=(preferred+i)&3;if(q==city.turn)continue;
            int sx=CityPlan.sx(q),sz=CityPlan.sz(q);
            for(int j=0;j<2;j++){
                boolean horizontal=(use.ordinal()+j)%2==0;
                for(int along=43;along<r-22;along++){
                    int x=sx*(horizontal?along:19),z=sz*(horizontal?19:along);
                    int d=horizontal?(sz>0?N:S):(sx>0?W:E);
                    if(place(x,z,d,use,7,8,use==ACADEMY?3:use==ARMOURY||use==WEAVE?2:1,6,true))return;
                }
            }
        }
        throw new IllegalStateException("No frontage for "+use+" in "+city.t);
    }
    private boolean place(int x,int z,int face,Use purpose,int a,int b,int floors,int approach,boolean primary){
        int hx=(DX[face]==0?a:b)+2,hz=(DX[face]==0?b:a)+2;
        int extra=city.district(x,z)==MANORS&&!primary?2:0;
        if(abs(x)-hx<6||abs(z)-hz<6||abs(x)+hx>=r-1||abs(z)+hz>=r-1)return false;
        int x1=x-hx,x2=x+hx,z1=z-hz,z2=z+hz;
        for(int v=z1;v<=z2;v++)for(int u=x1;u<=x2;u++){
            int idx=idx(u,v);
            if(used[idx]!=0||road[idx]>=3||!primary&&road[idx]>=2)return false;
        }
        for(int len=b+2;len<=b+approach;len++)for(int i=-1;i<=1;i++){
            int u=x+DX[face]*len+DZ[face]*i,v=z+DZ[face]*len-DX[face]*i;
            int taken=used[idx(u,v)];
            if(taken>0&&taken<=3)return false;
        }
        int key=mix(spice,x,z);
        lots.add(new Plot(city.t.x()+x,city.t.z()+z,face,purpose,a,b,floors,(key&1)==0,approach,key));
        for(int v=z1;v<=z2;v++)for(int u=x1;u<=x2;u++){
            int idx=idx(u,v);used[idx]=3;road[idx]=0;
        }
        // Keep the rear service gap on manor lots. The door apron ends at
        // the connected street and cannot subsequently be occupied.
        for(int len=b+3;len<=b+approach;len++){
            int u=x+DX[face]*len,v=z+DZ[face]*len;
            paint(u,v,1,1);
            for(int s=-1;s<=1;s++)used[idx(u+DZ[face]*s,v-DX[face]*s)]=5;
        }
        if(extra>0)for(int v=z1-1;v<=z2+1;v++)for(int u=x1-1;u<=x2+1;u++)
            if(used[idx(u,v)]==0)used[idx(u,v)]=4;
        return true;
    }
    private int idx(int x,int z){return x+r+(z+r)*n;}
    void paint(int x,int z,int width,int type){
        for(int i=x-width;i<=x+width;i++)for(int k=z-width;k<=z+width;k++){
            if(abs(i)>r||abs(k)>r)continue;
            int pos=idx(i,k);
            if(used[pos]!=1&&used[pos]!=3&&used[pos]!=2)road[pos]=(byte)max(road[pos],type);
        }
    }
    int street(int dx,int dz){return abs(dx)>r||abs(dz)>r?0:road[idx(dx,dz)];}
}
