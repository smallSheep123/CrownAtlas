package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** The outer stalls face arriving traffic. The fronts stand clear of the
 * road; all upper crossings reserve the middle five files for the patrol.
 * x is positive on the stronger shoulder and y is relative to the walk. */
final class FortTrade {
    private static final int[] SIDES={-1,1};
    private static final int[] RAILS={-6,7};
    private final Fortifications f;
    private final FortMasonry m;
    private final FortTradePlan plan;
    private final int side;

    FortTrade(Fortifications f,FortTradePlan plan,int side){
        this.f=f;this.m=f.m;this.plan=plan;this.side=side;
    }
    private void b(int x,int y,int z,Block material){f.b(x*side,f.h+y,z,material);}
    private void post(int x,int z,int y,int top,Block material){f.post(x*side,z,f.h+y,f.h+top,material);}
    private void box(int x,int y,int z,int i,int j,int k,Block material){
        f.box(side*x,f.h+y,z,side*i,f.h+j,k,material);
    }
    private void beam(int x,int end,int y,int z){
        for(int i=x;i<=end;i++)f.b(i*side,f.h+y,z,f.beam);
    }
    private void across(int x,int y,int a,int b){
        for(int z=a;z<=b;z++)f.b(x*side,f.h+y,z,f.rafter);
    }
    private void lamp(int x,int z,int y,int hook){f.light(side*x,z,f.h+y,f.h+hook);}
    private void standard(int x,int z,int y,int dir){f.standard(side*x,z,f.h+y,side*dir);}
    private int ground(int x,int z){return f.ground(side*x,z)-f.h;}

    void build(){
        if(!plan.tower)for(int z:RAILS)for(int x=-plan.span;x<=plan.span;x++){
            if(x%4==0)b(x,2,z,m.carving);
            b(x,1,z,m.trim);
        }
        switch(plan){
            case TOLL -> toll();
            case LACQUER -> lacquer();
            case HERBS -> herbs();
            case FOUNDRY -> foundry();
            case SILVER -> silver();
            case RAFT -> raft();
            case DYE -> dye();
            case GRAIN -> grain();
            case BOOKS -> books();
            case ARMOUR -> armour();
            case CARPET -> carpet();
            case CANVAS -> canvas();
            case LAMPS -> lamps();
            case BELL -> bell();
            case SPICE -> spice();
        }
    }

