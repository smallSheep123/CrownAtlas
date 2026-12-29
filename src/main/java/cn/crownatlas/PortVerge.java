package cn.crownatlas;

import net.minecraft.world.level.block.Block;

import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Traces of the trades behind the sea wall. All dimensions are in Port's
 * handed frame. A load consists solely of independently supported columns. */
final class PortVerge {
    private PortVerge(){}

    private record Run(int x,int z,int endX,int endZ,double radius) {
        double distance(int u,int v){
            int dx=endX-x,dz=endZ-z;
            double t=Relief.clamp(((u-x)*dx+(v-z)*dz)/(double)(dx*dx+dz*dz));
            double a=u-x-t*dx,b=v-z-t*dz;
            return sqrt(a*a+b*b);
        }
    }
    // Offset of the far end in U produces a skewed, worn patch.
    private record Patch(int x,int z,int width,int depth,int offset) {
        double wear(int u,int v){
            double b=(v-z)/(double)depth,a=(u-x-offset*b)/width;
            return 3.5*(1-a*a-b*b);
        }
    }
    // Positive lengths run along the quay, negative lengths lead to the sea.
    private record Load(int x,int z,int length,Block base,Block top) {
        int index(int u,int v){
            if(length>0)return z==v&&u>=x&&u<x+length?u-x:-1;
            return x==u&&v>=z&&v<z-length?v-z:-1;
        }
    }
    private record Yard(Run[] runs,Patch[] patches,Load[] loads){}

