import java.awt.BorderLayout;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.function.Supplier;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

/** One todo list per person, saved in todo/name.tsv as: done, task. */
public class TodoPanel extends JPanel {
    private final Supplier<File> repoDir;
    private final JTabbedPane tabs = new JTabbedPane();
    private boolean busy;

    TodoPanel(Supplier<File> repoDir) {
        super(new BorderLayout());
        this.repoDir = repoDir;
        add(tabs);
    }

    void setBusy(boolean value) {
        busy = value;
        for (java.awt.Component c : tabs.getComponents()) {
            if (c instanceof JPanel p) enable(p, !value);
        }
    }

    private static void enable(java.awt.Container c, boolean on) {
        for (java.awt.Component child : c.getComponents()) {
            child.setEnabled(on);
            if (child instanceof java.awt.Container inner) enable(inner, on);
        }
    }

    void load() {
        int selected = tabs.getSelectedIndex();
        tabs.removeAll();
        for (String person : People.read(repoDir.get())) tabs.addTab(person, list(person));
        if (selected >= 0 && selected < tabs.getTabCount()) tabs.setSelectedIndex(selected);
        setBusy(busy);
    }

    private JPanel list(String person) {
        File file = new File(repoDir.get(), "todo/" + person.replaceAll("[\\\\/:*?\"<>|.]", "_") + ".tsv");
        DefaultTableModel model = new DefaultTableModel(new Object[] {"Done", "Task"}, 0) {
            public Class<?> getColumnClass(int c) {
                return c == 0 ? Boolean.class : String.class;
            }
        };
        try {
            if (file.exists()) {
                for (String line : Files.readAllLines(file.toPath())) {
                    String[] f = line.split("\t", 2);
                    if (f.length == 2) model.addRow(new Object[] {f[0].equals("true"), f[1]});
                }
            }
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, e.getMessage());
        }
        model.addTableModelListener(e -> write(file, model));
        JTable table = new JTable(model);
        table.setRowHeight(24);
        table.getColumnModel().getColumn(0).setMaxWidth(60);
        table.putClientProperty("terminateEditOnFocusLost", true);

        JTextField task = new JTextField();
        JButton add = new JButton("Add"), delete = new JButton("Delete selected");
        Runnable addTask = () -> {
            String text = task.getText().replace('\t', ' ').trim();
            if (text.isEmpty() || !add.isEnabled() || !new File(repoDir.get(), ".git").exists()) return;
            model.addRow(new Object[] {false, text});
            task.setText("");
        };
        task.addActionListener(e -> addTask.run());
        add.addActionListener(e -> addTask.run());
        delete.addActionListener(e -> {
            if (table.isEditing()) table.getCellEditor().stopCellEditing();
            int[] rows = table.getSelectedRows();
            for (int i = rows.length - 1; i >= 0; i--) model.removeRow(rows[i]);
        });
        JPanel buttons = new JPanel();
        buttons.add(add);
        buttons.add(delete);
        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(task);
        bottom.add(buttons, BorderLayout.EAST);
        JPanel panel = new JPanel(new BorderLayout());
        panel.add(new JScrollPane(table));
        panel.add(bottom, BorderLayout.SOUTH);
        return panel;
    }

    private void write(File file, DefaultTableModel model) {
        List<String> lines = new ArrayList<>();
        for (int r = 0; r < model.getRowCount(); r++) {
            lines.add(model.getValueAt(r, 0) + "\t" + Objects.toString(model.getValueAt(r, 1), "").replace('\t', ' '));
        }
        try {
            Files.createDirectories(file.getParentFile().toPath());
            Files.write(file.toPath(), lines);
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Could not write todo list: " + e.getMessage());
        }
    }
}
