package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.FortPurpose.*;
import static java.lang.Math.*;

/** Secondary gates. All widths are measured from the surveyed door axis,
 * not from the wall midpoint. Keep the central five files at deck height
 * open to patrols and leave both end landings to Fortifications. */
final class FortOutwork {
    private static final int[] SIDES={-1,1};

    static void paint(Fortifications f){
        FortTradePlan market=f.purpose==MARKET?FortTradePlan.of(f.city):null;
        int span=switch(f.purpose){
            case MARKET -> market.span;
            case HARBOUR -> 16;
            case MARCH -> 17;
            case POSTERN -> 11;
            default -> throw new AssertionError(f.purpose);
        };
        // Put the main load on the flank with the longer run of wall.
        int side=f.shift>0||f.shift==0&&(f.city.t.id()+f.d)%2==0?-1:1;
        if(market!=null&&!market.tower){
            int rise=f.datum(span)-f.datum(-span);
            if(rise!=0)side=Integer.signum(rise);
        }
        int r=8,c=side*(span+r+1);
        boolean tower=market!=null&&market.tower;
        for(int u=f.left;u<=f.right;u++){
            int a=abs(u),deck=f.deck(u);
            for(int v=f.lo;v<=f.hi;v++){
                if(a<=span)passage(f,u,v,market);
                else if(!(tower&&abs(u-c)<=r&&FortTower.flank(f,u,v,c,r,false)))
                    FortRampart.curtain(f,u,v,deck);
            }
        }
        if(tower&&f.hit(c-r,-12,c+r,15))FortTower.finish(f,c,r,false);
        if(!f.hit(-22,-12,22,15))return;
        switch(f.purpose){
            case MARKET -> {
                if(tower)exchange(f,side);
                new FortTrade(f,market,side).build();
            }
            case HARBOUR -> {
                if(!FortHarbour.paint(f))harbour(f,side);
            }
            case MARCH -> barbican(f,side);
            case POSTERN -> FortLodge.build(f,side);
            default -> throw new AssertionError(f.purpose);
        }
    }

