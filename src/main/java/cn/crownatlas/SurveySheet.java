package cn.crownatlas;

import java.util.HashMap;
import java.util.Map;

/**
 * A surveyed square is 4x4 m. Four 2x2 swatches fit in one int. Zero is
 * unobserved, never a terrain colour. Each page covers 8x8 Minecraft chunks.
 * Absolute cell keys fit two signed shorts over the whole playable atlas.
 */
final class SurveySheet {
    static final int PAGE=32, COUNT=PAGE*PAGE;
    static final int HALF_X=24576,HALF_Z=20480;
    static boolean inside(int x,int z){
        return x>=-HALF_X&&x<HALF_X&&z>=-HALF_Z&&z<HALF_Z;
    }
    static int key(int x,int z){return x<<16|(z&65535);}
    static int x(int key){return key>>16;}
    static int z(int key){return (short)key;}
    static int pageOf(int x,int z){return key(x>>7,z>>7);}
    static boolean pageKey(int k){return inside(x(k)<<7,z(k)<<7);}
    static int offset(int x,int z){return ((z>>2)&31)*32+((x>>2)&31);}
    static boolean valid(int shades){
        for(int i=0;i<32;i+=8)if((shades>>>i&255)==0||(shades>>>i&255)>SurveyTint.MAX)return false;
        return true;
    }
    static final class Page {
        final int[] cells;
        int revised;
        Page(int[] cells){this.cells=cells;}
    }
    final Map<Integer,Page> pages=new HashMap<>();
    private int lastKey=Integer.MIN_VALUE;
    private Page cached;
    long revision;
    Page page(int key){
        if(lastKey!=key){cached=pages.get(key);lastKey=key;}
        return cached;
    }
    boolean known(int x,int z){return inside(x,z)&&value(x,z)!=0;}
    int value(int x,int z){
        Page p=page(pageOf(x,z));
        return p==null?0:p.cells[offset(x,z)];
    }
    boolean record(int x,int z,int samples){
        if(!inside(x,z)||!valid(samples))return false;
        int k=pageOf(x,z);
        Page p=page(k);
        if(p==null){
            cached=p=new Page(new int[COUNT]);
            pages.put(k,p);
        }
        int i=offset(x,z);
        if(p.cells[i]!=0)return false; // chart records the first visit
        p.cells[i]=samples;
        p.revised++; revision++;
        return true;
    }
    void restore(int k,int[] cells){
        if(!pageKey(k)||cells.length!=COUNT||pages.containsKey(k))
            throw new IllegalArgumentException("Invalid survey page");
        for(int c:cells)if(c!=0&&!valid(c))throw new IllegalArgumentException("Invalid survey colour");
        pages.put(k,new Page(cells.clone()));
        lastKey=Integer.MIN_VALUE;cached=null;
        revision++;
    }
}
