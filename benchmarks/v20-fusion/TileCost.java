import com.abto.core.ReliefTerrain;
import java.util.Locale;

/** Isolates the two terrain samplers. No world, decoration, lighting or network work. */
public final class TileCost {
    private static final int CHUNKS = 768;
    private static volatile long sink;
    private final ReliefTerrain field = new ReliefTerrain(-132414105741L);
    private final ReliefTerrain.Tile scratch = new ReliefTerrain.Tile();
    private final int[] gaps = new int[8];

    private long sample(boolean tiled, int salt) {
        long sum = 0;
        for (int chunk = 0; chunk < CHUNKS; chunk++) {
            int ox = (chunk * 453 - 110000 + salt) * 16;
            int oz = (220000 - chunk * 751 + salt) * 16;
            if (tiled) scratch.prepare(field, ox, oz);
            for (int index = 0; index < 256; index++) {
                int x = ox + (index & 15), z = oz + (index >> 4), top = 32 + (index & 63);
                int n = tiled ? scratch.openings(index, top, gaps) : field.openings(x, z, top, gaps);
                double soil = tiled ? scratch.soil(index) : field.soil(x, z);
                sum = sum * 31 + n;
                for (int k = 0; k < n; k++) sum = sum * 31 + gaps[k];
                sum = sum * 31 + Double.doubleToLongBits(soil);
            }
        }
        return sum;
    }

    public static void main(String[] args) {
        var test = new TileCost();
        System.out.println("round,first,chunks,scalar_ms,tile_ms,checksum");
        for (int r = -6; r < 10; r++) {
            long[] times = new long[2], checks = new long[2];
            for (int i = 0; i < 2; i++) {
                int mode = (i + r) & 1;
                long start = System.nanoTime();
                long value = test.sample(mode == 1, r);
                times[mode] = System.nanoTime() - start;
                checks[mode] = value;
                sink = value;
            }
            if (checks[0] != checks[1]) throw new AssertionError("sampler drift");
            if (r >= 0) System.out.printf(Locale.ROOT, "%d,%s,%d,%.3f,%.3f,%016x%n",
                    r + 1, r % 2 == 0 ? "scalar" : "tile", CHUNKS, times[0] / 1e6, times[1] / 1e6, sink);
        }
    }
}
