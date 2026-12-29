import java.awt.BorderLayout;
import java.awt.Color;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.prefs.Preferences;
import javax.swing.*;

public class LoreBible {
    private final Preferences prefs = Preferences.userNodeForPackage(LoreBible.class);
    private final JFrame frame = new JFrame("Lore Bible");
    private final JLabel status = new JLabel(" ");
    private final JButton sync = new JButton("Sync"), save = new JButton("Save"), repo = new JButton("Change repo"),
            newTab = new JButton("New compendium tab");
    private final IdeasPanel ideas = new IdeasPanel(() -> git().dir, false, this::reload);
    private final TimelinePanel timeline = new TimelinePanel(() -> git().dir, this::reload);
    private final MapPanel map = new MapPanel(() -> git().dir, this::reload);
    private final TodoPanel todo = new TodoPanel(() -> git().dir);
    private final JTabbedPane tabs = new JTabbedPane(), entryTabs = new JTabbedPane();
    private final List<CompendiumPanel> compendium = new ArrayList<>();
    private final List<String> entryKinds = new ArrayList<>();
    private boolean busy;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            theme(Preferences.userNodeForPackage(LoreBible.class).getBoolean("dark", true));
            new LoreBible().start();
        });
    }

    private static void theme(boolean dark) {
        String[] keys = {"control", "nimbusLightBackground", "text", "nimbusBase", "nimbusBlueGrey", "info",
                "nimbusSelectionBackground", "nimbusFocus"};
        int[] colors = dark
                ? new int[] {0x262B2F, 0x1C2023, 0xEAE2D0, 0x123C42, 0x454D52, 0x262B2F, 0xB06224, 0xCC8632}
                : new int[] {0xF0E6D0, 0xFFFBF2, 0x30261E, 0x245C62, 0xB09E80, 0xF0E6D0, 0xB06224, 0xCC8632};
        for (int k = 0; k < keys.length; k++) UIManager.put(keys[k], new Color(colors[k]));
        Links.textColor = dark ? "#EAE2D0" : "#30261E";
        Links.linkColor = dark ? "#6FC7CE" : "#1D5F99";
        Color page = new Color(colors[1]);
        javax.swing.Painter<java.awt.Component> fill = (g, c, w, h) -> {
            g.setColor(page);
            g.fillRect(0, 0, w, h);
        };
        try {
            UIManager.setLookAndFeel(new javax.swing.plaf.nimbus.NimbusLookAndFeel());
            UIManager.getLookAndFeelDefaults().put("EditorPane[Enabled].backgroundPainter", fill);
        } catch (UnsupportedLookAndFeelException e) {
            System.err.println("Theme unavailable: " + e.getMessage());
        }
    }

    /** Grays the window and spins while Git is working. Also blocks clicks. */
    private static class Spinner extends JComponent {
        private int angle;
        private final javax.swing.Timer timer = new javax.swing.Timer(30, e -> {
            angle = (angle - 9) % 360;
            repaint();
        });

        Spinner() {
            addMouseListener(new java.awt.event.MouseAdapter() { });
        }

        public void setVisible(boolean on) {
            super.setVisible(on);
            if (timer == null) return;
            if (on) timer.start();
            else timer.stop();
        }

        protected void paintComponent(java.awt.Graphics graphics) {
            java.awt.Graphics2D g = (java.awt.Graphics2D) graphics.create();
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(90, 90, 90, 110));
            g.fillRect(0, 0, getWidth(), getHeight());
            g.setColor(new Color(204, 134, 50));
            g.setStroke(new java.awt.BasicStroke(7, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            g.drawArc(getWidth() / 2 - 30, getHeight() / 2 - 30, 60, 60, angle, 270);
            g.dispose();
        }
    }

    private void start() {
        JToolBar bar = new JToolBar();
        for (JButton b : new JButton[] {sync, save, repo, newTab}) bar.add(b);
        JToggleButton dark = new JToggleButton("Dark mode", prefs.getBoolean("dark", true));
        dark.addActionListener(e -> {
            prefs.putBoolean("dark", dark.isSelected());
            theme(dark.isSelected());
            SwingUtilities.updateComponentTreeUI(frame);
            reload();
        });
        bar.add(dark);
        frame.setGlassPane(new Spinner());
        JTabbedPane ideaTabs = new JTabbedPane();
        ideaTabs.addTab("List", ideas);
        ideaTabs.addTab("Timeline", timeline);
        tabs.addTab("Ideas", ideaTabs);
        tabs.addTab("Compendium", entryTabs);
        tabs.addTab("Map", map);
        tabs.addTab("Todo", todo);
        addEntryTab("All", null);
        addEntryTab("Characters", "Character");
        addEntryTab("Monsters", "Monster");
        addEntryTab("Towns", "Town");
        addEntryTab("Buildings", "Building");

        Links.names = () -> {
            List<String> all = new ArrayList<>(compendium.get(0).names());
            all.addAll(ideas.titles());
            return all;
        };
        Links.jump = name -> {
            if (compendium.get(0).kindOf(name) == null) {
                tabs.setSelectedIndex(0);
                ideaTabs.setSelectedIndex(0);
                ideas.openTitle(name);
            } else {
                tabs.setSelectedIndex(1);
                entryTabs.setSelectedIndex(0);
                compendium.get(0).openName(name);
            }
        };
        Links.showOnMap = name -> {
            tabs.setSelectedComponent(map);
            frame.validate();
            map.locate(name);
        };
        Links.townMap = name -> {
            tabs.setSelectedComponent(map);
            frame.validate();
            map.open(name);
        };

        sync.addActionListener(e -> runGit("Syncing...", git()::pull));
        save.addActionListener(e -> runGit("Saving...", git()::save));
        repo.addActionListener(e -> changeRepo());
        newTab.addActionListener(e -> newTab());

        frame.add(bar, BorderLayout.NORTH);
        frame.add(tabs);
        frame.add(status, BorderLayout.SOUTH);
        java.net.URL icon = LoreBible.class.getResource("/icon.png");
        if (icon != null) frame.setIconImage(new ImageIcon(icon).getImage());
        frame.setSize(1000, 700);
        frame.setLocationRelativeTo(null);
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new java.awt.event.WindowAdapter() {
            public void windowClosing(java.awt.event.WindowEvent e) {
                close();
            }
        });
        frame.setVisible(true);
        Updater.check(frame);

        if (url().isEmpty()) changeRepo();
        else runGit("Syncing...", git()::pull);
    }

    private void addEntryTab(String title, String kind) {
        CompendiumPanel panel = new CompendiumPanel(() -> git().dir, kind, this::reload);
        compendium.add(panel);
        entryKinds.add(title);
        entryTabs.addTab(title, panel);
    }

    private void newTab() {
        if (!new File(git().dir, ".git").exists()) return;
        String name = JOptionPane.showInputDialog(frame, "Name of the new tab:");
        if (name == null || name.isBlank()) return;
        name = name.trim();
        if (CompendiumPanel.kinds().contains(name) || entryKinds.contains(name)) return;
        try {
            File file = new File(git().dir, "compendium/tabs.txt");
            file.getParentFile().mkdirs();
            Files.writeString(file.toPath(), name + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            JOptionPane.showMessageDialog(frame, e.getMessage());
        }
        reload();
    }

    private void reload() {
        ideas.load();
        timeline.load();
        compendium.get(0).load(); // first, so links and tab names are known
        for (String name : CompendiumPanel.customTabs()) {
            if (!entryKinds.contains(name)) addEntryTab(name, name);
        }
        for (CompendiumPanel c : compendium) c.load();
        map.load();
        todo.load();
    }

    private void close() {
        if (busy) return; // let the sync finish first
        try {
            if (!url().isEmpty() && new File(git().dir, ".git").exists() && git().unsaved()) {
                int choice = JOptionPane.showConfirmDialog(frame, "Save to GitHub before closing?", "Unsaved changes",
                        JOptionPane.YES_NO_CANCEL_OPTION);
                if (choice == JOptionPane.CANCEL_OPTION || choice == JOptionPane.CLOSED_OPTION) return;
                if (choice == JOptionPane.YES_OPTION) {
                    GitSync git = git();
                    runGit("Saving...", () -> { // closes only if the save works
                        git.save();
                        System.exit(0);
                        return "";
                    });
                    return;
                }
            }
            System.exit(0);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private String url() {
        return prefs.get("repo", "");
    }

    private GitSync git() {
        return new GitSync(url());
    }

    private void changeRepo() {
        String input = (String) JOptionPane.showInputDialog(frame, "Repo URL (SSH or HTTPS):",
                "Change repo", JOptionPane.PLAIN_MESSAGE, null, null, url());
        if (input == null || input.isBlank()) return;
        prefs.put("repo", input.trim());
        runGit("Syncing...", git()::pull);
    }

    private void runGit(String message, Callable<String> task) {
        if (url().isEmpty()) {
            changeRepo();
            return;
        }
        setBusy(true);
        status.setText(message);
        new SwingWorker<String, Void>() {
            protected String doInBackground() throws Exception {
                return task.call();
            }

            protected void done() {
                setBusy(false);
                reload();
                try {
                    status.setText(get() + "  |  " + git().dir);
                } catch (InterruptedException | ExecutionException e) {
                    status.setText("Sync failed");
                    JOptionPane.showMessageDialog(frame, e.getCause().getMessage(), "Git error",
                            JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

    private void setBusy(boolean value) {
        busy = value;
        frame.getGlassPane().setVisible(value);
        for (JButton b : new JButton[] {sync, save, repo, newTab}) b.setEnabled(!value);
        ideas.setBusy(value);
        timeline.setBusy(value);
        for (CompendiumPanel c : compendium) c.setBusy(value);
        map.setBusy(value);
        todo.setBusy(value);
    }
}
