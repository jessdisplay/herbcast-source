package fish.wonder.tvremote;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Playlist-derived Sport + Wildlife favourites. Never stores or emits stream URLs. */
final class SportWildlife {
    private static final String LIST = "Sport + Wildlife", MANUAL = "Added manually";
    private static final int MOST = 30;

    /**
     * One of the eight groups, in the order they are shown. Every term is a whole word or phrase, so "abc" never
     * matches "crab cakes" and "nature" never matches "signature". A term that ends in * may run on ("espn*" takes
     * ESPN2 and ESPNews).
     */
    private static final class Rule {
        final String label;
        final Pattern channel, show, title, nickname, sport;
        final List<Pattern> wanted = new ArrayList<>();

        /**
         * @param channel  matched against the channel's name, guide id and playlist group
         * @param show     matched against a programme's title and description
         * @param title    matched against a programme's title only: words too common to trust in a description
         * @param nickname a team name that is also an ordinary word, which only counts beside one of the sport words
         */
        Rule(String label, String channel, String show, String title, String nickname, String sport) {
            this.label = label;
            this.channel = terms(channel);
            for (String t : channel.split(",")) wanted.add(terms(t));
            this.show = terms(show);
            this.title = terms(title);
            this.nickname = terms(nickname);
            this.sport = terms(sport);
        }

        /** How early in the list of terms the channel's name matches: the list starts with what was asked for first. Or -1. */
        int place(String text) {
            if (!channel.matcher(text).find()) return -1;
            for (int i = 0; i < wanted.size(); i++) if (wanted.get(i).matcher(text).find()) return i;
            return -1;
        }

        boolean onAir(String heading, String all) {
            return show != null && show.matcher(all).find() || title != null && title.matcher(heading).find()
                || nickname != null && nickname.matcher(all).find() && sport.matcher(all).find();
        }
    }

    private static final Rule[] RULES = {
        new Rule("Golf", "golf*, pga", "golf*, pga", null, null, null),
        new Rule("St. Louis Cardinals", "cardinals tv, st louis cardinals, saint louis cardinals, stl cardinals, mlb network",
            "st louis cardinals, saint louis cardinals, stl cardinals", null, null, null),
        new Rule("New England Patriots", "patriots, nbc sports boston, wbz, cbs boston, nbc 10 boston, nbc10 boston, wfxt, fox boston, nfl network, nfl redzone, nfl red zone",
            "new england patriots", null, "patriots", "nfl, football"),
        new Rule("Pittsburgh Penguins", "penguins, sportsnet pittsburgh, sportsnet pgh", "pittsburgh penguins", null, "penguins", "nhl, hockey"),
        new Rule("Seattle Kraken", "kraken, kong, king 5, king5", "seattle kraken", null, "kraken", "nhl, hockey"),
        new Rule("San Jose Sharks", "san jose sharks, nbc sports california", "san jose sharks", null, null, null),
        new Rule("National games", "espn*, tnt, abc, nhl network", null, null, null, null),
        new Rule("Snakes, wildlife & environment", "snake, reptile, wild, wildlife, wilderness, nature, animal, earth, nat geo wild",
            "snake, reptile, wildlife", "wild, wilderness, nature, animal, earth, nat geo wild", null, null),
    };
    /** The five teams are what the list is for, so they are served before golf, the national channels and wildlife. */
    private static final int FIRST_TEAM = 1, LAST_TEAM = 5, NATIONAL = 6, GUIDE_ONLY = 1000;
    /** A film or an episode in a playlist, not a live channel. */
    private static final Pattern FILM = Pattern.compile("/(movie|series)/");

    /** Names that hold one of the words above and mean something else. They are taken out before anything is matched. */
    private static final Pattern NOT = terms("arizona cardinals, az cardinals, cronulla sutherland sharks, cronulla sharks, cronulla, hong kong, king kong, donkey kong,"
        + " minnesota wild, wild card, wildcard, radio canada, abc news, abc kids, abc me, abc family, abc iview, abc australia");
    /** Australia's ABC is not the American network that shows the national games. */
    private static final Pattern AUSTRALIAN = terms("au, aus, australia, australian"), ABC = terms("abc");
    private static final Pattern RADIO = terms("radio, podcast, audio only");
    private static final Set<String> ENGLISH = words("english eng en");
    private static final Set<String> FOREIGN = words("arabic spanish espanol french deutsch german italian portuguese turkish russian polish hindi chinese japanese korean dutch greek ukrainian persian urdu");
    private static final Set<String> EXTRA = words("backup hevc h265 h264 hdr dolbyvision");
    private static final String[][] QUALITY = {{"sd", "576p", "480p"}, {"hd", "720p"}, {"fhd", "1080p", "1080i"}, {"4k", "uhd", "2160p"}};

