package cn.crownatlas;

import net.minecraft.world.level.block.Block;

import static cn.crownatlas.Port.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Moored hulls, not entities. Neither the waterline nor the deck depends
 * on the chunk in which the keel happens to lie. +v points toward the bow. */
final class PortShip {
    private final Port b;
    private final int x,z,span,half,land;
    private final boolean cog;
    private PortShip(Port b,int x,int z,int half,int span,boolean cog){
        this.b=b;this.x=x;this.z=z;this.span=span;this.half=half;this.cog=cog;
        land=cog?1:-1;
    }
    static void merchant(Port b){
        boolean lake=b.variant<4;
        int half=lake?(b.variant==2?13:15):18;
        PortShip s=new PortShip(b,-40,192,half,6,true);
        s.hull();
        if(!lake)s.castles();
        if(b.variant==4||b.variant==8)s.rig();
        else PortBoats.rig(b,s.x,s.z,true);
    }
    static void cutter(Port b){
        PortShip s=new PortShip(b,39,184,12,4,false);
        s.hull();
        if(b.variant==5||b.variant==6)s.cutterRig();
        else PortBoats.rig(b,s.x,s.z,false);
    }
    private int width(int v){
        if(v>half-9)return max(0,(span*(half-v)+4)/9);
        if(v<1-half+3)return span-max(0,(4-half-v)/2);
        return span;
    }
    private void hull(){
        for(int v=-half;v<=half;v++){
            int w=width(v);
            for(int i=-w;i<=w;i++){
                int u=x+i,k=z+v,d=w-abs(i);
                if(!b.owns(u,k))continue;
                // A rounded submerged shell, contrasting sheer strake,
                // timber ribs, then a flush accessible deck at y=66.
                int low=63-min(3,d);
                b.post(u,k,low,63,DARK_OAK_PLANKS);
                b.post(u,k,64,65,d==0?SPRUCE_PLANKS:STRIPPED_SPRUCE_WOOD);
                if(d==0){
                    b.set(u,65,k,b.axis(STRIPPED_OAK_LOG,false));
                    if(v%4==0)b.post(u,k,63,66,DARK_OAK_LOG);
                }
                b.set(u,66,k,d==0?b.axis(STRIPPED_DARK_OAK_LOG,false):
                        (v%6==0?STRIPPED_OAK_LOG:OAK_PLANKS).defaultBlockState());
                boolean boarding=i==land*w&&(cog?v>=-7&&v<=-5:v>=-6&&v<=-4);
                if(d==0&&!boarding){
                    if(v%4==0)b.set(u,67,k,SPRUCE_LOG);
                    else b.rail(u,67,k,DARK_OAK_FENCE,false);
                }
            }
        }
        for(int d:BOTH){
            if(cog){
                int u=x+d*5;
                b.post(u,z+7,67,68,SPRUCE_LOG);
                b.set(u,69,z+7,LANTERN);
            }else{
                b.post(x+d*2,z-10,67,68,STRIPPED_DARK_OAK_LOG);
                b.set(x+d*2,69,z-10,LANTERN);
            }
        }
        b.post(x,z+half,62,cog?71:69,STRIPPED_DARK_OAK_LOG);
        b.post(x,z-half-1,61,cog?68:66,DARK_OAK_LOG);
        b.post(x,z-half-2,61,64,SPRUCE_PLANKS);
        for(int i=-1;i<=1;i++)for(int v=3;v<=5;v++){
            b.set(x+i,66,z+v,i==0?SPRUCE_TRAPDOOR:STRIPPED_SPRUCE_LOG);
        }
    }
    private void castles(){
        for(int j=-half;j<=-11;j++){
            int r=width(j),k=z+j;
            for(int i=-r;i<=r;i++){
                int u=x+i;
                if(!b.owns(u,k))continue;
                int a=abs(i);
                if(a==r||j==-half||j==-11){
                    if(j!=-11||a>1){
                        boolean posts=a==r&&j%3==0||a%3==0&&(j==-11||j==-half);
                        b.post(u,k,67,69,posts?DARK_OAK_LOG:SPRUCE_PLANKS);
                        if(!posts)b.set(u,68,k,YELLOW_STAINED_GLASS);
                    }
                }
                if(j!=-11||a>1)b.set(u,70,k,a==r?DARK_OAK_PLANKS:SPRUCE_PLANKS);
                if(a==r||j==-half)b.rail(u,71,k,SPRUCE_FENCE,j==-half);
            }
        }
        for(int d:BOTH){
            b.post(x+d*3,z-17,71,72,DARK_OAK_LOG);
            b.set(x+d*3,73,z-17,LANTERN);
        }
        // Port-side cabin opening and separate companionway.
        for(int i=2;i<=3;i++)for(int k=0;k<4;k++){
            int j=z-8-k;
            b.post(x+i,j,67,66+k,SPRUCE_PLANKS);
            b.stair(x+i,67+k,j,SPRUCE_STAIRS,b.in);
        }
        b.beam(x-1,70,z-11,x+1,STRIPPED_SPRUCE_LOG);
        b.lamp(x,69,z-16);
        b.box(x-2,67,z-17,x+2,67,z-17,SPRUCE_PLANKS);
        PortQuay.crate(b,x-4,67,z-14);
        PortQuay.crate(b,x-4,67,z-6);
        for(int j=11;j<=half;j++){
            int r=width(j);
            for(int i=-r;i<=r;i++){
                int u=x+i,k=z+j;
                b.post(u,k,67,68,abs(i)==r?DARK_OAK_PLANKS:SPRUCE_PLANKS);
                if(abs(i)==r)b.rail(u,69,k,SPRUCE_FENCE,false);
            }
        }
        for(int i=-1;i<=1;i++){
            b.stair(x+i,67,z+9,SPRUCE_STAIRS,b.out);
            b.set(x+i,67,z+10,SPRUCE_PLANKS);
            b.stair(x+i,68,z+10,SPRUCE_STAIRS,b.out);
        }
        for(int k=0;k<=11;k++){
            int h=69+k/3;
            b.set(x,h,z+14+k,b.axis(STRIPPED_SPRUCE_LOG,false));
            if(k%3==0&&k>0)b.set(x,h-1,z+14+k,SPRUCE_LOG);
        }
        b.set(x,73,z+25,LANTERN);
    }
    /** A curved broad course below the topmast, with a high clew on each
     * side, a real yard and a second, smaller topsail. */
    private void square(int cz,int yard,int wide,int tall,boolean emblem){
        b.beam(x-wide-1,yard,cz,x+wide+1,STRIPPED_SPRUCE_LOG);
        for(int i=-wide;i<=wide;i++){
            int a=abs(i),count=tall-(a*a*2/(wide*wide)),previous=cz;
            for(int j=1;j<=count;j++){
                int k=cz+(int)round(4.*j*(count-j)/(count*count)*(wide>=7?3:2)
                        *(1.-.78*a*a/(wide*wide)));
                Block cloth;
                if(a==wide||j==count)cloth=LIGHT_GRAY_WOOL;
                else if(emblem&&b.style==0&&(a<=1&&j>=3&&j<=tall-2||a<=4&&j>=5&&j<=6))cloth=b.dye;
                else if(emblem&&b.style==1&&abs(j-tall/2)+a<=4)cloth=a==0?b.trim:b.dye;
                else if(emblem&&b.style==2&&a>=3&&a<=4)cloth=b.dye;
                else if(!emblem&&j<=2&&b.style==2)cloth=b.dye;
                else cloth=WHITE_WOOL;
                b.box(x+i,yard-j,previous,x+i,yard-j,k,cloth);
                previous=k;
            }
        }
    }
    private void rig(){
        int yard=b.style==2?89:86;
        b.post(x,z,66,yard+9,STRIPPED_DARK_OAK_LOG);
        square(z+1,yard,8,13,true);
        square(z+1,yard+9,5,6,false);
        b.box(x-1,yard+1,z-1,x+1,yard+1,z+1,SPRUCE_PLANKS);
        for(int s:BOTH)b.rail(x+s,yard+2,z,SPRUCE_FENCE,false);
        b.ladder(x,z-1,67,yard+1,b.in);
        b.flag(x,z,yard+10,yard+15,1,b.dye);
        // Running stays on either side. Never put rigging on the boarding gap.
        for(int s:BOTH)for(int i=0;i<=5;i++){
            int u=x+s*(i+1),hi=yard-3*i,lo=i==5?68:hi-3;
            b.post(u,z-2,lo,hi,CHAIN);
            if(i<5)b.set(u,lo,z-2,b.axis(CHAIN,true));
        }
        b.beam(x-1,yard,z-2,x+1,SPRUCE_LOG);
        for(int s:BOTH)b.girder(x+s,yard,z-2,z,SPRUCE_LOG);
        // A sharply raked mizzen over the sterncastle.
        b.post(x,z-14,71,85,STRIPPED_SPRUCE_LOG);
        triangular(z-14,74,11,7,b.style==1);
        b.flag(x,z-14,86,89,-1,b.dye);
        // Headsail above the raised foredeck, meeting the bowsprit.
        for(int j=0;j<=15;j++){
            int k=z+6+j;
            int h=84-(j*11)/15;
            if(j==0)b.post(x,k,69,h,SPRUCE_LOG);
            else b.post(x,k,73,h,j==1?LIGHT_GRAY_WOOL:WHITE_WOOL);
            b.set(x,h+1,k,b.axis(CHAIN,false));
        }
    }
    private void triangular(int centre,int low,int tall,int reach,boolean striped){
        for(int i=-reach;i<=reach;i++){
            int h=low+1+(reach-i)*(tall-1)/(2*reach);
            b.set(x,h+1,centre+i,b.axis(STRIPPED_SPRUCE_LOG,false));
            int bottom=low+max(0,-i)/3;
            b.post(x,centre+i,bottom,h,striped&&floorMod(i,4)<2?b.dye:WHITE_WOOL);
            if(i<reach)b.girder(x,low-1,centre+i,centre+i+1,STRIPPED_SPRUCE_LOG);
        }
    }
    private void cutterRig(){
        b.post(x,z,66,85,SPRUCE_LOG);
        b.flag(x,z,86,90,-1,b.dye);
        if(b.style==2)square(z+1,84,6,11,true);
        else triangular(z+1,71,13,9,true);
        b.box(x-1,70,z-1,x+1,70,z+1,SPRUCE_PLANKS);
        b.ladder(x+1,z,67,70,b.right);
        b.box(x-2,67,z-11,x+2,68,z-8,SPRUCE_PLANKS);
        for(int i=-1;i<=1;i++){
            b.stair(x+i,67,z-7,SPRUCE_STAIRS,b.in);
            b.stair(x+i,68,z-8,SPRUCE_STAIRS,b.in);
        }
        b.beam(x-2,69,z-9,x+2,STRIPPED_SPRUCE_LOG);
        for(int j=0;j<7;j++)b.set(x,68+j/3,z+9+j,b.axis(STRIPPED_OAK_LOG,false));
        b.set(x,71,z+15,LANTERN);
    }
}
