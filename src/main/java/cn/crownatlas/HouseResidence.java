package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static cn.crownatlas.HouseFrame.*;
import static cn.crownatlas.HouseHall.BOTH;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;

/**
 * Family rooms cantilever over the low edge of a plot. The uphill wall has
 * its own stone footing. Leave the interior stair, two-storey door and beds
 * alone. Only change the outside two files, never the street itself.
 */
final class HouseResidence {
    private HouseResidence(){}
    static void front(HouseRoofline r){
        HouseFrame f=r.f;
        int a=r.a,b=r.b,down=r.down;
        if(!f.hit(-a-2,-b-2,a+2,b+2))return;
        plinth(r);
        if(r.h.upper){
            switch(f.tradition){
                case RED -> {
                    bay(r,down,5,false);
                    if(r.h.third&&r.rich)bay(r,-down,10,false);
                }
                case RIVER -> gallery(r,false);
                case FIR -> {
                    bay(r,down,5,false);
                    if(r.rich)bay(r,down,10,false);
                }
                case IRON -> bay(r,down,5,true);
                case FROST -> {
                    for(int s:BOTH)f.railU(-a-1,9,b*s,a+1);
                }
                case BAY -> gallery(r,true);
                case SAND -> {
                    bay(r,down,5,true);
                    if(r.h.third)bay(r,-down,10,true);
                }
                case MAPLE -> gallery(r,false);
                case GRAIN -> bay(r,down,5,false);
            }
        }
        switch(f.tradition){
            case RED -> brickArcade(r);
            case RIVER -> pileWalk(r);
            case FIR -> lancets(r);
            case IRON -> forge(r);
            case FROST -> trestles(r);
            case BAY -> portico(r);
            case SAND -> shade(r);
            case MAPLE -> veranda(r);
            case GRAIN -> framing(r);
        }
    }
    static void base(HouseFrame f,int u,int v,Block material){
        if(f.local(u,v))f.terrace(u,v,0,f.grade(u,v),material);
    }
    private static void plinth(HouseRoofline r){
        HouseFrame f=r.f;
        int a=r.a,b=r.b;
        Block facing=switch(f.tradition){
            case BAY,FIR->POLISHED_DIORITE;
            case SAND->CUT_SANDSTONE;
            case MAPLE->MUD_BRICKS;
            case IRON,FROST->COBBLED_DEEPSLATE;
            default->STONE_BRICKS;
        };
        // The fill follows the actual exposed height on each side. Break the
        // downhill face with cellar grilles, the retaining side with quoins.
        for(int s:BOTH)for(int z=-b;z<=b;z++){
            int x=s*a;
            if(!f.local(x,z))continue;
            int grade=f.grade(x,z);
            if(grade<0){
                f.fill(x,grade,z,x,0,z,facing);
                if(grade<=-2&&floorMod(z,4)==1)f.put(x,-1,z,f.sideGrate);
            }else if(grade>0&&floorMod(z,4)==0){
                f.fill(x,0,z,x,min(3,grade+1),z,facing);
            }
        }
        if(r.drop!=0)for(int x=-a;x<=a;x++){
            if(!f.local(x,-b))continue;
            int grade=f.grade(x,-b);
            if(grade<0)f.fill(x,grade,-b,x,0,-b,facing);
            if(grade>0&&x%3==0)f.fill(x,0,-b,x,min(3,grade+1),-b,facing);
        }
    }
    // An enclosed oriel with a real niche in the bedroom wall, resting on
    // corbels. It ends short of the middle door onto the smaller open balcony.
    private static void bay(HouseRoofline r,int s,int y,boolean screened){
        HouseFrame f=r.f;
        int x=s*(r.a-1),z=r.b;
        Block support=switch(f.tradition){
            case RED->BRICKS;case SAND->CUT_SANDSTONE;case IRON->DEEPSLATE_BRICKS;
            case FIR->QUARTZ_PILLAR;default->f.beams;
        };
        f.fill(x-2,y,z+1,x+2,y,z+2,f.wood);
        for(int k:BOTH){
            int edge=x+2*k;
            f.put(edge,y-1,z+1,stair(f.stairs,f.face(-1),true));
            f.fill(edge,y+1,z+1,edge,y+4,z+2,support);
            f.fill(edge,y+2,z+1,edge,y+3,z+1,screened?f.sideGrate:f.sidePane);
        }
        // Never open the supporting post next to the original balcony door.
        f.fill(x-1,y+1,z,x+1,y+3,z+1,AIR);
        f.fill(x-1,y+1,z+2,x+1,y+1,z+2,support);
        f.fill(x-1,y+2,z+2,x+1,y+3,z+2,screened?f.grate:f.pane);
        f.fill(x-2,y+4,z+1,x+2,y+4,z+2,f.trim);
        if(r.h.third&&y==5)f.fill(x-2,y+5,z+1,x+2,y+5,z+2,f.wood);
        else f.fill(x-2,y+5,z+2,x+2,y+5,z+2,stair(f.roof,f.face(-1),false));
        f.put(x,y+1,z+1,r.rich?POTTED_LILY_OF_THE_VALLEY:r.variant%2==0?POTTED_POPPY:FLOWER_POT);
    }
    private static void gallery(HouseRoofline r,boolean stone){
        HouseFrame f=r.f;
        int a=r.a,b=r.b;
        Block rail=stone?WARPED_FENCE:f.tradition==Tradition.MAPLE?MANGROVE_FENCE:DARK_OAK_FENCE;
        f.fill(-a,5,b+1,a,5,b+2,stone?POLISHED_DIORITE:f.wood);
        f.fill(-a,6,b+1,a,8,b+1,AIR);
        f.fill(-a,6,b+2,a,6,b+2,rail(rail,f.side));
        for(int s:BOTH){
            f.fill(s*a,6,b+1,s*a,6,b+2,rail(rail,f.front));
            f.put(s*a,6,b+2,f.branch(rail,-s,-1));
            if(!stone){
                f.upright(s*a,b+2,6,9);
                f.upright(s*3,b+2,6,9);
            }else f.put(s*a,7,b+2,LANTERN);
        }
        if(!stone){
            f.fill(-a,9,b+1,a,9,b+2,f.trim);
            f.fill(-a,10,b+2,a,10,b+2,stair(f.roof,f.face(-1),false));
            f.light(-2,8,b+2);f.light(2,8,b+2);
        }
    }
    private static void brickArcade(HouseRoofline r){
        HouseFrame f=r.f;
        int z=r.b+2;
        for(int s:BOTH){
            int n=s*3;
            f.fill(n,1,z,n,4,z,BRICKS);
            f.put(s*2,3,z,stair(BRICK_STAIRS,f.edge(s),true));
            f.put(s,4,z,stair(BRICK_STAIRS,f.edge(s),true));
            for(int y=5;y<r.e;y+=5)for(int t:BOTH)f.fill(s*r.a,y+1,t*r.b,s*r.a,y+4,t*r.b,BRICKS);
        }
        f.put(0,4,z,CHISELED_STONE_BRICKS);f.put(-2,4,z-1,BRICKS);f.light(-2,3,z-1);
    }
    private static void pileWalk(HouseRoofline r){
        HouseFrame f=r.f;
        int a=r.a,b=r.b,s=r.down;
        for(int v=-b;v<=b;v++)for(int d=1;d<=2;d++){
            int u=(a+d)*s;
            if(!f.local(u,v))continue;
            int grade=f.grade(u,v);
            if(grade>0)f.terrace(u,v,0,grade,f.wood);
            else f.put(u,0,v,f.wood);
            if(abs(v)==b||v%4==0){
                f.upright(u,v,min(-1,grade),d==2?4:0);
                if(d==2)f.put(u,5,v,f.wood);
            }else if(d==2)f.put(u,1,v,rail(DARK_OAK_FENCE,f.front));
            f.put(u,4,v,d==2?stair(f.roof,f.edge(-s),false):f.shingle.defaultBlockState());
        }
        f.railV((a+2)*s,4,-b,b);
        for(int v=-b+2;v<=b-1;v+=4)f.light((a+2)*s,3,v);
    }
    private static void lancets(HouseRoofline r){
        HouseFrame f=r.f;
        for(int s:BOTH){
            int x=r.a*s;
            f.fill(x,1,r.b,x,r.e,r.b,QUARTZ_PILLAR);
            f.fill(x,1,-r.b,x,r.e,-r.b,QUARTZ_PILLAR);
            for(int y=0;y<r.e;y+=5){
                f.fill(s*2,y+1,r.b,s*2,y+4,r.b,SMOOTH_QUARTZ);
                f.put(s*2,y+4,r.b+1,stair(SMOOTH_QUARTZ_STAIRS,f.edge(-s),true));
                f.put(s,y+4,r.b+1,CYAN_STAINED_GLASS);
            }
        }
    }
    private static void forge(HouseRoofline r){
        HouseFrame f=r.f;
        for(int s:BOTH){
            int u=s*r.a;
            for(int v=-r.b;v<=r.b;v+=4){
                int x=u+s;
                base(f,x,v,DEEPSLATE_BRICKS);
                f.fill(x,1,v,x,r.e,v,POLISHED_BLACKSTONE_BRICKS);
                for(int y=4;y<=r.e;y+=5)f.put(x,y,v,CHISELED_POLISHED_BLACKSTONE);
            }
            f.fill(3*s,1,r.b+2,3*s,4,r.b+2,POLISHED_BLACKSTONE_BRICKS);
        }
        f.railU(-3,4,r.b+2,3);
    }
    private static void trestles(HouseRoofline r){
        HouseFrame f=r.f;
        for(int s:BOTH)for(int t:BOTH){
            for(int y=1;y<r.e;y++){
                if(y%5==0)continue;
                if((y&1)==0)f.railU(s*(r.a-1),y,t*r.b,s*(r.a+1));
                else f.railV(s*r.a,y,t*(r.b-1),t*(r.b+1));
            }
            int u=s*(r.a+1),v=t*(r.b-2);
            base(f,u,v,COBBLED_DEEPSLATE);
            f.upright(u,v,1,r.e);
            f.put(u,r.e-1,v,stair(f.stairs,f.edge(-s),true));
            f.railU(s*(r.a-1),r.e,v,u);
        }
        f.railU(-3,4,r.b+2,3);
        for(int s:BOTH)f.put(s*3,4,r.b+2,BONE_BLOCK);
    }
    private static void portico(HouseRoofline r){
        HouseFrame f=r.f;
        int z=r.b+2;
        for(int s:BOTH){
            f.fill(s*3,1,z,s*3,4,z,QUARTZ_PILLAR);
            f.put(s*2,3,z,stair(SMOOTH_QUARTZ_STAIRS,f.edge(s),true));
            f.put(s,4,z,stair(SMOOTH_QUARTZ_STAIRS,f.edge(s),true));
        }
        f.put(0,4,z,SMOOTH_QUARTZ);f.put(-2,4,z-1,SMOOTH_QUARTZ);f.light(-2,3,z-1);
    }
    private static void shade(HouseRoofline r){
        HouseFrame f=r.f;
        int b=r.b;
        for(int s:BOTH){
            f.fill(s*3,1,b+2,s*3,4,b+2,CHISELED_SANDSTONE);
            f.put(s*2,3,b+2,stair(SMOOTH_SANDSTONE_STAIRS,f.edge(s),true));
            f.fill(s*r.a,1,b,s*r.a,r.e,b,CUT_SANDSTONE);
            for(int v=-b+2;v<=b-2;v+=3){
                f.fill(s*r.a,2,v,s*r.a,3,v,f.sideGrate);
                f.put(s*(r.a+1),4,v,SMOOTH_SANDSTONE_SLAB);
            }
        }
        for(int u=-2;u<=2;u++)f.put(u,4,b+2,u%2==0?WHITE_WOOL:Civic.colour(f.tradition));
    }
    private static void veranda(HouseRoofline r){
        HouseFrame f=r.f;
        for(int y=5;y<=r.e;y+=5)for(int s:BOTH){
            f.fill(-r.a,y-1,r.b*s+s,r.a,y-1,r.b*s+s,f.trim);
            f.fill(-r.a,y,r.b*s+s,r.a,y,r.b*s+s,f.shingle);
            f.fill(-r.a,y-1,(r.b+2)*s,r.a,y-1,(r.b+2)*s,stair(f.roof,f.face(-s),false));
            f.fill((r.a+1)*s,y-1,-r.b,(r.a+1)*s,y-1,r.b,f.trim);
            f.fill((r.a+1)*s,y,-r.b,(r.a+1)*s,y,r.b,f.shingle);
            f.fill((r.a+2)*s,y-1,-r.b,(r.a+2)*s,y-1,r.b,stair(f.roof,f.edge(-s),false));
            for(int t:BOTH){
                int u=s*(r.a+1),v=t*(r.b+1);
                f.fill(u,y,v,u+s,y,v+t,f.trim);
                if(y<r.e)f.put(u+s,y+1,v+t,f.cap);
                f.light(u,y-1,v);
            }
        }
    }
    private static void framing(HouseRoofline r){
        HouseFrame f=r.f;
        for(int y=0;y<r.e;y+=5)for(int s:BOTH)for(int t:BOTH){
            if(s==r.down&&t>0&&y==5)continue;
            for(int i=0;i<3;i++){
                f.put(s*(r.a-i),y+1+i,t*r.b,f.post);
                f.put(s*r.a,y+1+i,t*(r.b-i),f.post);
            }
        }
    }
}
