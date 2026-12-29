package cn.crownatlas;

import net.minecraft.world.level.block.Block;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.PERSISTENT;
import static cn.crownatlas.VergePlan.Yard.*;

/** The strip between the woods and the footings. Only the short drives have
 * an engineered grade. Outbuildings, verge stones, hedges and old masonry
 * follow the original ground at the column where they actually stand. */
final class RelicVerge {
    private final Painter p;
    private final RelicSite s;
    private final VergePlan g;
    private final Tradition biome;
    private final HousePalette timber;
    private final Block paving,shrub,flower;
    private final int side,wallX,wallZ,wallLength;
    private final SpurSurvey.Sign sign;
    private final int sx,sz;
    static void paint(Painter p,Routes.Place site){
        int x=site.x(),z=site.z();
        if(!p.intersects(x-23,z-23,x+23,z+23))return;
        new RelicVerge(p,site).paint();
    }
    private RelicVerge(Painter p,Routes.Place v){
        this.p=p;
        g=new VergePlan(v);
        s=new RelicSite(p,v.x(),v.z(),v.turn(),v.variant());
        biome=s.tradition();timber=HousePalette.of(biome);
        paving=stone(biome);
        shrub=switch(biome){
            case FROST,IRON->SPRUCE_LEAVES;
            case FIR->BIRCH_LEAVES;
            case MAPLE->s.roll(9,9,3,3)==1?CHERRY_LEAVES:OAK_LEAVES;
            case SAND->ACACIA_LEAVES;
            case RIVER->MANGROVE_LEAVES;
            default->OAK_LEAVES;
        };
        flower=switch(biome){
            case RED->POPPY;
            case SAND,GRAIN->DANDELION;
            case FIR,FROST->LILY_OF_THE_VALLEY;
            case MAPLE->PINK_TULIP;
            case BAY,RIVER->CORNFLOWER;
            case IRON->OXEYE_DAISY;
        };
        side=g.kind==WaysidePlan.Kind.POST?1:g.kind==WaysidePlan.Kind.CHAPEL?-1:
                s.roll(5,3,1,2)==0?-1:1;
        wallX=side*(18+s.roll(11,3,-4,3));
        wallZ=-13+s.roll(2,4,2,8);
        wallLength=12+4*s.roll(7,2,5,3);
        sign=SpurSurvey.of(v);
        int dx=sign.x()-v.x(),dz=sign.z()-v.z();
        sx=g.a*dx+g.b*dz;sz=g.a*dz-g.b*dx;
    }

