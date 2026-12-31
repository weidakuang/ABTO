package com.abto.core;

import org.junit.jupiter.api.Test;
import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class CoreTest {
    private Snapshot building(int changed) {
        var parts = new TreeMap<Integer, byte[]>();
        var random = new Random(27);
        for (int i = 0; i < 64; i++) {
            byte[] data = new byte[4096]; random.nextBytes(data);
            if (i == changed) data[2048] ^= 8;
            parts.put(i, data);
        }
        return new Snapshot(parts);
    }
    @Test void canonicalImmutableAndIndependentlyDecoded() throws Exception {
        byte[] value = {1, 2, 3};
        var snapshot = new Snapshot(Map.of(2, value, 0, new byte[]{9}));
        value[0] = 99; snapshot.part(2)[0] = 88; snapshot.encode()[0] = 0;
        try (var in = new DataInputStream(new ByteArrayInputStream(snapshot.encode()))) {
            assertEquals(0x41425431, in.readInt()); assertEquals(2, in.readInt());
            assertEquals(0, in.readInt()); assertEquals(1, in.readInt()); assertEquals(9, in.readByte());
            assertEquals(2, in.readInt()); assertEquals(3, in.readInt()); assertArrayEquals(new byte[]{1,2,3}, in.readNBytes(3));
            assertEquals(-1, in.read());
        }
        assertTrue(snapshot.sameContent(Snapshot.decode(snapshot.encode())));
    }
    @Test void buildingPatchComparedByteForByteNotOnlyByHash() throws Exception {
        Snapshot before = building(-1), after = building(23);
        var delta = Delta.decode(Delta.between(before, after).encode());
        Snapshot installed = delta.apply(before);
        for (int key : after.keys()) assertArrayEquals(after.part(key), installed.part(key));
        assertArrayEquals(after.encode(), installed.encode());
        assertArrayEquals(building(-1).encode(), before.encode(), "baseline must remain unmodified");
        assertThrows(IOException.class, () -> delta.apply(building(4)));
    }
    @Test void removalAdditionAndCorruptTargetAreHandled() throws Exception {
        var before = new Snapshot(Map.of(0, new byte[]{1}, 1, new byte[]{2}));
        var after = new Snapshot(Map.of(0, new byte[]{4}, 5, new byte[]{3}));
        byte[] wire = Delta.between(before, after).encode();
        assertTrue(Delta.decode(wire).apply(before).sameContent(after));
        wire[40] ^= 1;
        assertThrows(IOException.class, () -> Delta.decode(wire).apply(before));
    }
    @Test void compressedChoiceUsesFullWireAndRejectsBombs() throws Exception {
        var a = building(-1); var b = building(12);
        assertEquals(Compression.Kind.DELTA, Compression.choose(a, b, b.encode(), 30, 50).kind());
        assertEquals(Compression.Kind.FULL, Compression.choose(a, b, new byte[]{1}, 0, 100).kind());
        assertEquals(Compression.Kind.FULL, Compression.choose(null, b, b.encode(), 0, 0).kind());
        assertArrayEquals(b.encode(), Compression.decompress(Compression.compress(b.encode()), Snapshot.MAX_BYTES));
        byte[] bomb = Compression.compress(new byte[100_000]);
        assertThrows(IOException.class, () -> Compression.decompress(bomb, 99));
        assertThrows(IOException.class, () -> Compression.decompress(new byte[]{1, 2}, 100));
        byte[] trailing = Arrays.copyOf(bomb, bomb.length + 1);
        assertThrows(IOException.class, () -> Compression.decompress(trailing, 200_000));
    }
    private Proof.Context context(UUID player, long request) {
        return new Proof.Context(new UUID(1,2), player, new UUID(3,4), "minecraft:overworld", 4, -2,
                request, 7, new byte[32], new byte[32]);
    }
    @Test void proofBindsIdentityLocationAndOneShotRequest() throws Exception {
        var snapshot = building(-1); byte[] key = Proof.randomKey(); UUID player = UUID.randomUUID();
        var context = context(player, 1); byte[] mac = Proof.create(key, context, snapshot.digest());
        assertFalse(Proof.verify(key, context(UUID.randomUUID(),1), snapshot.digest(), mac));
        assertFalse(Proof.verify(key, context(player,2), snapshot.digest(), mac));
        var transfer = new Transfer(context, snapshot, 100);
        assertTrue(transfer.acceptProof(key, snapshot.digest(), mac, 10));
        assertThrows(IOException.class, () -> transfer.acceptProof(key, snapshot.digest(), mac, 11));
        transfer.installed(snapshot.digest(), 12);
        assertEquals(Transfer.State.COMPLETE, transfer.state());
        assertThrows(IllegalStateException.class, transfer::target);
    }
    @Test void expiredTransferReleasesDataAndMismatchDoesNotAuthorizeWorldWrites() throws Exception {
        var c = context(UUID.randomUUID(), 1); var snapshot = building(0); byte[] key = Proof.randomKey();
        var t = new Transfer(c, snapshot, 100);
        var candidate = building(1);
        assertFalse(t.acceptProof(key, candidate.digest(), Proof.create(key,c,candidate.digest()),10));
        assertThrows(IOException.class, () -> t.installed(candidate.digest(),11));
        assertArrayEquals(snapshot.encode(), t.target().encode());
        assertThrows(IOException.class, () -> t.installed(snapshot.digest(),100));
        assertThrows(IllegalStateException.class, t::target);
    }
    @Test void inFlightDeduplicatesButDoesNotCacheOrPropagateCallerCancellation() {
        var jobs = new InFlight<Integer, String>(1); var count = new AtomicInteger(); var underlying = new CompletableFuture<String>();
        var a = jobs.submit(1, () -> { count.incrementAndGet(); return underlying; });
        var b = jobs.submit(1, () -> { fail("duplicate generation"); return underlying; });
        a.cancel(false); underlying.complete("same");
        assertEquals("same", b.join()); assertEquals(1,count.get()); assertEquals(0,jobs.size());
        assertEquals("fresh", jobs.submit(1, () -> CompletableFuture.completedFuture("fresh")).join());
        jobs.close(); assertTrue(jobs.submit(1, () -> underlying).isCompletedExceptionally());
    }
    @Test void frameParserHandlesEveryByteBoundaryAndMalformedLengths() throws Exception {
        var messages = new ArrayList<Frames.Message>(); var parser = new Frames(messages::add);
        var message = new Frames.Message(Frames.OFFER,42,new byte[]{1,2,3});
        for (byte b : message.encode()) parser.accept(ByteBuffer.wrap(new byte[]{b}));
        assertFalse(parser.partial()); assertEquals(42,messages.getFirst().request()); assertArrayEquals(message.body(), messages.getFirst().body());
        assertThrows(IOException.class, () -> parser.accept(ByteBuffer.wrap(new byte[]{127,-1,-1,-1})));
    }
    @Test void malformedSnapshotsCannotAllocateUnboundedMemoryOrHideTrailingBytes() {
        assertThrows(IOException.class, () -> Snapshot.decode(new byte[8]));
        byte[] valid = building(-1).encode();
        assertThrows(IOException.class, () -> Snapshot.decode(Arrays.copyOf(valid,valid.length-1)));
        assertThrows(IOException.class, () -> Snapshot.decode(Arrays.copyOf(valid,valid.length+1)));
    }
}
