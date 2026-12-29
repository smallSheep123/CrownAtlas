package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/**
 * Local night watches over the existing 13-wide postern opening. Dimensions
 * are relative to the level wall walk. Positive x is the longer flank, v
 * points out of town. Keep the five central patrol files open to the sky.
 */
final class FortLodge {
    private static final int[] SIDES={-1,1};
    private final Fortifications f;
    private final FortMasonry m;
    private final int sign,h;

    static void build(Fortifications f,int sign){
        if(!f.hit(-11,-7,11,14))return;
        new FortLodge(f,sign).build();
    }
    private FortLodge(Fortifications f,int sign){
        this.f=f;this.sign=sign;h=f.h;m=f.m;
    }

    private void build(){
        // The town side is always accessible to the next watch. A sheltered
        // lamp above each jamb lights the return without hanging in the road.
        for(int side:SIDES){
            int x=side*8;
            merlon(x,-5);
            merlon(side*3,-5);
            beamOut(x,-4,-7,-6);
            hang(x,-7,-4,3);
        }
        if(f.hi<3)return;
        switch(f.city.t.id()){
            case 39 -> harbourSpars();
            case 40 -> snowPorch();
            case 77 -> chainBrake();
            case 86 -> bellGable();
            case 94 -> forecastle();
            case 105 -> sluiceWalk();
            case 115 -> grainLoft();
            case 135 -> windCatcher();
            case 139 -> hiveWindows();
            case 142 -> anchorOffice();
            case 163 -> signalBowl();
            default -> snowPorch();
        }
    }

    private void at(int x,int y,int v,Block b){f.b(x*sign,h+y,v,b);}
    private void at(int x,int y,int v,BlockState state){f.b(x*sign,h+y,v,state);}
    private void post(int x,int v,int low,int high,Block b){f.post(sign*x,v,h+low,h+high,b);}
    private void fill(int a,int y,int b,int c,int k,int d,Block block){
        f.box(a*sign,h+y,b,c*sign,h+k,d,block);
    }
    private void beamOut(int x,int y,int from,int end){
        if(!f.hit(x*sign,from,x*sign,end))return;
        for(int v=max(from,f.lo);v<=min(end,f.hi);v++)at(x,y,v,f.rafter);
    }
    private void lintel(int first,int last,int y,int v){
        if(v<f.lo||v>f.hi)return;
        for(int x=first;x<=last;x++)at(x,y,v,f.beam);
    }
    private void hang(int x,int v,int beam,int length){
        f.light(sign*x,v,h+beam-length,h+beam-1);
    }
    private void merlon(int x,int v){
        at(x,2,v,m.field);
        at(x,3,v,m.trim);
    }

    // Ground follows the actual apron under each separate foot. The shoe
    // can taper into the wall or stand clear beneath a projecting beam.
    private void shoe(int x,int v,int top,Block shaft){
        if(!f.hit(sign*x,v,sign*x,v))return;
        int g=f.ground(sign*x,v);
        int plinth=min(h+top,g+2);
        f.post(sign*x,v,g+1,plinth,m.field);
        if(plinth<h+top)f.b(sign*x,plinth+1,v,m.trim);
        f.post(sign*x,v,plinth+2,h+top,shaft);
    }
    private void bracket(int x,int v,int y){
        // Each outward course overlaps the previous one by one block.
        if(!f.hit(sign*x,6,sign*x,v))return;
        // The archivolt already backs a brace on the jamb. Keep the
        // outermost block of the beam clear underneath for hanging lights.
        int start=abs(x)==7||abs(x)==8?7:6;
        for(int d=start;d<v;d++){
            int low=y-v+d-1;
            post(x,d,low,y-1,m.post);
        }
        beamOut(x,y,6,v);
    }
    private void pitch(int x,int y,int v,int slope){
        at(x,y,v,Fortifications.stair(m.eave,slope*sign>0?f.along:f.along.getOpposite(),false));
    }
    private void gable(int x,int r,int v1,int v2,int eave){
        if(!f.hit(min(sign*(x-r),sign*(x+r)),v1,max(sign*(x-r),sign*(x+r)),v2))return;
        for(int a=-r;a<=r;a++){
            int y=eave+r-abs(a);
            beamOut(x+a,y-1,v1,v2);
            if(a==0)fill(x,y,v1,x,y,v2,m.tile);
            else for(int v=max(v1,f.lo);v<=min(v2,f.hi);v++)pitch(x+a,y,v,-a);
        }
    }

