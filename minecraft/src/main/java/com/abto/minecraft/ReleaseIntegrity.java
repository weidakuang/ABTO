package com.abto.minecraft;

import java.io.OutputStream;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.jar.JarFile;

public final class ReleaseIntegrity {
    private static final Set<String> SIGNATURE=Set.of("META-INF/MANIFEST.MF","META-INF/ABTO.SF","META-INF/ABTO.EC");
    private ReleaseIntegrity(){}
    public static void verify(Path file,String pin,String side) throws Exception {
        if(!Set.of("client","server").contains(side)||!pin.matches("[a-fA-F0-9]{64}"))throw new SecurityException("invalid trust settings");
        var anchor=HexFormat.of().parseHex(pin);
        try(var jar=new JarFile(file.toFile(),true)){
            var manifest=jar.getManifest();
            if(manifest==null||!side.equals(manifest.getMainAttributes().getValue("ABTO-Side")))throw new SecurityException("wrong artifact");
            var expected=new HashSet<>(manifest.getEntries().keySet());
            String entry="com/abto/"+side+"/Abto"+(side.equals("client")?"Client":"Server")+".class";
            if(!expected.contains(entry)||!expected.contains("META-INF/mods.toml"))throw new SecurityException("missing mod");
            var seen=new HashSet<String>();var items=jar.entries();
            while(items.hasMoreElements()){
                var item=items.nextElement();String name=item.getName();
                if(!seen.add(name)||name.startsWith("/")||name.contains("\\")||("/"+name+"/").contains("/../"))throw new SecurityException("invalid entry");
                if(item.isDirectory()){if(item.getSize()!=0)throw new SecurityException("invalid directory");continue;}
                if(SIGNATURE.contains(name))continue;
                if(!expected.remove(name))throw new SecurityException("unlisted entry");
                try(var in=jar.getInputStream(item)){in.transferTo(OutputStream.nullOutputStream());}
                var signers=item.getCodeSigners();
                if(signers==null||signers.length!=1)throw new SecurityException("signature required");
                var cert=(X509Certificate)signers[0].getSignerCertPath().getCertificates().getFirst();
                cert.checkValidity();
                if(!MessageDigest.isEqual(anchor,MessageDigest.getInstance("SHA-256").digest(cert.getPublicKey().getEncoded())))
                    throw new SecurityException("untrusted signer");
            }
            if(!seen.containsAll(SIGNATURE)||!expected.isEmpty())throw new SecurityException("incomplete archive");
        }
    }
    public static void main(String[] args)throws Exception {
        if(args.length!=3)throw new IllegalArgumentException("expected JAR, trusted signer SPKI SHA-256, side");
        verify(Path.of(args[0]),args[1],args[2]);
        System.out.println("ABTO_VERIFIED "+args[2]);
    }
}
