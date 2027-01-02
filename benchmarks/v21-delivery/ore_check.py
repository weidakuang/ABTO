"""Differential test of the ore row kernels extracted from two trusted ABTO checkouts."""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile


def kernel(path, name):
    s = (path / 'minecraft/src/main/java/com/abto/minecraft/VeinRows.java').read_text()
    method = s[s.index('    private void raster('):s.index('    public boolean place(')]
    body = s[s.index('            float[] scale=SCALE'):s.index('            if(count==0)')]
    if body.count('rng.nextDouble()') != 1 or 'raster(' not in body:
        raise ValueError("Unknown vein kernel")
    return 'static final class ' + name + ' extends Scratch {\n' + method + '''
        void apply(int size, Random rng, int x0, int y0, int z0,
                   double xa,double xb,double ya,double yb,double za,double zb) {
    ''' + body.replace('config.size', 'size') + '''
        }
    }
    '''


template = """
import java.util.*;
import net.minecraft.util.Mth;
public class CheckRows {
    static final float[][] SCALE=new float[65][];
    static {
        for(int n=8;n<=64;n++) {
            SCALE[n]=new float[n];
            for(int i=0;i<n;i++)SCALE[n][i]=Mth.sin((float)Math.PI*(i/(float)n))+1F;
        }
    }
    static abstract class Scratch {
        final int[] rows=new int[512],active=new int[512];
        final double[] ySquared=new double[16],zSquared=new double[32];
        int count;
        abstract void apply(int n, Random rng, int x,int y,int z,
                            double xa,double xb,double ya,double yb,double za,double zb);
        void clear(){
            for(int i=0;i<count;i++)rows[active[i]]=0;
            count=0;
        }
    }
    KERNELS
    static int origin(Random r,int i) {
        return switch(i%5) {
            case 0 -> -29999990;
            case 1 -> 29999950;
            case 2 -> -16;
            case 3 -> 0;
            default -> r.nextInt(59999900)-29999950;
        };
    }
    public static void main(String[] args) {
        var before=new Before();
        var after=new After();
        var rng=new Random(725);
        var a=new Random(7);var b=new Random(7);
        long spheres=0, cells=0;
        int trials=57000;
        for(int i=0;i<trials;i++){
            int x=origin(rng,i),z=origin(rng,i/5),y=rng.nextInt(368)-64,n=8+i%57;
            double angle=Math.PI*rng.nextDouble(),xoff=Math.sin(angle)*n/8,zoff=Math.cos(angle)*n/8;
            double xa=x+16+xoff,xb=x+16-xoff,za=z+16+zoff,zb=z+16-zoff;
            double ya=y+7+rng.nextInt(3),yb=y+7+rng.nextInt(3);
            long seed=rng.nextLong();
            a.setSeed(seed);b.setSeed(seed);
            before.apply(n,a,x,y,z,xa,xb,ya,yb,za,zb);
            after.apply(n,b,x,y,z,xa,xb,ya,yb,za,zb);
            if(before.count!=after.count || !Arrays.equals(before.rows,after.rows)
                    || !Arrays.equals(before.active,0,before.count,after.active,0,after.count)
                    || a.nextLong()!=b.nextLong())throw new AssertionError("different vein "+i);
            for(int j=0;j<before.count;j++)cells+=Integer.bitCount(before.rows[before.active[j]]);
            spheres+=n;
            before.clear();after.clear();
        }
        System.out.println("veins="+trials+" spheres="+spheres+" covered_cells="+cells+
            " row_masks_equal=true order_equal=true draws_equal=true");
    }
}
"""


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('before', type=Path)
    parser.add_argument('after', type=Path)
    parser.add_argument('classpath', type=Path, help='Text file with the local Minecraft 26.2 runtime class path')
    args = parser.parse_args()
    cp = args.classpath.read_text().strip()
    env = dict(os.environ)
    env.pop('OPENAI_API_KEY', None)
    with tempfile.TemporaryDirectory() as tmp:
        source = Path(tmp) / 'CheckRows.java'
        source.write_text(template.replace('KERNELS', kernel(args.before, 'Before') + kernel(args.after, 'After')))
        subprocess.run(['javac', '-proc:none', '-cp', cp, str(source)], check=True, env=env, cwd=tmp)
        subprocess.run(['java', '-Xmx256m', '-XX:ActiveProcessorCount=2', '-cp', tmp + os.pathsep + cp,
                        'CheckRows'], check=True, env=env, cwd=tmp)
