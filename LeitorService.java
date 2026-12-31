package br.meuturno;
import android.accessibilityservice.AccessibilityService;
import android.view.accessibility.*;
import java.util.regex.*;

// Lê somente o app Uber Driver e guarda apenas valor e km da oferta
public class LeitorService extends AccessibilityService {
  private static final Pattern VALOR = Pattern.compile("R\\$\\s*(\\d+,\\d{2})");
  private static final Pattern KM = Pattern.compile("(\\d+(?:[.,]\\d+)?)\\s*km\\b");

  @Override public void onAccessibilityEvent(AccessibilityEvent e) {
    for (AccessibilityWindowInfo w : getWindows()) {
      AccessibilityNodeInfo raiz = w.getRoot();
      if (raiz == null || !"com.ubercab.driver".contentEquals(String.valueOf(raiz.getPackageName()))) continue;
      StringBuilder t = new StringBuilder();
      juntar(raiz, t, 0);
      Matcher v = VALOR.matcher(t), k = KM.matcher(t);
      float km = 0; int trechos = 0;
      while (k.find()) { km += Float.parseFloat(k.group(1).replace(',', '.')); trechos++; }
      // oferta tem valor, tempo em minutos e dois trechos: até o passageiro e a viagem
      if (trechos == 2 && km > 0 && t.indexOf("min") >= 0 && v.find())
        TurnoService.prefs(this).edit().putFloat("oferta", Float.parseFloat(v.group(1).replace(',', '.'))).putFloat("ofertaKm", km).apply();
    }
  }
  private void juntar(AccessibilityNodeInfo n, StringBuilder t, int nivel) {
    if (n == null || nivel > 40) return;
    if (n.getText() != null) t.append(n.getText()).append('\n');
    else if (n.getContentDescription() != null) t.append(n.getContentDescription()).append('\n');
    for (int i = 0; i < n.getChildCount(); i++) juntar(n.getChild(i), t, nivel + 1);
  }
  @Override public void onInterrupt() { }
}