    private static final Yard[] YARDS={
        // Sail loft. A wagon turns behind the store. Bundles of sailcloth dry
        // beside the long, narrow strip between the loft and the approach.
        new Yard(new Run[]{
                new Run(-7,104,-43,103,2.45),new Run(-43,103,-52,116,2.5),
                new Run(-52,116,-48,135,2.5),new Run(-48,130,-33,131,1.5),
                new Run(-9,115,-21,130,1.35),new Run(-21,130,-29,131,1.6),
                new Run(7,108,12,113,1.35),new Run(12,113,12,135,1.65)},
                new Patch[]{new Patch(-54,123,11,8,4),new Patch(13,125,5,8,0)},
                new Load[]{new Load(-63,123,9,STRIPPED_SPRUCE_LOG,null),new Load(-62,124,7,SPRUCE_LOG,STRIPPED_SPRUCE_LOG),
                        new Load(15,123,-6,WHITE_WOOL,WHITE_WOOL),new Load(16,124,-4,LIGHT_GRAY_WOOL,BLUE_CARPET)}),
        // Fish market. The salting bench faces the diagonal footpath.
        new Yard(new Run[]{
                new Run(-17,135,-13,116,2.35),new Run(-13,116,-7,111,2.35),
                new Run(-15,126,-29,131,1.45),new Run(-33,130,-55,122,1.55),
                new Run(7,105,42,107,1.45),new Run(42,107,57,122,1.55),
                new Run(57,122,50,135,2.45),new Run(51,132,34,133,1.3),
                new Run(27,133,12,126,1.4)},
                new Patch[]{new Patch(-54,123,9,6,2),new Patch(54,125,12,8,-2),new Patch(-16,127,5,7,-2)},
                new Load[]{new Load(58,126,5,STRIPPED_DARK_OAK_LOG,DRIED_KELP_BLOCK),new Load(59,127,3,SPRUCE_SLAB,null),
                        new Load(63,124,1,COMPOSTER,null),new Load(-57,126,5,STRIPPED_OAK_LOG,SPRUCE_SLAB)}),
        // Potters. A lobe of brick dust beside the bend and clay near the pavilion.
        new Yard(new Run[]{
                new Run(-7,112,-14,119,2.5),new Run(-14,119,-17,135,2.5),
                new Run(-29,130,-16,127,1.45),new Run(-33,131,-49,125,1.6),
                new Run(-49,125,-53,112,1.6),new Run(-49,125,-42,135,1.55),
                new Run(7,114,18,135,1.5),new Run(7,103,40,105,2.35),
                new Run(40,105,50,118,2.35),new Run(50,118,48,127,1.55)},
                new Patch[]{new Patch(-54,119,10,9,3),new Patch(-17,129,6,6,-1),new Patch(50,117,8,6,3)},
                new Load[]{new Load(-59,118,4,BRICKS,BRICK_SLAB),new Load(-59,119,5,TERRACOTTA,BRICKS),
                        new Load(-57,120,3,BRICK_SLAB,null),new Load(53,114,-4,CLAY,null),new Load(54,116,-3,CLAY,COMPOSTER)}),
        // The red cliffs run right down to the stalls. Follow their foot.
        new Yard(new Run[]{
                new Run(-7,116,-17,123,1.35),new Run(-17,123,-17,135,1.65),
                new Run(-17,130,-28,131,1.35),new Run(-33,131,-48,129,1.8),
                new Run(-48,129,-59,119,2.45),new Run(-48,129,-45,135,2.4),
                new Run(7,114,15,124,1.4),new Run(15,124,22,135,1.7),
                new Run(34,133,54,129,1.5)},
                new Patch[]{new Patch(-54,125,11,7,4),new Patch(16,126,6,5,1),new Patch(52,130,9,5,-3)},
                new Load[]{new Load(-61,126,6,HAY_BLOCK,HAY_BLOCK),new Load(-60,127,4,DRIED_KELP_BLOCK,null),
                        new Load(-56,128,1,COMPOSTER,null),new Load(18,122,-3,BAMBOO_MOSAIC,COMPOSTER)}),
        // Shipwrights. Long sorted timbers lie parallel to the dragging run.
        new Yard(new Run[]{
                new Run(-7,103,-46,103,2.45),new Run(-46,103,-54,110,2.45),
                new Run(-54,110,-54,127,2.65),new Run(-54,127,-45,135,2.6),
                new Run(-54,127,-33,131,1.6),new Run(-28,131,-8,117,1.65),
                new Run(8,111,17,121,1.5),new Run(17,121,17,135,1.6),
                new Run(44,108,43,135,1.35)},
                new Patch[]{new Patch(-55,118,13,12,-1),new Patch(16,126,5,7,1)},
                new Load[]{new Load(-62,109,-15,SPRUCE_LOG,SPRUCE_LOG),new Load(-61,110,-15,SPRUCE_LOG,STRIPPED_SPRUCE_LOG),
                        new Load(-60,110,-12,SPRUCE_LOG,null),new Load(-49,115,-10,STRIPPED_SPRUCE_LOG,null),
                        new Load(-48,114,-9,STRIPPED_SPRUCE_LOG,STRIPPED_SPRUCE_LOG)}),
        // North cape. The coal cart loops around a raised stock of fuel.
        new Yard(new Run[]{
                new Run(-7,103,-40,103,1.3),new Run(-40,103,-57,112,1.65),
                new Run(-57,112,-62,122,2.5),new Run(-62,122,-47,135,2.45),
                new Run(-57,112,-47,121,2.4),new Run(-47,121,-47,135,2.45),
                new Run(-47,131,-33,131,1.55),new Run(-28,131,-8,121,1.4),
                new Run(8,115,23,135,1.45),new Run(43,106,44,124,1.5),
                new Run(44,124,40,135,1.55),new Run(44,124,54,128,1.55)},
                new Patch[]{new Patch(-55,121,12,9,1),new Patch(45,126,7,5,1)},
                new Load[]{new Load(-57,121,6,COBBLED_DEEPSLATE,COAL_BLOCK),new Load(-57,122,5,COAL_BLOCK,COAL_BLOCK),
                        new Load(-56,123,4,COBBLED_DEEPSLATE_SLAB,null),new Load(48,129,4,STRIPPED_OAK_LOG,LIGHT_GRAY_WOOL)}),
        // Salt stores. The three pale fans end on the existing door aprons.
        new Yard(new Run[]{
                new Run(-59,126,-49,135,1.85),new Run(-46,130,-49,135,1.55),
                new Run(-40,130,-32,135,1.8),new Run(-21,132,-16,135,1.7),
                new Run(-16,135,-13,112,2.5),new Run(-13,112,-7,106,2.45),
                new Run(7,108,18,119,1.55),new Run(18,119,22,135,1.6),
                new Run(43,111,43,125,1.4),new Run(43,125,54,130,1.4),
                new Run(43,125,42,135,1.45)},
                new Patch[]{new Patch(-54,128,7,6,2),new Patch(-34,131,6,6,1),
                        new Patch(-14,126,5,9,-1),new Patch(45,129,6,5,1)},
                new Load[]{new Load(-54,124,3,CALCITE,null),new Load(-53,125,3,CALCITE,SMOOTH_QUARTZ_SLAB),
                        new Load(-11,120,-5,STRIPPED_BIRCH_LOG,WHITE_WOOL),new Load(46,131,3,HAY_BLOCK,HAY_BLOCK)}),
        // Exchange. A broad oval where the grain wagons turn before the scales.
        new Yard(new Run[]{
                new Run(-7,108,-17,103,1.35),new Run(-17,103,-44,103,1.45),
                new Run(-44,103,-59,110,2.45),new Run(-59,110,-63,121,2.55),
                new Run(-63,121,-48,130,2.45),new Run(-48,130,-33,132,2.4),
                new Run(-48,130,-45,115,2.4),new Run(-45,115,-44,103,2.45),
                new Run(-48,130,-39,135,2.5),new Run(-28,131,-22,135,1.5),
                new Run(7,105,43,106,1.5),new Run(43,106,44,128,1.65),
                new Run(44,128,41,135,2.35),new Run(44,128,54,128,1.5)},
                new Patch[]{new Patch(-54,117,12,10,-2),new Patch(46,128,7,6,-1)},
                new Load[]{new Load(-57,116,7,HAY_BLOCK,HAY_BLOCK),new Load(-57,117,6,HAY_BLOCK,RED_CARPET),
                        new Load(-56,119,4,HAY_BLOCK,null),new Load(47,130,4,STRIPPED_BIRCH_LOG,BLUE_WOOL)}),
        // Amber hall. The cutters' yard lies off the fork to the west.
        new Yard(new Run[]{
                new Run(-7,104,-42,103,1.45),new Run(-42,103,-55,115,1.65),
                new Run(-55,115,-53,126,2.5),new Run(-53,126,-40,135,2.55),
                new Run(-52,127,-33,130,1.4),new Run(-29,130,-16,124,1.6),
                new Run(-16,124,-8,107,1.6),new Run(-16,124,-19,135,1.75),
                new Run(7,108,13,115,1.35),new Run(13,115,13,135,1.6),
                new Run(65,114,64,123,1.45),new Run(64,123,59,135,1.45)},
                new Patch[]{new Patch(-55,119,12,9,-1),new Patch(-15,125,6,6,0),new Patch(64,122,6,7,-1)},
                new Load[]{new Load(-62,117,-6,RED_SANDSTONE,CUT_RED_SANDSTONE_SLAB),new Load(-61,118,-5,SMOOTH_SANDSTONE,null),
                        new Load(-49,116,4,POLISHED_GRANITE,WAXED_CUT_COPPER_SLAB),new Load(67,119,-4,STRIPPED_ACACIA_LOG,COMPOSTER)})
    };

