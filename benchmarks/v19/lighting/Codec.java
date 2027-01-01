public interface Codec {
    int version();
    byte[] pack(byte[] input) throws Exception;
    byte[] unpack(byte[] input) throws Exception;
}
