package cn.crownatlas;

import net.minecraft.world.level.block.Block;

import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.Relief.SEA;
import static cn.crownatlas.RiverSpan.Form.*;
import static cn.crownatlas.Routes.WIDTH;

/** River bridges seen from a vessel, not just the top of a road. Each
 * column is built by its own chunk. The central aperture is a contract
 * shared with the sailing survey. No piece is placed below its soffit. */
final class RiverMasonry {
    private RiverMasonry(){}
    private record Palette(Block body,Block edge,Block foot,Block timber,Block cut,
                           Block strut,Block railing,Block curb){}
    private static final Palette NORTH=new Palette(STONE_BRICKS,SMOOTH_STONE,DEEPSLATE_BRICKS,
        SPRUCE_WOOD,STRIPPED_SPRUCE_WOOD,DARK_OAK_WOOD,SPRUCE_FENCE,STONE_BRICK_WALL);
    private static final Palette SOUTH=new Palette(SANDSTONE,SMOOTH_SANDSTONE,MUD_BRICKS,
        OAK_WOOD,STRIPPED_OAK_WOOD,STRIPPED_DARK_OAK_WOOD,OAK_FENCE,SANDSTONE_WALL);
    private static final Palette EAST=new Palette(DEEPSLATE_BRICKS,POLISHED_ANDESITE,POLISHED_BLACKSTONE_BRICKS,
        DARK_OAK_WOOD,STRIPPED_BIRCH_WOOD,SPRUCE_WOOD,DARK_OAK_FENCE,DEEPSLATE_BRICK_WALL);

    static void build(Painter p,Atlas.Cell road,int x,int z,RiverSpan arch){
        var form=arch.form;
        Palette palette=arch.river.axis==0?EAST:arch.river.axis<0?NORTH:SOUTH;
        int d=arch.cross(x,z),half=arch.half(),base=arch.shaft(),top=road.y()-1,floor=road.bed()+1;
        double side=WIDTH[road.route()]-road.dist();
        boolean face=side<1.1,masonry=form==VAULT;
        int station=(int)round(road.along()-arch.station);
        boolean central=d<half,abutment=d>=half&&d<half+base;
        if(top>=floor){
            p.set(x,top,z,masonry?palette.body:palette.timber);
            if(top>floor)p.set(x,top-1,z,masonry?palette.edge:palette.strut);
            if(central){
                int underside=arch.soffit(road,d);
                if(masonry){
                    archRing(p,x,z,underside,top,palette,face,d==0);
                }else if(underside<top-1){
                    // Deep diagonal braces over open water. A second truss
                    // runs down the opposite face, with daylight in between.
                    int rib=form==NEEDLE?1:2;
                    if(face||form==NEEDLE){
                        p.solid(x,underside,min(underside+rib-1,top-2),z,palette.cut);
                        if(d==half-1||d==half-2||d==half-6)
                            p.solid(x,underside+rib,top-1,z,palette.strut);
                    }
                    if(d>=half-2)p.solid(x,max(underside,top-4),top-1,z,palette.timber);
                }
            }else if(abutment){
                int u=d-half;
                boolean corner=u==0||u==base-1;
                if(form==TRESTLE&&top-floor>8){
                    int sill=max(SEA+2,floor+2);
                    p.solid(x,floor,min(top,sill),z,palette.foot);
                    if(corner||!face)p.solid(x,sill+1,top-2,z,palette.timber);
                    p.solid(x,max(floor,top-3),top-2,z,palette.cut);
                    for(int y=sill+2;y<top-4;y+=6)p.set(x,y,z,palette.strut);
                }else{
                    pier(p,x,z,floor,top,palette,face&&corner,true);
                }
            }else{
                // Keep the number and spacing of bank bays independent of
                // the central crossing. The shorter intervals are uphill.
                int step=switch(form){
                    case VAULT -> station<0?21:17;
                    case BRACE -> station<0?15:12;
                    case TRESTLE -> station<0?9:11;
                    case NEEDLE -> station<0?14:17;
                };
                int offset=d-half-base+1;
                int phase=floorMod(offset,step),gap=min(phase,step-phase);
                if(masonry){
                    if(gap<=1)pier(p,x,z,floor,top,palette,face&&gap==1,false);
                    else{
                        double frac=(step*.5-gap)/(step*.5-1);
                        int low=top-1-(int)round((step*.56)*(1-sqrt(max(0,1-frac*frac))));
                        archRing(p,x,z,max(floor,low),top,palette,face,gap==step/2);
                    }
                }else{
                    boolean thin=form==NEEDLE||form==TRESTLE;
                    int width=thin?0:1;
                    if(gap<=width){
                        if(form==TRESTLE||form==BRACE&&top-floor<13){
                            p.solid(x,floor,top-1,z,palette.timber);
                            if(floor<=SEA)p.solid(x,floor,min(top,SEA+1),z,palette.foot);
                        }else pier(p,x,z,floor,top,palette,face&&gap==width,false);
                    }else if(face||thin){
                        int drop=step/2-gap;
                        int y=top-1-drop;
                        if(y>=floor&&drop>0){
                            p.set(x,y,z,palette.cut);
                            if(y+1<top)p.set(x,y+1,z,palette.strut);
                        }
                        if(form==TRESTLE&&top-5-gap>=max(SEA+2,floor)){
                            p.set(x,top-5-gap,z,palette.timber);
                            if(top-4-gap>=floor)p.set(x,top-4-gap,z,palette.strut);
                        }
                    }
                }
            }
        }
        if(side>=.97||road.dist()<1.85||road.spur())return;
        boolean post=d==half||d==half+base-1||(!central&&!abutment&&floorMod(station,17)==0);
        if(post){
            p.set(x,top+2,z,masonry?palette.edge:palette.timber);
            if(d==half||d>half+base)p.set(x,top+3,z,LANTERN);
        }else BridgeRail.put(p,x,top+2,z,road.route(),masonry?palette.curb:palette.railing);
    }
    private static void archRing(Painter p,int x,int z,int bottom,int cap,Palette palette,boolean face,boolean key){
        if(bottom>=cap)return;
        p.solid(x,bottom,cap-1,z,palette.body);
        if(!face)return;
        p.solid(x,bottom,min(bottom+1,cap-1),z,key?CHISELED_STONE_BRICKS:palette.edge);
        if(cap-bottom>=5)p.set(x,cap-1,z,palette.edge);
    }
    private static void pier(Painter p,int x,int z,int floor,int top,Palette palette,boolean edge,boolean main){
        p.solid(x,floor,top-1,z,edge?palette.edge:palette.body);
        int sill=floor>SEA?floor+1:SEA+2;
        p.solid(x,floor,min(top-1,sill),z,palette.foot);
        if(sill+1<top)p.set(x,sill+1,z,palette.edge);
        if(top-2>=floor)p.set(x,top-2,z,palette.edge);
        if(main&&top-7>max(floor,sill))p.set(x,top-7,z,palette.edge);
    }
}
