package com.abto.core;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.CertificateException;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class PortableTest {
    @TempDir Path root;
    private final Protocol.Config config=new Protocol.Config(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),Proof.randomKey(),Proof.randomKey(),"{}");
    private final String dimension="minecraft:overworld";
    private Proof.Context offer(int x){return Protocol.offer(config,9,dimension,x,0,0,Proof.randomKey());}

    private EndpointTrust endpoint(int port)throws Exception{return new EndpointTrust(root.resolve("trust"),"Example.org.",port);}
    private void handshake(ServerIdentity id,EndpointTrust trust,boolean success)throws Exception{
        var toServer=new ArrayDeque<byte[]>();var toClient=new ArrayDeque<byte[]>();
        var errors=new ArrayList<Throwable>();
        try(var server=new TlsPipe(id.context(),false,Runnable::run,toClient::add,m->{},()->{},errors::add);
            var client=new TlsPipe(TlsContexts.endpoint(trust),true,Runnable::run,toServer::add,m->{},()->{},errors::add)){
            server.start();client.start();TlsTest.pump(server,client,toServer,toClient);
            assertEquals(success,client.ready());assertEquals(success,errors.isEmpty());
        }
    }
    private PublicKey validate(ServerIdentity id)throws Exception{
        var challenge=new ServiceProof.Challenge(ServiceProof.Phase.PLAY);
        var wire=id.issuer().present(ServiceProof.Phase.PLAY,challenge.request().body(),config.encode());
        assertEquals(config.player(),challenge.open(wire).player());
        assertThrows(SignatureException.class,()->challenge.open(wire));
        return challenge.verifiedKey();
    }
    @Test void sameClientTwoServersRestartChangeRefusalAndPartialKeys()throws Exception{
        var a=ServerIdentity.start(root.resolve("a"));var b=ServerIdentity.start(root.resolve("b"));
        assertNotEquals(a.pins(),b.pins());
        var first=endpoint(25565);var second=endpoint(25566);
        handshake(a,first,true);assertFalse(Files.exists(first.file()));
        var invalid=new ServiceProof.Challenge(ServiceProof.Phase.PREWARM);
        var wire=b.issuer().present(ServiceProof.Phase.PLAY,invalid.request().body(),config.encode());
        assertThrows(SignatureException.class,()->invalid.open(wire));
        assertThrows(SignatureException.class,invalid::verifiedKey);
        assertFalse(Files.exists(first.file()));
        assertTrue(first.confirm(validate(a)));
        assertEquals(a.pins(),Files.readString(first.file()));
        handshake(b,second,true);assertTrue(second.confirm(validate(b)));
        var restarted=ServerIdentity.start(root.resolve("a"));
        assertEquals(a.pins(),restarted.pins());
        var known=new EndpointTrust(root.resolve("trust"),"example.org",25565);
        handshake(restarted,known,true);assertFalse(known.confirm(validate(a)));
        assertThrows(CertificateException.class,()->known.confirm(validate(b)));
        assertTrue(known.failure("").contains("service identity changed"));
        var impostor=endpoint(25565);handshake(b,impostor,false);
        assertTrue(impostor.failure("").contains("TLS identity changed"));
        assertEquals(a.pins(),Files.readString(first.file()));
        Files.writeString(first.file(),"incomplete");
        assertThrows(IOException.class,()->endpoint(25565));
        Files.delete(root.resolve("a/identity/authority.pk8"));
        assertThrows(IOException.class,()->ServerIdentity.start(root.resolve("a")));
        Files.move(root.resolve("b/identity"),root.resolve("saved"));
        assertThrows(IOException.class,()->ServerIdentity.start(root.resolve("b")));
    }
    @Test void firstConnectionRaceAndPreEnrollment()throws Exception{
        var first=ServerIdentity.start(root.resolve("a"));var other=ServerIdentity.start(root.resolve("b"));
        var a=endpoint(25565);var b=endpoint(25565);
        handshake(first,a,true);handshake(other,b,true);a.confirm(validate(first));
        assertThrows(CertificateException.class,()->b.confirm(validate(other)));
        var policy="abto.requireKnownServers";String original=System.getProperty(policy);
        try{
            System.setProperty(policy,"true");
            handshake(first,endpoint(25566),false);
            var saved=endpoint(25565);handshake(first,saved,true);assertFalse(saved.confirm(validate(first)));
        }finally{if(original==null)System.clearProperty(policy);else System.setProperty(policy,original);}
    }
    @Test void warmHintAuthenticatedAndBounded()throws Exception{
        var positions=new ArrayList<Long>();for(int i=0;i<256;i++)positions.add((long)i);
        for(var values:List.of(positions,positions.subList(0,6),List.of(0L))){
            var old=new ChunkDemand(1,dimension,values);
            var warm=new ChunkDemand(1,dimension,values,new HashSet<>(values));
            byte[] wire=warm.encodeAround(config,0,0);
            assertEquals(old.encodeAround(config,0,0).length+(values.size()+7)/8,wire.length);
            assertEquals(warm,ChunkDemand.decode(config,wire));wire[wire.length-33]^=1;
            assertThrows(IOException.class,()->ChunkDemand.decode(config,wire));
        }
        assertThrows(IllegalArgumentException.class,()->new ChunkDemand(1,dimension,positions,Set.of(300L)));
    }
    @Test void cacheNeverCrossesOwnerOrWorldAndEvictsOldEntries(){
        var data=new Snapshot(Map.of(0,new byte[1024]));
        var cache=new VerifiedCache(3,2L*data.size());cache.bind("a",config);
        cache.remember(offer(1),data);cache.remember(offer(2),data);cache.remember(offer(3),data);
        assertEquals(Set.of(2L,3L),cache.hints(dimension,List.of(1L,2L,3L)));
        assertTrue(cache.hints("minecraft:the_nether",List.of(2L)).isEmpty());
        cache.bind("a",config);assertSame(data,cache.take(offer(2)));assertNull(cache.take(offer(2)));
        assertEquals(data.size(),cache.bytes());
        cache.bind("b",config);assertNull(cache.take(offer(3)));assertEquals(0,cache.bytes());
        cache.remember(offer(4),data);
        cache.bind("b",new Protocol.Config(config.session(),config.player(),UUID.randomUUID(),config.key(),config.fingerprint(),"{}"));
        assertNull(cache.take(offer(4)));
        var disabled=new VerifiedCache(100,0);disabled.bind("a",config);disabled.remember(offer(2),data);assertEquals(0,disabled.bytes());
    }
    @Test void fullChunkNeedsNewProofAndBoundedExactDecoding()throws Exception{
        var old=offer(-9);
        var next=Protocol.offer(config,9,dimension,-9,0,Recovery.REVISION,Proof.randomKey());
        byte[] random=new byte[65536];new Random(22).nextBytes(random);
        for(byte[] data:List.of(random,new byte[280000])){
            var frozen=new Snapshot(Map.of(0,data));
            var body=Recovery.encode(next,frozen);
            var context=Recovery.context(config,9,old,body);
            assertArrayEquals(next.encode(),context.encode());assertTrue(frozen.sameContent(Recovery.decode(body)));
            assertFalse(Proof.verify(config.key(),context,frozen.digest(),Proof.create(config.key(),old,frozen.digest())));
            assertThrows(IOException.class,()->Recovery.context(config,10,old,body));
            assertThrows(IOException.class,()->Recovery.context(config,9,next,body));
            assertThrows(IOException.class,()->Recovery.decode(Arrays.copyOf(body,body.length+1)));
            assertThrows(IOException.class,()->Recovery.decode(Arrays.copyOf(body,body.length-1)));
            body[32]=4;
            assertThrows(IOException.class,()->Recovery.context(config,9,old,body));
            assertArrayEquals(next.encode(),Recovery.context(config,9,old,body,true).encode());
            assertThrows(IOException.class,()->Recovery.context(config,9,next,body,true));
            body[32]=2;assertThrows(IOException.class,()->Recovery.decode(body));
        }
        var bomb=Compression.compress(new byte[Snapshot.MAX_BYTES+1]);
        var bad=new byte[33+bomb.length];bad[32]=1;System.arraycopy(bomb,0,bad,33,bomb.length);
        assertThrows(IOException.class,()->Recovery.decode(bad));
    }
}
