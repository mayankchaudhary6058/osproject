import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Main {

    private static Path currentDirectory =
            Paths.get(System.getProperty("user.dir"))
                    .toAbsolutePath()
                    .normalize();

    public static void main(String[] args) throws Exception {

        Scanner scanner = new Scanner(System.in);

        while (true) {

            System.out.print("$ ");
            String input = scanner.nextLine();

            List<String> parts = parseArguments(input);

            if (parts.isEmpty()) continue;

            // ---------------- REDIRECTION CHECK ----------------
            List<String> commandParts = new ArrayList<>();
            String outputFile = null;

            for (int i = 0; i < parts.size(); i++) {

                if ((parts.get(i).equals(">") || parts.get(i).equals("1>"))
                        && i + 1 < parts.size()) {

                    outputFile = parts.get(i + 1);
                    break;
                }

                commandParts.add(parts.get(i));
            }

            String command = commandParts.get(0);

            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            PrintStream originalOut = System.out;

            PrintStream fileOut = null;

            if (outputFile != null) {
                fileOut = new PrintStream(new FileOutputStream(outputFile));
                System.setOut(fileOut);
            }

            try {

                // ---------------- EXIT ----------------
                if (command.equals("exit")) {
                    if (fileOut != null) fileOut.close();
                    System.exit(0);
                }

                // ---------------- ECHO ----------------
                else if (command.equals("echo")) {
                    System.out.println(
                            String.join(" ", commandParts.subList(1, commandParts.size()))
                    );
                }

                // ---------------- PWD ----------------
                else if (command.equals("pwd")) {
                    System.out.println(currentDirectory);
                }

                // ---------------- CD ----------------
                else if (command.equals("cd")) {

                    String dir = commandParts.size() > 1 ? commandParts.get(1) : "";

                    Path target;

                    if (dir.equals("~")) {
                        String home = System.getenv("HOME");
                        if (home == null) home = System.getProperty("user.home");
                        target = Paths.get(home);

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
                else if (command.equals("type")) {

                    if (commandParts.size() < 2) continue;

                    String cmd = commandParts.get(1);

                    if (cmd.equals("echo")
                            || cmd.equals("exit")
                            || cmd.equals("type")
                            || cmd.equals("pwd")
                            || cmd.equals("cd")) {

                        System.out.println(cmd + " is a shell builtin");

                    } else {

                        String exec = findExecutable(cmd);

                        if (exec != null) {
                            System.out.println(cmd + " is " + exec);
                        } else {
                            System.out.println(cmd + ": not found");
                        }
                    }
                }

                // ---------------- EXTERNAL COMMAND ----------------
                else {

                    String exec = findExecutable(command);

                    if (exec != null) {

                        List<String> execCmd = new ArrayList<>();
                        execCmd.add(exec);
                        execCmd.addAll(commandParts.subList(1, commandParts.size()));

                        ProcessBuilder pb = new ProcessBuilder(execCmd);
                        pb.directory(currentDirectory.toFile());
                        pb.environment().put("PATH", System.getenv("PATH"));
                        pb.inheritIO();

                        Process p = pb.start();
                        p.waitFor();

                    } else {
                        System.out.println(input + ": command not found");
                    }
                }

            } finally {
                if (fileOut != null) {
                    fileOut.close();
                    System.setOut(originalOut);
                }
            }
        }
    }

    // ---------------- EXEC FINDER ----------------
    private static String findExecutable(String command) {

        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return null;

        for (String dir : pathEnv.split(File.pathSeparator)) {

            Path candidate = Paths.get(dir, command);

            if (Files.exists(candidate)
                    && Files.isExecutable(candidate)
                    && !Files.isDirectory(candidate)) {
                return candidate.toString();
            }
        }

        return null;
    }

    // ---------------- PARSER (QUOTES + BACKSLASH FULL) ----------------
    private static List<String> parseArguments(String input) {

        List<String> args = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingle = false;
        boolean inDouble = false;

        for (int i = 0; i < input.length(); i++) {

            char c = input.charAt(i);

            // BACKSLASH
            if (c == '\\') {

                if (inSingle) {
                    current.append('\\');
                    continue;
                }

                if (inDouble) {

                    if (i + 1 < input.length()) {
                        char n = input.charAt(i + 1);

                        if (n == '"' || n == '\\' || n == '$' || n == '`' || n == '\n') {
                            current.append(n);
                            i++;
                            continue;
                        }
                    }

                    current.append('\\');
                    continue;
                }

                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                }

                continue;
            }

            // SINGLE QUOTES
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
                continue;
            }

            // DOUBLE QUOTES
            if (c == '"' && !inSingle) {
                inDouble = !inDouble;
                continue;
            }

            // SPLIT
            if (Character.isWhitespace(c) && !inSingle && !inDouble) {

                if (current.length() > 0) {
                    args.add(current.toString());
                    current.setLength(0);
                }

            } else {
                current.append(c);
            }
        }

        if (current.length() > 0) {
            args.add(current.toString());
        }

        return args;
    }
}
