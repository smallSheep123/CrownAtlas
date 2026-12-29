package cn.crownatlas;

import static java.lang.Math.*;
import static cn.crownatlas.Relief.*;
import static cn.crownatlas.Routes.*;

/** Wear follows the surveyed arc and its cross section. The world-space
 * field breaks the symmetry between banks and carries one repair across
 * several stones, including across a chunk boundary. */
enum RoadWear {
    ANDESITE,TUFF,COBBLED_DEEPSLATE,COBBLESTONE,STONE_BRICKS,STONE,MOSSY_STONE_BRICKS,
    PACKED_MUD,GRAVEL,COARSE_DIRT,DIRT,PODZOL,MOSS_BLOCK,ROOTED_DIRT,GRASS_BLOCK,
    TERRACOTTA,RED_SANDSTONE,SMOOTH_SANDSTONE,SANDSTONE,CUT_SANDSTONE,
    MUD_BRICKS,POLISHED_GRANITE,MOSSY_COBBLESTONE,COBBLESTONE_SLAB,ANDESITE_SLAB,RED_SANDSTONE_SLAB,GRANITE_SLAB,STONE_SLAB;


    private static boolean inland(Atlas.Cell c,int x,int z){
        if(c.reserved()||c.spur()||c.span()||c.quay()||c.water()||c.bed()<=SEA+6||
           c.route()<0||c.route()==BOARD||c.district()==5||c.district()==8||c.district()==10)return false;
        // The old bridge approaches sit on raised earth, outside the water test.
        if(x>=169&&x<=320&&abs(z)<=7)return false;
        var tile=Atlas.tile(x,z);
        for(int i=0;i<tile.towns.size();i++){
            var t=tile.towns.get(i);
            if(max(abs(x-t.x()),abs(z-t.z()))<=t.edge()+18)return false;
        }
        for(int i=0;i<tile.places.size();i++){
            var s=tile.places.get(i);
            if(max(abs(x-s.x()),abs(z-s.z()))<=25||max(abs(x-s.footX()),abs(z-s.footZ()))<=3)return false;
        }
        return true;
    }

    // Keep both ruts in sight on diagonals. A few metres of old repairs
    // can bury a rut, and a long bend can push it toward the verge.
    static RoadWear surface(Atlas.Cell c,int x,int z){
        if(!c.road()||!inland(c,x,z))return null;
        int land=c.district();
        boolean red=land==7,alpine=land==3||land==6,wood=land==1||land==2||land==9;
        double d=c.dist(),s=c.along();
        double swing=noise(3083,x,z,17);
        double patch=noise(3089,s+.21*x,.36*z+1.5*d,6);
        double grit=noise(3091,x,z,3.3);
        double worn=patch+.29*grit;
        switch(c.route()){
            case KING -> {
                // Flagstone bed with dressed outer courses. Smooth wheel
                // paths lead into runs of gravel where the flags failed.
                if(d>2.79+.26*swing+.18*grit){
                    if(worn<-.34)return red?TERRACOTTA:GRAVEL;
                    if(red)return worn>.38?POLISHED_GRANITE:RED_SANDSTONE;
                    return wood&&grit<-.16?MOSSY_STONE_BRICKS:alpine?TUFF:COBBLESTONE;
                }
                if(abs(d-1.45-.23*swing-.09*grit)<.51+.13*patch){
                    if(worn<-.51)return red?PACKED_MUD:GRAVEL;
                    if(red)return worn>.04?PACKED_MUD:GRAVEL;
                    return alpine?STONE:ANDESITE;
                }
                // Cut, smooth and ordinary sandstone share a single top
                // face. Lay bonded clay brick down the middle and keep
                // the pale stones as interruptions and dressed repairs.
                if(red){
                    if(worn<-.50)return STONE_BRICKS;
                    if(d<.94)return worn>.58?POLISHED_GRANITE:MUD_BRICKS;
                    return worn>.24?POLISHED_GRANITE:worn<-.13?SANDSTONE:MUD_BRICKS;
                }
                if(worn>.61)return GRAVEL;
                if(alpine)return grit<-.45?COBBLED_DEEPSLATE:STONE_BRICKS;
                return worn<-.39?COBBLESTONE:STONE_BRICKS;
            }
            case CART -> {
                // Compacted clay wheel tracks, with a soft ridge between.
                if(abs(d-1.22-.20*swing-.10*grit)<.54+.12*patch){
                    if(worn>.55)return red?RED_SANDSTONE:GRAVEL;
                    return red?TERRACOTTA:PACKED_MUD;
                }
                if(red)return worn<-.31?TERRACOTTA:COARSE_DIRT;
                if(alpine)return worn<-.22?TUFF:COARSE_DIRT;
                if(d<.72&&worn<.08)return wood?MOSS_BLOCK:GRASS_BLOCK;
                if(wood&&worn<-.19)return PODZOL;
                return grit>.14?ROOTED_DIRT:COARSE_DIRT;
            }
            case PASS -> {
                // A single pale run through cross-cut rock and darker scree.
                double rib=noise(3109,x+.41*z-.56*(c.y()+c.grade()),z-.8*x,5)+.28*grit;
                if(rib>.52)return red?RED_SANDSTONE:STONE;
                if(d<.68+.23*swing+.19*grit)return red?PACKED_MUD:worn>.28?ANDESITE:GRAVEL;
                if(red)return rib<-.24?TERRACOTTA:RED_SANDSTONE;
                if(alpine&&rib<-.47)return COBBLED_DEEPSLATE;
                return worn<-.22?COBBLESTONE:TUFF;
            }
            default -> {
                // One foot-worn thread. Its leaf litter fades into woodland.
                if(d<.47+.22*swing+.14*grit){
                    if(red)return PACKED_MUD;
                    if(wood&&worn<.32)return PACKED_MUD;
                    return alpine||worn>.56?GRAVEL:worn<-.32?DIRT:COARSE_DIRT;
                }
                if(red)return worn<-.22?TERRACOTTA:ROOTED_DIRT;
                if(alpine)return grit<-.33?TUFF:ROOTED_DIRT;
                if(wood)return worn>.05?ROOTED_DIRT:MOSS_BLOCK;
                return worn>.23?ROOTED_DIRT:GRASS_BLOCK;
            }
        }
    }