    private static String cachedFor = "";
    private static JSONObject cached;

    private SportWildlife() { }

    /** A channel from a loaded playlist, with what was worked out about it. */
    private static final class Entry {
        final JSONObject channel;
        final String id, name;
        int category = -1, place = GUIDE_ONLY, turn;
        boolean pinned, backup;

        Entry(JSONObject channel, String id) {
            this.channel = channel;
            this.id = id;
            name = clean(channel.optString("name"));
        }
    }

    static synchronized JSONObject group(File dir) throws JSONException {
        long now = System.currentTimeMillis();
        String key = stamp(dir, "playlists.json") + "|" + stamp(dir, "guide.json") + "|" + stamp(dir, "sport-wildlife.json") + "|" + now / 3_600_000L; // the guide moves on
        if (cached != null && key.equals(cachedFor)) return new JSONObject(cached.toString());
        JSONArray providers = Playlists.all(dir);
        JSONObject epg = new JSONObject(new String(Guide.shown(dir, now), StandardCharsets.UTF_8)), saved = overrides(dir);
        Set<String> include = strings(saved.optJSONArray("include")), exclude = strings(saved.optJSONArray("exclude")), seen = new HashSet<>();

        // 1. Every channel that plays, and the first group its own name puts it in.
        List<Entry> all = new ArrayList<>();
        for (int p = 0; p < providers.length(); p++) {
            JSONArray items = Playlists.shown(providers.getJSONObject(p)).getJSONArray("items"); // without the channels found dead
            for (int n = 0; n < items.length(); n++) {
                JSONObject c = items.getJSONObject(n);
                String id = c.optString("id"), stable = stableKey(c);
                if (id.isEmpty() || exclude.contains(stable) || !seen.add(id)) continue;
                Entry e = new Entry(c, id);
                String text = clean(c.optString("name") + " " + c.optString("tvg") + " " + c.optString("note"));
                e.pinned = include.contains(stable);
                if (!e.pinned && (RADIO.matcher(text).find() || FILM.matcher(c.optString("url")).find())) continue;
                int[] found = byName(text);
                e.category = found[0];
                e.place = found[1];
                all.add(e);
            }
        }

        // 2. Each group's choices, in the order its terms were asked for (snakes before the rest of the wildlife).
        //    Channels matched only by what the guide says is on come last.
        List<LinkedHashMap<String, List<Entry>>> choices = new ArrayList<>();
        for (int r = 0; r < RULES.length; r++) choices.add(new LinkedHashMap<String, List<Entry>>());
        List<Entry> ordered = new ArrayList<>();
        for (Entry e : all) {
            if (e.category < 0) {
                e.place = GUIDE_ONLY;
                e.category = onAir(epg.optJSONArray(e.id));
            }
            if (e.category >= 0) ordered.add(e);
        }
        Collections.sort(ordered, new Comparator<Entry>() { public int compare(Entry a, Entry b) { return a.place - b.place; } });
        for (Entry e : ordered) {
            String same = sameChannel(e.name);
            if (same.isEmpty()) same = e.id;
            List<Entry> versions = choices.get(e.category).get(same);
            if (versions == null) choices.get(e.category).put(same, versions = new ArrayList<Entry>());
            versions.add(e);
        }

        // 3. The channels the household added by hand always get a place, each with its next-best version as the backup.
        //    The groups then take turns for the rest, so a playlist with thirty golf channels cannot push a team or
        //    the wildlife off the list.
        List<List<Entry>> picked = new ArrayList<>();
        for (int r = 0; r <= RULES.length; r++) picked.add(new ArrayList<Entry>());
        int room = MOST;
        for (Entry e : all) if (e.pinned && e.category < 0 && room > 0) {
            picked.get(RULES.length).add(e);
            room--;
        }
        List<Iterator<List<Entry>>> turns = new ArrayList<>();
        for (int r = 0; r < RULES.length; r++) { // inside a group the terms take turns too, so fifty ESPN channels don't hide TNT and ABC
            List<List<Entry>> line = new ArrayList<>();
            Map<Integer, Integer> had = new LinkedHashMap<>();
            for (List<Entry> versions : choices.get(r).values()) {
                Collections.sort(versions, BEST);
                if (versions.get(0).pinned) {
                    room = take(picked.get(r), versions, room);
                    continue;
                }
                Integer n = had.get(versions.get(0).place);
                had.put(versions.get(0).place, versions.get(0).turn = n == null ? 0 : n + 1);
                line.add(versions);
            }
            Collections.sort(line, new Comparator<List<Entry>>() { public int compare(List<Entry> a, List<Entry> b) { return a.get(0).turn - b.get(0).turn; } });
            turns.add(line.iterator());
        }
        for (int round = 0; round < 3; round++) { // one channel for every group, then all the team channels, then the rest
            for (boolean more = true; more && room > 0; ) {
                more = false;
                for (int r = 0; r < RULES.length && room > 0; r++) {
                    if (round == 1 && (r < FIRST_TEAM || r > LAST_TEAM) || !turns.get(r).hasNext()) continue;
                    room = take(picked.get(r), turns.get(r).next(), room);
                    more = round > 0;
                }
            }
        }

        JSONArray result = new JSONArray();
        for (int r = 0; r <= RULES.length; r++) for (Entry e : picked.get(r)) {
            String label = r < RULES.length ? RULES[r].label : MANUAL;
            JSONObject c = new JSONObject(e.channel.toString());
            c.remove("url"); // the smart-list API contains identities and artwork, never stream links
            c.put("smartFavourite", true).put("sportCategory", label).put("note", e.backup ? label + " \u00b7 Backup" : label);
            if (e.backup) c.put("backup", true);
            result.put(c);
        }
        cachedFor = key;
        cached = new JSONObject().put("name", LIST).put("smart", true).put("items", result);
        return new JSONObject(cached.toString());
    }

