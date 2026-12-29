package cn.crownatlas;

import net.minecraft.world.level.block.Block;

import static cn.crownatlas.Fortifications.stair;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/**
 * Outer defences of the seventeen field gates. The two signal stations
 * already have their own silhouettes. Work from the projecting parapet
 * outwards: the patrol walk, winches and portcullis stay behind this face.
 */
final class FortMarch {
    private static final int[] BOTH={-1,1};
    private enum Crown { MERLONS, GABLE, LANTERN, SHAFT, WIND }
    private final Fortifications f;
    private final FortMasonry m;
    private final int h,sill;

    static void build(Fortifications f,int side,int sill){
        int city=f.city.t.id();
        if(city==104||city==153||!f.hit(-17,4,17,15))return;
        new FortMarch(f,sill).front(city,side);
    }
    private FortMarch(Fortifications f,int sill){
        this.f=f;this.sill=sill;this.h=f.h;this.m=f.m;
    }
    private void front(int city,int s){
        switch(city){
            case 2 -> { // Red Ridge: a low brick court between two square keeps.
                for(int q:BOTH)tower(q,sill+5,Crown.MERLONS);
                arcade(-8,8,4,true);
                canopy(9,sill+1,2,false);
                shield(0,15,sill-1);
            }
            case 19 -> { // Salt Cliff: the salt loft stands over the long shoulder.
                buttress(s,13);buttress(-s,6);
                arcade(-8,8,4,false);
                gable(4*s,5,sill+4,2,8);
                hoist(4*s,sill+7);
                firingBay(s,12,true);
            }
            case 37 -> { // Maple Isle: two deep overhanging, swept roofs.
                for(int q:BOTH)buttress(q,7);
                arcade(-9,9,6,false);
                canopy(10,sill+1,3,true);
                for(int z:new int[]{9,14}){
                    f.box(-6,sill+3,z,6,sill+3,z,m.post);
                    for(int u=-6;u<=6;u++)f.b(u,sill+4,z,f.beam);
                }
                arcadeTop(6,sill+4,4,false);
                canopy(7,sill+9,3,true);
                for(int q:BOTH)brace(q);
            }
            case 39 -> { // Twin Mast: separate timber end lodges and a low covered way.
                for(int q:BOTH){tower(q,sill+2,Crown.GABLE);brace(q);}
                arcade(-8,8,4,false);
                canopy(9,sill+1,1,false);
            }
            case 50 -> { // Amber: an illuminated, steep-roofed watch on the flank.
                tower(s,sill+6,Crown.LANTERN);
                lantern(s);
                buttress(-s,9);
                window(0,3,sill+2,false);
            }
            case 53 -> { // Lamplight: a pointed screen with suspended lanterns.
                arcade(-9,9,6,true);
                for(int q:BOTH){
                    buttress(q,12);
                    lantern(q);
                }
                gable(0,5,sill+1,2,8);
                lancet(sill+2);
            }
            case 76 -> { // Iron Crown: two low batteries under a stepped central redoubt.
                for(int q:BOTH){tower(q,h+5,Crown.MERLONS);firingBay(q,13,false);}
                redoubt();
            }
            case 77 -> { // Steel Seal: a furnace stack and one lower smoke duct.
                tower(s,sill+9,Crown.SHAFT);
                furnace(s);
                buttress(-s,10);
                arcade(-8,8,4,false);
                stack(-s*5,sill+8);
                shield(s*4,15,sill-1);
            }
            case 94 -> { // North Cape: a high hall with crossed ridge beams.
                for(int q:BOTH){buttress(q,14);brace(q);}
                arcade(-8,8,4,false);
                gable(0,9,sill+1,1,8);
                for(int q:BOTH)for(int i=0;i<=3;i++)
                    f.post(q*i,15,sill+10+i,sill+11+i,i==3?BONE_BLOCK:m.post);
            }
            case 105 -> { // High Weir: an open lifting frame on a projecting timber gallery.
                buttress(-s,11);
                arcade(-9,9,6,false);
                canopy(9,sill+1,1,false);
                liftingFrame(s);
                firingBay(-s,11,true);
            }
            case 115 -> { // Wheat Sheaf: three grain lofts at two eave heights.
                for(int q:BOTH)buttress(q,6);
                arcade(-9,9,6,false);
                for(int q:BOTH)gable(q*6,3,sill+1,1,8);
                gable(0,3,sill+4,1,8);
            }
            case 129 -> { // Quill: a stone upper cloister, a single slim copper turret.
                tower(-s,sill+3,Crown.LANTERN);
                arcade(-8,8,4,true);
                arcadeTop(8,sill,5,true);
                canopy(9,sill+6,2,false);
            }
            case 130 -> { // Obsidian: a high crenellated keep and a splayed outer battery.
                tower(s,sill+9,Crown.MERLONS);
                buttress(-s,16);
                firingBay(-s,16,false);
                window(-s*4,4,sill,false);
            }
            case 139 -> { // Honey Brook: an amber rose in a faceted, copper-capped bay.
                for(int q:BOTH)buttress(q,9);
                window(0,5,sill+5,true);
            }
            case 142 -> { // Gold Anchor: a white two-storey open arcade with a clay hip.
                arcade(-9,9,6,true);
                arcadeTop(8,sill,4,true);
                canopy(9,sill+5,4,false);
                for(int q:BOTH)buttress(q,5);
            }
            case 163 -> { // Cape Fort: a sheltered gable to windward and a low lookout.
                tower(s,sill+6,Crown.GABLE);
                tower(-s,h+4,Crown.MERLONS);
                firingBay(-s,11,true);
                arcade(-8,8,4,true);
                canopy(9,sill+1,1,false);
            }
            case 164 -> { // Ochre: open wind scoops at different heights.
                tower(s,sill+8,Crown.WIND);
                tower(-s,sill+2,Crown.WIND);
                arcade(-8,8,4,true);
                gable(0,4,sill+1,1,8);
            }
        }
    }

