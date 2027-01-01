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

    static byte[] encode(Snapshot snapshot){
        int count=snapshot.keys().size()-2;
        if(count<1||count>128)return null;
        var meta=snapshot.part(0);
        var light=snapshot.part(255);
        if(meta==null||meta.length<16||ByteBuffer.wrap(meta).getInt(12)!=count||light==null)return null;
        try{light=LightPacking.pack(light,count+2);}catch(IOException unsupported){return null;}
        var body=new ByteArrayOutputStream(16384);
        body.write(count);
        put(body,meta.length);body.writeBytes(meta);
        var values=new int[CELLS];
        var lanes=new Lane[8];
        Arrays.setAll(lanes,i->new Lane());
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
        body.writeBytes(blocks.toByteArray());
        put(body,light.length);body.writeBytes(light);
        if(body.size()>Snapshot.MAX_BYTES)return null;
        return Compression.compress(body.toByteArray(),5);
    }

    private static byte[] read(DataInputStream in,int length,int limit)throws IOException{
        if(length<0||length>limit||length>in.available())throw new IOException("packed field exceeds budget");
        return in.readNBytes(length);
    }

    static Snapshot decode(byte[] packed)throws IOException{
        var in=Binary.input(packed);
        int count=in.readUnsignedByte();
        if(count<1||count>128)throw new IOException("invalid section count");
        int budget=Snapshot.MAX_BYTES-8-8*(count+2)-BLOCK_BYTES*count;
        var parts=new TreeMap<Integer,Snapshot.Part>();
        byte[] meta=read(in,get(in),budget);
        if(meta.length<16||ByteBuffer.wrap(meta).getInt(12)!=count)throw new IOException("section metadata mismatch");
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
        var lanes=new Lane[8];
        for(int k=0;k<lanes.length;k++)lanes[k]=new Lane(in,(count*CELLS)/8);
        for(int section=0;section<count;section++){
            int uniform=get(in);
            if(uniform!=0)Arrays.fill(values,uniform-1);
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
        var light=LightPacking.unpack(read(in,get(in),2*1024*1024),count+2);
        if(light.length>budget)throw new IOException("expanded snapshot exceeds budget");
        Binary.end(in);
        parts.put(255,Snapshot.Part.copyOf(light));
        return Snapshot.fromParts(parts);
    }
}
