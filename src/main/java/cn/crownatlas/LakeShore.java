package cn.crownatlas;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import static cn.crownatlas.Relief.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF;
import static java.lang.Math.*;

/**
 * Dry fringe of the inland sea. Never visit the water column or change a
 * terrain elevation. Run after woodland, before roads, plots and harbours.
 * All geometry observes the original atlas, not a neighbour's block state.
 */
final class LakeShore {
    private LakeShore(){}

    static void paint(Painter p){
        int mx=p.x0+8,mz=p.z0+8;
        if(!Inland.within(mx,mz))return;
        double centre=Inland.shore(mx,mz);
        if(centre>168)return;
        if(centre< -140){
            boolean island=false;
            for(var i:Inland.isles)if(abs(mx-i.x())<i.rx()*1.31+12&&abs(mz-i.z())<i.rz()*1.31+12){
                island=true;break;
            }
            if(!island)return;
        }
        for(var work:GEAR)if((work.x&~15)==p.x0&&(work.z&~15)==p.z0)work.place(p);
        for(int n=0;n<256;n++){
            var c=p.cells[n];
            if(!margin(c))continue;
            int x=p.x0+(n&15),z=p.z0+(n>>4),y=c.y();
            if(!free(x,z)||!p.localState(x,y+1,z).isAir())continue;
            Block old=p.localState(x,y,z).getBlock();
            if(!naturalCover(old))continue;
            double shore=c.district()==8||c.district()==10?0:Inland.shore(x,z);
            if(shore>103)continue;
            paint(p,c,x,y,z,old,shore);
        }
    }

    // Excludes tree roots, old rock piles, exposed shelves with a custom
    // profile, and anything placed on top of the natural ground.
    private static boolean naturalCover(Block b){
        return b==SAND||b==CLAY||b==GRAVEL||b==PODZOL||b==GRASS_BLOCK||b==COARSE_DIRT
            ||b==ANDESITE||b==STONE||b==TUFF||b==TERRACOTTA||b==RED_SANDSTONE||b==ORANGE_TERRACOTTA;
    }

    private static boolean margin(Atlas.Cell c){
        return c.y()>=SEA&&c.y()<=SEA+12&&!c.water()&&c.dist()>18&&!c.reserved()
            &&!c.span()&&!c.spur()&&!c.quay()&&!c.road();
    }

    private static boolean free(int x,int z){
        if(!Inland.within(x,z)||Outflow.distance(x,z)<338)return false;
        for(var port:Inland.ports){
            int v=port.v(x,z);
            if(abs(port.u(x,z))<=265&&v>=-265&&v<=686)return false;
        }
        var tile=Atlas.tile(x,z);
        if(!tile.towns.isEmpty())for(var town:tile.towns)
            if(max(abs(x-town.x()),abs(z-town.z()))<=town.edge()+85)return false;
        if(!tile.banks.isEmpty())for(var plot:tile.banks)
            if(max(abs(x-plot.x()),abs(z-plot.z()))<=105)return false;
        if(!tile.lights.isEmpty())for(var light:tile.lights)
            if(max(abs(x-light.x()),abs(z-light.z()))<=20)return false;
        if(!tile.markers.isEmpty())for(var post:tile.markers)
            if(max(abs(x-post.x()),abs(z-post.z()))<=17)return false;
        return true;
    }

    private static double level(Atlas.Cell c){return c.y()+c.grade();}
    private enum Form { RUSH, BLOOM, GRIT, LEDGE, OCHRE, GRASS }
    private static Form form(int x,int z,double slope,double wind){
        double wash=.66*noise(3291,x,z,188)+.33*noise(3293,x,z,68)+.49*wind;
        if(slope>.43||slope>.23&&wash>.10)return Form.LEDGE;
        if(z>1640+211*noise(3294,x,z,433)&&x>5600+385*noise(3295,x,z,315))return Form.OCHRE;
        if(wash>.17)return Form.GRIT;
        if(wash<-.20&&slope<.19)return Form.RUSH;
        if(noise(3297,x,z,123)>.04)return Form.BLOOM;
        return Form.GRASS;
    }