    private static int lip(int a){return 14-max(0,11-a)/3-max(0,a-12)*2;}

    /** A stepped toe built up from the sampled outside slope. The outer
     * walls of the round-ended towers stand on the same stonework. */
    private void foot(int sign,boolean tower,int fall){
        for(int i=13;i<=17;i++){
            int x=sign*i,edge=lip(i),front=tower?i<16?14:i==16?13:10:edge+3;
            int high=tower?h:h-fall-2*abs(i-15);
            if(!f.hit(x,edge+1,x,front))continue;
            for(int v=max(f.lo,edge+1);v<=min(f.hi,front);v++){
                int g=f.ground(x,v),y=high-(tower?0:3*(v-edge-1));
                if(y<=g)continue;
                f.post(x,v,g,y,m.stone);
                if(v==front||i>=15){
                    f.b(x,min(y,g+2),v,m.field);
                    if(tower&&i==14){
                        f.post(x,v,y-13,y-9,IRON_BARS);
                        f.b(x,y-8,v,m.carving);
                    }
                }
                f.b(x,y,v,m.trim);
                if(!tower)f.b(x,y+1,v,stair(m.eave,f.out.getOpposite(),false));
            }
        }
    }

    /** The outer posts stand outside the jambs. Their diagonal braces
     * carry the projecting woodwork above the existing arrow loops. */
    private void brace(int s){
        for(int i=8;i<=12;i++){
            int x=s*i,y=h-5-2*(i-8);
            if(!f.hit(x,15,x,15))continue;
            if(i==12){
                int g=f.ground(x,15);
                f.post(x,15,g,g+3,m.field);
                f.post(x,15,g+4,h-5,m.post);
            }
            f.post(x,15,y-2,y,m.post);
            f.b(x,h-4,15,f.beam);
        }
    }

    private void firingBay(int s,int drop,boolean timber){
        int y=h-drop;
        Block pier=timber?m.post:m.trim;
        for(int i=8;i<=12;i++){
            int x=i*s;
            if(i==8||i==12)f.post(x,15,y-2,y+5,pier);
            else{
                f.post(x,14,y+2,y+4,i==10?IRON_BARS:m.field);
                f.b(x,y+1,15,timber?m.boards:m.stone);
            }
            f.b(x,y,15,timber?m.post:m.trim);
            f.b(x,y+5,15,timber?m.boards:m.field);
            f.b(x,y+6,15,stair(m.eave,f.out.getOpposite(),false));
        }
    }

    private void lantern(int sign){
        int x=8*sign;
        for(int i=-1;i<=1;i++){
            f.b(x+i,h-6,15,i==0?m.tile.defaultBlockState():stair(m.eave,
                    i<0?f.along:f.along.getOpposite(),false));
            f.b(x+i,h-7,15,m.trim);
        }
        f.light(x,15,h-11,h-8);
    }

