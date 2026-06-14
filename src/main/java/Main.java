import java.io.*;
import java.nio.file.*;

public class Main {
    public static void main(String[] args) throws IOException {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        Path currentDir = Path.of(System.getProperty("user.home")).toAbsolutePath().normalize();

        // ✅ All builtins your shell supports
        java.util.Set<String> builtins = new java.util.Set.of("echo", "exit", "type", "pwd", "cd");

        String line;
        while (true) {
            System.out.print("$ ");
            System.out.flush();

            line = reader.readLine();
            if (line == null) break;
            line = line.trim();

            if (line.equals("exit 0")) {
                System.exit(0);

            } else if (line.startsWith("type ")) {
                String arg = line.substring(5).trim();
                if (builtins.contains(arg)) {
                    System.out.println(arg + " is a shell builtin");
                } else {
                    // Search PATH for the command
                    String pathEnv = System.getenv("PATH");
                    boolean found = false;
                    if (pathEnv != null) {
                        for (String dir : pathEnv.split(":")) {
                            Path candidate = Path.of(dir, arg);
                            if (Files.isExecutable(candidate)) {
                                System.out.println(arg + " is " + candidate);
                                found = true;
                                break;
                            }
                        }
                    }
                    if (!found) {
                        System.out.println(arg + ": not found");
                    }
                }

            } else if (line.startsWith("cd ")) {
                String arg = line.substring(3).trim();

                if (arg.equals("~") || arg.startsWith("~/")) {
                    String home = System.getProperty("user.home");
                    arg = arg.equals("~") ? home : home + arg.substring(1);
                }

                Path newPath = currentDir.resolve(arg).normalize();
                if (Files.isDirectory(newPath)) {
                    currentDir = newPath;
                } else {
                    System.out.println("cd: " + arg + ": No such file or directory");
                }

            } else if (line.equals("pwd")) {
                System.out.println(currentDir);

            } else if (line.startsWith("echo ")) {
                System.out.println(line.substring(5));

            } else if (!line.isEmpty()) {
                // Try running as external command
                String[] parts = line.split(" ");
                String cmdName = parts[0];
                String pathEnv = System.getenv("PATH");
                boolean found = false;
                if (pathEnv != null) {
                    for (String dir : pathEnv.split(":")) {
                        Path candidate = Path.of(dir, cmdName);
                        if (Files.isExecutable(candidate)) {
                            ProcessBuilder pb = new ProcessBuilder(parts);
                            pb.inheritIO();
                            pb.start().waitFor();
                            found = true;
                            break;
                        }
                    }
                }
                if (!found) {
                    System.out.println(cmdName + ": command not found");
                }
            }
        }
    }
}
