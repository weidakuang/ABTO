package com.abto.core;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.*;

/** Independent lossless recovery, without a generated baseline or a shared dictionary. */
final class FullChunkPacking {
    private static final int CELLS=4096, BLOCK_BYTES=CELLS*4;
    private FullChunkPacking(){}

    private static void put(ByteArrayOutputStream out,int n){
        while((n&~127)!=0){out.write(n|128);n>>>=7;}
        out.write(n);
    }

    private static int get(DataInputStream in)throws IOException{
        int value=0;
        for(int shift=0;shift<=28;shift+=7){
            int b=in.readUnsignedByte();
            if(shift==28&&b>7)break;
            if(shift!=0&&b==0)break;
            value|=(b&127)<<shift;
            if(b<128)return value;
        }
        throw new IOException("invalid packed integer");
    }

    // Each bit lane groups voxels with the same agreement among the preceding
    // x, z and y neighbours. Three decisions at most, then an exact registry ID.
    private static final class Lane {
        private byte[] bits;
        private int position;

        Lane(){bits=new byte[128];}
        Lane(DataInputStream in,int max)throws IOException{
            bits=read(in,get(in),max);
        }
        void emit(boolean mismatch){
            int index=position>>>3;
            if(index==bits.length)bits=Arrays.copyOf(bits,index*2);
            if(mismatch)bits[index]|=(byte)(1<<(position&7));
            position++;
        }
        boolean take()throws IOException{
            if(position>=bits.length*8)throw new EOFException("truncated block decisions");
            return (bits[position>>>3]&(1<<(position++&7)))!=0;
        }
        void write(ByteArrayOutputStream out){
            int n=(position+7)>>>3;
            put(out,n);out.write(bits,0,n);
        }
        void finish()throws IOException{
            if((position+7)/8!=bits.length)throw new IOException("extra block decisions");
            if((position&7)!=0&&((bits[position>>>3]&255) >>> (position&7))!=0)
                throw new IOException("nonzero padding");
        }
    }

    private static int context(int a,int b,int c){
        return (a==b?1:0)|(a==c?2:0)|(b==c?4:0);
    }

    // Mode 4 represents the all-neighbours-agree lane by distances between
    // exceptions. Each gap counts only cells in that lane, across sections.
    // The last gap is mandatory even when the last cell was an exception.
    private static final class Sparse {
        private static final int SLOTS=1024;
        private final int[] last=new int[SLOTS];
        private final ByteArrayOutputStream out;
        private final DataInputStream in;
        private int gap;

        Sparse(){out=new ByteArrayOutputStream(1024);in=null;}
        Sparse(DataInputStream body,int cells)throws IOException{
            out=null;
            in=Binary.input(read(body,get(body),cells+1));
            gap=get(in);
            if(gap>cells)throw new IOException("invalid voxel gap");
        }

        // Swap zero with the previous exceptional ID following this neighbour.
        // Each slot is a reversible permutation, including for colliding IDs.
        private int exchange(int neighbour,int id,boolean writing){
            int slot=neighbour&(SLOTS-1),predicted=last[slot];
            int mapped=id==predicted?0:id==0?predicted:id;
            last[slot]=writing?id:mapped;
            return mapped;
        }

        boolean encodeSection(int[] values,Lane[] lanes,ByteArrayOutputStream blocks){
            for(int i=0;i<CELLS;i++){
                int v=values[i],a=i==0?0:values[i-1],b=i<16?a:values[i-16],c=i<256?b:values[i-256];
                if(((a^b)|(a^c))==0){
                    if(v==a){gap++;continue;}
                    put(out,gap);gap=0;
                }else{
                    lanes[context(a,b,c)].emit(v!=a);
                    if(v==a)continue;
                    int other=a==b?c:b;
                    lanes[3].emit(v!=other);
                    if(v==other)continue;
                    if(a!=b&&a!=c&&b!=c){lanes[5].emit(v!=c);if(v==c)continue;}
                }
                if(v<0)return false;
                put(blocks,exchange(a,v,true));
            }
            return true;
        }

