import java.util.*;
import java.io.*;
import java.nio.file.*;

public class Main {

    // Built-in commands
    private static final Set<String> BUILTINS = new HashSet<>(Arrays.asList(
        "echo", "exit", "type", "pwd", "cd"
    ));

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            if (!scanner.hasNextLine()) break;

            String line = scanner.nextLine().trim();
            if (line.isEmpty()) continue;

            // Parse the command line, handling quotes and redirection
            ParsedCommand parsed = parseCommand(line);

            if (parsed == null || parsed.args.isEmpty()) continue;

            String cmd = parsed.args.get(0);

            // Determine output stream (file or stdout)
            PrintStream outStream = System.out;
            FileOutputStream fos = null;

            if (parsed.redirectFile != null) {
                try {
                    fos = new FileOutputStream(parsed.redirectFile, false); // overwrite
                    outStream = new PrintStream(fos);
                } catch (IOException e) {
                    System.err.println("Cannot open file: " + parsed.redirectFile);
                    continue;
                }
            }

            try {
                if (cmd.equals("exit")) {
                    int code = 0;
                    if (parsed.args.size() > 1) {
                        try { code = Integer.parseInt(parsed.args.get(1)); } catch (NumberFormatException ignored) {}
                    }
                    System.exit(code);

                } else if (cmd.equals("echo")) {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 1; i < parsed.args.size(); i++) {
                        if (i > 1) sb.append(" ");
                        sb.append(parsed.args.get(i));
                    }
                    outStream.println(sb.toString());
                    outStream.flush();

                } else if (cmd.equals("pwd")) {
                    outStream.println(System.getProperty("user.dir"));
                    outStream.flush();

                } else if (cmd.equals("type")) {
                    if (parsed.args.size() < 2) {
                        outStream.println("type: missing argument");
                    } else {
                        String target = parsed.args.get(1);
                        if (BUILTINS.contains(target)) {
                            outStream.println(target + " is a shell builtin");
                        } else {
                            String found = findInPath(target);
                            if (found != null) {
                                outStream.println(target + " is " + found);
                            } else {
                                // type errors go to stderr
                                System.err.println(target + ": not found");
                            }
                        }
                    }
                    outStream.flush();

                } else if (cmd.equals("cd")) {
                    String dir = parsed.args.size() > 1 ? parsed.args.get(1) : System.getenv("HOME");
                    if (dir == null) dir = "/";
                    if (dir.equals("~")) dir = System.getenv("HOME");

                    File newDir = new File(dir);
                    if (!newDir.isAbsolute()) {
                        newDir = new File(System.getProperty("user.dir"), dir);
                    }
                    newDir = newDir.getCanonicalFile();

                    if (newDir.exists() && newDir.isDirectory()) {
                        System.setProperty("user.dir", newDir.getAbsolutePath());
                    } else {
                        System.err.println("cd: " + dir + ": No such file or directory");
                    }

                } else {
                    // External command
                    runExternal(parsed.args, outStream);
                }
            } finally {
                if (fos != null) {
                    outStream.flush();
                    fos.close();
                }
            }
        }
    }

    /**
     * Run an external process. stdout goes to outStream, stderr always goes to System.err.
     */
    private static void runExternal(List<String> args, PrintStream outStream) throws IOException, InterruptedException {
        String cmd = args.get(0);
        String fullPath = findInPath(cmd);
        if (fullPath == null) {
            System.err.println(cmd + ": command not found");
            return;
        }

        ProcessBuilder pb = new ProcessBuilder(args);
        pb.directory(new File(System.getProperty("user.dir")));
        // We handle streams manually so stdout can go to a file
        pb.redirectErrorStream(false);

        Process process = pb.start();

        // Forward stdout to outStream
        Thread stdoutThread = new Thread(() -> {
            try (InputStream is = process.getInputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) != -1) {
                    outStream.write(buf, 0, n);
                }
                outStream.flush();
            } catch (IOException ignored) {}
        });

        // Forward stderr to System.err
        Thread stderrThread = new Thread(() -> {
            try (InputStream is = process.getErrorStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) != -1) {
                    System.err.write(buf, 0, n);
                }
                System.err.flush();
            } catch (IOException ignored) {}
        });

        stdoutThread.start();
        stderrThread.start();
        process.waitFor();
        stdoutThread.join();
        stderrThread.join();
    }

    /**
     * Find a command in PATH. Returns full path or null.
     */
    private static String findInPath(String cmd) {
        // Absolute or relative path
        File f = new File(cmd);
        if (f.isAbsolute() && f.isFile() && f.canExecute()) return cmd;

        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return null;
        for (String dir : pathEnv.split(":")) {
            File candidate = new File(dir, cmd);
            if (candidate.isFile() && candidate.canExecute()) {
                return candidate.getAbsolutePath();
            }
        }
        return null;
    }

    // -----------------------------------------------------------------------
    // Command parsing: handles single/double quotes and > / 1> redirection
    // -----------------------------------------------------------------------

    static class ParsedCommand {
        List<String> args;
        String redirectFile; // null if no redirection
        int redirectFd;      // 1 = stdout, 2 = stderr

        ParsedCommand(List<String> args, String redirectFile, int redirectFd) {
            this.args = args;
            this.redirectFile = redirectFile;
            this.redirectFd = redirectFd;
        }
    }

    static ParsedCommand parseCommand(String line) {
        List<String> args = new ArrayList<>();
        String redirectFile = null;
        int redirectFd = 1;

        int i = 0;
        int len = line.length();

        while (i < len) {
            // Skip whitespace
            while (i < len && Character.isWhitespace(line.charAt(i))) i++;
            if (i >= len) break;

            char c = line.charAt(i);

            // Check for fd redirection: optional digit before >
            // Patterns: ">" or "1>" or "2>"
            // We need to detect N> where N is a digit immediately before >
            // But N is already consumed as part of the previous token unless it's standalone.
            // Simplest: peek ahead for digit + >
            if (c == '>') {
                // Plain > redirect stdout
                i++; // skip >
                while (i < len && Character.isWhitespace(line.charAt(i))) i++;
                redirectFile = parseToken(line, i, len).token;
                i += parseToken(line, i, len).advance;
                redirectFd = 1;
                break;
            }

            // Could be "1>" or "2>" — check if current char is digit followed by >
            if (Character.isDigit(c) && i + 1 < len && line.charAt(i + 1) == '>') {
                redirectFd = c - '0';
                i += 2; // skip digit and >
                while (i < len && Character.isWhitespace(line.charAt(i))) i++;
                TokenResult tr = parseToken(line, i, len);
                redirectFile = tr.token;
                i += tr.advance;
                break;
            }

            // Normal token
            TokenResult tr = parseToken(line, i, len);
            if (!tr.token.isEmpty()) args.add(tr.token);
            i += tr.advance;
        }

        return new ParsedCommand(args, redirectFile, redirectFd);
    }

    static class TokenResult {
        String token;
        int advance;
        TokenResult(String token, int advance) {
            this.token = token;
            this.advance = advance;
        }
    }

    /**
     * Parse a single token (word) starting at position start in line.
     * Handles single quotes, double quotes, and backslash escaping.
     * Stops at unquoted whitespace or redirection operator.
     */
    static TokenResult parseToken(String line, int start, int len) {
        StringBuilder sb = new StringBuilder();
        int i = start;

        while (i < len) {
            char c = line.charAt(i);

            if (c == '\'') {
                // Single-quoted string: no escape processing
                i++;
                while (i < len && line.charAt(i) != '\'') {
                    sb.append(line.charAt(i));
                    i++;
                }
                if (i < len) i++; // closing '
            } else if (c == '"') {
                // Double-quoted string: only \ and $ special (we only handle \)
                i++;
                while (i < len && line.charAt(i) != '"') {
                    char dc = line.charAt(i);
                    if (dc == '\\' && i + 1 < len) {
                        char next = line.charAt(i + 1);
                        if (next == '"' || next == '\\' || next == '$' || next == '\n') {
                            sb.append(next);
                            i += 2;
                        } else {
                            sb.append(dc);
                            i++;
                        }
                    } else {
                        sb.append(dc);
                        i++;
                    }
                }
                if (i < len) i++; // closing "
            } else if (c == '\\') {
                // Backslash outside quotes: escape next char
                if (i + 1 < len) {
                    sb.append(line.charAt(i + 1));
                    i += 2;
                } else {
                    i++;
                }
            } else if (Character.isWhitespace(c)) {
                // End of token
                break;
            } else if (c == '>' || (Character.isDigit(c) && i + 1 < len && line.charAt(i + 1) == '>')) {
                // Redirection operator: end of token
                break;
            } else {
                sb.append(c);
                i++;
            }
        }

        return new TokenResult(sb.toString(), i - start);
    }
}