    // Twin spars light the timber wharf. The open central watch is barely
    // above head height; its roof drains toward the road.
    private void harbourSpars(){
        for(int side:SIDES){
            int x=9*side,top=side<0?9:12;
            shoe(x,7,top,m.post);
            shoe(x,8,-13,m.field);
            post(x,6,-4,1,m.post);
            at(x,top+1,7,m.trim);
            lintel(x-2,x+2,top-2,7);
            hang(7*side,7,top-2,3);
            at(11*side,top-5,7,m.cloth);
            at(11*side,top-3,7,m.cloth);
            at(11*side,top-4,7,m.thread);
            bracket(4*side,7,0);
            post(4*side,5,2,5,m.post);
            post(4*side,7,2,4,m.post);
        }
        fill(-4,0,6,4,0,7,m.boards);
        lintel(-4,4,1,7);
        for(int v=4;v<=8;v++){
            int top=6-(v-4)/2;
            for(int x=-5;x<=5;x++){
                if((v&1)==0)at(x,top,v,m.tile);
                else at(x,top,v,Fortifications.stair(m.eave,f.out.getOpposite(),false));
            }
        }
        hang(0,6,5,2);

        // The planked bow rests on a cross timber. The copper cutwater
        // remains visible from a cart, below the two signal flags.
        lintel(-9,9,-3,7);
        for(int x=-6;x<=6;x++){
            int i=abs(x),v=10-i/2;
            fill(x,-2,7,x,-1,v,m.boards);
            if(i<6)at(x,-3,v,f.beam);
            if(i<4)post(x,v,-6+i,-4,m.post);
            if(i==2)at(x,-2,v+1,m.trim);
        }
        post(0,11,-5,-2,WAXED_CUT_COPPER);
        at(0,-6,11,m.carving);
    }

    // A deep, sharply pitched snow shelter stands on two paired sled
    // runners in front of the opening. The roof drops below the walk.
    private void snowPorch(){
        for(int side:SIDES){
            int x=8*side;
            for(int v=8;v<=11;v++){
                shoe(x,v,v==8||v==11?-6:-16,v==8||v==11?m.post:m.field);
            }
            beamOut(x,-6,6,12);
            // A deep tie truss, borne by each pair of tall timber feet.
            // Diagonal struts face both the road and the underside.
            for(int i=1;i<=6;i++){
                int a=x-side*i,low=-13+i;
                post(a,11,low,low+1,m.post);
                at(a,low+1,12,i==1||i==6?m.carving:i%2==0?m.post:m.trim);
                if(i==2||i==4)post(a,11,low+2,-6,m.post);
            }
            shoe(x,12,-17,m.stone);
            shoe(x,13,-19,m.field);
            post(x,12,-15,-8,m.stone);
            at(x,-16,12,m.carving);
            at(x,-7,12,m.trim);
            at(x,-10,13,m.carving);
            beamOut(x,-15,13,14);
            hang(x,14,-15,3);
            beamOut(5*side,-5,8,10);
            hang(5*side,10,-5,4);
            post(x,5,2,5,m.post);
            at(x,6,5,m.trim);
            at(x,7,5,LANTERN);
            merlon(side*4,5);
        }
        lintel(-8,8,-5,11);
        for(int a=-9;a<=9;a++){
            int y=-1-abs(a)/2;
            beamOut(a,y-1,6,12);
            for(int v=6;v<=12;v++){
                if((abs(a)&1)==1)pitch(a,y,v,-a);
                else at(a,y,v,a==0?m.trim:m.tile);
            }
            if(abs(a)<=6)post(a,11,-4,y-2,m.boards);
        }
        lintel(-2,2,-6,11);
        post(0,12,-7,-3,m.post);
        at(0,-8,12,m.carving);
        for(int k:SIDES){
            post(k,12,-6,-4,m.cloth);
            at(k,-7,12,m.trim);
            beamOut(7*k,-11,8,10);
        }
    }

