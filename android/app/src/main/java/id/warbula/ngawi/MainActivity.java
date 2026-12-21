package id.warbula.ngawi;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Base64;
import android.view.View;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.webkit.JavaScriptReplyProxy;
import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewCompat;
import androidx.webkit.WebViewFeature;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.Set;
import org.json.JSONException;
import org.json.JSONObject;

public final class MainActivity extends Activity {
    private static final String HOST_LOKAL = "appassets.androidplatform.net";
    private static final String ASAL_LOKAL = "https://" + HOST_LOKAL;
    private static final String ALAMAT_BUKU = ASAL_LOKAL + "/assets/book/index.html";
    private static final long JEDA_KELUAR_MS = 2000;

    /** Menutup satu lapisan (dialog, daftar isi, mode fokus); true bila ada yang ditutup. */
    private static final String JS_KEMBALI = "(function(){"
        + "var d=document.querySelectorAll('dialog[open]');"
        + "if(d.length){d[d.length-1].close();return true;}"
        + "var c=document.querySelector('#contents');"
        + "if(c&&!c.hidden){document.querySelector('#shade').click();return true;}"
        + "if(document.documentElement.classList.contains('fokus')){"
        + "document.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape',bubbles:true}));"
        + "return !document.documentElement.classList.contains('fokus');}"
        + "return false;})()";

    private WebView buku;
    private FrameLayout akar;
    private View layarPenuh;
    private WebChromeClient.CustomViewCallback panggilanLayarPenuh;
    private Pembaca pembaca;
    private JavaScriptReplyProxy balasan;
    private long kembaliTerakhir = -JEDA_KELUAR_MS;

    @Override protected void onCreate(Bundle keadaan) {
        super.onCreate(keadaan);
        // HP dikunci tegak seperti versi 1.1; tablet boleh mendatar karena buku punya tampilan tablet.
        if (getResources().getBoolean(R.bool.kunci_tegak)) {
            setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }
        akar = new FrameLayout(this);
        akar.setBackgroundColor(Color.rgb(238, 238, 221));
        buku = new WebView(this);
        // Tembus ke warna kertas di belakangnya, supaya tidak putih polos selama buku dimuat.
        buku.setBackgroundColor(Color.TRANSPARENT);
        akar.addView(buku, new FrameLayout.LayoutParams(-1, -1));
        setContentView(akar);

        aturWebView();
        pasangJembatan();
        buku.loadUrl(ALAMAT_BUKU);
    }

