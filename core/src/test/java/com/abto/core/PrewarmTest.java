package com.abto.core;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class PrewarmTest {
    private Protocol.Config config(){return new Protocol.Config(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),Proof.randomKey(),Proof.randomKey(),"generator");}
    @Test void hintBindsSessionAccountWorldGeneratorAndCoordinates()throws Exception{
        var c=config();var bytes=Prewarm.encode(c,"minecraft:overworld",-512,514);var hint=Prewarm.decode(c,bytes);
        assertEquals(-512,hint.x());assertEquals(514,hint.z());assertEquals(-1,hint.revision());
        for(int i=0;i<bytes.length;i++){byte[] changed=bytes.clone();changed[i]^=1;assertThrows(Exception.class,()->Prewarm.decode(c,changed));}
        for(int field=0;field<5;field++){
            var other=new Protocol.Config(field==0?UUID.randomUUID():c.session(),field==1?UUID.randomUUID():c.player(),field==2?UUID.randomUUID():c.world(),field==3?Proof.randomKey():c.key(),field==4?Proof.randomKey():c.fingerprint(),c.generator());
            assertThrows(Exception.class,()->Prewarm.decode(other,bytes));
        }
        assertThrows(Exception.class,()->Prewarm.decode(c,Prewarm.encode(c,"minecraft:overworld",Integer.MIN_VALUE,0)));
    }
    @Test void adoptionRequiresSameWorldAccountAndExactGeneratorButFreshPlayKeys(){
        var c=config();var play=new Protocol.Config(UUID.randomUUID(),c.player(),c.world(),Proof.randomKey(),c.fingerprint(),c.generator());assertTrue(Prewarm.canAdopt(c,play));
        assertFalse(Prewarm.canAdopt(c,config()));
        assertFalse(Prewarm.canAdopt(c,new Protocol.Config(play.session(),c.player(),c.world(),play.key(),c.fingerprint(),"changed")));
    }
}
