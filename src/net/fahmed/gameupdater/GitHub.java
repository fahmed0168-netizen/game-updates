package net.fahmed.gameupdater;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Reads his public GitHub repos and their releases. */
final class GitHub {

    static final String OWNER = "fahmed0168-netizen";
    private static final String CACHE_FILE = "games-cache.json";

    /** Repos in his account that are tools, not games. */
    private static final Set<String> NOT_GAMES = new HashSet<String>(Arrays.asList(
            "keyboard-manager", "cmd-blocks", "game-updates"));

    private GitHub() {
    }

    static final class Game {
        String repo;
        String name;
        String tag;
        String title;
        String publishedAt;
        String apkName;
        String apkUrl;
        String releaseUrl;
        long apkSize;
        boolean hasApk;
        boolean hasPages;
        String pagesUrl;
        String digest;

        JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("repo", repo);
            o.put("name", name);
            o.put("tag", tag);
            o.put("title", title);
            o.put("publishedAt", publishedAt);
            o.put("apkName", apkName);
            o.put("apkUrl", apkUrl);
            o.put("releaseUrl", releaseUrl);
            o.put("apkSize", apkSize);
            o.put("hasApk", hasApk);
            o.put("hasPages", hasPages);
            o.put("pagesUrl", pagesUrl);
            o.put("digest", digest);
            return o;
        }

        static Game fromJson(JSONObject o) {
            Game g = new Game();
            g.repo = o.optString("repo");
            g.name = o.optString("name");
            g.tag = o.optString("tag");
            g.title = o.optString("title");
            g.publishedAt = o.optString("publishedAt");
            g.apkName = o.optString("apkName");
            g.apkUrl = o.optString("apkUrl");
            g.releaseUrl = o.optString("releaseUrl");
            g.apkSize = o.optLong("apkSize");
            g.hasApk = o.optBoolean("hasApk");
            g.hasPages = o.optBoolean("hasPages");
            g.pagesUrl = o.optString("pagesUrl");
            g.digest = o.optString("digest");
            return g;
        }
    }

    static final class Cache {
        long fetched;
        List<Game> games = new ArrayList<Game>();
    }

    /** All repos with at least one release, newest update first. */
    static List<Game> fetch(Context ctx) throws IOException, JSONException {
        List<Game> out = new ArrayList<Game>();
        JSONArray repos = new JSONArray(get(ctx, "https://api.github.com/users/" + OWNER + "/repos?per_page=100&sort=updated"));
        for (int i = 0; i < repos.length(); i++) {
            JSONObject r = repos.getJSONObject(i);
            String repo = r.optString("name");
            if (repo.length() == 0) continue;
            if (r.optBoolean("private") || r.optBoolean("fork")) continue;
            if (NOT_GAMES.contains(repo)) continue;
            JSONArray releases;
            try {
                releases = new JSONArray(get(ctx, "https://api.github.com/repos/" + OWNER + "/" + repo + "/releases?per_page=10"));
            } catch (IOException e) {
                String m = e.getMessage();
                if (m != null && m.indexOf("limiting") >= 0) throw e;
                continue;
            }
            Game g = pick(repo, releases, r.optBoolean("has_pages"));
            if (g != null) out.add(g);
        }
        return out;
    }

    /** Newest release that carries an APK; otherwise the newest release. */
    private static Game pick(String repo, JSONArray releases, boolean hasPages) throws JSONException {
        Game first = null;
        for (int i = 0; i < releases.length(); i++) {
            JSONObject rel = releases.getJSONObject(i);
            if (rel.optBoolean("draft")) continue;
            Game g = new Game();
            g.repo = repo;
            g.name = pretty(repo);
            g.tag = rel.optString("tag_name");
            g.title = rel.optString("name");
            g.publishedAt = rel.optString("published_at");
            g.releaseUrl = rel.optString("html_url");
            g.hasPages = hasPages;
            if (hasPages) g.pagesUrl = "https://" + OWNER + ".github.io/" + repo + "/";
            JSONArray assets = rel.optJSONArray("assets");
            if (assets != null) {
                for (int j = 0; j < assets.length(); j++) {
                    JSONObject a = assets.getJSONObject(j);
                    String an = a.optString("name");
                    if (an.toLowerCase(Locale.US).endsWith(".apk")) {
                        g.apkName = an;
                        g.apkUrl = a.optString("browser_download_url");
                        g.apkSize = a.optLong("size");
                        g.digest = a.optString("digest");
                        g.hasApk = true;
                        break;
                    }
                }
            }
            if (g.hasApk) return g;
            if (first == null) first = g;
        }
        return first;
    }

    static String pretty(String repo) {
        if (repo.equals("the-maze")) return "MAZEBOUND";
        String[] parts = repo.split("-");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (sb.length() > 0) sb.append(' ');
            String p = parts[i];
            if (p.equalsIgnoreCase("grannys")) sb.append("GRANNY'S");
            else sb.append(p.toUpperCase(Locale.US));
        }
        return sb.toString();
    }

    private static String get(Context ctx, String url) throws IOException {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(25000);
            c.setRequestProperty("User-Agent", "GameUpdates/1.0 (Android)");
            c.setRequestProperty("Accept", "application/vnd.github+json");
            if (c instanceof javax.net.ssl.HttpsURLConnection) {
                try {
                    ((javax.net.ssl.HttpsURLConnection) c)
                            .setSSLSocketFactory(Tls.context(ctx).getSocketFactory());
                } catch (Exception e) {
                    throw new IOException("could not set up TLS");
                }
            }
            int code = c.getResponseCode();
            String body = readAll(code >= 400 ? c.getErrorStream() : c.getInputStream());
            if (code == 403 || code == 429) {
                throw new IOException("GitHub is limiting requests - try again in an hour");
            }
            if (code >= 400) throw new IOException("GitHub answered " + code);
            return body;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String readAll(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return new String(bos.toByteArray(), "UTF-8");
    }

    static Cache readCache(Context c) {
        File f = new File(c.getFilesDir(), CACHE_FILE);
        if (!f.exists()) return null;
        try {
            FileInputStream in = new FileInputStream(f);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            in.close();
            JSONObject o = new JSONObject(new String(bos.toByteArray(), "UTF-8"));
            Cache cache = new Cache();
            cache.fetched = o.optLong("fetched");
            JSONArray arr = o.optJSONArray("games");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) cache.games.add(Game.fromJson(arr.getJSONObject(i)));
            }
            return cache;
        } catch (Exception e) {
            return null;
        }
    }

    static void writeCache(Context c, List<Game> games) {
        try {
            JSONArray arr = new JSONArray();
            for (int i = 0; i < games.size(); i++) arr.put(games.get(i).toJson());
            JSONObject o = new JSONObject();
            o.put("fetched", System.currentTimeMillis());
            o.put("games", arr);
            FileOutputStream out = new FileOutputStream(new File(c.getFilesDir(), CACHE_FILE));
            out.write(o.toString().getBytes("UTF-8"));
            out.close();
        } catch (Exception ignored) {
        }
    }
}