    // Raised teeth over the opening, a pair of heavy stops and a hooded
    // winding axle above the long pier. No chain hangs below the stops.
    private void chainBrake(){
        for(int side:SIDES){
            int x=side*9;
            for(int v=7;v<=9;v++){
                shoe(x,v,-2,m.stone);
                shoe(x+side,v,-12,m.worn);
            }
            post(x,10,-12,-2,CHAIN);
            fill(x-1,-14,10,x+1,-13,10,POLISHED_BLACKSTONE_BRICKS);
            at(x,-13,11,WAXED_CUT_COPPER);
            fill(x-1,-1,7,x+1,0,10,m.trim);
            beamOut(x,-1,6,11);
            hang(7*side,8,-3,3);
        }
        fill(-9,-3,7,9,-2,9,m.tile);
        for(int x=-6;x<=6;x++){
            post(x,8,-5+(abs(x)&1),-4,IRON_BARS);
            if(x%3==0)at(x,-2,10,WAXED_EXPOSED_CUT_COPPER);
        }
        fill(4,0,6,10,0,8,m.boards);
        for(int x=4;x<=10;x++){
            if(x==4||x==10)fill(x,1,4,x,5,8,m.stone);
            else{
                at(x,1,8,m.trim);
                at(x,4,8,IRON_BARS);
            }
            at(x,5,8,f.beam);
        }
        fill(3,6,3,11,6,9,m.tile);
        fill(4,7,4,10,7,8,WAXED_EXPOSED_CUT_COPPER);
        fill(6,8,5,8,9,7,DEEPSLATE_BRICKS);
        at(7,9,8,SHROOMLIGHT);
        merlon(-8,5);merlon(-3,5);merlon(1,5);
    }

    // The only threshold with a full swinging bell. White stone shafts
    // carry a second pointed arch clear of the original stone archivolt.
    private void bellGable(){
        for(int side:SIDES){
            int x=8*side;
            shoe(x,7,-4,m.trim);
            shoe(x,8,-10,m.field);
            shoe(x+side,7,-13,m.stone);
            for(int i=side<0?1:0;i<8;i++){
                int y=-2-i;
                post(i*side,7,y-1,y+1,m.trim);
                if(i>0)pitch(i*side,y+2,7,-side);
            }
            bracket(3*side,7,0);
            post(3*side,5,2,7,m.stone);
            post(3*side,7,1,7,m.trim);
            merlon(9*side,5);
            beamOut(8*side,-5,7,9);
            hang(8*side,9,-5,3);
        }
        fill(-3,0,6,3,0,7,m.stone);
        lintel(-3,3,7,6);
        post(0,6,5,6,CHAIN);
        at(0,4,6,WAXED_COPPER_BLOCK);
        fill(-1,3,5,1,3,7,WAXED_CUT_COPPER);
        at(0,2,6,IRON_BARS);
        gable(0,4,4,8,8);
        at(0,13,6,m.carving);
    }

    // A truncated timber prow projects beyond a single stone knee. The
    // lookout is open at the back to the watch, with a blue weather vane.
    private void forecastle(){
        for(int a=7;a<=11;a++)shoe(a,7,a==8||a==9?-2:-10-abs(a-8),m.field);
        for(int x=3;x<=10;x++){
            int reach=11-max(0,abs(x-7)-1);
            bracket(x,reach,-1);
            fill(x,0,6,x,0,reach,m.boards);
            at(x,1,reach,m.post);
            if((x&1)==1)post(x,reach,2,4,m.post);
            else at(x,2,reach,m.trim);
            beamOut(x,5,4,reach);
            int y=6+(4-abs(x-7))/2;
            fill(x,6,4,x,y,reach,m.tile);
        }
        post(7,10,9,12,SPRUCE_FENCE);
        fill(8,10,10,10,11,10,m.cloth);
        at(7,13,10,m.trim);
        for(int x:new int[]{5,9})hang(x,9,5,2);
        bracket(-8,9,-2);
        hang(-8,9,-2,5);
        // Three round shields on the low gunwale of the watch boat.
        lintel(-7,3,-5,7);
        for(int x=-6;x<=2;x+=4){
            post(x,7,-7,-6,m.post);
            post(x,8,-7,-5,m.cloth);
            at(x-1,-6,8,m.trim);
            at(x+1,-6,8,m.trim);
            at(x,-6,9,m.carving);
        }
        merlon(-9,5);merlon(-4,5);merlon(0,5);
    }

