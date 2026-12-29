package fish.wonder.tvremote;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Client for a provider-authorised Xtream Codes compatible API. */
final class Xtream {
    static final class Account {
        final String username, status, expiry;
        final int maxConnections, activeConnections;
        Account(JSONObject user) {
            username = user.optString("username");
            status = user.optString("status");
            expiry = user.optString("exp_date");
            maxConnections = user.optInt("max_connections");
            activeConnections = user.optInt("active_cons");
        }
    }

    static final class Category {
        final String id, name;
        Category(JSONObject o) {
            id = o.optString("category_id");
            name = o.optString("category_name", "Other");
        }
    }

    static final class Channel {
        final String id, name, logo, categoryId, streamUrl;
        Channel(String id, String name, String logo, String categoryId, String streamUrl) {
            this.id = id; this.name = name; this.logo = logo;
            this.categoryId = categoryId; this.streamUrl = streamUrl;
        }
        /** Safe metadata only. Never serialise the credential-bearing stream URL. */
        JSONObject json() throws JSONException {
            JSONObject o = new JSONObject().put("id", id).put("name", name).put("note", categoryId);
            if (!logo.isEmpty() && logo.startsWith("https://")) o.put("logo", logo);
            return o;
        }
    }

    private final String base, username, password;

    Xtream(String server, String username, String password) {
        String s = server == null ? "" : server.trim();
        if (!s.matches("(?i)^https?://[^\\s/?#]+(?::\\d{1,5})?(?:/[^?#]*)?/?$"))
            throw new IllegalArgumentException("Enter the provider server address, including http:// or https://.");
        this.base = s.replaceAll("/+$", "");
        this.username = required(username, "Enter your provider username.");
        this.password = required(password, "Enter your provider password.");
    }

    private static String required(String s, String message) {
        if (s == null || s.trim().isEmpty()) throw new IllegalArgumentException(message);
        return s.trim();
    }

    Account authenticate() throws IOException, JSONException {
        JSONObject response = api("");
        JSONObject user = response.optJSONObject("user_info");
        if (user == null || user.optInt("auth", 0) != 1)
            throw new IOException("The provider did not accept those login details.");
        String status = user.optString("status", "");
        if (!status.isEmpty() && !status.equalsIgnoreCase("Active"))
            throw new IOException("This provider account is not active.");
        return new Account(user);
    }

    List<Category> categories() throws IOException, JSONException {
        JSONArray rows = array("action=get_live_categories");
        if (rows == null) throw new IOException("The provider did not return live TV categories.");
        List<Category> out = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) out.add(new Category(rows.getJSONObject(i)));
        return out;
    }

    List<Channel> liveStreams(String categoryId) throws IOException, JSONException {
        String action = "action=get_live_streams";
        if (categoryId != null && !categoryId.isEmpty()) action += "&category_id=" + enc(categoryId);
        JSONArray rows = array(action);
        if (rows == null) throw new IOException("The provider did not return live TV channels.");
        List<Channel> out = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            String streamId = row.optString("stream_id");
            if (!streamId.matches("\\d+")) continue;
            String ext = row.optString("container_extension", "ts");
            if (!ext.matches("(?i)(ts|m3u8|mp4)")) ext = "ts";
            String path = base + "/live/" + encPath(username) + "/" + encPath(password) + "/" + streamId + "." + ext;
            out.add(new Channel("x" + streamId, clean(row.optString("name"), 100),
                row.optString("stream_icon", ""), row.optString("category_id", ""), path));
        }
        return out;
    }

    private JSONObject api(String action) throws IOException, JSONException {
        return new JSONObject(request(action));
    }

    private JSONArray array(String action) throws IOException, JSONException {
        return new JSONArray(request(action));
    }

    private String request(String action) throws IOException {
        String q = "username=" + enc(username) + "&password=" + enc(password);
        if (action != null && !action.isEmpty()) q += "&" + action;
        HttpURLConnection c = (HttpURLConnection) new URL(base + "/player_api.php?" + q).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(20000);
        c.setRequestMethod("GET");
        c.setRequestProperty("Accept", "application/json");
        c.setRequestProperty("User-Agent", "Herbcast/5.10");
        try {
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("Provider server returned HTTP " + code + ".");
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[16384];
                for (int n; (n = in.read(buffer)) > 0;) {
                    if (out.size() + n > 12 * 1024 * 1024) throw new IOException("Provider response is too large.");
                    out.write(buffer, 0, n);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); }
        catch (java.io.UnsupportedEncodingException e) { throw new IllegalStateException(e); }
    }

    private static String encPath(String s) { return enc(s).replace("+", "%20"); }

    private static String clean(String s, int max) {
        if (s == null) return "Channel";
        String v = s.replaceAll("[\\p{Cntrl}]", "").trim();
        if (v.isEmpty()) return "Channel";
        return v.length() > max ? v.substring(0, max) : v;
    }
}
