package cn.crownatlas;

import static java.lang.Math.*;
import static net.minecraft.core.Direction.*;
import static net.minecraft.world.level.block.Blocks.*;

/** A sequence of open turning stairs around the gallery. A lord's hall can
 * take the first two storeys, with the stair landing on its side balcony. */
abstract class HighSeatsTower extends HighSeats {
    HighSeatsTower(Painter p,int x,int y,int z,Tradition style){super(p,x,y,z,style);}

    void keep(int m,int a,int f,int b,int flights,int side,int run){
        if(!hit(m-a-2,f-2,m+a+2,b+2))return;
        int top=3+12*flights;
        box(m-a,f,1,m+a,b,3,stone);
        int mid=(f+b)/2;
        for(int h=3;h<=top;h+=12){
            floor(m-a,f,m+a,b,h,h==top?stone:planks);
            if(h==15){
                // The double-height part of the hall faces the rear wall.
                floor(m-8,run+15,m+8,b-2,h,AIR);
                floor(m-8,run+14,m+8,run+14,h+1,bright);
                for(int s:SIGNS)floor(m+s*9,run+14,m+s*9,b-2,h+1,bright);
            }
            if(h==top)break;
            for(int s:SIGNS){
                for(int i=-a;i<=a;i++){
                    int v=s>0?b:f;
                    boolean rib=(i+a)%6==0||abs(i)==a;
                    post(m+i,v,h+1,h+11,rib?beam:wall);
                    if(!rib){
                        if(iron){
                            if(Math.floorMod(i+a,6)==3){
                                post(m+i,v,h+3,h+7,glass);
                                set(m+i,v,h+8,bright);
                            }
                        }else{
                            post(m+i,v,h+3,h+8-(abs(i)%3==0?1:0),abs(i)%3==0?wall:glass);
                            if(abs(i)%3!=0)set(m+i,v,h+9,stone);
                        }
                    }
                    if(rib||abs(i)>=a-2)post(m+i,v+s,h+1,h+11,iron?BRICKS:beam);
                    set(m+i,v+s,h,iron?h%24==3?stone:beam:bright);
                }
                for(int j=f;j<=b;j++){
                    int u=m+s*a;
                    boolean rib=(j-f)%6==0||j==b;
                    post(u,j,h+1,h+11,rib?beam:wall);
                    if(!rib&&(!iron||(j-f)%6==3))post(u,j,h+4,h+8,!iron&&(j-f)%3==0?bright:glass);
                    if(rib)post(u+s,j,h+1,h+11,iron?POLISHED_DEEPSLATE:beam);
                    set(u+s,j,h,iron?stone:bright);
                }
                // Heavy beams support each upper gallery.
                floor(m-a+1,mid+s*7,m+a-1,mid+s*7,h+11,beam);
                hang(m-side*5,mid+s*7,h+7,h+11);
            }
            // A furnished solar, archive and linen room occupy the upper tiers.
            if(h>=27&&side<0){
                // The furnace shafts take up the rear of the assay tower.
                table(m+2,f+7,7,h,true);
                for(int j=f+4;j<f+12;j++)set(m-a+2,j,h+1,j%3==0?BARREL:BOOKSHELF);
                set(m+4,f+12,h+1,SMITHING_TABLE);
                set(m+6,f+12,h+1,ANVIL);
            }else if(h>=27){
                int west=m-side*(a-3);
                for(int j=b-9;j<=b-4;j+=3)post(west,j,h+1,h+3,BOOKSHELF);
                set(west,b-3,h+1,BARREL);
                int desk=m-side*6;
                if(h%24==3)table(desk-2,f+5,5,h,true);
                else {
                    bed(desk,b-5,h+1);bed(desk+1,b-5,h+1);
                    set(desk-1,b-4,h+1,planks);set(desk-1,b-4,h+2,LANTERN);
                }
            }
        }
        for(int f0=0;f0<flights;f0++){
            int h=3+12*f0,dir=(f0&1)==0?1:-1,u=m+side*(dir==1?9:4);
            for(int i=0;i<12;i++){
                int v=run+(dir>0?i:11-i),height=h+i+1;
                floor(u-1,v,u+1,v,height-1,beam);
                box(u-1,v,height,u+1,v,height+4,AIR);
                for(int k=-1;k<=1;k++)step(u+k,v,height,stairs,dir>0?NORTH:SOUTH);
                post(u+side*2,v,height-1,height,beam);
                set(u+side*2,v,height+1,bright);
            }
        }
        for(int s:SIGNS){
            for(int i=-a-1;i<=a+1;i++){
                int v=s>0?b+1:f-1;
                post(m+i,v,top-2,top+1,stone);
                if(floorMod(i,4)<2)set(m+i,v,top+2,bright);
            }
            for(int j=f;j<=b;j++){
                int u=m+s*(a+1);
                post(u,j,top-2,top+1,stone);
                if(j%4<2)set(u,j,top+2,bright);
            }
        }
    }

    /** Octagonal projecting turrets. The cut corners expose the masonry
     * bands to the light on diagonal approaches. */
    void turret(int m,int v,int radius,int h,int rise){
        int r=radius+1;
        if(!hit(m-r,v-r,m+r,v+r))return;
        for(int i=max(-r,left-m);i<=min(r,right-m);i++)
            for(int j=max(-r,front-v);j<=min(r,back-v);j++){
                int d=max(max(abs(i),abs(j)),abs(i)+abs(j)-radius/2);
                if(d>r)continue;
                int a=m+i,b=v+j;
                if(d==radius||d==radius-1){
                    post(a,b,1,h,abs(i*j)==0?beam:wall);
                    for(int k=3;k<=h-10;k+=12){
                        if(min(abs(i),abs(j))==1){
                            post(a,b,k+3,k+8,glass);set(a,b,k+9,bright);
                        }
                    }
                }
                if(d<=radius)for(int k=3;k<h;k+=12)set(a,b,k,stone);
                if(d>=radius){
                    post(a,b,1,5,stone);
                    for(int k=3;k<h;k+=12)set(a,b,k,bright);
                    post(a,b,h-3,h,beam);
                }
                set(a,b,h,stone);
                int lo=h+1+(r-d)*rise/r,hi=h+1+(r-d+1)*rise/r;
                post(a,b,lo,hi,iron?d==r||i*j==0?metal:DEEPSLATE_TILES:d==r||i*j==0?RED_NETHER_BRICKS:BRICKS);
            }
        post(m,v,h+2+rise,h+6+rise,beam);
        set(m,v,h+7+rise,metal);
    }
}
