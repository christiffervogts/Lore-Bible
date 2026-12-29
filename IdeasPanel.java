import java.awt.*;
import java.awt.event.*;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.List;
import java.util.function.Supplier;
import javax.swing.*;

public class IdeasPanel extends JPanel {
    private static final String[] STATUSES = {"Just an idea", "Unfinished idea", "In progress", "Finished"};
    private static final String ANY = "";

    static final String STORY = "story point";

    /** start, end and color are only used by story points; blank start or end means none. */
    record Idea(String title, String status, List<String> tags, String description,
                String subtitle, String start, String end, int color, List<String> approved) {
        boolean isStory() {
            return tags.stream().anyMatch(STORY::equalsIgnoreCase);
        }

        public String toString() {
            return title + "   (" + status + ")" + (tags.isEmpty() ? "" : "   [" + String.join(", ", tags) + "]")
                    + approved.stream().map(n -> "   " + n + " \u2713").collect(java.util.stream.Collectors.joining());
        }
    }

    private final Supplier<File> repoDir;
    private final List<Idea> ideas = new ArrayList<>(); // same order as the file
    private final DefaultListModel<Idea> shown = new DefaultListModel<>();
    private final JList<Idea> list = new JList<>(shown);
    private final JEditorPane details = new JEditorPane("text/html", "");
    private final JComboBox<String> approval = new JComboBox<>();
    private final JComboBox<String> sortTag = new JComboBox<>();
    private final JButton add = new JButton("+");

    private final JTextField search = new JTextField(14);
    private final boolean storyOnly;
    private final Runnable onChange;

    IdeasPanel(Supplier<File> repoDir, boolean storyOnly, Runnable onChange) {
        super(new BorderLayout());
        this.repoDir = repoDir;
        this.storyOnly = storyOnly;
        this.onChange = onChange;

        JPanel sorting = new JPanel();
        sorting.add(new JLabel("Sort by tag:"));
        sorting.add(sortTag);
        sorting.add(new JLabel("Search:"));
        sorting.add(search);
        Links.onType(search, this::refresh);
        JPanel top = new JPanel(new BorderLayout());
        top.add(sorting, BorderLayout.WEST);
        top.add(add, BorderLayout.EAST);

        details.setEditable(false);
        sorting.add(new JLabel("Approved by:"));
        sorting.add(approval);
        approval.addActionListener(e -> refresh());
        details.addHyperlinkListener(e -> Links.clicked(e));

        add(top, BorderLayout.NORTH);
        JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(list), new JScrollPane(details));
        split.setResizeWeight(0.5);
        add(split);

