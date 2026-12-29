package fish.wonder.tvremote;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Encrypted provider account and channel cache. The key never leaves Android Keystore. */
final class XtreamStore {
    private static final String ALIAS = "herbcast.xtream.provider.v1";
    private static final String FILE = "provider.dat";
    private XtreamStore() { }

    private static SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        java.security.Key existing = store.getKey(ALIAS, null);
        if (existing instanceof SecretKey) return (SecretKey) existing;
        KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build());
        return gen.generateKey();
    }

    static synchronized void save(File dir, JSONObject data) throws IOException {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = cipher.getIV();
            byte[] encrypted = cipher.doFinal(data.toString().getBytes(StandardCharsets.UTF_8));
            byte[] output = new byte[1 + iv.length + encrypted.length];
            output[0] = (byte) iv.length;
            System.arraycopy(iv, 0, output, 1, iv.length);
            System.arraycopy(encrypted, 0, output, 1 + iv.length, encrypted.length);
            File target = new File(dir, FILE), temp = new File(dir, FILE + ".tmp");
            Files.write(temp.toPath(), output);
            if (!temp.renameTo(target)) throw new IOException("Could not save encrypted provider details.");
        } catch (IOException e) { throw e; }
        catch (Exception e) { throw new IOException("Could not securely save provider details.", e); }
    }

    static synchronized JSONObject load(File dir) throws IOException, JSONException {
        File file = new File(dir, FILE);
        if (!file.isFile()) return new JSONObject();
        try {
            byte[] input = Files.readAllBytes(file.toPath());
            if (input.length < 30) throw new IOException("Saved provider data is incomplete.");
            int n = input[0] & 255;
            if (n < 12 || n > 32 || input.length <= 1 + n) throw new IOException("Saved provider data is invalid.");
            byte[] iv = new byte[n], encrypted = new byte[input.length - 1 - n];
            System.arraycopy(input, 1, iv, 0, n);
            System.arraycopy(input, 1 + n, encrypted, 0, encrypted.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
            return new JSONObject(new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8));
        } catch (JSONException e) { throw e; }
        catch (Exception e) { throw new IOException("Could not unlock saved provider details.", e); }
    }

    static synchronized void clear(File dir) {
        new File(dir, FILE).delete();
        new File(dir, FILE + ".tmp").delete();
        try {
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            if (store.containsAlias(ALIAS)) store.deleteEntry(ALIAS);
        } catch (Exception ignored) { }
    }

    static JSONArray channels(File dir) throws IOException, JSONException {
        JSONArray a = load(dir).optJSONArray("channels");
        return a == null ? new JSONArray() : a;
    }
    /** Provider channels grouped by the provider's live-TV category. URLs remain in this encrypted store. */
    static JSONArray groups(File dir) throws IOException, JSONException {
        JSONObject saved = load(dir);
        JSONArray channels = saved.optJSONArray("channels"), categories = saved.optJSONArray("categories");
        JSONArray out = new JSONArray();
        if (channels == null || channels.length() == 0) return out;
        java.util.LinkedHashMap<String, JSONObject> groups = new java.util.LinkedHashMap<>();
        if (categories != null) for (int i = 0; i < categories.length(); i++) {
            JSONObject c = categories.getJSONObject(i);
            String id = c.optString("id");
            groups.put(id, new JSONObject().put("name", c.optString("name", "Live TV")).put("items", new JSONArray()));
        }
        for (int i = 0; i < channels.length(); i++) {
            JSONObject channel = new JSONObject(channels.getJSONObject(i).toString());
            String id = channel.optString("note");
            JSONObject group = groups.get(id);
            if (group == null) {
                group = new JSONObject().put("name", channel.optString("categoryName", "Live TV")).put("items", new JSONArray());
                groups.put(id, group);
            }
            group.getJSONArray("items").put(channel);
        }
        for (JSONObject group : groups.values()) if (group.getJSONArray("items").length() > 0) out.put(group);
        return out;
    }

}
