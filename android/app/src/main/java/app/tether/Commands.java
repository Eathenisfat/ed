package app.tether;

import java.util.Locale;

/** Builds the small JSON messages the relay expects. */
final class Commands {
    static final int MAX_TEXT = 500;

    private Commands() {}

    static String click(float x, float y, boolean right) {
        return String.format(Locale.US, "{\"type\":\"click\",\"x\":%.4f,\"y\":%.4f,\"button\":\"%s\"}",
                clamp(x), clamp(y), right ? "right" : "left");
    }

    static String scroll(int notches) {
        return "{\"type\":\"scroll\",\"notches\":" + notches + "}";
    }

    static String key(String name) {
        return "{\"type\":\"key\",\"key\":" + quote(name) + "}";
    }

    static String text(String text) {
        return "{\"type\":\"text\",\"text\":" + quote(text) + "}";
    }

    static String quote(String s) {
        StringBuilder out = new StringBuilder(s.length() + 2);
        out.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 0x20) out.append(String.format(Locale.US, "\\u%04x", (int) c));
                    else out.append(c);
            }
        }
        out.append('"');
        return out.toString();
    }

    private static float clamp(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
