package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.*;

/** Four half-step flights around a masonry spine. Everything, including
 * both wax seals and the approach, is in one new chunk, off the old road. */
final class CapeBeacon {
    private CapeBeacon(){}
    static final int X=5504,Z=15504,Y=84;
    static final BlockPos DESK=new BlockPos(X+9,Y,Z+2),NOTICE=DESK.above();
    static final BlockPos ENTRY=new BlockPos(X+4,73,Z+8);
    private static final String KEY="crownatlas:cape_beacon_v1",TEXT="journey.crownatlas.beacon.";
    static boolean clearance(int x,int z){
        return x>=X-6&&x<=X+21&&z>=Z-6&&z<=Z+8;
    }
    static boolean inside(int x,int y,int z){
        if(x<X||x>X+15||z<Z||z>Z+8||y<69||y>99)return false;
        return y<=86||x>=X+2&&x<=X+12&&z<=Z+7;
    }
    // Local coordinates, twice the foot height. The upper west landing
    // crosses the first flight with twelve blocks between walking surfaces.
    static int step(int u,int v){
        if(u<2||u>13||v<1||v>8)return 0;
        if(u<=3)return 144+min(4,8-v);
        if(v<=2)return 148+min(8,u-3);
        if(v==8)return 0;
        if(u>=12)return 156+min(4,v-2);
        return v>=6?160+12-u:0;
    }
    static boolean gallery(int u,int v){
        return u>=1&&u<=14&&v>=1&&(v<=5||v<=7&&u<=3);
    }
    static void paint(Painter p){
        if(p.x0==X&&p.z0==Z)new Tower(p).build();
    }
    private static final class Tower {
        private final Painter p;
        Tower(Painter p){this.p=p;}
        void at(int u,int y,int v,Block b){p.set(X+u,y,Z+v,b);}
        void post(int u,int v,int bottom,int top,Block b){
            if(bottom<=top)p.box(X+u,bottom,Z+v,X+u,top,Z+v,b);
        }
        void beam(int u,int y,int v,int end,Block b){
            p.box(X+u,y,Z+v,X+end,y,Z+v,b.defaultBlockState().setValue(AXIS,Direction.Axis.X));
        }
        void rail(int u,int y,int v,boolean along){
            p.set(X+u,y,Z+v,DARK_OAK_FENCE.defaultBlockState().setValue(EAST,along).setValue(WEST,along)
                    .setValue(NORTH,!along).setValue(SOUTH,!along));
        }
        void board(BlockPos pos,String title,String subtitle,String first,String second){
            var panel=RoadBoard.panel(Component.translatableWithFallback(TEXT+title,first),
                    Component.translatableWithFallback(TEXT+subtitle,second),Component.empty());
            var data=panel.getCompound("ForgeData");
            data.putLong(KEY,pos.asLong());panel.put("ForgeData",data);
            p.roadSign(pos.getX(),pos.getY(),pos.getZ(),
                    SPRUCE_WALL_SIGN.defaultBlockState().setValue(HORIZONTAL_FACING,Direction.SOUTH),panel);
        }
        void build(){
            for(int u=0;u<=15;u++)for(int v=0;v<=8;v++){
                int ground=p.cell(X+u,Z+v).bed();
                post(u,v,ground+1,99,AIR);
                int h=step(u,v);
                if(h>0){
                    int y=h/2;
                    if(h<=156)post(u,v,ground,y-2,SANDSTONE);
                    else if((u==4||u==8||u==11||u==13)&&v>=6)post(u,v,ground,y-2,SPRUCE_LOG);
                    at(u,y-1,v,h<=156?CUT_SANDSTONE:SPRUCE_PLANKS);
                    if((h&1)!=0)at(u,y,v,h<=156?SMOOTH_SANDSTONE_SLAB:SPRUCE_SLAB);
                }
                // Solid inner cheeks take the load of the gallery.
                if(u>=4&&u<=11&&v>=3&&v<=5){
                    post(u,v,ground,76,CUT_SANDSTONE);
                    post(u,v,77,82,(u==4||u==11||u==8)?STRIPPED_SPRUCE_LOG:SMOOTH_SANDSTONE);
                }
                if(gallery(u,v)||v==0||v==5||v==8&&u<=3||u==0||u==15&&v<=5)
                    at(u,83,v,u==0||u==15||v==0||v==5?DARK_OAK_PLANKS:SPRUCE_PLANKS);
                if(u==0||u==15&&v<=5||v==0||v==5&&u>=5||v==8&&u<=3){
                    if((u==0||u==15)&&(v==0||v==5&&u==15||v==8))at(u,84,v,STRIPPED_DARK_OAK_LOG);
                    else rail(u,84,v,u!=0&&u!=15);
                }
            }
            // Outer cheeks and the open timber arcade on the sea side.
            for(int v=1;v<=7;v++){
                int lo=(step(2,v)+1)/2,hi=(step(13,v)+1)/2;
                post(1,v,70,lo-1,SMOOTH_SANDSTONE);
                post(14,v,hi-2,hi-1,DARK_OAK_PLANKS);
                if(v==1||v==4||v==7)post(14,v,69,hi-1,STRIPPED_SPRUCE_LOG);
                rail(1,lo,v,false);rail(14,hi,v,false);
            }
            for(int u=2;u<=13;u++){
                int h=(step(u,1)+1)/2;
                post(u,0,70,h-1,u%4==1?CUT_SANDSTONE:SMOOTH_SANDSTONE);
                rail(u,h,0,true);
                if(u<4)continue;
                int rail=(step(u,7)+1)/2;
                post(u,8,rail-2,rail-1,DARK_OAK_PLANKS);
                rail(u,rail,8,true);
                if(u==4||u==8||u==11||u==13){
                    post(u,8,70,rail,STRIPPED_DARK_OAK_LOG);
                    post(u,8,70,72,CUT_SANDSTONE);
                    at(u,rail+1,8,WAXED_WEATHERED_CUT_COPPER);
                }
            }
            for(int u:new int[]{1,14})for(int v:new int[]{0,8}){
                post(u,v,69,u==14&&v==8?81:84,STRIPPED_DARK_OAK_LOG);
                post(u,v,69,73,CHISELED_SANDSTONE);
                int y=u==14&&v==8?82:85;
                at(u,y,v,WAXED_CUT_COPPER);at(u,y+1,v,LANTERN);
            }
            for(int v:new int[]{0,5})beam(0,83,v,15,STRIPPED_DARK_OAK_LOG);
            beam(0,83,8,3,STRIPPED_DARK_OAK_LOG);
            for(int v:new int[]{0,5}){
                post(14,v,79,82,STRIPPED_SPRUCE_LOG);
                post(1,v,74,82,STRIPPED_SPRUCE_LOG);
            }
            // Recessed lamps on the spine guide the turns after dark.
            for(int u:new int[]{4,11})for(int v:new int[]{3,5})
                at(u,u==4?75:80,v,SHROOMLIGHT);
            post(4,7,70,76,STRIPPED_SPRUCE_LOG);
            board(ENTRY,"title","ascend","海岬望哨","登台望海");
            canopy();
            post(9,1,84,87,STRIPPED_SPRUCE_LOG);
            at(9,Y,2,CARTOGRAPHY_TABLE);
            board(NOTICE,"desk","copy","西渡沿岸图","空手右键抄图");
        }
        void canopy(){
            // White and lime swallowtail repeats the colours of the berth.
            for(int u:new int[]{4,10})for(int v:new int[]{1,5}){
                post(u,v,84,87,STRIPPED_DARK_OAK_LOG);
                at(u,84,v,WAXED_WEATHERED_CUT_COPPER);
            }
            for(int v:new int[]{1,5})beam(3,88,v,11,STRIPPED_DARK_OAK_LOG);
            for(int u=2;u<=12;u++)for(int v=0;v<=6;v++){
                int d=max(abs(u-7)-2,abs(v-3));
                if(d==3&&abs(u-7)==5&&abs(v-3)==3)continue;
                at(u,d==3?88:89,v,d==3?WAXED_WEATHERED_CUT_COPPER_SLAB:
                        d==2?WAXED_OXIDIZED_CUT_COPPER:WAXED_CUT_COPPER);
            }
            for(int v=2;v<=4;v++)for(int u=6;u<=8;u++){
                boolean pillar=u!=7&&v!=3;
                post(u,v,90,92,pillar?STRIPPED_DARK_OAK_LOG:SHROOMLIGHT);
                at(u,93,v,WAXED_WEATHERED_CUT_COPPER);
            }
            for(int u=5;u<=9;u++)for(int v=1;v<=5;v++)if(max(abs(u-7),abs(v-3))==2)
                at(u,93,v,WAXED_OXIDIZED_CUT_COPPER_SLAB);
            at(7,94,3,WAXED_CUT_COPPER);
            post(7,3,95,99,DARK_OAK_FENCE);
            for(int i=1;i<=5;i++){
                at(7-i,98,3,i==1?WHITE_WOOL:LIME_WOOL);
                if(i<=3)at(7-i,97,3,WHITE_WOOL);
                if(i<=4)at(7-i,96,3,i==1?WHITE_WOOL:LIME_WOOL);
            }
        }
    }

