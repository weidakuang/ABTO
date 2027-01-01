package com.abto.core;

import java.io.*;
import java.util.*;

/** Strict, versioned application records carried inside authenticated TLS. */
public final class Protocol {
    public static final int VERSION=20;
    public static final byte VERIFIED_FULL=4;
    /** Live transfers, not CPU threads. Lets generation overlap proof/update round trips. */
    public static final int MAX_CANDIDATE_WINDOW=64;
    private Protocol() {}
    /** Connection-local generator identity, without session keys. Never persisted. */
    public record GeneratorBinding(UUID player,UUID world,byte[] fingerprint,String generator) {
        public GeneratorBinding {fingerprint=fingerprint.clone();if(fingerprint.length!=32||generator.isEmpty())throw new IllegalArgumentException("generator binding");}
        @Override public byte[] fingerprint(){return fingerprint.clone();}
        @Override public String toString(){return "GeneratorBinding[redacted]";}
        boolean matches(Config config){return player.equals(config.player())&&world.equals(config.world())&&java.security.MessageDigest.isEqual(fingerprint,config.fingerprint());}
    }
    public record Config(UUID session,UUID player,UUID world,byte[] key,byte[] fingerprint,String generator) {
        public Config {key=key.clone();fingerprint=fingerprint.clone();if(key.length!=32||fingerprint.length!=32)throw new IllegalArgumentException();}
        @Override public byte[] key(){return key.clone();}
        @Override public byte[] fingerprint(){return fingerprint.clone();}
        public byte[] encode(){return Binary.write(o->{o.writeInt(VERSION);uuid(o,session);uuid(o,player);uuid(o,world);o.write(key);o.write(fingerprint);Binary.string(o,generator);});}
        @Override public String toString(){return "Config[redacted]";}
        public boolean generatorReference(){return generator.isEmpty();}
        public GeneratorBinding generatorBinding(){return new GeneratorBinding(player,world,fingerprint,generator);}
        public byte[] encodeReference(GeneratorBinding known){
            if(!known.matches(this)||!known.generator().equals(generator))throw new IllegalArgumentException("generator reference mismatch");
            var reference=new Config(session,player,world,key,fingerprint,"");
            try{return reference.encode();}finally{reference.destroy();}
        }
        public Config resolveGenerator(GeneratorBinding known)throws IOException {
            if(!generatorReference())return this;
            if(known==null||!known.matches(this))throw new IOException("unknown/mismatched generator reference");
            return new Config(session,player,world,key,fingerprint,known.generator());
        }
        public static Config decode(byte[] bytes)throws IOException {
            var i=Binary.input(bytes);if(i.readInt()!=VERSION)throw new IOException("protocol version");
            var c=new Config(uuid(i),uuid(i),uuid(i),fixed(i,32),fixed(i,32),Binary.string(i,1024*1024));Binary.end(i);return c;
        }
        public void destroy(){Arrays.fill(key,(byte)0);}
    }
    public static Proof.Context offer(Config c,long request,String dimension,int x,int z,long revision,byte[] challenge) {
        return new Proof.Context(c.session,c.player,c.world,dimension,x,z,request,revision,c.fingerprint,challenge);
    }
    public static byte[] encodeOffer(Proof.Context c) {
        return Binary.write(o->{
            boolean compact=c.dimension().equals("minecraft:overworld")&&(c.revision()==0||c.revision()==1);
            o.writeByte(compact?(int)c.revision():2);
            if(!compact){Binary.string(o,c.dimension());o.writeLong(c.revision());}
            o.writeInt(c.x());o.writeInt(c.z());o.write(c.challenge());
        });
    }
    public static Proof.Context decodeOffer(Config c,long request,byte[] bytes)throws IOException {
        if(request<=0)throw new IOException("request id");
        var i=Binary.input(bytes);
        int tag=i.readUnsignedByte();
        if(tag>2)throw new IOException("offer tag");
        String dimension=tag==2?Binary.string(i,256):"minecraft:overworld";
        long revision=tag==2?i.readLong():tag;
        var context=offer(c,request,dimension,i.readInt(),i.readInt(),revision,fixed(i,32));
        Binary.end(i);return context;
    }
    public record Attestation(byte[] digest,byte[] mac) {
        public Attestation {digest=digest.clone();mac=mac.clone();if(digest.length!=32||mac.length!=32)throw new IllegalArgumentException();}
        @Override public byte[] digest(){return digest.clone();}
        @Override public byte[] mac(){return mac.clone();}
        public byte[] encode(){return Binary.write(o->{o.write(digest);o.write(mac);});}
        public static Attestation decode(byte[] bytes)throws IOException {var i=Binary.input(bytes);var p=new Attestation(fixed(i,32),fixed(i,32));Binary.end(i);return p;}
    }
    private static void uuid(DataOutputStream o,UUID u)throws IOException{o.writeLong(u.getMostSignificantBits());o.writeLong(u.getLeastSignificantBits());}
    private static UUID uuid(DataInputStream i)throws IOException{return new UUID(i.readLong(),i.readLong());}
    private static byte[] fixed(DataInputStream i,int n)throws IOException{var b=new byte[n];i.readFully(b);return b;}
}
