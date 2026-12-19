package space.drexclient.launcher.ui;

import android.graphics.Color;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;

import java.util.Locale;

import org.json.JSONArray;
import org.json.JSONObject;

public final class ServerMotd {
    private static final String[] NAMES = {"black", "dark_blue", "dark_green", "dark_aqua", "dark_red",
            "dark_purple", "gold", "gray", "dark_gray", "blue", "green", "aqua", "red",
            "light_purple", "yellow", "white"};
    private static final int[] COLORS = {0xff93939b, 0xff778aff, 0xff36ae52, 0xff22c6cc, 0xffff5263,
            0xffd878ea, 0xffffaa00, 0xffaaaaaa, 0xff888888, 0xff7777ff, 0xff55ff55, 0xff55ffff,
            0xffff5555, 0xffff55ff, 0xffffff55, 0xffffffff};
    private static final int LIMIT = 512;

    private ServerMotd() {}

    public static CharSequence format(Object description) {
        SpannableStringBuilder text = new SpannableStringBuilder();
        append(text, description, Vault.MUTED, 0);
        return text;
    }

    private static void append(SpannableStringBuilder out, Object node, int inherited, int depth) {
        if (depth > 16 || out.length() >= LIMIT) return;
        if (node instanceof JSONArray) {
            JSONArray items = (JSONArray) node;
            for (int i = 0; i < Math.min(items.length(), 64); i++) append(out, items.opt(i), inherited, depth + 1);
        } else if (node instanceof JSONObject) {
            JSONObject component = (JSONObject) node;
            int color = namedColor(component.optString("color"), inherited);
            String label = component.optString("text", component.optString("fallback", component.optString("translate")));
            legacy(out, label, color);
            append(out, component.opt("with"), color, depth + 1);
            append(out, component.opt("extra"), color, depth + 1);
        } else if (node instanceof String) {
            legacy(out, (String) node, inherited);
        }
    }

    private static int namedColor(String name, int fallback) {
        if (name.matches("#[a-fA-F0-9]{6}")) return Color.parseColor(name);
        for (int i = 0; i < NAMES.length; i++) if (name.equals(NAMES[i])) return COLORS[i];
        return fallback;
    }

    private static void legacy(SpannableStringBuilder out, String raw, int base) {
        int start = out.length();
        int color = base;
        for (int i = 0; i < raw.length() && i < LIMIT * 4 && out.length() < LIMIT; i++) {
            char ch = raw.charAt(i);
            if (ch == '§' && i + 1 < raw.length()) {
                char code = Character.toLowerCase(raw.charAt(++i));
                int next = "0123456789abcdef".indexOf(code);
                if (next >= 0 || code == 'r') {
                    span(out, start, color);
                    start = out.length();
                    color = next >= 0 ? COLORS[next] : base;
                } else if (code == 'x' && i + 12 < raw.length()) {
                    String hex = raw.substring(i + 1, i + 13).replace("§", "");
                    if (hex.toLowerCase(Locale.ROOT).matches("[0-9a-f]{6}")) {
                        span(out, start, color);
                        start = out.length();
                        color = Color.parseColor("#" + hex);
                        i += 12;
                    }
                }
            } else if (ch == '\n' || !Character.isISOControl(ch)) {
                out.append(ch);
            }
        }
        span(out, start, color);
    }

    private static void span(SpannableStringBuilder text, int start, int color) {
        if (start < text.length()) text.setSpan(new ForegroundColorSpan(color), start,
                text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
}
