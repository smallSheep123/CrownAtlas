package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.*;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.*;
import java.util.*;
import static net.minecraft.world.level.block.Blocks.*;

/**
 * All four columns at a corner use the same quarter-height sample. At a
 * change of course they meet at the lower tread. Within each half-course
 * the survey still carries a quarter of relief. Old eight-corner bank
 * masks occupy 1..28, the following cuts also support diagonal saddles.
 */
final class SlopingStreet extends Block {
    private static final int COURSES=158;
    static final int COUNT=COURSES+14;
    private static final IntegerProperty CUT=IntegerProperty.create("cut",1,COUNT);
    private static final int[][] PROFILE=new int[2][81];
    private static final int[] DIGITS=new int[COUNT+1];
    private static final int[] WEIGHT={1,3,9,27};
    static {
        int last=28;
        for(int band=0;band<2;band++)for(int trits=1;trits<80;trits++){
            int mask=0;boolean soft=false;
            for(int i=0;i<4;i++){
                int drop=trits/WEIGHT[i]%3;
                if(drop==1)soft=true;
                if(drop==2)mask|=1<<i;
            }
            int k=soft?++last:band*14+mask;
            PROFILE[band][trits]=k;DIGITS[k]=trits;
        }
        if(last!=COURSES)throw new ExceptionInInitializerError("paving cut count "+last);
    }
    private static final Map<Block,RegistryObject<Block>> FACES=new IdentityHashMap<>();
    private static final VoxelShape[] SHAPES=new VoxelShape[COUNT+1];
    private static final int[] ADJACENT={1,3,2,9,0,6,8,12,4};
    private SlopingStreet(Block source){
        super(Properties.copy(source).noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(CUT,1));
    }
    static void register(IEventBus bus){
        var blocks=DeferredRegister.create(ForgeRegistries.BLOCKS,"crownatlas");
        for(Block b:new Block[]{ANDESITE,STONE_BRICKS,BRICKS,POLISHED_ANDESITE,COBBLESTONE,
                MUD_BRICKS,PACKED_MUD,POLISHED_DIORITE,POLISHED_GRANITE,SPRUCE_PLANKS,
                DARK_OAK_PLANKS,OAK_PLANKS,DEEPSLATE_BRICKS,COBBLED_DEEPSLATE,SANDSTONE,
                SMOOTH_SANDSTONE,CUT_SANDSTONE,RED_SANDSTONE,GRAVEL,COARSE_DIRT,ROOTED_DIRT,
                STONE,TUFF,MOSSY_STONE_BRICKS,MOSS_BLOCK,GRASS_BLOCK,PODZOL,SNOW_BLOCK,
                CALCITE,TERRACOTTA,ORANGE_TERRACOTTA,SAND,DIRT,CLAY}){
            String id=Objects.requireNonNull(ForgeRegistries.BLOCKS.getKey(b)).getPath();
            FACES.put(b,blocks.register("pave_"+id,()->new SlopingStreet(b)));
        }
        blocks.register(bus);
    }

    private static int height(Atlas.Cell c){return 2*c.y()+(c.grade()>=.5?1:0);}
    private static int rise(Atlas.Cell c,int h){
        if(c.span()||c.quay()||c.water())return 2;
        int v=height(c)-h;
        if(v!=0)return v;
        return 0;
    }
    private static int drop(int h,Atlas.Cell a,Atlas.Cell b,Atlas.Cell c,Atlas.Cell d){
        int u=rise(b,h),v=rise(c,h),w=rise(d,h);
        if(u==-1||v==-1||w==-1)return 2;
        if((u|v|w)!=0)return 0;
        double low=Math.min(Math.min(a.grade(),b.grade()),Math.min(c.grade(),d.grade()));
        double high=Math.max(Math.max(a.grade(),b.grade()),Math.max(c.grade(),d.grade()));
        return high-low>.001&&low-(h&1)*.5<.216?1:0;
    }
    static int cut(Painter p,int x,int z,Atlas.Cell here){
        int h=height(here);
        var n=p.cell(x,z-1);var e=p.cell(x+1,z);
        var s=p.cell(x,z+1);var w=p.cell(x-1,z);
        int nw=drop(h,here,n,w,p.cell(x-1,z-1));
        int ne=drop(h,here,n,e,p.cell(x+1,z-1));
        int se=drop(h,here,s,e,p.cell(x+1,z+1));
        int sw=drop(h,here,s,w,p.cell(x-1,z+1));
        int trits=nw+3*ne+9*se+27*sw;
        if(trits==80)return -1;
        return PROFILE[(h&1)^1][trits];
    }
    static void lay(Painter p,int x,int z,Atlas.Cell c,Block body,Block step){
        boolean low=c.grade()>=.5;
        int cut=cut(p,x,z,c);
        if(cut<0){
            p.set(x,c.y(),z,low?body:step);
            if(low)p.set(x,c.y()+1,z,AIR);
            return;
        }
        var finish=cut==0?null:FACES.get(body);
        if(finish==null){
            p.set(x,c.y(),z,body);
            if(low)p.set(x,c.y()+1,z,step);
            return;
        }
        if(low)p.set(x,c.y(),z,body);
        p.set(x,c.y()+(low?1:0),z,finish.get().defaultBlockState().setValue(CUT,cut));
    }

