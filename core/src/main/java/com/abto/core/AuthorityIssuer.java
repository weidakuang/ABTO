package com.abto.core;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Arrays;

public final class AuthorityIssuer {
    private final PrivateKey key;
    private final PublicKey verifier;
    private AuthorityIssuer(PrivateKey key,PublicKey verifier){this.key=key;this.verifier=verifier;}
    public byte[] present(ServiceProof.Phase phase,byte[] challenge,byte[] config){
        var sealed=seal(phase,challenge,config);
        try{return Binary.write(out->{Binary.bytes(out,verifier.getEncoded());out.write(sealed);});}
        finally{Arrays.fill(sealed,(byte)0);}
    }
    public static AuthorityIssuer load(Path path,PublicKey expected)throws IOException,GeneralSecurityException{
        if(!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>256)
            throw new InvalidKeyException("service key absent or invalid");
        byte[] bytes=Files.readAllBytes(path);
        try{
            var issuer=new AuthorityIssuer(KeyFactory.getInstance("Ed25519").generatePrivate(new PKCS8EncodedKeySpec(bytes)),expected);
            var check=Signature.getInstance("Ed25519");byte[] input=Proof.randomKey();
            check.initVerify(expected);check.update(input);
            if(!check.verify(issuer.sign(input)))throw new InvalidKeyException("service key does not match deployment");
            return issuer;
        }finally{Arrays.fill(bytes,(byte)0);}
    }
    private byte[] sign(byte[] message)throws GeneralSecurityException{
        var signature=Signature.getInstance("Ed25519");
        signature.initSign(key);signature.update(message);
        return signature.sign();
    }
    public byte[] seal(ServiceProof.Phase phase,byte[] challenge,byte[] config){
        try{
            byte[] proof=sign(ServiceProof.transcript(phase,challenge,config));
            return Binary.write(out->{Binary.bytes(out,config);out.write(proof);});
        }catch(GeneralSecurityException ex){throw new IllegalStateException("service authorization failed",ex);}
        finally{Arrays.fill(config,(byte)0);}
    }
    public static byte[] requireChallenge(Frames.Message request)throws IOException{
        if(request.type()!=Frames.AUTHORIZE||request.request()!=0||request.body().length!=ServiceProof.NONCE)
            throw new IOException("service challenge required");
        return request.body();
    }
}