    /** All long paths, including the side doors on the old abbey and
     * aqueduct, land on the same half-block grid as the public spur. */
    static void drive(RelicSite s,int cx,int cz,int gate,int start,int end,int y,int half){
        VergePlan g=null;
        for(var v:Atlas.tile(cx,cz).places)if(v.x()==cx&&v.z()==cz){
            g=new VergePlan(v);break;
        }
        int to=s.pavedHalf(gate,end);
        int from=2*y;
        Block edge=stone(s.tradition());
        for(int z=max(s.z1,start);z<=min(s.z2,end);z++){
            int level=VergePlan.grade(from,to,start,end,z),height=floorDiv(level,2);
            for(int i=max(s.x1,gate-half);i<=min(s.x2,gate+half);i++){
                Block block=g==null?s.earth(i,z):track(s,g,edge,i,z,abs(i-gate),half);
                s.floor(i,height,z,block);
                if((level&1)!=0)s.put(i,height+1,z,MUD_BRICK_SLAB);
            }
        }
    }
    private static Block stone(Tradition land){
        return switch(land){
            case SAND->CUT_SANDSTONE;
            case BAY,FIR->POLISHED_DIORITE;
            case MAPLE->MUD_BRICKS;
            case RED->BRICKS;
            case FROST,IRON->COBBLED_DEEPSLATE;
            case RIVER->ANDESITE;
            case GRAIN->COBBLESTONE;
        };
    }
    private static Block track(RelicSite s,VergePlan g,Block dressed,int x,int z,int d,int half){
        int n=s.roll(x,55,z,23);
        if(z>=16)return n<3?GRAVEL:n<10?COARSE_DIRT:PACKED_MUD;
        boolean rim=d==half;
        return switch(g.yard){
            case RUIN,GRAVE->rim&&n<13?n<5?MOSSY_COBBLESTONE:CRACKED_STONE_BRICKS:
                    n<4?ANDESITE:n<9?GRAVEL:n<14?COARSE_DIRT:PACKED_MUD;
            case GUARD,SHRINE->rim&&n<17?dressed:n<4?TUFF:n<12?ANDESITE:n<16?COBBLESTONE:STONE_BRICKS;
            case WORK,CAMP->d==1&&n<18?PACKED_MUD:n<3?GRAVEL:n<8?ROOTED_DIRT:COARSE_DIRT;
            case INN->rim&&n<11?dressed:d==1&&n<19?PACKED_MUD:n<4?COBBLESTONE:n<10?GRAVEL:COARSE_DIRT;
        };
    }
    private boolean bySign(int x,int z){
        return sign.mark()!=SpurSurvey.Mark.NONE&&abs(x-sx)<=3&&z>=sz-3&&z<=sz+sign.span()+3;
    }
    private void paint(){
        // Use the surface cells already cached by the painter. No neighbour
        // block queries or writes, even on a diagonal approach at a seam.
        for(int x=max(-23,s.x1);x<=min(23,s.x2);x++)for(int z=max(-23,s.z1);z<=min(23,s.z2);z++){
            if(!g.open(x,z)||bySign(x,z))continue;
            int wx=g.worldX(x,z),wz=g.worldZ(x,z);
            var c=p.cell(wx,wz);
            // A quay flag describes the nearest road, even far inland.
            // The span and water flags identify the actual protected cells.
            if(c.spur()||c.water()||c.span()||c.road())continue;
            if(wx>=157&&wx<=328&&abs(wz)<=22)continue;
            int y=s.ground(x,z);
            double lane=g.lane(x,z);
            int n=s.roll(x,7,z,100);
            if(lane<=2.17||g.service(x,z)){
                s.put(x,y,z,track(s,g,paving,x,z,(int)round(lane),2));
                if(c.grade()>=.5)s.put(x,y+1,z,MUD_BRICK_SLAB);
                continue;
            }
            if(c.dist()<6)continue;
            if(lane<3.75){
                if(n<110-27*lane){
                    s.put(x,y,z,n<12?GRAVEL:COARSE_DIRT);
                    if(c.grade()>=.5&&lane<2.8)s.put(x,y+1,z,MUD_BRICK_SLAB);
                }
                continue;
            }
            boolean bare=c.district()==3||c.district()==6||c.district()==7||c.y()>211;
            if(fixture(x,y,z,n,bare))continue;
            int d=abs(x-wallX);
            if((d<=1&&z>=wallZ-1&&z<=wallZ+wallLength+1)
                    ||(abs(z-wallZ)<=1&&d<=6&&side*(x-wallX)<0)){
                if(boundary(x,y,z,n,d,bare))continue;
            }
            double patch=Relief.noise(641,wx,wz,7)+.36*Relief.noise(552,wx,wz,3);
            Block nativeSoil=null;
            if(feather(c,x,z,wx,wz)){
                Block skin=Surface.skin(c,wx,wz,false);
                if(skin==PODZOL||skin==COARSE_DIRT||skin==RED_SANDSTONE||
                    skin==TERRACOTTA||skin==ORANGE_TERRACOTTA)nativeSoil=skin;
            }
            field(x,y,z,n,patch,bare,nativeSoil);
        }
    }
    private boolean boundary(int x,int y,int z,int n,int d,boolean bare){
        int t=z-wallZ;
        if(z>11&&abs(x-g.slope*z)<5)return false;
        if(g.old){
            // A broken return, not a complete perimeter. One side is still
            // two or three courses high. Beyond the breach only the toe is left.
            if(t>5&&t<10)return false;
            if(d==0&&t>=0&&t<=wallLength||t==0&&d>0){
                int span=t==0?d:t;
                int h=span==0?3:span<=3?2:span<6||span>=wallLength-2?1:0;
                if(n<12)h=max(0,h-1);
                s.column(x,z,y,y+h,bare?TUFF:n<31?MOSSY_STONE_BRICKS:n<57?CRACKED_STONE_BRICKS:paving);
                if(n>=38)s.put(x,y+h+1,z,bare?ANDESITE_SLAB:n<69?MOSSY_COBBLESTONE_SLAB:STONE_BRICK_SLAB);
                return true;
            }
            if(n<50){
                s.put(x,y,z,bare?TUFF:n<24?MOSS_BLOCK:GRAVEL);
                if(n<12)s.put(x,y+1,z,bare?ANDESITE_SLAB:MOSSY_STONE_BRICK_SLAB);
                else if(n<23&&!bare)leaf(x,y+1,z);
                return true;
            }
        }else if(g.yard==SHRINE||g.yard==INN&&biome==Tradition.BAY){
            if(!bare&&d==0&&t>=0&&t<=wallLength&&abs(t-7)>1){
                s.put(x,y,z,ROOTED_DIRT);leaf(x,y+1,z);
                if(t%5==0)leaf(x,y+2,z);
                return true;
            }
        }else if(d==0&&t>=0&&t<=wallLength&&abs(t-6)>1){
            boolean end=t%4==0;
            s.put(x,y,z,n<36?GRAVEL:COARSE_DIRT);
            if(end){
                s.put(x,y+1,z,timber.log);
                s.put(x,y+2,z,n<20?paving:timber.slab);
            }else s.rail(x,y+1,z,SPRUCE_FENCE,false);
            return true;
        }
        return false;
    }
    // Work left in the open belongs to a particular building, away from the
    // through gate. Each short stack has its own sill on the local slope.
    private boolean fixture(int x,int y,int z,int n,boolean bare){
        switch(g.kind){
            case POST->{
                if(x>=11&&x<=15&&z>=-5&&z<=3){
                    s.put(x,y,z,n<30?PACKED_MUD:n<55?GRAVEL:COARSE_DIRT);
                    if(x==15&&(z==-5||z==-1||z==3)){
                        s.column(x,z,y+1,y+2,timber.log);
                        s.put(x,y+3,z,z==3?LANTERN:timber.slab);
                    }else if(x==15)s.rail(x,y+1,z,SPRUCE_FENCE,false);
                    else if(x>=13&&z<=-3){
                        s.column(x,z,y+1,y+(x==14&&z==-4?3:n<65?2:1),HAY_BLOCK);
                    }else if(x==14&&z>=1)s.put(x,y+1,z,z==1?COMPOSTER:BARREL);
                    return true;
                }
            }
            case CHAPEL->{
                if(x< -5&&x>=-13&&z>=7&&z<=12&&x%3==0&&z%4!=2){
                    int k=floorMod(z,4);
                    if(k==3){s.column(x,z,y,y+1,paving);s.put(x,y+2,z,STONE_BRICK_SLAB);}
                    else if(k==0)s.put(x,y+1,z,SMOOTH_STONE_SLAB);
                    else if(!bare){s.put(x,y,z,ROOTED_DIRT);s.put(x,y+1,z,flower);}
                    return true;
                }
            }
            case SAWMILL->{
                if(x>=7&&x<=13&&z>=8&&z<=10){
                    s.put(x,y,z,n<28?PODZOL:COARSE_DIRT);
                    if(x!=7&&x!=13||z==9)
                        s.box(x,y+1,z,x,y+(z==9?3:x>8&&x<12?2:1),z,s.aligned(timber.log,true));
                    return true;
                }
            }
            case ABBEY,CAIRN,WELL,FLOOD,CRYPT,RUINS,FORT,ARCADE->{
                int u=abs(x);
                if(u>=9&&u<=16&&u%3==0&&z>=13&&z<=16&&n>16){
                    s.put(x,y,z,bare?TUFF:n<54?MOSS_BLOCK:GRAVEL);
                    if(z==13)s.put(x,y+1,z,n<62?CRACKED_STONE_BRICKS:MOSSY_COBBLESTONE);
                    else if(z<16)s.put(x,y+1,z,bare?ANDESITE_SLAB:MOSSY_STONE_BRICK_SLAB);
                    return true;
                }
            }
            default->{}
        }
        // Produce, firewood and inspection supplies sit just inside the side
        // wicket. Leave a gap on the axis of the wicket itself.
        int u=side*(wallX-x),v=z-wallZ;
        if(!g.old&&u>=1&&u<=2&&v>0&&v<4){
            s.put(x,y,z,COARSE_DIRT);
            Block item=switch(g.yard){
                case WORK,CAMP->timber.log;
                case INN->HAY_BLOCK;
                case GUARD->v==1?BARREL:timber.planks;
                default->ROOTED_DIRT;
            };
            if(g.yard==SHRINE){
                if(!bare){s.put(x,y,z,item);s.put(x,y+1,z,n<40?flower:AZURE_BLUET);}
            }else{
                s.put(x,y+1,z,item);
                if(u==1&&v==2)s.put(x,y+2,z,g.yard==GUARD?LANTERN:item);
            }
            return true;
        }
        return false;
    }
    private void leaf(int x,int y,int z){s.put(x,y,z,shrub.defaultBlockState().setValue(PERSISTENT,true));}
    // Let the local soil show through the last few metres of the plot.
    // No new plant, tree or boulder. Leave the working yard, ruts, sign,
    // hedge, old wall and service tracks under their existing ownership.
    private static boolean feather(Atlas.Cell c,int x,int z,int wx,int wz){
        int d=max(abs(x),abs(z));
        if(d<20||d>23||c.dist()<8.5||c.quay()||c.bed()<66||
                 c.district()!=2&&c.district()!=7)return false;
        double lobe=Relief.noise(624,wx+.36*wz,wz,9)+.38*Relief.noise(382,wx,wz,4);
        return d+2.65*lobe>21.18;
    }
    private void field(int x,int y,int z,int n,double patch,boolean bare,Block nativeSoil){
        int edge=max(abs(x),abs(z));
        if(bare){
            if(patch>.38&&n<44){
                s.put(x,y,z,n<10?ANDESITE:TUFF);
                if(n<8)s.put(x,y+1,z,ANDESITE_SLAB);
            }else if(biome==Tradition.SAND&&patch<-.24&&n<13){
                s.put(x,y,z,COARSE_DIRT);s.put(x,y+1,z,DEAD_BUSH);
            }else if(nativeSoil!=null)s.put(x,y,z,nativeSoil);
            return;
        }
        if(g.old&&patch<-.31&&n<61){
            s.put(x,y,z,n<12?GRAVEL:n<18?MOSSY_STONE_BRICKS:MOSS_BLOCK);
            if(n<7)s.put(x,y+1,z,MOSSY_COBBLESTONE_SLAB);
            else if(n>19&&n<38)s.put(x,y+1,z,FERN);
        }else if(patch>.54&&edge<22&&n<68){
            s.put(x,y,z,n<34?MOSS_BLOCK:ROOTED_DIRT);
            if(n<32){leaf(x,y+1,z);if(n<7&&patch>.8)leaf(x,y+2,z);}
            else s.put(x,y+1,z,FERN);
        }else if(n<24+18*patch+(g.old?6:0)){
            s.put(x,y,z,nativeSoil==null?GRASS_BLOCK:nativeSoil);
            s.put(x,y+1,z,patch<-.25&&n<6?flower:n<5?FERN:GRASS);
        }else if(nativeSoil!=null)s.put(x,y,z,nativeSoil);
    }
}
