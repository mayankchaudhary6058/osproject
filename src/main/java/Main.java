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

            String input;
            try {
                input = sc.nextLine();
            } catch (Exception e) {
                break;
            }

            if (input == null || input.isEmpty()) continue;

            List<String> tokens = tokenize(input);
            if (tokens.isEmpty()) continue;

            // -------- REDIRECTION PARSING ----------
            List<String> cmdTokens = new ArrayList<>();
            String outputFile = null;
            boolean redirect = false;

            for (int i = 0; i < tokens.size(); i++) {
                String t = tokens.get(i);

                if ((t.equals(">") || t.equals("1>")) && i + 1 < tokens.size()) {
                    outputFile = tokens.get(i + 1);
                    redirect = true;
                    i++;
                } else {
                    cmdTokens.add(t);
                }
            }

            if (cmdTokens.isEmpty()) continue;

            String cmd = cmdTokens.get(0);
            List<String> argsList = cmdTokens.subList(1, cmdTokens.size());

            ByteArrayOutputStream outBuf = new ByteArrayOutputStream();
            ByteArrayOutputStream errBuf = new ByteArrayOutputStream();

            int exitCode = runCommand(cmd, argsList, outBuf, errBuf);

            String stdout = outBuf.toString();
            String stderr = errBuf.toString();

            // -------- PRINT STDERR ALWAYS ----------
            if (!stderr.isEmpty()) {
                System.out.print(stderr);
            }

            // -------- REDIRECTION ----------
            if (redirect && outputFile != null) {
                try {
                    Files.createDirectories(Paths.get(outputFile).getParent());
                    Files.writeString(Paths.get(outputFile), stdout);
                } catch (Exception ignored) {}
            } else {
                System.out.print(stdout);
            }
        }
    }

    // ================= EXECUTION =================

    private static int runCommand(String cmd, List<String> args,
                                  OutputStream out,
                                  OutputStream err) {

        try {
            if (cmd.equals("echo")) {
                String s = String.join(" ", args);
                out.write((s + "\n").getBytes());
                return 0;
            }

            if (cmd.equals("pwd")) {
                out.write((currentDir + "\n").getBytes());
                return 0;
            }

            if (cmd.equals("cd")) {
                String path = args.isEmpty() ? "" : args.get(0);

                Path target;

                if (path.equals("~")) {
                    target = Paths.get(System.getenv("HOME"));
                } else if (Paths.get(path).isAbsolute()) {
                    target = Paths.get(path);
                } else {
                    target = currentDir.resolve(path);
                }

                target = target.normalize();

                if (Files.exists(target) && Files.isDirectory(target)) {
                    currentDir = target;
                } else {
                    err.write(("cd: " + path + ": No such file or directory\n").getBytes());
                }
                return 0;
            }

            if (cmd.equals("type")) {
                String b = args.get(0);
                Set<String> builtins = Set.of("echo", "exit", "pwd", "type", "cd");
                if (builtins.contains(b)) {
                    out.write((b + " is a shell builtin\n").getBytes());
                } else {
                    String exe = findExe(b);
                    if (exe != null) {
                        out.write((b + " is " + exe + "\n").getBytes());
                    } else {
                        out.write((b + ": not found\n").getBytes());
                    }
                }
                return 0;
            }

            // -------- EXTERNAL COMMAND ----------
            String exePath = findExe(cmd);
            if (exePath == null) {
                err.write((cmd + ": command not found\n").getBytes());
                return 1;
            }

            List<String> processArgs = new ArrayList<>();
            processArgs.add(exePath);
            processArgs.addAll(args);

            ProcessBuilder pb = new ProcessBuilder(processArgs);
            pb.directory(currentDir.toFile());

            Process p = pb.start();

            byte[] stdoutBytes = p.getInputStream().readAllBytes();
            byte[] stderrBytes = p.getErrorStream().readAllBytes();

            out.write(stdoutBytes);
            err.write(stderrBytes);

            p.waitFor();

            return p.exitValue();

        } catch (Exception e) {
            try {
                err.write(("Error executing command\n").getBytes());
            } catch (Exception ignored) {}
            return 1;
        }
    }

    // ================= PATH SEARCH =================

    private static String findExe(String cmd) {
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

    // ================= TOKENIZER =================

    private static List<String> tokenize(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder cur = new StringBuilder();

        boolean single = false;
        boolean doubleQ = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            // single quotes
            if (c == '\'' && !doubleQ) {
                single = !single;
                continue;
            }

            // double quotes
            if (c == '"' && !single) {
                doubleQ = !doubleQ;
                continue;
            }

            // backslash outside quotes
            if (!single && !doubleQ && c == '\\' && i + 1 < input.length()) {
                cur.append(input.charAt(++i));
                continue;
            }

            // whitespace split
            if (!single && !doubleQ && Character.isWhitespace(c)) {
                if (cur.length() > 0) {
                    tokens.add(cur.toString());
                    cur.setLength(0);
                }
            } else {
                cur.append(c);
            }
        }

        if (cur.length() > 0) tokens.add(cur.toString());

        return tokens;
    }
}
