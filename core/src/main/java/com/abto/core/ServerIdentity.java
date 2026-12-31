package com.abto.core;

import javax.net.ssl.*;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

public record ServerIdentity(SSLContext context, AuthorityIssuer issuer, String pins) {
    private static final String PASSWORD="store.pass";
    private static final String STORE="server.p12", KEY="authority.pk8", PUBLIC="verification.der";

    public static SSLContext load(Path path,char[] password) throws GeneralSecurityException,IOException {
        return context(read(path,password),password);
    }
    private static KeyStore read(Path path,char[] password)throws IOException,GeneralSecurityException {
        var store=KeyStore.getInstance("PKCS12");
        try(var in=Files.newInputStream(path)){store.load(in,password);}
        return store;
    }
    private static SSLContext context(KeyStore store,char[] password)throws GeneralSecurityException {
        var keys=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());keys.init(store,password);
        var context=SSLContext.getInstance("TLSv1.3");context.init(keys.getKeyManagers(),null,new SecureRandom());return context;
    }

    public static ServerIdentity start(Path root)throws IOException,GeneralSecurityException {
        var store=Path.of(System.getProperty("abto.keystore",root.resolve(STORE).toString()));
        var key=Path.of(System.getProperty("abto.authorityKey",store.resolveSibling(KEY).toString()));
        var verifier=Path.of(System.getProperty("abto.verificationKey",key.resolveSibling(PUBLIC).toString()));
        if(System.getProperty("abto.keystore")!=null||System.getProperty("abto.authorityKey")!=null
                ||System.getProperty("abto.verificationKey")!=null||Files.exists(store)||Files.exists(key)||Files.exists(verifier)){
            String password=System.getenv("ABTO_KEYSTORE_PASSWORD");
            if(password==null||password.isEmpty())throw new IOException("Existing ABTO deployment requires ABTO_KEYSTORE_PASSWORD");
            return open(store,key,verifier,password.toCharArray());
        }
        var dir=root.resolve("identity");
        Files.createDirectories(root);
        try(var file=java.nio.channels.FileChannel.open(root.resolve("identity.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);
            var lock=file.lock()){
            var marker=root.resolve("identity.created");
            if(Files.notExists(dir,LinkOption.NOFOLLOW_LINKS)){
                if(Files.exists(marker))throw new IOException("ABTO identity missing. Restore the server identity backup.");
                provision(root,dir);
            }
            if(!Files.isDirectory(dir,LinkOption.NOFOLLOW_LINKS))throw new IOException("Invalid ABTO identity directory");
            var password=dir.resolve(PASSWORD);
            requireFile(password,256);
            var result=open(dir.resolve(STORE),dir.resolve(KEY),dir.resolve(PUBLIC),Files.readString(password).strip().toCharArray());
            if(!Files.exists(marker))Files.writeString(marker,"ABTO\n",StandardOpenOption.CREATE_NEW);
            return result;
        }
    }
    private static void requireFile(Path file,long limit)throws IOException {
        if(!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)||Files.size(file)>limit)
            throw new IOException("ABTO identity incomplete. Restore "+file.getFileName()+" from backup.");
    }
    private static ServerIdentity open(Path path,Path key,Path verifier,char[] password)throws IOException,GeneralSecurityException{
        try{
            requireFile(path,1024*1024);requireFile(verifier,128);requireFile(key,256);
            if(password.length==0)throw new IOException("Empty keystore password");
            var store=read(path,password);
            var aliases=Collections.list(store.aliases());
            aliases.removeIf(name->{try{return !store.isKeyEntry(name);}catch(KeyStoreException e){throw new IllegalStateException(e);}});
            if(aliases.size()!=1)throw new KeyStoreException("Expected one TLS identity");
            var cert=(java.security.cert.X509Certificate)store.getCertificate(aliases.getFirst());
            cert.checkValidity();
            var publicKey=ServiceProof.verifier(Files.readAllBytes(verifier));
            return new ServerIdentity(context(store,password),AuthorityIssuer.load(key,publicKey),
                EndpointTrust.pins(Snapshot.sha256(cert.getPublicKey().getEncoded()),publicKey));
        }finally{Arrays.fill(password,'\0');}
    }
    private static void provision(Path root,Path destination)throws IOException,GeneralSecurityException{
        boolean posix=Files.getFileStore(root).supportsFileAttributeView("posix");
        Path stage=posix?Files.createTempDirectory(root,".provision-",PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
                         :Files.createTempDirectory(root,".provision-");
        try{
            String password=HexFormat.of().formatHex(Proof.randomKey());
            Files.writeString(stage.resolve(PASSWORD),password,StandardOpenOption.CREATE_NEW);
            var pair=KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            byte[] secret=pair.getPrivate().getEncoded();
            try{Files.write(stage.resolve(KEY),secret,StandardOpenOption.CREATE_NEW);}finally{Arrays.fill(secret,(byte)0);}
            Files.write(stage.resolve(PUBLIC),pair.getPublic().getEncoded(),StandardOpenOption.CREATE_NEW);
            String tool=System.getProperty("os.name").startsWith("Windows")?"keytool.exe":"keytool";
            var executable=Path.of(System.getProperty("java.home"),"bin",tool);
            if(!Files.isExecutable(executable))throw new IOException("Use a full JDK 25 with keytool to create the ABTO server identity.");
            var builder=new ProcessBuilder(executable.toString(),"-genkeypair","-alias","abto","-keyalg","EC","-groupname","secp256r1",
                "-validity","3650","-dname","CN=ABTO","-storetype","PKCS12","-keystore",stage.resolve(STORE).toAbsolutePath().toString(),
                "-storepass:env","ABTO_KEYTOOL_PASSWORD","-noprompt");
            var env=builder.environment();
            env.keySet().removeIf(k->!Set.of("SYSTEMROOT","WINDIR","TEMP","TMP","TMPDIR","LANG","PATH").contains(k.toUpperCase(Locale.ROOT)));
            env.put("ABTO_KEYTOOL_PASSWORD",password);
            var process=builder.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            try{
                if(!process.waitFor(30,TimeUnit.SECONDS)||process.exitValue()!=0)throw new IOException("ABTO keytool generation failed");
            }catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException("ABTO identity interrupted",e);}
            finally{if(process.isAlive())process.destroyForcibly();}
            var result=open(stage.resolve(STORE),stage.resolve(KEY),stage.resolve(PUBLIC),password.toCharArray());
            Files.writeString(stage.resolve("public.txt"),result.pins(),StandardOpenOption.CREATE_NEW);
            if(posix)for(String name:List.of(KEY,PUBLIC,STORE,PASSWORD,"public.txt"))
                Files.setPosixFilePermissions(stage.resolve(name),PosixFilePermissions.fromString("rw-------"));
            Files.move(stage,destination);
        }finally{
            if(Files.isDirectory(stage,LinkOption.NOFOLLOW_LINKS)){
                for(String name:List.of(KEY,PUBLIC,STORE,PASSWORD,"public.txt"))Files.deleteIfExists(stage.resolve(name));
                Files.deleteIfExists(stage);
            }
        }
    }
}