    /** An open-front stall with a covered aisle. The posts and stock touch
     * their own ground columns even when the road apron falls away. */
    private void stall(int x,int radius,Block cover,Block stripe,Block stock){
        if(!f.hit(x*side-radius,10,x*side+radius,15))return;
        int base=ground(x,12);
        for(int i=-radius;i<=radius;i++){
            int u=x+i;
            for(int z=10;z<=15;z++){
                int y=base+7-(z-10)/3;
                boolean end=abs(i)==radius;
                if(end&&(z==10||z==14))post(u,z,ground(u,z)+1,y-1,m.post);
                if(z==10&&!end){
                    int g=ground(u,z);
                    post(u,z,g+1,g+2,m.boards);
                    if(i%3!=0)b(u,g+3,z,stock);
                }
                b(u,y,z,(i+radius)%3==0?stripe:cover);
                if(z==15&&(i+radius)%2==0)b(u,y-1,z,cover);
                if(z==12)b(u,y-1,z,m.post);
            }
        }
        beam(x-radius,x+radius,base+5,14);
        beam(x-radius,x+radius,base+6,10);
        lamp(x,14,base+3,base+4);
    }
    private void arcade(int first,int z,int floor,int bays,int width,int crown,Block pier){
        for(int i=0;i<=bays*width;i++){
            int x=first+i,r=min(i%width,width-i%width);
            if(r==0){
                post(x,z,floor+1,crown,pier);
                b(x,crown-width/2,z,m.carving);
            }else{
                int start=crown-1-width/2+r;
                post(x,z,start,crown,m.trim);
                b(x,start,z+Integer.signum(z),pier);
            }
        }
    }
    private void loft(int x,int r,int floor,int top,Block wall,Block frame,Block glass){
        box(x-r,floor,-6,x+r,floor,7,m.boards);
        box(x-r,top,-6,x+r,top,7,m.boards);
        for(int i=-r;i<=r;i++)for(int z=-6;z<=7;z++){
            boolean end=abs(i)==r,face=z==-6||z==7;
            if(!end&&!face)continue;
            int t=face?i+r:z+6;
            int start=floor==0&&abs(z)<=3?6:floor+1;
            boolean stud=face&&end||t%4==0;
            post(x+i,z,start,top-1,stud?frame:wall);
            if(!stud&&t%4!=3)post(x+i,z,max(start,floor+3),top-2,glass);
            b(x+i,top,z,frame);
        }
    }
    private void ridge(int x,int r,int sill,Block tile){
        for(int i=-r-1;i<=r+1;i++){
            int y=sill+2+r-abs(i);
            box(x+i,y-1,-7,x+i,y,8,tile);
            if(abs(i)<=r)for(int z:RAILS){
                post(x+i,z,sill+1,y-2,i==0?m.post:m.boards);
                post(x+i,z+Integer.signum(z),y-2,y-1,m.post);
            }
        }
    }
    // Four old weighing houses keep their native stone tower. Their street
    // fronts house different trades below the sheltered counting walk.
    private void toll(){
        stall(-11,2,RED_WOOL,WHITE_WOOL,BOOKSHELF);
        for(int x:new int[]{-8,8}){
            across(x,6,7,11);
            post(x,11,1,5,CHAIN);
            box(x-1,-1,10,x+1,0,12,WAXED_CUT_COPPER);
            post(x,10,1,2,m.carving);
        }
        beam(-8,8,6,11);
        for(int i=-4;i<=4;i++)post(i,10,6,7+(4-abs(i))/2,BRICKS);
        across(0,7,7,10);
    }
    private void silver(){
        stall(-11,2,GREEN_WOOL,WHITE_WOOL,QUARTZ_BLOCK);
        for(int x:new int[]{-7,0,7}){
            across(x,8,7,11);
            post(x,11,4,7,CHAIN);
            box(x-1,2,10,x+1,3,12,IRON_BLOCK);
            b(x,2,12,SHROOMLIGHT);
            b(x,1,11,m.tile);
        }
        for(int i=-7;i<=7;i++){
            int y=10+(7-abs(i));
            post(i,9,8,y,i%3==0?m.trim:LIGHT_BLUE_STAINED_GLASS);
            box(i,y,7,i,y+1,10,m.tile);
        }
    }
    private void grain(){
        stall(-11,2,YELLOW_WOOL,BROWN_WOOL,HAY_BLOCK);
        // Timber hopper on splayed beams, chute just above the clerk.
        for(int x=-10;x<=-4;x++){
            across(x,8,7,13);
            int y=2+abs(x+7);
            post(x,12,y,7,m.boards);
            b(x,8,12,HAY_BLOCK);
            if(x%3==0)post(x,13,y,7,m.post);
        }
        box(-8,1,10,-6,3,12,m.post);
        beam(-11,-3,6,13);
        beam(-11,-3,4,13);
    }
    private void spice(){
        stall(-11,2,ORANGE_WOOL,RED_WOOL,RED_TERRACOTTA);
        for(int x=-12;x<=11;x++){
            int t=(x+12)%6;
            int height=7-min(t,6-t);
            box(x,height,7,x,height+1,12,t<3?ORANGE_WOOL:WHITE_WOOL);
            if(t==0)post(x,12,1,height,m.post);
            if(t==3)lamp(x,12,height-3,height-1);
        }
        beam(-12,11,1,12);
        for(int x=-12;x<=11;x+=6)across(x,1,7,12);
    }

