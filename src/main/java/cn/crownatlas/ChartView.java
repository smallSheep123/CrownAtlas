package cn.crownatlas;

/** North up. Rectangle bounds are GUI pixels, world coordinates are exact
 * positions in blocks. Sample a block column at x+.5, z+.5. */
public record ChartView(int left,int top,int width,int height,double centerX,double centerZ,int scale){
    public ChartView{
        if(width<=0||height<=0||scale<=0||!Double.isFinite(centerX)||!Double.isFinite(centerZ))
            throw new IllegalArgumentException("Invalid chart transform");
    }
    public int right(){return left+width;}
    public int bottom(){return top+height;}
    public double screenX(double x){return left+width*.5+(x-centerX)/scale;}
    public double screenY(double z){return top+height*.5+(z-centerZ)/scale;}
    public double worldX(double sx){return centerX+(sx-left-width*.5)*scale;}
    public double worldZ(double sy){return centerZ+(sy-top-height*.5)*scale;}
    public boolean contains(double sx,double sy){return sx>=left&&sx<right()&&sy>=top&&sy<bottom();}
}
