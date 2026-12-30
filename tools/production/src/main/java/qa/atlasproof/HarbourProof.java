package qa.atlasproof;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;

import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Independent 0.6.3 reference points. Inspect blocks and collision shapes
 * loaded by Forge from the shipped map. No map classes or test teleports. */
final class HarbourProof {
    private record Port(String name,int x,int z,int ux,int uz,int vx,int vz){
        BlockPos at(int u,int y,int v){
            return new BlockPos(x+u*ux+v*vx,y,z+u*uz+v*vz);
        }
    }
    private static final Port[] PORTS={
        new Port("白帆港",2170,38,0,-1,1,0),
        new Port("寒钟港",4990,-3297,-1,0,0,1),
        new Port("琥珀津",9520,-470,0,1,-1,0),
        new Port("南汐湾",6580,2517,1,0,0,-1),
        new Port("霜帆城",-8872,-14075,-1,0,0,-1),
        new Port("北岬城",3644,-11538,1,0,0,-1),
        new Port("盐崖城",-16369,11773,1,0,0,1),
        new Port("双桅城",-12305,11776,-1,0,0,1),
        new Port("琥珀城",-9681,13143,1,0,0,1)
    };
    private final Port port;
    private final ServerLevel world;
    private double maxStep;
    private int samples;

    private HarbourProof(ServerLevel world,Port port){
        this.world=world;
        this.port=port;
    }

    static void inspect(ServerLevel world,int id){
        new HarbourProof(world,PORTS[id]).run(id);
    }

    private void run(int id){
        var out=Direction.fromDelta(port.vx,0,port.vz);
        sign(-4,163,out.getOpposite(),port.name,id%2==0?"商船泊位 →":"← 商船泊位");
        sign(-12,171,out.getOpposite(),"登船跳板","暂不开航");
        sign(-17,180,out,port.name,id<4?"镜潮内海":id<6?"北岸":"南岸");
        var post=port.at(-12,66,172);
        expect(post,STRIPPED_SPRUCE_LOG);
        expect(post.above(2),LANTERN);
        check(world.getBlockEntity(post)==null,"old boat dispenser at "+post);

        // Walk the real height transition onto the lower pier, then each
        // of three boarding lanes per vessel, in both directions.
        path(67,66,0,148,0,169);
        for(int offset=-1;offset<=1;offset++){
            int cog=186+offset, cutter=179+offset;
            expect(port.at(-31,66,cog),SPRUCE_STAIRS);
            expect(port.at(-32,66,cog),STRIPPED_SPRUCE_LOG);
            expect(port.at(33,66,cutter),SPRUCE_STAIRS);
            expect(port.at(34,66,cutter),STRIPPED_SPRUCE_LOG);
            path(66,67,0,169,-27,169,-27,cog,-36,cog);
            path(66,67,0,169,29,169,29,cutter,37,cutter);
        }
        expect(port.at(-36,66,186),STRIPPED_OAK_LOG);
        expect(port.at(37,66,179),OAK_PLANKS);
        if(id==0){
            path(67,67,-36,186,-36,197,-39,202);
            expect(new BlockPos(2372,66,77),OAK_PLANKS);
        }
        int count=channel();
        check(count==2401,"incomplete water survey");
        System.out.println("ATLAS_PROOF port="+id+" passed lanes=6 channel="+count+
                " signs=3 skiffs=0 samples="+samples+" step="+maxStep+
                " deck="+port.at(-36,66,186)+" cutter="+port.at(37,66,179)+
                (id==0?" bow=2372,66,77":""));
    }

    private void check(boolean ok,String message){
        if(!ok)throw new IllegalStateException(port.name+" "+message);
    }

    private void expect(BlockPos p,Block block){
        var state=world.getBlockState(p);
        check(state.is(block),"expected "+block+" at "+p+", found "+state);
    }

