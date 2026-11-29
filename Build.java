import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Builds and runs the project with only the JDK (17 or newer).
 *
 *   java Build.java run          start the application on port 8080
 *   java Build.java run 9090     start it on another port
 *   java Build.java test         run the tests
 */
public class Build {
    public static void main(String[] args) throws Exception {
        String command = args.length > 0 ? args[0] : "run";
        if (!command.equals("run") && !command.equals("test")) {
            System.err.println("Usage: java Build.java run [port]   or   java Build.java test");
            System.exit(1);
        }
        if (!Files.isDirectory(Path.of("src/main/java"))) {
            System.err.println("Run this command inside the project folder (the one that contains Build.java).");
            System.exit(1);
        }
        Path out = Path.of("out");
        delete(out);
        compile(out, command.equals("test") ? List.of("src/main/java", "src/test/java") : List.of("src/main/java"));

        List<String> run = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", out.toString()));
        if (command.equals("test")) {
            run.add("com.aadesh.ems.TestRunner");
        } else {
            run.add("com.aadesh.ems.App");
            if (args.length > 1) {
                run.add(args[1]);
            }
        }
        Process process = new ProcessBuilder(run).inheritIO().start();
        Runtime.getRuntime().addShutdownHook(new Thread(process::destroy));
        System.exit(process.waitFor());
    }

    private static void compile(Path out, List<String> sourceFolders) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            System.err.println("No Java compiler found. Install a JDK (17 or newer), not only a JRE.");
            System.exit(1);
        }
        List<String> arguments = new ArrayList<>(List.of("--release", "17", "-encoding", "UTF-8", "-d", out.toString()));
        for (String folder : sourceFolders) {
            try (Stream<Path> files = Files.walk(Path.of(folder.replace('/', File.separatorChar)))) {
                files.filter(p -> p.toString().endsWith(".java")).forEach(p -> arguments.add(p.toString()));
            }
        }
        if (compiler.run(null, null, null, arguments.toArray(String[]::new)) != 0) {
            System.exit(1);
        }
    }

    private static void delete(Path folder) throws IOException {
        if (Files.exists(folder)) {
            try (Stream<Path> files = Files.walk(folder)) {
                for (Path p : files.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(p);
                }
            }
        }
    }
}