    private static boolean clear(int id,int u,int v){
        if(abs(u)<=6)return false;
        if(id!=6&&abs(u+31)<=10&&(abs(v-116)<=10||abs(u+31)<=3&&v>126))return false;
        if(id!=0&&id!=8&&abs(u-31)<=10&&(abs(v-120)<=10||abs(u-31)<=3&&v>130))return false;
        if(id>=5&&id<=7&&abs(u-57)<=10&&(abs(v-113)<=10||abs(u-57)<=3&&v>123))return false;
        return switch(id){
            case 0 -> u<18||u>60||v<108;
            case 2 -> u<24||v<128;
            case 4 -> u<46;
            case 6 -> outside(u,v,-62,113,10)&&outside(u,v,-43,119,9)&&outside(u,v,-25,124,8);
            case 7 -> abs(u)>18||v<118;
            case 8 -> u<18||u>58;
            default -> true;
        };
    }
    private static boolean outside(int u,int v,int x,int z,int r){
        int a=u-x,b=v-z;
        return (abs(a)>2||b<0)&&a*a+b*b>r*r;
    }

    static void dress(Port b){
        if(b.z1>134||b.z2<99)return;
        Yard yard=YARDS[b.variant];
        for(int v=max(99,b.z1);v<=min(134,b.z2);v++)for(int u=b.x1;u<=b.x2;u++){
            if(!clear(b.variant,u,v))continue;
            double track=-4,work=-4;
            boolean rut=false;
            for(Run run:yard.runs){
                double d=run.distance(u,v);
                track=max(track,run.radius-d);
                if(run.radius>=2.3&&abs(d-1.5)<.52)rut=true;
            }
            for(Patch patch:yard.patches)work=max(work,patch.wear(u,v));
            double wear=max(track,work);
            boolean verge=abs(u)>=9&&abs(u)<60&&v<132;
            if(wear < -1.1&&!verge)continue;
            int x=b.plan.x(u,v),z=b.plan.z(u,v),k=b.roll(u,79,v,100);
            double drift=Relief.noise(1329,x,z,4.8);
            boolean worn=wear+drift*.82+(k-50)*.005>=0;
            var cell=b.p.cell(x,z);
            int y=cell.y();
            if(cell.water()||cell.road()||cell.spur()||cell.span()||cell.quay())continue;
            Block surface=b.p.localState(x,y,z).getBlock();
            if(surface!=GRASS_BLOCK){
                // Parts of the southern quay are cut directly into the red
                // bank. Match its native profile without changing its colour.
                if(b.variant==3&&abs(u)<60&&cell.district()==7
                        &&(surface==TERRACOTTA||surface==ORANGE_TERRACOTTA||surface==RED_SANDSTONE)
                        &&b.p.localState(x,y-1,z).is(RED_SANDSTONE))SlopingStreet.bank(b.p,x,z,cell);
                continue;
            }
            if(!b.p.localState(x,y+1,z).isAir()||!b.p.localState(x,y+2,z).isAir()
                    ||!b.p.localState(x,y+3,z).isAir())continue;

            double shade=Relief.noise(751,x,z,3.7);
            if(!worn){
                if(verge)edge(b,x,z,cell,wear,drift,shade,k);
                continue;
            }
            Block bed=soil(b.variant,rut,work,wear,k,shade);
            // Use earth with a matching sloped block on the inland lips.
            if(b.variant<4&&(bed==PACKED_MUD||bed==GRANITE)
                    &&(b.p.ground(x-1,z)!=y||b.p.ground(x+1,z)!=y
                    ||b.p.ground(x,z-1)!=y||b.p.ground(x,z+1)!=y))
                bed=rut?PODZOL:bed==GRANITE?TERRACOTTA:COARSE_DIRT;
            b.set(u,y,v,bed);
            boolean laden=false;
            for(Load load:yard.loads){
                int i=load.index(u,v);
                if(i<0)continue;
                b.set(u,y+1,v,b.axis(load.base,load.length>0));
                if(i>0&&i<abs(load.length)-1&&load.top!=null)
                    b.set(u,y+2,v,b.axis(load.top,load.length>0));
                laden=true;
                break;
            }
            if(!laden&&b.variant<4)SlopingStreet.bank(b.p,x,z,cell);
        }
    }

