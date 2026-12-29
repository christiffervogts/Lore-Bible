import java.awt.*;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.List;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.event.HyperlinkEvent;
import javax.swing.table.DefaultTableModel;

/** Characters and monsters. One file per entry in compendium/, pictures in compendium/images/. */
public class CompendiumPanel extends JPanel {
    private final Supplier<File> repoDir;
    private final String kind; // null shows both
    private final Runnable onChange;
    private final List<Properties> entries = new ArrayList<>();
    private final JPanel body = new JPanel(new BorderLayout());
    private final JButton edit = new JButton("Edit"), add = new JButton("+");
    private final Page page = new Page();
    private String current; // id of the open entry

    CompendiumPanel(Supplier<File> repoDir, String kind, Runnable onChange) {
        super(new BorderLayout());
        this.repoDir = repoDir;
        this.kind = kind;
        this.onChange = onChange;
        JPanel middle = new JPanel();
        middle.add(button("View all", this::viewAll));
        middle.add(button("View multiple", this::viewMultiple));
        middle.add(edit);
        middle.add(add);
        middle.add(button("Delete", () -> {
            Properties p = find(current);
            if (p != null) delete(p.getProperty("name"));
        }));
        JPanel top = new JPanel(new BorderLayout());
        top.add(button("<", () -> flip(-1)), BorderLayout.WEST);
        top.add(middle);
        top.add(button(">", () -> flip(1)), BorderLayout.EAST);
        add(top, BorderLayout.NORTH);
        add(body);
        edit.addActionListener(e -> { if (find(current) != null) openForm(find(current)); });
        add.addActionListener(e -> openForm(null));
    }

    private static JButton button(String text, Runnable action) {
        JButton b = new JButton(text);
        b.addActionListener(e -> action.run());
        return b;
    }

    void setBusy(boolean busy) {
        edit.setEnabled(!busy);
        add.setEnabled(!busy);
    }

    private File folder() {
        return new File(repoDir.get(), "compendium");
    }

    void load() {
        root = repoDir.get();
        entries.clear();
        File[] files = folder().listFiles((d, n) -> n.endsWith(".properties"));
        if (files != null) {
            for (File f : files) {
                try (Reader in = Files.newBufferedReader(f.toPath())) {
                    Properties p = new Properties();
                    p.load(in);
                    p.setProperty("id", f.getName().replace(".properties", ""));
                    entries.add(p);
                } catch (IOException e) {
                    JOptionPane.showMessageDialog(this, e.getMessage());
                }
            }
        }
        entries.sort(Comparator.comparing(p -> p.getProperty("name", ""), String.CASE_INSENSITIVE_ORDER));
        if (find(current) == null) current = listed().isEmpty() ? null : listed().get(0).getProperty("id");
        open(current);
    }

    List<String> names() {
        return entries.stream().map(p -> p.getProperty("name")).toList();
    }

    String kindOf(String name) {
        return entries.stream().filter(p -> p.getProperty("name").equalsIgnoreCase(name))
                .map(p -> p.getProperty("kind")).findFirst().orElse(null);
    }

    static File root; // the repo folder, set on every load

    static List<String> kinds() {
        List<String> all = new ArrayList<>(List.of("Character", "Monster", "Town", "Building", "Place"));
        all.addAll(customTabs());
        return all;
    }

    static List<String> customTabs() {
        try {
            return root == null ? List.of() : Files.readAllLines(new File(root, "compendium/tabs.txt").toPath());
        } catch (IOException e) {
            return List.of();
        }
    }

    /** The chosen map color, or null if none was picked. */
    Color colorOf(String name) {
        return entries.stream().filter(p -> p.getProperty("name").equalsIgnoreCase(name))
                .map(p -> Integer.parseInt(p.getProperty("color", "0"))).filter(c -> c != 0)
                .map(Color::new).findFirst().orElse(null);
    }

    void setColor(String name, Color color) throws IOException {
        for (Properties p : entries) {
            if (!p.getProperty("name").equalsIgnoreCase(name)) continue;
            Properties out = (Properties) p.clone();
            String id = (String) out.remove("id");
            out.setProperty("color", String.valueOf(Math.max(1, color.getRGB() & 0xFFFFFF)));
            try (Writer w = Files.newBufferedWriter(new File(folder(), id + ".properties").toPath())) {
                out.store(w, null);
            }
        }
    }

