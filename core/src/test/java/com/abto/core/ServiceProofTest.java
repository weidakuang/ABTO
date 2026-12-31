package com.abto.core;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.io.*;
import java.security.*;
import java.util.*;

final class ServiceProofTest {
    @TempDir Path tmp;
    KeyPair primary,other;
    AuthorityIssuer issuer;
    Protocol.Config config;
    @BeforeEach void create() throws Exception {
        var gen=KeyPairGenerator.getInstance("Ed25519");primary=gen.generateKeyPair();other=gen.generateKeyPair();
        var path=Files.write(tmp.resolve("server.pk8"),primary.getPrivate().getEncoded());
        issuer=AuthorityIssuer.load(path,primary.getPublic());
        config=new Protocol.Config(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),Proof.randomKey(),Proof.randomKey(),"{\"seed\":8675309}");
    }
    ServiceProof.Challenge challenge(){return new ServiceProof.Challenge(ServiceProof.Phase.PLAY,primary.getPublic());}
    byte[] answer(ServiceProof.Challenge request)throws Exception{
        return issuer.seal(ServiceProof.Phase.PLAY,AuthorityIssuer.requireChallenge(request.request()),config.encode());
    }
    @Test void allowAndConsume() throws Exception {
        var q=challenge();byte[] result=answer(q);
        assertArrayEquals(config.encode(),q.open(result).encode());
        assertThrows(GeneralSecurityException.class,()->q.open(result));
        assertThrows(IllegalStateException.class,q::request);
    }
    @Test void cannotReuseAcrossLogins()throws Exception{
        var result=answer(challenge());var fresh=challenge();fresh.request();
        assertThrows(GeneralSecurityException.class,()->fresh.open(result));
    }
    @Test void rejectWrongSignerOrPhase()throws Exception{
        var q=new ServiceProof.Challenge(ServiceProof.Phase.PLAY,other.getPublic());
        var result=answer(q);
        assertThrows(GeneralSecurityException.class,()->q.open(result));
        var early=new ServiceProof.Challenge(ServiceProof.Phase.PREWARM,primary.getPublic());
        var play=answer(early);
        assertThrows(GeneralSecurityException.class,()->early.open(play));
    }
    @Test void malformedOrModified()throws Exception{
        for(int offset:new int[]{4,10,30,48,57,89,123,-1}){
            var challenge=challenge();var packet=answer(challenge);packet[offset<0?packet.length-1:offset]^=1;
            assertThrows(GeneralSecurityException.class,()->challenge.open(packet));
        }
        var q=challenge();var p=answer(q);
        assertThrows(IOException.class,()->q.open(Arrays.copyOf(p,p.length+1)));
        var q2=challenge();q2.request();assertThrows(IOException.class,()->q2.open(config.encode()));
        var q3=challenge();var r=answer(q3);assertThrows(IOException.class,()->q3.open(Arrays.copyOf(r,r.length-1)));
    }
    @Test void badRequests(){
        assertThrows(IOException.class,()->AuthorityIssuer.requireChallenge(new Frames.Message(Frames.HELLO,0,new byte[32])));
        assertThrows(IOException.class,()->AuthorityIssuer.requireChallenge(new Frames.Message(Frames.AUTHORIZE,1,new byte[32])));
        assertThrows(IOException.class,()->AuthorityIssuer.requireChallenge(new Frames.Message(Frames.AUTHORIZE,0,new byte[31])));
    }
    @Test void provisioningMustMatch(){
        assertThrows(GeneralSecurityException.class,()->AuthorityIssuer.load(tmp.resolve("server.pk8"),other.getPublic()));
        assertThrows(GeneralSecurityException.class,()->AuthorityIssuer.load(tmp.resolve("absent"),primary.getPublic()));
    }
    @Test void noSettingsInDiagnosticStrings(){
        assertFalse(config.toString().contains("8675309"));
        assertFalse(config.generatorBinding().toString().contains("8675309"));
    }
}
