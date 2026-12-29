import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import javax.lang.model.SourceVersion;
import javax.tools.ToolProvider;

/**
 * From the repository root, with JDK 17:
 *   java "-Dfile.encoding=UTF-8" dev/RuleCheck.java
 *   java "-Dfile.encoding=UTF-8" dev/RuleCheck.java --suite exploration cn.crownatlas.exploration.ExplorationCheck
 * A suite executes local Java code. Review its sources before running it.
 */
public class RuleCheck {
    private static final Path TABLE = Path.of("dev", "fixtures", "return-v1.tsv");
    private static final String HEADER = "id\trouteTicks\trestTicks\tbudgetTicks";

    public static void main(String[] args) throws IOException, InterruptedException {
        try {
            checkTable();
            if (args.length == 0) return;
            if (args.length != 3 || !args[0].equals("--suite")) {
                throw new IllegalArgumentException("Expected --suite <package> <fully-qualified test class>");
            }
            int status = runSuite(args[1], args[2]);
            if (status != 0) System.exit(status);
        } catch (IllegalArgumentException ex) {
            System.err.println("RuleCheck: " + ex.getMessage());
            System.exit(1);
        }
    }

    // Independent check of the published examples. No game classes are loaded.
    private static void checkTable() throws IOException {
        var ids = new HashSet<String>();
        int number = 0;
        boolean header = false;
        for (String line : Files.readAllLines(TABLE)) {
            number++;
            if (number == 1 && line.startsWith("\uFEFF")) line = line.substring(1);
            if (line.isBlank() || line.stripLeading().startsWith("#")) continue;
            String where = TABLE + ":" + number + ": ";
            if (!header) {
                if (!line.equals(HEADER)) throw new IllegalArgumentException(where + "expected " + HEADER);
                header = true;
                continue;
            }
            String[] fields = line.split("\t", -1);
            if (fields.length != 4 || fields[0].isBlank() || !ids.add(fields[0].strip())) {
                throw new IllegalArgumentException(where + "expected four fields and a unique, nonempty id");
            }
            for (int i = 1; i < fields.length; i++) {
                if (!fields[i].matches("[0-9]{1,10}") || Long.parseLong(fields[i]) > 1_000_000_000L) {
                    throw new IllegalArgumentException(where + "invalid tick value in column " + (i + 1));
                }
            }
            long route = Long.parseLong(fields[1]);
            long expected = route + Math.max(12_000L, (route + 1) / 2) + Long.parseLong(fields[2]);
            if (Long.parseLong(fields[3]) != expected) {
                throw new IllegalArgumentException(where + fields[0] + " expected " + expected + ", got " + fields[3]);
            }
        }
        if (ids.isEmpty()) throw new IllegalArgumentException(TABLE + ": no examples");
        System.out.println("return-v1: " + ids.size() + " examples OK");
    }

    private static boolean simpleName(String part) {
        return SourceVersion.isName(part, SourceVersion.RELEASE_17) && !part.contains(".") && !part.contains("$");
    }

    private static int runSuite(String suite, String main) throws IOException, InterruptedException {
        String prefix = "cn.crownatlas." + suite + ".";
        if (!simpleName(suite) || !main.startsWith(prefix) || !simpleName(main.substring(prefix.length()))) {
            throw new IllegalArgumentException("Use one package name and its matching top-level test class");
        }
        Path root = Path.of("").toRealPath();
        Path temp = Files.createDirectories(root.resolve(".localbuild"));
        if (!temp.toRealPath().equals(temp)) throw new IllegalArgumentException("Unexpected .localbuild link");
        Path output = Files.createTempDirectory(temp, "rule-check-");
        String cp = output.toString();
        if (cp.indexOf(java.io.File.pathSeparatorChar) >= 0) {
            throw new IllegalArgumentException("The repository path contains a classpath separator");
        }
        Path pkg = Path.of("cn", "crownatlas", suite);
        Path testFile = pkg.resolve(main.substring(prefix.length()) + ".java");
        Path testClass = output.resolve(pkg).resolve(main.substring(prefix.length()) + ".class");
        for (String side : List.of("main", "test")) {
            Path base = root.resolve(Path.of("src", side, "java"));
            Path dir = base.resolve(pkg);
            if (!dir.toRealPath().equals(dir)) throw new IllegalArgumentException("Unexpected source link: " + dir);
            var flags = new ArrayList<>(List.of("--release", "17", "-proc:none", "-encoding", "UTF-8",
                    "-classpath", cp, "-sourcepath", cp, "-d", cp));
            try (var paths = Files.walk(dir)) {
                List<Path> sources = paths.filter(p -> p.toString().endsWith(".java"))
                        .filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)).sorted().toList();
                if (sources.isEmpty()) throw new IllegalArgumentException("No Java sources under " + dir);
                if (side.equals("test") && !sources.contains(base.resolve(testFile))) {
                    throw new IllegalArgumentException("Missing test source: " + testFile);
                }
                for (Path file : sources) {
                    if (!file.toRealPath().startsWith(dir)) throw new IllegalArgumentException("Outside suite: " + file);
                    flags.add(file.toString());
                }
            }
            int code = ToolProvider.getSystemJavaCompiler().run(null, null, null, flags.toArray(String[]::new));
            if (code != 0) return code;
            if (Files.exists(testClass) != side.equals("test")) {
                throw new IllegalArgumentException("Test entry must be declared by the test suite: " + main);
            }
        }
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        return new ProcessBuilder(java, "-ea", "-Dfile.encoding=UTF-8", "-cp", cp, main).inheritIO().start().waitFor();
    }
}
