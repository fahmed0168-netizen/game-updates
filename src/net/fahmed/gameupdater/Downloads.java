package net.fahmed.gameupdater;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipFile;

/** Downloads release APKs in the background and reports progress. */
final class Downloads {

    interface Listener {
        void onProgress(String repo, int pct);

        void onDone(String repo, File file);

        void onError(String repo, String message);
    }

    private static Downloads instance;

    static synchronized Downloads get() {
        if (instance == null) instance = new Downloads();
        return instance;
    }

    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Set<String> running = new HashSet<String>();
    private Listener listener;

    private Downloads() {
    }

    void setListener(Listener l) {
        this.listener = l;
    }

    boolean isRunning(String repo) {
        return running.contains(repo);
    }

    static File dir(Context c) {
        File base = c.getExternalFilesDir(null);
        if (base == null) base = c.getFilesDir();
        File d = new File(base, "apk");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static File fileFor(Context c, GitHub.Game g) {
        String tag = g.tag == null ? "latest" : g.tag.replaceAll("[^A-Za-z0-9._-]", "_");
        return new File(dir(c), g.repo + "-" + tag + ".apk");
    }

    void start(final Context ctx, final GitHub.Game g) {
        if (g.apkUrl == null || g.apkUrl.length() == 0) return;
        if (running.contains(g.repo)) return;
        running.add(g.repo);
        final Context app = ctx.getApplicationContext();
        pool.execute(new Runnable() {
            public void run() {
                File tmp = new File(dir(app), g.repo + ".part");
                try {
                    download(g.apkUrl, tmp, g.repo);
                    if (!isApk(tmp)) throw new IOException("the file downloaded was not a valid APK");
                    File out = fileFor(app, g);
                    if (out.exists()) out.delete();
                    if (!tmp.renameTo(out)) throw new IOException("could not save the file");
                    cleanOld(app, g.repo, out);
                    running.remove(g.repo);
                    final File done = out;
                    ui.post(new Runnable() {
                        public void run() {
                            if (listener != null) listener.onDone(g.repo, done);
                        }
                    });
                } catch (Exception e) {
                    tmp.delete();
                    running.remove(g.repo);
                    final String msg = e.getMessage() == null ? "download failed" : e.getMessage();
                    ui.post(new Runnable() {
                        public void run() {
                            if (listener != null) listener.onError(g.repo, msg);
                        }
                    });
                }
            }
        });
    }

    private void download(String url, File out, String repo) throws IOException {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("User-Agent", "GameUpdates/1.0 (Android)");
            int code = c.getResponseCode();
            if (code >= 400) throw new IOException("GitHub answered " + code);
            long total = c.getContentLength();
            InputStream in = c.getInputStream();
            FileOutputStream fos = new FileOutputStream(out);
            byte[] buf = new byte[16384];
            long got = 0;
            int lastPct = -1;
            int n;
            while ((n = in.read(buf)) > 0) {
                fos.write(buf, 0, n);
                got += n;
                if (total > 0) {
                    final int pct = (int) (got * 100 / total);
                    if (pct != lastPct && pct % 2 == 0) {
                        lastPct = pct;
                        ui.post(new Runnable() {
                            public void run() {
                                if (listener != null) listener.onProgress(repo, pct);
                            }
                        });
                    }
                }
            }
            fos.close();
            in.close();
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static boolean isApk(File f) {
        if (f.length() < 4096) return false;
        ZipFile z = null;
        try {
            z = new ZipFile(f);
            return z.getEntry("AndroidManifest.xml") != null && z.getEntry("classes.dex") != null;
        } catch (Exception e) {
            return false;
        } finally {
            if (z != null) {
                try {
                    z.close();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static void cleanOld(Context c, String repo, File keep) {
        File[] files = dir(c).listFiles();
        if (files == null) return;
        String prefix = repo + "-";
        for (int i = 0; i < files.length; i++) {
            File f = files[i];
            if (f.equals(keep)) continue;
            String n = f.getName();
            if (n.toLowerCase(Locale.US).startsWith(prefix.toLowerCase(Locale.US))) f.delete();
        }
    }
}
