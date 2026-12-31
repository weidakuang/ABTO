package com.abto.minecraft;

import com.abto.core.Binary;
import java.io.*;
import java.util.TreeSet;
import net.minecraft.nbt.*;

/** Compound order is canonical; list order and numeric tag types are significant. */
public final class CanonicalNbt {
    private CanonicalNbt() {}
    public static byte[] encode(Tag tag) { return Binary.write(out -> write(out,tag,0)); }
    private static void write(DataOutputStream out,Tag tag,int depth) throws IOException {
        if (depth > 64) throw new IOException("NBT depth");
        out.writeByte(tag.getId());
        if (tag instanceof CompoundTag compound) {
            out.writeInt(compound.size());
            for(String key:new TreeSet<>(compound.keySet())) { Binary.string(out,key); write(out,compound.get(key),depth+1); }
        } else if(tag instanceof ListTag list) {
            out.writeInt(list.size()); for(Tag child:list)write(out,child,depth+1);
        } else tag.write(out);
    }
    public static Tag decode(byte[] bytes) throws IOException {
        if(bytes.length>2*1024*1024)throw new IOException("NBT size");
        var in=Binary.input(bytes); Tag result=read(in,0); Binary.end(in);return result;
    }
    private static Tag read(DataInputStream in,int depth) throws IOException {
        if(depth>64)throw new IOException("NBT depth");
        in.mark(1);int type=in.readUnsignedByte();
        if(type==Tag.TAG_COMPOUND) {
            var compound=new CompoundTag();int n=Binary.count(in,65536);String previous=null;
            for(int i=0;i<n;i++) {
                String key=Binary.string(in,65535);
                if(previous!=null&&previous.compareTo(key)>=0)throw new IOException("NBT key order");
                compound.put(key,read(in,depth+1));previous=key;
            }
            return compound;
        } else if(type==Tag.TAG_LIST) {
            var list=new ListTag();int n=Binary.count(in,65536);
            for(int i=0;i<n;i++)list.add(read(in,depth+1));return list;
        }
        in.reset();return NbtIo.readAnyTag(in,NbtAccounter.create(2*1024*1024));
    }
}
