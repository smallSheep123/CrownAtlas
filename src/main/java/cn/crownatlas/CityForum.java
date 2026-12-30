package cn.crownatlas;

import java.util.*;
import static java.lang.Math.*;
import static cn.crownatlas.Routes.*;
import static cn.crownatlas.Routes.E;

/** Final public right of way, after the last doorstep is fixed. Existing
 * streets stay open as service lanes. Select a wider procession via the
 * market yard, stables or forge and a second one from the gates to the square. */
final class CityForum {
    // The procession runs from the public square towards the gate. Put the
    // town's signature trade at the outer end and its suppliers behind it.
    enum Stall {
        BALANCE, ORE, TOOLS, FLETCHER, BOOKS, SCRIBE, NAVIGATOR,
        DYER, LOOM, FLAGS, FELT, FISH, ICE, SALT, TIMBER,
        HERBS, CANDLES, HONEY, AMBER, SPICES, GRAIN, PRODUCE;

        static List<Stall> procession(CityPlan city){
            var trade=CivicForm.trade(city.t.id());
            if(trade!=null)return switch(trade){
                case SALT -> List.of(BALANCE,SALT);
                case SHIP -> List.of(ICE,FISH);
                case AMBER -> List.of(AMBER);
                case REFUGE -> List.of(HERBS);
                case ASSAY -> List.of(ORE,BALANCE);
                case ABBEY -> List.of(HONEY,CANDLES);
                case CLOTH -> List.of(LOOM,DYER);
                case SHEAF -> List.of(GRAIN);
                case LIBRARY -> List.of(SCRIBE,BOOKS);
                case GARRISON -> List.of(FLETCHER);
                case CARAVAN -> List.of(FELT);
                case APIARY -> List.of(HONEY);
                case EXCHANGE -> List.of(SCRIBE,BALANCE);
                case STARS -> List.of(BOOKS,NAVIGATOR);
                case SIGNAL -> List.of(FLAGS);
            };
            return switch(city.style){
                case RED -> List.of(FLETCHER,TOOLS,BALANCE);
                case RIVER -> List.of(SALT,ICE,FISH);
                case FIR -> List.of(BOOKS,CANDLES,HERBS);
                case IRON -> List.of(BALANCE,ORE,TOOLS);
                case FROST -> List.of(TIMBER,FISH,FELT);
                case BAY -> List.of(NAVIGATOR,LOOM,FLAGS);
                case SAND -> List.of(AMBER,FELT,SPICES);
                case MAPLE -> List.of(SCRIBE,DYER,LOOM);
                case GRAIN -> List.of(TOOLS,PRODUCE,GRAIN);
            };
        }
    }
    final List<Stall> procession;
    final int x,z,gate;
    final String landmark;
    final List<int[]> stands=new ArrayList<>();
    private final CityStreets grid;
    private final byte[] paving;
    private final int r,n;
    static final int ISLAND=-1, PATH=1, WAY=2, PLAZA=3;
    // The duty roster needs the same axes as the generator, without
    // allocating the whole paving grid or solving the public footpaths.
    static int marketGate(CityPlan c){
        // Read the completed intercity network only after Routes construction.
        // A ship landing has first claim on the trade procession.
        if(c.port!=null)return c.market;
        int best=c.market;double value=-1000;
        for(var l:Atlas.graph.gateLegs){
            int d=-1;
            for(int k=0;k<4;k++){
                if(l.a().x()==c.t.x()&&l.a().z()==c.t.z()&&l.b().equals(c.t.gate(k))||
                   l.b().x()==c.t.x()&&l.b().z()==c.t.z()&&l.a().equals(c.t.gate(k)))d=k;
            }
            if(d<0)continue;
            double score=WIDTH[l.type()]*5-abs(l.y0()-l.y1())*.5+(d==c.market?3:0);
            if(score>value){value=score;best=d;}
        }
        return best;
    }
    static int standOffset(CityPlan c,int gate,int index){
        int count=c.capital()?3:c.rank==CityPlan.Rank.CITY?2:1;
        if(index<0||index>=count)return -1;
        int at=18+19*index+(c.t.id()%5);
        return at<c.radius[gate]-32?at:-1;
    }
    CityForum(CityStreets grid){
        this.grid=grid;
        var c=grid.city;
        procession=Stall.procession(c);
        r=grid.r;n=grid.n;
        landmark=switch(c.style){
            case RED->"市钟楼";case RIVER->"绞盘井";case FIR->"铜尖祭亭";
            case IRON->"锻锤";case FROST->"长明火盆";case BAY->"帆桅航灯";
            case SAND->"叠水池";case MAPLE->"灯阁";case GRAIN->"谷物天平";
        };
        gate=marketGate(c);
        int shift=switch(c.style){case FIR,RED,IRON->0;case GRAIN,FROST,MAPLE->1;default->2;};
        x=shift*DX[gate];z=shift*DZ[gate];
        paving=new byte[n*n];
        for(int v=-r;v<=r;v++)for(int u=-r;u<=r;u++){
            if(grid.street(u,v)==0)continue;
            int a=abs(u-x),b=abs(v-z);
            int plaza=switch(c.style){
                case BAY,SAND,RIVER->a*a+b*b<=80?PLAZA:0;
                case FIR,MAPLE,FROST->a+b<=11?PLAZA:0;
                default->max(a,b)<=7?PLAZA:0;
            };
            paving[index(u,v)]=(byte)(max(a,b)<=2?ISLAND:max(PATH,plaza));
        }
        // Stagger market islands on a wide road. Keep at least three
        // unoccupied files to either side, including beside the last post.
        for(int i=0;;i++){
            int at=standOffset(c,gate,i);
            if(at<0)break;
            int sx=at*DX[gate],sz=at*DZ[gate];
            stands.add(new int[]{sx,sz});
            for(int a=-3;a<=3;a++)for(int b=-1;b<=1;b++)
                paving[index(sx+a*DX[gate]-b*DZ[gate],sz+a*DZ[gate]+b*DX[gate])]=ISLAND;
        }
        // The public court has two mouths on its near sides. Backtrack
        // from the nearest reachable street rather than cutting across lots.
        int kind=switch(c.style){
            case IRON,RED->3;case FIR,MAPLE,FROST->1;default->2;
        };
        var yard=grid.courts.stream().filter(a->a.kind()==kind).findFirst().orElseThrow();
        int ax=yard.x()-18*Integer.signum(yard.x()),az=yard.z()-18*Integer.signum(yard.z());
        int side=abs(ax)>abs(az)?(ax>0?E:W):(az>0?S:N);
        int[] via=new int[n*n],queue=new int[n*n];
        int hub=index(x-DX[gate]*4,z-DZ[gate]*4);
        int tail=flood(hub,via,queue);
        int elbow=hub,dist=Integer.MAX_VALUE;
        for(int j=0;j<tail;j++){
            int k=queue[j],score=abs(k%n-r-ax)+abs(k/n-r-az);
            if(score<dist){dist=score;elbow=k;}
        }
        trace(elbow,via,2);
        for(int d=0;d<4;d++)if(d!=side){
            trace(index(c.gateX(d,-16),c.gateZ(d,-16)),via,d==gate?3:d==c.turn?2:1);
        }
        Arrays.fill(via,0);flood(elbow,via,queue);
        trace(index(c.gateX(side,-16),c.gateZ(side,-16)),via,side==gate?3:2);
    }
    private int index(int a,int b){return a+r+(b+r)*n;}
    int tile(int a,int b){return abs(a)>r||abs(b)>r?0:paving[index(a,b)];}
    private int flood(int start,int[] via,int[] queue){
        int tail=1;queue[0]=start;via[start]=start;
        int[] delta={1,-1,n,-n};
        for(int i=0;i<tail;i++)for(int step:delta){
            int next=queue[i]+step;
            if(via[next]!=0||paving[next]<=0)continue;
            via[next]=queue[i];queue[tail++]=next;
        }
        return tail;
    }
    private void trace(int k,int[] via,int width){
        if(via[k]==0)throw new IllegalStateException("Isolated city gate "+grid.city.t);
        while(true){
            int a=k%n-r,b=k/n-r;
            for(int i=-width;i<=width;i++)for(int j=-width;j<=width;j++){
                int v=index(a+i,b+j);
                if(paving[v]==PATH)paving[v]=WAY;
            }
            if(k==via[k])return;
            k=via[k];
        }
    }
}
