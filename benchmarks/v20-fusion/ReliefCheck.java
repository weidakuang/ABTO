import com.abto.core.ReliefTerrain;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.util.HexFormat;

public final class ReliefCheck {
    public static void main(String[] args) throws Exception {
        var digest = MessageDigest.getInstance("SHA-256");
        var buf = ByteBuffer.allocate(64);
        int columns = 0;
        int[] gaps = new int[8], actual = new int[8];
        var tile = new ReliefTerrain.Tile();
        for (long seed : new long[]{0, -1, 923_174_609L, Long.MIN_VALUE, Long.MAX_VALUE}) {
            var terrain = new ReliefTerrain(seed);
            ReliefTerrain.Depth depth = (x, z) -> ((x * 37L + z * 73L + seed & 8191) - 2048) / 4096.0;
            for (int i = -128; i < 128; i++) {
                int ox = i * 453 * 16, oz = (-i * 751 - 1) * 16;
                int[] heights = terrain.heights(depth, ox, oz);
                tile.prepare(terrain, ox, oz);
                for (int j = 0; j < 256; j++) {
                    int x = ox + (j & 15), z = oz + (j >> 4);
                    int y = heights[j];
                    if (terrain.height(depth, x, z) != y) throw new AssertionError("height");
                    int n = terrain.openings(x, z, y, gaps);
                    int count = tile.openings(j, y, actual);
                    if (count != n || !java.util.Arrays.equals(gaps, 0, n, actual, 0, count))
                        throw new AssertionError("openings");
                    if (Double.doubleToLongBits(terrain.soil(x,z)) != Double.doubleToLongBits(tile.soil(j)))
                        throw new AssertionError("soil");
                    buf.clear();
                    buf.putInt(y).putInt(terrain.floor(x,z)).putInt(terrain.slate(x,z));
                    buf.putDouble(tile.soil(j)).putInt(count);
                    for (int k = 0; k < n; k++) buf.putInt(actual[k]);
                    digest.update(buf.flip());
                    columns++;
                }
            }
        }
        System.out.println("columns=" + columns + " sha256=" + HexFormat.of().formatHex(digest.digest()));
    }
}
