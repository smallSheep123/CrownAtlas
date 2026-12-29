package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.Routes.*;

final class Waymarks {
    static void paint(Painter p) {
        for(Marker m:Atlas.tile(p.x0,p.z0).markers){
            int x=m.x(),z=m.z();
            if(!p.intersects(x-5,z-5,x+5,z+5))continue;
            var cell=p.cell(x,z);
            if(cell.reserved() || cell.water() || cell.road() || cell.spur())continue;
            int y=cell.y(), v=m.variant(),dx=DZ[m.dir()],dz=-DX[m.dir()];
            var board=Atlas.graph.notes.at(m);
            if(board!=null){RoadBoard.paint(p,board,y);continue;}
            switch(m.type()) {
                case KING -> {
                    p.box(x,y-1,z,x,y+2,z,STONE_BRICKS);
                    p.set(x,y+2,z,CHISELED_STONE_BRICKS);
                    p.set(x,y+3,z,RED_TERRACOTTA);
                    p.set(x,y+4,z,LANTERN);
                    if(v%3==0)shelter(p,m,y);
                    else for(int i=1;i<=3;i++)kerb(p,x+dx*i,z+dz*i,COBBLESTONE_WALL);
                }
                case PASS -> {
                    for(int i=-1;i<=1;i++)kerb(p,x+dx*i,z+dz*i,ANDESITE);
                    p.set(x,y+2,z,COBBLESTONE);
                    p.box(x,y+3,z,x,y+5,z,SPRUCE_FENCE);
                    p.set(x+dx,y+5,z+dz,RED_WOOL);
                    p.set(x+2*dx,y+5,z+2*dz,WHITE_WOOL);
                }
                case CART -> {
                    if(v%2==0) {
                        for(int i=-4;i<=4;i++)kerb(p,x+dx*i,z+dz*i,i%3==0?MOSSY_COBBLESTONE:COBBLESTONE_WALL);
                    } else {
                        p.set(x,y+1,z,HAY_BLOCK);p.set(x,y+2,z,HAY_BLOCK);
                        kerb(p,x+dx,z+dz,HAY_BLOCK);kerb(p,x-dx,z-dz,HAY_BLOCK);
                    }
                }
                case BOARD -> {
                    p.box(x,y-2,z,x,y+3,z,STRIPPED_DARK_OAK_LOG);
                    p.set(x,y+4,z,LANTERN);
                }
                case HUNT -> {
                    p.set(x,y+1,z,MOSSY_COBBLESTONE);
                    p.set(x,y+2,z,MOSSY_COBBLESTONE_SLAB);
                }
            }
        }
    }
    private static void kerb(Painter p,int x,int z,Block b){
        var c=p.cell(x,z);
        if(!c.reserved()&&!c.road()&&!c.spur()&&!c.water())p.set(x,c.y()+1,z,b);
    }
    private static void shelter(Painter p,Marker m,int y) {
        int a=DX[m.dir()],b=DZ[m.dir()];
        for(int i=-3;i<=3;i++)for(int j=1;j<=5;j++){
            var c=p.cell(m.x()+b*i-a*j,m.z()-a*i-b*j);
            if(c.reserved()||c.road()||c.spur()||Math.abs(y-c.y())>3)return;
        }
        for(int i=-3;i<=3;i++)for(int j=1;j<=5;j++){
            int x=m.x()+b*i-a*j,z=m.z()-a*i-b*j,h=y+5-Math.abs(j-3)/2;
            p.box(x,y-3,z,x,y,z,COBBLESTONE);
            p.box(x,y+1,z,x,h-1,z,AIR);
            if(Math.abs(i)==2&&(j==2||j==4))p.box(x,y+1,z,x,h-1,z,SPRUCE_LOG);
            if(j==4 && Math.abs(i)<2)p.set(x,y+1,z,SPRUCE_SLAB);
            p.set(x,h,z,DARK_OAK_PLANKS);
            if(j==3)p.set(x,h+1,z,DARK_OAK_SLAB);
        }
    }
}
