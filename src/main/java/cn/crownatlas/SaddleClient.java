package cn.crownatlas;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import static cn.crownatlas.SaddleWire.msg;

/** Leave the actual horse visible above the small bill of sale. */
final class SaddleClient extends Screen {
    private final SaddleWire.Offer offer;
    private final Horse horse;
    private final ItemStack icon=new ItemStack(Items.SADDLE);
    private Button buy;
    private int x,y,widthBill,heightBill,age;
    private boolean sent;

    static void open(SaddleWire.Offer offer){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.level==null)return;
        if(mc.screen!=null||!(mc.level.getEntity(offer.actor()) instanceof Horse horse)||
                !horse.getUUID().equals(offer.horse())){
            SaddleWire.choose(offer,false);return;
        }
        mc.setScreen(new SaddleClient(offer,horse));
    }
    private SaddleClient(SaddleWire.Offer offer,Horse horse){
        super(msg(SaddleYard.gold(horse.position())?"gold.title":"title"));
        this.offer=offer;this.horse=horse;
    }
    Button buy(){return buy;}
    private void confirm(){
        if(sent||!buy.active)return;
        sent=true;
        SaddleWire.choose(offer,true);
        onClose();
    }
    @Override protected void init(){
        widthBill=Math.min(width-12,292);
        heightBill=79+Math.max(1,font.split(msg("terms"),widthBill-26).size())*font.lineHeight;
        x=(width-widthBill)/2;y=Math.max(4,height-heightBill-14);
        int w=(widthBill-22)/2;
        boolean enough=offer.cash()>=offer.price();
        buy=addRenderableWidget(new TravellerClient.Reply(x+9,y+heightBill-25,w,
                msg(enough?"buy":"poor"),b->confirm()));
        buy.active=enough;
        addRenderableWidget(new TravellerClient.Reply(x+widthBill-9-w,y+heightBill-25,w,
                EscortWire.msg("close"),b->onClose()));
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void tick(){
        var player=minecraft.player;
        if(player==null||!player.isAlive()||horse.level()!=player.level()||horse.isRemoved()||
                !horse.isAlive()||player.distanceToSqr(horse)>25||++age>=760)onClose();
    }
    @Override public void removed(){
        if(!sent&&minecraft.getConnection()!=null)SaddleWire.choose(offer,false);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        int right=x+widthBill,bottom=y+heightBill;
        g.fill(x-1,y-1,right+1,bottom+1,0xff22180f);
        g.fill(x,y,right,bottom,0xffbd995f);
        g.fill(x+2,y+2,right-2,bottom-2,0xff342519);
        g.fill(x+4,y+22,right-4,bottom-29,0xffead5a7);
        var balance=msg("cash",offer.cash());
        int left=right-11-font.width(balance);
        g.drawString(font,ChartFrame.shorten(font,getTitle(),left-x-14),x+10,y+7,0xfff2d299,false);
        g.drawString(font,balance,left,y+7,0xfff2d299,false);
        g.renderItem(icon,x+11,y+24);
        g.drawString(font,ChartFrame.shorten(font,msg("price",offer.price()),widthBill-44),x+31,y+28,0xff493422,false);
        int line=y+44;
        for(var part:font.split(msg("terms"),widthBill-26)){
            g.drawString(font,part,x+13,line,0xff255447,false);
            line+=font.lineHeight;
        }
        super.render(g,mx,my,dt);
    }
}
