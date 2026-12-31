package com.abto.server;

import com.abto.minecraft.*;
import com.abto.minecraft.mixin.GenerationRequests;
import java.util.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Bounded native working chunks for connected players, never a snapshot or disk cache. */
public final class AuthorityResidency implements AutoCloseable {
    // Ordered dependencies can traverse eight lower ranks at two chunks per edge.
    static final int HALO=16,MAX_CHUNKS=4096;
    public record View(ServerLevel level,int x,int z,int radius){
        public View{Objects.requireNonNull(level);if(radius<0||radius>48)throw new IllegalArgumentException("residency radius");}
        boolean contains(Key key){return level==key.level&&Math.abs((long)x-key.position.x())<=radius&&Math.abs((long)z-key.position.z())<=radius;}
    }
    private record Key(ServerLevel level,ChunkPos position){}
    private final MinecraftServer owner;
    private final int limit;
    private Set<View> views=Set.of();
    private final Set<Key> held=new HashSet<>();
    private boolean closed;
    private long admitted,released,rejected;
    AuthorityResidency(MinecraftServer owner){this(owner,MAX_CHUNKS);}
    AuthorityResidency(MinecraftServer owner,int limit){this.owner=Objects.requireNonNull(owner);if(limit<1||limit>MAX_CHUNKS)throw new IllegalArgumentException("residency limit");this.limit=limit;}
    private void requireOwner(){if(!owner.isSameThread())throw new IllegalStateException("authority residency outside world owner");}
    private boolean needed(Key key){for(var view:views)if(view.contains(key))return true;return false;}
    public void views(Collection<View> current){
        requireOwner();if(closed)return;
        var next=Set.copyOf(current);if(next.equals(views))return;
        for(var view:next)if(view.level.getServer()!=owner)throw new IllegalArgumentException("foreign residency world");
        views=next;
        for(var iterator=held.iterator();iterator.hasNext();){var key=iterator.next();if(!needed(key)){remove(key);iterator.remove();}}
    }
    public void retain(ServerLevel level,ChunkPos position){
        if(level.getServer()!=owner)return;
        requireOwner();if(closed)return;
        var key=new Key(level,position);if(!needed(key)||held.contains(key))return;
        if(held.size()>=limit){rejected++;Measurements.pipeline("authority_residency_capacity_rejected",System.nanoTime());return;}
        level.getChunkSource().addTicket(ticket(),position);held.add(key);admitted++;
    }
    private static Ticket ticket(){return new Ticket(WorldgenRules.authorityDecorationTicket(),ChunkLevel.byStatus(ChunkStatus.FEATURES));}
    private void remove(Key key){((GenerationRequests)key.level.getChunkSource()).abto$tickets().removeTicket(ticket(),key.position);released++;}
    public int retained(){requireOwner();return held.size();}
    public long capacityRejected(){requireOwner();return rejected;}
    @Override public void close(){
        requireOwner();if(closed)return;closed=true;
        for(var key:held)remove(key);held.clear();views=Set.of();
        com.mojang.logging.LogUtils.getLogger().info("ABTO authority residency closed: admitted={}, released={}, rejected={}, remaining=0",admitted,released,rejected);
    }
}
