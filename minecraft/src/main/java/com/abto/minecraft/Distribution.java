package com.abto.minecraft;

public final class Distribution {
    public static final boolean DEVELOPMENT=true;
    private static final String SIGNER="";
    private Distribution(){}
    public static boolean restricted(){return !SIGNER.isEmpty();}
    public static void verify(String side){
        if(!restricted())return;
        try{
            var artifact=net.minecraftforge.fml.ModList.getModFileById("abto").getFile().getFilePath();
            ReleaseIntegrity.verify(artifact,SIGNER,side);
        }catch(Exception error){throw new SecurityException("ABTO distribution verification failed",error);}
    }
}