        void decodeSection(int[] values,Lane[] lanes,DataInputStream blocks)throws IOException{
            for(int i=0;i<CELLS;i++){
                int a=i==0?0:values[i-1],b=i<16?a:values[i-16],c=i<256?b:values[i-256];
                if(((a^b)|(a^c))==0){
                    if(gap>0){gap--;values[i]=a;continue;}
                    gap=get(in);
                }else{
                    if(!lanes[context(a,b,c)].take()){values[i]=a;continue;}
                    if(!lanes[3].take()){values[i]=a==b?c:b;continue;}
                    if(a!=b&&a!=c&&b!=c&&!lanes[5].take()){values[i]=c;continue;}
                }
                int v=exchange(a,get(blocks),false);
                if(v==a||v==b||v==c)throw new IOException("redundant block literal");
                values[i]=v;
            }
        }

        void write(ByteArrayOutputStream body){
            put(out,gap);
            put(body,out.size());body.writeBytes(out.toByteArray());
        }
        void finish()throws IOException{
            if(gap!=0)throw new IOException("unconsumed voxel gap");
            Binary.end(in);
        }
    }

    // The common 9-bit height layout stores seven samples per word. Transpose
    // their low bytes and high bits, then difference adjacent maps. Retain
    // every unused slot and padding bit. All other metadata remains opaque.
    private static void heights(byte[] bytes,boolean encode){
        if(bytes.length<20)return;
        var b=ByteBuffer.wrap(bytes);
        int n=b.getInt(16);
        if(n<1||n>16)return;
        final int words=37,lowBytes=words*7,size=words*8;
        byte[] plane=new byte[size],previous=new byte[size];
        for(int map=0,start=20;map<n;map++,start+=8+size){
            if(start+8+size>bytes.length||b.getInt(start+4)!=words)return;
            int off=start+8;
            if(encode){
                for(int i=0;i<words;i++){
                    long word=b.getLong(off+8*i);int top=0;
                    for(int j=0;j<7;j++){
                        plane[i*7+j]=(byte)word;
                        top|=(int)((word>>>8)&1)<<j;
                        word>>>=9;
                    }
                    plane[lowBytes+i]=(byte)(top|(word<<7));
                }
                for(int i=0;i<size;i++)bytes[off+i]=(byte)(plane[i]-previous[i]);
            }else{
                for(int i=0;i<size;i++)plane[i]=(byte)(bytes[off+i]+previous[i]);
                for(int i=0;i<words;i++){
                    int top=plane[lowBytes+i]&255;long word=top>>>7;
                    for(int j=6;j>=0;j--)word=(word<<9)|(((top>>>j)&1)<<8)|(plane[i*7+j]&255);
                    b.putLong(off+8*i,word);
                }
            }
            var swap=previous;previous=plane;plane=swap;
        }
    }

