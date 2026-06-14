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

            if (!sc.hasNextLine()) break;

            String input = sc.nextLine();
            List<String> parts = parse(input);

            if (parts.isEmpty()) continue;

            String cmd = parts.get(0);

            if (cmd.equals("exit")) return;

            if (cmd.equals("pwd")) {
                System.out.println(currentDir);
                continue;
            }

            if (cmd.equals("cd")) {
                cd(parts);
                continue;
            }

            if (cmd.equals("echo")) {
                System.out.println(String.join(" ", parts.subList(1, parts.size())));
                continue;
            }

            if (cmd.equals("type")) {
                type(parts);
                continue;
            }

            runExternal(parts);
        }
    }

    // ---------------- CD ----------------
    static void cd(List<String> parts) {

        if (parts.size() < 2) return;

        String dir = parts.get(1);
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

    // ---------------- TYPE ----------------
    static void type(List<String> parts) {

        String name = parts.get(1);

        Set<String> builtins = Set.of("echo", "exit", "type", "pwd", "cd");

        if (builtins.contains(name)) {
            System.out.println(name + " is a shell builtin");
            return;
        }

        String exe = findExe(name);

        if (exe != null) {
            System.out.println(name + " is " + exe);
        } else {
            System.out.println(name + ": not found");
        }
    }

    static String findExe(String cmd) {

        String path = System.getenv("PATH");
        if (path == null) return null;

        for (String p : path.split(File.pathSeparator)) {
            Path c = Paths.get(p, cmd);
            if (Files.exists(c) && Files.isExecutable(c)) {
                return c.toString();
            }
        }
        return null;
    }

    // ---------------- EXECUTION + REDIRECTION FIX ----------------
    static void runExternal(List<String> parts) {

        List<String> cmd = new ArrayList<>();
        String outFile = null;

        for (int i = 0; i < parts.size(); i++) {

            String p = parts.get(i);

            if (p.equals(">") || p.equals("1>")) {
                if (i + 1 < parts.size()) {
                    outFile = parts.get(i + 1);
                    i++;
                }
                continue;
            }

            cmd.add(p);
        }

        String exe = cmd.get(0);
        String path = findExe(exe);

        if (path == null) {
            System.out.println(String.join(" ", parts) + ": command not found");
            return;
        }

        cmd.set(0, path);

        try {

            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.directory(currentDir.toFile());

            Process process = pb.start();

            String stdout = new String(process.getInputStream().readAllBytes());
            String stderr = new String(process.getErrorStream().readAllBytes());

            process.waitFor();

            // ALWAYS print stderr
            if (!stderr.isEmpty()) {
                System.out.print(stderr);
            }

            // IMPORTANT RULE:
            // stdout either goes to file OR terminal — NEVER both
            if (outFile != null) {
                Files.writeString(Paths.get(outFile), stdout);
            } else {
                System.out.print(stdout);
            }

        } catch (Exception e) {
            System.out.println("Error executing command: " + e.getMessage());
        }
    }

    // ---------------- PARSER (quotes + escape safe) ----------------
    static List<String> parse(String input) {

        List<String> args = new ArrayList<>();
        StringBuilder cur = new StringBuilder();

        boolean inSingle = false;
        boolean inDouble = false;
        boolean escape = false;

        for (int i = 0; i < input.length(); i++) {

            char c = input.charAt(i);

            if (!inSingle && c == '\\' && !escape) {
                escape = true;
                continue;
            }

            if (escape) {
                cur.append(c);
                escape = false;
                continue;
            }

            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
                continue;
            }

            if (c == '"' && !inSingle) {
                inDouble = !inDouble;
                continue;
            }

            if (Character.isWhitespace(c) && !inSingle && !inDouble) {
                if (cur.length() > 0) {
                    args.add(cur.toString());
                    cur.setLength(0);
                }
            } else {
                cur.append(c);
            }
        }

        if (cur.length() > 0) args.add(cur.toString());

        return args;
    }
}

