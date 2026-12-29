package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static cn.crownatlas.HouseFrame.*;
import static cn.crownatlas.HouseHall.BOTH;
import static cn.crownatlas.SettlementPlan.Use.*;
import static cn.crownatlas.SettlementPlan.Use.BELL;
import static net.minecraft.world.level.block.Blocks.*;

/** The front of a house runs along U. Extensions stop at the original
 * porch line and never require a wider parcel or a narrower street. */
final class HouseDetails {
    private HouseDetails(){}
    static int windowTop(HouseFrame f){
        return switch(f.tradition){
            case FIR,IRON -> 4;
            case FROST,MAPLE -> 2;
            default -> 3;
        };
    }
    static Block shutter(HouseFrame f){
        return switch(f.tradition){
            case BAY,FIR -> WARPED_TRAPDOOR;
            case RED,MAPLE -> MANGROVE_TRAPDOOR;
            case IRON -> IRON_TRAPDOOR;
            case FROST,RIVER -> SPRUCE_TRAPDOOR;
            case SAND -> JUNGLE_TRAPDOOR;
            case GRAIN -> DARK_OAK_TRAPDOOR;
        };
    }
    static void frontage(HouseHall h){
        HouseFrame f=h.f;
        int a=h.a,b=h.b,end=b+h.porch;
        switch(f.tradition){
            case BAY,RIVER -> gallery(h);
            case IRON -> {
                // Two stacks of different heights carried by the rear wall.
                int stacks=h.upper||h.use==FORGE?2:1;
                for(int i=0;i<stacks;i++){
                    int x=-a+1+i*3,top=h.eave+10+i*3;
                    f.fill(x,1,-b-1,x+1,top,-b,BRICKS);
                    for(int y=4;y<=top;y+=5)f.fill(x,y,-b-1,x+1,y,-b,DEEPSLATE_BRICKS);
                    f.fill(x,top,-b-1,x+1,top,-b,POLISHED_BLACKSTONE);
                    f.fill(x,top+1,-b-1,x+1,top+1,-b,BRICK_WALL);
                }
            }
            case MAPLE -> {
                // Lower eaves surround every occupied storey. The four
                // corners lift above the run, exposing the red brackets.
                for(int y=5;y<=h.eave;y+=5)for(int s:BOTH){
                    f.fill(-a,y-1,(b+1)*s,a,y-1,(b+1)*s,f.trim);
                    f.fill(-a,y,b*s+s,a,y,b*s+s,f.shingle);
                    f.fill(-a,y-1,(b+2)*s,a,y-1,(b+2)*s,stair(f.roof,f.face(-s),false));
                    f.fill((a+1)*s,y,-b,(a+1)*s,y,b,f.shingle);
                    f.fill((a+1)*s,y-1,-b,(a+1)*s,y-1,b,f.trim);
                    f.fill((a+2)*s,y-1,-b,(a+2)*s,y-1,b,stair(f.roof,f.edge(-s),false));
                    for(int t:BOTH){
                        int u=s*(a+1),v=t*(b+1);
                        f.fill(u,y,v,u+s,y,v+t,f.trim);
                        f.put(u+s,y+1,v+t,f.cap);
                        f.light(u, y-1, v);
                    }
                }
            }
            case FROST -> {
                // Interlocked longhouse timbers, exposed beyond the wall.
                for(int s:BOTH)for(int t:BOTH)for(int y=1;y<h.eave;y++){
                    if(y%5==0)continue;
                    if((y&1)==0)f.railU(s*(a-1),y,t*b,s*(a+1));
                    else f.railV(s*a,y,t*(b-1),t*(b+1));
                }
            }
            case GRAIN -> {
                for(int y=0;y<h.eave;y+=5)for(int s:BOTH)for(int t:BOTH){
                    for(int i=0;i<3;i++){
                        f.put(s*(a-i),y+1+i,t*b,f.post);
                        f.put(s*a,y+1+i,t*(b-i),f.post);
                    }
                }
            }
            case SAND,FIR,RED -> {
                Block material=switch(f.tradition){
                    case FIR -> QUARTZ_PILLAR;
                    case SAND -> CUT_SANDSTONE;
                    default -> BRICKS;
                };
                int post=h.use==FORGE?5:h.use==BARN||h.use==STABLE?4:3;
                for(int s:BOTH){
                    f.fill(s*post,1,end,s*post,4,end,material);
                    f.put(s*post,4,end,f.trim);
                    f.put(s*(post-1),3,end,stair(f.roof,f.edge(s),true));
                }
                f.put(0,4,end,material);
            }
        }
    }
    private static void gallery(HouseHall h){
        HouseFrame f=h.f;
        int a=h.a,b=h.b,v=b+h.porch;
        boolean stone=f.tradition==Tradition.BAY;
        Block pillar=stone?QUARTZ_PILLAR:f.beams;
        Block lintel=stone?SMOOTH_QUARTZ:f.trim;
        Block moulding=stone?SMOOTH_QUARTZ_STAIRS:DARK_OAK_STAIRS;
        // Each supporting pier meets the actual terrain, including the
        // corners of the gallery outside the paved strip at the doorway.
        for(int u=-a;u<=a;u++)for(int d=b+1;d<=v;d++){
            if(!f.local(u,d)||Math.abs(u)<=3)continue;
            int grade=f.grade(u,d);
            if(Math.abs(u)==a&&d==v)f.terrace(u,d,0,grade,f.rubble(u,0,d));
            else if(grade>0)f.terrace(u,d,0,grade,stone?POLISHED_DIORITE:f.wood);
            else f.put(u,0,d,stone?POLISHED_DIORITE:f.wood);
        }
        f.fill(-a,4,v,a,4,v,lintel);
        f.fill(-a,5,b+1,a,5,v,stone?SMOOTH_QUARTZ:f.wood);
        for(int s:BOTH)for(int col:new int[]{3,a}){
            int x=s*col;
            f.fill(x,1,v,x,4,v,pillar);
            for(int t:BOTH)if(Math.abs(x+t)<=a){
                f.put(x+t,3,v,stair(moulding,f.edge(-t),true));
                if(stone&&col==3&&s==-t)f.put(x+t*2,4,v,stair(moulding,f.edge(-t),true));
            }
        }
        if(!h.upper)return;
        f.fill(-a,6,v,a,6,v,rail(stone?WARPED_FENCE:DARK_OAK_FENCE,f.side));
        for(int s:BOTH){
            f.fill(3*s,6,b+1,3*s,7,v-1,AIR);
            f.fill(a*s,6,b+1,a*s,6,v-1,rail(stone?WARPED_FENCE:DARK_OAK_FENCE,f.front));
            for(int col:new int[]{3,a}){
                int x=s*col;
                f.fill(x,6,v,x,stone?6:9,v,pillar);
                f.put(x,7,v,stone?LANTERN:pillar);
            }
        }
        if(!stone){
            f.fill(-a,9,b+1,a,9,v,f.trim);
            f.fill(-a,10,b+1,a,10,v-1,f.shingle);
            f.fill(-a,10,v,a,10,v,stair(f.roof,f.face(-1),false));
            f.light(-2,8,v);f.light(2,8,v);
        }
    }
    static void terrace(HouseHall h){
        HouseFrame f=h.f;
        int y=h.eave,a=h.a,b=h.b;
        f.fill(-a-1,y,-b-1,a+1,y,b+1,SMOOTH_SANDSTONE);
        for(int s:BOTH){
            f.fill(-a,y+1,s*b,a,y+1,s*b,CUT_SANDSTONE);
            f.fill(s*a,y+1,-b,s*a,y+1,b,CUT_SANDSTONE);
            for(int i=-a;i<=a;i+=3)f.put(i,y+2,s*b,SANDSTONE_SLAB);
            for(int i=-b;i<=b;i+=3)f.put(s*a,y+2,i,SANDSTONE_SLAB);
            for(int t:BOTH){
                f.put(s*a,y+2,t*b,CHISELED_SANDSTONE);
                f.put(s*a,y+3,t*b,SANDSTONE_SLAB);
            }
        }
        if(h.use==BELL||h.use==LODGE||h.use==HALL||h.use==STORE||f.dice(a,b,4)==0){
            dome(f,h.use==BELL?-2:0,y+1,0,h.use==HALL?4:3);
        }else{
            // Canvas shade and cooling jars, offset from the inner stair.
            for(int i=-a+1;i<=0;i++)for(int j=0;j<=b-2;j++){
                if((i==1-a||i==0)&&(j==0||j==b-2))f.fill(i,y+1,j,i,y+3,j,JUNGLE_FENCE);
                f.put(i,y+4,j,i%3==0?ORANGE_WOOL:WHITE_WOOL);
            }
            f.put(-a+2,y+1,2,BARREL);
            f.put(-a+2,y+2,2,FLOWER_POT);
        }
    }
    static void dome(HouseFrame f,int x,int y,int z,int r){
        Block colour=f.dice(7,9,3)==0?WAXED_CUT_COPPER:WAXED_WEATHERED_CUT_COPPER;
        for(int u=-r;u<=r;u++)for(int v=-r;v<=r;v++){
            int d=u*u+v*v;
            if(d>r*r+1)continue;
            int top=(int)Math.sqrt(r*r+1-d);
            f.put(x+u,y,z+v,CUT_SANDSTONE);
            f.fill(x+u,y+1,z+v,x+u,y+1+top,z+v,colour);
        }
        f.put(x,y+r+2,z,WAXED_CUT_COPPER);
        f.put(x,y+r+3,z,LIGHTNING_ROD);
    }
}
