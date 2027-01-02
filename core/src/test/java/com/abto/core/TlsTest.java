package com.abto.core;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.security.KeyStore;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class TlsTest {
    @TempDir Path temp;
    @Test void realTlsHandshakePinningFragmentationAndApplicationData() throws Exception {
        Path store = temp.resolve("test.p12");
        var process = new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","keytool").toString(),
                "-genkeypair","-alias","abto","-keyalg","EC","-groupname","secp256r1","-storetype","PKCS12",
                "-keystore",store.toString(),"-storepass","test-only-password","-dname","CN=ABTO test","-validity","1").redirectErrorStream(true).start();
        String output = new String(process.getInputStream().readAllBytes()); assertEquals(0,process.waitFor(),output);
        var ks = KeyStore.getInstance("PKCS12"); try(var in = Files.newInputStream(store)){ks.load(in,"test-only-password".toCharArray());}
        byte[] pin = Snapshot.sha256(ks.getCertificate("abto").getPublicKey().getEncoded());
        var serverContext = ServerIdentity.load(store,"test-only-password".toCharArray());
        var c2s = new ArrayDeque<byte[]>(); var s2c = new ArrayDeque<byte[]>();
        var errors = new ArrayList<Throwable>(); var received = new ArrayList<Frames.Message>(); var opens = new AtomicInteger();
        try(var server = new TlsPipe(serverContext,false,Runnable::run,s2c::add,received::add,opens::incrementAndGet,errors::add);
            var client = new TlsPipe(TlsContexts.client(pin),true,Runnable::run,c2s::add,received::add,opens::incrementAndGet,errors::add)) {
            server.start(); client.start(); pump(server,client,c2s,s2c);
            assertTrue(errors.isEmpty(), errors.toString()); assertTrue(server.ready()); assertTrue(client.ready()); assertEquals(2,opens.get());
            byte[] data = new byte[100_000];new Random(1).nextBytes(data);
            server.send(new Frames.Message(Frames.DELTA,1,data));pump(server,client,c2s,s2c);
            assertTrue(errors.isEmpty(),errors.toString());assertArrayEquals(data,received.getFirst().body());
            client.send(new Frames.Message(Frames.PROOF,1,new byte[64]));pump(server,client,c2s,s2c);
            assertEquals(64,received.getLast().body().length);assertTrue(errors.isEmpty(),errors.toString());
            var batch=new ArrayList<Frames.Message>();
            for(int id=1;id<=32;id++){
                batch.add(new Frames.Message(Frames.PROOF,id,new byte[64]));
                batch.add(new Frames.Message(Frames.RELEASE,id,new byte[0]));
            }
            int prior=received.size();
            client.sendBatch(batch);assertEquals(1,c2s.size());
            pump(server,client,c2s,s2c);
            assertEquals(prior+batch.size(),received.size());
            for(int i=0;i<batch.size();i++){
                var expected=batch.get(i);var actual=received.get(prior+i);
                assertEquals(expected.type(),actual.type());assertEquals(expected.request(),actual.request());
                assertArrayEquals(expected.body(),actual.body());
            }
            byte[] manifest=new byte[Baseline.MAX_BYTES+32];new Random(2).nextBytes(manifest);
            client.send(new Frames.Message(Frames.BASELINE,1,manifest));pump(server,client,c2s,s2c);
            assertArrayEquals(manifest,received.getLast().body());assertTrue(errors.isEmpty(),errors.toString());
            client.send(new Frames.Message(Frames.PROOF,2,data));pump(server,client,c2s,s2c);
            assertFalse(server.ready());assertFalse(errors.isEmpty(),"oversized client upload must fail before allocation");
        }
        for(boolean serverOffers:List.of(false,true))for(boolean clientOffers:List.of(false,true)){
            c2s.clear();s2c.clear();errors.clear();
            try(var server=new TlsPipe(serverContext,false,Runnable::run,s2c::add,m->{},()->{},errors::add,serverOffers);
                var client=new TlsPipe(TlsContexts.client(pin),true,Runnable::run,c2s::add,m->{},()->{},errors::add,clientOffers)){
                assertFalse(server.compactRecovery());assertFalse(client.compactRecovery());
                server.start();client.start();pump(server,client,c2s,s2c);
                assertTrue(errors.isEmpty(),errors.toString());assertTrue(server.ready()&&client.ready());
                assertEquals(serverOffers&&clientOffers,server.compactRecovery());
                assertEquals(server.compactRecovery(),client.compactRecovery());
            }
        }
        c2s.clear();s2c.clear();errors.clear();
        try(var server = new TlsPipe(serverContext,false,Runnable::run,s2c::add,m->{},()->{},errors::add);
            var impostorClient = new TlsPipe(TlsContexts.client(new byte[32]),true,Runnable::run,c2s::add,m->{},()->{},errors::add)) {
            server.start();impostorClient.start();pump(server,impostorClient,c2s,s2c);
            assertFalse(impostorClient.ready());assertFalse(errors.isEmpty());
        }
    }
    static void pump(TlsPipe server,TlsPipe client,Deque<byte[]> c2s,Deque<byte[]> s2c) {
        for(int n=0;n<1000 && (!c2s.isEmpty()||!s2c.isEmpty());n++) {
            if(!c2s.isEmpty())fragment(server,c2s.remove());
            if(!s2c.isEmpty())fragment(client,s2c.remove());
        }
        assertTrue(c2s.isEmpty()&&s2c.isEmpty(),"handshake did not quiesce");
    }
    private static void fragment(TlsPipe peer,byte[] record) {
        for(int i=0;i<record.length;i+=137)peer.receive(Arrays.copyOfRange(record,i,Math.min(record.length,i+137)));
    }
}
