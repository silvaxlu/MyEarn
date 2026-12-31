package br.meuturno;
import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.util.Base64;
import android.webkit.*;
import android.widget.Toast;
import java.io.*;

public class MainActivity extends Activity {
  static final String BASE = "https://silvaxlu.github.io/MyEarn/"; // mesma origem: mantém os dados salvos
  static volatile boolean visivel;
  private WebView web;
  private ValueCallback<Uri[]> escolha;
  private boolean pediuSobrepor;

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    web = new WebView(this);
    web.setFitsSystemWindows(true);
    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
    web.addJavascriptInterface(new Ponte(), "AndroidApp");
    web.setWebChromeClient(new WebChromeClient() {
      @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
        if (escolha != null) escolha.onReceiveValue(null);
        escolha = cb;
        startActivityForResult(p.createIntent(), 1);
        return true;
      }
    });
    try (InputStream in = getAssets().open("index.html")) {
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      byte[] buf = new byte[8192];
      for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
      web.loadDataWithBaseURL(BASE, out.toString("UTF-8"), "text/html", "UTF-8", null);
    } catch (IOException e) { throw new RuntimeException(e); }
    setContentView(web);
    if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS}, 2);
    else requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 2);
  }
  @Override protected void onResume() { super.onResume(); visivel = true; }
  @Override protected void onPause() { visivel = false; super.onPause(); }
  @Override protected void onActivityResult(int req, int res, Intent d) {
    if (req == 1 && escolha != null) { escolha.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, d)); escolha = null; }
  }

  class Ponte {
    @JavascriptInterface public void servico(String json) {
      if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != 0) return;
      if (TurnoService.widgetLigado(MainActivity.this) && !pediuSobrepor && !Settings.canDrawOverlays(MainActivity.this)) {
        pediuSobrepor = true;
        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
      }
      Intent i = new Intent(MainActivity.this, TurnoService.class).putExtra("estado", json);
      if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
    }
    @JavascriptInterface public void pararServico() {
      stopService(new Intent(MainActivity.this, TurnoService.class));
      TurnoService.prefs(MainActivity.this).edit().remove("metros").remove("rapidas").remove("estado").remove("oferta").remove("ofertaKm").apply();
    }
    @JavascriptInterface public boolean widgetAtivo() { return TurnoService.widgetLigado(MainActivity.this) && Settings.canDrawOverlays(MainActivity.this); }
    @JavascriptInterface public void definirWidget(boolean ligado) {
      TurnoService.prefs(MainActivity.this).edit().putBoolean("widget", ligado).putBoolean("mini", false).apply();
      if (ligado && !Settings.canDrawOverlays(MainActivity.this))
        startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
    }
    @JavascriptInterface public double metros() { return TurnoService.tirarMetros(MainActivity.this); }
    @JavascriptInterface public String corridas() { return TurnoService.tirarCorridas(MainActivity.this); }
    @JavascriptInterface public void compartilhar(String png) {
      try {
        ContentValues v = new ContentValues();
        v.put(MediaStore.Images.Media.DISPLAY_NAME, "myearn-" + System.currentTimeMillis() + ".png");
        v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
        if (Build.VERSION.SDK_INT >= 29) v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MyEarn");
        Uri u = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
        try (OutputStream o = getContentResolver().openOutputStream(u)) { o.write(Base64.decode(png, Base64.DEFAULT)); }
        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Compartilhar"));
      } catch (Exception e) {
        runOnUiThread(() -> Toast.makeText(MainActivity.this, "Não foi possível compartilhar", Toast.LENGTH_LONG).show());
      }
    }
  }
}