    private static int lip(int a){return 14-max(0,11-a)/3-max(0,a-12)*2;}
    private static int haunch(FortMasonry m,int a){
        return switch(m){
            case BAY,RED -> a*a/9;
            case RIVER,FROST,MAPLE -> max(0,a-4);
            case GRAIN -> a/3+max(0,a-6);
            case IRON -> max(0,a-5)*2;
            case SAND -> a<4?0:a-2;
            case FIR -> a;
        };
    }
    private static Block archivolt(FortMasonry m,int a){
        return switch(m){
            case FIR -> (a&1)==0?CALCITE:m.tile;
            case BAY -> a%3==0?WAXED_OXIDIZED_CUT_COPPER:m.trim;
            case SAND -> (a&1)==0?RED_SANDSTONE:SMOOTH_SANDSTONE;
            case RED -> a%3==1?BRICKS:m.trim;
            case IRON -> a%3==2?WAXED_CUT_COPPER:m.tile;
            default -> m.post;
        };
    }
    private static void passage(Fortifications f,int u,int v,FortTradePlan market){
        int a=abs(u),h=f.h;
        FortMasonry m=f.m;
        boolean strong=f.purpose==MARCH,small=f.purpose==POSTERN;
        int width=strong||small?7:market==null?10:market.opening;
        int outer=strong?lip(a):small?5:f.purpose==MARKET?7:8;
        int inner=strong?-7:small?-5:-6;
        if(v<inner-1||v>outer+1)return;
        // Each worker paints the projecting ring in its own column. Its
        // source jamb may be owned by the adjacent chunk.
        boolean rim=v<inner||v>outer;
        int g=f.ground(u,max(inner,min(outer,v)));
        boolean face=v==inner||v==outer,wood=m.gallery()||m==FortMasonry.GRAIN;
        if(a<width){
            int crown=strong?8:small?10:market==null?5:market.drop;
            int clearance=strong?(a<=3?17:14):a<=3?14:small?11:12;
            int top=min(h-2,max(g+clearance,h-crown-haunch(m,a)));
            if(rim){
                f.post(u,v,top,top+1,archivolt(m,a));
                f.b(u,top+2,v,a==0?m.carving:m.trim);
                return;
            }
            boolean rib=face||v==0||strong&&v==6;
            f.post(u,v,top+(rib?0:1),h-1,wood?m.boards:m.stone);
            if(rib){
                if(wood)f.b(u,top,v,f.beam);
                else f.b(u,top,v,a==0?m.carving:m.trim);
                f.b(u,top+1,v,archivolt(m,a));
            }
            if(strong&&(v==outer-1||v==inner+1)){
                int bottom=max(g+(a<=3?15:12),top-(v>0?4:2));
                f.post(u,v,bottom,top,IRON_BARS);
                if(a%2==0)f.b(u,bottom-1,v,IRON_BARS);
            }else if((v==inner+2||v==outer-2)&&a==4)f.light(u,v,top-2,top);
        }else{
            if(rim){
                if(a==width||a==width+1){
                    f.post(u,v,g,h-2,wood?m.post:m.trim);
                    f.b(u,g+3,v,m.carving);
                    f.b(u,h-7,v,m.carving);
                }
                return;
            }
            boolean edge=face||a==width;
            if(edge)f.facing(u,v,g,h-1);
            else f.post(u,v,g+1,h-1,m.stone);
            if(edge){
                f.b(u,g+2,v,m.trim);
                f.b(u,h-3,v,m.trim);
                if(wood&&(a==width||a%4==0))f.post(u,v,g+3,h-2,m.post);
                if(a==width&&v==0)f.post(u,v,g+4,g+5,SHROOMLIGHT);
            }
            if(face&&a==width+3){
                f.post(u,v,h-13,h-8,IRON_BARS);
                f.b(u,h-7,v,m.carving);
            }
        }
        f.b(u,h,v,m.trim);
        if(face)f.b(u,h+1,v,m.stone);
    }

    /** Open customs walk, a single tower of the local stoneworking school
     * and a public weighing beam hung over the town-facing apron. */
    private static void exchange(Fortifications f,int side){
        int h=f.h,k=h+8+f.importance;
        FortMasonry m=f.m;
        for(int v:new int[]{-6,7}){
            int face=Integer.signum(v);
            for(int a=-12;a<=12;a++){
                int x=a*side;
                boolean pier=a%4==0;
                if(pier){
                    f.post(x,v,h+1,k,m.post);
                    f.b(x,h+2,v,m.carving);
                    f.b(x,k-1,v+face,f.rafter);
                }else{
                    f.b(x,k-1,v,abs(a)%2==0?m.boards:m.trim);
                    if(abs(a)%2==1)f.b(x,k-2,v,m.trim);
                }
                f.b(x,k,v,f.beam);
                if(a%4==0&&a!=0){
                    for(int j=0;j<5;j++)f.b(x,h-2-j,v+face,f.device(0,j+2));
                }
            }
        }
        // The bay widens on the non-tower side into an enclosed toll office.
        for(int a=-13;a<=-5;a++)for(int v=-6;v<=7;v++){
            int x=a*side;
            if(abs(v)>=4&&(v==-6||v==7||a==-13||a==-5)){
                f.post(x,v,h+2,k-1,m.boards);
                if(a%3!=0)f.post(x,v,h+4,k-3,GLASS);
            }
        }
        for(int v=-8;v<=9;v++){
            int e=min(v+8,9-v);
            int y=k+1+switch(m){
                case FROST,GRAIN,FIR -> e;
                case IRON,SAND -> min(2,e);
                case MAPLE -> max(1,e/2)+(e==0?2:0);
                default -> e/2;
            };
            for(int x=-14;x<=13;x++){
                int lift=m==FortMasonry.MAPLE&&abs(x)>11?abs(x)-11:0;
                f.post(x*side,v,y-1,y+lift,e==0?m.trim:m.tile);
                if(x==-12||x==12||x==0)f.post(x*side,v,k,y-2,m.post);
            }
        }
        for(int sign:SIDES){
            int x=sign*5;
            f.box(x,k-1,-11,x,k,-6,m.post);
            f.post(x,-11,k-6,k-2,CHAIN);
            f.post(x,-11,k-14,k-9,CHAIN);
            f.box(x-1,k-15,-12,x+1,k-15,-10,WAXED_CUT_COPPER);
        }
        f.box(-7,k-8,-11,7,k-7,-11,f.m.post);
        f.post(0,-11,k-9,k+3,m.post);
        f.box(0,k,-11,0,k,-6,m.post);
        f.b(0,k-7,-12,m.carving);
        f.b(0,k-6,-12,LANTERN);
    }

