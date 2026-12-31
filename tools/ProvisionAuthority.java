import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.*;
import java.security.spec.*;
import java.util.*;

public final class ProvisionAuthority {
    public static void main(String[] args) throws Exception {
        if (args.length!=1) throw new IllegalArgumentException("usage: java tools/ProvisionAuthority.java <private-directory>");
        var root=Path.of(args[0]).toAbsolutePath().normalize();
        if(Files.isSymbolicLink(root))throw new SecurityException("invalid authority directory");
        var secret=root.resolve("authority.pk8");
        var verify=root.resolve("verification.der");
        if(!Files.exists(root)){
            Files.createDirectory(root,PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
            var pair=KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
            byte[] encoded=pair.getPrivate().getEncoded();
            try{
                Files.createFile(secret,PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
                Files.write(secret,encoded,StandardOpenOption.WRITE);
                Files.write(verify,pair.getPublic().getEncoded(),StandardOpenOption.CREATE_NEW);
            }finally{Arrays.fill(encoded,(byte)0);}
        }
        if(!Files.isRegularFile(verify,LinkOption.NOFOLLOW_LINKS)||!Files.isRegularFile(secret,LinkOption.NOFOLLOW_LINKS))
            throw new GeneralSecurityException("incomplete authority identity, refusing to regenerate");
        if(!PosixFilePermissions.toString(Files.getPosixFilePermissions(secret)).equals("rw-------"))
            throw new GeneralSecurityException("authority key must have mode 600");
        var factory=KeyFactory.getInstance("Ed25519");
        byte[] encoded=Files.readAllBytes(secret);
        try{
            var probe=Signature.getInstance("Ed25519");
            byte[] nonce=new byte[32];new SecureRandom().nextBytes(nonce);
            probe.initSign(factory.generatePrivate(new PKCS8EncodedKeySpec(encoded)));
            probe.update(nonce);byte[] signature=probe.sign();
            probe.initVerify(factory.generatePublic(new X509EncodedKeySpec(Files.readAllBytes(verify))));
            probe.update(nonce);
            if(!probe.verify(signature))throw new GeneralSecurityException("authority key mismatch");
        }finally{Arrays.fill(encoded,(byte)0);}
        System.out.println("ABTO service identity verified");
    }
}
