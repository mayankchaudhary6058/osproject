import java.io.*;
import java.nio.file.*;

public class Main {
    public static void main(String[] args) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        Path currentDir = Path.of(System.getProperty("user.home")).toAbsolutePath().normalize();
        String line;

        while ((line = reader.readLine()) != null) {
            line = line.trim();

            if (line.equals("exit 0")) {
                System.exit(0);

            } else if (line.startsWith("cd ")) {
                String arg = line.substring(3).trim();

                // Handle ~ (home directory)
                if (arg.equals("~") || arg.startsWith("~/")) {
                    String home = System.getProperty("user.home");
                    arg = arg.equals("~") ? home : home + arg.substring(1);
                }

                // Resolve absolute OR relative path against currentDir
                Path newPath = currentDir.resolve(arg).normalize();

                if (Files.isDirectory(newPath)) {
                    currentDir = newPath;
                } else {
                    System.err.println("cd: " + arg + ": No such file or directory");
                }

            } else if (line.equals("pwd")) {
                System.out.println(currentDir);

            } else if (!line.isEmpty()) {
                // Handle other commands (echo, type, etc.) if needed
                System.err.println(line.split(" ")[0] + ": command not found");
            }
        }
    }
}