    private void lacquer(){
        // Nested bracket arms on a raised platform, an upper pavilion set
        // back from the downhill end and ridges swept upwards at the eaves.
        for(int z:RAILS){
            for(int x=-16;x<=16;x+=4){
                post(x,z,1,8,MANGROVE_LOG);
                for(int s:SIDES)b(x+s,7,z,m.trim);
            }
            beam(-16,16,8,z);
        }
        for(int tier=0;tier<=1;tier++){
            int centre=tier*5,w=tier==0?18:9,d=tier==0?9:7;
            for(int x=-w;x<=w;x++)for(int z=-d;z<=d;z++){
                int y=9+tier*8+min(w-abs(x),d-abs(z))/2+max(0,abs(x)+abs(z)-w-d+3);
                post(centre+x,z+1,y-2,y,m.tile);
                if(tier==1&&abs(x)<=6&&abs(z)<=4)
                    post(centre+x,z+1,12,17,x%3==0?m.post:CALCITE);
            }
        }
        for(int x:new int[]{-14,-6,6,14}){
            across(x,8,7,10);
            post(x,10,4,7,CHAIN);
            post(x,10,2,3,RED_WOOL);
            b(x,1,10,SHROOMLIGHT);
        }
        stall(-14,3,RED_WOOL,BLACK_WOOL,RED_TERRACOTTA);
        stall(14,3,RED_WOOL,ORANGE_WOOL,BLACK_TERRACOTTA);
    }
    private void herbs(){
        // Unequal glazed propagating sheds, with no side keep.
        for(int i=-1;i<=1;i++){
            int centre=10*i,r=4,top=i==0?12:i<0?6:8;
            loft(centre,r,0,top,CALCITE,m.trim,LIME_STAINED_GLASS);
            for(int a=-5;a<=5;a++){
                int peak=top+6-abs(a);
                for(int z=-7;z<=9;z++)
                    post(centre+a,z,peak-1,peak,z%4==0||z==9||a==0?m.tile:LIGHT_BLUE_STAINED_GLASS);
                if(abs(a)<5)post(centre+a,7,top+1,peak-2,GREEN_STAINED_GLASS);
            }
            box(centre-4,1,8,centre+4,2,8,m.post);
            for(int x=-3;x<=3;x++)b(centre+x,3,8,MOSS_BLOCK);
        }
        for(int s:SIDES){
            stall(s*13,3,GREEN_WOOL,WHITE_WOOL,MOSS_BLOCK);
            int x=s*13;
            across(x,-6,7,11);
            lamp(x,11,-9,-7);
        }
    }
    private void foundry(){
        loft(-6,10,0,10,m.tile,BRICKS,IRON_BARS);
        for(int z=-7;z<=8;z++){
            int y=11+min(z+7,8-z)/3;
            box(-17,y-1,z,5,y,z,m.tile);
        }
        for(int i=0;i<2;i++){
            int x=8+6*i,top=i==0?24:17;
            for(int a=-2;a<=2;a++)for(int z=-2;z<=2;z++){
                if(max(abs(a),abs(z))<2)continue;
                post(x+a,z+1,6,top,BRICKS);
                b(x+a,top-5,z+1,WAXED_CUT_COPPER);
            }
            for(int z:RAILS)box(x-2,1,z,x+2,6,z,m.tile);
            box(x-2,6,-6,x+2,6,7,m.tile);
            for(int z=-2;z<=4;z++)for(int a=-3;a<=3;a++)
                if(max(abs(a),abs(z-1))>=2)post(x+a,z,top-1,top,m.tile);
        }
        for(int x=6;x<=16;x++){
            post(x,8,1,7,m.stone);
            if(x%4!=0){
                post(x,8,2,5,SHROOMLIGHT);
                post(x,9,2,5,IRON_BARS);
            }
            b(x,7,9,m.trim);
        }
        stall(-14,3,GRAY_WOOL,ORANGE_WOOL,RAW_IRON_BLOCK);
    }

    private void raft(){
        // The two raised windlass houses land a full timber truss. The
        // lower dressings carry lashed stock under the ledge of the bridge.
        for(int s:SIDES){
            int x=s*15;
            loft(x,4,0,14,m.boards,m.post,IRON_BARS);
            ridge(x,4,14,m.tile);
            stall(x,3,CYAN_WOOL,WHITE_WOOL,SPRUCE_LOG);
            for(int i=-3;i<=3;i++){
                int z=10+abs(i)/2;
                across(x+i,-5,7,z);
                if(i%3==0)post(x+i,z,-5,2,m.post);
            }
            for(int y=-4;y<=-2;y++){
                beam(x-4,x+4,y,10);
                b(x-2,y,11,STRIPPED_OAK_LOG);b(x+2,y,11,STRIPPED_OAK_LOG);
            }
        }
        for(int z:RAILS){
            beam(-11,11,3,z);
            beam(-11,11,10,z);
            for(int x=-11;x<=11;x++){
                int a=floorMod(x+11,11),y=min(a,11-a);
                post(x,z,3+y,4+y,m.post);
                post(x,z,9-y,10-y,m.post);
                if(a==0)post(x,z,1,10,m.post);
            }
        }
        box(-11,10,-6,11,10,7,m.boards);
        for(int x:new int[]{-5,5})lamp(x,5,5,9);
    }