    /** Removes the page and anything with its name on the map. */
    void delete(String name) {
        if (JOptionPane.showConfirmDialog(this, "Delete " + name + " from the compendium and map?", "Delete",
                JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        try {
            for (Properties p : entries) {
                if (p.getProperty("name").equalsIgnoreCase(name)) {
                    Files.deleteIfExists(new File(folder(), p.getProperty("id") + ".properties").toPath());
                }
            }
            List<File> maps = new ArrayList<>(List.of(new File(repoDir.get(), "map.tsv")));
            File[] towns = new File(repoDir.get(), "townmaps").listFiles();
            if (towns != null) for (File t : towns) maps.add(new File(t, "map.tsv"));
            for (File map : maps) {
                if (!map.exists()) continue;
                Files.write(map.toPath(), Files.readAllLines(map.toPath()).stream().filter(l -> {
                    String[] f = l.split("\t");
                    return f.length < 2 || !f[1].equalsIgnoreCase(name);
                }).toList());
            }
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, e.getMessage());
        }
        onChange.run();
    }

    void openName(String name) {
        entries.stream().filter(p -> p.getProperty("name").equalsIgnoreCase(name)).findFirst()
                .ifPresent(p -> open(p.getProperty("id")));
    }

    /** Makes a blank page for a new map item. */
    void create(String name, String type, String stats) throws IOException {
        if (kindOf(name) != null) return;
        Properties p = new Properties();
        p.setProperty("name", name);
        p.setProperty("kind", type);
        p.setProperty("stats", stats);
        Files.createDirectories(folder().toPath());
        try (Writer w = Files.newBufferedWriter(new File(folder(), UUID.randomUUID() + ".properties").toPath())) {
            p.store(w, null);
        }
    }

    private List<Properties> listed() {
        return entries.stream().filter(p -> kind == null ? !"Place".equals(p.getProperty("kind"))
                : kind.equals(p.getProperty("kind"))).toList();
    }

    private Properties find(String id) {
        return entries.stream().filter(p -> p.getProperty("id").equals(id)).findFirst().orElse(null);
    }

    private void setBody(Component c) {
        body.removeAll();
        body.add(c);
        body.revalidate();
        body.repaint();
    }

    private void open(String id) {
        current = id;
        page.show(find(id));
        setBody(page);
    }

    private void flip(int step) {
        List<Properties> list = listed();
        if (list.isEmpty()) return;
        int i = list.indexOf(find(current));
        open(list.get(i < 0 ? 0 : Math.floorMod(i + step, list.size())).getProperty("id"));
    }

    private void viewAll() {
        DefaultListModel<Properties> model = new DefaultListModel<>();
        JTextField search = new JTextField();
        search.setBorder(BorderFactory.createTitledBorder("Search"));
        Runnable fill = () -> {
            model.clear();
            listed().stream().filter(p -> Links.matches(search, p.getProperty("name") + " " + p.getProperty("text", "")
                    + " " + p.getProperty("stats", ""))).forEach(model::addElement);
        };
        fill.run();
        Links.onType(search, fill);
        Map<Properties, Icon> icons = new HashMap<>();
        JList<Properties> list = new JList<>(model);
        list.setFixedCellHeight(64);
        list.setCellRenderer(new DefaultListCellRenderer() {
            public Component getListCellRendererComponent(JList<?> l, Object value, int i, boolean sel, boolean focus) {
                super.getListCellRendererComponent(l, value, i, sel, focus);
                Properties p = (Properties) value;
                String info = (p.getProperty("stats", "") + p.getProperty("text", "")).replace('\n', ' ')
                        .replace("<", "&lt;");
                setText("<html><b>" + p.getProperty("name") + "</b><br>" + info.substring(0, Math.min(160, info.length())));
                setIcon(icons.computeIfAbsent(p, CompendiumPanel.this::thumbnail));
                return this;
            }
        });
        list.addListSelectionListener(e -> {
            Properties p = list.getSelectedValue();
            if (!e.getValueIsAdjusting() && p != null) open(p.getProperty("id"));
        });
        JPanel all = new JPanel(new BorderLayout());
        all.add(search, BorderLayout.NORTH);
        all.add(new JScrollPane(list));
        setBody(all);
    }

    private Icon thumbnail(Properties p) {
        var blank = new java.awt.image.BufferedImage(56, 56, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        String first = p.getProperty("images", "").lines().findFirst().orElse(null);
        try {
            var img = first == null ? null : ImageIO.read(new File(folder(), "images/" + first));
            if (img != null) blank.createGraphics().drawImage(img, 0, 0, 56, 56, null);
        } catch (IOException ignored) { }
        return new ImageIcon(blank);
    }

    private void viewMultiple() {
        JPanel both = new JPanel(new GridLayout(1, 2, 8, 0));
        for (int side = 0; side < 2; side++) {
            Page p = new Page();
            JTextField name = new JTextField();
            name.setBorder(BorderFactory.createTitledBorder("Type a name and press Enter"));
            name.addActionListener(e -> {
                String typed = name.getText().trim().toLowerCase();
                // An exact match wins, otherwise the first name that starts with what was typed.
                listed().stream().filter(x -> x.getProperty("name").toLowerCase().startsWith(typed))
                        .min(Comparator.comparingInt(x -> x.getProperty("name").length()))
                        .ifPresent(p::show);
            });
            JPanel pane = new JPanel(new BorderLayout());
            pane.add(name, BorderLayout.NORTH);
            pane.add(p);
            both.add(pane);
        }
        setBody(both);
    }

    /** One entry's page: stats table, picture, then text with clickable @links. */
    private class Page extends JPanel {
        private final JLabel title = new JLabel(), picture = new JLabel("", SwingConstants.CENTER);
        private final DefaultTableModel stats = new DefaultTableModel(0, 2);
        private final StarPlot star = new StarPlot();
        private final JSplitPane split;
        private final JEditorPane text = new JEditorPane("text/html", "");
        private List<String> images = List.of();
        private int image;
        private String name = "";
        private final JButton onMap = button("View on map", () -> Links.showOnMap.accept(name));
        private final JButton townMap = button("View town map", () -> Links.townMap.accept(name));

        Page() {
            super(new BorderLayout());
            title.setFont(new Font(Font.SERIF, Font.BOLD, 26));
            title.setForeground(new Color(70, 160, 165));
            JTable table = new JTable(stats);
            table.setDefaultEditor(Object.class, null);
            table.setTableHeader(null);
            table.setRowHeight(24);
            table.setDefaultRenderer(Object.class, new javax.swing.table.DefaultTableCellRenderer() {
                protected void setValue(Object v) {
                    setText(Links.page(Objects.toString(v, "")));
                }
            });
            table.addMouseListener(new java.awt.event.MouseAdapter() {
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    int r = table.rowAtPoint(e.getPoint()), c = table.columnAtPoint(e.getPoint());
                    if (r < 0 || c < 0) return;
                    String cell = Objects.toString(table.getValueAt(r, c), "").toLowerCase();
                    Links.names.get().stream().filter(n -> cell.contains("@" + n.toLowerCase()))
                            .max(Comparator.comparingInt(String::length)).ifPresent(Links.jump);
                }
            });
            JPanel pictures = new JPanel(new BorderLayout());
            picture.setPreferredSize(new Dimension(90, 90));
            pictures.add(picture);
            pictures.add(button("<", () -> turn(-1)), BorderLayout.WEST);
            pictures.add(button(">", () -> turn(1)), BorderLayout.EAST);
            picture.addMouseListener(new java.awt.event.MouseAdapter() {
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    enlarge();
                }
            });
            JPanel upper = new JPanel(new BorderLayout());
            JPanel heading = new JPanel(new BorderLayout());
            heading.add(title);
            JPanel mapButtons = new JPanel();
            mapButtons.add(onMap);
            mapButtons.add(townMap);
            heading.add(mapButtons, BorderLayout.EAST);
            upper.add(heading, BorderLayout.NORTH);
            JScrollPane scroll = new JScrollPane(table);
            scroll.setPreferredSize(new Dimension(300, 90));
            upper.add(scroll);
            upper.add(star, BorderLayout.EAST);
            upper.add(pictures, BorderLayout.WEST);
            text.setEditable(false);
            text.addHyperlinkListener(e -> {
                if (e.getEventType() != HyperlinkEvent.EventType.ACTIVATED) return;
                Properties target = entries.stream()
                        .filter(x -> x.getProperty("name").equalsIgnoreCase(e.getDescription())).findFirst().orElse(null);
                if (this != page && target != null) show(target); // view multiple stays in its pane
                else Links.clicked(e);
            });
            split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, upper, new JScrollPane(text));
            split.setDividerLocation(140);
            split.setOneTouchExpandable(true); // arrows on the divider hide the top strip
            add(split);
        }

