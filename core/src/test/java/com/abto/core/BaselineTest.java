package com.abto.core;

import java.io.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BaselineTest {
    @Test void changedBuildingCanBePatchedWithoutServerHoldingItsGeneratedBaseline()throws Exception {
        var base=new Snapshot(Map.of(0,new byte[]{1},1,new byte[]{2,3},2,new byte[]{4},255,new byte[]{8}));
        var target=new Snapshot(Map.of(0,new byte[]{1},1,new byte[]{2,7},3,new byte[]{9},255,new byte[]{6}));
        var description=Baseline.decode(Baseline.of(base).encode());
        var patch=Delta.decode(Delta.fromBaseline(description,target).encode());
        var result=patch.apply(base);
        assertEquals(target.keys(),result.keys());for(int key:target.keys())assertArrayEquals(target.part(key),result.part(key));
        assertThrows(IOException.class,()->patch.apply(target));
    }
    @Test void dishonestManifestCannotMakeHonestClientInstallWrongBuilding()throws Exception {
        var base=new Snapshot(Map.of(0,new byte[]{1},1,new byte[]{2}));
        var target=new Snapshot(Map.of(0,new byte[]{1},1,new byte[]{3}));
        byte[] forged=Baseline.of(target).encode();System.arraycopy(base.digest(),0,forged,0,32);
        var patch=Delta.fromBaseline(Baseline.decode(forged),target);
        assertThrows(IOException.class,()->patch.apply(base));
    }
    @Test void compressedSelectionIncludesManifestTrafficAndMayPreferFull()throws Exception {
        var r=new Random(42);var a=new byte[100000];r.nextBytes(a);var b=a.clone();b[1]^=1;
        var base=new Snapshot(Map.of(0,a,1,new byte[]{1}));var target=new Snapshot(Map.of(0,a,1,new byte[]{2}));
        var patch=Delta.fromBaseline(Baseline.of(base),target);
        assertEquals(Compression.Kind.DELTA,Compression.choosePatchForVanilla(patch,b,256,Baseline.of(base).encode().length+256).kind());
        assertEquals(Compression.Kind.FULL,Compression.choosePatchForVanilla(patch,new byte[10000],256,512).kind());
    }
    @Test void manifestIsBoundedCanonicalAndMacBindsAllPartsAndContext()throws Exception {
        var snapshot=new Snapshot(Map.of(0,new byte[]{1},255,new byte[]{2}));var bytes=Baseline.of(snapshot).encode();
        assertArrayEquals(bytes,Baseline.decode(bytes).encode());
        assertThrows(IOException.class,()->Baseline.decode(new byte[Baseline.MAX_BYTES+1]));
        var duplicate=bytes.clone();System.arraycopy(duplicate,36,duplicate,72,4);
        assertThrows(IOException.class,()->Baseline.decode(duplicate));
        var c=new Proof.Context(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID(),"minecraft:overworld",1,2,3,4,new byte[32],Proof.randomKey());
        var key=Proof.randomKey();var mac=Proof.create(key,c,Baseline.commitment(bytes));
        bytes[bytes.length-1]^=1;
        assertFalse(Proof.verify(key,c,Baseline.commitment(bytes),mac));
        assertFalse(Proof.verify(key,c,snapshot.digest(),mac));
    }
}
