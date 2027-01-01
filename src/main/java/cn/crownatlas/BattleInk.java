package cn.crownatlas;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import static java.lang.Math.*;

/** The two maps share both the observation and its ink. Never replace the
 * player's arrow or turn this temporary glyph into a pin target. */
final class BattleInk {
    private BattleInk(){}
    private static final int W=9,H=7;
    private static final String[] FLAGS={
            ".......#...#.......",
            ".######h#.#h######.",
            "#hhhhhh+#.#+hhhhhh#",
            "#gggghg+#.#+chcccc#",
            ".#ggg#g+#.#+c#ccc#.",
            "#gggggg+#.#+cccccc#",
            ".######+#.#+######.",
            ".......#+#+#.......",
            "........#+#........",
            ".......#+#+#.......",
            "......#+#.#+#......",
            ".....#+#...#+#.....",
            "....#+#.....#+#....",
            ".....#.......#.....",
            "..................."
    };
    private static final String[] STEEL={
            ".....#.......#.....",
            ".####h#.....#h####.",
            "#hhhh+#.....#+hhhh#",
            "#gghg#.......#chcc#",
            ".#g#gw#.....#wc#c#.",
            "#gggg#w#...#w#cccc#",
            ".####+#w#.#w#+####.",
            "....#+##w#w##+#....",
            "....#+#.#w#.#+#....",
            "....#+##w#w##+#....",
            "....#+#w#.#w#+#....",
            ".....#h#...#h#.....",
            "....#+#+#.#+#+#....",
            "...#h#.#...#.#h#...",
            "....#.........#...."
    };
    private static final int[] DX={0,0,0,20,-20,20,-20,20,-20},DY={0,-16,16,0,0,-16,-16,16,16};

    @FunctionalInterface interface Space {boolean free(int left,int top,int right,int bottom);}
    record Mark(BattleSight.Report report,int x,int y){
        boolean over(int mx,int my){return abs(mx-x)<=W&&abs(my-y)<=H;}
        int left(){return x-W;}
        int top(){return y-H;}
        int right(){return x+W+1;}
        int bottom(){return y+H+1;}
        List<Component> tip(){
            var site=report.site();
            return List.of(ChartScreen.text(report.fighting()?"battle.clash":"battle.flags",
                    Component.translatable(site.title())),
                    ChartScreen.text("battle.seen",Waystation.msg(site.first().realm().key),report.left()),
                    ChartScreen.text("battle.seen",Waystation.msg(site.second().realm().key),report.right()),
                    ChartScreen.text("battle.time",report.day(),report.time()));
        }
        void draw(GuiGraphics g){
            String[] image=report.fighting()?STEEL:FLAGS;
            for(int row=0;row<image.length;row++){
                String strip=image[row];
                for(int i=0;i<strip.length();){
                    int next=i+1;
                    char pixel=strip.charAt(i);
                    while(next<strip.length()&&strip.charAt(next)==pixel)next++;
                    int colour=switch(pixel){
                        case '#'->0xff271d15;
                        case '+'->0xffcf9138;
                        case 'h'->0xffffdf94;
                        case 'w'->0xfffffff3;
                        case 'g'->0xff000000|report.site().first().realm().colour;
                        case 'c'->0xff000000|report.site().second().realm().colour;
                        default->0;
                    };
                    if(colour!=0)g.fill(left()+i,top()+row,left()+next,top()+row+1,colour);
                    i=next;
                }
            }
        }
    }

    static Mark place(BattleSight.Report report,ChartView v,int px,int py,Space free){
        if(report==null||v.scale()>4||v.width()<=2*W+2||v.height()<=2*H+2)return null;
        int cx=(int)floor(v.screenX(report.site().x()+.5)),cy=(int)floor(v.screenY(report.site().z()+.5));
        if(!v.contains(cx,cy))return null;
        for(int i=0;i<DX.length;i++){
            int x=max(v.left()+W+1,min(cx+DX[i],v.right()-W-2));
            int y=max(v.top()+H+1,min(cy+DY[i],v.bottom()-H-2));
            if(abs(x-px)<=W+7&&abs(y-py)<=H+7)continue;
            if(free.free(x-W,y-H,x+W+1,y+H+1))return new Mark(report,x,y);
        }
        return null;
    }
}
