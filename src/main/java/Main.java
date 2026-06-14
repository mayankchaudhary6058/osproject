import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Main {

    private static Path currentDir =
            Paths.get(System.getProperty("user.dir"))
                    .toAbsolutePath()
                    .normalize();

    public static void main(String[] args) throws Exception {

        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            String line;
            try {
                line = sc.nextLine();
            } catch (Exception e) {
                break;
            }

            List<String> tokens = tokenize(line);
            if (tokens.isEmpty()) continue;

            String cmd = tokens.get(0);
            List<String> argsList = tokens.subList(1, tokens.size());

            if (cmd.equals("exit")) {
                return;
            }

            if (cmd.equals("pwd")) {
                System.out.println(currentDir);
                continue;
            }

            if (cmd.equals("cd")) {
                if (argsList.isEmpty()) continue;

                String dir = argsList.get(0);
                Path target;

                if (dir.equals("~")) {
                    target = Paths.get(System.getenv("HOME"));
                } else if (Paths.get(dir).isAbsolute()) {
                    target = Paths.get(dir);
                } else {
                    target = currentDir.resolve(dir);
                }

                target = target.normalize();

                if (Files.exists(target) && Files.isDirectory(target)) {
                    currentDir = target;
                } else {
                    System.out.println("cd: " + dir + ": No such file or directory");
                }
                continue;
            }

            if (cmd.equals("echo")) {
                System.out.println(String.join(" ", argsList));
                continue;
            }

            if (cmd.equals("type")) {
                if (argsList.isEmpty()) continue;

                String name = argsList.get(0);

                if (Set.of("echo", "exit", "pwd", "type", "cd").contains(name)) {
                    System.out.println(name + " is a shell builtin");
                } else {
                    String p = findExecutable(name);
                    if (p != null) {
                        System.out.println(name + " is " + p);
                    } else {
                        System.out.println(name + ": not found");
                    }
                }
                continue;
            }

            // =========================
            // EXTERNAL COMMAND + FIXED REDIRECTION
            // =========================

            String exePath = findExecutable(cmd);

            if (exePath == null) {
                System.out.println(cmd + ": command not found");
                continue;
            }

            List<String> command = new ArrayList<>();
            command.add(exePath);

            String outputFile = null;

            for (int i = 0; i < argsList.size(); i++) {
                String a = argsList.get(i);

                if (a.equals(">") || a.equals("1>")) {
                    if (i + 1 < argsList.size()) {
                        outputFile = argsList.get(i + 1);
                    }
                    break;
                }

                command.add(a);
            }

            try {
                ProcessBuilder pb = new ProcessBuilder(command);
                pb.directory(currentDir.toFile());

                if (outputFile != null) {
                    File f = new File(outputFile);

                    if (f.getParentFile() != null) {
                        f.getParentFile().mkdirs();
                    }

                    pb.redirectOutput(f);
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                } else {
                    pb.inheritIO();
                }

                Process p = pb.start();
                p.waitFor();

            } catch (Exception e) {
                System.out.println("Error executing command: " + e.getMessage());
            }
        }
    }

    // =========================
    // EXECUTABLE SEARCH
    // =========================
    private static String findExecutable(String cmd) {
        String path = System.getenv("PATH");
        if (path == null) return null;

        for (String dir : path.split(File.pathSeparator)) {
            Path p = Paths.get(dir, cmd);
            if (Files.exists(p) && Files.isExecutable(p)) {
                return p.toString();
            }
        }
        return null;
    }

    // =========================
    // TOKENIZER (QUOTES + BACKSLASH)
    // =========================
    private static List<String> tokenize(String input) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();

        boolean single = false;
        boolean doubleQ = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (c == '\'' && !doubleQ) {
                single = !single;
                continue;
            }

            if (c == '"' && !single) {
                doubleQ = !doubleQ;
                continue;
            }

            if (!single && !doubleQ && c == '\\') {
                if (i + 1 < input.length()) {
                    cur.append(input.charAt(++i));
                }
                continue;
            }

            if (!single && !doubleQ && Character.isWhitespace(c)) {
                if (cur.length() > 0) {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
                continue;
            }

            cur.append(c);
        }

        if (cur.length() > 0) out.add(cur.toString());

        return out;
    }
}
