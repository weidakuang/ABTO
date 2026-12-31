package com.abto.gametest;

import com.abto.minecraft.mixin.GenerationRequests;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Fault injection never stops or changes flags on the real GameTest server. */
final class NativeFeatureOwnerTest {
    static void run(ServerLevel level){
        var server=level.getServer();var live=new NativeFeatureOwner(server);
        if(!await(live.call(server::isSameThread)))throw new AssertionError("live owner handoff lost thread");
        var queue=new ArrayDeque<Runnable>();var accepting=new AtomicBoolean(true);var isOwner=new AtomicBoolean(false);var writes=new AtomicInteger();
        var manual=new NativeFeatureOwner(queue::add,accepting::get,isOwner::get);
        var cancelled=manual.call(writes::incrementAndGet);cancelled.cancel(false);isOwner.set(true);queue.remove().run();
        if(writes.get()!=0)throw new AssertionError("cancelled queued owner task ran");
        var queued=manual.call(writes::incrementAndGet);accepting.set(false);queue.remove().run();rejected(queued);
        rejected(manual.call(writes::incrementAndGet));if(!queue.isEmpty())throw new AssertionError("stopped owner accepted scheduling");
        accepting.set(true);isOwner.set(false);
        var inlined=new NativeFeatureOwner(Runnable::run,accepting::get,isOwner::get);rejected(inlined.call(writes::incrementAndGet));
        var raced=new NativeFeatureOwner(r->{accepting.set(false);r.run();},accepting::get,()->true);rejected(raced.call(writes::incrementAndGet));
        accepting.set(true);
        rejected(new NativeFeatureOwner(r->{throw new RejectedExecutionException("test transport rejection");},()->true,()->true).call(writes::incrementAndGet));
        if(writes.get()!=0)throw new AssertionError("rejected owner task mutated state");
        // Verify the actual base completion/release path, with a simulated dead
        // owner. Keep the real server alive to independently inspect its ticket.
        var alive=new AtomicBoolean(true);var nativeResult=new CompletableFuture<ChunkResult<ChunkAccess>>();
        var boundary=new NativeFeatureOwner(server::executeIfPossible,alive::get,server::isSameThread);
        var scope=new NativeFeatureBases(level,1,p->nativeResult,false,boundary);var pos=new ChunkPos(22528,-22528);
        var lease=await(scope.acquire(List.of(pos)));var ticket=new Ticket(TestRegistration.baseTicket(),ChunkLevel.byStatus(ChunkStatus.CARVERS));
        try{
            alive.set(false);
            // This method runs on the coordinator, not the server owner, just as
            // a delayed native generation callback would during shutdown.
            if(server.isSameThread())throw new AssertionError("fault injection must be off-owner");
            nativeResult.completeExceptionally(new IllegalStateException("late native result"));
            rejected(lease.ready());rejected(lease.release());rejected(scope.close());
            if(scope.copies()!=0||scope.liveEntries()!=1||scope.tickets()!=1)throw new AssertionError("late worker retired/copied native state");
            await(live.call(()->{
                if(((GenerationRequests)level.getChunkSource()).abto$tickets().getTickets(pos.pack()).stream().noneMatch(t->t.getType()==ticket.getType()&&t.getTicketLevel()==ticket.getTicketLevel()))throw new AssertionError("late worker removed actual native ticket");
                return null;
            }));
        }finally{
            // Simulated-stop fixture only: the real server was deliberately not
            // stopped, so remove this one test-owned ticket on its live owner.
            await(live.call(()->{((GenerationRequests)level.getChunkSource()).abto$tickets().removeTicket(ticket,pos);return null;}));
        }
        System.out.println("ABTO_NATIVE_FEATURE_OWNER_PASS live_owner=true stop_before_dispatch=true stop_after_dispatch=true off_owner_inline_rejected=true cancelled_task_skipped=true late_base_completion_rejected=true native_ticket_untouched_by_worker=true clean_drain_not_claimed=true");
    }
    private static <T>T await(CompletableFuture<T> f){try{return f.get(15,TimeUnit.SECONDS);}catch(Exception e){throw new AssertionError("owner future",e);}}
    private static void rejected(CompletableFuture<?> f){
        try{f.get(15,TimeUnit.SECONDS);throw new AssertionError("owner rejection lost");}
        catch(ExecutionException e){for(Throwable t=e;t!=null;t=t.getCause())if(t instanceof RejectedExecutionException)return;throw new AssertionError("wrong owner error",e);}
        catch(Exception e){throw new AssertionError("owner rejection did not settle",e);}
    }
}
