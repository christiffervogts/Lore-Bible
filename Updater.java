import java.awt.Component;
import java.awt.Desktop;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.swing.*;

/** Tells the user when GitHub has a newer release than this build. */
class Updater {
    private static final String REPO = "christiffervogts/Lore-Bible";

    /** Runs in the background. Stays quiet if offline or if this build has no version.txt. */
    static void check(Component parent) {
        Thread t = new Thread(() -> {
            try (InputStream own = Updater.class.getResourceAsStream("/version.txt")) {
                if (own == null) return;
                String mine = new String(own.readAllBytes(), StandardCharsets.UTF_8).trim();
                HttpURLConnection c = (HttpURLConnection) URI
                        .create("https://api.github.com/repos/" + REPO + "/releases/latest").toURL().openConnection();
                c.setConnectTimeout(5000);
                c.setReadTimeout(5000);
                if (c.getResponseCode() != 200) return;
                String json;
                try (InputStream in = c.getInputStream()) {
                    json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                }
                Matcher tag = Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
                if (tag.find() && newer(tag.group(1), mine)) {
                    String latest = tag.group(1);
                    SwingUtilities.invokeLater(() -> ask(parent, latest));
                }
            } catch (Exception e) {
                System.err.println("Update check failed: " + e.getMessage());
            }
        });
        t.setDaemon(true);
        t.start();
    }

    /** Compares versions such as v1.10 and v1.9 number by number. */
    static boolean newer(String latest, String mine) {
        String[] a = latest.replaceAll("^\\D+", "").split("\\D+"), b = mine.replaceAll("^\\D+", "").split("\\D+");
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            long x = i < a.length && !a[i].isEmpty() ? Long.parseLong(a[i]) : 0;
            long y = i < b.length && !b[i].isEmpty() ? Long.parseLong(b[i]) : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    private static void ask(Component parent, String latest) {
        String[] buttons = {"Download", "Later"};
        if (JOptionPane.showOptionDialog(parent, "Version " + latest + " is available.", "Update available",
                JOptionPane.DEFAULT_OPTION, JOptionPane.INFORMATION_MESSAGE, null, buttons, buttons[0]) != 0) return;
        String page = "https://github.com/" + REPO + "/releases/latest";
        try {
            Desktop.getDesktop().browse(URI.create(page));
        } catch (Exception e) {
            JOptionPane.showInputDialog(parent, "Open this page to download:", page);
        }
    }
}
