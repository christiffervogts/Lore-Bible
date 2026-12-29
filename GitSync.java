import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/** Runs the installed git program on a local copy of the lore repo. */
public class GitSync {
    private final String url;
    final File dir;

    GitSync(String url) {
        this.url = url;
        // One folder per repo, so switching repos never mixes files.
        dir = new File(System.getProperty("user.home"), "LoreBible/" + url.replaceAll("[^A-Za-z0-9]+", "_"));
    }

    String pull() throws IOException, InterruptedException {
        if (!new File(dir, ".git").exists()) {
            dir.getParentFile().mkdirs();
            run(dir.getParentFile(), "clone", "--", url, dir.getPath());
        }
        if (new File(dir, ".git/MERGE_HEAD").exists()) git("merge", "--abort"); // closed mid-merge
        git("add", "-A");
        if (!git("status", "--porcelain").isEmpty()) git("commit", "-m", "Update lore");
        String branch = remoteBranch();
        if (branch == null) return "Up to date";
        git("fetch", "origin");
        return merge("origin/" + branch);
    }

    /** Git moves the files; anything both sides changed is then merged by Merge. */
    private String merge(String theirs) throws IOException, InterruptedException {
        if (!succeeds("rev-parse", "--verify", "-q", "HEAD")) {
            git("merge", theirs);
            return "Up to date";
        }
        String base = succeeds("merge-base", "HEAD", theirs) ? git("merge-base", "HEAD", theirs) : null;
        if (git("rev-parse", "HEAD").equals(base)) {
            git("merge", "--ff-only", theirs);
            return "Up to date";
        }
        if (git("rev-parse", theirs).equals(base)) return "Up to date";

        String from = base != null ? base : git("hash-object", "-t", "tree", "-w", "--stdin");
        List<String> both = new ArrayList<>(changed(from, "HEAD"));
        both.retainAll(changed(from, theirs));
        Merge merge = new Merge();
        List<String> people = People.read(dir);
        Map<String, byte[]> results = new LinkedHashMap<>();
        for (String path : both) {
            byte[] mine = blob("HEAD", path), other = blob(theirs, path);
            byte[] result = merge.file(path, base == null ? null : blob(base, path), mine, other, people);
            if (result == null && mine != null && other != null) { // two different pictures: keep both
                results.put(path + ".other", mine);
                result = other;
                merge.clashed = true;
            }
            results.put(path, result);
        }
        try {
            // A nonzero exit is expected when there are conflicts.
            succeeds("merge", "--no-commit", "--no-ff", "--allow-unrelated-histories", "-X", "no-renames", theirs);
            if (!new File(dir, ".git/MERGE_HEAD").exists()) throw new IOException("git merge failed");
            for (Map.Entry<String, byte[]> r : results.entrySet()) {
                File f = new File(dir, r.getKey());
                if (r.getValue() == null) {
                    Files.deleteIfExists(f.toPath());
                } else {
                    Files.createDirectories(f.getParentFile().toPath());
                    Files.write(f.toPath(), r.getValue());
                }
            }
            git("add", "-A");
            git("commit", "-m", "Merge lore");
        } catch (IOException e) {
            succeeds("merge", "--abort");
            throw e;
        }
        return merge.clashed ? "Merged. Some things were edited twice, so look for \"" + Merge.MARK + "\""
                : "Up to date";
    }

    private List<String> changed(String from, String to) throws IOException, InterruptedException {
        String out = git("diff", "--name-only", "--no-renames", "-z", from, to);
        return Arrays.stream(out.split("\0")).filter(p -> !p.isEmpty()).toList();
    }

    /** A file's bytes in a commit, or null if it isn't there. */
    private byte[] blob(String commit, String path) throws IOException, InterruptedException {
        if (!succeeds("cat-file", "-e", commit + ":" + path)) return null;
        Process p = new ProcessBuilder("git", "cat-file", "blob", commit + ":" + path).directory(dir).start();
        byte[] out = p.getInputStream().readAllBytes();
        if (p.waitFor() != 0) throw new IOException("Could not read " + path);
        return out;
    }

    private boolean succeeds(String... args) throws InterruptedException {
        try {
            git(args);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    String save() throws IOException, InterruptedException {
        pull();
        String branch = remoteBranch();
        git("push", "origin", "HEAD:" + (branch == null ? "main" : branch));
        git("fetch", "origin");
        return "Saved to GitHub";
    }

    boolean unsaved() throws InterruptedException {
        try {
            return !git("status", "--porcelain").isEmpty()
                    || !git("log", "--oneline", "HEAD", "--not", "--remotes").isEmpty();
        } catch (IOException e) {
            return false;
        }
    }

    /** Every computer uses the same branch, whatever its Git default is. */
    private String remoteBranch() throws IOException, InterruptedException {
        String heads = git("ls-remote", "--heads", "origin") + "\n";
        if (heads.contains("refs/heads/main\n")) return "main";
        return heads.contains("refs/heads/master\n") ? "master" : null;
    }

    private String git(String... args) throws IOException, InterruptedException {
        return run(dir, args);
    }

    private static String run(File where, String... args) throws IOException, InterruptedException {
        List<String> cmd = new ArrayList<>();
        cmd.add("git");
        cmd.addAll(List.of(args));
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(where).redirectErrorStream(true);
        pb.environment().put("GIT_TERMINAL_PROMPT", "0"); // fail instead of hanging on a password prompt
        Process p = pb.start();
        p.getOutputStream().close();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        if (p.waitFor() != 0) throw new IOException("git " + args[0] + " failed:\n" + out);
        return out;
    }
}
