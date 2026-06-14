import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Main {

    private static Path currentDirectory =
            Paths.get(System.getProperty("user.dir")).toAbsolutePath().normalize();

    public static void main(String[] args) throws Exception {

        Scanner scanner = new Scanner(System.in);

        while (true) {

            System.out.print("$ ");
            String input;

            if (!scanner.hasNextLine()) break;
            input = scanner.nextLine();

            List<String> parts = parse(input);

            if (parts.isEmpty()) continue;

            String cmd = parts.get(0);

            // exit
            if (cmd.equals("exit")) {
                return;
            }

            // echo
            if (cmd.equals("echo")) {
                handleEcho(parts, null);
                continue;
            }

            // pwd
            if (cmd.equals("pwd")) {
                System.out.println(currentDirectory);
                continue;
            }

            // cd
            if (cmd.equals("cd")) {
                handleCd(parts);
                continue;
            }

            // type
            if (cmd.equals("type")) {
                handleType(parts);
                continue;
            }

            // external command
            runExternal(parts);
        }
    }

    // ---------------- CD ----------------
    static void handleCd(List<String> parts) {
        if (parts.size() < 2) return;

        String dir = parts.get(1);
        Path target;

        if (dir.equals("~")) {
            target = Paths.get(System.getenv("HOME"));
        } else if (Paths.get(dir).isAbsolute()) {
            target = Paths.get(dir);
        } else {
            target = currentDirectory.resolve(dir);
        }

        target = target.normalize();

        if (Files.exists(target) && Files.isDirectory(target)) {
            currentDirectory = target;
        } else {
            System.out.println("cd: " + dir + ": No such file or directory");
        }
    }

    // ---------------- TYPE ----------------
    static void handleType(List<String> parts) {

        if (parts.size() < 2) return;

        String name = parts.get(1);

        Set<String> builtins = Set.of("echo", "exit", "type", "pwd", "cd");

        if (builtins.contains(name)) {
            System.out.println(name + " is a shell builtin");
            return;
        }

        String path = findExe(name);

        if (path != null) {
            System.out.println(name + " is " + path);
        } else {
            System.out.println(name + ": not found");
        }
    }

    static String findExe(String cmd) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return null;

        for (String p : pathEnv.split(File.pathSeparator)) {
            Path candidate = Paths.get(p, cmd);
            if (Files.exists(candidate) && Files.isExecutable(candidate)) {
                return candidate.toString();
            }
        }
        return null;
    }

    // ---------------- ECHO ----------------
    static void handleEcho(List<String> parts, BufferedWriter out) throws Exception {

        String output = String.join(" ", parts.subList(1, parts.size()));

        if (out != null) {
            out.write(output);
            out.newLine();
            out.flush();
        } else {
            System.out.println(output);
        }
    }

    // ---------------- EXECUTION ----------------
    static void runExternal(List<String> parts) {

        // redirection handling
        boolean redirect = false;
        String file = null;

        List<String> args = new ArrayList<>();

        for (int i = 0; i < parts.size(); i++) {

            String p = parts.get(i);

            if (p.equals(">") || p.equals("1>")) {
                redirect = true;
                file = parts.get(i + 1);
                break;
            }

            args.add(p);
        }

        String exeName = args.get(0);
        String exePath = findExe(exeName);

        if (exePath == null) {
            System.out.println(String.join(" ", parts) + ": command not found");
            return;
        }

        args.set(0, exePath);

        try {

            ProcessBuilder pb = new ProcessBuilder(args);
            pb.directory(currentDirectory.toFile());

            Process process = pb.start();

            InputStream in = process.getInputStream();
            InputStream err = process.getErrorStream();

            ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
            ByteArrayOutputStream errBytes = new ByteArrayOutputStream();

            in.transferTo(outBytes);
            err.transferTo(errBytes);

            process.waitFor();

            String stdout = outBytes.toString();
            String stderr = errBytes.toString();

            // print stderr always (IMPORTANT)
            if (!stderr.isEmpty()) {
                System.out.print(stderr);
            }

            // redirect stdout if needed
            if (redirect && file != null) {
                Files.writeString(Paths.get(file), stdout);
            } else {
                System.out.print(stdout);
            }

        } catch (Exception e) {
            System.out.println("Error executing command: " + e.getMessage());
        }
    }

    // ---------------- PARSER ----------------
    static List<String> parse(String input) {

        List<String> args = new ArrayList<>();
        StringBuilder cur = new StringBuilder();

        boolean inSingle = false;
        boolean inDouble = false;
        boolean escape = false;

        for (int i = 0; i < input.length(); i++) {

            char c = input.charAt(i);

            // backslash handling
            if (!inSingle && c == '\\' && !escape) {
                escape = true;
                continue;
            }

            if (escape) {
                cur.append(c);
                escape = false;
                continue;
            }

            // quotes
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
                continue;
            }

            if (c == '"' && !inSingle) {
                inDouble = !inDouble;
                continue;
            }

            // whitespace split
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