    /** Wide open port gate. The two cheeks of its lifting frame face the
     * town and the quay. Counterweights and the raised sling hang clear of
     * the traffic below. A separate signal cage occupies the opposite pier. */
    private static void harbour(Fortifications f,int side){
        FortMasonry m=f.m;
        int h=f.h,post=-9*side,axis=h+12+f.importance;
        for(int sign:SIDES){
            int v=sign<0?-6:8;
            for(int u=-16;u<=16;u++){
                if(abs(u)>10)f.post(u,v,h+2,h+4,m.boards);
                if(u%4==0){
                    f.post(u,v,h+1,h+5,m.post);
                    f.b(u,h+1,v,m.trim);
                    if(u%8==0)f.b(u,h+6,v,LANTERN);
                }else f.b(u,h+3,v,f.beam);
                if(abs(u)%4==0&&abs(u)>=12){
                    for(int k=1;k<=3;k++){
                        int y=h-7+(k-1)*2;
                        f.post(u,v+sign*k,y,h-2,m.post);
                        f.b(u,h-1,v+sign*k,f.rafter);
                    }
                }
            }
            for(int p=-1;p<=1;p++){
                int x=post+p;
                f.post(x,v,h+1,axis+4,p==0?m.boards:m.post);
                f.b(x,axis+5,v,m.trim);
            }
            // Gears in front of both shear legs.
            int wheel=v+sign;
            for(int i=-4;i<=4;i++)for(int j=-4;j<=4;j++){
                int rr=i*i+j*j;
                if(rr>19||rr<10&&i*j!=0)continue;
                f.b(post+i,axis+j,wheel,rr==0?WAXED_CUT_COPPER:rr<10?m.boards:m.post);
            }
            int jib=v+sign*3;
            f.box(post-1,axis-1,v,post+1,axis+1,jib,m.post);
            for(int i=-8;i<=17;i++){
                int x=post+side*i,y=axis+floorDiv(i,2);
                f.post(x,jib,y-1,y+1,m.post);
                f.b(x,y,jib-sign,f.beam);
                if(i%4==0)f.b(x,y+1,jib,WAXED_CUT_COPPER);
                if(i>=0&&i<=12){
                    int back=axis-6+i;
                    f.post(x,jib,back-1,back,m.boards);
                }
            }
            int weight=post-7*side,tip=post+16*side;
            f.post(weight,jib,axis-8,axis-5,CHAIN);
            f.box(weight-1,axis-10,jib-1,weight+1,axis-8,jib+1,m.field);
            f.box(tip-1,axis+7,jib-1,tip+1,axis+9,jib+1,m.trim);
            f.post(tip,jib,h-3,axis+6,CHAIN);
            f.box(tip-1,h-5,jib-1,tip+1,h-3,jib+1,m.boards);
            f.box(tip,h-5,jib-1,tip,h-3,jib+1,m.post);
        }
        f.box(post,axis,-6,post,axis,8,m.post);
        f.box(post,axis+4,-6,post,axis+4,8,m.post);
        // Harbour signal station. Its lantern gallery stands below the jib.
        int lamp=side*12,high=h+10+f.importance;
        for(int i=-3;i<=3;i++)for(int v=-5;v<=7;v++){
            int x=lamp+i,z=abs(v-1);
            if(abs(i)==3&&z==5)f.post(x,v,h+1,high,m.post);
            if(z<=5)f.b(x,high,v,m.boards);
            if(z==5&&abs(i)<=2)f.post(x,v,h+4,high-1,LIGHT_BLUE_STAINED_GLASS);
            if(z==5)f.post(x,v,h+1,h+3,m.field);
            if(abs(i)<=1&&z==4)f.post(x,v,high-4,high-2,SEA_LANTERN);
            int roof=high+2+(3-abs(i))*(m==FortMasonry.FROST?2:1);
            f.post(x,v,roof-2,roof,m.tile);
        }
        int peak=high+(m==FortMasonry.FROST?8:5);
        f.standard(lamp,0,peak,side);
    }

