package cn.crownatlas;

import java.nio.file.Path;
import java.util.EnumSet;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.GoldStable.*;
import static java.lang.Math.*;

/** No world writes. Optional old/built mode reads one isolated QA region
 * directory, checking the same plans against physical blocks, including
 * the sale horse's clearance envelope and the road to Sandstone Ford. */
public final class GoldStableCheck {
    private static void require(boolean value,String reason){
        if(!value)throw new AssertionError(reason);
    }
    private static String material(Piece p){
        return switch(p){
            case FOOT -> "cut_red_sandstone";
            case PLINTH -> "chiseled_red_sandstone";
            case MUD -> "mud_bricks";
            case HALF -> "mud_brick_slab/bottom";
            case CLAY -> "packed_mud";
            case SOIL -> "coarse_dirt";
            case LIME -> "white_terracotta";
            case DARK, BEAM, TIE -> "dark_oak_log";
            case OAK -> "stripped_oak_log";
            case RAIL, PEG -> "oak_fence";
            case SLAT -> "dark_oak_fence";
            case JOIST -> "stripped_spruce_log";
            case BOARD -> "oak_planks";
            case CAP -> "dark_oak_slab/bottom";
            case BENCH -> "spruce_slab/top";
            case HAY -> "hay_block";
            case BIN -> "water_cauldron";
            case ARROWS -> "fletching_table";
            case BUTT -> "target";
            case GOLD -> "yellow_wool";
            case CREAM -> "white_wool";
            case LAMP -> "lantern";
            case EAVE_E,EAVE_W,RAKE_E,RAKE_W,RAKE_N,RAKE_S -> "crownatlas:roof_oak";
            case FOOT_E,FOOT_W,STRAW_E,STRAW_W -> "crownatlas:roof_straw";
            case TILE_S,TILE_N -> "crownatlas:roof_sienna";
        };
    }
    private static int checkPlan(SouthLandingCheck.Saved disk,boolean built){
        Predicate<BlockPos> matches=pos->{
            int x=pos.getX(),y=pos.getY(),z=pos.getZ();
            return disk==null||material(at(x,y,z)).equals(disk.at(x,y,z));
        };
        var pieces=EnumSet.noneOf(Piece.class);
        int n=0;
        for(int x=X-1;x<=X+16;x++)for(int z=Z-1;z<=Z+16;z++)for(int y=LOW-1;y<=HIGH+1;y++){
            var part=at(x,y,z);
            var pos=new BlockPos(x,y,z);
            if(part==null){
                require(!protectedPart(pos,p->true),"guard leaked into air");
                continue;
            }
            n++;pieces.add(part);
            require(x>>4==596&&z>>4==558&&z>=8931&&z<=8940,"outside single lot "+pos);
            var ground=Atlas.at(x,z);
            require(!ground.road()&&!ground.water()&&!ground.span()&&!ground.spur(),"on route "+pos);
            require(!LandCharter.protectedAt(pos),"altered a chartered site "+pos);
            if(disk!=null&&built&&!matches.test(pos))
                throw new AssertionError(pos+" expected "+material(part)+", got "+disk.at(x,y,z));
            require(protectedPart(pos,matches)==built,"guard in wrong world "+pos);
            if(part==Piece.LAMP)require(at(x,y+1,z)==Piece.BEAM||at(x,y+1,z)==Piece.TIE,"suspended in air");
        }
        require(pieces.size()==Piece.values().length&&n>300,"incomplete plan");
        require(at(X+11,84,Z+5)==Piece.ARROWS&&at(X+13,85,Z+5)==Piece.BUTT,"arrow stop");
        require(at(X+4,87,Z+3)==Piece.BEAM&&at(X+8,92,Z+7)==Piece.OAK,"gate or pennant missing");
        var sample=new BlockPos(X+13,85,Z+5);
        for(var missing:new BlockPos[]{sample,new BlockPos(X+4,90,Z+8),new BlockPos(X+1,83,Z+4),new BlockPos(X+4,87,Z+3)})
            require(!protectedPart(sample,p->!missing.equals(p)),"missing marker still protects "+missing);
        var settings=new LandCharter.Setting();
        require(!settings.enabled()&&LandCharter.governed(GameType.SURVIVAL,false)&&
                !LandCharter.governed(GameType.SURVIVAL,true),"survival defaults");
        for(boolean enabled:new boolean[]{true,false}){
            settings.set(enabled);
            settings=new LandCharter.Setting(settings.save(new CompoundTag()));
            require((settings.enabled()&&protectedPart(sample,matches))==(enabled&&built),"toggle or reload");
        }
        return n;
    }
    private record Ground(WestRouteCheck.Saved road,SouthLandingCheck.Saved blocks) {
        double foot(double x,double z,double radius){
            if(z+radius<=Z+3)return road.foot(x,z,radius);
            // A top-down road probe sees the roof and cannot stand beneath it.
            // Read the four blocks of air above the actual sale pads instead.
            for(int i=(int)floor(x-radius);i<ceil(x+radius);i++)
                for(int j=(int)floor(z-radius);j<ceil(z+radius);j++){
                    var soil=blocks.at(i,82,j);
                    require(soil.equals("orange_terracotta")||soil.equals("red_sandstone")||
                            j==Z+1&&(soil.equals("coarse_dirt")||soil.equals("gravel")),"pitch ground "+soil);
                    for(int h=83;h<=86;h++)require(blocks.at(i,h,j).equals("air"),"low beam "+i+","+j);
                }
            return 83;
        }
    }
    // Exact .72 / 3.2 envelope from SaddleYard, plus the path to the driver.
    private static int walk(Ground disk,Vec3 from,Vec3 to,double radius){
        int steps=max(1,(int)ceil(from.distanceTo(to)*8));
        double previous=from.y;
        for(int i=0;i<=steps;i++){
            var p=from.lerp(to,i/(double)steps);
            double feet=disk==null?p.y:disk.foot(p.x,p.z,radius);
            require(abs(feet-previous)<=.6,"blocked slope "+p);
            previous=feet;
            for(int x=(int)floor(p.x-radius);x<ceil(p.x+radius);x++)
                for(int z=(int)floor(p.z-radius);z<ceil(p.z+radius);z++)
                    for(int y=(int)floor(feet);y<feet+3.2;y++)
                        require(at(x,y,z)==null,"blocked yard "+p);
        }
        return steps+1;
    }
    private static void sight(Vec3 from,Vec3 target){
        var end=BlockPos.containing(target);
        for(int i=0;i<300;i++){
            var pos=BlockPos.containing(from.lerp(target,i/300.));
            if(!end.equals(pos))require(at(pos.getX(),pos.getY(),pos.getZ())==null,"sight blocked "+pos);
        }
    }
    private static int measure(Ground disk){
        var stand=CoachMotion.station(123,134);
        var stop=new Vec3(stand.x(),stand.y(),stand.z());
        require(stop.equals(new Vec3(9543.5,83.5,8926.5)),"changed stop "+stop);
        int samples=walk(disk,stop.add(-14,0,0),stop.add(17,0,0),1.2);
        for(var horse:SaddleYard.GOLD_PITCHES){
            if(disk!=null)require(disk.foot(horse.x,horse.z,.72)==horse.y,"horse not on ground");
            var buyer=horse.add(0,.5,-3);
            require(SaddleYard.atPitch(buyer,horse),"out of reach");
            sight(stop.add(0,1.62,0),horse.add(0,1.15,0));
            sight(buyer.add(0,1.62,0),horse.add(0,1.15,0));
            samples+=walk(disk,stop,buyer,.31);
            samples+=walk(disk,buyer,stop.add(0,0,-2.5),.31);
            samples+=walk(disk,horse,new Vec3(9544.5,83.5,8925.7),.72);
            samples+=walk(disk,horse.add(-1.32,0,0),horse.add(1.32,0,0),.31);
        }
        sight(new Vec3(9532.5,85.12,8923.5),SaddleYard.GOLD_PITCHES.get(0).add(0,1.15,0));
        sight(new Vec3(9554.5,85.12,8923.5),new Vec3(X+13.5,85.5,Z+5.5));
        return samples;
    }
    public static void main(String[] args){
        if(args.length!=0&&(args.length!=2||!("old".equals(args[0])||"built".equals(args[0]))))
            throw new IllegalArgumentException("GoldStableCheck [old|built <QA region directory>]");
        Path dir=args.length==0?null:Path.of(args[1]);
        boolean built=dir==null||"built".equals(args[0]);
        var blocks=dir==null?null:new SouthLandingCheck.Saved(dir);
        int n=checkPlan(blocks,built);
        int samples=measure(dir==null?null:new Ground(new WestRouteCheck.Saved(dir),blocks));
        System.out.println("GOLD_STABLE_OK source="+(dir==null?"plan":args[0])+" parts="+n+
                " chunks=1 pitches=3 samples="+samples+" toggle=on/off protected="+built);
    }
}
