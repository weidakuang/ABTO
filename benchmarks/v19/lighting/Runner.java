import com.abto.core.LightPacking;
import com.abto.core.Protocol;
public class Runner implements Codec{
    public int version(){return Protocol.VERSION;}
    public byte[] pack(byte[] input)throws Exception{return LightPacking.pack(input,26);}
    public byte[] unpack(byte[] input)throws Exception{return LightPacking.unpack(input,26);}
}