    static boolean target(BlockPos a){return a.equals(DESK)||a.equals(NOTICE);}
    private static boolean sealed(LevelChunk c,BlockPos a){
        return c.getBlockState(a).is(SPRUCE_WALL_SIGN)&&
                c.getBlockEntity(a,LevelChunk.EntityCreationType.CHECK) instanceof SignBlockEntity sign&&
                sign.isWaxed()&&sign.saveWithoutMetadata().getCompound("ForgeData").getLong(KEY)==a.asLong();
    }
    // Only the newly generated site carries these seals. No retrofitting or
    // charter restrictions in a pre-existing player's build on the same hill.
    static boolean protectedSite(ServerLevel level){
        var c=level.getChunkSource().getChunkNow(X>>4,Z>>4);
        return c!=null&&(sealed(c,ENTRY)||sealed(c,NOTICE));
    }
    static void copy(PlayerInteractEvent.RightClickBlock event,ServerPlayer p){
        var l=p.serverLevel();
        var a=event.getPos();
        if(event.getLevel()!=l||l.dimension()!=Level.OVERWORLD||!(l.getChunkSource().getGenerator() instanceof MapGenerator)||
                p.getEyePosition().distanceToSqr(Vec3.atCenterOf(a))>25||!l.isPositionEntityTicking(a))return;
        var c=l.getChunkSource().getChunkNow(X>>4,Z>>4);
        if(c==null||!sealed(c,NOTICE)||!c.getBlockState(DESK).is(CARTOGRAPHY_TABLE))return;
        event.setCanceled(true);event.setCancellationResult(InteractionResult.SUCCESS);
        if(event.getHand()!=InteractionHand.MAIN_HAND||!p.isAlive()||p.isSpectator()||
                p.isPassenger()||p.isVehicle()||p.isSleeping()||!p.onGround()||abs(p.getY()-Y)>.05||
                !gallery(p.getBlockX()-X,p.getBlockZ()-Z)||!StoneFerry.reachable(p,a))return;
        String key="hand";
        if(p.getMainHandItem().isEmpty()){
            int count=VoyageBook.get(l).copyCapeChart(p.getUUID());
            if(count>0)SurveyWalk.updateSheets(p);
            key=count>0?"copied":count==0?"known":"unavailable";
        }
        p.displayClientMessage(Component.translatable(TEXT+key),true);
    }
}
