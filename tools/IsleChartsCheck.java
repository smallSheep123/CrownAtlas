package cn.crownatlas;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;

/** The tower copies normal local road sheets. Neither a visit nor a purse reward. */
public final class IsleChartsCheck {
    private static final UUID READER=new UUID(220,159),OTHER=new UUID(221,160);
    private static int checks,loads;
    private static void check(boolean value,String label){
        if(!value)throw new AssertionError(label);
        checks++;
    }
    private static CompoundTag save(VoyageBook v){return v.save(new CompoundTag());}
    private static VoyageBook reload(VoyageBook v)throws IOException{
        var bytes=new ByteArrayOutputStream();
        NbtIo.writeCompressed(save(v),bytes);
        var result=VoyageBook.read(NbtIo.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        check(!result.locked()&&!result.isDirty(),"read-only reload");
        loads++;return result;
    }
    private static void account(int mask)throws IOException{
        var v=new VoyageBook();
        if((mask&1)!=0)check(v.buyChart(READER,158,v.coins(READER)),"white");
        if((mask&2)!=0)check(v.buyChart(READER,161,v.coins(READER)),"south");
        if((mask&4)!=0)check(v.buyChart(READER,0,v.coins(READER)),"inland");
        if((mask&8)!=0)check(v.buyChart(OTHER,3,v.coins(OTHER)),"second");
        v=reload(v);
        var before=save(v);
        long silver=v.coins(READER),second=v.coins(OTHER);
        int[] oldSheets=v.charts(OTHER).ids();
        int newSheets=2-Integer.bitCount(mask&3);
        check(v.copyIsleCharts(null)<0&&!v.isDirty()&&before.equals(save(v)),"missing player");
        check(v.copyIsleCharts(READER)==newSheets&&v.isDirty()==(newSheets>0),"count");
        check(v.account(READER)&&v.coins(READER)==silver,"cost");
        check(v.charts(READER).bought(158)&&v.charts(READER).bought(161),"both");
        check(v.charts(READER).bought(0)==((mask&4)!=0)&&!v.charts(READER).bought(3),"unrelated");
        check(v.charts(READER).ids().length==2+((mask>>2)&1),"only local");
        if(newSheets==0)check(save(v).equals(before),"redundant");
        var copied=save(v);
        v=reload(v);
        check(v.copyIsleCharts(READER)==0&&!v.isDirty()&&copied.equals(save(v)),"revisit");
        check(v.coins(READER)==silver&&v.coins(OTHER)==second&&Arrays.equals(oldSheets,v.charts(OTHER).ids()),"isolation");
        check(!v.buyChart(READER,161,silver)&&!v.buyChart(READER,158,silver)&&!v.isDirty(),"carter");
        check(v.copyIsleCharts(OTHER)==2&&v.coins(OTHER)==second,"other player access");
        check(reload(v).copyIsleCharts(OTHER)==0,"other player revisit");
    }
    public static void main(String...args)throws IOException{
        for(int mask=0;mask<16;mask++)account(mask);
        for(var s:new HarbourSlip[]{HarbourSlip.ISLAND,HarbourSlip.approach(2349,53)}){
            if(s==null)continue;
            var post=s.post();
            for(int i=0;i<3;i++)check(HarbourSlip.target(post.above(i))==s,"post "+i);
            check(HarbourSlip.target(post.above(3))==null,"fixture");
            check(HarbourSlip.approach(s.x(),s.z())==s,"front");
            check(HarbourSlip.approach(s.berth().getX(),s.berth().getZ())==null,"afloat");
        }
        var island=HarbourSlip.ISLAND;
        check(island.berth().getX()==2674&&island.berth().getZ()==-123,"outbound");
        System.out.println("ISLE_CHARTS_OK masks=16 loads="+loads+" checks="+checks);
    }
}