        void show(Properties p) {
            stats.setRowCount(0);
            name = p == null ? "" : p.getProperty("name");
            onMap.setVisible(p != null && List.of("Town", "Building", "Place").contains(p.getProperty("kind")));
            townMap.setVisible(p != null && "Town".equals(p.getProperty("kind")));
            title.setText(p == null ? "Nothing here yet, press +" : p.getProperty("name"));
            images = p == null ? List.of() : p.getProperty("images", "").lines().toList();
            image = 0;
            turn(0);
            if (p != null) {
                p.getProperty("stats", "").lines().filter(l -> !l.isBlank()).forEach(l -> {
                    String[] f = l.split(":", 2);
                    stats.addRow(new Object[] {f[0].trim(), f.length > 1 ? f[1].trim() : ""});
                });
            }
            List<String> starred = p == null ? List.of() : p.getProperty("star", "").lines().toList();
            List<String[]> chosen = new ArrayList<>();
            for (int r = 0; r < stats.getRowCount(); r++) {
                String k = (String) stats.getValueAt(r, 0);
                if (starred.contains(k)) chosen.add(new String[] {k, (String) stats.getValueAt(r, 1)});
            }
            star.show(chosen);
            split.setDividerLocation(star.isVisible() ? 240 : 140);
            text.setText(p == null ? "" : Links.page(p.getProperty("text", "")));
            text.setCaretPosition(0);
        }