        add.addActionListener(e -> openForm(null));
        sortTag.addActionListener(e -> refresh());
        list.addListSelectionListener(e -> {
            Idea idea = list.getSelectedValue();
            details.setText(idea == null ? "" : Links.page(idea.description()));
            details.setCaretPosition(0);
        });
        list.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && list.isEnabled() && list.getSelectedValue() != null) {
                    openForm(list.getSelectedValue());
                }
            }
        });
    }

    void setBusy(boolean busy) {
        add.setEnabled(!busy);
        list.setEnabled(!busy);
    }

    List<String> titles() {
        return ideas.stream().map(Idea::title).toList();
    }

    boolean openTitle(String title) {
        for (int i = 0; i < shown.size(); i++) {
            if (shown.get(i).title().equalsIgnoreCase(title)) {
                list.setSelectedIndex(i);
                list.ensureIndexIsVisible(i);
                return true;
            }
        }
        return false;
    }

    List<Idea> storyPoints() {
        return ideas.stream().filter(Idea::isStory).toList();
    }

    private File file() {
        return new File(repoDir.get(), "ideas.tsv");
    }

    /** One idea per line: status, title, tags, description, subtitle, start, end, color, approvers. */
    void load() {
        ideas.clear();
        try {
            if (file().exists()) {
                for (String line : Files.readAllLines(file().toPath())) {
                    String[] f = Merge.idea(line, People.read(repoDir.get()));
                    if (f == null) continue;
                    List<String> tags = f[2].isEmpty() ? List.of() : List.of(unescape(f[2]).split(","));
                    ideas.add(new Idea(unescape(f[1]), unescape(f[0]), tags, unescape(f[3]), unescape(f[4]),
                            f[5], f[6], Integer.parseInt(f[7]), People.split(f[8])));
                }
            }
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Could not read ideas: " + e.getMessage());
        }
        Object who = approval.getSelectedItem();
        Vector<String> choices = new Vector<>(People.read(repoDir.get()));
        choices.add(0, "Anyone");
        choices.add("Everyone");
        approval.setModel(new DefaultComboBoxModel<>(choices));
        if (choices.contains(who)) approval.setSelectedItem(who);
        updateTagChoices();
    }

    private boolean write() {
        List<String> lines = new ArrayList<>();
        for (Idea i : ideas) {
            lines.add(String.join("\t", escape(i.status()), escape(i.title()),
                    escape(String.join(",", i.tags())), escape(i.description()),
                    escape(i.subtitle()), i.start(), i.end(), String.valueOf(i.color()), String.join(",", i.approved())));
        }
        try {
            Files.write(file().toPath(), lines);
            return true;
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Could not write ideas: " + e.getMessage());
            return false;
        }
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\r", "").replace("\n", "\\n");
    }

    private static String unescape(String s) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char next = s.charAt(++i);
                c = next == 'n' ? '\n' : next == 't' ? '\t' : next;
            }
            out.append(c);
        }
        return out.toString();
    }

    /** Tags in use, most used first. */
    private List<String> tagsInUse() {
        Map<String, Integer> count = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Idea i : ideas) {
            for (String t : i.tags()) count.merge(t, 1, Integer::sum);
        }
        List<String> tags = new ArrayList<>(count.keySet());
        tags.sort((a, b) -> count.get(b) - count.get(a));
        return tags;
    }

    private void updateTagChoices() {
        Object selected = sortTag.getSelectedItem();
        Vector<String> choices = new Vector<>(tagsInUse());
        choices.add(0, ANY);
        sortTag.setModel(new DefaultComboBoxModel<>(choices));
        if (choices.contains(selected)) sortTag.setSelectedItem(selected);
        refresh();
    }

    /** Ideas with the chosen tag go to the top. */
    private void refresh() {
        String tag = (String) sortTag.getSelectedItem();
        List<Idea> sorted = new ArrayList<>(ideas);
        String who = (String) approval.getSelectedItem();
        sorted.sort(Comparator.<Idea, Boolean>comparing(i -> i.tags().stream().noneMatch(t -> t.equalsIgnoreCase(tag)))
                .thenComparing(i -> !("Everyone".equals(who) ? i.approved().containsAll(People.read(repoDir.get()))
                        : i.approved().contains(who))));
        shown.clear();
        sorted.stream().filter(i -> (!storyOnly || i.isStory()) && Links.matches(search, i.title() + " " + i.description() + " " + i.tags())).forEach(shown::addElement);
    }

    /** Pop-up form. Pass null to add a new idea, or an idea to edit it. */
    private void openForm(Idea old) {
        if (!new File(repoDir.get(), ".git").exists()) {
            JOptionPane.showMessageDialog(this, "Sync with a repo first.");
            return;
        }
        JTextField title = new JTextField(old == null ? "" : old.title(), 30);
        JTextArea description = new JTextArea(old == null ? "" : old.description(), 6, 30);
        description.setLineWrap(true);
        description.setWrapStyleWord(true);
        JComboBox<String> status = new JComboBox<>(STATUSES);
        if (old != null) status.setSelectedItem(old.status());

        List<String> people = People.read(repoDir.get());
        JPanel approvals = new JPanel(new GridLayout(0, 4));
        for (String n : people) {
            approvals.add(new JCheckBox(n + " approves", old != null && old.approved().contains(n)));
        }
        JPanel tagBoxes = new JPanel(new GridLayout(0, 1));
        for (String t : tagsInUse()) {
            boolean on = old != null && old.tags().stream().anyMatch(t::equalsIgnoreCase);
            tagBoxes.add(new JCheckBox(t, on));
        }
        if (storyOnly && old == null) {
            JTextField preset = new JTextField(STORY);
            addTag(tagBoxes, preset);
        }

        JTextField subtitle = new JTextField(old == null ? "" : old.subtitle(), 30);
        JTextField start = new JTextField(old == null ? "" : old.start(), 10);
        JTextField end = new JTextField(old == null ? "" : old.end(), 10);
        Color[] color = {new Color(old == null ? 0x3377CC : old.color())};
        JButton pick = new JButton("Choose color");
        pick.setForeground(color[0]);
        pick.addActionListener(e -> {
            Color chosen = JColorChooser.showDialog(this, "Story point color", color[0]);
            if (chosen != null) pick.setForeground(color[0] = chosen);
        });
        JTextField newTag = new JTextField(20);
        JButton addTag = new JButton("Add tag");
        addTag.addActionListener(e -> {
            addTag(tagBoxes, newTag);
        });
        JPanel newTagRow = new JPanel();
        newTagRow.add(newTag);
        newTagRow.add(addTag);
        JScrollPane tagScroll = new JScrollPane(tagBoxes);
        tagScroll.setPreferredSize(new Dimension(300, 100));

        JPanel form = new JPanel();
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        for (JComponent c : new JComponent[] {new JLabel("Title"), title, new JLabel("Description"),
                new JScrollPane(description), new JLabel("Status"), status, approvals, new JLabel("Tags"),
                tagScroll, newTagRow,
                new JLabel("For story points (needs the \"" + STORY + "\" tag):"),
                new JLabel("Subtitle"), subtitle, new JLabel("Start date (number)"), start,
                new JLabel("End date (number)"), end, pick}) {
            c.setAlignmentX(LEFT_ALIGNMENT);
            form.add(c);
        }

        String[] buttons = {"Confirm", "Cancel"};
        List<String> tags;
        Idea idea;
        while (true) {
            int choice = JOptionPane.showOptionDialog(this, form, old == null ? "New idea" : "Edit idea",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, buttons, buttons[0]);
            if (choice != 0) return;

            addTag(tagBoxes, newTag); // keep a tag that was typed but not added
            tags = new ArrayList<>();
            for (Component c : tagBoxes.getComponents()) {
                JCheckBox box = (JCheckBox) c;
                if (box.isSelected()) tags.add(box.getText());
            }
            // Ticks from people no longer in PEOPLE.csv are kept.
            List<String> approved = new ArrayList<>(old == null ? List.of() : old.approved());
            for (int i = 0; i < people.size(); i++) {
                approved.remove(people.get(i));
                if (((JCheckBox) approvals.getComponent(i)).isSelected()) approved.add(people.get(i));
            }
            idea = new Idea(title.getText().trim(), (String) status.getSelectedItem(), tags,
                    description.getText(), subtitle.getText().trim(), start.getText().trim(),
                    end.getText().trim(), color[0].getRGB() & 0xFFFFFF, approved);
            String problem = problem(idea);
            if (problem == null) break;
            JOptionPane.showMessageDialog(this, problem);
        }
        int index = -1;
        for (int i = 0; i < ideas.size(); i++) {
            if (ideas.get(i) == old) index = i;
        }
        if (index < 0) ideas.add(idea);
        else ideas.set(index, idea);
        write();
        onChange.run(); // reload every view from the file
    }

    private static String problem(Idea i) {
        if (i.title().isEmpty()) return "A title is required.";
        if (!i.isStory()) return null;
        if (i.start().isEmpty() && i.end().isEmpty()) return "A story point needs a start or end date.";
        try {
            double a = i.start().isEmpty() ? 0 : Double.parseDouble(i.start());
            double b = i.end().isEmpty() ? 0 : Double.parseDouble(i.end());
            if (!Double.isFinite(a) || !Double.isFinite(b)) return "Dates must be numbers.";
            if (!i.start().isEmpty() && !i.end().isEmpty() && b < a) return "End is before start.";
        } catch (NumberFormatException e) {
            return "Dates must be numbers.";
        }
        return null;
    }

    private static void addTag(JPanel tagBoxes, JTextField field) {
        String tag = field.getText().replace(",", "").trim();
        field.setText("");
        if (tag.isEmpty()) return;
        for (Component c : tagBoxes.getComponents()) {
            JCheckBox box = (JCheckBox) c;
            if (box.getText().equalsIgnoreCase(tag)) {
                box.setSelected(true);
                return;
            }
        }
        tagBoxes.add(new JCheckBox(tag, true));
        tagBoxes.revalidate();
    }
}
