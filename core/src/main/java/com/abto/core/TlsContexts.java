package com.abto.core;

import javax.net.ssl.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.security.cert.*;

public final class TlsContexts {
    private TlsContexts() {}
    public static SSLContext client(byte[] publicKeyHash) throws GeneralSecurityException {
        if (publicKeyHash.length != 32) throw new IllegalArgumentException("missing server public-key pin");
        byte[] pin = publicKeyHash.clone();
        return context(hash->{if(!MessageDigest.isEqual(pin,hash))throw new CertificateException("ABTO: server identity mismatch");});
    }
    public static SSLContext endpoint(EndpointTrust trust)throws GeneralSecurityException{
        return context(trust::checkTransport);
    }
    private interface Check {void verify(byte[] hash)throws CertificateException;}
    private static SSLContext context(Check check)throws GeneralSecurityException{
        X509TrustManager trust = new X509TrustManager() {
            public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException { throw new CertificateException("client certificates not supported"); }
            public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                if (chain == null || chain.length == 0) throw new CertificateException("empty certificate chain");
                chain[0].checkValidity();
                check.verify(Snapshot.sha256(chain[0].getPublicKey().getEncoded()));
            }
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        };
        SSLContext context = SSLContext.getInstance("TLSv1.3"); context.init(null, new TrustManager[]{trust}, new SecureRandom()); return context;
    }
}
