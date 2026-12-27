import java.awt.*;
import java.awt.event.*;
import java.io.File;
import java.util.*;
import java.util.List;
import java.util.function.Supplier;
import javax.swing.*;

/** Story point list on the left, draggable timeline on the right. */
public class TimelinePanel extends JSplitPane {
    private final IdeasPanel list;
    private final Canvas canvas = new Canvas();

    TimelinePanel(Supplier<File> repoDir, Runnable onChange) {
        list = new IdeasPanel(repoDir, true, onChange);
        setLeftComponent(list);
        setRightComponent(canvas);
        setDividerLocation(330);
    }

    void load() {
        list.load();
        canvas.show(list.storyPoints());
    }

    void setBusy(boolean busy) {
        list.setBusy(busy);
    }

    private static class Canvas extends JPanel {
        private static final int LANE = 80;
        private List<IdeasPanel.Idea> points = List.of();
        private double scale, panX = 80, panY, first; // scale = pixels per date unit
        private Point drag;

        Canvas() {
            MouseAdapter mouse = new MouseAdapter() {
                public void mousePressed(MouseEvent e) {
                    drag = e.getPoint();
                }

                public void mouseDragged(MouseEvent e) {
                    panX += e.getX() - drag.x;
                    panY += e.getY() - drag.y;
                    drag = e.getPoint();
                    repaint();
                }

                public void mouseWheelMoved(MouseWheelEvent e) { // zoom around the cursor
                    double factor = Math.pow(1.15, -e.getPreciseWheelRotation());
                    panX = e.getX() - (e.getX() - panX) * factor;
                    scale *= factor;
                    repaint();
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
            addMouseWheelListener(mouse);
        }

        void show(List<IdeasPanel.Idea> stories) {
            points = stories.stream().filter(p -> !p.start().isEmpty() || !p.end().isEmpty()).toList();
            if (scale == 0 && !points.isEmpty()) { // fit everything the first time
                DoubleSummaryStatistics dates = points.stream()
                        .flatMap(p -> java.util.stream.Stream.of(p.start(), p.end()))
                        .filter(d -> !d.isEmpty()).mapToDouble(Double::parseDouble).summaryStatistics();
                first = dates.getMin();
                double range = dates.getMax() - first;
                scale = range > 0 ? 500 / range : 100;
            }
            repaint();
        }

        private int x(String date) {
            return (int) Math.round(panX + (Double.parseDouble(date) - first) * scale);
        }

        protected void paintComponent(Graphics graphics) {
            setBackground(UIManager.getColor("nimbusLightBackground"));
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics;
            int axis = (int) (getHeight() / 2 + panY);
            g.setStroke(new BasicStroke(3));
            g.setColor(new Color(70, 160, 165));
            g.drawLine(0, axis, getWidth(), axis);

            FontMetrics font = g.getFontMetrics();
            // Used horizontal spans in each lane, [0] above the axis and [1] below.
            List<List<List<int[]>>> sides = List.of(new ArrayList<>(), new ArrayList<>());
            for (int i = 0; i < points.size(); i++) {
                IdeasPanel.Idea p = points.get(i);
                boolean hasStart = !p.start().isEmpty(), hasEnd = !p.end().isEmpty();
                String startText = "Start: " + p.title(), endText = "End: " + p.title();
                int startWidth = Math.max(font.stringWidth(startText), font.stringWidth(p.subtitle()));
                int endWidth = Math.max(font.stringWidth(endText), font.stringWidth(p.subtitle()));
                int a = x(hasStart ? p.start() : p.end()), b = x(hasEnd ? p.end() : p.start());
                int[] span = {a, b};
                if (hasStart) span[1] = Math.max(span[1], a + startWidth);
                if (hasEnd) span[0] = Math.min(span[0], b - endWidth);

                int side = i % 2; // alternate above and below
                List<List<int[]>> lanes = sides.get(side);
                int lane = 0;
                while (lane < lanes.size() && lanes.get(lane).stream()
                        .anyMatch(u -> span[0] <= u[1] + 10 && u[0] <= span[1] + 10)) lane++;
                if (lane == lanes.size()) lanes.add(new ArrayList<>());
                lanes.get(lane).add(span);

                int y = axis + (side == 0 ? -1 : 1) * (50 + lane * LANE);
                g.setColor(new Color(p.color()));
                if (hasStart && hasEnd) g.drawLine(a, y, b, y);
                if (hasStart) {
                    g.drawLine(a, y - 8, a, y + 8);
                    g.drawString(startText, a + 4, y - 22);
                    g.drawString(p.subtitle(), a + 4, y - 8);
                }
                if (hasEnd) {
                    g.drawLine(b, y - 8, b, y + 8);
                    g.drawString(endText, b - endWidth - 4, y + 18);
                    g.drawString(p.subtitle(), b - endWidth - 4, y + 32);
                }
            }
        }
    }
}
