package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

// Coordinates are global. Each worker can write to exactly one chunk.
final class Painter {
    final int x0,z0;
    private final ChunkAccess chunk;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    final Atlas.Cell[] cells = new Atlas.Cell[256];
    private Painter target;
    private CityPlan orientation;
    private net.minecraft.world.level.block.Rotation rotation;
    // A rotated 16x16 block view is still exactly one chunk. Rotating the
    // state as well as the location preserves stairs, doors, and connections.
    private Painter(Painter target,CityPlan city){
        this.target=target;this.orientation=city;chunk=target.chunk;
        rotation=net.minecraft.world.level.block.Rotation.values()[city.turn];
        int x=city.t.x(),z=city.t.z(),dx=target.x0-x,dz=target.z0-z;
        x0=x+Math.min(city.ux(dx,dz),city.ux(dx+15,dz+15));
        z0=z+Math.min(city.uz(dx,dz),city.uz(dx+15,dz+15));
    }
    Painter facing(CityPlan city){return city.turn==0?this:new Painter(this,city);}
    Painter(ChunkAccess chunk) {
        this.chunk = chunk;
        x0 = chunk.getPos().getMinBlockX();
        z0 = chunk.getPos().getMinBlockZ();
        for (int n=0;n<256;n++) cells[n]=Atlas.at(x0+(n&15),z0+(n>>4));
    }
    // Only the one-cell halo is shared by all edge profiles. Keep it local
    // to this chunk and avoid surveying the same outer column eight times.
    private Atlas.Cell[] halo;
    Atlas.Cell cell(int x,int z) {
        if(target!=null){
            var t=orientation.t;
            return target.cell(t.x()+orientation.rx(x-t.x(),z-t.z()),t.z()+orientation.rz(x-t.x(),z-t.z()));
        }
        int u=x-x0,v=z-z0;
        if (((u|v)&~15)!=0){
            if(u< -1||v< -1||u>16||v>16)return Atlas.at(x,z);
            if(halo==null)halo=new Atlas.Cell[68];
            int k=v==-1?u+1:v==16?u+19:u==-1?36+v:52+v;
            var n=halo[k];
            return n!=null?n:(halo[k]=Atlas.at(x,z));
        }
        return cells[(x&15) | ((z&15)<<4)];
    }
    int ground(int x,int z){ return cell(x,z).y(); }
    // Terrain finishing only reads the column owned by this world chunk.
    BlockState localState(int x,int y,int z){
        if(target!=null||((x-x0|z-z0)&~15)!=0)throw new IllegalArgumentException("non-local terrain read");
        return chunk.getBlockState(pos.set(x,y,z));
    }
    boolean intersects(int x1,int z1,int x2,int z2) {
        return Math.max(x1,x2)>=x0 && Math.min(x1,x2)<x0+16 &&
               Math.max(z1,z2)>=z0 && Math.min(z1,z2)<z0+16;
    }
    void set(int x,int y,int z,Block b){ set(x,y,z,b.defaultBlockState()); }
    void set(int x,int y,int z,BlockState s) {
        if (((x-x0 | z-z0) & ~15)==0 && y>=-64 && y<512){
            if(target!=null){
                var t=orientation.t;
                target.set(t.x()+orientation.rx(x-t.x(),z-t.z()),y,t.z()+orientation.rz(x-t.x(),z-t.z()),s.rotate(rotation));
                return;
            }
            var old=chunk.setBlockState(pos.set(x,y,z),s,false);
            // ProtoChunks are generated without a Level. Install the inventory,
            // bed or lectern at its final position before LevelChunk promotion.
            if(old!=null&&old.hasBlockEntity()&&!old.is(s.getBlock()))chunk.removeBlockEntity(pos);
            if(s.hasBlockEntity()&&s.getBlock() instanceof EntityBlock block){
                var entity=block.newBlockEntity(pos.immutable(),s);
                if(entity!=null)chunk.setBlockEntity(entity);
            }
        }
    }
    void box(int x,int y,int z,int i,int j,int k,Block b){ box(x,y,z,i,j,k,b.defaultBlockState()); }
    void box(int x,int y,int z,int i,int j,int k,BlockState s) {
        int X=Math.min(x0+15,Math.max(x,i)), Y=Math.min(511,Math.max(y,j)), Z=Math.min(z0+15,Math.max(z,k));
        for (int a=Math.max(x0,Math.min(x,i));a<=X;a++)
            for (int b=Math.max(z0,Math.min(z,k));b<=Z;b++)
                for(int h=Math.max(-64,Math.min(y,j));h<=Y;h++) set(a,h,b,s);
    }
    // Populate a wall sign on the unrotated road pass. During protochunk
    // generation SignBlockEntity.setText would notify a non-existent level.
    void roadSign(int x,int y,int z,BlockState state,net.minecraft.nbt.CompoundTag data){
        if(((x-x0|z-z0)&~15)!=0)return;
        if(target!=null)throw new IllegalStateException("rotated road sign");
        set(x,y,z,state);
        if(!(chunk.getBlockEntity(pos.set(x,y,z)) instanceof net.minecraft.world.level.block.entity.SignBlockEntity sign))
            throw new IllegalStateException("missing sign at "+x+","+y+","+z);
        sign.load(data);
    }

    void solid(int x,int lo,int hi,int z,Block b) {
        var state=b.defaultBlockState();
        for(int y=lo;y<=hi;) {
            var section=chunk.getSection(chunk.getSectionIndex(y));
            int end=Math.min(hi,y|15);
            do {section.setBlockState(x&15,y&15,z&15,state,false);} while (++y<=end);
        }
    }

    // Only the unrotated terrain pass can stock a barrel. Refuse an existing
    // container, even an empty one. There is no load-time or use-time refill.
    boolean stockBarrel(BlockPos at,net.minecraft.core.Direction front,net.minecraft.world.item.ItemStack... cargo){
        return stockBarrel(at,front,null,cargo);
    }
    boolean stockBarrel(BlockPos at,net.minecraft.core.Direction front,String seal,net.minecraft.world.item.ItemStack... cargo){
        int x=at.getX(),y=at.getY(),z=at.getZ();
        if(target!=null||!intersects(x,z,x,z)||!localState(x,y,z).isAir()||chunk.getBlockEntity(at)!=null)return false;
        var barrel=net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState().setValue(
                net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING,front);
        set(x,y,z,barrel);
        if(!(chunk.getBlockEntity(at) instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity box))
            throw new IllegalStateException("generated barrel missing at "+at);
        if(seal!=null)box.getPersistentData().putLong(seal,at.asLong());
        for(int i=0;i<cargo.length;i++)box.setItem(i,cargo[i]);
        return true;
    }
}
