package com.abto.core;

import javax.net.ssl.*;
import java.io.*;
import java.nio.file.*;
import java.security.*;

/** Server-only keystore loading. Excluded from the client assembly. */
public final class ServerIdentity {
    private ServerIdentity() {}
    public static SSLContext load(Path path,char[] password) throws GeneralSecurityException,IOException {
        var store=KeyStore.getInstance("PKCS12");
        try(var in=Files.newInputStream(path)){store.load(in,password);}
        var keys=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());keys.init(store,password);
        var context=SSLContext.getInstance("TLSv1.3");context.init(keys.getKeyManagers(),null,new SecureRandom());return context;
    }
}
