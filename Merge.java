import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Three-way merge of the lore files. null means the file or entry doesn't exist. */
class Merge {
    static final String MARK = "--- other edit ---";
    boolean clashed; // true if both versions of something had to be kept

    byte[] file(String path, byte[] base, byte[] mine, byte[] theirs, List<String> people) throws IOException {
        if (Arrays.equals(mine, theirs) || Arrays.equals(base, theirs)) return mine;
        if (Arrays.equals(base, mine)) return theirs;
        if (mine == null) return theirs; // an edit beats a delete
        if (theirs == null) return mine;
        if (path.endsWith(".properties")) return props(base, mine, theirs);
        String b = text(base), m = text(mine), t = text(theirs), out;
        if (path.equals("ideas.tsv")) out = ideas(b, m, t, people);
        else if (path.equals("PEOPLE.csv")) out = String.join(", ", set(People.split(b), People.split(m), People.split(t))) + "\n";
        else if (path.equals("compendium/tabs.txt")) out = join(set(lines(b), lines(m), lines(t)));
        else if (path.endsWith(".tsv")) out = join(counted(lines(b), lines(m), lines(t)));
        else return null; // pictures: the caller keeps both files
        return out.getBytes(StandardCharsets.UTF_8);
    }

    private static String text(byte[] bytes) {
        return bytes == null ? "" : new String(bytes, StandardCharsets.UTF_8);
    }

    private static List<String> lines(String s) {
        return s.lines().filter(l -> !l.isEmpty()).toList();
    }

    private static String join(List<String> lines) {
        return lines.isEmpty() ? "" : String.join("\n", lines) + "\n";
    }

    /** Keeps everything either side added and drops what either side removed. */
    private static List<String> set(List<String> b, List<String> m, List<String> t) {
        Set<String> all = new LinkedHashSet<>(t);
        all.addAll(m);
        all.removeIf(x -> b.contains(x) && !(m.contains(x) && t.contains(x)));
        return new ArrayList<>(all);
    }

    /** Like set, but identical lines are counted, so repeats survive. */
    private static List<String> counted(List<String> b, List<String> m, List<String> t) {
        Set<String> all = new LinkedHashSet<>(t);
        all.addAll(m);
        List<String> out = new ArrayList<>();
        for (String line : all) {
            int inB = Collections.frequency(b, line), inM = Collections.frequency(m, line),
                    inT = Collections.frequency(t, line);
            int n = inM == inB ? inT : inT == inB ? inM : Math.max(inM, inT);
            out.addAll(Collections.nCopies(n, line));
        }
        return out;
    }

    /** The value only one side changed, or null if both changed it differently. */
    private static boolean clash(Object b, Object m, Object t) {
        return !Objects.equals(m, t) && !Objects.equals(m, b) && !Objects.equals(t, b);
    }

    private static <T> T pick(T b, T m, T t) {
        if (Objects.equals(m, b)) return t;
        if (Objects.equals(t, b) || t == null) return m;
        return t;
    }

    /** Rows keyed by name plus how many times that name came before. */
    private static Map<String, String> keyed(List<String> rows, java.util.function.Function<String, String> name) {
        Map<String, String> out = new LinkedHashMap<>();
        Map<String, Integer> seen = new HashMap<>();
        for (String row : rows) {
            String k = name.apply(row);
            out.put(k + "\u0000" + seen.merge(k, 1, Integer::sum), row);
        }
        return out;
    }

    private static Properties load(byte[] bytes) throws IOException {
        Properties p = new Properties();
        p.load(new StringReader(text(bytes)));
        return p;
    }

    private byte[] props(byte[] base, byte[] mine, byte[] theirs) throws IOException {
        Properties b = load(base), m = load(mine), t = load(theirs), out = new Properties();
        Set<String> keys = new TreeSet<>(m.stringPropertyNames());
        keys.addAll(t.stringPropertyNames());
        StringBuilder notes = new StringBuilder();
        for (String k : keys) {
            String vb = b.getProperty(k), vm = m.getProperty(k), vt = t.getProperty(k);
            String v;
            if (k.equals("stats")) v = stats(vb, vm, vt);
            else if (k.equals("images") || k.equals("star")) {
                v = String.join("\n", set(lines(orEmpty(vb)), lines(orEmpty(vm)), lines(orEmpty(vt))));
            } else {
                v = pick(vb, vm, vt);
                if (clash(vb, vm, vt) && vm != null && vt != null && !k.equals("color")) {
                    clashed = true;
                    if (k.equals("text")) notes.insert(0, "\n\n" + MARK + "\n" + vm);
                    else notes.append("\n\n" + MARK + "\n").append(k).append(": ").append(vm);
                }
            }
            if (v != null) out.setProperty(k, v);
        }
        if (notes.length() > 0) out.setProperty("text", out.getProperty("text", "") + notes);
        StringWriter w = new StringWriter();
        out.store(w, null);
        return w.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }

