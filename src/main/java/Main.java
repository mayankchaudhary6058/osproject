kimport java.io.*;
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

            // ---------------- REDIRECTION PARSE ----------------
            List<String> cmdParts = new ArrayList<>();
            String outputFile = null;

            for (int i = 0; i < parts.size(); i++) {

                if ((parts.get(i).equals(">") || parts.get(i).equals("1>"))
                        && i + 1 < parts.size()) {

                    outputFile = parts.get(i + 1);
                    break;
                }

                cmdParts.add(parts.get(i));
            }

            String command = cmdParts.get(0);
            String output = null;

            try {

                // ---------------- EXIT ----------------
                if (command.equals("exit")) {
                    System.exit(0);
                }

                // ---------------- ECHO ----------------
                else if (command.equals("echo")) {
                    output = String.join(" ", cmdParts.subList(1, cmdParts.size()));
                }

                // ---------------- PWD ----------------
                else if (command.equals("pwd")) {
                    output = currentDirectory.toString();
                }

                // ---------------- CD ----------------
                else if (command.equals("cd")) {

                    String dir = cmdParts.size() > 1 ? cmdParts.get(1) : "";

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
                        output = "cd: " + dir + ": No such file or directory";
                    }
                }

                // ---------------- TYPE ----------------
                else if (command.equals("type")) {

                    if (cmdParts.size() < 2) continue;

                    String cmd = cmdParts.get(1);

                    if (cmd.equals("echo")
                            || cmd.equals("exit")
                            || cmd.equals("type")
                            || cmd.equals("pwd")
                            || cmd.equals("cd")) {

                        output = cmd + " is a shell builtin";

                    } else {

                        String exec = findExecutable(cmd);

                        if (exec != null) {
                            output = cmd + " is " + exec;
                        } else {
                            output = cmd + ": not found";
                        }
                    }
                }

                // ---------------- EXTERNAL COMMAND ----------------
                else {

                    String exec = findExecutable(command);

                    if (exec != null) {

                        List<String> execCmd = new ArrayList<>();
                        execCmd.add(exec);
                        execCmd.addAll(cmdParts.subList(1, cmdParts.size()));

                        ProcessBuilder pb = new ProcessBuilder(execCmd);
                        pb.directory(currentDirectory.toFile());

                        Process p = pb.start();

                        BufferedReader reader =
                                new BufferedReader(
                                        new InputStreamReader(p.getInputStream()));

                        StringBuilder sb = new StringBuilder();
                        String line;

                        while ((line = reader.readLine()) != null) {
                            sb.append(line).append("\n");
                        }

                        p.waitFor();

                        output = sb.toString().stripTrailing();
                    }

                    else {
                        output = input + ": command not found";
                    }
                }

                // ---------------- OUTPUT HANDLING ----------------
                if (output != null) {

                    if (outputFile != null) {
                        Files.writeString(Paths.get(outputFile), output);
                    } else {
                        System.out.println(output);
                    }
                }

            } catch (Exception e) {
                System.out.println("error: " + e.getMessage());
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