    private void sign(int u,int v,Direction face,String first,String second){
        var p=port.at(u,67,v);
        expect(p,SPRUCE_WALL_SIGN);
        check(world.getBlockState(p).getValue(BlockStateProperties.HORIZONTAL_FACING)==face,
                "wrong sign direction at "+p);
        var entity=world.getBlockEntity(p);
        check(entity instanceof SignBlockEntity,"missing sign data at "+p);
        var sign=(SignBlockEntity)entity;
        var text=sign.getFrontText();
        String a=text.getMessage(1,false).getString(), b=text.getMessage(2,false).getString();
        check(sign.isWaxed()&&text.hasGlowingText()&&first.equals(a)&&second.equals(b),
                "bad sign at "+p+" ["+a+", "+b+"]");
    }

    private void path(int start,int end,int... uv){
        for(int dir:new int[]{1,-1}){
            int i=dir==1?0:uv.length-2;
            double feet=dir==1?start:end;
            BlockPos a=port.at(uv[i],0,uv[i+1]);
            world.getChunkAt(a);
            check(abs(floorAt(a.getX()+.5,feet,a.getZ()+.5)-feet)<.001,"invalid footing at "+a);
            for(i+=dir*2;i>=0&&i<uv.length;i+=dir*2){
                var b=port.at(uv[i],0,uv[i+1]);
                int dx=b.getX()-a.getX(),dz=b.getZ()-a.getZ();
                int steps=(int)ceil(8*hypot(dx,dz));
                for(int k=1;k<=steps;k++){
                    double x=a.getX()+.5+k*(double)dx/steps,z=a.getZ()+.5+k*(double)dz/steps;
                    int cx=(int)floor(x+signum(dx)*.3)>>4,cz=(int)floor(z+signum(dz)*.3)>>4;
                    if(!world.hasChunk(cx,cz))world.getChunk(cx,cz);
                    feet=floorAt(x,feet,z);
                }
                a=b;
            }
            check(abs(feet-(dir==1?end:start))<.001,"wrong deck height "+feet+" at "+a);
        }
    }

    // The player's 0.6-wide footprint must clear both the current floor and
    // the next one, including the upper tread of each stair.
    private double floorAt(double x,double feet,double z){
        double r=.2999,top=Double.NEGATIVE_INFINITY;
        var sole=new AABB(x-r,feet-.602,z-r,x+r,feet+.602,z+r);
        for(var shape:world.getBlockCollisions(null,sole))
            for(var box:shape.toAabbs())if(box.intersects(sole))top=max(top,box.maxY);
        if(abs(top-feet)>.601)
            throw new IllegalStateException(port.name+" step "+feet+" to "+top+" at "+x+","+z);
        var body=new AABB(x-r,top+.001,z-r,x+r,max(top,feet)+1.799,z+r);
        if(world.getBlockCollisions(null,body).iterator().hasNext()||world.containsAnyLiquid(body))
            throw new IllegalStateException(port.name+" obstructed at "+x+","+top+","+z);
        maxStep=max(maxStep,abs(top-feet));
        samples++;
        return top;
    }

    // Full 33 x 72 approach plus a 5 x 5 pocket next to the landing.
    // Only the current clearance is tested. This is not a ship-mod fit test.
    private int channel(){
        int n=0;
        for(int v=176;v<=247;v++)for(int u=v>=180&&v<=184?-17:-12;u<=20;u++){
            var p=port.at(u,62,v);
            for(int h=0;h<2;h++){
                var water=world.getFluidState(p.above(h));
                if(!water.is(FluidTags.WATER)||!water.isSource())
                    throw new IllegalStateException(port.name+" shallow water at "+p.above(h));
            }
            int x=p.getX(),z=p.getZ();
            var lane=new AABB(x,62,z,x+1,66.25,z+1);
            var air=new AABB(x,64,z,x+1,66.25,z+1);
            if(world.getBlockCollisions(null,lane).iterator().hasNext()||world.containsAnyLiquid(air))
                throw new IllegalStateException(port.name+" obstructed fairway at "+p);
            n++;
        }
        return n;
    }
}