    private void dye(){
        // Dye vats occupy the high wing. Wide backed rollers carry whole
        // lengths of hanging cloth above the street, not heraldic banners.
        loft(10,6,0,10,m.boards,m.post,GLASS);
        ridge(10,6,10,m.tile);
        for(int z:RAILS){
            for(int x=-16;x<5;x+=5)post(x,z,1,15,m.post);
            beam(-16,5,11,z);beam(-16,5,15,z);
        }
        for(int i=0;i<4;i++){
            int x=-15+5*i;
            for(int j=0;j<4;j++){
                Block cloth=switch(i){
                    case 0 -> BLUE_WOOL;case 1 -> CYAN_WOOL;case 2 -> WHITE_WOOL;default -> LIGHT_BLUE_WOOL;
                };
                int base=3+i%3;
                post(x+j,8,base,13,cloth);
                b(x+j,base+1,8,i==2?BLUE_WOOL:WHITE_WOOL);
                b(x+j,14,8,m.post);
            }
            across(x,15,-6,8);
            across(x+3,15,-6,8);
        }
        for(int z=-7;z<=8;z++){
            int y=16+min(z+7,8-z)/3;
            box(-17,y-1,z,5,y,z,m.tile);
        }
        stall(-13,3,BLUE_WOOL,CYAN_WOOL,LIGHT_BLUE_WOOL);
        stall(13,3,WHITE_WOOL,CYAN_WOOL,BLUE_WOOL);
    }

    private void books(){
        // An ascending pair of stepped reading-room gables with a narrow
        // clerestory between them. The windows occupy actual glazed bays.
        for(int z:RAILS){
            for(int x=-17;x<=17;x++){
                int a=abs(x),t=abs(a-8);
                int y=20-2*(t/2);
                if(a<=2)y=9;
                post(x,z,1,y,m.stone);
                if(t<6&&t%3!=0)post(x,z,4,15-t,LIGHT_BLUE_STAINED_GLASS);
                if(a<=2)post(x,z,3,7,IRON_BARS);
                if(t%3==0)post(x,z+Integer.signum(z),1,y,m.trim);
                b(x,y+1,z,m.tile);
                b(x,y+1,z+Integer.signum(z),m.tile);
                box(x,y-1,-6,x,y,7,m.tile);
            }
        }
        for(int s:SIDES){
            int x=8*s;
            post(x,7,22,24,m.trim);
            b(x,25,7,GOLD_BLOCK);
            stall(14*s,3,BLUE_WOOL,WHITE_WOOL,BOOKSHELF);
        }
        // Stone writing tablets frame the lintel.
        for(int x=-4;x<=4;x++){
            post(x,9,1,6,x==0?m.post:CALCITE);
            if(x!=0&&abs(x)<4)for(int h:new int[]{2,4})b(x,h,10,m.field);
            b(x,0,9,m.post);b(x,7,9,m.post);
            across(x,6,7,9);
        }
    }

    private void armour(){
        // Recessed vents below a staircase of armoured parapets.
        for(int x=-17;x<=17;x++){
            int y=x< -8?6:x<4?9:x<10?13:17;
            box(x,y-1,-6,x,y,7,m.tile);
            for(int z:RAILS){
                post(x,z,1,y,abs(x)%6==0?BRICKS:m.stone);
                if(abs(x)%4==1)post(x,z,3,y-2,IRON_BARS);
                b(x,y,z,m.trim);
                if(floorMod(x,4)<2)post(x,z,y+1,y+3,m.tile);
            }
        }
        for(int x:new int[]{-8,4,10,17}){
            int top=x==-8?9:x==4?13:17;
            box(x,6,-6,x,top,7,m.stone);
            post(x,8,abs(x)<9?1:-10,top,BRICKS);
        }
        // Armourers' sign, an anvil in relief against copper.
        for(int x=-5;x<=5;x++){
            post(x,8,1,7,WAXED_EXPOSED_CUT_COPPER);
            if(abs(x)<5)post(x,9,6,7,m.tile);
            if(abs(x)<3)post(x,9,3,5,m.tile);
            if(abs(x)<4)b(x,2,9,m.tile);
        }
        stall(14,3,BLACK_WOOL,ORANGE_WOOL,IRON_BLOCK);
        for(int x=-16;x<=-11;x++){
            post(x,8,-13,-5,m.tile);
            post(x,9,-11,-6,IRON_BARS);
            if(x%2==0)post(x,8,-9,-7,SHROOMLIGHT);
        }
        standard(14,0,17,1);
    }

    private void carpet(){
        // The canopy is draped between unequal masts, leaving the air
        // space above the arcade open. Folded carpets hang on the low end.
        for(int i=0;i<4;i++){
            int x=-15+i*10,h=i==1?19:i==2?15:10;
            for(int z:RAILS){
                post(x,z,1,h,m.post);b(x,h+1,z,WAXED_CUT_COPPER);
            }
            if(i==3)continue;
            int next=i==0?19:i==1?15:10;
            for(int j=0;j<10;j++){
                int v=h+(next-h)*j/10-1-min(j,10-j)/2;
                for(int depth=-7;depth<=8;depth++){
                    int y=v-min(8-depth,depth+7)/3;
                    post(x+j,depth,y-2,y,floorMod(x+j,5)<=1?ORANGE_WOOL:WHITE_WOOL);
                }
            }
        }
        for(int z:RAILS)arcade(-15,z,0,5,6,6,m.trim);
        for(int i=-15;i<=-10;i++){
            across(i,4,7,9);
            post(i,9,-7,3,i%3==0?RED_WOOL:ORANGE_WOOL);
            for(int h:new int[]{-6,1})b(i,h,9,WHITE_WOOL);
        }
        stall(13,3,RED_WOOL,WHITE_WOOL,YELLOW_WOOL);
    }

