package net.fahmed.gameupdater;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

public class MainActivity extends Activity {

    private static final int BG = 0xFF0E0E12;
    private static final int CARD = 0xFF191922;
    private static final int TRACK = 0xFF2A2A36;
    private static final int ACCENT = 0xFF35C46A;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int DIM = 0xFF9AA0B4;
    private static final int WARN = 0xFFFFC65C;
    private static final long STALE_MS = 30L * 60L * 1000L;
    private static final long MIN_GAP_MS = 60L * 1000L;

    private LinearLayout list;
    private TextView subtitle;
    private TextView refresh;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, TextView> buttons = new HashMap<String, TextView>();
    private final Map<String, TextView> statuses = new HashMap<String, TextView>();
    private final Map<String, LinearLayout> bars = new HashMap<String, LinearLayout>();
    private final Map<String, View> fills = new HashMap<String, View>();
    private final Map<String, View> rests = new HashMap<String, View>();

    private List<GitHub.Game> games = new ArrayList<GitHub.Game>();
    private long fetchedAt;
    private long lastAttempt;
    private boolean loading;
    private String lastError;

    private final Downloads.Listener downloadListener = new Downloads.Listener() {
        public void onProgress(final String repo, final int pct) {
            ui.post(new Runnable() {
                public void run() {
                    setStatus(repo, "Downloading " + pct + "%", DIM);
                    setBar(repo, pct, true);
                }
            });
        }

        public void onDone(final String repo, final File f) {
            ui.post(new Runnable() {
                public void run() {
                    setBar(repo, 100, false);
                    setStatus(repo, "Downloaded - tap INSTALL", ACCENT);
                    TextView b = buttons.get(repo);
                    if (b != null) b.setText("INSTALL");
                }
            });
        }

        public void onError(final String repo, final String msg) {
            ui.post(new Runnable() {
                public void run() {
                    setBar(repo, 0, false);
                    setStatus(repo, msg, WARN);
                    TextView b = buttons.get(repo);
                    if (b != null) b.setText("RETRY");
                }
            });
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        buildUi();
        Downloads.get().setListener(downloadListener);

        GitHub.Cache cache = GitHub.readCache(this);
        if (cache != null && !cache.games.isEmpty()) {
            games = cache.games;
            fetchedAt = cache.fetched;
            render();
        } else {
            message("Loading your games...");
        }
        if (cache == null || System.currentTimeMillis() - cache.fetched > STALE_MS) {
            refresh();
        }
    }

    @Override
    protected void onDestroy() {
        Downloads.get().setListener(null);
        super.onDestroy();
    }

    // ---------------------------------------------------------------- UI

    private int dp(float v) {
        return (int) (getResources().getDisplayMetrics().density * v + 0.5f);
    }

    private GradientDrawable box(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private TextView label(String text, float size, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        return t;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(16), dp(18), dp(16), dp(6));
        header.addView(label("GAME UPDATES", 22, true, WHITE));

        LinearLayout subRow = new LinearLayout(this);
        subRow.setOrientation(LinearLayout.HORIZONTAL);
        subRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(6);

        subtitle = label("github.com/" + GitHub.OWNER, 12, false, DIM);
        subtitle.setSingleLine(true);
        subtitle.setEllipsize(TextUtils.TruncateAt.END);
        subRow.addView(subtitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        refresh = label("REFRESH", 13, true, BG);
        refresh.setBackground(box(ACCENT, 16));
        refresh.setPadding(dp(14), dp(7), dp(14), dp(7));
        refresh.setGravity(Gravity.CENTER);
        refresh.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                refresh();
            }
        });
        subRow.addView(refresh);
        header.addView(subRow, subLp);
        root.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(16), dp(10), dp(16), dp(24));
        scroll.addView(list, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
    }

    private void message(String text) {
        list.removeAllViews();
        TextView t = label(text, 14, false, DIM);
        t.setPadding(0, dp(20), 0, 0);
        list.addView(t);
    }

    private void render() {
        buttons.clear();
        statuses.clear();
        bars.clear();
        fills.clear();
        rests.clear();
        list.removeAllViews();

        if (lastError != null && lastError.length() > 0) {
            TextView err = label(lastError, 13, false, WARN);
            err.setPadding(0, dp(2), 0, dp(10));
            list.addView(err);
        }
        if (games.isEmpty()) {
            message(lastError != null ? "Tap REFRESH to try again."
                    : "No games found on your account yet.");
            return;
        }
        for (int i = 0; i < games.size(); i++) list.addView(buildRow(games.get(i)));

        initSeen();

        TextView foot = label(footerLine(), 12, false, DIM);
        foot.setPadding(0, dp(4), 0, 0);
        list.addView(foot);
    }

    private View buildRow(final GitHub.Game g) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(box(CARD, 14));
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        card.setLayoutParams(lp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = label(g.name, 18, true, WHITE);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        top.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (isNew(g)) {
            TextView badge = label("NEW", 11, true, BG);
            badge.setBackground(box(ACCENT, 5));
            badge.setPadding(dp(7), dp(2), dp(7), dp(2));
            top.addView(badge);
        }
        card.addView(top);

        TextView ver = label(versionLine(g), 13, false, DIM);
        ver.setPadding(0, dp(4), 0, 0);
        card.addView(ver);

        TextView status = label("", 13, false, WARN);
        status.setPadding(0, dp(5), 0, 0);
        status.setVisibility(View.GONE);
        card.addView(status);
        statuses.put(g.repo, status);

        LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        track.setBackground(box(TRACK, 2));
        LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(4));
        trackLp.topMargin = dp(9);
        track.setLayoutParams(trackLp);
        track.setVisibility(View.GONE);
        View fill = new View(this);
        fill.setBackground(box(ACCENT, 2));
        View rest = new View(this);
        track.addView(fill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0f));
        track.addView(rest, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
        card.addView(track);
        bars.put(g.repo, track);
        fills.put(g.repo, fill);
        rests.put(g.repo, rest);

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams actionLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionLp.topMargin = dp(11);
        actionRow.setLayoutParams(actionLp);

        final TextView action = label(g.hasApk ? "DOWNLOAD" : (g.hasPages ? "PLAY" : "RELEASE PAGE"), 14, true, BG);
        action.setBackground(box(ACCENT, 10));
        action.setPadding(dp(20), dp(9), dp(20), dp(9));
        action.setGravity(Gravity.CENTER);
        action.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                onAction(g);
            }
        });
        actionRow.addView(action);
        card.addView(actionRow);
        buttons.put(g.repo, action);
        return card;
    }

    private void setStatus(String repo, String text, int color) {
        TextView t = statuses.get(repo);
        if (t == null) return;
        if (text == null || text.length() == 0) {
            t.setVisibility(View.GONE);
            return;
        }
        t.setText(text);
        t.setTextColor(color);
        t.setVisibility(View.VISIBLE);
    }

    private void setBar(String repo, int pct, boolean visible) {
        LinearLayout track = bars.get(repo);
        View fill = fills.get(repo);
        View rest = rests.get(repo);
        if (track == null || fill == null || rest == null) return;
        track.setVisibility(visible ? View.VISIBLE : View.GONE);
        int p = Math.max(0, Math.min(100, pct));
        LinearLayout.LayoutParams fp = (LinearLayout.LayoutParams) fill.getLayoutParams();
        fp.weight = p;
        fill.setLayoutParams(fp);
        LinearLayout.LayoutParams rp = (LinearLayout.LayoutParams) rest.getLayoutParams();
        rp.weight = 100 - p;
        rest.setLayoutParams(rp);
    }

    // ------------------------------------------------------------ actions

    private void onAction(GitHub.Game g) {
        if (!g.hasApk) {
            openUrl(g.hasPages && g.pagesUrl != null && g.pagesUrl.length() > 0 ? g.pagesUrl : g.releaseUrl);
            return;
        }
        File f = Downloads.fileFor(this, g);
        if (f.exists() && f.length() > 0) {
            install(f);
            return;
        }
        if (Downloads.get().isRunning(g.repo)) {
            setStatus(g.repo, "Already downloading", DIM);
            return;
        }
        markSeen(g);
        setStatus(g.repo, "Starting download...", DIM);
        setBar(g.repo, 0, true);
        TextView b = buttons.get(g.repo);
        if (b != null) b.setText("...");
        Downloads.get().start(getApplicationContext(), g);
    }

    private void openUrl(String url) {
        if (url == null || url.length() == 0) return;
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, "No browser found", Toast.LENGTH_LONG).show();
        }
    }

    private void install(File apk) {
        if (!canInstall()) {
            askInstallPermission(apk);
            return;
        }
        launchInstaller(apk);
    }

    private boolean canInstall() {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                return getPackageManager().canRequestPackageInstalls();
            }
            return Settings.Secure.getInt(getContentResolver(),
                    Settings.Secure.INSTALL_NON_MARKET_APPS) == 1;
        } catch (Exception e) {
            return true;
        }
    }

    private void askInstallPermission(final File apk) {
        new AlertDialog.Builder(this)
                .setTitle("Allow installs")
                .setMessage("Android needs your permission before this app can install a game.\n\n"
                        + "Turn on \"Unknown sources\" (Settings > Security) for GAME UPDATES, then come back and tap INSTALL.")
                .setPositiveButton("OPEN SETTINGS", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        try {
                            if (Build.VERSION.SDK_INT >= 26) {
                                Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                        Uri.parse("package:" + getPackageName()));
                                startActivity(i);
                            } else {
                                startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS));
                            }
                        } catch (Exception e) {
                            Toast.makeText(MainActivity.this, "Open Settings > Security yourself",
                                    Toast.LENGTH_LONG).show();
                        }
                    }
                })
                .setNegativeButton("CANCEL", null)
                .show();
    }

    private void launchInstaller(File apk) {
        Uri uri = ApkProvider.uriFor(apk.getName());
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(uri, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            grantUriPermission("com.android.packageinstaller", uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            grantUriPermission("com.google.android.packageinstaller", uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {
        }
        try {
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "This phone has no installer for APKs", Toast.LENGTH_LONG).show();
        }
    }

    // ------------------------------------------------------------ refresh

    private void refresh() {
        if (loading) return;
        long now = System.currentTimeMillis();
        if (!games.isEmpty() && lastAttempt > 0 && now - lastAttempt < MIN_GAP_MS) {
            Toast.makeText(this, "Just checked GitHub a moment ago", Toast.LENGTH_SHORT).show();
            return;
        }
        lastAttempt = now;
        loading = true;
        refresh.setText("...");
        subtitle.setText("Checking GitHub...");
        new Thread(new Runnable() {
            public void run() {
                try {
                    final List<GitHub.Game> fresh = GitHub.fetch(getApplicationContext());
                    GitHub.writeCache(MainActivity.this, fresh);
                    ui.post(new Runnable() {
                        public void run() {
                            games = fresh;
                            fetchedAt = System.currentTimeMillis();
                            loading = false;
                            refresh.setText("REFRESH");
                            lastError = null;
                            subtitle.setTextColor(DIM);
                            subtitle.setText("github.com/" + GitHub.OWNER);
                            render();
                        }
                    });
                } catch (final Exception e) {
                    ui.post(new Runnable() {
                        public void run() {
                            loading = false;
                            refresh.setText("REFRESH");
                            lastError = e.getMessage() == null ? "Could not reach GitHub" : e.getMessage();
                            subtitle.setTextColor(DIM);
                            subtitle.setText("github.com/" + GitHub.OWNER);
                            if (games.isEmpty()) render();
                            else {
                                render();
                                Toast.makeText(MainActivity.this, lastError, Toast.LENGTH_LONG).show();
                            }
                        }
                    });
                }
            }
        }).start();
    }

    // -------------------------------------------------------------- text

    private String footerLine() {
        if (fetchedAt == 0) return "";
        return "Updated " + ago(fetchedAt) + "  ·  " + games.size() + " games";
    }

    private String versionLine(GitHub.Game g) {
        StringBuilder sb = new StringBuilder();
        sb.append(g.tag);
        if (g.hasApk && g.apkSize > 0) sb.append("  ·  ").append(size(g.apkSize));
        if (g.publishedAt != null && g.publishedAt.length() > 0) {
            String a = agoIso(g.publishedAt);
            if (a.length() > 0) sb.append("  ·  ").append(a);
        }
        if (!g.hasApk) sb.append(g.hasPages ? "  ·  browser version" : "  ·  PC build only");
        return sb.toString();
    }

    private String size(long bytes) {
        if (bytes >= 1024L * 1024L) {
            return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        }
        return Math.max(1, bytes / 1024) + " KB";
    }

    private String ago(long millis) {
        long s = (System.currentTimeMillis() - millis) / 1000;
        if (s < 60) return "just now";
        if (s < 3600) return (s / 60) + " min ago";
        if (s < 86400) return (s / 3600) + " h ago";
        long d = s / 86400;
        return d == 1 ? "1 day ago" : d + " days ago";
    }

    private String agoIso(String iso) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            f.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = f.parse(iso);
            return ago(d.getTime());
        } catch (Exception e) {
            return "";
        }
    }

    private SharedPreferences prefs() {
        return getSharedPreferences("seen", MODE_PRIVATE);
    }

    private boolean isNew(GitHub.Game g) {
        SharedPreferences p = prefs();
        if (!p.getBoolean("ready", false)) return false;
        String seen = p.getString("tag_" + g.repo, "");
        return seen.length() > 0 && g.tag != null && !seen.equals(g.tag);
    }

    private void markSeen(GitHub.Game g) {
        prefs().edit().putString("tag_" + g.repo, g.tag == null ? "" : g.tag).apply();
    }

    private void initSeen() {
        SharedPreferences p = prefs();
        if (p.getBoolean("ready", false)) return;
        SharedPreferences.Editor e = p.edit();
        for (int i = 0; i < games.size(); i++) {
            GitHub.Game g = games.get(i);
            e.putString("tag_" + g.repo, g.tag == null ? "" : g.tag);
        }
        e.putBoolean("ready", true);
        e.apply();
    }
}
