package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static cn.crownatlas.Civic.SIDES;
import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/**
 * Joinery for the provincial courts. PublicCourt owns paving and the survey.
 * The plan's centre is the tip of the public approach. Keep the front five
 * files open through z=0, the whole z=9 crosswalk and both outer verges.
 * All levels are independent of the chunk on which a piece is evaluated.
 */
class CivicArcade {
    final PublicCourt q;
    final RelicSite s;
    final Block timber,stone,trim;
    final int rear,high;
    CivicArcade(RelicSite site,boolean horses){
        s=site;q=new PublicCourt(site,horses);
        timber=q.wood;stone=q.base;trim=q.cap;
        rear=q.rear;high=max(rear,0);
    }

    // A ridge running across the plot. Brackets and the eave emerge from
    // the load-bearing beams, with no solid back wall at the public entrance.
    void shed(int x,int z,int w,int d,int h,Block tile){
        int y=h+high;
        if(!s.near(x,z,max(w,d)+1))return;
        for(int k:SIDES){
            for(int j:SIDES){
                int u=x+w*k,v=z+d*j;
                q.post(u,v,y);
                for(int n=1;n<=2;n++)s.column(u-k*n,v,y-4+n,y-3+n,timber);
            }
            s.box(x-w,y-1,z+d*k,x+w,y-1,z+d*k,s.aligned(timber,true));
            s.box(x+w*k,y,z-d,x+w*k,y,z+d,s.aligned(timber,false));
            for(int v=-d;v<=d;v++){
                int top=y+d-abs(v);
                s.column(x+w*k,z+v,y+1,top,abs(v)%2==1?trim:timber);
            }
            s.hang(x+k*(w-1),y-2,z+d);
        }
        for(int j=-d-1;j<=d+1;j++){
            int top=y+d+1-abs(j);
            s.box(x-w-1,top-1,z+j,x+w+1,top-1,z+j,s.aligned(timber,true));
            if(j==0)s.box(x-w-1,top,z,x+w+1,top,z,s.aligned(timber,true));
            else s.box(x-w-1,top,z+j,x+w+1,top,z+j,
                s.tile(tile,j<0?SOUTH:NORTH,RoofTile.Profile.PITCH));
        }
        if(w>=8)for(int k:SIDES){
            q.post(x+k*(w/2),z-d,y);
            s.box(x+k*(w/2),y,z-d,x+k*(w/2),y,z+d,s.aligned(timber,false));
        }
    }

    // Masonry portals have a high keystone, short imposts and a real
    // pass-through, also useful as a pair of intersecting open arcades.
    void gate(int x,int z,int w,int height,boolean peak){
        if(!s.near(x,z,w+1))return;
        int h=height+high;
        for(int i=-w;i<=w;i++){
            int run=w-abs(i);
            int y=h+(peak?run:run<2?run:2);
            for(int d=-1;d<=1;d++){
                int bottom=run==0?q.level(z+d)+1:y-1;
                s.column(x+i,z+d,bottom,y,run==0||d==0?stone:trim);
                s.put(x+i,y+1,z+d,i==0?timber:stone);
                if(run==0)s.put(x+i,h-2,z+d,trim);
                if(run==1)s.put(x+i,h-1,z+d,stone);
            }
        }
        for(int k:SIDES){
            s.put(x+w*k,h+2,z,LANTERN);
            s.put(x+w*k,h-1,z+2,trim);
            s.hang(x+w*k,h-2,z+2);
        }
        s.put(x,h+(peak?w:2),z+1,CHISELED_STONE_BRICKS);
    }

    // Round post-and-ring booth. The covering can be roof tile, stretched
    // canvas or thatch. A double thickness at the eaves supports the lamps.
    void rotunda(int x,int z,int r,int height,Block cover){
        if(!s.near(x,z,r))return;
        int y=height+high;
        for(int k:SIDES)for(int j:SIDES){
            q.post(x+k*(r-1),z+j,y);
            q.post(x+k,z+j*(r-1),y);
        }
        for(int i=-r;i<=r;i++)for(int j=-r;j<=r;j++){
            if(!s.owns(x+i,z+j)||!RelicSite.oct(i,j,r))continue;
            int ring=max(max(abs(i),abs(j)),(2*(abs(i)+abs(j))+2)/3);
            int d=r-ring;
            int top=y+d;
            Block face=d==0||d==r?timber:d==2?trim:cover;
            s.column(x+i,z+j,top-1,top,face);
        }
        s.put(x,y+r+1,z,timber);
        s.put(x,y+r+2,z,LANTERN);
        for(int k:SIDES)s.hang(x+k*r,y-2,z);
    }

    // Split pennants and yardarms for boatyards or signal posts.
    void mast(int x,int z,int h,Block colour){
        int y=q.level(z)+h;
        q.post(x,z,y);
        s.box(x-3,y-3,z,x+3,y-3,z,s.aligned(timber,true));
        for(int i=-3;i<=3;i++){
            if(i==0)continue;
            s.column(x+i,z,y-7+abs(i)%2,y-4,abs(i)==2?WHITE_WOOL:colour);
        }
        s.put(x,y+1,z,LANTERN);
    }

    // A working balance. Two different loads pull on the same long beam.
    // Set it at the rear or across the court with its pans off the axis.
    void balance(int z,int arm,int h,Block ore,Block standard){
        int y=q.level(z)+h;
        q.post(0,z,y+2);
        s.box(-arm-1,y,z,arm+1,y,z,s.aligned(timber,true));
        s.put(0,y+1,z,CHISELED_STONE_BRICKS);
        s.put(0,y+3,z,LANTERN);
        for(int k:SIDES){
            int x=k*arm,t=y-(k==1?6:5);
            for(int j:SIDES){
                s.column(x+j,z,t+1,y-1,CHAIN);
                s.put(x+j,t,z,WAXED_CUT_COPPER_SLAB);
            }
            s.put(x,t,z,WAXED_CUT_COPPER);
            s.put(x,t+1,z,k>0?standard:ore);
            s.put(x,y+1,z,trim);
        }
    }
    void stack(int x,int z,Block cargo){
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){
            int y=q.level(z+j);
            s.column(x+i,z+j,y+1,y+1+(j==0?1:0)+(i==0?1:0),cargo);
        }
        s.put(x,q.level(z)+4,z,LANTERN);
    }
    void loom(int x,int z,int w,int height,Block cloth){
        int top=q.level(z)+height;
        for(int k:SIDES)q.post(x+k*w,z,top);
        s.box(x-w,top,z,x+w,top,z,s.aligned(timber,true));
        for(int i=1-w;i<w;i++){
            int base=top-height+2+abs(i)%2;
            s.column(x+i,z,base,top-1,i%3==0?WHITE_WOOL:cloth);
            s.put(x+i,base,z,abs(i)==1?trim:WHITE_WOOL);
        }
    }
    void hives(int x,int z){
        for(int i=-2;i<=2;i+=2){
            int y=q.level(z);
            s.put(x+i,y+1,z,BEEHIVE);
            if(i==0)s.put(x,y+2,z,HONEYCOMB_BLOCK);
            s.put(x+i,y+(i==0?3:2),z,SPRUCE_SLAB);
        }
    }
}
