import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;

/** Everyone on the team, from PEOPLE.csv in the repo, such as: bob, jo, jane, hans */
class People {
    static List<String> split(String s) {
        return Arrays.stream(s.split("[,\r\n]")).map(x -> x.replace("\uFEFF", "").trim())
                .filter(x -> !x.isEmpty()).distinct().toList();
    }

    static List<String> read(File repo) {
        try {
            List<String> names = split(Files.readString(new File(repo, "PEOPLE.csv").toPath()));
            if (!names.isEmpty()) return names;
        } catch (IOException ignored) { }
        return List.of("Creator1", "Creator2");
    }
}
