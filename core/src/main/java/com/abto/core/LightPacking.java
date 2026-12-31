package com.abto.core;

import java.io.*;
import java.util.Arrays;

public final class LightPacking {
    private static final int LAYER=2048, STRIPE=32, TAGS=LAYER/STRIPE/4;
    private static final byte[] DARK=new byte[STRIPE], SKY=new byte[STRIPE];
    static {Arrays.fill(SKY,(byte)-1);}
    private LightPacking(){}

    public static byte[] pack(byte[] nativeLight,int sections) throws IOException {
        return convert(nativeLight,sections,true);
    }
    public static byte[] unpack(byte[] packed,int sections) throws IOException {
        return convert(packed,sections,false);
    }
    private static byte[] convert(byte[] wire,int sections,boolean packing) throws IOException {
        if(sections<1||sections>130||wire.length>2*1024*1024)throw new IOException("light size");
        var input=Binary.input(wire);
        var out=new ByteArrayOutputStream(Math.min(wire.length,32768));
        for(int m=0;m<4;m++){
            int words=input.readUnsignedByte();
            if(words>(sections+63)/64)throw new IOException("light mask length");
            out.write(words);
            int offset=wire.length-input.available();
            input.skipNBytes(words*8L);
            out.write(wire,offset,words*8);
        }
        byte[] layer=new byte[LAYER],tags=new byte[TAGS];
        for(int channel=0;channel<2;channel++){
            int count=input.readUnsignedByte();
            out.write(count);
            if((count&128)!=0){
                if(input.readUnsignedByte()!=1)throw new IOException("light layer count encoding");
                out.write(1);
            }
            if(count>sections)throw new IOException("light layer count");
            for(int j=0;j<count;j++){
                if(packing){
                    if(input.readUnsignedByte()!=128||input.readUnsignedByte()!=16)throw new IOException("light layer length");
                    input.readFully(layer);
                    Arrays.fill(tags,(byte)0);
                    for(int i=0;i<LAYER;i+=STRIPE){
                        int mode=tag(layer,i);
                        tags[i/128]|=(byte)(mode<<((i/STRIPE&3)*2));
                    }
                    out.write(tags);
                    for(int i=0;i<LAYER;i+=STRIPE)
                        if(((tags[i/128]>>>((i/STRIPE&3)*2))&3)==2)out.write(layer,i,STRIPE);
                }else{
                    input.readFully(tags);
                    for(int i=0;i<LAYER;i+=STRIPE){
                        int mode=(tags[i/128]>>>((i/STRIPE&3)*2))&3;
                        switch(mode){
                            case 0,1 -> System.arraycopy(mode==0?DARK:SKY,0,layer,i,STRIPE);
                            case 2 -> input.readFully(layer,i,STRIPE);
                            case 3 -> {
                                if(i==0)throw new IOException("missing preceding light stripe");
                                System.arraycopy(layer,i-STRIPE,layer,i,STRIPE);
                            }
                        }
                    }
                    out.write(128);out.write(16);out.write(layer);
                }
            }
        }
        Binary.end(input);
        return out.toByteArray();
    }
    private static int tag(byte[] a,int i){
        if(a[i]==0 && Arrays.equals(a,i,i+STRIPE,DARK,0,STRIPE))return 0;
        if(a[i]==-1 && Arrays.equals(a,i,i+STRIPE,SKY,0,STRIPE))return 1;
        return i>0 && Arrays.equals(a,i,i+STRIPE,a,i-STRIPE,i)?3:2;
    }
}
