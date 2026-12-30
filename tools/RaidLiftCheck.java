package cn.crownatlas;

import static cn.crownatlas.OffingCourseCheck.check;

/** Smoothing independent of render rate, with no residue after the guard. */
public final class RaidLiftCheck {
    public static void main(String...args){
        float last=0,peak=0;
        for(int i=-100;i<1200;i++){
            float t=i/100f;
            float value=RaidClient.lift(t);
            check(value>=0&&value<=1&&Float.isFinite(value)&&Math.abs(value-last)<.007,"jump");
            if(t<=0||t>=11)check(value==0,"ghost");
            if(t<3)check(value>=last,"rise");
            if(t>=3&&t<=8)check(value==1,"hold");
            if(t>8)check(value<=last,"release");
            peak=Math.max(peak,value);last=value;
        }
        check(peak==1,"missing pose");
        System.out.println("RaidLiftCheck samples=1300 up=2.25t steady=5.75t down=3t end=11t");
    }
}
