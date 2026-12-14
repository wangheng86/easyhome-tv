import com.aiyakuaile.link.Wire;
import java.io.*;
import java.util.Base64;
import javax.crypto.AEADBadTagException;

public class WireTest {
    static void reject(byte[] data,String key,byte[] challenge,boolean reply) throws Exception {
        try {
            Wire.read(new ByteArrayInputStream(data),key,challenge,reply);
            throw new AssertionError("invalid input accepted");
        } catch(AEADBadTagException expected) {}
    }
    public static void main(String[] args) throws Exception {
        String key=Base64.getEncoder().encodeToString(Wire.random(32));
        byte[] nonce=Wire.random(64);
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        String message="剧集一:2020010101";
        Wire.send(out,key,nonce,true,message);
        byte[] data=out.toByteArray();
        if (!message.equals(Wire.read(new ByteArrayInputStream(data),key,nonce,true))) throw new AssertionError();
        reject(data,key,nonce,false);
        reject(data,key,Wire.random(64),true);
        reject(data,Base64.getEncoder().encodeToString(Wire.random(32)),nonce,true);
        data[data.length-1]^=1;
        reject(data,key,nonce,true);
        System.out.println("Wire round trip and four rejection checks passed");
    }
}