    // The lower gauging posts alternate pale and dark courses. An open
    // gallery above them shelters the crossbar and two lifted gauge floats.
    private void sluiceWalk(){
        for(int k:SIDES){
            int x=k*9;
            shoe(x,7,1,m.post);
            shoe(x+k,7,-9,m.stone);
            if(f.hit(x*sign,8,x*sign,8)){
                int base=f.ground(x*sign,8)-h;
                for(int y=base+1;y<=-5;y++)at(x,y,8,(y&3)==0?CALCITE:m.boards);
            }
            bracket(k*6,9,-2);
            post(k*6,9,k<0?-10:-7,-3,CHAIN);
            int y=k<0?-11:-8;
            at(k*6,y,9,WAXED_OXIDIZED_CUT_COPPER);
            at(k*6,y-1,9,IRON_BARS);
        }
        for(int x=-9;x<=9;x++){
            if(x%4==0){
                post(x,5,3,4,m.post);
                beamOut(x,5,4,4);
                beamOut(x,5,6,6);
            }
            at(x,2,5,f.beam);
            at(x,5,5,f.beam);
        }
        for(int v=3;v<=7;v++){
            int y=8-abs(v-5);
            fill(-10,y-1,v,10,y-1,v,m.boards);
            if(v==5)fill(-10,y,v,10,y,v,m.tile);
            else for(int x=-10;x<=10;x++)at(x,y,v,Fortifications.stair(m.eave,v<5?f.out:f.out.getOpposite(),false));
        }
        for(int x:new int[]{-8,0,8})hang(x,7,5,2);
        // Two rising sluice leaves in stepped guides below the gallery.
        lintel(-6,6,-2,8);
        for(int x:new int[]{-4,4})fill(x,-8,6,x,-2,7,m.post);
        for(int x=-3;x<=3;x++){
            int y=x<0?-5:-7;
            post(x,7,y,-3,x==0?m.post:m.boards);
            at(x,y,8,WAXED_OXIDIZED_CUT_COPPER);
            at(x,-3,8,x%2==0?m.trim:IRON_BARS);
        }
        for(int x:new int[]{-4,0,4})post(x,8,-9,-4,m.stone);
        for(int x:new int[]{-4,4})at(x,-8,9,m.carving);
    }

    // A half-timber store over a cart hatch, with a narrow lifting gibbet
    // on the outside corner. Its landing projects over two splayed feet.
    private void grainLoft(){
        for(int x:new int[]{3,9})bracket(x,8,0);
        for(int x=7;x<=10;x++)shoe(x,7,x==9?-2:-10-2*abs(x-9),m.stone);
        fill(3,0,6,9,0,8,m.boards);
        for(int x=3;x<=9;x++){
            if(x==3||x==9)fill(x,1,4,x,5,7,m.boards);
            boolean stud=x%3==0;
            at(x,1,8,stud?m.post:m.boards);
            post(x,8,3,4,stud?m.post:YELLOW_STAINED_GLASS);
            at(x,5,8,stud?m.post:m.boards);
            at(x,2,8,f.beam);
            int top=8-abs(x-6);
            post(x,8,6,top,m.boards);
        }
        at(5,3,7,SHROOMLIGHT);
        gable(6,4,3,9,6);
        beamOut(9,5,8,12);
        post(9,12,0,4,CHAIN);
        fill(8,-2,11,10,-1,12,HAY_BLOCK);
        at(9,-1,12,m.post);
        shoe(-9,7,-10,m.post);
        beamOut(-9,-10,7,9);
        hang(-9,9,-10,3);
        // Hinged delivery hatch over the shorter pier, timber braces
        // carrying the landing just below the shutters.
        fill(-7,-7,6,-1,-7,8,m.boards);
        for(int x=-7;x<=-1;x++){
            if(x==-7||x==-4||x==-1)post(x,7,-6,-2,m.post);
            else post(x,7,-6,-3,m.boards);
            at(x,-2,8,f.beam);
        }
        for(int s:SIDES){
            int x=-4+2*s;
            post(x,8,-5,-4,m.cloth);
            post(x,6,-9,-8,m.post);
            at(x,-8,7,m.post);
        }
        merlon(-9,5);merlon(-4,5);merlon(0,5);
    }

