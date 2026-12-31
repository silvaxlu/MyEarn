package br.meuturno;
import android.app.*;
import android.content.*;
import android.graphics.*;
import android.location.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.Locale;

public class TurnoService extends Service implements LocationListener {
  private final Handler relogio = new Handler(Looper.getMainLooper());
  private WindowManager wm;
  private LinearLayout barra, caixa;
  private TextView texto, oferta;
  private View olho;
  private Location ultima;
  private JSONObject estado = new JSONObject();

  static SharedPreferences prefs(Context c) { return c.getSharedPreferences("servico", MODE_PRIVATE); }
  static synchronized double tirarMetros(Context c) {
    float m = prefs(c).getFloat("metros", 0); prefs(c).edit().remove("metros").apply(); return m;
  }
  static synchronized String tirarCorridas(Context c) {
    String r = prefs(c).getString("rapidas", "[]"); prefs(c).edit().remove("rapidas").apply(); return r;
  }
  static synchronized void somarCorrida(Context c, double v) {
    try { prefs(c).edit().putString("rapidas", new JSONArray(prefs(c).getString("rapidas", "[]")).put(v).toString()).apply(); }
    catch (JSONException e) { throw new RuntimeException(e); }
  }
  static synchronized void somarMetros(Context c, float m) { prefs(c).edit().putFloat("metros", prefs(c).getFloat("metros", 0) + m).apply(); }

  @Override public IBinder onBind(Intent i) { return null; }