    /** Lists a channel and, if there is room, its next-best version as the backup. Returns the room that is left. */
    private static int take(List<Entry> list, List<Entry> versions, int room) {
        if (room < 1) return room;
        list.add(versions.get(0));
        if (versions.size() < 2 || room < 2) return room - 1;
        versions.get(1).backup = true;
        list.add(versions.get(1));
        return room - 2;
    }

    /** The group that a channel's own name, guide id and playlist group put it in, and how early in that group's terms. Or -1. */
    private static int[] byName(String text) {
        for (int r = 0; r < RULES.length; r++) {
            int place = RULES[r].place(r == NATIONAL && AUSTRALIAN.matcher(text).find() ? ABC.matcher(text).replaceAll(" ") : text);
            if (place >= 0) return new int[] {r, place};
        }
        return new int[] {-1, GUIDE_ONLY};
    }

    /** Adds a channel to the list for good, or keeps it off the list for good. */
    static synchronized void set(File dir, String id, boolean include) throws IOException, JSONException {
        if (id == null || id.trim().isEmpty()) return;
        JSONArray providers = Playlists.all(dir);
        String stable = null;
        for (int p = 0; p < providers.length() && stable == null; p++) {
            JSONArray items = providers.getJSONObject(p).optJSONArray("items");
            for (int n = 0; items != null && n < items.length(); n++) if (id.equals(items.getJSONObject(n).optString("id"))) { stable = stableKey(items.getJSONObject(n)); break; }
        }
        if (stable == null) return;
        JSONObject old = overrides(dir);
        JSONArray add = new JSONArray(), remove = new JSONArray();
        for (String v : strings(old.optJSONArray("include"))) if (!v.equals(stable)) add.put(v);
        for (String v : strings(old.optJSONArray("exclude"))) if (!v.equals(stable)) remove.put(v);
        (include ? add : remove).put(stable);
        JSONObject next = new JSONObject().put("include", add).put("exclude", remove);
        File tmp = new File(dir, "sport-wildlife.tmp");
        Files.write(tmp.toPath(), next.toString().getBytes(StandardCharsets.UTF_8));
        File target = new File(dir, "sport-wildlife.json");
        if (!tmp.renameTo(target)) throw new IOException("could not save Sport + Wildlife changes");
        cached = null; cachedFor = "";
    }

    private static String stamp(File dir, String name) {
        File f = new File(dir, name);
        return dir.getAbsolutePath() + ":" + name + ":" + f.lastModified() + ":" + f.length();
    }

    private static JSONObject overrides(File dir) {
        try { return new JSONObject(new String(Files.readAllBytes(new File(dir, "sport-wildlife.json").toPath()), StandardCharsets.UTF_8)); }
        catch (Exception e) { return new JSONObject(); }
    }

    private static Set<String> strings(JSONArray a) {
        Set<String> out = new LinkedHashSet<>();
        for (int i = 0; a != null && i < a.length(); i++) if (!a.optString(i).isEmpty()) out.add(a.optString(i));
        return out;
    }

