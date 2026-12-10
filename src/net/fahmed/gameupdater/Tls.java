package net.fahmed.gameupdater;

import android.content.Context;

import java.io.InputStream;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/**
 * The phone's own trust store plus a couple of public roots it may predate.
 *
 * Android 7.0 shipped in 2016. GitHub's download host (release-assets.githubusercontent.com)
 * now chains through Let's Encrypt to ISRG Root X1, which only reached Android in 7.1.1,
 * so the system store alone reports "Trust anchor for certification path not found".
 * These roots are the same public ones every current system already trusts; nothing here
 * weakens hostname checking, which stays the default.
 */
final class Tls {

    private static final String[] ROOTS = {"isrg-root-x1.pem", "isrg-root-x2.pem"};

    private static SSLContext context;

    private Tls() {
    }

    /** Returns null when the extra roots cannot be loaded; callers then use the platform default. */
    static synchronized SSLContext context(Context app) {
        if (context != null) return context;
        try {
            context = build(app);
        } catch (Throwable t) {
            context = null;
        }
        return context;
    }

    private static SSLContext build(Context app) throws Exception {

        TrustManagerFactory system = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        system.init((KeyStore) null);

        KeyStore extraStore = KeyStore.getInstance(KeyStore.getDefaultType());
        extraStore.load(null, null);
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        for (int i = 0; i < ROOTS.length; i++) {
            InputStream in = app.getAssets().open("roots/" + ROOTS[i]);
            Collection<? extends Certificate> certs;
            try {
                certs = cf.generateCertificates(in);
            } finally {
                in.close();
            }
            int n = 0;
            for (Certificate cert : certs) {
                extraStore.setCertificateEntry(ROOTS[i] + "-" + (n++), cert);
            }
        }
        TrustManagerFactory extra = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        extra.init(extraStore);

        final X509TrustManager systemTm = first(system.getTrustManagers());
        final X509TrustManager extraTm = first(extra.getTrustManagers());
        if (systemTm == null || extraTm == null) {
            throw new IllegalStateException("no X509 trust manager");
        }

        X509TrustManager both = new X509TrustManager() {
            public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                systemTm.checkClientTrusted(chain, authType);
            }

            public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
                try {
                    systemTm.checkServerTrusted(chain, authType);
                } catch (CertificateException e) {
                    extraTm.checkServerTrusted(chain, authType);
                }
            }

            public X509Certificate[] getAcceptedIssuers() {
                List<X509Certificate> all = new ArrayList<X509Certificate>();
                X509Certificate[] a = systemTm.getAcceptedIssuers();
                if (a != null) {
                    for (int i = 0; i < a.length; i++) all.add(a[i]);
                }
                X509Certificate[] b = extraTm.getAcceptedIssuers();
                if (b != null) {
                    for (int i = 0; i < b.length; i++) all.add(b[i]);
                }
                return all.toArray(new X509Certificate[all.size()]);
            }
        };

        SSLContext c = SSLContext.getInstance("TLS");
        c.init(null, new TrustManager[]{both}, null);
        context = c;
        return c;
    }

    private static X509TrustManager first(TrustManager[] managers) {
        if (managers == null) return null;
        for (int i = 0; i < managers.length; i++) {
            if (managers[i] instanceof X509TrustManager) return (X509TrustManager) managers[i];
        }
        return null;
    }
}