    private static void edge(Port b,int x,int z,Atlas.Cell cell,double wear,double drift,double shade,int k){
        int y=cell.y();
        double patch=.59*Relief.noise(261,x,z,8.7)+.26*drift+.15*shade;
        boolean dry=b.variant==3;
        if(wear<-.8&&patch<-.41)
            b.p.set(x,y,z,dry?TERRACOTTA:patch<-.55?PODZOL:MOSS_BLOCK);
        // Match both lips of each natural step. The bank reads only the
        // terrain halo. Existing walls, cargo and the ramps stay untouched.
        if(b.variant<4)SlopingStreet.bank(b.p,x,z,cell);
        if(wear>-.8||patch<.06||k>=min(66,patch*122))return;
        if(!b.p.localState(x,y,z).is(GRASS_BLOCK)||!b.p.localState(x,y+1,z).isAir())return;
        boolean cold=b.variant==1||b.variant==4||b.variant==5;
        Block herb=k==0?(cold?AZURE_BLUET:dry?POPPY:OXEYE_DAISY):cold&&k%3!=0?FERN:GRASS;
        b.p.set(x,y+1,z,herb);
    }

    private static Block soil(int id,boolean rut,double work,double wear,int k,double shade){
        if(rut)return k<90?PACKED_MUD:COARSE_DIRT;
        if(wear<.45)return k<67?ROOTED_DIRT:COARSE_DIRT;
        if(work>.5&&shade+(k-50)*.006>-.08)return switch(id){
            case 1 -> k<67?CLAY:ANDESITE;
            case 2 -> k<68?TERRACOTTA:GRANITE;
            case 3 -> k<76?PACKED_MUD:ROOTED_DIRT;
            case 4 -> k<65?PODZOL:TUFF;
            case 5 -> k<78?TUFF:COBBLED_DEEPSLATE;
            case 6 -> k<76?SANDSTONE:CALCITE;
            case 7 -> k<83?PACKED_MUD:MUD_BRICKS;
            case 8 -> k<67?GRANITE:RED_SANDSTONE;
            default -> k<87?PACKED_MUD:ROOTED_DIRT;
        };
        return shade<-.38?ROOTED_DIRT:k<82?COARSE_DIRT:PACKED_MUD;
    }
}
