package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;

import static cn.crownatlas.Port.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** A deep stone arm shelters the anchorage, a shorter return arm marks
 * the near channel. Both can be walked from the quay without jumping. */
final class PortLight {
    private PortLight(){}
    private static int radius(int x,int z){
        return max(max(abs(x),abs(z)),(2*(abs(x)+abs(z))+2)/3);
    }
    static void mole(Port b,int side){
        boolean tall=side<0;
        int x=tall?-29:43,z=tall?231:b.style==2?216:205,wall=63*side;
        int widen=tall?7:4;
        for(int i=b.x1;i<=b.x2;i++)for(int k=max(b.z1,152);k<=b.z2;k++){
            if(i*side<=12)continue;
            int d=min(radius(i-wall,max(0,k-z)),radius(max(0,max(abs(x)-abs(i),abs(i)-63)),k-z));
            int cap=radius(i-x,k-z);
            d=min(d,cap-widen);
            if(d>8)continue;
            int roll=b.roll(i,3,k,13);
            if(d>3){
                int h=QUAY+3-d+(roll<5?1:0);
                if(d==8&&roll<7)continue;
                b.pierStone(i,k,h);
                b.set(i,h,k,roll<5?TUFF:roll<10?COBBLESTONE:MOSSY_COBBLESTONE);
                if(d==4&&roll>=8)b.set(i,h+1,k,COBBLESTONE_SLAB);
            }else{
                b.pierStone(i,k,QUAY);
                if(d==3){
                    b.set(i,QUAY+1,k,roll<3?ANDESITE:STONE_BRICKS);
                    if((k%17==1&&k<z-7||k==z+3&&abs(i)%12==0)&&cap>widen+4)
                        b.set(i,QUAY+2,k,LANTERN);
                }else b.set(i,QUAY,k,d==2?POLISHED_ANDESITE:roll<3?ANDESITE:roll==4?TUFF:STONE_BRICKS);
            }
        }
        if(!b.near(x,z,10,10))return;
        if(tall)tower(b,x,z);else beacon(b,x,z);
    }
    private static void tower(Port b,int cx,int cz){
        int turns=b.style==1?3:2,top=QUAY+12*turns;
        Block band=b.style==0?RED_TERRACOTTA:b.style==1?PRISMARINE_BRICKS:DEEPSLATE_BRICKS;
        for(int i=-7;i<=7;i++)for(int k=-7;k<=7;k++){
            int x=cx+i,z=cz+k;
            if(!b.owns(x,z))continue;
            int r=radius(i,k);
            if(r>7)continue;
            if(r==5||r==6){
                boolean edge=abs(i)+abs(k)==7&&max(abs(i),abs(k))==5;
                for(int y=1;y<top-QUAY;y++){
                    boolean door=i<0&&abs(k)<=1&&y<=5-abs(k);
                    if(door)continue;
                    boolean skirt=y<=6||y>=top-QUAY-2;
                    if(r==6&&!skirt)continue;
                    Block face;
                    if(y<=5)face=b.stone(x,y+QUAY,z);
                    else if(y==6||y%12==0||edge)face=POLISHED_ANDESITE;
                    else if(y%12>=8&&y%12<=10)face=band;
                    else face=b.roll(x,y,z,10)==0?WHITE_TERRACOTTA:SMOOTH_SANDSTONE;
                    // One high narrow light for every turn of the stair.
                    if((i==0||k==0)&&!skirt){
                        int sill=i>0?6:i<0?12:k>0?9:3;
                        if(floorMod(y-sill,12)<2)face=LIGHT_BLUE_STAINED_GLASS;
                    }
                    b.set(x,QUAY+y,z,face);
                }
                if(i==-6&&k==0)b.set(x,QUAY+6,z,CHISELED_STONE_BRICKS);
                if(i==-6&&abs(k)==2)b.set(x,QUAY+5,z,STRIPPED_DARK_OAK_LOG);
            }
            if(abs(i)<=1&&abs(k)<=1)b.post(x,z,QUAY+1,top-1,POLISHED_ANDESITE);
            // Keep the final six treads open at the top of the spiral.
            if(!(i>=-3&&i<=-2&&abs(k)<=1))b.set(x,top,z,r>=6?POLISHED_ANDESITE:SPRUCE_PLANKS);
            if(r==7){
                b.set(x,top-1,z,STONE_BRICKS);
                if(i==0||k==0||abs(i)+abs(k)==10){
                    b.set(x,top+1,z,STONE_BRICKS);
                    if(i==0||k==0)b.set(x,top+2,z,LANTERN);
                }else b.rail(x,top+1,z,IRON_BARS,abs(k)>abs(i));
            }
        }
        for(int side:BOTH){
            b.beam(cx-7,QUAY+5,cz+side*2,cx-6,SPRUCE_LOG);
            b.lamp(cx-7,QUAY+4,cz+side*2);
        }
        stairs(b,cx,cz,turns);
        lens(b,cx+1,cz,top);
    }
    /** Two treads abreast. Each quarter turn consists of three rises and
     * a 2 x 2 landing, clearing the next flight by a full twelve blocks. */
    private static void stairs(Port b,int cx,int cz,int turns){
        Direction[] heading={b.right,b.out,b.left,b.in};
        for(int j=0;j<turns*4;j++){
            int base=QUAY+j*3,side=j&3;
            for(int u=-1;u<=3;u++)for(int k=-3;k<=-2;k++){
                int dx=u,dz=k;
                for(int n=0;n<side;n++){int t=dx;dx=-dz;dz=t;}
                int x=cx+dx,z=cz+dz,h=base+min(3,u+2);
                if(u<=1){
                    b.stair(x,h,z,STONE_BRICK_STAIRS,heading[side]);
                    if(h>QUAY+1)b.bracket(x,h-1,z,STONE_BRICK_STAIRS,heading[side].getOpposite());
                }else b.set(x,h,z,POLISHED_ANDESITE);
            }
            if(j%2==0){
                int d=side==0?1:-1;
                b.lamp(cx+d*4,base+5,cz-d*2);
                b.beam(cx+d*4,base+6,cz-d*2,cx+d*5,SPRUCE_LOG);
            }
        }
    }
    private static void lens(Port b,int cx,int cz,int h){
        Block tile=b.style==2?DEEPSLATE_TILES:WAXED_WEATHERED_CUT_COPPER;
        for(int i=-4;i<=4;i++)for(int k=-4;k<=4;k++){
            int x=cx+i,z=cz+k,r=radius(i,k);
            if(!b.owns(x,z)||r>4)continue;
            if(r<=2){
                b.set(x,h+1,z,DEEPSLATE_BRICKS);
                if(r==2){
                    boolean post=i==0||k==0;
                    b.post(x,z,h+2,h+5,post?DARK_OAK_LOG:YELLOW_STAINED_GLASS);
                }else b.post(x,z,h+2,h+5,abs(i)+abs(k)==1?SHROOMLIGHT:OCHRE_FROGLIGHT);
            }
            int y=h+10-r;
            if(r<4)b.post(x,z,h+6,y-1,tile);
            b.set(x,y,z,r==4?POLISHED_DEEPSLATE:tile);
        }
        b.flag(cx,cz,h+11,h+15,1,b.dye);
    }
    private static void beacon(Port b,int cx,int cz){
        b.box(cx-3,QUAY+6,cz-3,cx+3,QUAY+6,cz+3,SPRUCE_PLANKS);
        for(int side:BOTH)for(int d:BOTH){
            int x=cx+side*2,z=cz+d*2;
            b.post(x,z,QUAY+1,QUAY+6,STRIPPED_SPRUCE_LOG);
            b.set(x,QUAY+1,z,CHISELED_STONE_BRICKS);
            b.set(x,QUAY+7,z,STRIPPED_DARK_OAK_LOG);
            b.set(x,QUAY+8,z,LANTERN);
        }
        for(int side:BOTH){
            b.beam(cx-3,QUAY+5,cz+side*2,cx+3,STRIPPED_DARK_OAK_LOG);
            b.girder(cx+side*2,QUAY+5,cz-3,cz+3,STRIPPED_DARK_OAK_LOG);
        }
        b.ladder(cx+3,cz-2,QUAY+1,QUAY+6,b.right);
        b.box(cx-1,QUAY+7,cz-1,cx+1,QUAY+7,cz+1,STONE_BRICKS);
        b.post(cx,cz,QUAY+8,QUAY+10,SHROOMLIGHT);
        for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++)if(i!=0||j!=0){
            b.post(cx+i,cz+j,QUAY+8,QUAY+10,i*j!=0?POLISHED_BLACKSTONE:ORANGE_STAINED_GLASS);
        }
        b.box(cx-2,QUAY+11,cz-2,cx+2,QUAY+11,cz+2,DEEPSLATE_TILE_SLAB);
        b.box(cx-1,QUAY+11,cz-1,cx+1,QUAY+12,cz+1,DEEPSLATE_TILES);
        b.flag(cx,cz,QUAY+13,QUAY+17,-1,b.dye);
    }
}