    private String stats(String base, String mine, String theirs) {
        java.util.function.Function<String, String> name = l -> l.split(":", 2)[0];
        Map<String, String> b = keyed(lines(orEmpty(base)), name), m = keyed(lines(orEmpty(mine)), name),
                t = keyed(lines(orEmpty(theirs)), name);
        Set<String> keys = new LinkedHashSet<>(t.keySet());
        keys.addAll(m.keySet());
        List<String> out = new ArrayList<>();
        for (String k : keys) {
            String vb = b.get(k), vm = m.get(k), vt = t.get(k);
            String v = pick(vb, vm, vt);
            if (v != null) out.add(v);
            if (clash(vb, vm, vt) && vm != null && vt != null) {
                clashed = true;
                String[] f = vm.split(":", 2);
                out.add(f[0] + " (other edit):" + (f.length > 1 ? f[1] : ""));
            }
        }
        return join(out);
    }

    /** status, title, tags, description, subtitle, start, end, color, approvers. */
    static String[] idea(String line, List<String> people) {
        String[] f = line.split("\t", -1);
        if (f.length != 4 && f.length != 8 && f.length != 9 && f.length != 10) return null;
        String[] out = {f[0], f[1], f[2], f[3], "", "", "", String.valueOf(0x3377CC), ""};
        if (f.length >= 8) System.arraycopy(f, 4, out, 4, 4);
        if (f.length == 9) out[8] = f[8];
        if (f.length == 10) { // two fixed checkboxes: they become the first two people
            List<String> ok = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                if (f[8 + i].equals("true") && i < people.size()) ok.add(people.get(i));
            }
            out[8] = String.join(",", ok);
        }
        return out;
    }

    private String ideas(String base, String mine, String theirs, List<String> people) {
        List<Map<String, String>> maps = new ArrayList<>();
        for (String s : new String[] {base, mine, theirs}) {
            List<String> rows = lines(s).stream().map(l -> idea(l, people)).filter(Objects::nonNull)
                    .map(f -> String.join("\t", f)).toList();
            maps.add(keyed(rows, l -> l.split("\t", -1)[1]));
        }
        Map<String, String> b = maps.get(0), m = maps.get(1), t = maps.get(2);
        Set<String> keys = new LinkedHashSet<>(t.keySet());
        keys.addAll(m.keySet());
        String[] names = {"status", "title", "tags", "description", "subtitle", "start", "end", "color", "approvers"};
        List<String> out = new ArrayList<>();
        for (String k : keys) {
            String lb = b.get(k), lm = m.get(k), lt = t.get(k);
            if (lm == null || lt == null) { // added on one side, or deleted
                String kept = lm == null ? lt : lm;
                if (!kept.equals(lb)) out.add(kept);
                continue;
            }
            String[] fm = lm.split("\t", -1), ft = lt.split("\t", -1);
            String[] fb = lb == null ? null : lb.split("\t", -1);
            String[] r = new String[9];
            StringBuilder notes = new StringBuilder();
            for (int i = 0; i < 9; i++) {
                String vb = fb == null ? null : fb[i];
                if (i == 2 || i == 8) {
                    r[i] = String.join(",", set(People.split(orEmpty(vb)), People.split(fm[i]), People.split(ft[i])));
                    continue;
                }
                r[i] = pick(vb, fm[i], ft[i]);
                if (clash(vb, fm[i], ft[i]) && i != 7) {
                    clashed = true;
                    if (i == 3) notes.insert(0, "\\n" + MARK + "\\n" + fm[i]);
                    else notes.append("\\n" + MARK + "\\n").append(names[i]).append(": ").append(fm[i]);
                }
            }
            r[3] += notes;
            out.add(String.join("\t", r));
        }
        return join(out);
    }
}
