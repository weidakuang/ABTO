import java.nio.file.*;
import java.security.*;
import java.util.*;

/** JDK source launcher utility; private key never leaves PKCS12. */
class DevelopmentIdentity {
    public static void main(String[] args)throws Exception {
        var store=KeyStore.getInstance("PKCS12");
        char[] password=System.getenv("ABTO_KEYSTORE_PASSWORD").toCharArray();
        try(var in=Files.newInputStream(Path.of(args[0]))){store.load(in,password);}finally{Arrays.fill(password,'\0');}
        var certificate=store.getCertificate("abto-development");
        Files.writeString(Path.of(args[1]),HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(certificate.getPublicKey().getEncoded()))+"\n");
    }
}
