package smoke;
import net.minecraft.client.Minecraft;
import net.minecraftforge.event.TickEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
public final class ClientProbe {
    private static net.minecraft.core.BlockPos marker;
    private static long since=System.nanoTime();
    private static boolean hidden, done, origin;
    private static int stable, ticks;
    public static void start(){
        net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingIn.BUS.addListener(ev->System.out.println("PROBE_LIFECYCLE_LOGIN"));
        net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(ev->System.out.println("PROBE_LIFECYCLE_LOGOUT"));
        TickEvent.ClientTickEvent.Post.BUS.addListener(e -> {
            var mc=Minecraft.getInstance();
            if(done||mc==null)return;
            if(++ticks%100==0)System.out.println("PROBE_SCREEN "+(mc.gui.screen()==null?"play":mc.gui.screen().getClass().getSimpleName())+" player "+(mc.player!=null));
            if(!hidden && mc.getWindow()!=null){GLFW.glfwHideWindow(mc.getWindow().handle());hidden=true;}
            if(System.nanoTime()-since>62_000_000_000L){done=true;System.out.println("CLIENT_PROBE_TIMEOUT");mc.stop();return;}
            if(mc.level==null||mc.player==null||mc.gui.screen()!=null)return;
            var center=mc.player.chunkPosition();
            if(ticks%80==0){
                int count=0;
                for(int dx=-3;dx<=3;dx++)for(int dz=-3;dz<=3;dz++)if(mc.level.getChunkSource().getChunk(center.x()+dx,center.z()+dz,false)!=null)count++;
                System.out.println("PROBE_CHUNKS "+mc.level.dimension().identifier()+" "+center+" "+count);
            }
            for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++)if(mc.level.getChunkSource().getChunk(center.x()+x,center.z()+z,false)==null){stable=0;return;}
            if(++stable<20)return;
            if(Boolean.getBoolean("smoke.dimension")){
                if(!origin){origin=true;stable=0;System.out.println("CLIENT_PROBE_ORIGIN 49");return;}
                if(!mc.level.dimension().identifier().toString().equals("independent:alternate")){stable=0;return;}
                System.out.println("CLIENT_PROBE_ALTERNATE 49");
            }
            if(marker==null){
                marker=new net.minecraft.core.BlockPos(center.x()*16+3,201,center.z()*16+3);
                System.out.println("SEND_MARKER "+marker.getX()+" "+marker.getY()+" "+marker.getZ());
                return;
            }
            if(mc.level.getBlockState(marker).getBlock()!=Addon.EXTRA.get())return;
            System.out.println("MARKER_VERIFIED "+net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(marker).getBlock()));
            done=true;
            System.out.println("CLIENT_PROBE_INSTALLED 49");
            mc.disconnectFromWorld(Component.literal("Completed local test"));
            mc.stop();
        });
    }
}