    /** A forward artillery terrace with a double grille in the passage.
     * The inner face is a single casemate spanning the gate. Its return
     * walls stand clear of the walk and lead to an open firing gallery. */
    /** At the abbey, paired open bell cotes relay alarms across the valley.
     * They stand inside the merlons, on the upper firing platform only. */
    private static void bellCotes(Fortifications f,int floor){
        FortMasonry m=f.m;
        for(int s:SIDES){
            int x=5*s,z=3,head=floor+(s<0?10:8);
            f.box(x-3,floor+1,z-3,x+3,floor+1,z+3,m.trim);
            for(int i:SIDES)for(int j:SIDES){
                int u=x+2*i,v=z+2*j;
                f.post(u,v,floor+2,head,m.trim);
                f.b(u,floor+3,v,m.carving);
                f.b(u,head-1,v,m.carving);
                f.b(u+i,head,v,m.trim);
            }
            f.box(x-2,head,z-2,x+2,head,z+2,m.post);
            f.post(x,z,head-2,head-1,CHAIN);
            f.post(x,z,head-4,head-3,WAXED_COPPER_BLOCK);
            f.box(x-1,head-5,z-1,x+1,head-5,z+1,WAXED_CUT_COPPER);
            f.b(x,head-6,z,IRON_BARS);
            for(int i=-3;i<=3;i++)for(int j=-3;j<=3;j++){
                int ring=max(abs(i),abs(j));
                int y=head+1+2*(3-ring);
                f.post(x+i,z+j,y-2,y,ring==0?m.trim:m.tile);
            }
            f.post(x,z,head+8,head+10,IRON_BARS);
            f.b(x,head+11,z,WAXED_COPPER_BLOCK);
        }
    }

    /** A light signal gantry, read from the coast as two diverging stays
     * carrying a pennant and a lowered shutter on each side of a tall mast. */
    private static void semaphore(Fortifications f,int floor){
        FortMasonry m=f.m;
        f.box(-7,floor+1,-2,7,floor+1,4,m.boards);
        for(int s:SIDES){
            int x=6*s;
            f.post(x,1,floor+2,floor+10,m.post);
            f.post(x,1,floor+11,floor+12,m.trim);
            for(int i=0;i<6;i++){
                f.post(s*(6-i),1,floor+9+i,floor+10+i,m.post);
                f.post(s*(6-i),1,floor+2+i,floor+3+i,m.post);
            }
            f.post(4*s,1,floor+7,floor+10,CHAIN);
            f.box(4*s-1,floor+3,1,4*s+1,floor+6,1,m.boards);
            for(int i=-1;i<=1;i++)for(int j=0;j<=3;j++)
                f.b(4*s+i,floor+6-j,2,f.device(i,j));
            f.b(x,floor+13,1,LANTERN);
            f.post(s,1,floor+2,floor+10,m.post);
        }
        f.box(-8,floor+10,1,8,floor+10,1,m.post);
        f.post(0,1,floor+2,floor+15,m.post);
        f.standard(0,1,floor+15,1);
    }

