package com.abto.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.cert.CertificateException;
import java.util.*;

public final class EndpointTrust {
    private static final HexFormat HEX=HexFormat.of();
    private final Path record;
    private final String endpoint, expected;
    private byte[] transport;
    private volatile String warning;
    private String accepted;

    public EndpointTrust(Path directory,String host,int port)throws IOException{
        host=host.strip().toLowerCase(Locale.ROOT);
        if(host.endsWith("."))host=host.substring(0,host.length()-1);
        if(host.isBlank()||host.length()>255||port<1||port>65535||host.chars().anyMatch(Character::isISOControl))
            throw new IOException("Invalid server address");
        endpoint=host+":"+port;
        var hash=HEX.formatHex(Snapshot.sha256(endpoint.getBytes(StandardCharsets.UTF_8)));
        String prefix=host.replaceAll("[^a-z0-9.-]","_");
        record=directory.resolve("server-"+prefix.substring(0,Math.min(40,prefix.length()))+"-"+port+"-"+hash.substring(0,16)+".txt");
        expected=read();
    }
    public static String pins(byte[] transport,PublicKey service){
        return HEX.formatHex(transport)+"\n"+HEX.formatHex(Snapshot.sha256(service.getEncoded()))+"\n";
    }
    private String read()throws IOException{
        if(Files.notExists(record,LinkOption.NOFOLLOW_LINKS))return null;
        if(!Files.isRegularFile(record,LinkOption.NOFOLLOW_LINKS)||Files.size(record)>256)throw new IOException("Invalid ABTO trust file");
        String data=Files.readString(record).replace("\r\n","\n").stripTrailing()+"\n";
        if(!data.matches("[a-f0-9]{64}\n[a-f0-9]{64}\n"))throw new IOException("Invalid ABTO trust file");
        return data;
    }
    private CertificateException changed(String type,String old,String presented){
        warning="ABTO: "+type+" identity changed for "+endpoint+". Connection blocked. Verify with the owner before replacing "+record.getFileName()+".";
        System.getLogger("ABTO").log(System.Logger.Level.WARNING,warning+" Saved: "+old.strip()+" Presented: "+presented.strip());
        return new CertificateException("ABTO identity mismatch");
    }
    synchronized void checkTransport(byte[] pin)throws CertificateException{
        String value=HEX.formatHex(pin);
        if(expected==null&&Boolean.getBoolean("abto.requireKnownServers")){
            warning="ABTO: unknown server "+endpoint+". Obtain the owner's public.txt and install it as "+record.getFileName()+".";
            throw new CertificateException("ABTO requires pre-enrollment");
        }
        if(expected!=null&&!expected.startsWith(value+"\n"))throw changed("TLS",expected.substring(0,64),value);
        if(transport!=null&&!MessageDigest.isEqual(transport,pin))throw changed("TLS",HEX.formatHex(transport),value);
        transport=pin.clone();
    }
    public synchronized boolean confirm(PublicKey service)throws IOException,CertificateException{
        if(transport==null)throw new CertificateException("TLS authentication missing");
        String pair=pins(transport,service);
        if(expected!=null&&!expected.equals(pair))throw changed("service",expected,pair);
        if(accepted!=null&&!accepted.equals(pair))throw changed("service",accepted,pair);
        Files.createDirectories(record.getParent());
        boolean first=false;
        if(expected==null&&accepted==null){
            try{
                Files.writeString(record,pair,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
                first=true;
            }catch(FileAlreadyExistsException alreadyKnown){}
        }
        var stored=read();
        if(!pair.equals(stored))throw changed("stored",Objects.toString(stored,"missing"),pair);
        accepted=pair;
        return first;
    }
    public Path file(){return record;}
    public String failure(String fallback){return warning==null?fallback:warning;}
    public synchronized String scope(){
        if(accepted==null)throw new IllegalStateException("Trust pending");
        return endpoint+"\n"+accepted;
    }
}