  @Override public void onCreate() {
    super.onCreate();
    if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager.class)
        .createNotificationChannel(new NotificationChannel("turno", "Turno", NotificationManager.IMPORTANCE_LOW));
    Notification.Builder n = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "turno") : new Notification.Builder(this);
    startForeground(1, n.setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentTitle("Turno em andamento")
        .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE)).build());
    try { getSystemService(LocationManager.class).requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000, 5, this); }
    catch (SecurityException e) { stopSelf(); }
    wm = getSystemService(WindowManager.class);
    relogio.post(new Runnable() { public void run() { mostrar(); relogio.postDelayed(this, 1000); } });
  }

  @Override public int onStartCommand(Intent i, int f, int id) {
    String s = i != null ? i.getStringExtra("estado") : null;
    if (s != null) prefs(this).edit().putString("estado", s).apply();
    try { estado = new JSONObject(prefs(this).getString("estado", "{}")); } catch (JSONException e) { }
    return START_STICKY;
  }

  @Override public void onLocationChanged(Location l) {
    if (l.getAccuracy() > 30 || estado.optBoolean("pausado") || estado.optBoolean("simulando")) { ultima = null; return; }
    if (ultima != null) {
      float d = l.distanceTo(ultima), seg = (l.getElapsedRealtimeNanos() - ultima.getElapsedRealtimeNanos()) / 1e9f;
      if (d < 8) return;
      if (seg > 0 && d / seg < 60) somarMetros(this, d);
    }
    ultima = l;
  }
  @Override public void onProviderEnabled(String p) { }
  @Override public void onProviderDisabled(String p) { }
  @Override public void onStatusChanged(String p, int s, Bundle b) { }

  private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
  private WindowManager.LayoutParams janela(boolean foco) {
    return new WindowManager.LayoutParams(-2, -2,
        Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
        foco ? 0 : WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
  }
  private android.graphics.drawable.GradientDrawable fundo(int cor) {
    android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
    d.setColor(cor); d.setCornerRadius(dp(30));
    return d;
  }
  private TextView rotulo(String t) {
    TextView v = new TextView(this);
    v.setText(t); v.setTextColor(Color.WHITE); v.setTextSize(15); v.setPadding(dp(10), dp(10), dp(10), dp(10));
    return v;
  }

  private void mostrar() {
    if (!Settings.canDrawOverlays(this) || MainActivity.visivel) { fechar(); return; }
    if (barra == null) criar();
    double pend = 0;
    try { JSONArray a = new JSONArray(prefs(this).getString("rapidas", "[]")); for (int i = 0; i < a.length(); i++) pend += a.getDouble(i); }
    catch (JSONException e) { }
    double custo = (estado.optDouble("metros", 0) + prefs(this).getFloat("metros", 0)) / 1000 * estado.optDouble("porKm", 0) + estado.optDouble("fixo", 0);
    boolean oculto = prefs(this).getBoolean("oculto", false);
    Locale br = new Locale("pt", "BR");
    texto.setText("Ganhos  " + (oculto ? "R$ •••" : String.format(br, "R$ %.2f", estado.optDouble("ganhos", 0) + pend))
        + "\nCustos  " + String.format(br, "R$ %.2f", custo));
    olho.invalidate();
    float v = prefs(this).getFloat("oferta", 0), k = prefs(this).getFloat("ofertaKm", 0);
    oferta.setVisibility(v > 0 ? View.VISIBLE : View.GONE);
    if (v > 0) oferta.setText(String.format(br, "R$ %.2f/km ✓", v / k));
  }

  private void criar() {
    barra = new LinearLayout(this);
    barra.setOrientation(LinearLayout.VERTICAL);
    LinearLayout linha = new LinearLayout(this);
    linha.setGravity(Gravity.CENTER_VERTICAL); linha.setBackground(fundo(0xF20A3D29)); linha.setPadding(dp(8), dp(4), dp(4), dp(4));
    final WindowManager.LayoutParams lp = janela(false);
    lp.gravity = Gravity.TOP | Gravity.START; lp.y = dp(80);
    texto = rotulo("");
    texto.setOnTouchListener(new View.OnTouchListener() {
      float x, y; int ox, oy;
      public boolean onTouch(View v, MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_DOWN) { x = e.getRawX(); y = e.getRawY(); ox = lp.x; oy = lp.y; }
        else if (e.getAction() == MotionEvent.ACTION_MOVE) { lp.x = ox + (int) (e.getRawX() - x); lp.y = oy + (int) (e.getRawY() - y); wm.updateViewLayout(barra, lp); }
        return true;
      }
    });
    olho = new View(this) {
      final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
      @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        p.setColor(Color.WHITE); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(dp(2));
        c.drawOval(w * .15f, h * .3f, w * .85f, h * .7f, p);
        c.drawCircle(w / 2, h / 2, h * .09f, p);
        if (prefs(TurnoService.this).getBoolean("oculto", false)) c.drawLine(w * .2f, h * .8f, w * .8f, h * .2f, p);
      }
    };
    olho.setContentDescription("Mostrar ou ocultar ganhos");
    olho.setOnClickListener(v -> { prefs(this).edit().putBoolean("oculto", !prefs(this).getBoolean("oculto", false)).apply(); mostrar(); });
    TextView mais = rotulo("+");
    mais.setTextSize(24); mais.setTextColor(0xFF0A3D29); mais.setGravity(Gravity.CENTER); mais.setPadding(0, 0, 0, 0); mais.setBackground(fundo(0xFF3DDC84));
    texto.setTextSize(14);
    mais.setOnClickListener(v -> pedirValor());
    oferta = rotulo("");
    oferta.setTextColor(0xFF0A3D29); oferta.setBackground(fundo(0xFF3DDC84));
    oferta.setOnClickListener(o -> {
      float v = prefs(this).getFloat("oferta", 0);
      if (v > 0) { somarCorrida(this, v); prefs(this).edit().remove("oferta").apply(); Toast.makeText(this, "Corrida adicionada", Toast.LENGTH_SHORT).show(); mostrar(); }
    });
    LinearLayout.LayoutParams lo = new LinearLayout.LayoutParams(-2, -2); lo.bottomMargin = dp(6);
    barra.addView(oferta, lo); linha.addView(texto); linha.addView(olho, dp(44), dp(44)); linha.addView(mais, dp(44), dp(44)); barra.addView(linha, -2, -2);
    wm.addView(barra, lp);
  }

  private void pedirValor() {
    if (caixa != null) return;
    caixa = new LinearLayout(this);
    caixa.setBackground(fundo(0xFF0A3D29)); caixa.setPadding(dp(8), dp(4), dp(8), dp(4));
    EditText valor = new EditText(this);
    valor.setHint("Valor da corrida"); valor.setTextColor(Color.WHITE); valor.setHintTextColor(Color.LTGRAY);
    valor.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
    TextView ok = rotulo("OK"), x = rotulo("✕");
    ok.setOnClickListener(v -> {
      try {
        double n = Double.parseDouble(valor.getText().toString().replace(',', '.'));
        if (n > 0) { somarCorrida(this, n); fecharCaixa(); mostrar(); }
      } catch (NumberFormatException e) { valor.setError("Digite o valor"); }
    });
    x.setOnClickListener(v -> fecharCaixa());
    caixa.addView(valor, dp(180), -2); caixa.addView(ok); caixa.addView(x);
    wm.addView(caixa, janela(true));
    valor.requestFocus();
  }
  private void fecharCaixa() { if (caixa != null) { wm.removeView(caixa); caixa = null; } }
  private void fechar() { fecharCaixa(); if (barra != null) { wm.removeView(barra); barra = null; } }

  @Override public void onDestroy() {
    relogio.removeCallbacksAndMessages(null);
    getSystemService(LocationManager.class).removeUpdates(this);
    fechar();
    super.onDestroy();
  }
}
