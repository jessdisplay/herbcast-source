package fish.wonder.tvremote;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Native TV-side provider setup. Credentials are entered on the TV and never sent to the phone remote. */
public final class ProviderActivity extends Activity {
    private EditText server, username, password;
    private TextView status;
    private Button connect;
    private final int ink = 0xFFF3F1EC;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().getDecorView().setBackgroundColor(0xFF101216);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(44), dp(28), dp(44), dp(28));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(page);
        TextView title = label("IPTV provider", 30, ink);
        page.addView(title);
        page.addView(label("Use the server address and login supplied by your authorised IPTV provider.", 16, 0xFFADB3BE));
        server = field("Server address (https://example.com)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        username = field("Username", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        password = field("Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        page.addView(server); page.addView(username); page.addView(password);
        status = label("Your provider details are stored encrypted on this TV.", 15, 0xFFADB3BE);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2); sp.topMargin = dp(12); page.addView(status, sp);
        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        connect = button("Connect provider", new View.OnClickListener() { public void onClick(View v) { connect(); } });
        actions.addView(connect);
        actions.addView(button("Remove provider", new View.OnClickListener() { public void onClick(View v) {
            XtreamStore.clear(getFilesDir());
            status.setText("Provider removed from this TV.");
        }}));
        actions.addView(button("Done", new View.OnClickListener() { public void onClick(View v) { finish(); }}));
        page.addView(actions);
        setContentView(scroll);
        try {
            JSONObject saved = XtreamStore.load(getFilesDir());
            server.setText(saved.optString("server"));
            username.setText(saved.optString("username"));
            if (saved.has("channels")) status.setText(saved.optJSONArray("channels").length() + " provider channels are saved on this TV.");
        } catch (Exception e) {
            status.setText("Saved provider data could not be opened. Re-enter your provider details.");
        }
    }

    private EditText field(String hint, int type) {
        EditText e = new EditText(this);
        e.setSingleLine(true); e.setTextSize(17); e.setTextColor(ink); e.setHintTextColor(0xFF858B96);
        e.setHint(hint); e.setInputType(type);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(56)); p.topMargin = dp(8);
        ((LinearLayout) ((ScrollView) getWindow().getDecorView().findViewById(android.R.id.content)).getChildAt(0)).addView(e, p);
        return e;
    }

    private TextView label(String value, int size, int color) {
        TextView t = new TextView(this); t.setText(value); t.setTextSize(size); t.setTextColor(color);
        return t;
    }

    private Button button(String text, View.OnClickListener click) {
        Button b = new Button(this); b.setText(text); b.setAllCaps(false); b.setOnClickListener(click);
        return b;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void connect() {
        final String s = server.getText().toString().trim();
        final String u = username.getText().toString().trim();
        final String p = password.getText().toString();
        if (s.isEmpty() || u.isEmpty() || p.isEmpty()) { status.setText("Enter the server, username and password."); return; }
        connect.setEnabled(false);
        status.setText("Checking provider login and loading live TV channels…");
        new Thread("xtream-connect") {
            @Override public void run() {
                try {
                    Xtream api = new Xtream(s, u, p);
                    Xtream.Account account = api.authenticate();
                    List<Xtream.Category> cats = api.categories();
                    List<Xtream.Channel> streams = api.liveStreams(null);
                    if (streams.isEmpty()) throw new java.io.IOException("The provider returned no live TV channels.");
                    Map<String, String> names = new HashMap<>();
                    JSONArray categoryData = new JSONArray();
                    for (Xtream.Category c : cats) {
                        names.put(c.id, c.name);
                        categoryData.put(new JSONObject().put("id", c.id).put("name", c.name));
                    }
                    JSONArray channelData = new JSONArray();
                    for (Xtream.Channel c : streams) {
                        JSONObject item = c.json().put("url", c.streamUrl);
                        String categoryName = names.get(c.categoryId);
                        if (categoryName != null) item.put("categoryName", categoryName);
                        channelData.put(item);
                    }
                    JSONObject saved = new JSONObject().put("server", s).put("username", u).put("password", p)
                        .put("status", account.status).put("expiry", account.expiry)
                        .put("categories", categoryData).put("channels", channelData);
                    XtreamStore.save(getFilesDir(), saved);
                    final String message = "Connected. " + streams.size() + " live channels across " + cats.size() + " categories are ready.";
                    runOnUiThread(new Runnable() { public void run() {
                        status.setText(message);
                        password.setText("");
                        connect.setEnabled(true);
                    }});
                } catch (final Exception e) {
                    runOnUiThread(new Runnable() { public void run() {
                        String m = e.getMessage();
                        status.setText(m == null ? "Could not connect. Check the server and login details." : m);
                        connect.setEnabled(true);
                    }});
                }
            }
        }.start();
    }
}