        /** Shows the current picture at full size. */
        private void enlarge() {
            if (images.isEmpty()) return;
            try {
                var img = ImageIO.read(new File(folder(), "images/" + images.get(image)));
                if (img == null) return;
                Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
                double s = Math.min(1, Math.min(0.8 * screen.width / img.getWidth(),
                        0.8 * screen.height / img.getHeight()));
                JOptionPane.showMessageDialog(this, new ImageIcon(img.getScaledInstance(
                        (int) (img.getWidth() * s), (int) (img.getHeight() * s), Image.SCALE_SMOOTH)),
                        name, JOptionPane.PLAIN_MESSAGE);
            } catch (IOException e) {
                JOptionPane.showMessageDialog(this, e.getMessage());
            }
        }

        private void turn(int step) {
            picture.setIcon(null);
            picture.setText("No picture");
            if (images.isEmpty()) return;
            image = Math.floorMod(image + step, images.size());
            try {
                var img = ImageIO.read(new File(folder(), "images/" + images.get(image)));
                if (img == null) return;
                double s = 90.0 / Math.max(img.getWidth(), img.getHeight());
                picture.setIcon(new ImageIcon(img.getScaledInstance(Math.max(1, (int) (img.getWidth() * s)),
                        Math.max(1, (int) (img.getHeight() * s)), Image.SCALE_SMOOTH)));
                picture.setText("");
            } catch (IOException e) {
                picture.setText("Missing picture");
            }
        }
    }

    private void openForm(Properties old) {
        if (!new File(repoDir.get(), ".git").exists()) {
            JOptionPane.showMessageDialog(this, "Sync with a repo first.");
            return;
        }
        Properties p = old == null ? new Properties() : old;
        JTextField name = new JTextField(p.getProperty("name", ""), 30);
        JComboBox<String> type = new JComboBox<>(kinds().toArray(String[]::new));
        type.setSelectedItem(p.getProperty("kind", kind == null ? "Character" : kind));
        DefaultTableModel rows = new DefaultTableModel(new Object[] {"Stat", "Value", "Star plot"}, 0) {
            public Class<?> getColumnClass(int c) {
                return c == 2 ? Boolean.class : String.class;
            }
        };
        List<String> starred = p.getProperty("star", "").lines().toList();
        p.getProperty("stats", "").lines().forEach(l -> {
            String[] f = l.split(": ?", 2);
            rows.addRow(new Object[] {f[0], f.length > 1 ? f[1] : "", starred.contains(f[0].trim())});
        });
        rows.addRow(new Object[] {"", "", false});
        JTable stats = new JTable(rows);
        stats.getColumnModel().getColumn(2).setMaxWidth(80);
        stats.putClientProperty("terminateEditOnFocusLost", true);
        JScrollPane statScroll = new JScrollPane(stats);
        statScroll.setPreferredSize(new Dimension(400, 130));
        Color[] color = {new Color(Integer.parseInt(p.getProperty("color", "0")))};
        JButton pick = new JButton("Map color (towns)");
        pick.setForeground(color[0]);
        pick.addActionListener(e -> {
            Color chosen = JColorChooser.showDialog(this, "Town color", color[0]);
            if (chosen != null) pick.setForeground(color[0] = chosen);
        });
        JTextArea text = new JTextArea(p.getProperty("text", ""), 8, 40);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        DefaultListModel<String> images = new DefaultListModel<>();
        p.getProperty("images", "").lines().forEach(images::addElement);
        JList<String> imageList = new JList<>(images);
        List<File> picked = new ArrayList<>();
        JPanel buttons = new JPanel();
        buttons.add(button("Add pictures", () -> {
            JFileChooser chooser = new JFileChooser();
            chooser.setMultiSelectionEnabled(true);
            chooser.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter(
                    "Pictures", "png", "jpg", "jpeg", "gif"));
            if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
            for (File f : chooser.getSelectedFiles()) {
                String stored = UUID.randomUUID() + "-" + f.getName();
                picked.add(f);
                images.addElement(stored);
            }
        }));
        buttons.add(button("Remove selected", () -> imageList.getSelectedValuesList().forEach(images::removeElement)));

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        for (JComponent c : new JComponent[] {new JLabel("Name"), name, type, pick,
                new JLabel("Stats (tick 3 or more numbers, like 7 or 7/10, for a star plot)"), statScroll,
                button("Add row", () -> rows.addRow(new Object[] {"", "", false})),
                new JLabel("About (use @Name to link)"), new JScrollPane(text),
                new JLabel("Pictures"), new JScrollPane(imageList), buttons}) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            form.add(c);
        }
        while (true) {
            if (JOptionPane.showConfirmDialog(this, form, old == null ? "New entry" : "Edit entry",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
            String n = name.getText().trim();
            boolean taken = entries.stream().anyMatch(x -> x != old && x.getProperty("name").equalsIgnoreCase(n));
            if (!n.isEmpty() && !taken) break;
            JOptionPane.showMessageDialog(this, "Enter a name that isn't already used.");
        }

        String id = old == null ? UUID.randomUUID().toString() : old.getProperty("id");
        Properties out = new Properties();
        out.setProperty("name", name.getText().trim());
        out.setProperty("kind", (String) type.getSelectedItem());
        if (stats.isEditing()) stats.getCellEditor().stopCellEditing();
        StringBuilder lines = new StringBuilder(), stars = new StringBuilder();
        for (int r = 0; r < rows.getRowCount(); r++) {
            String k = Objects.toString(rows.getValueAt(r, 0), "").trim();
            String v = Objects.toString(rows.getValueAt(r, 1), "").trim();
            if (!(k + v).isEmpty()) lines.append(k).append(": ").append(v).append('\n');
            if (Boolean.TRUE.equals(rows.getValueAt(r, 2))) stars.append(k).append('\n');
        }
        out.setProperty("stats", lines.toString());
        out.setProperty("star", stars.toString());
        out.setProperty("text", text.getText());
        out.setProperty("color", String.valueOf(color[0].getRGB() & 0xFFFFFF));
        out.setProperty("images", String.join("\n", Collections.list(images.elements())));
        try {
            File pics = new File(folder(), "images");
            Files.createDirectories(pics.toPath());
            for (File f : picked) { // copy only the pictures that are still listed
                Collections.list(images.elements()).stream()
                        .filter(s -> s.length() > 37 && s.substring(37).equals(f.getName())
                                && !new File(pics, s).exists())
                        .findFirst().ifPresent(s -> copy(f, new File(pics, s)));
            }
            try (Writer w = Files.newBufferedWriter(new File(folder(), id + ".properties").toPath())) {
                out.store(w, null);
            }
            current = id;
        } catch (IOException | UncheckedIOException e) {
            JOptionPane.showMessageDialog(this, "Could not save: " + e.getMessage());
        }
        onChange.run();
    }

    private static void copy(File from, File to) {
        try {
            Files.copy(from.toPath(), to.toPath());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
