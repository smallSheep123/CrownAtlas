package cn.crownatlas;

import static java.lang.Math.*;

/** Mouse gestures never own the player. Only this paper window moves. */
final class ChartCamera {
    private static final int[] STEPS={1,2,4,8,16,32,64,96,128,144,160,176,192,200,224,256,288,320,352,384,448,512};
    private ChartView view,press;
    private int zoom,button=-1;
    private boolean following=true,dragging;
    private double downX,downY,roll;
    record Click(boolean clear,int x,int z){}
    ChartView view(){return view;}
    boolean follows(){return following;}
    boolean grabbing(){return button!=-1;}
    boolean canZoom(int step){return step<0?zoom>0:zoom<STEPS.length-1;}
    void layout(int left,int top,int width,int height,boolean sailing,double x,double z){
        cancel();
        if(view==null)zoom=sailing?1:0;
        if(view!=null&&!following){x=view.centerX();z=view.centerZ();}
        view=new ChartView(left,top,width,height,x,z,STEPS[zoom]);
    }
    private void center(double x,double z){
        if(!following){
            x=min(SurveySheet.HALF_X-1,max(-SurveySheet.HALF_X,x));
            z=min(SurveySheet.HALF_Z-1,max(-SurveySheet.HALF_Z,z));
        }
        if(x!=view.centerX()||z!=view.centerZ()||view.scale()!=STEPS[zoom])
            view=new ChartView(view.left(),view.top(),view.width(),view.height(),x,z,STEPS[zoom]);
    }
    void follow(double x,double z){if(following&&press==null)center(x,z);}
    void recenter(double x,double z){cancel();following=true;center(x,z);}
    void region(RoadCharts.Region area){
        if(area==null||view==null)return;
        cancel();following=false;zoom=0;
        while(zoom<STEPS.length-1&&((view.width()-48.)*STEPS[zoom]<area.width()
                ||(view.height()-36.)*STEPS[zoom]<area.height()))zoom++;
        center(area.x(),area.z());
    }
    void overview(){
        cancel();following=false;zoom=0;
        while(zoom<STEPS.length-1&&
            ((long)(view.width()-12)*STEPS[zoom]<2*SurveySheet.HALF_X||
             (long)(view.height()-12)*STEPS[zoom]<2*SurveySheet.HALF_Z))zoom++;
        center(0,0);
    }
    void local(double x,double z,boolean ship){
        zoom=ship?1:0;
        recenter(x,z);
    }
    void scroll(double x,double y,double amount){
        if(!Double.isFinite(amount)||!view.contains(x,y))return;
        if(amount*roll<0)roll=0;
        roll+=amount;
        int step=(int)roll;
        double residual=roll-step;
        if(step!=0)zoom(x,y,(int)max(-STEPS.length,min(STEPS.length,-(long)step)));
        roll=residual;
    }
    void zoom(double x,double y,int step){
        int next=max(0,min(STEPS.length-1,zoom+step));
        if(zoom==next)return;
        cancel();
        double dx=x-view.left()-view.width()*.5,dz=y-view.top()-view.height()*.5;
        if(dx!=0||dz!=0)following=false;
        zoom=next;
        center(view.worldX(x)-dx*STEPS[zoom],view.worldZ(y)-dz*STEPS[zoom]);
    }
    void press(double x,double y,int b){
        if(!view.contains(x,y)||b<0||b>1)return;
        cancel();button=b;press=view;downX=x;downY=y;
    }
    void drag(double x,double y,int b){
        if(press==null||b!=button||!Double.isFinite(x)||!Double.isFinite(y))return;
        double dx=downX-x,dy=downY-y;
        if(!dragging&&dx*dx+dy*dy<9)return;
        dragging=true;
        if(b==0){
            following=false;
            center(press.centerX()+dx*press.scale(),press.centerZ()+dy*press.scale());
        }
    }
    Click release(double x,double y,int b){
        if(press==null||b!=button)return null;
        drag(x,y,b);
        var click=dragging||!view.contains(x,y)?null:
                new Click(button==1,(int)floor(press.worldX(downX)),(int)floor(press.worldZ(downY)));
        cancel();return click;
    }
    void cancel(){button=-1;press=null;dragging=false;roll=0;}
}
