package com.abto.gametest;

import java.util.*;
import net.minecraft.world.level.ChunkPos;

final class NativeFeatureAdmissionTest {
    static void run(){
        var a=new ChunkPos(0,0);var b=new ChunkPos(1,0);var far=new ChunkPos(100,100);
        var q=new NativeFeatureAdmission(16,1024,1,true);
        q.offer(a,0);expect(a,q.poll());q.offer(far,10);q.offer(b,10);expect(b,q.poll());
        q.offer(new ChunkPos(2,0),10);q.reprioritize(p->p.equals(far)?-10:10);expect(far,q.poll());
        if(!q.cancelPending(new ChunkPos(2,0))||q.cancelPending(a))throw new AssertionError("pending cancellation changed active ownership");
        if(q.active()!=3)throw new AssertionError("active ownership released before drain");
        for(var p:List.of(a,b,far))q.drained(p);
        empty(q);
        // Distant footprints fill the budget. A lower priority local request
        // could fit, but must not jump ahead of the urgent distant request.
        for(int i=0;i<5;i++){var p=new ChunkPos(i*100,0);q.offer(p,0);expect(p,q.poll());}
        var urgent=new ChunkPos(500,0);q.offer(urgent,-1);q.offer(b,10);
        if(q.poll()!=null||q.held(0)!=245)throw new AssertionError("capacity or urgent ordering bypassed");
        q.drained(a);expect(urgent,q.poll());
        q.cancelPending(b);for(int i=1;i<=5;i++)q.drained(new ChunkPos(i*100,0));empty(q);
        // Independent footprint union, changing priorities and pending removals.
        var roots=new ArrayList<ChunkPos>();for(int x=-16;x<16;x++)for(int z=-16;z<16;z++){var p=new ChunkPos(x,z);roots.add(p);q.offer(p,Math.max(Math.abs(x),Math.abs(z)));}
        var active=new ArrayList<ChunkPos>();int completed=0,polls=0;
        while(q.pending()!=0||q.active()!=0){
            ChunkPos p;while((p=q.poll())!=null){active.add(p);polls++;}
            if(active.isEmpty())throw new AssertionError("admission deadlocked without active work");
            for(int kind=0;kind<3;kind++){
                int radius=3-kind;var union=new HashSet<ChunkPos>();
                for(var root:active)for(int dx=-radius;dx<=radius;dx++)for(int dz=-radius;dz<=radius;dz++)union.add(new ChunkPos(root.x()+dx,root.z()+dz));
                if(union.size()!=q.held(kind)||union.size()>new int[]{256,196,100}[kind])throw new AssertionError("footprint accounting differs");
            }
            p=active.remove(active.size()/2);q.drained(p);completed++;
            if(completed==128)q.reprioritize(v->Math.max(Math.abs(v.x()-8),Math.abs(v.z()+8)));
        }
        if(polls!=1024||completed!=1024)throw new AssertionError("lost or repeated requests");empty(q);
        System.out.println("ABTO_NATIVE_FEATURE_ADMISSION_PASS priority_before_locality=true bounded_footprints=true cancellation_retains_active=true movement_reorders_pending=true roots=1024 no_history=true");
    }
    private static void expect(ChunkPos expected,ChunkPos actual){if(!expected.equals(actual))throw new AssertionError("admission order "+expected+" != "+actual);}
    private static void empty(NativeFeatureAdmission q){if(q.active()!=0||q.pending()!=0||q.held(0)!=0||q.held(1)!=0||q.held(2)!=0)throw new AssertionError("admission metadata leaked");}
}