    private void aturWebView() {
        WebSettings setelan = buku.getSettings();
        setelan.setJavaScriptEnabled(true);
        setelan.setDomStorageEnabled(true);
        setelan.setAllowFileAccess(false);
        setelan.setAllowContentAccess(false);
        setelan.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        setelan.setSupportMultipleWindows(false);
        // Tata letak halaman tetap, tidak ikut ukuran huruf perangkat.
        setelan.setTextZoom(100);

        WebViewAssetLoader pemuat = new WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
            .build();
        buku.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest p) {
                return pemuat.shouldInterceptRequest(p.getUrl());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest p) {
                Uri uri = p.getUrl();
                boolean web = "https".equals(uri.getScheme()) || "http".equals(uri.getScheme());
                if (!p.isForMainFrame()) return !web;
                if (HOST_LOKAL.equals(uri.getHost())) {
                    v.loadUrl(ALAMAT_BUKU);
                } else if (web) {
                    bukaLuar(uri);
                }
                return true;
            }
        });
        buku.setWebChromeClient(new WebChromeClient() {
            @Override public void onShowCustomView(View tampilan, CustomViewCallback panggilan) {
                if (layarPenuh != null) {
                    panggilan.onCustomViewHidden();
                    return;
                }
                layarPenuh = tampilan;
                panggilanLayarPenuh = panggilan;
                akar.addView(tampilan, new FrameLayout.LayoutParams(-1, -1));
                aturBilahSistem(false);
            }
            @Override public void onHideCustomView() { tutupLayarPenuh(); }
        });
    }

    /** Berbagi dan pembacaan teks untuk jembatan.js; hanya untuk asal lokal, bukan bingkai video. */
    private void pasangJembatan() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
            || !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) return;
        pembaca = new Pembaca(this, (id, galat) -> runOnUiThread(() -> kabari(id, galat)));
        Set<String> asal = Collections.singleton(ASAL_LOKAL);
        WebViewCompat.addWebMessageListener(buku, "WarbulaApk", asal, (v, pesan, dari, utama, balas) -> {
            if (!utama || pesan.getData() == null) return;
            balasan = balas;
            terimaPesan(pesan.getData());
        });
        try (InputStream masuk = getResources().openRawResource(R.raw.jembatan)) {
            // InputStream.readAllBytes() baru ada di Android 13, jadi disalin manual.
            ByteArrayOutputStream isi = new ByteArrayOutputStream();
            byte[] potongan = new byte[4096];
            for (int n; (n = masuk.read(potongan)) > 0; ) isi.write(potongan, 0, n);
            String skrip = new String(isi.toByteArray(), StandardCharsets.UTF_8);
            WebViewCompat.addDocumentStartJavaScript(buku, skrip, asal);
        } catch (IOException e) {
            throw new IllegalStateException("jembatan.js tidak terbaca", e);
        }
    }

    private void terimaPesan(String data) {
        try {
            JSONObject pesan = new JSONObject(data);
            switch (pesan.getString("jenis")) {
                case "bagikan" -> bagikan(pesan.getString("teks"), pesan.getString("gambar"));
                case "ucap" -> pembaca.ucap(
                    pesan.getString("id"), pesan.getString("teks"), (float) pesan.getDouble("laju"));
                case "diam" -> pembaca.diam();
                default -> { }
            }
        } catch (JSONException | IOException e) {
            Toast.makeText(this, "Permintaan tidak dapat diproses.", Toast.LENGTH_SHORT).show();
        }
    }

    private void kabari(String id, boolean galat) {
        if (isDestroyed() || balasan == null) return;
        if (galat) {
            Toast.makeText(this, "Suara bahasa Indonesia belum tersedia di perangkat ini.",
                Toast.LENGTH_LONG).show();
        }
        balasan.postMessage("{\"id\":\"" + id + "\",\"galat\":" + galat + "}");
    }

    private void bagikan(String teks, String gambar) throws IOException {
        Intent kirim = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, teks);
        if (!gambar.isEmpty()) {
            File folder = new File(getCacheDir(), "bagikan");
            Files.createDirectories(folder.toPath());
            File berkas = new File(folder, "warbula.png");
            Files.write(berkas.toPath(), Base64.decode(gambar, Base64.DEFAULT));
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".berkas", berkas);
            kirim.setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            kirim.setClipData(ClipData.newRawUri("", uri));
        }
        startActivity(Intent.createChooser(kirim, "Bagikan"));
    }

    private void bukaLuar(Uri uri) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "Tidak ada aplikasi untuk membuka tautan ini.", Toast.LENGTH_SHORT).show();
        }
    }

    private void tutupLayarPenuh() {
        if (layarPenuh == null) return;
        akar.removeView(layarPenuh);
        layarPenuh = null;
        aturBilahSistem(true);
        panggilanLayarPenuh.onCustomViewHidden();
        panggilanLayarPenuh = null;
    }

    private void aturBilahSistem(boolean tampil) {
        WindowInsetsControllerCompat bilah = WindowCompat.getInsetsController(getWindow(), akar);
        bilah.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (tampil) bilah.show(WindowInsetsCompat.Type.systemBars());
        else bilah.hide(WindowInsetsCompat.Type.systemBars());
    }

    @Override public void onBackPressed() {
        if (layarPenuh != null) {
            tutupLayarPenuh();
            return;
        }
        buku.evaluateJavascript(JS_KEMBALI, ditangani -> {
            if ("true".equals(ditangani)) return;
            long kini = SystemClock.elapsedRealtime();
            if (kini - kembaliTerakhir < JEDA_KELUAR_MS) {
                finish();
                return;
            }
            kembaliTerakhir = kini;
            Toast.makeText(this, "Tekan sekali lagi untuk keluar", Toast.LENGTH_SHORT).show();
        });
    }

    @Override protected void onPause() {
        buku.onPause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        buku.onResume();
    }

    @Override protected void onDestroy() {
        tutupLayarPenuh();
        if (pembaca != null) pembaca.tutup();
        akar.removeView(buku);
        buku.destroy();
        super.onDestroy();
    }
}
