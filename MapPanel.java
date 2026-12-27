import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import java.util.function.Supplier;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Wrapping map. Points are fractions of the picture. Political areas have type "Area:layer". */
public class MapPanel extends JPanel {
    record Item(String type, String name, List<Point2D.Double> points) { }

    private final Supplier<File> repoDir;
    private final Runnable onChange;
    private final CompendiumPanel pages; // never shown, only handles pages
    private final List<Item> items = new ArrayList<>();
    private final List<Point2D.Double> track = new ArrayList<>(); // line or area being drawn
    private static final String[] BUILDINGS = {"Bank", "Hotel", "Town Hall", "Shop", "Tavern", "House", "Temple",
            "Blacksmith", "Market", "School", "Library", "Hospital", "Guard Post"};
    private String town; // null shows the world map
    private final JButton back = new JButton("Back to world map");
    private final JLabel heading = new JLabel();
    private final JToggleButton edit = new JToggleButton("Edit");
    private final JComboBox<String> tool = new JComboBox<>(
            new String[] {"Town", "Port", "Railroad", "Station", "Area", "Color", "Remove"});
    private final JComboBox<String> show = new JComboBox<>(new String[] {"All", "Town", "Building", "Road", "Railroad", "Station", "Port"});
    private final JComboBox<String> layer = new JComboBox<>();
    private final JButton picture = new JButton("Set map picture");
    private final JPanel canvas = new JPanel(new BorderLayout()) {
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            draw((Graphics2D) g);
        }
    };
    private BufferedImage image;
    private Item hover;
    private double zoom = 1, panX, panY;
    private Point press, last;
    private boolean dragged, loading;

    MapPanel(Supplier<File> repoDir, Runnable onChange) {
        super(new BorderLayout());
        this.repoDir = repoDir;
        this.onChange = onChange;
        pages = new CompendiumPanel(repoDir, "Town", onChange);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.RIGHT)), filter = new JPanel(new FlowLayout(FlowLayout.LEFT));
        for (JComponent c : new JComponent[] {tool, picture, edit}) controls.add(c);
        filter.add(back);
        filter.add(heading);
        back.setVisible(false);
        back.addActionListener(e -> open(null));
        filter.add(new JLabel("Show:"));
        filter.add(show);
        filter.add(new JLabel("Political layer:"));
        filter.add(layer);
        controls.setOpaque(false);
        filter.setOpaque(false);
        tool.setVisible(false);
        picture.setVisible(false);
        canvas.add(filter, BorderLayout.NORTH);
        canvas.add(controls, BorderLayout.SOUTH);
        add(canvas);
        edit.addActionListener(e -> {
            if (!edit.isSelected()) finish(); // clicking off keeps what was drawn
            tool.setVisible(edit.isSelected());
            picture.setVisible(edit.isSelected());
        });
        tool.addActionListener(e -> track.clear());
        show.addActionListener(e -> canvas.repaint());
        layer.addActionListener(e -> { if (!loading) canvas.repaint(); });
        picture.addActionListener(e -> choosePicture());
        MouseAdapter mouse = new MouseAdapter() {
            public void mouseMoved(MouseEvent e) {
                hover = at(e.getPoint());
                canvas.repaint();
            }

            public void mousePressed(MouseEvent e) {
                press = last = e.getPoint();
                dragged = false;
            }

            public void mouseDragged(MouseEvent e) {
                if (press.distance(e.getPoint()) > 4) dragged = true;
                if (!dragged) return;
                panX += e.getX() - last.x;
                panY += e.getY() - last.y;
                last = e.getPoint();
                canvas.repaint();
            }

            public void mouseReleased(MouseEvent e) {
                if (!dragged) click(e);
            }

            public void mouseWheelMoved(MouseWheelEvent e) {
                double next = Math.max(1, Math.min(20, zoom * Math.pow(1.2, -e.getPreciseWheelRotation())));
                panX = e.getX() - (e.getX() - panX) * next / zoom;
                panY = e.getY() - (e.getY() - panY) * next / zoom;
                zoom = next;
                canvas.repaint();
            }
        };
        canvas.addMouseListener(mouse);
        canvas.addMouseMotionListener(mouse);
        canvas.addMouseWheelListener(mouse);
    }

    void setBusy(boolean busy) {
        edit.setEnabled(!busy);
    }

    private File file(String name) {
        return new File(town == null ? repoDir.get() : new File(repoDir.get(), "townmaps/" + safe(town)), name);
    }

    private static String safe(String name) {
        return name.replaceAll("[\\\\/:*?\"<>|.]", "_");
    }

    /** Switches to a town's map, or to the world map if name is null. */
    void open(String name) {
        if (edit.isSelected()) edit.doClick(); // keeps anything half drawn
        town = name;
        zoom = 1;
        panX = panY = 0;
        back.setVisible(town != null);
        heading.setText(town == null ? "" : "Town map: " + town);
        tool.removeAllItems();
        for (String t : town == null ? new String[] {"Town", "Port", "Railroad", "Station", "Area", "Color", "Remove"}
                : new String[] {"Building", "Road", "Railroad", "Station", "Port", "Area", "Color", "Remove"}) {
            tool.addItem(t);
        }
        load();
    }

    /** Opens whichever map has the named item and zooms to it. */
    void locate(String name) {
        List<String> maps = new ArrayList<>();
        maps.add(null);
        String[] towns = new File(repoDir.get(), "townmaps").list();
        if (towns != null) maps.addAll(List.of(towns));
        for (String m : maps) {
            town = m;
            try {
                if (file("map.tsv").exists() && Files.readAllLines(file("map.tsv").toPath()).stream()
                        .map(l -> l.split("\t")).anyMatch(f -> f.length == 3 && f[1].equalsIgnoreCase(name))) {
                    open(m);
                    focus(name);
                    return;
                }
            } catch (IOException e) {
                JOptionPane.showMessageDialog(this, e.getMessage());
            }
        }
        open(null);
        JOptionPane.showMessageDialog(this, name + " isn't on any map yet.");
    }

    void load() {
        items.clear();
        hover = null;
        pages.load();
        try {
            image = file("map.png").exists() ? ImageIO.read(file("map.png")) : null;
            if (file("map.tsv").exists()) {
                for (String line : Files.readAllLines(file("map.tsv").toPath())) {
                    String[] f = line.split("\t");
                    if (f.length != 3) continue;
                    List<Point2D.Double> points = new ArrayList<>();
                    for (String pair : f[2].split(" ")) {
                        String[] xy = pair.split(",");
                        points.add(new Point2D.Double(Double.parseDouble(xy[0]), Double.parseDouble(xy[1])));
                    }
                    items.add(new Item(f[0], f[1], points));
                }
            }
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, e.getMessage());
        }
        layers(null);
        canvas.repaint();
    }

    private void layers(String choose) {
        loading = true;
        Object keep = choose != null ? choose : layer.getSelectedItem();
        layer.removeAllItems();
        layer.addItem("None");
        items.stream().filter(i -> i.type().startsWith("Area:")).map(i -> i.type().substring(5)).distinct()
                .forEach(layer::addItem);
        if (keep != null) layer.setSelectedItem(keep);
        loading = false;
    }

    private void write() {
        try {
            file("map.tsv").getParentFile().mkdirs();
            Files.write(file("map.tsv").toPath(), items.stream().map(i -> i.type() + "\t" + i.name() + "\t"
                    + String.join(" ", i.points().stream().map(p -> p.x + "," + p.y).toList())).toList());
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, e.getMessage());
        }
    }

    private void choosePicture() {
        JFileChooser chooser = new JFileChooser();
        if (!new File(repoDir.get(), ".git").exists() || chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        try {
            BufferedImage chosen = ImageIO.read(chooser.getSelectedFile());
            file("map.png").getParentFile().mkdirs();
            if (chosen != null) ImageIO.write(chosen, "png", file("map.png"));
            load();
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, e.getMessage());
        }
    }

    /** Where one copy of the map is drawn. Left and right wrap; top and bottom stop at the edge. */
    private Rectangle area() {
        int w = Math.max(1, canvas.getWidth()), h = Math.max(1, canvas.getHeight());
        double iw = image == null ? w : image.getWidth(), ih = image == null ? h : image.getHeight();
        double fit = Math.min(w / iw, h / ih) * zoom;
        int mw = Math.max(1, (int) (iw * fit)), mh = Math.max(1, (int) (ih * fit));
        panX = ((panX % mw) + mw) % mw;
        panY = mh <= h ? (h - mh) / 2.0 : Math.max(h - mh, Math.min(0, panY));
        return new Rectangle((int) panX - mw, (int) panY, mw, mh);
    }

    private Point2D.Double screen(Point2D.Double p) {
        Rectangle a = area();
        return new Point2D.Double(a.x + p.x * a.width, a.y + p.y * a.height);
    }

    private boolean visible(Item i) {
        if (i.type().startsWith("Area:")) return i.type().substring(5).equals(layer.getSelectedItem());
        return show.getSelectedIndex() == 0 || i.type().split(":")[0].equals(show.getSelectedItem());
    }

    private Path2D path(List<Point2D.Double> points, boolean closed) {
        Path2D path = new Path2D.Double();
        for (Point2D.Double p : points) {
            Point2D.Double s = screen(p);
            if (path.getCurrentPoint() == null) path.moveTo(s.x, s.y);
            else path.lineTo(s.x, s.y);
        }
        if (closed) path.closePath();
        return path;
    }

    private Item at(Point mouse) {
        Rectangle a = area();
        Item areaHit = null;
        for (int k = 0; k * a.width < canvas.getWidth() + 2 * a.width; k++) {
            Point2D m = new Point2D.Double(mouse.x - k * a.width, mouse.y);
            for (Item i : items) {
                if (!visible(i)) continue;
                if (i.type().startsWith("Area:")) {
                    if (path(i.points(), true).contains(m)) areaHit = i;
                    continue;
                }
                Point2D.Double from = screen(i.points().get(0));
                for (Point2D.Double p : i.points()) {
                    Point2D.Double to = screen(p);
                    // Towns, ports and stations win over the track under them.
                    if (new Line2D.Double(from, to).ptSegDist(m) < 12) {
                        if (!isLine(i.type())) return i;
                        areaHit = i;
                    }
                    from = to;
                }
            }
        }
        return areaHit;
    }

    private Point2D.Double fraction(double x, double y) {
        Rectangle a = area();
        double fx = (x - a.x) / a.width;
        return new Point2D.Double(fx - Math.floor(fx), (y - a.y) / a.height);
    }

    /** The closest spot on any railroad, or null if none is near the mouse. */
    private Point2D.Double onTrack(Point mouse) {
        Rectangle a = area();
        for (int k = 0; k * a.width < canvas.getWidth() + 2 * a.width; k++) {
            double mx = mouse.x - k * a.width;
            for (Item i : items) {
                if (!i.type().equals("Railroad")) continue;
                for (int n = 1; n < i.points().size(); n++) {
                    Point2D.Double p = screen(i.points().get(n - 1)), q = screen(i.points().get(n));
                    double dx = q.x - p.x, dy = q.y - p.y;
                    double t = Math.max(0, Math.min(1, ((mx - p.x) * dx + (mouse.y - p.y) * dy) / (dx * dx + dy * dy + 1e-9)));
                    double x = p.x + t * dx, y = p.y + t * dy;
                    if (Math.hypot(mx - x, mouse.y - y) < 14) return fraction(x, y);
                }
            }
        }
        return null;
    }

    private void click(MouseEvent e) {
        Item hit = at(e.getPoint());
        if (!edit.isSelected()) {
            if (hit == null || hit.type().startsWith("Area:")) return;
            String[] choices = {"View town", "View town map"};
            int choice = !hit.type().equals("Town") ? 0 : JOptionPane.showOptionDialog(this, hit.name(), "Town",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, choices, choices[0]);
            if (choice == 0) Links.jump.accept(hit.name());
            else if (choice == 1) open(hit.name());
            return;
        }
        if (!new File(repoDir.get(), ".git").exists()) return;
        String type = (String) tool.getSelectedItem();
        if (type.equals("Remove")) {
            if (hit == null) return;
            if (!hit.type().startsWith("Area:")) pages.delete(hit.name());
            else if (items.remove(hit)) {
                write();
                layers(null);
            }
        } else if (type.equals("Color")) {
            if (hit == null) return;
            Color chosen = JColorChooser.showDialog(this, hit.name(), color(hit));
            if (chosen == null) return;
            try {
                pages.create(hit.name(), kindFor(hit.type()), "");
                pages.load();
                pages.setColor(hit.name(), chosen);
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage());
            }
            onChange.run();
        } else if (type.equals("Building")) {
            Point2D.Double spot = fraction(e.getX(), e.getY());
            JComboBox<String> kinds = new JComboBox<>(BUILDINGS);
            kinds.setEditable(true); // type your own if it isn't listed
            if (JOptionPane.showConfirmDialog(this, kinds, "Building type", JOptionPane.OK_CANCEL_OPTION)
                    == JOptionPane.OK_OPTION) {
                String t = Objects.toString(kinds.getSelectedItem(), "").replace("\t", " ").trim();
                if (!t.isEmpty()) addItem("Building:" + t, List.of(spot));
            }
        } else if (isLine(type) || type.equals("Area")) {
            if (e.getClickCount() == 1) track.add(fraction(e.getX(), e.getY()));
            else finish();
        } else {
            Point2D.Double p = type.equals("Station") ? onTrack(e.getPoint()) : fraction(e.getX(), e.getY());
            if (p == null) JOptionPane.showMessageDialog(this, "Click on a railroad to add a station.");
            else addItem(type, List.of(p));
        }
        canvas.repaint();
    }

    /** Names and saves the railroad or area being drawn. */
    private void finish() {
        String type = (String) tool.getSelectedItem();
        boolean rail = type != null && isLine(type);
        if (track.size() >= (rail ? 2 : 3)) {
            List<Point2D.Double> points = new ArrayList<>(track);
            // Join the two sides of the wrap the short way around.
            for (int n = 1; n < points.size(); n++) {
                double prev = points.get(n - 1).x;
                points.get(n).x -= Math.rint(points.get(n).x - prev);
            }
            if (rail) addItem(type, points);
            else {
                Object now = layer.getSelectedItem();
                String chosen = JOptionPane.showInputDialog(this, "Layer name (for example Nations):",
                        "None".equals(now) ? "Nations" : now);
                if (chosen != null && !chosen.isBlank()) {
                    String l = chosen.trim().replace("\t", " ");
                    addItem("Area:" + l, points);
                    layers(l);
                }
            }
        }
        track.clear();
        canvas.repaint();
    }

    private void addItem(String type, List<Point2D.Double> points) {
        String name = JOptionPane.showInputDialog(this, type.replace("Area:", "Area in layer ").split(":")[0] + " name:");
        if (name == null || name.isBlank()) return;
        name = name.trim().replace("\t", " ");
        if (type.startsWith("Building:") && pages.kindOf(name) != null) {
            JOptionPane.showMessageDialog(this, "That name is taken. Try something like \"" + town + " " + name + "\".");
            return;
        }
        items.add(new Item(type, name, points));
        write();
        show.setSelectedIndex(0);
        try {
            String tags = type.startsWith("Building:")
                    ? "Building type: " + type.substring(9) + "\nTown: @" + town + "\n" : "";
            if (!type.startsWith("Area:")) pages.create(name, kindFor(type), tags);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage());
        }
        onChange.run();
    }

    private static boolean isLine(String type) {
        return type.equals("Railroad") || type.equals("Road");
    }

    private static String kindFor(String type) {
        return type.equals("Town") ? "Town" : type.startsWith("Building:") ? "Building" : "Place";
    }

    void focus(String name) {
        Item item = items.stream().filter(i -> i.name().equalsIgnoreCase(name)).findFirst().orElse(null);
        if (item == null) {
            JOptionPane.showMessageDialog(this, name + " isn't on the map yet.");
            return;
        }
        show.setSelectedIndex(0);
        zoom = 4;
        Rectangle a = area();
        panX = canvas.getWidth() / 2.0 - item.points().get(0).x * a.width;
        panY = canvas.getHeight() / 2.0 - item.points().get(0).y * a.height;
        hover = item;
        canvas.repaint();
    }

    private Color color(Item i) {
        Color chosen = pages.colorOf(i.name());
        if (chosen != null) return chosen;
        if (i.type().startsWith("Area:")) return Color.getHSBColor((i.name().hashCode() & 255) / 255f, 0.6f, 0.8f);
        if (i.type().startsWith("Building:")) return new Color(120, 70, 130);
        if (i.type().equals("Road")) return new Color(110, 105, 95);
        return i.type().equals("Port") ? new Color(30, 90, 170)
                : i.type().equals("Town") ? Color.BLACK : new Color(90, 60, 40);
    }

    private void draw(Graphics2D g) {
        Rectangle a = area();
        for (int k = 0; a.x + k * a.width < canvas.getWidth(); k++) {
            Graphics2D copy = (Graphics2D) g.create();
            copy.translate(k * a.width, 0);
            drawCopy(copy, a);
            copy.dispose();
        }
    }

    private void drawCopy(Graphics2D g, Rectangle a) {
        if (image != null) g.drawImage(image, a.x, a.y, a.width, a.height, null);
        List<Item> order = new ArrayList<>(items.stream().filter(this::visible).toList());
        order.sort(Comparator.comparingInt(i -> i.type().startsWith("Area:") ? 0 : isLine(i.type()) ? 1 : 2));
        for (Item i : order) {
            Color c = color(i);
            g.setStroke(new BasicStroke(i == hover ? 5 : 3));
            Point2D.Double p = screen(i.points().get(0));
            int x = (int) p.x, y = (int) p.y;
            if (i.type().startsWith("Area:")) {
                Path2D shape = path(i.points(), true);
                g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), i == hover ? 140 : 80));
                g.fill(shape);
                g.setColor(c);
                g.draw(shape);
                Rectangle b = shape.getBounds();
                g.setColor(Color.BLACK);
                g.drawString(i.name(), (int) b.getCenterX() - g.getFontMetrics().stringWidth(i.name()) / 2,
                        (int) b.getCenterY());
                continue;
            }
            g.setColor(i == hover ? Color.ORANGE : c);
            if (i.type().equals("Town")) {
                g.fillPolygon(new int[] {x - 11, x, x + 11, x + 8, x + 8, x - 8, x - 8},
                        new int[] {y - 1, y - 11, y - 1, y - 1, y + 10, y + 10, y - 1}, 7);
                g.setColor(Color.WHITE);
                g.fillRect(x - 2, y + 3, 5, 7);
            } else if (i.type().equals("Port")) {
                g.drawOval(x - 3, y - 12, 6, 6);
                g.drawLine(x, y - 6, x, y + 10);
                g.drawLine(x - 6, y - 2, x + 6, y - 2);
                g.drawArc(x - 9, y - 8, 18, 18, 180, 180);
            } else if (i.type().equals("Station")) {
                g.fillRect(x - 7, y - 7, 14, 14);
                g.setColor(Color.WHITE);
                g.fillRect(x - 3, y - 3, 6, 6);
            } else if (i.type().startsWith("Building:")) {
                g.fillRect(x - 9, y - 9, 18, 18);
                g.setColor(Color.WHITE);
                g.drawString(i.type().substring(9, 10).toUpperCase(), x - 4, y + 5);
            } else if (i.type().equals("Road")) {
                g.setStroke(new BasicStroke(i == hover ? 8 : 6, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(path(i.points(), false));
            } else {
                g.draw(path(i.points(), false));
                g.setStroke(new BasicStroke(9, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL, 1, new float[] {2, 10}, 0));
                g.draw(path(i.points(), false));
            }
            if (i == hover) {
                g.setColor(Color.WHITE);
                g.fillRect(x + 10, y - 20, g.getFontMetrics().stringWidth(i.name()) + 8, 18);
                g.setColor(Color.BLACK);
                g.drawString(i.name(), x + 14, y - 6);
            }
        }
        g.setColor(Color.RED);
        g.setStroke(new BasicStroke(3));
        g.draw(path(track, false));
        for (Point2D.Double t : track) g.fillOval((int) screen(t).x - 3, (int) screen(t).y - 3, 6, 6);
    }
}
