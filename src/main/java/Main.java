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
                        System.out.println("cd: " + dir + ": No such file or directory");
                    }
                }

                // ---------------- TYPE ----------------
                else if (command.equals("type")) {

                    if (cmdParts.size() < 2) continue;

                    String cmd = cmdParts.get(1);

                    if (cmd.equals("echo") || cmd.equals("exit")
                            || cmd.equals("type") || cmd.equals("pwd")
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

                // ---------------- EXTERNAL COMMANDS ----------------
                else {

                    String exec = findExecutable(command);

                    if (exec == null) {
                        System.out.println(input + ": command not found");
                        continue;
                    }

                    List<String> execCmd = new ArrayList<>();
                    execCmd.add(exec);
                    execCmd.addAll(cmdParts.subList(1, cmdParts.size()));

                    ProcessBuilder pb = new ProcessBuilder(execCmd);
                    pb.directory(currentDirectory.toFile());

                    Process process = pb.start();

                    // ---------------- STDOUT ----------------
                    BufferedReader outReader =
                            new BufferedReader(
                                    new InputStreamReader(process.getInputStream()));

                    // ---------------- STDERR ----------------
                    BufferedReader errReader =
                            new BufferedReader(
                                    new InputStreamReader(process.getErrorStream()));

                    StringBuilder sb = new StringBuilder();
                    String line;

                    // capture stdout
                    while ((line = outReader.readLine()) != null) {
                        sb.append(line).append("\n");
                    }

                    // print stderr immediately (IMPORTANT FIX)
                    while ((line = errReader.readLine()) != null) {
                        System.out.println(line);
                    }

                    process.waitFor();

                    output = sb.length() > 0
                            ? sb.toString().stripTrailing()
                            : null;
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

    // ---------------- PARSER (FULL QUOTES + BACKSLASH) ----------------
    private static List<String> parseArguments(String input) {

        List<String> args = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingle = false;
        boolean inDouble = false;

        for (int i = 0; i < input.length(); i++) {

            char c = input.charAt(i);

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

            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
                continue;
            }

            if (c == '"' && !inSingle) {
                inDouble = !inDouble;
                continue;
            }

            if (Character.isWhitespace(c) && !inSingle && !inDouble) {

                if (current.length() > 0) {
                    args.add(current.toString());
                    current.setLength(0);
                }

            } else {
                current.append(c);
            }
        }

        if (current.length() > 0) args.add(current.toString());

        return args;
    }
}