    private static void barbican(Fortifications f,int side){
        int h=f.h;
        FortMasonry m=f.m;
        boolean roofed=m.gallery()||m==FortMasonry.GRAIN;
        int sill=h+7+f.importance/2;
        for(int x=-17;x<=17;x++){
            int a=abs(x),v=lip(a);
            int cap=a>=11?h+3:sill;
            f.post(x,v,h+1,cap,m.stone);
            f.b(x,cap,v,m.trim);
            if(a<10&&a%4==1)f.post(x,v,h+2,h+4,IRON_BARS);
            // Projecting corbels support covered drop slots on the outer rim.
            f.b(x,h+1,v+1,m.trim);
            if(a%3!=0){
                f.post(x,v+1,h-3,h,m.field);
                f.b(x,h-4,v+1,m.carving);
                f.post(x,v,cap+1,cap+2,m.stone);
                f.b(x,cap+3,v,m.trim);
            }
            if(a>9){
                if(a%4!=0)f.post(x,-7,h+2,h+3,m.trim);
                if(a==14){
                    f.post(x,-7,h+2,h+4,m.post);
                    f.b(x,h+5,-7,LANTERN);
                }
                continue;
            }
            f.post(x,-7,h+1,sill,m.stone);
            if(a%3==1)f.post(x,-7,h+3,h+5,IRON_BARS);
            f.box(x,sill,-7,x,sill,v,m.field);
            f.b(x,sill,-8,m.trim);
            if(a==9){
                for(int t=-6;t<v;t++){
                    f.post(x,t,abs(t)<4?h+6:h+1,sill-1,m.stone);
                    if(t%3!=0)f.post(x,t,sill+1,sill+2,m.trim);
                }
            }
            if(roofed){
                int rise=switch(m){
                    case FROST -> (9-a)*2/3;
                    case GRAIN -> (9-a)/2;
                    case MAPLE -> 2*(a>=8?1:0)+(9-a)/3;
                    default -> (9-a)/3;
                };
                for(int t:new int[]{-7,0,6}){
                    f.post(x,t,sill+1,sill+2+rise,a%3==0?m.post:m.boards);
                    if(a%3!=0)f.b(x,sill+2,t,IRON_BARS);
                }
                f.box(x,sill+3+rise,-9,x,sill+4+rise,7,a==9?m.trim:m.tile);
            }else{
                if(a%4<2)f.post(x,-7,sill+1,sill+3,m.trim);
                if(a==0||a==6){
                    f.post(x,-8,h+1,sill+3,m.carving);
                    f.b(x,sill+4,-8,LANTERN);
                }
                if(a<=2){
                    for(int j=0;j<9;j++)f.b(x,sill-j,-9,f.device(x,j));
                    f.b(x,sill+1,-9,f.beam);
                    f.b(x,sill+1,-8,f.rafter);
                }
            }
        }
        if(f.city.t.id()==104)bellCotes(f,sill);
        if(f.city.t.id()==153)semaphore(f,sill);
        // Portcullis winches occupy the two protected flanks.
        for(int sign:SIDES){
            int x=sign*12;
            f.box(x-1,h+1,4,x+1,h+2,9,m.boards);
            f.post(x,5,h+2,h+5,m.post);
            f.post(x,8,h+2,h+5,m.post);
            f.box(x,h+4,5,x,h+4,8,m.post);
            f.b(x,h+4,4,WAXED_CUT_COPPER);
            f.b(x,h+5,5,LANTERN);
            // Rebated arrow loops above the city-side sentry line. Large
            // offsets from the entrance leave the approach unobstructed.
            for(int i=9;i<=16;i++){
                int u=sign*i;
                boolean pier=i==9||i==13||i==16;
                if(pier){
                    int g=f.ground(u,-8);
                    f.post(u,-8,g,h-1,m.field);
                    f.post(u,-9,g,h-6,m.stone);
                    f.b(u,h-5,-9,m.carving);
                    f.b(u,h-11,-9,m.trim);
                }else{
                    int drop=i==11?0:1;
                    f.post(u,-8,h-7-drop,h-6,m.trim);
                    f.b(u,h-8-drop,-8,m.tile);
                    f.b(u,h-16,-8,m.field);
                }
                f.b(u,h-2,-8,m.trim);
            }
            f.box(sign*10,h-15,-9,x,h-15,-8,m.post);
            f.light(sign*11,-9,h-18,h-16);
        }
        FortMarch.build(f,side,sill);
    }

