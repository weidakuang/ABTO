package smoke;
import net.minecraft.client.Minecraft;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
@Mod("abtotiming")
public class Timing {
    static int stage=0, ticks=0, prev=-1;
    static long last, start, shown=0;
    static boolean first=false;
    static final long[] frames=new long[65536];
    static int f;
    static volatile long lastTick;
    public Timing() {
        System.out.println("TIMING_PROBE_START");
        net.minecraftforge.event.TickEvent.RenderTickEvent.Post.BUS.addListener(e -> {
            long now=System.nanoTime();
            if(last>0&&stage<3&&f<frames.length)frames[f++]=now-last;
            last=now;
        });
        TickEvent.ClientTickEvent.Post.BUS.addListener(e -> {lastTick=System.nanoTime();track();});
    }
    static void track() {
            var mc=Minecraft.getInstance();
            if(++ticks%100==0)System.out.println("PROBE "+lastTick+" "+f+" "+ticks+" "+(mc.player!=null));if(ticks==2 && mc.getWindow()!=null)GLFW.glfwHideWindow(mc.getWindow().handle());
            if(mc.player==null||mc.level==null)return;
            if(stage==3){
                if(mc.gui.screen()!=null)return;
                if(++shown==35){
                    net.minecraft.client.Screenshot.grab(mc,false);
                    System.out.println("TEST_GPU "+mc.getGpuUtilization()+" "+mc.getFps());
                }
                if(Boolean.getBoolean("bench.monitorCheck")){
                    if(shown==40||shown==52){
                        var press=new net.minecraft.client.input.KeyEvent(GLFW.GLFW_KEY_F8,0,0);
                        net.minecraftforge.client.event.InputEvent.Key.BUS.post(
                            new net.minecraftforge.client.event.InputEvent.Key(press,GLFW.GLFW_PRESS));
                    }
                    if(shown==46||shown==68)net.minecraft.client.Screenshot.grab(mc,false);
                }
                if(shown==80){System.out.println("TEST_DONE");mc.stop();}
                return;
            }
            int c=65536+stage*128;
            var p=mc.player.chunkPosition();
            if(ticks%60==0)System.out.println("CENTER "+p);
            if(Math.abs(p.x()-c)>1||Math.abs(p.z()-c)>1)return;
            var source=mc.level.getChunkSource();
            int n=0;
            for(int x=c-8;x<c+8;x++)for(int z=c-8;z<c+8;z++)if(source.getChunk(x,z,false)!=null)n++;
            if(n>0&&!first){System.out.println("TEST_FIRST "+stage+" "+System.currentTimeMillis());first=true;f=0;}
            if(n!=prev&&ticks%20==0){System.out.println("PROGRESS "+stage+" "+n+" "+source.getLoadedChunksCount());prev=n;}
            if(n==256) {
                java.util.Arrays.sort(frames,0,f);
                System.out.println("TEST_ALL "+stage+" "+System.currentTimeMillis()+" "+source.getLoadedChunksCount()+" "+(f>0?frames[(int)(.95*f)]:0)+" "+f);
                ++stage;first=false;f=0;
            }
    }
}