    // A square wind tower with a through slot, pale screens and a low
    // chime rail. The staggered heights allow each small chime to swing.
    private void windCatcher(){
        for(int side:SIDES){
            int x=side*9;
            for(int v=7;v<=9;v++)shoe(x,v,-3-(v-7)*5,m.stone);
            shoe(x+side,7,-8,m.field);
            bracket(5*side,8,-3);
            hang(5*side,8,-3,3);
        }
        fill(-5,-2,6,5,-2,8,m.trim);
        for(int i=-1;i<=1;i++){
            int y=i==0?-7:-5;
            post(i*3,8,y+1,-3,CHAIN);
            at(i*3,y,8,WAXED_CUT_COPPER);
            at(i*3,y-1,8,IRON_BARS);
        }
        for(int x=3;x<=9;x++){
            fill(x,0,6,x,1,7,m.stone);
            if(x==3||x==9)fill(x,2,4,x,8,7,m.stone);
            else if((x&1)==0)post(x,7,3,7,m.trim);
            at(x,2,7,m.trim);
        }
        fill(3,8,4,9,8,7,m.trim);
        fill(2,9,3,10,9,8,m.tile);
        for(int x:new int[]{3,9})for(int v:new int[]{4,7})at(x,10,v,m.carving);
        hang(6,6,8,4);
        for(int x=-10;x<=0;x+=2)merlon(x,5);
    }

    // Two small wax-lit bays, each carried over a pair of fan brackets.
    // They sit in the spandrels rather than in the line of the walk.
    private void hiveWindows(){
        for(int k:SIDES){
            int x=7*k;
            for(int j=-2;j<=2;j++){
                int v=9-max(0,abs(j)-1);
                bracket(x+j,v,-2);
                fill(x+j,-1,6,x+j,-1,v,m.trim);
                boolean frame=abs(j)==2;
                if(frame)fill(x+j,0,6,x+j,3,v-1,m.boards);
                post(x+j,v,0,3,frame?m.post:ORANGE_STAINED_GLASS);
                fill(x+j,4,5,x+j,4,v,m.tile);
            }
            post(x,8,0,2,SHROOMLIGHT);
            fill(x-1,5,6,x+1,5,8,m.tile);
            at(x,6,7,m.carving);
            shoe(10*k,7,-12,m.field);
            shoe(10*k,8,-11,m.trim);
            at(10*k,-10,8,m.carving);
            hang(x,9,-2,3);
        }
        merlon(0,5);
        // A backlit hexagonal oculus between the oriels. Hollow angled
        // shoulders carry the eaves of the two projecting bays.
        for(int x=-3;x<=3;x++){
            int a=abs(x),lo=-7+max(0,a-1),hi=-1-max(0,a-1);
            post(x,7,lo,hi,a==3?m.stone:m.boards);
            post(x,8,lo,hi,a==3?m.trim:ORANGE_STAINED_GLASS);
            if(a<3){
                at(x,hi,9,m.trim);
                at(x,lo,9,m.trim);
            }else post(x,9,lo,hi,m.trim);
        }
        post(0,7,-5,-3,SHROOMLIGHT);
        at(0,-4,9,m.carving);
        for(int s:SIDES){
            post(4*s,8,-4,-2,m.stone);
            at(4*s,-4,9,m.tile);
            post(10*s,7,-11,-6,m.trim);
            beamOut(10*s,-5,6,9);
            hang(10*s,9,-5,3);
        }
    }

