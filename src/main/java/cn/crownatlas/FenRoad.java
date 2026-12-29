package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import static cn.crownatlas.Relief.*;
import static cn.crownatlas.Routes.BOARD;
import static java.lang.Math.*;

/** The wet track has two sections: hurdles pressed into soft ground and
 * planks on the existing trestles. Only the wearing course is replaced.
 * Selection uses the same distance along the road as the real supports. */
enum FenRoad {
    PACKED_MUD,COARSE_DIRT,ROOTED_DIRT,PODZOL,MOSS_BLOCK,GRAVEL,
    SPRUCE_PLANKS,OAK_PLANKS,DARK_OAK_PLANKS,
    STRIPPED_SPRUCE_LOG,STRIPPED_DARK_OAK_LOG,SPRUCE_LOG;

    static FenRoad choose(Atlas.Cell c,int x,int z){
        if(c.route()!=BOARD||!c.road()||c.spur()||c.reserved()||c.y()<=SEA)return null;
        if(!c.span()&&(c.water()||c.quay()))return null;
        // Leave tall viaducts, the boat passage, the old masonry bridge
        // and all junction aprons to their respective builders.
        if(c.y()-c.bed()>=13||Outflow.distance(x,z)<=Outflow.FAIRWAY+2||
                x>=169&&x<=320&&abs(z)<=7)return null;
        var tile=Atlas.tile(x,z);
        for(int i=0;i<tile.towns.size();i++){
            var t=tile.towns.get(i);
            if(max(abs(x-t.x()),abs(z-t.z()))<=t.edge()+18)return null;
        }
        for(int i=0;i<tile.places.size();i++){
            var s=tile.places.get(i);
            if(max(abs(x-s.x()),abs(z-s.z()))<=25||max(abs(x-s.footX()),abs(z-s.footZ()))<=3)return null;
        }

        int station=(int)c.along();
        double d=c.dist(),wear=noise(6823,x,z,7.5);
        if(c.span()){
            // Surface.bridge puts paired piles under stations 0 and 1.
            // Show end grain only over a pile, and a cross timber between.
            int bay=station/9,k=station%9,lot=hash(6833,bay,17);
            boolean piled=c.y()-c.bed()>1;
            if(k==0&&piled)return d>.79?SPRUCE_LOG:STRIPPED_SPRUCE_LOG;
            // A failed stretch was patched in short runs, sometimes only
            // on the foot-worn middle. The side timbers outlast the boards.
            int first=2+(lot&3);
            boolean patch=k>=first&&k<first+2+((lot>>>2)&1)&&(lot&24)!=0;
            if(d>.97+.23*wear){
                if(patch&&wear>.52)return OAK_PLANKS;
                return wear<-.10?STRIPPED_DARK_OAK_LOG:DARK_OAK_PLANKS;
            }
            if(patch&&wear>-.42)return OAK_PLANKS;
            return d>.72&&(wear>.52||k==1&&piled)?DARK_OAK_PLANKS:SPRUCE_PLANKS;
        }

        // On land the timber thins out: a short run of corduroy at a
        // soft spot, then a clay tread closing into roots at the margin.
        int lot=hash(6841,station/17,11),k=station%17-2-(lot&7);
        boolean damp=c.y()<=74||c.district()==5;
        double roots=noise(6857,x,z,3.6);
        if(k>=0&&k<(damp?3:1)+((lot>>>3)&1)&&(damp||(lot&16)==0)){
            if(d>1.08+.17*roots)return DARK_OAK_PLANKS;
            return k==1&&(lot&32)!=0?OAK_PLANKS:SPRUCE_PLANKS;
        }
        if(d<.72+.23*wear+.11*roots)return wear+.3*roots<-.56?GRAVEL:PACKED_MUD;
        if(d>1.12+.14*wear&&damp&&roots>-.18)return MOSS_BLOCK;
        if(roots+.48*wear<-.38)return PODZOL;
        return wear+.28*roots>.14?ROOTED_DIRT:COARSE_DIRT;
    }

    Block block(){
        return switch(this){
            case PACKED_MUD -> Blocks.PACKED_MUD;
            case COARSE_DIRT -> Blocks.COARSE_DIRT;
            case ROOTED_DIRT -> Blocks.ROOTED_DIRT;
            case PODZOL -> Blocks.PODZOL;
            case MOSS_BLOCK -> Blocks.MOSS_BLOCK;
            case GRAVEL -> Blocks.GRAVEL;
            case SPRUCE_PLANKS -> Blocks.SPRUCE_PLANKS;
            case OAK_PLANKS -> Blocks.OAK_PLANKS;
            case DARK_OAK_PLANKS -> Blocks.DARK_OAK_PLANKS;
            case STRIPPED_SPRUCE_LOG -> Blocks.STRIPPED_SPRUCE_LOG;
            case STRIPPED_DARK_OAK_LOG -> Blocks.STRIPPED_DARK_OAK_LOG;
            case SPRUCE_LOG -> Blocks.SPRUCE_LOG;
        };
    }
    private Block half(){
        return switch(this){
            case DARK_OAK_PLANKS,STRIPPED_DARK_OAK_LOG,SPRUCE_LOG -> Blocks.DARK_OAK_SLAB;
            case SPRUCE_PLANKS,STRIPPED_SPRUCE_LOG -> Blocks.SPRUCE_SLAB;
            case OAK_PLANKS -> Blocks.OAK_SLAB;
            case GRAVEL -> Blocks.ANDESITE_SLAB;
            default -> Blocks.MUD_BRICK_SLAB;
        };
    }

    void lay(Painter p,int x,int z,Atlas.Cell c){
        if(!c.span()){
            SlopingStreet.lay(p,x,z,c,block(),half());
            return;
        }
        if(this==STRIPPED_DARK_OAK_LOG||this==STRIPPED_SPRUCE_LOG){
            // Cross-beams run across the actual survey. The darker
            // stringers follow it. No second height query at chunk seams.
            var lines=Atlas.tile(x,z).roads;
            boolean east=false;
            double best=Double.MAX_VALUE;
            for(int i=0;i<lines.size();i++){
                var l=lines.get(i);
                if(l.type()!=BOARD)continue;
                double d=l.distanceSq(x,z,l.factor(x,z));
                if(d<best){best=d;east=abs(l.dx())>=abs(l.dz());}
            }
            boolean along=this==STRIPPED_DARK_OAK_LOG;
            var axis=east==along?Direction.Axis.X:Direction.Axis.Z;
            p.set(x,c.y(),z,block().defaultBlockState().setValue(BlockStateProperties.AXIS,axis));
        }else p.set(x,c.y(),z,block());
        if(c.step())p.set(x,c.y()+1,z,half());
    }
}
