package cn.crownatlas;

import static cn.crownatlas.SeaOutlook.R;
import static cn.crownatlas.SeaOutlookPlan.Tile.*;
import static java.lang.Math.*;

/** Small, fixed local sections, shared by terrain and the dry survey.
 * Heights are offsets from the last water block. A block at BOTTOM
 * continues down to the actual bed, even under a chunk boundary. */
final class SeaOutlookPlan {
    static final int BOTTOM=-11,TOP=32;
    private static final int TIDE=-2;
    private static final int W=2*R+1,H=TOP-BOTTOM+1;
    enum Tile {
        SKIP, SLATE, TUFF, BASALT, CHALK, SAND, MOSS, GRANITE, ICE, SNOW,
        WALL, ASH, RUST, WOOD, BOARD, OAK, RAIL, ROPE, IRON, GILT, COPPER,
        TILE, CLOTH, RED, BLUE, HONEY, COOL, SHUTTER, THATCH,
        PEARL, EAVE, STEP, FLINT, KELP
    }
    private static final Tile[] INK=Tile.values();
    private final byte[] cells=new byte[W*W*H];
    private final int id,mirror;
    private final boolean north;
    private final Tile cliff,crest,colour;
    private static final class Book {
        static final SeaOutlookPlan[] PLANS=SeaOutlook.sites().stream()
                .map(SeaOutlookPlan::new).toArray(SeaOutlookPlan[]::new);
    }
    static SeaOutlookPlan of(SeaOutlook.Site s){return Book.PLANS[s.id()-1];}
    private SeaOutlookPlan(SeaOutlook.Site s){
        id=s.id();north=s.z()<0;mirror=(id&1)==0?1:-1;
        cliff=north?SLATE:id%3==0?GRANITE:BASALT;
        crest=north?SNOW:cliff==GRANITE?SAND:CHALK;
        colour=north?RED:id%3==0?BLUE:RUST;
        switch(s.form()){
            case BEACON -> beacon();
            case ARCH -> arch();
            case SPAR -> spar();
            case WEIR -> weir();
            case CLIFF -> cleft();
            case ROOST -> roost();
            case CHAPEL -> chapel();
            case CRANE -> crane();
        }
        shelf(s.form());
    }
    static int column(int u,int v){return ((u+R)*W+v+R)*H;}
    Tile get(int index,int y){return INK[cells[index+y-BOTTOM]];}
    private void put(int u,int y,int v,Tile stone){
        if(abs(u)>R||abs(v)>R||y<BOTTOM||y>TOP)throw new IllegalStateException("outlook "+id+" out of bounds");
        cells[column(mirror*u,v)+y-BOTTOM]=(byte)stone.ordinal();
    }
    private void box(int a,int b,int c,int x,int y,int z,Tile block){
        for(int u=a;u<=x;u++)for(int v=c;v<=z;v++)for(int h=b;h<=y;h++)put(u,h,v,block);
    }
    private void post(int x,int z,int foot,int top,Tile block){box(x,foot,z,x,top,z,block);}
    private int grain(int x,int z){
        int k=x*1777+z*8521+id*4639;
        k=(k^(k>>>13))*0x85ebca6b;
        return (k^(k>>>16))&255;
    }
    private void rock(int x,int z,int high,int notch,Tile top){
        int k=grain(x,z);
        for(int y=notch>0?notch:TIDE;y<=high;y++){
            int seam=floorMod(y+floorDiv(2*x+z,7)+id,7);
            Tile stone=y<=0?(k%4==0?MOSS:SLATE):
                    y==1?(k%5==1?MOSS:cliff):y==high?top:
                    seam==1?TUFF:seam==5&&north&&high>9?ICE:cliff;
            put(x,y,z,stone);
        }
    }
    // The fronts of the outcrops face -v. Make two low, broken ledges
    // there, then cut back to narrower roots underwater. Only the roots
    // continue to the bed. The arched passage stays open all the way down.
    private void shelf(SeaOutlook.Form form){
        boolean arch=form==SeaOutlook.Form.ARCH;
        boolean pier=form==SeaOutlook.Form.CRANE||form==SeaOutlook.Form.WEIR;
        for(int x=-R;x<=R;x++)for(int z=-R;z<=R;z++){
            if(arch&&abs(x)<=3)continue;
            int col=column(mirror*x,z),k=grain(x,z),h=grain(x+1,z-3);
            double a=x+.26*z,b=z-.18*x;
            double d=arch?hypot((abs(x)-6.5)*2,b*.93):
                    pier?hypot((a+4)*.98,b*1.24)+1.7:
                    min(hypot(a+1,b-.5),hypot(a-3,b-1)*1.38+.95);
            d+=.54*sin(id+z*.83)+(k-128)/285.;
            // A detached-looking finger of scree, joined under the water.
            double spur=min(hypot(x+6.1,(z+4.8)*.89),hypot(x-5.3,(z+5.4)*1.2)+.6);
            int lip=(int)floor(2.55-spur+(h-125)/153.);
            var base=get(col,TIDE);
            if(get(col,TIDE+1)==SKIP&&d>6.8&&spur>3.8){
                put(x,TIDE,z,SKIP);
                continue;
            }
            if(pier&&x>0&&base==SKIP)continue;
            int toe=max(BOTTOM,min(TIDE-1,BOTTOM+(int)((d-4.2)*1.75)));
            if(base==WOOD&&d>6.8&&form!=SeaOutlook.Form.SPAR){
                post(x,z,BOTTOM,TIDE-1,WOOD);
                continue;
            }
            for(int y=toe;y<TIDE;y++)
                put(x,y,z,(y+x/2+id)%5==0?TUFF:y==toe?cliff:FLINT);
            int high=max(TIDE,min(lip,pier?1:2));
            for(int y=TIDE;y<=high;y++)if(get(col,y)==SKIP)
                put(x,y,z,y==high&&h>184?KELP:y>=0&&k%4==0?CHALK:k<90?MOSS:TUFF);
        }
    }
    private void reef(int rise){
        for(int x=-10;x<=10;x++)for(int z=-8;z<=9;z++){
            double a=(x+sin(z*.5+id))/9.8,b=(z-1.2+sin(x*.8))/7.7;
            int k=grain(x,z);
            int y=(int)floor(rise-(rise+3)*(a*a+b*b)+(k-96)/152.);
            rock(x,z,y,0,k<60?crest:y<=1?MOSS:k>180?TUFF:cliff);
        }
    }
    // Overhanging sea window. Two feet continue to the seabed. Its
    // underside rises in steps, with the high shoulder offset from centre.
    private void arch(){
        int rise=id==10?23:id==3?17:14,opening=id==3?5:4;
        for(int x=-10;x<=10;x++)for(int z=-8;z<=8;z++){
            int k=grain(x,z),d=abs(z-(x+2)/5);
            int peak=rise-(int)(.85*abs(x-4))+(k%3)-1;
            int h=min(peak,42-4*d-2*abs(x));
            if(d>3)h-=(d-3)*(d-3)+k%3;
            if(abs(x)>7)h-=(abs(x)-7)*(abs(x)-7)*2;
            int gap=abs(x)<opening?rise-6-(x*x)/4:0;
            if(gap>0&&h<gap+2)continue;
            rock(x,z,h,gap,k<55?crest:cliff);
        }
        // A short tide staff below the down-current shoulder.
        post(-8,-7,TIDE,4,WOOD);put(-8,5,-7,CLOTH);put(-8,6,-7,colour);
    }
    private void cleft(){
        reef(3);
        int rise=id==7?26:id==13?18:id==16?22:15;
        for(int x=-9;x<=9;x++)for(int z=-6;z<=8;z++){
            int k=grain(x,z),u=x-(z+8)/5;
            double a=hypot((u-2)*.95,(z-1)*.85),b=hypot((u+6)*1.45,z-3);
            int top=(int)floor(max(rise-a*a*.59,rise*.68-b*b*.58))+k%3;
            if(top>2&&u!=-2)rock(x,z,top,0,k<145?crest:cliff);
        }
    }
    private void roost(){
        reef(3);
        for(int x=-9;x<=8;x++)for(int z=-4;z<=6;z++){
            int k=grain(x,z),dy=id%3+1;
            int h=(int)(8+dy-hypot(x+4,z-2)*1.49);
            if(h>1){
                int brow=h+k%2;
                int seam=brow+floorDiv(2*x+z+id,6);
                rock(x,z,brow,0,brow>=7||floorMod(seam,6)==2?CHALK:cliff);
            }
        }
        // Old paired perches, broken at different heights.
        for(int i=0;i<3;i++){
            int x=4+i*2,y=5+i%2*2,z=-3+i;
            post(x,z,TIDE,y,WOOD);put(x,y+1,z,CHALK);
        }
        box(3,4,-3,8,4,-3,OAK);
    }
    private void octagon(int r,int y,Tile block){
        for(int x=-r;x<=r;x++)for(int z=-r;z<=r;z++)
            if(abs(x)+abs(z)<=r+(r+1)/2)put(x,y,z,block);
    }
    private void beacon(){
        reef(5);
        int sill=switch(id){case 2->20;case 11->16;case 18->22;default->17;};
        Tile wall=id==18?ASH:id==11?WALL:CHALK;
        for(int y=0;y<sill;y++){
            int r=y<6?4:y<sill-6?3:2;
            boolean band=(y==8||y==9||y==sill-4||y==sill-3);
            octagon(r,y,y<5?WALL:band?id==18?SAND:colour:wall);
            if(y>5&&y%5==1)put(0,y,-r,SHUTTER);
        }
        box(-1,5,-4,1,7,-4,WOOD);put(0,7,-4,HONEY);
        octagon(3,sill,ASH);
        // A shallow gallery with a protruding lens on each bearing. The
        // previous small lamp was hidden behind the parapet from the deck.
        octagon(3,sill+1,EAVE);
        for(int y=sill+1;y<=sill+4;y++)octagon(2,y,north?HONEY:PEARL);
        box(-1,sill+1,-1,1,sill+4,1,GILT);
        for(int s:new int[]{-3,3})for(int u=-2;u<=2;u++){
            Tile glass=abs(u)==2?(north?HONEY:COOL):north?PEARL:HONEY;
            post(u,s,sill+2,sill+3,glass);
            post(s,u,sill+2,sill+3,glass);
        }
        for(int x:new int[]{-2,2})for(int z:new int[]{-2,2})put(x,sill+1,z,id==25?GILT:COPPER);
        for(int x:new int[]{-2,2})for(int z:new int[]{-2,2})post(x,z,sill+2,sill+4,IRON);
        octagon(3,sill+5,TILE);
        octagon(2,sill+6,north?COPPER:colour);
        octagon(1,sill+7,north?COPPER:colour);
        put(0,sill+8,0,GILT);
        post(0,0,sill+9,sill+10,IRON);
        for(int i=0;i<4;i++)box(-1,TIDE,-5-i,1,4-i,-5-i,WALL);
    }
    private void pennant(int x,int y,int z){
        post(x,z,y-2,y,WOOD);
        box(x+1,y-1,z,x+2,y,z,colour);
        put(x+3,y-1,z,CLOTH);put(x+4,y-1,z,colour);
    }
    private void spar(){
        reef(1);
        int tall=id==9||id==22?18:14;
        for(int i=-8;i<=8;i++){
            int h=1+i*i/17;
            post(i,1,TIDE,h,WOOD);
            for(int s:new int[]{-1,1}){
                int z=s*(abs(i)>5?2:3)+1;
                post(i,z,-1,h-1,OAK);
                if((i&1)==0)post(i,z,TIDE,h+1+grain(i,z)%3,WOOD);
            }
        }
        for(int h=1;h<=tall;h++){
            int x=h/5-3;
            put(x,h,1,WOOD);if(h%5==0)put(x-1,h,1,WOOD);
        }
        box(-6,tall-4,0,5,tall-4,0,WOOD);
        for(int x=-5;x<=4;x++){
            int hem=grain(x,3)%5;
            if(hem>0)post(x,0,tall-4-hem,tall-5,x==-4||x==3?colour:CLOTH);
        }
        pennant(tall/5-3,tall+2,1);
        post(6,1,1,8,WOOD);
        box(5,7,0,7,7,0,OAK);
        if(id==17)put(6,6,0,HONEY);
    }
    private void jetty(boolean hoist){
        for(int x=-8;x<=8;x++){
            int fore=x<-6?-2:x>5?(hoist?1:-2):x>=-2&&x<2?-4:-3;
            int aft=x>5?2:3;
            box(x,3,fore,x,3,aft,BOARD);
            put(x,2,fore,WOOD);put(x,2,aft,WOOD);
            if(x==-7||x==-4||x==0||x==4||x==7){
                for(int z:new int[]{fore,aft}){
                    int top=3+grain(x,z)%3;
                    post(x,z,TIDE,top,WOOD);
                    put(x,top,z,OAK);
                }
            }
        }
        // Offset steps down to a narrow low-water landing and a mooring
        // post. Keep the hoist's slung load clear of the planking.
        box(-2,2,-5,1,2,-5,OAK);
        box(-2,3,-4,-1,3,-4,STEP);
        box(-2,1,-6,1,1,-5,BOARD);
        box(-1,2,-6,0,2,-6,STEP);
        post(-2,-6,TIDE,2,WOOD);post(1,-6,TIDE,1,WOOD);
        put(-2,3,-6,RAIL);
    }
    private void weir(){
        jetty(false);
        var roof=north?TILE:THATCH;
        if(id==24){
            // Open sailcloth shade over a low sorting bench.
            for(int x:new int[]{-7,-2})for(int z:new int[]{-1,2})post(x,z,4,8,WOOD);
            for(int x=-8;x<=-1;x++)box(x,9,-2,x,9,3,(x&1)==0?CLOTH:BLUE);
            box(-7,4,1,-3,5,2,OAK);put(-3,8,-1,HONEY);
            box(-6,4,-1,-5,4,0,BOARD);
        }else{
            box(-7,4,-1,-2,8,2,OAK);
            box(-6,5,-1,-4,6,-1,SHUTTER);put(-5,5,-1,HONEY);
            for(int z=-2;z<=3;z++){
                int y=11-abs(2*z-1)/2;
                box(-8,y,z,-1,y,z,roof);
                if(y>9)box(-7,9,z,-2,y-1,z,BOARD);
            }
            for(int x:new int[]{-7,-2})post(x,-1,4,8,WOOD);
            if(id==14)post(-6,2,10,13,ASH);
        }
        post(2,2,4,11,WOOD);pennant(2,id==14?13:12,2);
        post(7,-1,4,9,WOOD);
        box(1,8,-1,8,8,-1,WOOD);
        post(1,-1,4,8,WOOD);
        for(int x=2;x<7;x++)post(x,-1,5+(x&1),7,x%2==0?RAIL:ROPE);
        post(-6,-7,TIDE,2,WOOD);put(-6,3,-7,colour);
        post(3,-6,TIDE,2,WOOD);put(3,3,-6,CLOTH);
        post(8,-6,TIDE,1,WOOD);put(8,2,-6,colour);
        box(4,1,-6,7,1,-6,OAK);
        put(4,2,-6,STEP);put(6,2,-6,STEP);
    }
    private void crane(){
        jetty(true);
        box(-6,4,-2,-2,5,2,WOOD);
        box(-5,6,-1,-3,15,1,WOOD);
        box(-6,7,-2,-2,7,2,IRON);box(-6,13,-2,-2,13,2,IRON);
        int n=id==8?7:id==23?5:4;
        for(int x=-8;x<=7;x++){
            int y=12+(x+8)*n/15;
            post(x,0,y-1,y,BOARD);
            if(x>=-4&&x<3)post(x,0,9+x+4,10+x+4,OAK);
        }
        box(-8,9,-1,-7,11,1,ASH);
        int y=12+n;
        box(6,y-1,-1,7,y,1,IRON);post(7,0,9,y-1,ROPE);
        box(6,7,-1,8,8,1,OAK);box(7,7,-1,7,8,1,WOOD);
        put(-4,12,-2,HONEY);
        for(int x=0;x<5;x+=2)box(x,4,1,x+1,5+x%3,2,x==2?WOOD:OAK);
    }
    private void chapel(){
        reef(5);
        Tile facade=north?WALL:id==19?SAND:CHALK,roof=north?TILE:id==19?RUST:COPPER;
        box(-7,0,-3,6,5,3,cliff);
        box(-6,6,-2,2,10,2,facade);
        for(int x=-6;x<=1;x+=3){
            box(x,5,-3,x,10,-3,WALL);
            post(x+1,-2,7,9,SHUTTER);
            put(x+1,8,-2,HONEY);
        }
        for(int z=-3;z<=3;z++){
            int y=14-abs(z);
            box(-7,y,z,2,y,z,roof);
            if(y>11)box(-6,11,z,2,y-1,z,facade);
        }
        box(2,6,-2,6,14,2,facade);
        box(2,14,-2,6,14,2,WALL);
        box(3,6,-2,5,9,-2,WOOD);put(4,10,-2,GILT);
        for(int x:new int[]{2,6})for(int z:new int[]{-2,2})post(x,z,15,19,facade);
        box(1,20,-3,7,20,3,roof);
        post(4,0,18,19,IRON);put(4,17,0,GILT);
        box(3,16,0,5,16,0,GILT);put(4,16,-1,HONEY);
        for(int i=0;i<3;i++)box(2+i,21+2*i,-2+i,6-i,22+2*i,2-i,roof);
        if(id==28)put(4,27,0,GILT);
    }
}