    /** A broad, chamfered dead-end platform. Only the outside projects
     * beyond the wall. The six rear files still form a clear patrol walk. */
    static void battery(Fortifications f){
        FortMasonry m=f.m;
        int h=f.h;
        for(int x=f.left;x<=f.right;x++){
            int a=abs(x),front=13-max(0,a-10);
            for(int v=f.lo;v<=f.hi;v++){
                if(a>16){FortRampart.curtain(f,x,v,f.deck(x));continue;}
                if(v< -7||v>front+1)continue;
                int g=f.ground(x,v);
                if(v==front+1){
                    if(a%5==0){
                        f.post(x,v,g,h-2,m.field);
                        f.b(x,h-1,v,m.carving);
                    }
                    continue;
                }
                if(v< -5){
                    if(a%4==0){
                        f.post(x,v,g,v==-6?h-3:h-10,v==-6?m.field:m.stone);
                        if(v==-7)f.b(x,h-9,v,m.trim);
                    }
                    continue;
                }
                boolean rim=v==-5||v==front||a==16;
                if(rim){
                    f.facing(x,v,g,h);
                    f.b(x,h-3,v,m.trim);
                    f.b(x,h-13,v,m.trim);
                }else f.post(x,v,g+1,h,m.stone);
                if(rim&&(a<16||abs(v)>=4)){
                    f.b(x,h+1,v,m.trim);
                    if(v>0&&a%4<2)f.b(x,h+2,v,m.stone);
                    if(v<0&&a%7==0)f.b(x,h+2,v,LANTERN);
                }
            }
        }
        if(!f.hit(-16,-7,16,15))return;
        for(int sign:SIDES){
            int at=sign*7;
            f.box(at-2,h+1,5,at+2,h+1,10,m.boards);
            for(int i:SIDES){
                f.post(at+i,6,h+2,h+3,m.post);
                f.post(at+i,10,h+2,h+4,m.post);
                f.box(at+i,h+2,6,at+i,h+2,10,m.post);
            }
            f.box(at,h+3,5,at,h+3,11,m.post);
            f.box(at,h+4,9,at,h+4,14,m.boards);
            f.b(at,h+4,15,POLISHED_DEEPSLATE);
            f.b(at,h+3,5,WAXED_CUT_COPPER);
            for(int i:SIDES)for(int j=1;j<=5;j++){
                int x=at+i*j,z=11-j/3;
                f.b(x,h+3,z,f.beam);
                if(j==3)f.b(x,h+3,z+1,WAXED_CUT_COPPER);
                f.b(x,h+3,6+j/2,CHAIN);
                if(j%2==0)f.b(x,h+3,5+j/2,CHAIN);
                if(j==5)f.b(x,h+3,9,m.post);
            }
        }
        // A small hood over the ammunition rack between the engines.
        f.box(-1,h+1,8,1,h+2,9,m.boards);
        for(int x:SIDES)for(int z:new int[]{7,10})f.post(2*x,z,h+1,h+4,m.post);
        for(int x=-3;x<=3;x++){
            int top=h+5+(3-abs(x))/2;
            f.box(x,top-1,6,x,top,11,m.tile);
        }
        f.standard(0,9,h+6,1);
    }
}