    private static void paint(Painter p,Atlas.Cell c,int x,int y,int z,Block old,double shore){
        // Fade inland in wind-combed patches, not bands of constant Y.
        int r=hash(3317,x,z);
        double drift=noise(3311,.58*x+.19*z,z-.38*x,13);
        double edge=max(fade((y-SEA-4+drift*3)/8.),fade((shore-58+drift*4)/44.));
        if(edge>0&&r%997<edge*997)return;
        var e=p.cell(x+1,z);var w=p.cell(x-1,z);
        var n=p.cell(x,z-1);var s=p.cell(x,z+1);
        double dx=.5*(level(e)-level(w)),dz=.5*(level(s)-level(n));
        double slope=sqrt(dx*dx+dz*dz);
        // Wind mainly from the north-west. The windward shore loses fines,
        // while reeds and broadleaf ground cover collect to leeward.
        double wind=(.85*dx+.52*dz)/max(slope,.095);
        var form=form(x,z,slope,wind);
        double tuft=noise(3319,.45*x+.23*z,z-.36*x,3.4)+.74*drift;
        double grain=noise(3321,x+.41*y,z-.77*y,5)+.34*noise(3323,x,z,2.3);
        int pick=(r/997)%100;
        boolean wet=e.water()||w.water()||n.water()||s.water();
        int toe=min(min(e.y(),w.y()),min(n.y(),s.y()));
        Block cover=old,detail=null;
        switch(form){
            case RUSH -> {
                if(tuft>-.27){
                    cover=grain<-.24?MOSS_BLOCK:tuft>.04?GRASS_BLOCK:COARSE_DIRT;
                    if(tuft>.06&&pick<38+tuft*32){
                        if(pick<17+tuft*17)detail=grain>.43?LARGE_FERN:TALL_GRASS;
                        else detail=grain<-.22?FERN:pick==32?BLUE_ORCHID:GRASS;
                    }
                }else if(grain<.05)cover=CLAY;
            }
            case BLOOM -> {
                if(tuft>-.33){
                    cover=grain<-.53?MOSS_BLOCK:GRASS_BLOCK;
                    if(pick<15+max(0,tuft)*32){
                        if(tuft>.22&&pick<17)detail=drift>.43?CORNFLOWER:grain<-.22?AZURE_BLUET:OXEYE_DAISY;
                        else detail=grain>.44?FERN:GRASS;
                    }
                }else if(grain>.42)cover=COARSE_DIRT;
            }
            case GRIT -> {
                if(grain>-.18)cover=grain>.56?ANDESITE:GRAVEL;
                else if(coveredSand(old)&&tuft>-.37)cover=grain<-.69?CLAY:SAND;
                if(!wet&&toe>SEA&&y>=SEA+2&&slope<.30&&tuft>.18&&pick<21)
                    detail=grain>.27?ANDESITE_SLAB:COBBLESTONE_SLAB;
            }
            case LEDGE -> {
                double seam=seam(x,y,z);
                if(tuft>-.60||slope>.48)cover=mineral(seam);
                if(slope<.59&&tuft<-.25&&grain>-.05){
                    cover=MOSS_BLOCK;
                    if(pick<38)detail=FERN;
                    else if(pick<58&&toe>SEA)detail=MOSS_CARPET;
                }else if(!wet&&y>=SEA+2&&toe>SEA&&tuft>.52&&slope<.42&&pick<10){
                    detail=ANDESITE_SLAB;
                }
                // Only the exposed face below a dry column. A stone seam
                // continues across the drop without drawing a contour line.
                for(int k=y-1;k>max(SEA,toe)&&k>=y-3;k--){
                    Block under=p.localState(x,k,z).getBlock();
                    if(under!=DIRT&&under!=SANDSTONE&&under!=STONE)continue;
                    Block layer=mineral(seam(x,k,z));
                    if(layer!=under)p.set(x,k,z,layer);
                }
            }
            case OCHRE -> {
                if(grain>.05)cover=grain>.68?TERRACOTTA:SANDSTONE;
                else if(coveredSand(old))cover=tuft<-.56?RED_SANDSTONE:SAND;
                if((cover==TERRACOTTA||cover==SAND)&&tuft>.30&&pick<9&&!wet)detail=DEAD_BUSH;
            }
            case GRASS -> {
                if(tuft>-.05){
                    cover=grain<-.50?COARSE_DIRT:GRASS_BLOCK;
                    if(pick<22+tuft*19&&cover==GRASS_BLOCK)detail=tuft>.52&&pick<14?TALL_GRASS:GRASS;
                }else if(coveredSand(old)&&grain<-.18)cover=SAND;
            }
        }
        if(cover!=old)p.set(x,y,z,cover);
        if(detail==null)return;
        if(detail==TALL_GRASS||detail==LARGE_FERN){
            if(!p.localState(x,y+2,z).isAir())return;
            p.set(x,y+1,z,detail.defaultBlockState().setValue(DOUBLE_BLOCK_HALF,DoubleBlockHalf.LOWER));
            p.set(x,y+2,z,detail.defaultBlockState().setValue(DOUBLE_BLOCK_HALF,DoubleBlockHalf.UPPER));
        }else p.set(x,y+1,z,detail);
    }

