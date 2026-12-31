package com.abto.minecraft;

public final class Distribution {
    public static final boolean DEVELOPMENT=true;
    private static final String SIGNER="";
    private static final String SERVICE="";
    private static final String TRANSPORT="";
    private Distribution(){}
    public static java.security.PublicKey authority()throws java.security.GeneralSecurityException,java.io.IOException{
        if(restricted())return com.abto.core.ServiceProof.verifier(java.util.HexFormat.of().parseHex(SERVICE));
        try(var in=Distribution.class.getResourceAsStream("/abto-service.spki")){
            if(in==null)throw new java.security.InvalidKeyException("missing authority");
            return com.abto.core.ServiceProof.verifier(in.readNBytes(129));
        }
    }
    public static byte[] transportPin(){
        if(!restricted())throw new IllegalStateException("missing sealed transport pin");
        return java.util.HexFormat.of().parseHex(TRANSPORT);
    }
    public static boolean restricted(){return !SIGNER.isEmpty();}
    public static void verify(String side){
        if(!restricted())return;
        try{
            var artifact=net.minecraftforge.fml.ModList.getModFileById("abto").getFile().getFilePath();
            ReleaseIntegrity.verify(artifact,SIGNER,side);
        }catch(Exception error){throw new SecurityException("ABTO distribution verification failed",error);}
    }
}
