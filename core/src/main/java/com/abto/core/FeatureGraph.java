package com.abto.core;

/** Reduced ordering edges for a fresh, non-persistent decoration graph.
 * A higher neighbor in the same stencil already awaits the lower one.
 * Never apply this to loaded server chunks, which can skip worldgen entirely.
 */
public final class FeatureGraph {
    private static final FeatureGraph TILED=new FeatureGraph(GenerationOrder.TILED_V3);
    private final GenerationOrder order;
    private final int[][] masks;
    public FeatureGraph(GenerationOrder order){
        this.order=order;
        int p=order.period();
        masks=new int[2][p*p];
        for(int x=0;x<p;x++)for(int z=0;z<p;z++)for(int pass=0;pass<2;pass++){
            int r=pass==0?2:1, mask=0;
            for(int dx=-r;dx<=r;dx++)for(int dz=-r;dz<=r;dz++){
                if(dx==0&&dz==0)continue;
                int parent=order.rank(x,z), target=order.rank(x+dx,z+dz);
                if(pass==0&&target>=parent)continue;
                boolean covered=false;
                for(int u=-r;u<=r&&!covered;u++)for(int v=-r;v<=r;v++){
                    if(Math.abs(u-dx)>2||Math.abs(v-dz)>2)continue;
                    int via=order.rank(x+u,z+v);
                    if(via>target&&(pass!=0||via<parent)){covered=true;break;}
                }
                if(!covered)mask|=bit(dx,dz);
            }
            masks[pass][order.phaseIndex(x,z)]=mask;
        }
    }
    public static int bit(int dx,int dz){return 1<<((dx+2)*5+dz+2);}
    public static int tiled(int x,int z,boolean features){return TILED.mask(x,z,features);}
    public int mask(int x,int z,boolean features){return masks[features?0:1][order.phaseIndex(x,z)];}
}