    private void canvas(){
        // A sail loft with two stretched panels on separate stays. The
        // cargo arcade below is open end to end.
        for(int z:RAILS)arcade(-18,z,0,6,6,8,m.trim);
        box(-18,8,-6,18,8,7,m.stone);
        for(int i:SIDES){
            int mast=i<0?-5:4,high=i<0?25:19;
            post(mast,3,9,high,m.post);
            post(mast,4,9,high-1,m.post);
            int length=i<0?13:11;
            for(int k=1;k<=length;k++){
                int x=mast+i*k,top=high-2-((high-12)*k)/length;
                int z=4+min(k,length-k)/3;
                post(x,z,10,top,i>0?LIGHT_BLUE_WOOL:WHITE_WOOL);
                if(k%3==0)post(x,z-1,10,top,i>0?LIGHT_BLUE_WOOL:WHITE_WOOL);
                b(x,10,z,i<0?m.cloth:WHITE_WOOL);
                b(x,top+1,z,m.post);
                b(x,9,z,m.post);
            }
            stall(i*14,3,i<0?LIGHT_BLUE_WOOL:CYAN_WOOL,WHITE_WOOL,WHITE_WOOL);
        }
        beam(-5,4,16,3);
        post(0,3,14,15,CHAIN);
        b(0,13,3,SEA_LANTERN);
    }

    private void lamps(){
        // Four little lanterns under a broad copper half-dome. The gallery
        // remains open between the columns at the feet of the dome.
        for(int z:RAILS)arcade(-16,z,0,4,8,9,m.trim);
        box(-16,9,-6,16,9,7,m.field);
        for(int x=-9;x<=9;x++)for(int z=-8;z<=10;z++){
            int r=x*x+(z-1)*(z-1);
            if(r>81)continue;
            int y=11+(int)sqrt(81-r);
            post(x,z,10,y,x*(z-1)==0?m.trim:r<32?WAXED_CUT_COPPER:WAXED_WEATHERED_CUT_COPPER);
        }
        post(0,1,21,24,m.post);
        b(0,25,1,GOLD_BLOCK);
        for(int x:new int[]{-12,-4,4,12}){
            across(x,9,7,11);post(x,11,6,8,CHAIN);
            box(x-1,3,10,x+1,5,12,ORANGE_STAINED_GLASS);
            b(x,4,11,SHROOMLIGHT);b(x,2,11,m.tile);
        }
        for(int s:SIDES){
            stall(14*s,3,ORANGE_WOOL,YELLOW_WOOL,WAXED_CUT_COPPER);
            for(int x=10;x<=16;x++)if(x%3!=0)post(x*s,7,10,11,m.trim);
        }
    }

    private void bell(){
        // The bell can be seen from both the incoming road and the market.
        // Its cage is central and taller than the two terracotta galleries.
        loft(0,5,0,12,m.stone,m.trim,IRON_BARS);
        for(int z:new int[]{-4,5}){
            arcade(-4,z,12,1,8,23,m.trim);
            beam(-4,4,24,z);
        }
        box(-5,24,-5,5,24,6,m.trim);
        for(int i=-6;i<=6;i++)for(int z=-6;z<=6;z++){
            int y=26+6-max(abs(i),abs(z));
            post(i,z,y-1,y,BRICKS);
        }
        post(0,0,33,36,m.trim);
        b(0,37,0,GOLD_BLOCK);
        post(0,1,20,23,m.post);
        box(-1,17,0,1,19,2,WAXED_CUT_COPPER);
        box(-2,16,-1,2,16,3,WAXED_WEATHERED_CUT_COPPER);
        b(0,15,1,IRON_BARS);
        for(int s:SIDES){
            int start=s<0?-17:5;
            for(int z:RAILS)arcade(start,z,0,3,4,7,m.trim);
            for(int z=-7;z<=8;z++){
                int y=8+min(z+7,8-z)/3;
                box(start,y-1,z,start+12,y,z,BRICKS);
            }
            stall(14*s,3,CYAN_WOOL,WHITE_WOOL,MANGROVE_PLANKS);
        }
    }
}