    /** Stable across changing stream links, unlike the playback id. */
    private static String stableKey(JSONObject c) {
        return plain(c.optString("name")) + "|" + plain(c.optString("tvg"));
    }

    /** The first group that one of the channel's coming programmes belongs to, or -1. */
    private static int onAir(JSONArray programmes) {
        int best = -1;
        for (int i = 0; programmes != null && i < programmes.length() && best != 0; i++) {
            JSONArray p = programmes.optJSONArray(i);
            if (p == null) continue;
            String heading = clean(p.optString(2)), all = heading + " " + clean(p.optString(3));
            for (int r = 0; r < (best < 0 ? RULES.length : best); r++) if (RULES[r].onAir(heading, all)) { best = r; break; }
        }
        return best;
    }

    private static final Comparator<Entry> BEST = new Comparator<Entry>() {
        public int compare(Entry a, Entry b) { // the version picked by hand, then English, then the sharpest picture
            if (a.pinned != b.pinned) return a.pinned ? -1 : 1;
            int lang = language(b) - language(a);
            return lang != 0 ? lang : quality(b) - quality(a);
        }
    };

    /** The name without its picture size, language or codec, so "Sky Sports Golf HD" and "Sky Sports Golf FHD" are one channel. */
    private static String sameChannel(String name) {
        StringBuilder b = new StringBuilder();
        for (String w : name.split(" ")) if (!ENGLISH.contains(w) && !FOREIGN.contains(w) && !EXTRA.contains(w) && sharpness(w) < 0) b.append(w).append(' ');
        return b.toString().trim();
    }

    private static int sharpness(String word) {
        for (int q = 0; q < QUALITY.length; q++) for (String w : QUALITY[q]) if (w.equals(word)) return q + 1;
        return -1;
    }

    /** 4 for 4K down to 1 for SD, or 0 when the playlist doesn't say. The channel's own name counts before its group. */
    private static int quality(Entry e) {
        for (String text : new String[] {e.name, clean(e.channel.optString("note") + " " + e.channel.optString("tvg"))}) {
            int best = 0;
            for (String w : text.split(" ")) best = Math.max(best, sharpness(w));
            if (best > 0) return best;
        }
        return 0;
    }

    /** 2 when marked English, 0 when marked as another language, 1 when not marked: an unmarked channel is not taken to be foreign. */
    private static int language(Entry e) {
        for (String text : new String[] {e.name, clean(e.channel.optString("note") + " " + e.channel.optString("tvg"))}) {
            List<String> w = Arrays.asList(text.split(" "));
            if (!Collections.disjoint(w, ENGLISH)) return 2;
            if (!Collections.disjoint(w, FOREIGN)) return 0;
        }
        return 1;
    }

    /** Lower case, letters and digits only, one space between words, without the names in NOT. */
    private static String clean(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 4);
        boolean small = false;
        for (int i = 0; i < s.length(); i++) { // playlists often write HD and 4K in small raised letters
            char c = s.charAt(i);
            int at = "\u1d34\u1d30\u1da0\u1d41\u1d37\u2074\u02e2".indexOf(c);
            if (at >= 0 != small) b.append(' ');
            small = at >= 0;
            b.append(small ? "hdfuk4s".charAt(at) : c);
        }
        String t = b.toString().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
        return NOT == null ? t : NOT.matcher(t).replaceAll(" ").replaceAll(" +", " ").trim();
    }

    private static String plain(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", ""); }

    private static Set<String> words(String s) { return new HashSet<>(Arrays.asList(s.split(" "))); }

    /** One pattern for a comma-separated list of whole words and phrases. A plural, or a channel number straight after, still matches. */
    private static Pattern terms(String list) {
        if (list == null) return null;
        StringBuilder b = new StringBuilder("(?<![a-z0-9])(?:");
        Map<String, Boolean> done = new LinkedHashMap<>();
        for (String raw : list.split(",")) {
            String t = raw.trim();
            if (t.isEmpty() || done.put(t, true) != null) continue;
            if (done.size() > 1) b.append('|');
            boolean open = t.endsWith("*"), number = Character.isDigit(t.charAt(t.length() - 1));
            b.append(Pattern.quote(open ? t.substring(0, t.length() - 1) : t)).append(open ? "[a-z0-9]*" : number ? "" : "(?:s|[0-9]+)?");
        }
        return Pattern.compile(b.append(")(?![a-z0-9])").toString());
    }
}