    static byte[] encode(Snapshot snapshot,boolean compact){
        int count=snapshot.keys().size()-2;
        if(count<1||count>128)return null;
        var meta=snapshot.part(0);
        var light=snapshot.part(255);
        if(meta==null||meta.length<16||ByteBuffer.wrap(meta).getInt(12)!=count||light==null)return null;
        try{light=LightPacking.pack(light,count+2);}catch(IOException unsupported){return null;}
        var body=new ByteArrayOutputStream(16384);
        body.write(count);
        if(compact)heights(meta,true);
        put(body,meta.length);body.writeBytes(meta);
        var values=new int[CELLS];
        var lanes=new Lane[compact?6:8];
        Arrays.setAll(lanes,i->new Lane());
        Sparse sparse=compact?new Sparse():null;
        var blocks=new ByteArrayOutputStream(4096);
        byte[] previous=null;
        for(int section=1;section<=count;section++){
            var input=snapshot.view(section);
            if(input==null||input.remaining()<BLOCK_BYTES)return null;
            input.asIntBuffer().get(values);
            input.position(BLOCK_BYTES);
            if(previous!=null&&input.remaining()==previous.length&&input.equals(ByteBuffer.wrap(previous))){
                put(body,0);
            }else{
                previous=new byte[input.remaining()];input.get(previous);
                put(body,previous.length+1);body.writeBytes(previous);
            }
            if(Arrays.mismatch(values,0,CELLS-1,values,1,CELLS)<0){
                if(values[0]<0||values[0]==Integer.MAX_VALUE)return null;
                put(blocks,values[0]+1);
                continue;
            }
            blocks.write(0);
            if(compact){
                if(!sparse.encodeSection(values,lanes,blocks))return null;
                continue;
            }
            for(int i=0;i<CELLS;i++){
                int v=values[i],a=i==0?0:values[i-1],b=i<16?a:values[i-16],c=i<256?b:values[i-256];
                lanes[context(a,b,c)].emit(v!=a);
                if(v==a)continue;
                if(b!=a){lanes[3].emit(v!=b);if(v==b)continue;}
                if(c!=b&&c!=a){lanes[5].emit(v!=c);if(v==c)continue;}
                if(v<0)return null;
                put(blocks,v);
            }
        }
        for(var lane:lanes)lane.write(body);
        if(compact)sparse.write(body);
        body.writeBytes(blocks.toByteArray());
        put(body,light.length);body.writeBytes(light);
        if(body.size()>Snapshot.MAX_BYTES)return null;
        byte[] data=body.toByteArray();
        return compact?Compression.compressSuffix(data,0,0,5):Compression.compress(data,5);
    }

    private static byte[] read(DataInputStream in,int length,int limit)throws IOException{
        if(length<0||length>limit||length>in.available())throw new IOException("packed field exceeds budget");
        return in.readNBytes(length);
    }

    static Snapshot decode(byte[] packed,boolean compact)throws IOException{
        var in=Binary.input(packed);
        int count=in.readUnsignedByte();
        if(count<1||count>128)throw new IOException("invalid section count");
        int budget=Snapshot.MAX_BYTES-8-8*(count+2)-BLOCK_BYTES*count;
        var parts=new TreeMap<Integer,Snapshot.Part>();
        byte[] meta=read(in,get(in),budget);
        if(meta.length<16||ByteBuffer.wrap(meta).getInt(12)!=count)throw new IOException("section metadata mismatch");
        if(compact)heights(meta,false);
        parts.put(0,Snapshot.Part.copyOf(meta));budget-=meta.length;
        int[] values=new int[CELLS];
        byte[][] suffix=new byte[count][];
        for(int section=0;section<count;section++){
            int size=get(in);
            if(size==0&&section==0)throw new IOException("missing section suffix");
            var tail=size==0?suffix[section-1]:read(in,size-1,budget);
            if(tail.length>budget)throw new IOException("expanded section exceeds budget");
            budget-=tail.length;
            suffix[section]=tail;
        }
        var lanes=new Lane[compact?6:8];
        for(int k=0;k<lanes.length;k++)lanes[k]=new Lane(in,(count*CELLS)/8);
        Sparse sparse=compact?new Sparse(in,count*CELLS):null;
        for(int section=0;section<count;section++){
            int uniform=get(in);
            if(uniform!=0)Arrays.fill(values,uniform-1);
            else if(compact)sparse.decodeSection(values,lanes,in);
            else for(int i=0;i<CELLS;i++){
                int a=i==0?0:values[i-1],b=i<16?a:values[i-16],c=i<256?b:values[i-256];
                if(!lanes[context(a,b,c)].take())values[i]=a;
                else if(b!=a&&!lanes[3].take())values[i]=b;
                else if(c!=a&&c!=b&&!lanes[5].take())values[i]=c;
                else values[i]=get(in);
            }
            parts.put(section+1,Snapshot.Part.restored(values,suffix[section]));
        }
        for(var lane:lanes)lane.finish();
        if(compact)sparse.finish();
        var light=LightPacking.unpack(read(in,get(in),2*1024*1024),count+2);
        if(light.length>budget)throw new IOException("expanded snapshot exceeds budget");
        Binary.end(in);
        parts.put(255,Snapshot.Part.copyOf(light));
        return Snapshot.fromParts(parts);
    }
}