    // Four adjacent corners in the frame of a surveyed entrance.
    // Reuse the half and full courses of the ordinary street catalogue.
    static BlockState ramp(Block material,int half,int mask,int turn){
        if(mask<1||mask>14)throw new IllegalArgumentException("apron corner mask "+mask);
        int world=(mask<<turn|mask>>>(4-turn))&15;
        return FACES.get(material).get().defaultBlockState().setValue(CUT,world+((half&1)==0?14:0));
    }
    private static int rotate(int trits,int turn){
        int result=0;
        for(int k=0;k<4;k++)result+=trits/WEIGHT[k]%3*WEIGHT[(k+turn)&3];
        return result;
    }
    static int rim(Painter p,int x,int z,int turn){
        int code=cut(p,x,z,p.cell(x,z));
        return code<0?80:rotate(DIGITS[code],-turn);
    }
    static BlockState apron(Block material,int half,int trits,int turn){
        int code=PROFILE[(half&1)^1][rotate(trits,turn)];
        return FACES.get(material).get().defaultBlockState().setValue(CUT,code);
    }
    static Block turf(){return FACES.get(GRASS_BLOCK).get();}
    static void bank(Painter p,int x,int z,Atlas.Cell here){
        int y=here.y();
        // Protect planted beds, lamps, tree bases and overhangs.
        if(!p.localState(x,y+1,z).isAir()||!p.localState(x,y+2,z).isAir())return;
        var source=p.localState(x,y,z).getBlock();
        if(source!=GRASS_BLOCK&&source!=PODZOL&&source!=SNOW_BLOCK&&source!=STONE&&
           source!=TUFF&&source!=DIRT&&source!=SAND&&source!=CLAY&&source!=CALCITE&&
           source!=MOSS_BLOCK&&source!=TERRACOTTA&&source!=ORANGE_TERRACOTTA&&source!=ANDESITE&&source!=SANDSTONE&&
           source!=RED_SANDSTONE&&source!=COARSE_DIRT&&source!=ROOTED_DIRT&&source!=GRAVEL&&
           !(source==COBBLED_DEEPSLATE&&!here.reserved()&&here.y()>=86&&here.dist()>=9))return;
        // Low banks share a half-ramp with the high side. In scree and
        // exposed slopes, both sides can drop in a single metre. Chamfer the
        // rock itself, leaving its core and the roots of trees intact.
        int high=0,low=0,i=0,relief=0;
        for(int dz=-1;dz<=1;dz++)for(int dx=-1;dx<=1;dx++,i++){
            if(i==4)continue;
            var n=p.cell(x+dx,z+dz);
            int delta=n.y()-y;
            if(delta==0)continue;
            if(n.water()||n.span()||n.quay()||n.spur())return;
            relief=Math.max(relief,Math.abs(delta));
            if(delta>0)high|=ADJACENT[i];else low|=ADJACENT[i];
        }
        if((high!=0&&low!=0)||relief>1){
            if(CliffFace.lay(p,here,x,z,source))return;
            if(low>0&&low<15)
                p.set(x,y,z,FACES.get(source).get().defaultBlockState().setValue(CUT,COURSES+low));
            return;
        }
        if(high==15||low==15||(high==0&&low==0))return;
        int code=high!=0?15-high:14+low;
        p.set(x,y+(high!=0?1:0),z,FACES.get(source).get().defaultBlockState().setValue(CUT,code));
    }

