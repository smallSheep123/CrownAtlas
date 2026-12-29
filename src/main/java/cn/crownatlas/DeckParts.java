package cn.crownatlas;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.entity.PartEntity;

import static java.lang.Math.*;

/** Real collision shapes on a single multipart ship, no invisible mobs or
 * terrain writes. PartEntity objects are never ticked or saved as entities.
 * Keep a fixed, paired client/server ID layout even with an open gangway. */
final class DeckParts {
    private static final class Piece extends PartEntity<Windship> {
        private boolean enabled;
        Piece(Windship ship){super(ship);}
        @Override public boolean canBeCollidedWith(){return enabled&&!getParent().isRemoved();}
        @Override public boolean isPickable(){return false;}
        @Override public boolean is(Entity e){return e==this||e==getParent();}
        @Override protected void defineSynchedData(){}
        @Override protected void readAdditionalSaveData(CompoundTag tag){}
        @Override protected void addAdditionalSaveData(CompoundTag tag){}
        @Override public boolean shouldBeSaved(){return false;}
    }
    // 27 slices, 34 gunwale segments, 16 tapered segments, two end caps,
    // two masts, wheel, helm post and six crates.
    final Piece[] parts=new Piece[89];
    private final DeckFloor floor=new DeckFloor();
    private int cursor;
    private double y;
    private ShipFrame frame;
    DeckParts(Windship ship){
        for(int i=0;i<parts.length;i++)parts[i]=new Piece(ship);
    }
    void ids(int vessel){
        for(int i=0;i<parts.length;i++)parts[i].setId(vessel+i+1);
    }
    private void box(boolean active,double x1,double h1,double z1,double x2,double h2,double z2){
        Piece part=parts[cursor++];
        part.enabled=active;
        part.setPos((x1+x2)*.5,y+h1,(z1+z2)*.5);
        part.setBoundingBox(new AABB(x1,y+h1,z1,x2,y+h2,z2));
    }
    private void upright(boolean active,double u,double v,double dx,double dz,double top){
        double x=frame.wx(u,v),z=frame.wz(u,v);
        double ex=abs(frame.c())*dx+abs(frame.s())*dz;
        double ez=abs(frame.s())*dx+abs(frame.c())*dz;
        box(active,x-ex,0,z-ez,x+ex,top,z+ez);
    }
    private void helm(HelmShape shape){
        upright(true,0,shape.v(),shape.halfWidth(),shape.halfDepth(),shape.height());
    }
    boolean touchesFloor(double x,double y,double z){
        if(frame==null)return false;
        int part=DeckFloor.strip(frame,x,z);
        if(part<0||!parts[part].canBeCollidedWith())return false;
        var b=parts[part].getBoundingBox();
        return DeckFloor.touches(x,y,z,b.maxY,b.minX,b.minZ,b.maxX,b.maxZ);
    }
    void place(ShipFrame frame,double y,int openSide,int cargo){
        this.frame=frame;
        this.y=y;
        cursor=0;
        for(int i=-DeckFloor.RADIUS;i<=DeckFloor.RADIUS;i++){
            boolean solid=floor.slice(frame,i);
            box(solid,floor.minX,-4.85,floor.minZ,floor.maxX,0,floor.maxZ);
        }
        for(int side=-1;side<=1;side+=2){
            for(int j=-8;j<=8;j++)
                upright(side!=openSide||abs(j)>1,side*4.38,j,.12,.505,1.08);
            for(int j=9;j<=12;j++)for(int end=-1;end<=1;end+=2)
                upright(true,side*(12.38-j),j*end,.18,.51,1.08);
            upright(true,0,side*12.39,.5,.11,1.08);
        }
        upright(true,0,5,.34,.34,14);
        upright(true,0,-5,.34,.34,15);
        // The wheel turns at z=-8.08. Only its solid centre blocks the
        // aisle. The handles and their swept arc are not a solid box.
        // Keep the oak post on its own footprint at the front of the wheel.
        helm(HelmShape.WHEEL);
        helm(HelmShape.POST);
        for(int i=0;i<6;i++)
            upright(i<cargo,ShipFrame.crateX(i),ShipFrame.crateZ(i),.49,.49,1);
        if(cursor!=parts.length)throw new AssertionError("ship part count");
    }
}