    // A covered berth for the night ledger. The open side is on the lane.
    // Stepped timber braces hold the anchor davit over the opposite pier.
    private void anchorOffice(){
        for(int v=7;v<=11;v++){
            int top=-12-(v-6)/2;
            if((v&1)==0)top--;
            for(int x=8;x<=11;x++){
                if(x==8&&(v==9||v==10))post(x,v,top-4,top,m.post);
                else if(x==8||x==11||v==7||v==11)shoe(x,v,top,m.boards);
            }
        }
        if(f.hit(min(8*sign,11*sign),10,max(8*sign,11*sign),12)){
            int sill=f.ground(9*sign,11)-h+3;
            for(int x=9;x<=10;x++){
                post(x,11,sill,sill+2,YELLOW_STAINED_GLASS);
                at(x,sill+1,10,SHROOMLIGHT);
            }
            lintel(8,11,sill-1,12);
        }
        for(int v=6;v<=12;v++){
            int y=-11-(v-6)/2;
            fill(7,y,v,11,y,v,m.tile);
            if((v&1)==0)fill(7,y-1,v,11,y-1,v,m.post);
        }
        hang(8,12,-15,2);
        post(-8,5,2,4,m.post);
        for(int i=1;i<=3;i++)post(-8,5+i,i+1,4,m.post);
        beamOut(-8,5,5,10);
        post(-8,10,-5,4,CHAIN);
        post(-8,10,-9,-6,POLISHED_BLACKSTONE);
        fill(-10,-9,10,-6,-9,10,POLISHED_BLACKSTONE);
        for(int x:new int[]{-10,-6})at(x,-8,10,POLISHED_BLACKSTONE);
        for(int x=-3;x<=11;x++)if(x%4==0)merlon(x,5);
        // A projecting wave of dressed stone with copper voussoirs.
        for(int x=-7;x<=7;x++){
            int a=abs(x),y=-8-a*a/9;
            post(x,7,y,y+2,m.stone);
            at(x,y,8,a%3==0?WAXED_OXIDIZED_CUT_COPPER:m.trim);
            if(a%3==0)at(x,y+1,8,m.carving);
        }
        post(0,8,-6,-3,m.trim);
        for(int s:SIDES)post(s,8,-5,-4,WAXED_OXIDIZED_CUT_COPPER);
        at(0,-5,9,m.thread);
    }

    // Broad splayed footing, short masonry platform and an open-sided
    // lamp cage. A lower daymark balances it across the gateway.
    private void signalBowl(){
        for(int a=6;a<=11;a++){
            int reach=10-abs(8-a);
            if(a>=7)for(int v=7;v<=reach;v++)
                shoe(a,v,-2-(v-7)*4,m.field);
            bracket(a,reach,0);
            fill(a,1,6,a,1,reach,m.trim);
        }
        fill(6,2,5,10,2,9,m.stone);
        for(int x:new int[]{6,10})for(int v:new int[]{5,9})post(x,v,3,9,m.trim);
        fill(7,4,6,9,6,8,ORANGE_STAINED_GLASS);
        post(8,7,3,6,SHROOMLIGHT);
        fill(5,9,4,11,9,10,m.tile);
        fill(6,10,5,10,10,9,m.tile);
        fill(7,11,6,9,11,8,WAXED_CUT_COPPER);
        at(8,12,7,m.carving);
        bracket(-7,8,-2);
        hang(-7,8,-2,4);
        post(-8,5,2,5,m.trim);
        fill(-9,4,6,-7,5,6,m.cloth);
        at(-8,5,6,m.thread);
        // Short brick machicolation under the light, carried by four
        // stone corbels. The lower daymarks can be read from the arch.
        fill(-6,-5,6,6,-5,8,m.tile);
        lintel(-6,6,-4,8);
        for(int s:SIDES){
            for(int j:new int[]{3,6}){
                post(j*s,6,-8,-6,m.stone);
                post(j*s,7,-7,-6,m.trim);
                at(j*s,-6,8,m.carving);
            }
            for(int x=4;x<=5;x++){
                post(s*x,8,-8,-6,m.cloth);
                at(s*x,-9,8,x==5?m.thread:m.cloth);
            }
        }
    }
}
