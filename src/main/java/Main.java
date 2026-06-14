import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Main {

    private static Path currentDir =
            Paths.get(System.getProperty("user.dir")).toAbsolutePath().normalize();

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

            // EXIT
            if (cmd.equals("exit")) {
                return;
            }

            // CD
            else if (cmd.equals("cd")) {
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
            }

            // PWD
            else if (cmd.equals("pwd")) {
                System.out.println(currentDir);
            }

            // TYPE
            else if (cmd.equals("type")) {
                if (argsList.isEmpty()) continue;

                String name = argsList.get(0);

                if (Set.of("echo", "exit", "pwd", "type", "cd").contains(name)) {
                    System.out.println(name + " is a shell builtin");
                } else {
                    String path = findExecutable(name);
                    if (path != null) {
                        System.out.println(name + " is " + path);
                    } else {
                        System.out.println(name + ": not found");
                    }
                }
            }

            // ECHO
            else if (cmd.equals("echo")) {
                System.out.println(String.join(" ", argsList));
            }

            // EXTERNAL COMMAND
            else {
                String exePath = findExecutable(cmd);

                if (exePath == null) {
                    System.out.println(cmd + ": command not found");
                    continue;
                }

                List<String> command = new ArrayList<>();
                command.add(exePath);
                command.addAll(argsList);

                boolean redirect = false;
                String file = null;

                for (int i = 0; i < command.size(); i++) {
                    if (command.get(i).equals(">") || command.get(i).equals("1>")) {
                        redirect = true;
                        if (i + 1 < command.size()) {
                            file = command.get(i + 1);
                        }
                        command = command.subList(0, i);
                        break;
                    }
                }

                try {
                    ProcessBuilder pb = new ProcessBuilder(command);
                    pb.directory(currentDir.toFile());

                    if (redirect && file != null) {
                        File out = new File(file);
                        out.getParentFile().mkdirs();

                        pb.redirectOutput(out);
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
    }

    // ---------- PATH ----------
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

    // ---------- TOKENIZER (FULL QUOTES + BACKSLASH SUPPORT) ----------
    private static List<String> tokenize(String input) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();

        boolean single = false;
        boolean doubleQ = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            // single quote
            if (c == '\'' && !doubleQ) {
                single = !single;
                continue;
            }

            // double quote
            if (c == '"' && !single) {
                doubleQ = !doubleQ;
                continue;
            }

            // BACKSLASH OUTSIDE QUOTES
            if (!single && !doubleQ && c == '\\') {
                if (i + 1 < input.length()) {
                    cur.append(input.charAt(++i));
                }
                continue;
            }

            // BACKSLASH INSIDE DOUBLE QUOTES
            if (doubleQ && c == '\\') {
                if (i + 1 < input.length()) {
                    char next = input.charAt(i + 1);
                    if (next == '"' || next == '\\' || next == '$' || next == '`' || next == '\n') {
                        cur.append(next);
                        i++;
                        continue;
                    }
                }
                cur.append(c);
                continue;
            }

            // whitespace split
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
