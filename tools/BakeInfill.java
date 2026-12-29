package cn.crownatlas;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static cn.crownatlas.SettlementPlan.mix;
import static java.lang.Math.*;

/** Static residential infill survey. Run after changing terrain, street furniture,
 * planting or plots. It consumes the completed street grid, never its own output. */
public final class BakeInfill {
    private final Routes.Town town;
    private final SettlementPlan plan;
    private final CityStreets grid;
    private final CityPlan city;
    private final int n,r;
    private final int[] delta,owner,gap,queue,seen,distance;
    private final BitSet margins;
    private final BitSet street=new BitSet(),room=new BitSet(),clear=new BitSet(),residential=new BitSet();
    private final BitSet rear=new BitSet(),wicket=new BitSet(),blocked=new BitSet(),soft=new BitSet();
    private final Atlas.Cell[] cells;
    private int stamp;
    private final StringBuilder rows;

    private BakeInfill(Routes.Town t,StringBuilder rows){
        town=t;this.rows=rows;
        plan=SettlementPlan.get(t.id());grid=plan.streets;city=grid.city;
        n=grid.n;r=grid.r;delta=new int[]{1,n,-1,-n};
        owner=new int[n*n];gap=new int[n*n];Arrays.fill(gap,99);
        queue=new int[n*n];seen=new int[n*n];distance=new int[n*n];
        cells=new Atlas.Cell[n*n];
        margins=CityPlanting.of(t).margins;
        plots();
        classify();
    }
    private int x(int i){return i%n-r;}
    private int z(int i){return i/n-r;}
    private Atlas.Cell cell(int i){
        if(cells[i]==null)cells[i]=Atlas.at(town.x()+x(i),town.z()+z(i));
        return cells[i];
    }
    private int y(int i){return cell(i).y();}
    private boolean road(int i,int y){
        if(!street.get(i))return false;
        var p=cell(i);
        return p.y()==y&&!p.step()&&!p.water()&&!p.span()&&!p.quay()&&!p.spur();
    }
    private void emit(char kind,int i,int dir,int length,String detail){
        rows.append(kind).append(' ').append(town.id()).append(' ').append(town.x()+x(i)).append(' ')
            .append(town.z()+z(i)).append(' ').append(dir).append(' ').append(length).append(' ')
            .append(y(i)).append(' ').append(detail).append('\n');
    }

    // Measure from actual plot edges including the two-block apron. Keep the
    // whole run behind each row open, even where only some homes have a gate.
    private void plots(){
        for(int k=0;k<plan.plots.size();k++){
            var p=plan.plots.get(k);
            int i=(p.z()-town.z()+r)*n+p.x()-town.x()+r,d=delta[p.face()],s=delta[(p.face()+1)&3];
            if(grid.row(p)!=null){
                int j=i-d*(p.b()+3);
                if(grid.road[j]>0)wicket.set(j);
                for(int a=-p.a()-3;a<=p.a()+3;a++)for(int b=0;b<6;b++)rear.set(j+s*a-d*b);
            }
            for(int a=-p.a()-12;a<=p.a()+12;a++)for(int b=-p.b()-12;b<=p.b()+12;b++){
                int dist=max(abs(a)-p.a(),abs(b)-p.b())-2,j=i+d*b+s*a;
                if(dist>0&&dist<gap[j]){gap[j]=dist;owner[j]=k;}
            }
        }
    }
    private void classify(){
        for(int i=0;i<n*n;i++)if(grid.road[i]>0&&plan.forum.tile(x(i),z(i))>0
                &&!city.reserved(x(i),z(i))&&city.wall(x(i),z(i))<-14)street.set(i);
        // CityPlanting has already subtracted civic yards, tree crowns, all
        // street fixtures, spans, plots, door approaches and the palace.
        for(int i=margins.nextSetBit(0);i>=0;i=margins.nextSetBit(i+1)){
            int u=x(i),v=z(i);
            var ward=city.district(u,v);
            if(!grid.verge(u,v)||city.wall(u,v)>=-21||CityPlan.quadrant(u,v)==city.turn
                    ||city.high(u,v)||ward==CityPlan.Ward.MANORS||plan.forum.tile(u,v)!=0)continue;
            var p=cell(i);
            if(!p.reserved()||p.water()||p.road()||p.span()||p.quay()||p.spur())continue;
            // Match StreetMargins patch boundaries. Treat possible flowers,
            // shrubs and dry bushes conservatively, including on snow.
            int X=u+town.x(),Z=v+town.z(),roll=mix(town.id()*31,X,Z);
            int patch=mix(town.id()*17,floorDiv(X+roll%3,5),floorDiv(Z+roll/5%3,4));
            int nearest=0,lane=0;
            for(int b=1;b<=3&&nearest==0;b++){
                for(int d:delta)lane=max(lane,grid.road[i+b*d]);
                if(lane>0)nearest=b;
            }
            boolean curb=nearest==1&&(lane==3||patch%3!=0);
            if(nearest==1)for(int d:delta)if(grid.road[i+d]>0&&y(i+d)<y(i))curb=true;
            boolean hard=curb||nearest>0&&patch%9<2;
            int cover=patch%11;
            room.set(i); // Only the outside ring can include existing low vegetation.
            if(!hard&&cover<=1&&nearest!=1&&roll%5!=0)continue;
            if(!hard&&cover<8&&(roll%7==0||cover==3))continue;
            clear.set(i);
            if(ward==CityPlan.Ward.SHOPS||gap[i]>10)continue;
            residential.set(i);
            if(!hard)soft.set(i);
        }
    }

