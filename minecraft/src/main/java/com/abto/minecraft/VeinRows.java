package com.abto.minecraft;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.BulkSectionAccess;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.structure.templatesystem.*;

/** Rasterize the union of vanilla ore ellipsoids before touching the world.
 * This is restricted to position-independent, RNG-free replacement rules.
 * Air exposure, probabilistic, extended and modded rules keep the native path.
 */
public final class VeinRows {
    private static final boolean DIRECT=!Boolean.getBoolean("abto.scalarVeinWrites");
    private static final float[][] SCALE = new float[65][];
    static {
        for (int size = 8; size <= 64; size++) {
            var scale = SCALE[size] = new float[size];
            for (int i = 0; i < size; i++) scale[i] = Mth.sin((float)Math.PI * (i / (float)size)) + 1F;
        }
    }
    private final double[] ySquared = new double[16];
    private final double[] zSquared = new double[32];
    private final int[] rows = new int[32*16];
    private final int[] active = new int[32*16];
    private final BlockState[] sources = new BlockState[64];
    private final BlockState[] outputs = new BlockState[64];
    private final boolean[] simple = new boolean[64];
    private boolean fast;
    private static boolean solid(BlockState state){
        return !state.isAir()&&!state.isRandomlyTicking()&&state.getFluidState().isEmpty();
    }
    private int count;
    private boolean busy;
    private static final ThreadLocal<VeinRows> LOCAL=ThreadLocal.withInitial(VeinRows::new);
    private static final boolean ENABLED=!Boolean.getBoolean("abto.nativeOre");
    private VeinRows(){}
    public static VeinRows acquire(WorldGenLevel world,OreConfiguration config,int width,int height){
        if(!ENABLED||config.discardChanceOnAirExposure!=0||config.size<8||config.size>64
            ||width>32||height>16||width<2*Math.ceil(config.size/8.0)+2*Math.ceil(config.size/16.0+.5)
            ||height<4+2*Math.ceil(config.size/16.0+.5)
            ||!(world instanceof net.minecraft.server.level.WorldGenRegion)
            ||!(world.getLevel().getChunkSource().getGenerator() instanceof ColumnNoiseGenerator))return null;
        for(var target:config.targetStates){
            var kind=target.target.getClass();
            if(kind!=TagMatchTest.class&&kind!=BlockMatchTest.class&&kind!=BlockStateMatchTest.class)return null;
        }
        var scratch=LOCAL.get();
        if(scratch.busy)return null;
        scratch.fast=DIRECT&&world.getLevel().getChunkSource().getGenerator() instanceof ReliefGenerator;
        scratch.busy=true;
        return scratch;
    }
    private BlockState choose(BlockState old,OreConfiguration config,RandomSource random){
        int slot=System.identityHashCode(old)&63;
        if(sources[slot]==old)return outputs[slot];
        BlockState state=null;
        for(var rule:config.targetStates)if(rule.target.test(old,random)){state=rule.state;break;}
        simple[slot]=fast&&state!=null&&solid(state)&&solid(old);
        sources[slot]=old;
        return outputs[slot]=state;
    }
    private void raster(double x,double y,double z,double r,int x0,int y0,int z0){
        int xa=Math.max(x0,Mth.floor(x-r)),xb=Mth.floor(x+r);
        int ya=Math.max(y0,Mth.floor(y-r)),yb=Mth.floor(y+r);
        int za=Math.max(z0,Mth.floor(z-r)),zb=Mth.floor(z+r);
        // Keep the same coordinates, division and strict boundary comparison.
        // Each z term is shared by all occupied x/y rows of this ellipsoid.
        for(int w=za;w<=zb;w++){
            double dz=(w+.5-z)/r;
            zSquared[w-za]=dz*dz;
        }
        for(int v=ya;v<=yb;v++){
            double dy=(v+.5-y)/r;
            ySquared[v-ya]=dy*dy;
        }
        int span=((1<<(zb-za+1))-1)<<(za-z0);
        for(int u=xa;u<=xb;u++){
            double dx=(u+.5-x)/r;
            if(dx*dx>=1)continue;
            for(int v=ya;v<=yb;v++){
                double radial=dx*dx+ySquared[v-ya];
                if(radial>=1)continue;
                int row=(v-y0)*32+(u-x0);
                int before=rows[row],missing=span&~before;
                if(missing==0)continue;
                int mask=before;
                for(int bits=missing;bits!=0;bits&=bits-1){
                    int bit=Integer.numberOfTrailingZeros(bits);
                    if(radial+zSquared[bit-(za-z0)]<1)mask|=1<<bit;
                }
                if(mask!=before){
                    if(before==0)active[count++]=row;
                    rows[row]=mask;
                }
            }
        }
    }
    public boolean place(WorldGenLevel world,RandomSource rng,OreConfiguration config,
                         double xa,double xb,double za,double zb,double ya,double yb,int x0,int y0,int z0) {
        try{
            float[] scale=SCALE[config.size];
            double coverX=0,coverY=0,coverZ=0,coverR=0;
            for(int i=0;i<config.size;i++){
                float t=i/(float)config.size;
                double extent=rng.nextDouble()*config.size/16.0;
                double radius=(scale[i]*extent+1)*.5;
                double x=Mth.lerp(t,xa,xb),y=Mth.lerp(t,ya,yb),z=Mth.lerp(t,za,zb);
                double dx=x-coverX,dy=y-coverY,dz=z-coverZ;
                double room=coverR-radius-1.0e-6;
                if(room>0 && dx*dx+dy*dy+dz*dz<room*room)continue;
                raster(x,y,z,radius,x0,y0,z0);
                coverX=x;coverY=y;coverZ=z;coverR=radius;
            }
            if(count==0)return false;
            boolean placed=false;
            var position=new BlockPos.MutableBlockPos();
            try(var bulk=new BulkSectionAccess(world)){
                net.minecraft.world.level.chunk.LevelChunkSection last=null;
                int sx=0,sy=0,sz=0;
                BlockState previous=null,state=null;
                boolean direct=false;
                for(int i=0;i<count;i++){
                    int row=active[i];
                    int x=x0+(row&31),y=y0+(row>>>5);
                    if(world.isOutsideBuildHeight(y))continue;
                    for(int bits=rows[row];bits!=0;bits&=bits-1){
                        int z=z0+Integer.numberOfTrailingZeros(bits);
                        position.set(x,y,z);
                        if(!world.ensureCanWrite(position))continue;
                        if(!fast||last==null||sx!=(x>>4)||sy!=(y>>4)||sz!=(z>>4)){
                            sx=x>>4;sy=y>>4;sz=z>>4;
                            last=bulk.getSection(position);
                            if(last==null)continue;
                        }
                        var old=last.getBlockState(x&15,y&15,z&15);
                        if(old!=previous){
                            previous=old;
                            state=choose(old,config,rng);
                            direct=simple[System.identityHashCode(old)&63];
                        }
                        if(state==null)continue;
                        // The BulkSectionAccess lease owns this palette. A swap
                        // between two inert solids leaves all four counters unchanged.
                        if(direct)
                            last.getStates().getAndSetUnchecked(x&15,y&15,z&15,state);
                        else last.setBlockState(x&15,y&15,z&15,state,false);
                        placed=true;
                    }
                }
            }
            return placed;
        }finally{
            for(int i=0;i<count;i++)rows[active[i]]=0;
            count=0;Arrays.fill(sources,null);Arrays.fill(outputs,null);busy=false;
        }
    }
}
