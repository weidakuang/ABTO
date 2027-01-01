package com.abto.gametest;

import com.abto.minecraft.AuthorityDescriptor;
import com.abto.minecraft.generation.MemoryGeneration;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.gametest.framework.GameTestHelper;

public final class PristineDigestTest {
    private PristineDigestTest(){}
    public static void run(GameTestHelper test){
        var owner=test.getLevel().getServer();
        var engine=new MemoryGeneration(AuthorityDescriptor.of(owner),owner,true,true);
        MessageDigest digest;
        try{digest=MessageDigest.getInstance("SHA-256");}
        catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
        CompletableFuture<Void> done=CompletableFuture.completedFuture(null);
        for(int i=0;i<3;i++){
            int center=65536+128*i;
            for(int x=center-8;x<center+8;x++){
                int column=x;
                done=done.thenCompose(ignored->{
                    var row=new java.util.ArrayList<CompletableFuture<com.abto.core.Snapshot>>();
                    for(int z=center-8;z<center+8;z++)
                        row.add(NoiseGenerationTest.generateReleased(engine,"minecraft:overworld",column,z));
                    return CompletableFuture.allOf(row.toArray(CompletableFuture[]::new))
                        .thenRun(()->row.forEach(s->digest.update(s.join().digest())));
                });
            }
        }
        var finish=done.orTimeout(240,TimeUnit.SECONDS);
        var handled=new AtomicBoolean();
        test.onEachTick(()->{
            if(!finish.isDone()||!handled.compareAndSet(false,true))return;
            try{
                finish.join();
                System.out.println("ABTO_PRISTINE_DIGEST_PASS samples=768 digest="+HexFormat.of().formatHex(digest.digest()));
                test.succeed();
            }catch(Throwable error){
                error.printStackTrace();test.fail("ABTO pristine generation failed");
            }finally{engine.close();}
        });
    }
}
