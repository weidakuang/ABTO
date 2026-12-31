package com.abto.server;

import com.abto.minecraft.WorldgenRules;
import com.abto.minecraft.mixin.GenerationRequests;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Checks actual native ticket ownership, not only the manager's counters. */
public final class AuthorityResidencyTest {
    private static void check(boolean value,String detail){if(!value)throw new AssertionError(detail);}
    private static long tickets(ServerLevel level,ChunkPos pos){return ((GenerationRequests)level.getChunkSource()).abto$tickets().getTickets(pos.pack()).stream().filter(t->t.getType()==WorldgenRules.authorityDecorationTicket()).count();}
    public static void run(ServerLevel level){
        var owner=level.getServer();var nether=owner.getLevel(net.minecraft.world.level.Level.NETHER);
        var a=new ChunkPos(4096,4096);var b=new ChunkPos(4097,4096);var c=new ChunkPos(4098,4096);
        var manager=new AuthorityResidency(owner,2);
        try{
            var type=WorldgenRules.authorityDecorationTicket();
            check(type.doesLoad()&&!type.persist()&&!type.doesSimulate()&&!type.shouldKeepDimensionActive(),"working tickets persist or advance simulation");
            manager.retain(level,a);check(manager.retained()==0&&tickets(level,a)==0,"uninterested generation retained");
            var left=new AuthorityResidency.View(level,4096,4096,4);var overlap=new AuthorityResidency.View(level,4097,4096,4);
            manager.views(List.of(left,overlap));manager.retain(level,a);manager.retain(level,b);manager.retain(level,a);manager.retain(level,c);
            check(manager.retained()==2&&manager.capacityRejected()==1&&tickets(level,a)==1&&tickets(level,b)==1&&tickets(level,c)==0,"limit/duplicate admission");
            manager.views(List.of(overlap));check(manager.retained()==2&&tickets(level,a)==1,"one player leaving released another player's working chunk");
            var dependency=new Ticket(WorldgenRules.dependencyTicket(),ChunkLevel.byStatus(ChunkStatus.FEATURES));
            level.getChunkSource().addTicket(dependency,a);
            manager.views(List.of(new AuthorityResidency.View(level,8000,8000,4)));
            check(manager.retained()==0&&tickets(level,a)==0&&tickets(level,b)==0,"movement did not release tickets");
            check(((GenerationRequests)level.getChunkSource()).abto$tickets().getTickets(a.pack()).stream().anyMatch(t->t.getType()==WorldgenRules.dependencyTicket()),"released another lifecycle's dependency");
            ((GenerationRequests)level.getChunkSource()).abto$tickets().removeTicket(dependency,a);
            manager.views(List.of(left,new AuthorityResidency.View(nether,4096,4096,4)));
            manager.retain(level,a);manager.retain(nether,a);check(manager.retained()==2,"same coordinate in different dimensions merged");
            manager.views(List.of(new AuthorityResidency.View(nether,4096,4096,4)));
            check(tickets(level,a)==0&&tickets(nether,a)==1&&manager.retained()==1,"dimension change released wrong world");
            manager.views(List.of());check(manager.retained()==0&&tickets(nether,a)==0,"disconnect did not release");
            manager.views(List.of(left));manager.retain(level,c);check(tickets(level,c)==1,"capacity was not recovered");
            try{
                boolean rejected=CompletableFuture.supplyAsync(()->{try{manager.retain(level,a);return false;}catch(IllegalStateException expected){return true;}}).get(5,TimeUnit.SECONDS);
                check(rejected,"off-owner mutation accepted");
            }catch(Exception error){throw new RuntimeException(error);}
            manager.close();manager.close();manager.views(List.of(left));manager.retain(level,a);
            check(manager.retained()==0&&tickets(level,a)==0&&tickets(level,c)==0,"stop/late completion revived a ticket");
            System.out.println("ABTO_AUTHORITY_RESIDENCY_PASS native_tickets=true limit=true shared_views=true movement=true dimensions=true disconnect=true stop=true late_completion=true owner_guard=true");
        }finally{manager.close();}
    }
}
