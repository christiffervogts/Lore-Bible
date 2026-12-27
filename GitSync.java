import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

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
        // Two people adding lines to the same list keep both.
        java.nio.file.Files.writeString(new File(dir, ".gitattributes").toPath(), "*.tsv merge=union\n");
        git("add", "-A");
        if (!git("status", "--porcelain").isEmpty()) git("commit", "-m", "Update lore");
        String branch = remoteBranch();
        if (branch != null) {
            try {
                git("pull", "--rebase", "origin", branch);
            } catch (IOException e) {
                try { git("rebase", "--abort"); } catch (IOException ignored) { }
                throw e;
            }
        }
        return "Up to date";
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
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        if (p.waitFor() != 0) throw new IOException("git " + args[0] + " failed:\n" + out);
        return out;
    }
}
