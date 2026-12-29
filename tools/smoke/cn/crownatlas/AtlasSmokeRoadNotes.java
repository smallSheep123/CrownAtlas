package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** Optional server and client probes. Each view key uses the unshifted
 * original marker, mile_X_Z, even when the two panels straddle a chunk. */
final class AtlasSmokeRoadNotes {
    private AtlasSmokeRoadNotes(){}
    private static void expect(boolean ok,String why){
        if(!ok)throw new IllegalStateException("road notice "+why);
    }

    private static RoadNotes.Board lookup(String name){
        String[] k=name.split("_");
        expect(k.length==3,name);
        int x=Integer.parseInt(k[1]),z=Integer.parseInt(k[2]);
        for(var m:Atlas.tile(x,z).markers)if(m.x()==x&&m.z()==z){
            var b=Atlas.graph.notes.at(m);
            if(b!=null)return b;
        }
        throw new IllegalStateException("unknown road notice "+name);
    }
    private static void inspect(SignBlockEntity entity,RoadNotes.Destination town,boolean left){
        var text=entity.getFrontText();
        expect(entity.isWaxed()&&text.hasGlowingText()&&text.getColor()==DyeColor.WHITE,"colour, glow or wax");
        for(boolean filtered:new boolean[]{false,true}){
            for(int i=0;i<4;i++){
                String expected=i==1?town.line(left):i==2?town.length():i==3?town.coords():"";
                String actual=text.getMessage(i,filtered).getString();
                expect(expected.equals(actual),"line "+i+" got '"+actual+"', expected '"+expected+"'");
            }
        }
    }

    static void verify(ServerLevel level,String name){
        if(!name.startsWith("mile_"))return;
        var b=lookup(name);int y=b.ground();
        var m=b.marker();
        for(int u:new int[]{-1,1}){
            var pos=new BlockPos(b.x(u,0),y+2,b.z(u,0));
            level.getChunk(pos.getX()>>4,pos.getZ()>>4);
            var state=level.getBlockState(pos);
            expect(state.is(m.type()==Routes.KING?DARK_OAK_WALL_SIGN:SPRUCE_WALL_SIGN),"missing sign "+pos);
            var d=state.getValue(HORIZONTAL_FACING);
            expect(d.getStepX()==Routes.DX[m.dir()]&&d.getStepZ()==Routes.DZ[m.dir()],"orientation "+pos);
            expect(state.canSurvive(level,pos),"support "+pos);
            var entity=level.getBlockEntity(pos);
            expect(entity instanceof SignBlockEntity,"missing block entity "+pos);
            var sign=(SignBlockEntity)entity;
            inspect(sign,u<0?b.left():b.right(),u<0);
            var copy=new SignBlockEntity(pos,state);
            copy.load(sign.saveWithoutMetadata());
            inspect(copy,u<0?b.left():b.right(),u<0);
        }
        var lamp=new BlockPos(m.x(),y+3,m.z());
        var light=level.getBlockState(lamp);
        expect(light.is(LANTERN)&&light.canSurvive(level,lamp),"unsupported lamp "+lamp);
        System.out.println("[ATLAS] ROAD_NOTE "+name+" "+b.left().line(true)+" "+b.left().length()+" | "+
                b.right().line(false)+" "+b.right().length());
    }

    static void width(String name){
        if(!name.startsWith("mile_"))return;
        var b=lookup(name);var mc=Minecraft.getInstance();int max=0;
        for(int u:new int[]{-1,1}){
            var pos=new BlockPos(b.x(u,0),b.ground()+2,b.z(u,0));
            var entity=mc.level.getBlockEntity(pos);
            expect(entity instanceof SignBlockEntity,"absent on client "+pos);
            var sign=(SignBlockEntity)entity;
            inspect(sign,u<0?b.left():b.right(),u<0);
            for(int i=0;i<4;i++){
                int w=mc.font.width(sign.getFrontText().getMessage(i,false));
                expect(w<=sign.getMaxTextLineWidth(),"clipped text "+pos+" "+w);
                max=Math.max(max,w);
            }
        }
        System.out.println("[ATLAS] ROAD_NOTE_WIDTH "+name+" widest="+max);
    }
}
