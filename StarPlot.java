import java.awt.*;
import java.util.List;
import javax.swing.JComponent;

/** Draws one spoke per stat. Each value is a fraction from 0 to 1. */
class StarPlot extends JComponent {
    private List<String> names = List.of();
    private List<Double> values = List.of();

    StarPlot() {
        setPreferredSize(new Dimension(260, 200));
    }

    /** Uses the checked stats that are numbers, either "7/10" or "7" (compared to the largest plain number). */
    void show(List<String[]> stats) {
        List<String> n = new java.util.ArrayList<>();
        List<double[]> raw = new java.util.ArrayList<>();
        double largest = 0;
        for (String[] s : stats) {
            try {
                String[] f = s[1].split("/");
                double v = Double.parseDouble(f[0].trim());
                double max = f.length == 2 ? Double.parseDouble(f[1].trim()) : 0;
                if (f.length > 2 || !Double.isFinite(v) || !Double.isFinite(max)) continue;
                if (f.length == 1) largest = Math.max(largest, v);
                n.add(s[0]);
                raw.add(new double[] {v, max});
            } catch (NumberFormatException ignored) { }
        }
        double top = largest;
        names = n;
        values = raw.stream().map(r -> {
            double max = r[1] > 0 ? r[1] : top;
            return max > 0 ? Math.max(0, Math.min(1, r[0] / max)) : 0.0;
        }).toList();
        setVisible(names.size() >= 3);
        repaint();
    }

    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int n = names.size(), cx = getWidth() / 2, cy = getHeight() / 2;
        double radius = Math.min(cx - 60, cy - 20);
        Polygon rim = new Polygon(), shape = new Polygon();
        Color text = getParent().getForeground();
        for (int i = 0; i < n; i++) {
            double angle = 2 * Math.PI * i / n - Math.PI / 2, cos = Math.cos(angle), sin = Math.sin(angle);
            int x = (int) Math.round(cx + radius * cos), y = (int) Math.round(cy + radius * sin);
            rim.addPoint(x, y);
            shape.addPoint((int) Math.round(cx + radius * values.get(i) * cos),
                    (int) Math.round(cy + radius * values.get(i) * sin));
            g.setColor(Color.GRAY);
            g.drawLine(cx, cy, x, y);
            g.setColor(text);
            int width = g.getFontMetrics().stringWidth(names.get(i));
            g.drawString(names.get(i), (int) (x + 6 * cos - width * (1 - cos) / 2), (int) (y + 10 * sin + 4));
        }
        g.setColor(Color.GRAY);
        g.drawPolygon(rim);
        g.setColor(new Color(204, 134, 50, 110));
        g.fillPolygon(shape);
        g.setColor(new Color(204, 134, 50));
        g.drawPolygon(shape);
        g.dispose();
    }
}
