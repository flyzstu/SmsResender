import androidx.datastore.preferences.PreferencesProto;
import androidx.datastore.preferences.PreferencesMapCompat;
import java.io.FileOutputStream;
import java.io.ByteArrayInputStream;
import java.util.Map;

public class GenSeed {
    public static void main(String[] args) throws Exception {
        PreferencesProto.PreferenceMap.Builder b = PreferencesProto.PreferenceMap.newBuilder();
        b.putPreferences("forward_all", PreferencesProto.Value.newBuilder().setBoolean(true).build());
        b.putPreferences("api_url", PreferencesProto.Value.newBuilder()
                .setString("http://192.168.100.2:9999/sms").build());
        b.putPreferences("api_method", PreferencesProto.Value.newBuilder().setString("POST").build());
        b.putPreferences("api_body", PreferencesProto.Value.newBuilder()
                .setString("{\"sender\": \"{sender}\", \"content\": \"{contentJson}\", \"time\": \"{time}\"}").build());
        b.putPreferences("max_attempts", PreferencesProto.Value.newBuilder().setInteger(3).build());
        b.putPreferences("notify_failure", PreferencesProto.Value.newBuilder().setBoolean(true).build());
        byte[] out = b.build().toByteArray();
        FileOutputStream f = new FileOutputStream("seed3.pb");
        f.write(out);
        f.close();
        System.out.println("size=" + out.length);
        StringBuilder hex = new StringBuilder();
        for (byte x : out) hex.append(String.format("%02x", x));
        System.out.println("hex=" + hex);

        // 用 App 同款解析路径回读验证
        // App 同款解析链路：PreferencesSerializer.readFrom -> PreferenceMap.parseFrom
        PreferencesProto.PreferenceMap back = PreferencesProto.PreferenceMap
                .parseFrom(new ByteArrayInputStream(out));
        System.out.println("=== 回读验证（App同款解析器）===");
        for (Map.Entry<String, PreferencesProto.Value> e : back.getPreferencesMap().entrySet()) {
            PreferencesProto.Value v = e.getValue();
            String desc;
            switch (v.getValueCase()) {
                case BOOLEAN: desc = "bool=" + v.getBoolean(); break;
                case STRING: desc = "str=" + v.getString(); break;
                case INTEGER: desc = "int=" + v.getInteger(); break;
                case VALUE_NOT_SET: desc = "!!VALUE_NOT_SET!!"; break;
                default: desc = v.getValueCase().toString();
            }
            System.out.println("  " + e.getKey() + " -> " + desc);
        }
    }
}
