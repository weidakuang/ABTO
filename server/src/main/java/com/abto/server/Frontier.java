package com.abto.server;

import com.abto.server.mixin.TicketAccess;
import com.abto.minecraft.TiledNoiseGenerator;
import com.abto.core.FrontierPolicy;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

final class Frontier {
    private static Frontier active;
    private static java.lang.ref.WeakReference<ServerRuntime.Session> tracked;
    private static ChunkPos lastCenter;
    private final ServerRuntime.Session session;
    private final ServerLevel level;
    private final ChunkPos origin;
    private final int max;
    private final FrontierPolicy plan;
    private Frontier(ServerRuntime.Session session,int max){
        this.session=session;this.level=session.player.level();this.origin=session.player.chunkPosition();
        this.max=max;plan=new FrontierPolicy(max,System.nanoTime());apply(plan.radius());
    }
    private void apply(int next){
        ((TicketAccess)level.getChunkSource().chunkMap.getDistanceManager()).abto$loadRadius(next);
        com.abto.minecraft.Measurements.pipeline("frontier_radius_"+next,System.nanoTime());
    }
    static void start(ServerRuntime.Session session){
        restore();
        var server=ServerRuntime.server();
        if(!session.strict||server.getPlayerList().getPlayerCount()!=1||!(session.player.level().getChunkSource().getGenerator() instanceof TiledNoiseGenerator))return;
        int max=server.getPlayerList().getViewDistance();
        if(max>=10&&max<=32&&session.player.requestedViewDistance()>=10)active=new Frontier(session,max);
    }
    static void restore(){
        if(active==null)return;
        var a=active;active=null;
        a.apply(a.level.getServer().getPlayerList().getViewDistance());
    }
    private static void trackRelocation(){
        var participants=ServerRuntime.sessions();
        if(participants.size()!=1){
            tracked=null;lastCenter=null;
            return;
        }
        var s=participants.iterator().next();
        if(!s.strict||!s.ready||s.closed||!s.localGeneration){
            tracked=null;lastCenter=null;
            return;
        }
        var center=s.player.chunkPosition();
        if(tracked==null||tracked.get()!=s){
            tracked=new java.lang.ref.WeakReference<>(s);
        }else if(lastCenter!=null && FrontierPolicy.disjoint(lastCenter.x(),lastCenter.z(),center.x(),center.z(),
                s.player.level().getServer().getPlayerList().getViewDistance())){
            start(s);
        }
        lastCenter=center;
    }
    static void tick(){
        trackRelocation();
        var a=active;
        if(a==null)return;
        var s=a.session;var players=a.level.getServer().getPlayerList();
        long now=System.nanoTime();
        boolean stationary=!s.closed&&s.connection.isConnected()&&s.player.level()==a.level
                &&s.player.chunkPosition().equals(a.origin)&&s.player.requestedViewDistance()>=10;
        if(a.plan.restore(players.getViewDistance(),players.getPlayerCount(),stationary,now)){restore();return;}
        if(!s.localGeneration||!s.ready||s.demand.isEmpty()||!s.player.getChunkTrackingView().contains(a.origin)||!a.plan.begin(s.initials.size(),now))return;
        for(var p:s.initials.values())a.plan.record(a.origin.getChessboardDistance((int)p.position,(int)(p.position>>32)));
        int before=a.plan.radius(),desired=a.plan.advance();
        if(desired>=a.max)restore();
        else if(desired>before)a.apply(desired);
    }
}
