package smoke;
import java.util.concurrent.*;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod("abtotiming")
public final class Flight {
    static final int START=1<<16, SPAN=8, LEGS=Integer.getInteger("flight.legs",6), HOLD=Integer.getInteger("flight.hold",0);
    static final int STRIDE=Integer.getInteger("flight.blocks",4);
    private int ticks,leg,offset,complete,first,limit;
    private boolean started,finished;
    public Flight(){
        TickEvent.ClientTickEvent.Post.BUS.addListener(e->tick());
    }
    static void marker(String event,int leg,int n){
        System.out.println("FLIGHT "+event+" "+leg+" "+n+" "+System.currentTimeMillis());
    }
    static void contention(){
        var pool=Util.backgroundExecutor();
        int count=pool.service() instanceof ForkJoinPool f?f.getParallelism():1;
        long deadline=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(HOLD);
        for(int i=0;i<count;i++)pool.execute(()->{
            long sleep;
            while((sleep=deadline-System.nanoTime())>0&&!Thread.currentThread().isInterrupted()) LockSupport.parkNanos(sleep);
        });
    }
    private final long[] visible=new long[LEGS*128], delivered=new long[LEGS*128];
    private void measure(Minecraft mc){
        if(leg==0||leg>LEGS||finished)return;
        long now=System.nanoTime();
        int first=(leg-1)*128,edge=mc.player.chunkPosition().x()+7;
        for(int i=first;i<first+128;i++){
            if(delivered[i]!=0)continue;
            int x=START+8+i/16;
            if(visible[i]==0){
                if(x>edge)break;
                visible[i]=now;
            }
            if(mc.level.getChunkSource().getChunk(x,START-8+i%16,false)!=null)delivered[i]=now;
        }
    }
    private void results(){
        var b=new StringBuilder("FLIGHT WAIT_US");
        for(int i=0;i<visible.length;i++){
            if(visible[i]==0||delivered[i]==0)throw new IllegalStateException("unobserved target");
            b.append(' ').append((delivered[i]-visible[i])/1000);
        }
        System.out.println(b);
    }
    private void tick(){
        Minecraft mc=Minecraft.getInstance();
        if(++ticks==2 && mc.getWindow()!=null)GLFW.glfwHideWindow(mc.getWindow().handle());
        if(mc.level==null||mc.player==null)return;
        if(finished){if(++limit==30)mc.stop();return;}
        int center=START+SPAN*leg;
        var player=mc.player;
        if(Math.abs(player.chunkPosition().x()-START)>LEGS*SPAN+2||Math.abs(player.chunkPosition().z()-START)>2)return;
        if(!started){marker("START",0,0);started=true;}
        var cache=mc.level.getChunkSource();
        measure(mc);
        int n=0;
        if(leg==0 || offset==SPAN*leg*16){
            for(int x=center-8;x<center+8;x++)for(int z=START-8;z<START+8;z++)
                if(cache.getChunk(x,z,false)!=null)n++;
            if(n>0&&first++==0)marker("FIRST",0,n);
            if(n==256 && Math.abs(player.getX()-center*16)<2){
                complete+=leg==0?256:SPAN*16;
                marker("READY",leg,complete);
                if(leg==LEGS){marker("DONE",leg,complete);results();finished=true;return;}
                leg++;
                if(HOLD>0 && (leg==2||leg==4||leg==6)){marker("HOLD",leg,HOLD);contention();}
            }
        }
        if(leg>0 && (offset<leg*SPAN*16 || player.getX()<START*16+leg*SPAN*16-1)){
            offset=Math.min(offset,Math.max(0,(int)(player.getX()-START*16)));
            offset=Math.min(leg*SPAN*16,offset+STRIDE);
            player.setDeltaMovement(0,0,0);
            player.setPos(START*16+offset+.5,player.getY(),START*16+.5);
            player.setYRot(-90);player.setXRot(19);
            if(offset==leg*SPAN*16)marker("ARRIVE",leg,offset);
        }
    }
}