    private static boolean coveredSand(Block b){return b==SAND||b==GRAVEL||b==CLAY;}
    private static double seam(int x,int y,int z){
        return noise(3327,.51*x-.19*z+.70*y,.28*x+.82*z-.91*y,9)+.41*noise(3329,x+.43*y,z,4.5);
    }
    private static Block mineral(double vein){return vein>.30?ANDESITE:vein<-.26?TUFF:STONE;}

    // Twelve short, level haul-outs chosen from the surveyed mainland.
    // Their five-by-three footprints lie wholly within one chunk. Skip the
    // entire set if a tree, existing detail or terrain change claims it.
    private static final Gear[] GEAR={
        new Gear(2308,-636,0,0),new Gear(2988,1228,3,2),
        new Gear(3628,-2668,2,1),new Gear(3964,-1852,1,3),
        new Gear(5164,2268,3,0),new Gear(6132,2444,3,1),
        new Gear(7156,-3084,1,2),new Gear(7228,-1668,2,0),
        new Gear(7964,1996,2,3),new Gear(8500,-2268,2,1),
        new Gear(9004,1060,1,2),new Gear(9452,52,3,3)
    };
    private record Gear(int x,int z,int dir,int job){
        void place(Painter p){
            var site=new RelicSite(p,x,z,(dir+3)&3,0);
            for(int i=-2;i<=2;i++)for(int j=-1;j<=1;j++){
                if(!site.owns(i,j)||site.ground(i,j)!=0)return;
                int u=x+Routes.DX[dir]*j+Routes.DZ[dir]*i;
                int v=z+Routes.DZ[dir]*j-Routes.DX[dir]*i;
                var c=p.cell(u,v);
                if(!free(u,v)||!margin(c)||!naturalCover(site.local(i,0,j).getBlock()))return;
                for(int y=1;y<=3;y++)if(!site.local(i,y,j).isAir())return;
            }
            switch(job){
                case 0 -> { // Drying line with a folded net and a creel.
                    site.column(-2,-1,1,3,STRIPPED_SPRUCE_LOG);
                    site.column(2,-1,1,3,STRIPPED_SPRUCE_LOG);
                    var axis=(site.turn()&1)==0?Direction.Axis.X:Direction.Axis.Z;
                    for(int i=-1;i<=1;i++){
                        site.put(i,3,-1,DryingNet.panel(axis,true));
                        site.put(i,2,-1,DryingNet.panel(axis,false));
                    }
                    site.put(2,1,0,COMPOSTER);
                    site.put(1,1,0,SPRUCE_SLAB);
                }
                case 1 -> { // A boat rib held on two low timber trestles.
                    for(int i=-1;i<=1;i+=2)site.put(i,1,-1,SPRUCE_FENCE);
                    site.box(-1,2,-1,1,2,-1,site.aligned(STRIPPED_SPRUCE_LOG,true));
                    site.stair(-2,2,-1,OAK_STAIRS,Direction.WEST);
                    site.stair(2,2,-1,OAK_STAIRS,Direction.EAST);
                    site.put(1,1,0,site.aligned(OAK_LOG,false));
                    site.put(1,2,0,GRAY_CARPET);
                }
                case 2 -> { // A sorting bench, small bait tub and stone weights.
                    site.put(-2,1,0,COMPOSTER);
                    site.box(-1,1,-1,0,1,-1,site.aligned(STRIPPED_OAK_LOG,true));
                    site.put(-1,2,-1,WHITE_CARPET);
                    site.put(0,2,-1,ANDESITE_SLAB);
                    site.put(1,1,-1,CAULDRON);
                    site.put(2,1,0,COBBLESTONE_SLAB);
                }
                case 3 -> { // Short spars unloaded well above the wash line.
                    site.box(-2,1,-1,0,1,-1,site.aligned(SPRUCE_LOG,true));
                    site.box(-1,1,0,0,1,0,site.aligned(SPRUCE_LOG,true));
                    site.put(-1,2,-1,site.aligned(STRIPPED_OAK_LOG,true));
                    site.put(1,1,-1,COMPOSTER);
                    site.put(2,1,0,STRIPPED_OAK_LOG);
                    site.put(2,2,0,SPRUCE_SLAB);
                }
            }
        }
    }
}