    // Regular shoulders continue right up to the paving. The test is
    // deliberately local, so a road through two tile indices gets one pass.
    static void shoulders(Painter p){
        var sites=Atlas.tile(p.x0,p.z0).banks;
        for(int i=0;i<256;i++){
            var c=p.cells[i];
            if(c.reserved()||c.road()||c.water()||c.span()||c.quay()||c.spur())continue;
            int x=p.x0+(i&15),z=p.z0+(i>>4);
            if(c.route()>=0&&c.dist()<=68){
                bank(p,x,z,c);
                continue;
            }
            // Carry exposed mountain faces across the skyline. Restrict
            // the extra pass to hard rock. The halo is shared with the
            // outcrop pass and no neighbouring chunk is read or written.
            if(c.y()>=86&&CliffFace.mineral(p.localState(x,c.y(),z).getBlock())){
                bank(p,x,z,c);
                continue;
            }
            // Continue the bevel beyond the road corridor, across the
            // hillside behind a ruin. The site index extends to 192 m.
            for(int n=0;n<sites.size();n++){
                var site=sites.get(n);
                int dx=x-site.x(),dz=z-site.z();
                if(dx*dx+dz*dz<137*137){
                    bank(p,x,z,c);
                    break;
                }
            }
        }
    }
    // Small settlements have neither the paved district mask nor a wall.
    // Finish only the exposed natural verge between fields, never a door,
    // crop, path, orchard trunk, jetty or the floor of an outbuilding.
    static void pasture(Painter p,Routes.Town town){
        for(int i=0;i<256;i++){
            var c=p.cells[i];
            if(c.water()||c.road()||c.spur()||c.span()||c.quay()||c.dist()<4.6)continue;
            if(!c.reserved()&&c.route()>=0&&c.dist()<=68)continue;
            int x=p.x0+(i&15),z=p.z0+(i>>4);
            int d=Math.max(Math.abs(x-town.x()),Math.abs(z-town.z()));
            if(d>183||d<10||d>98&&c.reserved())continue;
            Block top=p.localState(x,c.y(),z).getBlock();
            if(top==GRASS_BLOCK||top==PODZOL||top==SNOW_BLOCK||top==CALCITE||
                    top==RED_SANDSTONE||top==ORANGE_TERRACOTTA||top==TERRACOTTA||
                    d>98&&(top==STONE||top==TUFF||top==ANDESITE||top==SAND||
                       c.y()>=86&&c.dist()>=9&&(top==COBBLED_DEEPSLATE||top==MOSS_BLOCK||top==GRAVEL||top==CLAY)))
                bank(p,x,z,c);
        }
    }
    static void banks(Painter p,CityPlan city){
        int tx=city.t.x(),tz=city.t.z();
        for(int i=0;i<256;i++){
            int x=p.x0+(i&15),z=p.z0+(i>>4);
            var cell=p.cells[i];
            if(cell.water()||cell.spur()||cell.span()||cell.quay()||cell.road())continue;
            int dx=x-tx,dz=z-tz;
            if(city.streets.verge(dx,dz)||city.reserved(dx,dz)&&EstateGrounds.verge(city,dx,dz)){
                bank(p,x,z,cell);
                continue;
            }
            if(!cell.reserved()&&cell.route()>=0&&cell.dist()<=68)continue;
            double outside=city.wall(dx,dz);
            if(outside>=3&&outside<140)bank(p,x,z,cell);
        }
    }

    // NW, NE, SE, SW, matching the four faces of the baked triangle fan.
    static double corner(int code,int i){
        if(code>COURSES){
            int mask=code-COURSES;
            // When only one corner is uphill or downhill the other
            // diagonal crosses the half-height contour, not the base.
            // A slope then reads as a plane instead of a fan of spikes.
            int count=Integer.bitCount(mask);
            if(count==1||count==3){
                int tip=count==1?mask:15-mask;
                if((tip&(5<<(i&1)))==0)return .5;
            }
            return (mask&(1<<i))==0?1:0;
        }
        return (code<=14||code>28&&code<=93?.5:1)-(DIGITS[code]/WEIGHT[i]%3)*.25;
    }
    static double heightAt(int code,double x,double z){
        double nw=corner(code,0),ne=corner(code,1),se=corner(code,2),sw=corner(code,3);
        double centre=(nw+ne+se+sw)/4;
        if(z<=x&&z<=1-x)return nw*(1-x-z)+ne*(x-z)+centre*(2*z);
        if(x<=z&&x<=1-z)return nw*(1-x-z)+sw*(z-x)+centre*(2*x);
        if(x>=z)return ne*(x-z)+se*(x+z-1)+centre*(2-2*x);
        return sw*(z-x)+se*(x+z-1)+centre*(2-2*z);
    }
    // Upper envelope of a four-by-four walking mesh. Neighbouring samples
    // differ by at most a quarter of a block; no jump or tick is required.
    static {
        for(int k=1;k<=COUNT;k++){
            VoxelShape result=Shapes.empty();
            for(int i=0;i<4;i++)for(int j=0;j<4;j++){
                double high=0;
                for(int v=0;v<2;v++)for(int u=0;u<2;u++)
                    high=Math.max(high,heightAt(k,(i+u)*.25,(j+v)*.25));
                if(high>0)result=Shapes.or(result,box(i*4,0,j*4,i*4+4,16*high,j*4+4));
            }
            SHAPES[k]=result.optimize();
        }
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(CUT);}
    @Override public VoxelShape getShape(BlockState s,BlockGetter level,BlockPos pos,CollisionContext ctx){
        return SHAPES[s.getValue(CUT)];
    }
    static int code(BlockState s){return s.getValue(CUT);}
    @Override public float getShadeBrightness(BlockState s,BlockGetter level,BlockPos pos){return 1f;}
    @Override public boolean isRandomlyTicking(BlockState state){return false;}
}
