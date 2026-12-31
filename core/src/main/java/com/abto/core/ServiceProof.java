package com.abto.core;

import java.io.*;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;

public final class ServiceProof {
    public static final int NONCE=32, SIGNATURE=64, MAX_CONFIG=1024*1024+128;
    public enum Phase { PREWARM, PLAY }
    private ServiceProof(){}
    public static PublicKey verifier(byte[] der)throws GeneralSecurityException {
        if(der==null||der.length==0||der.length>128)throw new InvalidKeyException("missing authority verifier");
        return KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(der));
    }
    static byte[] transcript(Phase phase,byte[] nonce,byte[] configuration){
        if(nonce.length!=NONCE||configuration.length<1||configuration.length>MAX_CONFIG)
            throw new IllegalArgumentException("invalid service proof context");
        return Binary.write(out->{
            Binary.string(out,"ABTO/service-authorization/v1");
            out.writeInt(Protocol.VERSION);Binary.string(out,phase.name());
            out.write(nonce);out.write(Snapshot.sha256(configuration));
        });
    }
    public static final class Challenge implements AutoCloseable {
        private final Phase phase;
        private final PublicKey authority;
        private PublicKey verified;
        public Challenge(Phase phase){this.phase=java.util.Objects.requireNonNull(phase);authority=null;}
        public synchronized PublicKey verifiedKey()throws SignatureException{
            if(verified==null)throw new SignatureException("No verified service proof");
            return verified;
        }
        private final byte[] nonce=Proof.randomKey();
        private boolean requested,consumed;
        public Challenge(Phase phase,PublicKey authority){
            this.phase=java.util.Objects.requireNonNull(phase);
            this.authority=java.util.Objects.requireNonNull(authority);
        }
        public synchronized Frames.Message request(){
            if(requested||consumed)throw new IllegalStateException("authorization already requested");
            requested=true;
            return new Frames.Message(Frames.AUTHORIZE,0,nonce);
        }
        public synchronized Protocol.Config open(byte[] response)throws IOException,GeneralSecurityException {
            if(!requested||consumed)throw new SignatureException("unexpected authorization");
            try{
                var in=Binary.input(response);
                var key=authority==null?verifier(Binary.bytes(in,128)):authority;
                byte[] payload=Binary.bytes(in,MAX_CONFIG);
                try{
                    byte[] signature=new byte[SIGNATURE];
                    in.readFully(signature);Binary.end(in);
                    var check=Signature.getInstance("Ed25519");
                    check.initVerify(key);check.update(transcript(phase,nonce,payload));
                    if(!check.verify(signature))throw new SignatureException("service authorization rejected");
                    var decoded=Protocol.Config.decode(payload);verified=key;return decoded;
                }finally{Arrays.fill(payload,(byte)0);}
            }finally{close();}
        }
        @Override public synchronized void close(){consumed=true;Arrays.fill(nonce,(byte)0);}
    }
}
