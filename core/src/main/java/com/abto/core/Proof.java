package com.abto.core;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.security.*;
import java.util.UUID;

/** Message authentication is not client attestation. No world state is accepted from a proof. */
public final class Proof {
    private static final SecureRandom RANDOM = new SecureRandom();
    private Proof() {}
    public record Context(UUID session, UUID player, UUID world, String dimension, int x, int z,
                          long request, long revision, byte[] generatorFingerprint, byte[] challenge) {
        public Context {
            if (generatorFingerprint.length != 32 || challenge.length != 32 || dimension.length() > 256) throw new IllegalArgumentException("proof context");
            generatorFingerprint = generatorFingerprint.clone(); challenge = challenge.clone();
        }
        @Override public byte[] generatorFingerprint() { return generatorFingerprint.clone(); }
        @Override public byte[] challenge() { return challenge.clone(); }
        public byte[] encode() {
            return Binary.write(out -> {
                Binary.string(out, "ABTO/1/chunk-proof");
                for (var id : new UUID[]{session, player, world}) { out.writeLong(id.getMostSignificantBits()); out.writeLong(id.getLeastSignificantBits()); }
                Binary.string(out, dimension); out.writeInt(x); out.writeInt(z); out.writeLong(request); out.writeLong(revision);
                out.write(generatorFingerprint); out.write(challenge);
            });
        }
    }
    public static byte[] create(byte[] key, Context context, byte[] digest) {
        if (key.length != 32 || digest.length != 32) throw new IllegalArgumentException("proof key/digest length");
        try {
            var mac = Mac.getInstance("HmacSHA256"); mac.init(new SecretKeySpec(key, "HmacSHA256"));
            mac.update(context.encode()); return mac.doFinal(digest);
        } catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
    }
    public static boolean verify(byte[] key, Context context, byte[] digest, byte[] received) {
        return received.length == 32 && MessageDigest.isEqual(create(key, context, digest), received);
    }
    public static byte[] randomKey() { byte[] key = new byte[32]; RANDOM.nextBytes(key); return key; }
}