    // Preserve the existing three collision classes. The old stone kerb
    // stays solid, the loose soil can still be cut by SlopingStreet.bank,
    // and an existing rock fragment keeps its half-height footprint.
    static RoadWear edge(Atlas.Cell c,int x,int z){
        double d=c.dist()-WIDTH[c.route()];
        int r=hash(218,x,z)%100;
        RoadWear old;
        if(c.route()==KING&&d<1.1)old=r<20?MOSSY_COBBLESTONE:COBBLESTONE;
        else if(d<1.25&&r<51)old=r<23?COARSE_DIRT:GRAVEL;
        else if(c.route()==PASS&&d<2&&r<66)old=r<27?COBBLESTONE_SLAB:ANDESITE_SLAB;
        else return null;
        if(!inland(c,x,z))return old;
        int land=c.district();
        boolean red=land==7,wood=land==1||land==2||land==9;
        double patch=noise(3119,c.along()-.23*z,x+.35*z,7)+.37*noise(3121,x,z,3);
        if(old==COBBLESTONE||old==MOSSY_COBBLESTONE){
            if(red)return patch<.18?PACKED_MUD:STONE_BRICKS;
            if(patch<-.22)return land==3||land==6?COBBLESTONE:PACKED_MUD;
            if(patch<.26)return wood?MOSSY_COBBLESTONE:COBBLESTONE;
            return wood?MOSSY_STONE_BRICKS:STONE_BRICKS;
        }
        if(old==COBBLESTONE_SLAB||old==ANDESITE_SLAB){
            if(red)return patch<-.14?RED_SANDSTONE_SLAB:GRANITE_SLAB;
            return patch<-.16?COBBLESTONE_SLAB:patch>.5?ANDESITE_SLAB:STONE_SLAB;
        }
        if(red)return patch<-.06?TERRACOTTA:COARSE_DIRT;
        if(c.route()==PASS||land==3||land==6)return patch<-.19?TUFF:GRAVEL;
        if(c.route()==KING)return patch<.11?GRAVEL:COARSE_DIRT;
        if(c.route()==HUNT)return wood?(patch<0?MOSS_BLOCK:PODZOL):patch<.34?GRASS_BLOCK:ROOTED_DIRT;
        return patch<-.22?(wood?PODZOL:GRASS_BLOCK):patch>.36?ROOTED_DIRT:COARSE_DIRT;
    }
    boolean raisedStone(){
        return switch(this){
            case COBBLESTONE_SLAB,ANDESITE_SLAB,RED_SANDSTONE_SLAB,GRANITE_SLAB,STONE_SLAB->true;
            default->false;
        };
    }
}
