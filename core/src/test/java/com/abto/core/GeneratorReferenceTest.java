package com.abto.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GeneratorReferenceTest {
    private Protocol.Config config(){return new Protocol.Config(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),Proof.randomKey(),Proof.randomKey(),"{\"seed\":771928374610982373,\"rules\":\"ordered_v1\"}");}
    @Test void playReferenceOmitsGeneratorAndUsesFreshSessionCredentials()throws Exception {
        var early=config();var binding=early.generatorBinding();
        var play=new Protocol.Config(UUID.randomUUID(),early.player(),early.world(),Proof.randomKey(),early.fingerprint(),early.generator());
        byte[] encoded=play.encodeReference(binding);var decoded=Protocol.Config.decode(encoded);
        assertTrue(decoded.generatorReference());assertEquals("",decoded.generator());
        assertEquals(120,encoded.length); // v12: version + 3 UUIDs + key + fingerprint + empty-string length
        assertFalse(new String(encoded,StandardCharsets.ISO_8859_1).contains("771928374610982373"));
        early.destroy(); // The connection binding must not reuse retired prewarm keys.
        var resolved=decoded.resolveGenerator(binding);
        assertEquals(play.generator(),resolved.generator());assertEquals(play.session(),resolved.session());
        assertArrayEquals(play.key(),resolved.key());assertArrayEquals(play.fingerprint(),resolved.fingerprint());
        decoded.destroy();assertArrayEquals(play.key(),resolved.key());
    }
    @Test void wrongWorldPlayerFingerprintAndMissingReceiptCannotResolve()throws Exception {
        var full=config();var ref=Protocol.Config.decode(full.encodeReference(full.generatorBinding()));
        assertThrows(IOException.class,()->ref.resolveGenerator(null));
        for(int field=0;field<3;field++){
            var wrong=new Protocol.GeneratorBinding(field==0?UUID.randomUUID():full.player(),field==1?UUID.randomUUID():full.world(),field==2?Proof.randomKey():full.fingerprint(),full.generator());
            assertThrows(IOException.class,()->ref.resolveGenerator(wrong));
            assertThrows(IllegalArgumentException.class,()->full.encodeReference(wrong));
        }
        var changed=new Protocol.GeneratorBinding(full.player(),full.world(),full.fingerprint(),"different");
        assertThrows(IllegalArgumentException.class,()->full.encodeReference(changed));
        assertSame(full,full.resolveGenerator(null)); // No prewarm: one ordinary configuration.
    }
    @Test void chunkOffersNeverContainOrResendGenerator() {
        var full=config();byte[] challenge=new byte[32];
        var other=new Protocol.Config(full.session(),full.player(),full.world(),full.key(),full.fingerprint(),"another-generator");
        var a=Protocol.offer(full,1,"minecraft:overworld",2,3,0,challenge);
        var b=Protocol.offer(other,1,"minecraft:overworld",2,3,0,challenge);
        assertArrayEquals(Protocol.encodeOffer(a),Protocol.encodeOffer(b));
        assertFalse(new String(Protocol.encodeOffer(a),StandardCharsets.ISO_8859_1).contains("seed"));
    }
}