    private void furnace(int sign){
        for(int i=9;i<=11;i++){
            int u=sign*i;
            f.post(u,15,h-16,h-9,i==10?IRON_BARS:BRICKS);
            f.b(u,h-17,15,m.tile);
            f.b(u,h-8,15,stair(m.eave,f.out.getOpposite(),false));
        }
        f.post(10*sign,14,h-15,h-12,SHROOMLIGHT);
    }

    private void buttress(int s,int fall){
        foot(s,false,fall);
        for(int i=7;i<=12;i++){
            int x=i*s;
            if(!f.hit(x,15,x,15))continue;
            int g=f.ground(x,15),top=h-fall-2*abs(i-9);
            if(top<=g)continue;
            f.post(x,15,g,top,i==9?m.trim:m.field);
            f.b(x,top+1,15,stair(m.eave,f.out.getOpposite(),false));
        }
    }

    /** The two back corners start at v=10. A low doorway opens from the
     * wall walk beside, never through, the existing winch at |u|=12. */
    private void tower(int sign,int top,Crown crown){
        int c=sign*14;
        if(!f.hit(c-3,4,c+3,15))return;
        foot(sign,true,0);
        boolean round=crown==Crown.LANTERN||crown==Crown.MERLONS;
        boolean open=crown!=Crown.MERLONS&&crown!=Crown.SHAFT;
        int shoulder=open?top-5:top;
        // Remove the two buried teeth from the old parapet inside the room.
        f.post(sign*13,12,h+1,h+6,AIR);
        f.b(sign*13,h+1,13,AIR);
        f.post(c,10,h+1,h+4,AIR);
        for(int i=-2;i<=2;i++)for(int j=-2;j<=2;j++){
            int x=c+i,z=12+j;
            boolean corner=abs(i)==2&&abs(j)==2;
            if(corner&&round)continue;
            boolean edge=max(abs(i),abs(j))==2;
            if(edge){
                int low=i==0&&j==-2?h+5:h+1;
                f.post(x,z,low,shoulder,corner&&crown==Crown.WIND?m.trim:m.stone);
                if(i==0&&j==2||abs(i)==2&&j==0){
                    f.post(x,z,h+2,min(h+4,shoulder-1),IRON_BARS);
                    if(shoulder>h+9){
                        f.post(x,z,shoulder-5,shoulder-2,IRON_BARS);
                        f.b(x,shoulder-1,z,m.carving);
                    }
                }
            }
            f.b(x,shoulder,z,m.trim);
            if(open){
                boolean pillar=round?abs(i)+abs(j)==3:corner;
                if(pillar)f.post(x,z,shoulder+1,top,crown==Crown.GABLE?m.post:m.trim);
                else if(crown==Crown.WIND&&edge&&(i==0||j==0))f.post(x,z,shoulder+1,top,m.field);
                f.b(x,top,z,crown==Crown.GABLE?m.boards:m.stone);
            }
        }
        switch(crown){
            case GABLE -> gable(c,3,top+1,1,9);
            case LANTERN -> {
                f.post(c,12,shoulder+1,top-1,SHROOMLIGHT);
                for(int q:BOTH){
                    f.post(c+q,12,shoulder+1,top-1,YELLOW_STAINED_GLASS);
                    f.post(c,12+q,shoulder+1,top-1,YELLOW_STAINED_GLASS);
                }
                for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++){
                    if(abs(i)+abs(j)>4)continue;
                    int t=top+1+2*(3-max(abs(i),abs(j)));
                    f.post(c+i,12+j,max(top,t-2),t,m.tile);
                }
                f.post(c,12,top+8,top+10,IRON_BARS);
            }
            case WIND -> {
                f.box(c-3,top+1,9,c+3,top+1,15,SMOOTH_SANDSTONE_SLAB);
                for(int q:BOTH)for(int d:BOTH)
                    f.post(c+2*q,12+2*d,top+1,top+2,m.trim);
            }
            case SHAFT -> stack(c,top+4);
            case MERLONS -> {
                for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++){
                    int r=max(abs(i),abs(j)),x=c+i,z=12+j;
                    if(r!=3||abs(i)+abs(j)>5||z==9&&top<h+6)continue;
                    f.b(x,top,z,m.trim);
                    f.b(x,top+1,z,m.stone);
                    if((i+j)%2!=0)f.b(x,top+2,z,m.carving);
                }
            }
        }
    }

    /** A shallow fighting gallery. Only open the front wall where there
     * is a real, covered space between the supports, never through a pier. */
    private void arcade(int l,int r,int step,boolean stone){
        if(!f.hit(l,11,r,15))return;
        Block pier=stone?m.trim:m.post,base=stone?m.stone:m.boards;
        for(int u=l;u<=r;u++){
            int a=abs(u),z=lip(a),bay=(u-l)%step;
            if(a%3!=0)f.post(u,z,sill+1,sill+3,AIR);
            if(bay!=0&&a<9)f.post(u,z,h+2,h+5,AIR);
            f.box(u,h+1,z+1,u,h+1,15,base);
            f.box(u,sill,z+1,u,sill,15,base);
            if(bay==0){
                f.post(u,15,h+2,sill-1,pier);
                f.b(u,h,15,f.inverted);
                f.b(u,h+2,15,stone?m.carving:m.boards);
            }else{
                f.b(u,h+2,15,stone?m.field:m.boards);
                if(bay==1||bay==step-1)
                    f.b(u,sill-1,15,stair(stone?STONE_BRICK_STAIRS:DARK_OAK_STAIRS,
                            bay==1?f.along.getOpposite():f.along,true));
            }
            if(!stone)f.b(u,sill,15,f.beam);
            if((u==l||u==r)&&z<14)f.box(u,h+2,z+1,u,sill-1,14,pier);
        }
    }

    private void arcadeTop(int r,int base,int rise,boolean stone){
        for(int u=-r;u<=r;u++){
            if((u+r)%4==0){
                for(int v=9;v<=14;v+=5)f.post(u,v,base+1,base+rise,stone?m.trim:m.post);
            }else{
                f.b(u,base+1,14,stone?m.stone:m.boards);
                if(u%2!=0)f.b(u,base+rise,14,stair(stone?SMOOTH_QUARTZ_STAIRS:DARK_OAK_STAIRS,
                        (u+r)%4==1?f.along.getOpposite():f.along,true));
            }
        }
    }

    /** Hip roof supported on the full-width tie, with either straight
     * clay eaves or the swept corner tails of the maple watch hall. */
    private void canopy(int r,int base,int depth,boolean swept){
        if(!f.hit(-r,8,r,15))return;
        for(int u=-r;u<=r;u++)for(int v=8;v<=15;v++){
            int edge=min(r-abs(u),min(v-8,15-v));
            int lift=min(depth,edge)+(swept?max(0,abs(u)-r+2):0);
            int y=base+lift;
            if(y>base)f.post(u,v,base,y-1,edge>0?m.boards:m.post);
            if(edge==0)f.b(u,y,v,stair(m.eave,abs(u)==r?
                    u<0?f.along:f.along.getOpposite():v==8?f.out:f.out.getOpposite(),false));
            else f.b(u,y,v,m.tile);
        }
    }

    private void gable(int c,int r,int base,int slope,int back){
        if(!f.hit(c-r,back,c+r,15))return;
        for(int i=-r;i<=r;i++){
            int x=c+i,y=base+(r-abs(i))*slope;
            if(abs(i)<r){
                for(int z:new int[]{back+1,14}){
                    f.post(x,z,abs(c)>9?base-1:sill+1,y-1,i%3==0?m.post:m.boards);
                    if(y-base>=3&&abs(i)==1)f.post(x,z,base+1,y-2,IRON_BARS);
                }
                f.box(x,y-slope,back,x,y-1,15,m.tile);
            }
            if(i==0)f.box(x,y,back,x,y,15,m.trim);
            else for(int v=back;v<=15;v++)f.b(x,y,v,stair(m.eave,
                    i<0?f.along:f.along.getOpposite(),false));
        }
    }

    private void shield(int c,int z,int head){
        for(int i=-2;i<=2;i++){
            int n=6-max(0,abs(i)-1);
            f.b(c+i,head,z,f.beam);
            for(int j=0;j<n;j++)f.b(c+i,head-1-j,z,f.device(i,j));
        }
    }

    private void hoist(int c,int y){
        for(int v=11;v<=15;v++)f.b(c,y,v,f.rafter);
        f.post(c,15,y-5,y-1,CHAIN);
        f.box(c-1,y-7,15,c+1,y-6,15,STRIPPED_OAK_LOG);
        f.b(c,y-7,15,m.post);
    }

    private void lancet(int base){
        for(int i=-3;i<=3;i++){
            int y=base+6-2*abs(i);
            f.post(i,15,base,y,abs(i)==3?m.trim:GREEN_STAINED_GLASS);
            f.post(i,15,y+1,y+2,m.trim);
        }
        f.post(0,15,base,base+5,m.trim);
        f.box(-2,base+2,15,2,base+2,15,m.trim);
    }

    private void redoubt(){
        arcade(-8,8,4,true);
        for(int i=-8;i<=8;i++){
            int a=abs(i),y=sill+(a<3?8:a<6?5:2);
            for(int v=9;v<=14;v++){
                if(v==9||v==14||a==8)f.post(i,v,sill+1,y,m.stone);
                f.b(i,y,v,m.trim);
                if(a%3==1)f.b(i,y+1,v,m.carving);
            }
            if(a==0||a==4)f.post(i,14,sill+1,y-1,IRON_BARS);
            if(a==2||a==5||a==8)f.post(i,15,h+3,y,m.tile);
        }
    }

    private void stack(int c,int top){
        int bottom=abs(c)>9?top-4:sill+1;
        for(int i=-1;i<=1;i++)for(int v=11;v<=13;v++)
            if(i!=0||v!=12)f.post(c+i,v,bottom,top,BRICKS);
        for(int j:BOTH){
            f.box(c-2,top-1,12+2*j,c+2,top,12+2*j,m.field);
            f.box(c+j*2,top-1,11,c+j*2,top,13,m.field);
            f.b(c+j,top+1,12,WAXED_CUT_COPPER);
        }
    }

    private void liftingFrame(int sign){
        int c=sign*3;
        for(int d:BOTH){
            int u=c+4*d;
            f.post(u,14,sill+1,sill+11,m.post);
            f.post(u,9,sill+1,sill+11,m.post);
            f.box(u,sill+10,9,u,sill+11,14,m.post);
            for(int i=0;i<4;i++)f.post(u-d*i,14,sill+6+i,sill+7+i,m.post);
        }
        f.box(c-5,sill+10,9,c+5,sill+10,14,m.post);
        f.box(c-6,sill+11,8,c+6,sill+11,15,m.tile);
        for(int d:BOTH)f.post(c+d*2,13,sill+5,sill+9,CHAIN);
        for(int i=0;i<3;i++)for(int u=c-3;u<=c+3;u++)f.b(u,sill+4-i,13,f.beam);
    }

    /** A projecting bay with a straight iron embrasure or a glazed roundel.
     * The sloped shoulders sit on the projecting ledge below the window. */
    private void window(int c,int r,int top,boolean rose){
        int mid=h+6;
        for(int i=-r;i<=r;i++){
            int u=c+i,a=abs(i),z=lip(abs(u)),y=top-max(0,a-r+2);
            int low=h+1+max(0,a-r+2);
            if(abs(u)%3!=0)f.post(u,z,sill+1,sill+3,AIR);
            f.box(u,low,z+1,u,low,15,m.field);
            f.post(u,15,low+1,y,m.stone);
            f.box(u,y,10,u,y,15,m.trim);
            if(!rose){
                if(i%2==0&&a<r)f.post(u,15,low+2,y-1,IRON_BARS);
                if(a==r)f.post(u,15,low,y,m.trim);
                f.b(u,y+1,15,m.tile);
            }else{
                for(int t=-4;t<=4;t++){
                    int d=i*i+t*t;
                    boolean lead=d>=13||abs(i)==1&&abs(t)>=2||abs(i)>=2&&t==0;
                    if(d<=18)f.b(u,mid+t,15,lead?m.trim:d<=1?HONEYCOMB_BLOCK:YELLOW_STAINED_GLASS);
                    if(d<=12&&!lead&&d>1)f.b(u,mid+t,14,d==4||d==5?SHROOMLIGHT:ORANGE_STAINED_GLASS);
                }
                for(int v=9;v<=15;v++){
                    int lift=min(3,min(r-a,min(15-v,v-9)));
                    f.post(u,v,y+1,y+1+lift,m.tile);
                }
            }
        }
    }
}
