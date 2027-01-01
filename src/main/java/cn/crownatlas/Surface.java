package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static net.minecraft.world.level.block.Blocks.*;
import static cn.crownatlas.Relief.*;
import static cn.crownatlas.Routes.*;

final class Surface {
    // A natural shoulder can be grass at Greenfield or red rock at
    // Sandford. The driver's gaze and the visible marker share one test.
    static Block coachGround(CoachStand post){
        return post.unpaved()?skin(Atlas.at(post.x(),post.z()),post.x(),post.z()):COBBLESTONE;
    }
    static Block skin(Atlas.Cell c,int x,int z) {
        return skin(c,x,z,c.reserved());
    }
    // Natural bed colour may cross the edge of a reserved clearing. This
    // flag is for surface selection only. The atlas cell is never changed.
    static Block skin(Atlas.Cell c,int x,int z,boolean reserved){
        int h=c.bed(), r=hash(90,x,z)%32;
        if(h<=SEA-3&&h>=SEA-8&&!reserved&&!c.span()&&!c.quay()&&!c.spur()&&c.route()<0){
            var bar=Shoal.near(x,z,30);
            if(bar!=null&&bar.crest(x,z)){
                if(bar==Shoal.FROST)return h>=SEA-4?(r<26?CALCITE:DIORITE):r<23?ANDESITE:GRAVEL;
                if(bar==Shoal.SALT)return h>=SEA-4&&r<7?CALCITE:r<28?SAND:SANDSTONE;
                return h>=SEA-4?(r<25?SAND:RED_SANDSTONE):r<7?TERRACOTTA:r<18?GRAVEL:SANDSTONE;
            }
        }
        if(h<=SEA && !reserved)return c.district()==5?MUD:r<6?CLAY:r<13?GRAVEL:SAND;
        if(c.spur()&&!c.span())return r<13?PACKED_MUD:COARSE_DIRT;
        // A survey square is a construction boundary, not a change of soil.
        if(c.district()==7&&(!reserved||wildShelf(x,z)))return badlands(x,h,z,r);
        if(c.district()==7 && reserved && noise(541,x,z,9)+noise(537,x,z,26)>.22)
            return r<11?TERRACOTTA:RED_SANDSTONE;
        if(c.district()==3 && c.dist()>5){
            double face=noise(686,x,z,22)+.44*noise(281,x,z,7);
            if(face>.38 && h<328)return r<7?ANDESITE:r<12?TUFF:STONE;
            return r<2?CALCITE:SNOW_BLOCK;
        }
        if(c.district()==6||h>146 && noise(746,x,z,22)>.38)return r<10?TUFF:r<14?ANDESITE:STONE;
        if(!reserved){
            if(c.district()==10)return SAND;
            if(c.district()==5 && h<66)return r<14?MUD:GRASS_BLOCK;
            if(c.district()==2 && noise(82,x,z,11)>.11)return r<7?COARSE_DIRT:PODZOL;
            if(h<66 && c.dist()>6)return r<15?SAND:r<18?GRAVEL:GRASS_BLOCK;
        }
        return GRASS_BLOCK;
    }
    private static boolean wildShelf(int x,int z){
        var sites=Atlas.tile(x,z).banks;
        for(int i=0;i<sites.size();i++){
            var site=sites.get(i);
            int dx=x-site.x(),dz=z-site.z();
            if(dx*dx+dz*dz<106*106)return true;
        }
        return false;
    }
    // Bedding has a shallow dip independent of the grade of the road.
    private static Block badlands(int x,int y,int z,int r){
        double vein=noise(988,.77*x+.47*z+.6*y,.49*z-.39*x,14)
            +.34*noise(999,x-z*.31,z*.48-2.1*y,9);
        if(vein>.53)return r<2?RED_SANDSTONE:TERRACOTTA;
        if(vein<-.34)return r<3?RED_SANDSTONE:ORANGE_TERRACOTTA;
        return r==0?TERRACOTTA:RED_SANDSTONE;
    }
    private static double ground(Atlas.Cell c){
        return c.span()?c.bed():c.y()+c.grade();
    }
    // Use the unrounded grade. Thin snow rests only on ledges and in gullies,
    // rather than outlining every horizontal block edge on a steep face.
    private static Block outcrop(Painter p,Atlas.Cell c,int x,int z,Block top){
        if(c.reserved()||c.spur()||c.dist()<5.1||c.water()||c.span()||c.quay())return top;
        boolean frost=c.district()==3&&(top==SNOW_BLOCK||top==CALCITE);
        if(!frost&&top!=PODZOL&&top!=GRASS_BLOCK)return top;
        double across=ground(p.cell(x+1,z))-ground(p.cell(x-1,z));
        double along=ground(p.cell(x,z+1))-ground(p.cell(x,z-1));
        double grade=.25*(across*across+along*along);
        if(grade<(frost?.09:.18))return top;
        double seam=noise(741,x+.3*c.bed(),z,16)+.27*noise(812,x,z,6);
        double limit=frost?.54+.26*seam:.85+.43*seam;
        if(grade<=limit*limit)return top;
        double band=noise(971,x-.27*z,z*.63+.51*c.bed(),11);
        return band>.34?ANDESITE:band<-.37?TUFF:STONE;
    }
    static Block paving(Atlas.Cell c,int x,int z){
        var fen=c.route()==BOARD?FenRoad.choose(c,x,z):null;
        if(fen!=null)return fen.block();
        RoadWear worn=RoadWear.surface(c,x,z);
        return worn==null?original(c,x,z):RoadPaving.block(worn);
    }
    private static Block original(Atlas.Cell c,int x,int z){
        int r=hash(613,x,z)%64;
        if(c.span())return c.quay()||c.route()!=KING?(Math.floorMod((int)c.along(),6)==0?STRIPPED_SPRUCE_WOOD:SPRUCE_PLANKS):STONE_BRICKS;
        return switch(c.route()){
            case KING -> c.dist()>2.72?(r<8?MOSSY_STONE_BRICKS:ANDESITE):r<6?COBBLESTONE:r<28?ANDESITE:r<38?TUFF:GRAVEL;
            case CART -> Math.abs(c.dist()-1.35)<.48?(r<9?COARSE_DIRT:PACKED_MUD):
                    c.dist()<.62?(r<19?GRASS_BLOCK:COARSE_DIRT):r<14?GRAVEL:r<40?COARSE_DIRT:ROOTED_DIRT;
            case PASS -> r<20?TUFF:r<43?STONE:r<54?ANDESITE:COBBLESTONE;
            case BOARD -> r<20?PACKED_MUD:r<48?COARSE_DIRT:GRAVEL;
            default -> r<18?MOSS_BLOCK:r<26?GRASS_BLOCK:r<52?COARSE_DIRT:ROOTED_DIRT;
        };
    }
    static Block step(Atlas.Cell c){
        if(c.span() && (c.quay()||c.route()!=KING))return SPRUCE_SLAB;
        return switch(c.route()){
            case KING -> ANDESITE_SLAB;
            case PASS -> STONE_SLAB;
            case BOARD -> SPRUCE_SLAB;
            default -> MUD_BRICK_SLAB;
        };
    }
    static void fill(Painter p) {
        for(int i=0;i<256;i++){
            var c=p.cells[i];
            int x=p.x0+(i&15),z=p.z0+(i>>4),y=c.y(),bed=c.bed();
            p.solid(x,-64,-64,z,BEDROCK);
            p.solid(x,-63,0,z,DEEPSLATE);
            p.solid(x,1,bed-4,z,STONE);
            Block cover=outcrop(p,c,x,z,skin(c,x,z));
            boolean shelf=!c.water()&&!c.span()&&!c.road()&&!c.spur()&&bed>SEA+5&&wildShelf(x,z);
            boolean cut=RockMantle.cut(p,c,x,z);
            if(!cut&&(shelf||!RockMantle.paint(p,c,x,z,cover))){
                Block under=cover==RED_SANDSTONE||cover==ORANGE_TERRACOTTA||cover==TERRACOTTA?RED_SANDSTONE:cover==STONE||cover==ANDESITE||cover==TUFF||
                    cover==SNOW_BLOCK||cover==CALCITE?STONE:cover==SAND?SANDSTONE:DIRT;
                if(under==RED_SANDSTONE&&!c.reserved()){
                    for(int j=1;j<=3;j++)p.solid(x,bed-j,bed-j,z,badlands(x,bed-j,z,12));
                }else p.solid(x,bed-3,bed-1,z,under);
                // Vertical cuts expose a small slice of each rock stratum.
                // Only paint the exposed depth and leave buried rock alone.
                if(shelf){
                    int toe=Math.min(Math.min(p.cell(x+1,z).bed(),p.cell(x-1,z).bed()),
                                     Math.min(p.cell(x,z+1).bed(),p.cell(x,z-1).bed()));
                    for(int j=2;j<=12&&bed-j>toe;j++){
                        int k=bed-j;
                        double vein=noise(1848,x+.20*z-.79*k,z+.47*k,8)+.49*noise(237,x-k,z,4);
                        Block rock=c.district()==7?badlands(x,k,z,vein<-.26?1:12):
                                vein>.39?ANDESITE:vein<-.25?TUFF:STONE;
                        p.solid(x,k,k,z,rock);
                    }
                }
                p.solid(x,bed,bed,z,cover);
            }
            if(c.water())p.solid(x,bed+1,SEA,z,WATER);
            if(c.road()){
                var fen=c.route()==BOARD?FenRoad.choose(c,x,z):null;
                if(fen!=null)fen.lay(p,x,z,c);
                else if(!c.span()&&!c.quay()&&!c.water()){
                    RoadWear worn=RoadWear.surface(c,x,z);
                    Block body=worn==null?original(c,x,z):RoadPaving.block(worn);
                    SlopingStreet.lay(p,x,z,c,body,worn==null?step(c):RoadPaving.half(worn));
                }else{
                    p.solid(x,y,y,z,paving(c,x,z));
                    if(c.step())p.solid(x,y+1,y+1,z,step(c));
                }
                if(c.span() && !(x>=196 && x<=280 && Math.abs(z)<=3))bridge(p,c,x,y,z);
            } else if(c.spur()&&c.span()){
                footbridge(p,c,x,y,z);
            } else if(c.spur()&&!c.water()&&c.grade()>=.5){
                p.solid(x,y+1,y+1,z,MUD_BRICK_SLAB);
            } else if(!c.reserved()&&!c.spur()&&!c.water()&&c.route()!=-1){
                RoadWear rim=RoadWear.edge(c,x,z);
                if(rim!=null){
                    if(rim.raisedStone())p.set(x,y+1,z,RoadPaving.block(rim));
                    else if(!cut)p.solid(x,y,y,z,RoadPaving.block(rim));
                }
            }
        }
    }
    /** Narrow walk from a high road to a monument across an eroded bank.
     * Place paired piles on the two sides of the footway and keep the
     * centre clear. All decisions use world coordinates, even on diagonals. */
    private static void footbridge(Painter p,Atlas.Cell c,int x,int y,int z){
        p.set(x,y,z,SPRUCE_PLANKS);
        if(c.grade()>=.5)p.set(x,y+1,z,SPRUCE_SLAB);
        if(y-c.bed()<2)return;
        double nearest=Double.MAX_VALUE,across=0,along=0;
        for(var s:Atlas.tile(x,z).places){
            int u=s.x()-s.footX(),v=s.z()-s.footZ(),a=x-s.footX(),b=z-s.footZ();
            double len=Math.max(1,Math.hypot(u,v));
            double offset=(a*u+b*v)/len,side=Math.abs((a*v-b*u)/len);
            double dist=side+Math.max(0,Math.max(-offset,offset-len));
            if(dist<nearest){nearest=dist;across=side;along=offset;}
        }
        int bay=Math.floorMod((int)Math.round(along),6);
        p.set(x,y-1,z,bay==0?DARK_OAK_LOG:STRIPPED_SPRUCE_WOOD);
        if(y-c.bed()<3||Outflow.distance(x,z)<=Outflow.FAIRWAY+2)return;
        if(y-c.bed()>=13){
            Viaduct.build(p,c,x,z,along,across,true);
            return;
        }
        if(bay==0&&across>=.95)p.solid(x,c.bed()+1,y-2,z,SPRUCE_LOG);
        if(bay==1||bay==5)p.set(x,y-2,z,DARK_OAK_PLANKS);
    }
    private static void bridge(Painter p,Atlas.Cell c,int x,int y,int z) {
        RiverSpan arch=RiverSpan.on(Atlas.tile(x,z),x,z,c.along(),c.route());
        if(arch!=null){
            RiverMasonry.build(p,c,x,z,arch);
            return;
        }
        int k=(int)c.along()%9;
        boolean stone=c.route()==KING;
        boolean edge=c.dist()>WIDTH[c.route()]-.97;
        if(y-c.bed()>1) {
            p.solid(x,y-1,y-1,z,stone?STONE_BRICKS:STRIPPED_DARK_OAK_WOOD);
            int bank=Outflow.distance(x,z);
            if(bank<=Outflow.FAIRWAY+2){
                // An open central arch instead of a line of piles across the fairway.
                int depth=Math.max(1,bank-Outflow.FAIRWAY+5);
                if(bank<=Outflow.FAIRWAY)depth=Math.min(depth,y-SEA-4);
                if(depth>=2)p.solid(x,y-depth,y-2,z,stone?ANDESITE:STRIPPED_DARK_OAK_WOOD);
                if(bank>Outflow.FAIRWAY)p.solid(x,c.bed()+1,y-1,z,stone?STONE_BRICKS:SPRUCE_LOG);
            }else if(y-c.bed()>=13){
                Viaduct.build(p,c,x,z,c.along(),c.dist(),false);
            }else{
                if(k==0||k==1)p.solid(x,c.bed()+1,y-1,z,stone?STONE_BRICKS:SPRUCE_LOG);
                if(stone && (k==2||k==8) && y-c.bed()>2)p.solid(x,y-2,y-2,z,ANDESITE);
            }
        }
        if(!edge || c.dist()<1.85 || c.spur()) return;
        if(k==0 || k==1) {
            p.set(x,y+1,z,stone?CHISELED_STONE_BRICKS:SPRUCE_LOG);
            if(k==0)p.set(x,y+2,z,LANTERN);
        }else BridgeRail.put(p,x,y+1,z,c.route(),stone?STONE_BRICK_WALL:SPRUCE_FENCE);
    }
}
