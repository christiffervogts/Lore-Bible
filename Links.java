import java.util.*;
import java.util.function.*;
import java.util.regex.*;
import javax.swing.event.HyperlinkEvent;

/** Turns @Name into a clickable link, for any page or idea. */
class Links {
    static Supplier<List<String>> names = List::of;
    static String textColor = "#EAE2D0", linkColor = "#6FC7CE";
    static Consumer<String> jump = n -> { };

    static Consumer<String> townMap = n -> { };
    static Consumer<String> showOnMap = n -> { };

    static boolean matches(javax.swing.JTextField search, String text) {
        return text.toLowerCase().contains(search.getText().trim().toLowerCase());
    }

    static void onType(javax.swing.JTextField field, Runnable action) {
        field.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { action.run(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { action.run(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { action.run(); }
        });
    }

    static void clicked(HyperlinkEvent e) {
        if (e.getEventType() == HyperlinkEvent.EventType.ACTIVATED) jump.accept(e.getDescription());
    }

    private static String html(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    static String page(String raw) {
        String out = html(raw);
        String any = names.get().stream().filter(n -> !n.isEmpty()).sorted((a, b) -> b.length() - a.length())
                .map(n -> Pattern.quote(html(n))).reduce((a, b) -> a + "|" + b).orElse(null);
        if (any != null) {
            out = Pattern.compile("@(" + any + ")(?!\\w)", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                    .matcher(out).replaceAll(m -> Matcher.quoteReplacement(
                            "<a style=\"color:" + linkColor + "\" href=\"" + m.group(1) + "\">" + m.group(1) + "</a>"));
        }
        return "<html><body style=\"color:" + textColor + "\">" + out.replace("\n", "<br>") + "</body></html>";
    }
}