    // Shortest paved route from either file to either file. Include previous
    // shortcuts in the search, so parallel proposals cannot claim the same gain.
    private int detour(int a,int b,int side,int limit){
        int head=0,tail=0;stamp++;
        for(int i=a;i<=a+side;i+=side){seen[i]=stamp;distance[i]=0;queue[tail++]=i;}
        while(head<tail){
            int i=queue[head++];
            if(i==b||i==b+side)return distance[i];
            if(distance[i]>=limit)continue;
            for(int d:delta)if(street.get(i+d)&&seen[i+d]!=stamp){
                seen[i+d]=stamp;distance[i+d]=distance[i]+1;queue[tail++]=i+d;
            }
        }
        return Integer.MAX_VALUE;
    }
    private boolean gate(int i){
        for(int a=-4;a<=4;a++)for(int b=-4;b<=4;b++)
            if(abs(a)+abs(b)<=4&&wicket.get(i+a+b*n))return true;
        return false;
    }
    private record Candidate(int i,int dir,int length,int score){}
    private void reserve(int i,int radius){
        for(int b=-radius;b<=radius;b++)blocked.set(i+n*b-radius,i+n*b+radius+1);
    }
    private int links(){
        // Both ends are on existing paving. Bound the first search to rank
        // options, then require an actual detour saving of at least 8 cells.
        var options=new ArrayList<Candidate>();
        for(int dir=0;dir<2;dir++){
            int d=delta[dir],s=delta[1-dir];
            for(int i=clear.nextSetBit(0);i>=0;i=clear.nextSetBit(i+1)){
                int floor=y(i);
                if(!road(i-d,floor)||!road(i-d+s,floor))continue;
                int near=0;
                boolean back=false;
                for(int len=0;len<=18;len++){
                    int j=i+d*len;
                    if(street.get(j)||street.get(j+s)){
                        if(len<3||2*near<len||!road(j,floor)||!road(j+s,floor))break;
                        int old=detour(i-d,j,s,96);
                        if(old<=len+8)break;
                        boolean door=gate(i-d)||gate(i-d+s)||gate(j)||gate(j+s);
                        int score=min(old,96)-2*len+(door?30:back?8:0);
                        options.add(new Candidate(i,dir,len,score));
                        break;
                    }
                    if(!clear.get(j)||!clear.get(j+s)||y(j)!=floor||y(j+s)!=floor)break;
                    if(residential.get(j)||residential.get(j+s))near++;
                    if(rear.get(j)||rear.get(j+s))back=true;
                }
            }
        }
        options.sort(Comparator.comparingInt(Candidate::score).reversed());
        var centres=new ArrayList<Integer>();
        next:for(var a:options){
            int i=a.i,d=delta[a.dir],s=delta[1-a.dir],end=i+d*a.length,mid=i+d*(a.length/2);
            for(int j:centres)if(max(abs(x(mid)-x(j)),abs(z(mid)-z(j)))<18)continue next;
            for(int j=i;j<end;j+=d)if(blocked.get(j)||blocked.get(j+s))continue next;
            int old=detour(i-d,end,s,600);
            if(old<=a.length+8||old==Integer.MAX_VALUE)continue;
            centres.add(mid);
            emit('L',i,a.dir,a.length,"- -");
            for(int j=i;j<end;j+=d){
                street.set(j);street.set(j+s);
                reserve(j,2);reserve(j+s,2);
            }
        }
        return centres.size();
    }

