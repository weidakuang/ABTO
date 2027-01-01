package com.abto.core;

/** V6 Overworld. Samples at a chunk edge are a function of world coordinates alone. */
public final class ReliefTerrain {
    public static final int SEA = 63;
    private final long seed;
    public ReliefTerrain(long seed) { this.seed = seed; }

    @FunctionalInterface
    public interface Depth { double at(int x, int z); }

    private long hash(int x, int z, int salt) {
        long h = seed + x * 0x632be59bd9b4e019L + z * 0x9e3779b97f4a7c15L + salt * 0x94d049bb133111ebL;
        h = (h ^ h >>> 30) * 0xbf58476d1ce4e5b9L;
        h = (h ^ h >>> 27) * 0x94d049bb133111ebL;
        return h ^ h >>> 31;
    }
    private double point(int x, int z, int salt) {
        return (int)(hash(x,z,salt) >>> 32) * 0x1.0p-31;
    }
    private static double smooth(double t) { return t*t*(3-2*t); }
    private static double mix(double a, double b, double t) { return a+(b-a)*t; }
    private double noise(int x,int z,int shift,int salt) {
        int a=x>>shift,b=z>>shift,scale=1<<shift;
        double tx=smooth((x&(scale-1))/(double)scale),tz=smooth((z&(scale-1))/(double)scale);
        return mix(mix(point(a,b,salt),point(a+1,b,salt),tx),
                   mix(point(a,b+1,salt),point(a+1,b+1,salt),tx),tz);
    }
    private double sample(Depth depth,int x,int z) {
        double d=depth.at(x,z);
        double ridges=1.0-Math.abs(noise(x,z,5,11));
        double height=64+128*d+Math.clamp(d*40,0.0,19.0)*(ridges*ridges-.50);
        return Math.clamp(height,18.0,268.0);
    }
    private int interpolate(int x,int z,double a,double b,double c,double d) {
        double tx=(x&7)*.125,tz=(z&7)*.125;
        double h=mix(mix(a,b,tx),mix(c,d,tx),tz);
        return (int)Math.floor(h+2.8*noise(x,z,4,2)+1.4*noise(x,z,2,3));
    }
    public int height(Depth depth,int x,int z) {
        int u=x&~7,v=z&~7;
        return interpolate(x,z,sample(depth,u,v),sample(depth,u+8,v),sample(depth,u,v+8),sample(depth,u+8,v+8));
    }
    public int[] heights(Depth depth,int ox,int oz) {
        if(((ox|oz)&15)!=0)throw new IllegalArgumentException("unaligned chunk");
        var grid=new double[9];
        for(int z=0;z<=2;z++)for(int x=0;x<=2;x++)grid[z*3+x]=sample(depth,ox+8*x,oz+8*z);
        var result=new int[256];
        for(int z=0;z<16;z++)for(int x=0;x<16;x++){
            int i=(z>>3)*3+(x>>3);
            result[z*16+x]=interpolate(x+ox,z+oz,grid[i],grid[i+1],grid[i+3],grid[i+4]);
        }
        return result;
    }
    /** Single-worker scratch. Only corner values and interpolation weights
     * are reused. All operations have the same order as the point sampler. */
    public static final class Tile {
        private static final double[][] WEIGHTS=new double[7][];
        static {
            for(int shift=2;shift<=6;shift++){
                int n=1<<shift;
                WEIGHTS[shift]=new double[n];
                for(int i=0;i<n;i++)WEIGHTS[shift][i]=smooth(i/(double)n);
            }
        }
        private final double[] row=new double[16*5];
        private final double[] values=new double[256*18];
        private int ox,oz;

        private void fill(ReliefTerrain field,int channel,int shift,int salt) {
            int width=1<<shift,mask=width-1;
            double[] weights=WEIGHTS[shift];
            int count=(15>>shift)+2;
            for(int j=0;j<count;j++){
                int a=ox>>shift,b=(oz>>shift)+j;
                double left=field.point(a,b,salt),right=field.point(a+1,b,salt);
                for(int x=0;x<16;x++){
                    if(x!=0&&(x&mask)==0){left=right;right=field.point(++a+1,b,salt);}
                    row[j*16+x]=mix(left,right,weights[(ox+x)&mask]);
                }
            }
            for(int z=0;z<16;z++){
                int from=(z>>shift)*16,to=channel*256+z*16;
                double tz=weights[(oz+z)&mask];
                for(int x=0;x<16;x++)values[to+x]=mix(row[from+x],row[from+16+x],tz);
            }
        }
        public void prepare(ReliefTerrain field,int ox,int oz) {
            if(((ox|oz)&15)!=0)throw new IllegalArgumentException("unaligned tile");
            this.ox=ox;this.oz=oz;
            for(int band=0;band<4;band++){
                int j=4*band;
                fill(field,j,5,40+j);
                fill(field,j+1,3,41+j);
                fill(field,j+2,6,42+j);
                fill(field,j+3,5,43+j);
            }
            fill(field,16,4,31);fill(field,17,2,34);
        }
        public double soil(int index){return values[4096+index]+values[4352+index]*.32;}
        public int openings(int index,int top,int[] intervals){
            int count=0;
            for(int band=0;band<4;band++){
                int i=(band<<10)+index;
                double line=values[i]+.25*values[i+256];
                double scale=values[i+512],width=.13+.09*scale;
                if(Math.abs(line)<width)
                    count=append(intervals,count,top,band,line,scale,width,values[i+768]);
            }
            return count;
        }
    }

    public int floor(int x,int z) { return -64+(int)((hash(x,z,23)>>>33)%5); }
    public int slate(int x,int z) { return (int)(hash(x,z,24)>>>61); }
    public double soil(int x,int z) { return noise(x,z,4,31)+noise(x,z,2,34)*.32; }

    /** Four connected elevation bands, expressed as inclusive vertical intervals. */
    public int openings(int x,int z,int top,int[] intervals) {
        int count=0;
        for(int i=0;i<4;i++){
            int salt=i*4+40;
            double line=noise(x,z,5,salt)+.25*noise(x,z,3,salt+1);
            double scale=noise(x,z,6,salt+2);
            double width=.13+.09*scale;
            if(Math.abs(line)>=width)continue;
            count=append(intervals,count,top,i,line,scale,width,noise(x,z,5,salt+3));
        }
        return count;
    }
    private static int append(int[] intervals,int count,int top,int band,double line,double scale,double width,double height){
        double r=(3.0+Math.max(0,scale)*9)*(1-line*line/(width*width));
        int y=-42+31*band+(int)Math.round(16*height);
        int a=Math.max(-58,(int)Math.floor(y-r)), b=(int)Math.ceil(y+r);
        b=Math.min(top<SEA+2?top-4:top,b);
        if(b<a)return count;
        if(count>0&&a<=intervals[count-1]+1){
            intervals[count-2]=Math.min(a,intervals[count-2]);
            intervals[count-1]=Math.max(b,intervals[count-1]);
        }else{
            intervals[count++]=a;
            intervals[count++]=b;
        }
        return count;
    }
}
