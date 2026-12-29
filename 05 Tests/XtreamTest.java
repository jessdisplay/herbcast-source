package fish.wonder.tvremote;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/** Host-side contract test for the Xtream adapter using a local fake provider. */
public final class XtreamTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static Map<String, String> query(String raw) throws Exception {
        Map<String, String> out = new HashMap<>();
        if (raw == null) return out;
        for (String pair : raw.split("&")) {
            int i = pair.indexOf('=');
            if (i > 0) out.put(URLDecoder.decode(pair.substring(0, i), "UTF-8"),
                URLDecoder.decode(pair.substring(i + 1), "UTF-8"));
        }
        return out;
    }

    private static void respond(HttpExchange x, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        x.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        x.sendResponseHeaders(status, bytes.length);
        x.getResponseBody().write(bytes);
        x.close();
    }

    public static void main(String[] args) throws Exception {
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/player_api.php", x -> {
            try {
                Map<String, String> q = query(x.getRequestURI().getRawQuery());
                if (!"demo user".equals(q.get("username")) || !"p@ss word".equals(q.get("password"))) {
                    respond(x, 200, "{\"user_info\":{\"auth\":0,\"status\":\"Disabled\"}}");
                } else if ("get_live_categories".equals(q.get("action"))) {
                    respond(x, 200, "[{\"category_id\":\"10\",\"category_name\":\"Sport\"},{\"category_id\":\"20\",\"category_name\":\"News\"}]");
                } else if ("get_live_streams".equals(q.get("action"))) {
                    respond(x, 200, "[{\"stream_id\":\"101\",\"name\":\"Test Sport\",\"category_id\":\"10\",\"container_extension\":\"m3u8\"},{\"stream_id\":\"202\",\"name\":\"Test News\",\"category_id\":\"20\",\"container_extension\":\"ts\"}]");
                } else {
                    respond(x, 200, "{\"user_info\":{\"auth\":1,\"username\":\"demo user\",\"status\":\"Active\",\"max_connections\":2,\"active_cons\":1,\"exp_date\":\"1893456000\"}}");
                }
            } catch (Exception e) {
                respond(x, 500, "{}");
            }
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            Xtream api = new Xtream(base, "demo user", "p@ss word");
            Xtream.Account account = api.authenticate();
            check("Active".equals(account.status), "account status was not parsed");
            check(account.maxConnections == 2 && account.activeConnections == 1, "connection limits were not parsed");

            java.util.List<Xtream.Category> categories = api.categories();
            check(categories.size() == 2 && "Sport".equals(categories.get(0).name), "categories were not loaded");

            java.util.List<Xtream.Channel> channels = api.liveStreams(null);
            check(channels.size() == 2, "live channels were not loaded");
            Xtream.Channel first = channels.get(0);
            check("Test Sport".equals(first.name), "channel name was not parsed");
            check(first.streamUrl.contains("/demo%20user/p%40ss%20word/101.m3u8"), "credential path segments were not safely encoded");
            JSONObject safe = first.json();
            check(!safe.has("url") && !safe.toString().contains("p@ss"), "credential-bearing URL leaked into channel metadata");

            boolean rejected = false;
            try { new Xtream(base, "bad", "bad").authenticate(); }
            catch (IOException expected) { rejected = true; }
            check(rejected, "invalid provider login was not rejected");
            System.out.println("Xtream contract tests passed: authentication, categories, streams, URL encoding and metadata redaction.");
        } finally {
            server.stop(0);
        }
    }
}