    // Front centre i faces the road. The second file always lies to its right.
    // Keep a ring clear of structures. Associate both sizes with the nearest
    // home one block behind the front, then favour open ground on a busy road.
    private Candidate lot(int i,int dir,int radius){
        int d=delta[dir],s=delta[(dir+1)&3],floor=y(i),centre=i-d;
        if(gap[centre]>8)return null;
        int score=plan.plots.get(owner[centre]).use()==SettlementPlan.Use.HOME?0:5;
        for(int a=-radius-1;a<=radius+1;a++)for(int b=-1;b<=radius+1;b++){
            int j=i+s*a-d*b;
            if(!room.get(j)||blocked.get(j)||abs(y(j)-floor)>1)return null;
            if(abs(a)<=radius&&b>=0&&b<=radius){
                if(!residential.get(j)||rear.get(j)||y(j)!=floor)return null;
                if(soft.get(j))score+=2;
            }
            if(!clear.get(j))score-=9;
            if(y(j)==floor)score++;
        }
        for(int k=1;k<=7;k++){
            int j=i+d*k;
            if(street.get(j)||street.get(j+s)){
                if(k<2||!road(j,floor)||!road(j+s,floor))return null;
                return new Candidate(i,dir,k,score+grid.road[j]*3-3*k-gap[centre]);
            }
            if(!clear.get(j)||!clear.get(j+s)||blocked.get(j)||blocked.get(j+s)||y(j)!=floor||y(j+s)!=floor)return null;
        }
        return null;
    }
    private int lots(int radius,int limit){
        var options=new ArrayList<Candidate>();
        for(int i=residential.nextSetBit(0);i>=0;i=residential.nextSetBit(i+1)){
            if(rear.get(i)||blocked.get(i))continue;
            for(int dir=0;dir<4;dir++){
                var a=lot(i,dir,radius);
                if(a!=null)options.add(a);
            }
        }
        options.sort(Comparator.comparingInt(Candidate::score).reversed());
        int count=0;
        for(var a:options){
            if(count>=limit)break;
            if(lot(a.i,a.dir,radius)==null)continue;
            int centre=a.i-delta[a.dir];
            emit(radius==2?'A':'B',a.i,a.dir,a.length,
                city.district(x(centre),z(centre)).name()+" "+plan.plots.get(owner[centre]).use().name());
            reserve(centre,13); // Clear the whole apron and keep neighbours dispersed.
            count++;
        }
        return count;
    }

    public static void main(String... args)throws IOException{
        Path path=Path.of("src/main/resources/cn/crownatlas/infill.tsv");
        if(Files.isDirectory(Path.of("CrownAtlas/src/main")))path=Path.of("CrownAtlas").resolve(path);
        boolean verify=args.length==1&&args[0].equals("--verify");
        if(args.length==2&&args[0].equals("--output"))path=Path.of(args[1]);
        else if(!verify&&args.length!=0)throw new IllegalArgumentException("[--verify | --output path]");
        var rows=new StringBuilder();
        int lanes=0,sheds=0,yards=0;
        for(var t:Atlas.graph.towns)if(t.kind()==4){
            var survey=new BakeInfill(t,rows);
            lanes+=survey.links();
            int limit=switch(survey.city.rank){case CAPITAL->10;case CITY->8;case KEEP->5;};
            int large=survey.lots(2,limit-2);
            sheds+=large;
            yards+=survey.lots(1,min((limit+1)/2,limit-large));
        }
        byte[] data=rows.toString().getBytes(StandardCharsets.US_ASCII);
        System.out.println("Infill: L "+lanes+", A "+sheds+", B "+yards+", total "+(lanes+sheds+yards));
        if(verify){
            if(!Arrays.equals(Files.readAllBytes(path),data))throw new IOException("Rebuild "+path);
        }else{
            Files.createDirectories(path.toAbsolutePath().getParent());
            Files.write(path,data);
        }
    }
}
