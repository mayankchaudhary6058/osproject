import java.util.*;
import java.io.*;
import java.nio.file.*;

public class Main {

    private static final Set<String> BUILTINS = new HashSet<>(Arrays.asList(
        "echo", "exit", "type", "pwd", "cd", "jobs"
    ));

    // Background job tracking
    private static int nextJobNumber = 1;
    private static final List<long[]> bgJobs = new ArrayList<>(); // [jobNum, pid]

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            if (!scanner.hasNextLine()) break;

            String line = scanner.nextLine().trim();
            if (line.isEmpty()) continue;

            ParsedCommand parsed = parseCommand(line);
            if (parsed == null || parsed.args.isEmpty()) continue;

            String cmd = parsed.args.get(0);

            // Set up stdout and stderr streams
            PrintStream outStream = System.out;
            PrintStream errStream = System.err;
            FileOutputStream fosOut = null;
            FileOutputStream fosErr = null;

            if (parsed.stdoutFile != null) {
                try {
                    fosOut = new FileOutputStream(parsed.stdoutFile, parsed.stdoutAppend);
                    outStream = new PrintStream(fosOut);
                } catch (IOException e) {
                    System.err.println("cannot open file: " + parsed.stdoutFile);
                    continue;
                }
            }

            if (parsed.stderrFile != null) {
                try {
                    fosErr = new FileOutputStream(parsed.stderrFile, parsed.stderrAppend);
                    errStream = new PrintStream(fosErr);
                } catch (IOException e) {
                    System.err.println("cannot open file: " + parsed.stderrFile);
                    if (fosOut != null) fosOut.close();
                    continue;
                }
            }

            try {
                if (cmd.equals("exit")) {
                    int code = 0;
                    if (parsed.args.size() > 1) {
                        try { code = Integer.parseInt(parsed.args.get(1)); }
                        catch (NumberFormatException ignored) {}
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
                        errStream.println("type: missing argument");
                        errStream.flush();
                    } else {
                        String target = parsed.args.get(1);
                        if (BUILTINS.contains(target)) {
                            outStream.println(target + " is a shell builtin");
                            outStream.flush();
                        } else {
                            String found = findInPath(target);
                            if (found != null) {
                                outStream.println(target + " is " + found);
                                outStream.flush();
                            } else {
                                errStream.println(target + ": not found");
                                errStream.flush();
                            }
                        }
                    }

                } else if (cmd.equals("jobs")) {
                    // Empty for now — background job listing covered in later stages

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
                        errStream.println("cd: " + dir + ": No such file or directory");
                        errStream.flush();
                    }

                } else {
                    runExternal(parsed.args, outStream, errStream, parsed.background);
                }
            } finally {
                if (fosOut != null) { outStream.flush(); fosOut.close(); }
                if (fosErr != null) { errStream.flush(); fosErr.close(); }
            }
        }
    }

    private static void runExternal(List<String> args, PrintStream outStream, PrintStream errStream,
                                    boolean background)
            throws IOException, InterruptedException {

        String cmd = args.get(0);
        String fullPath = findInPath(cmd);
        if (fullPath == null) {
            errStream.println(cmd + ": command not found");
            errStream.flush();
            return;
        }

        ProcessBuilder pb = new ProcessBuilder(args);
        pb.directory(new File(System.getProperty("user.dir")));
        pb.redirectErrorStream(false);

        Process process = pb.start();

        if (background) {
            // Get PID via ProcessHandle (Java 9+)
            long pid = process.pid();
            int jobNum = nextJobNumber++;
            System.out.println("[" + jobNum + "] " + pid);
            System.out.flush();

            // Drain streams in daemon threads so the process isn't blocked
            Thread t1 = new Thread(() -> {
                try (InputStream is = process.getInputStream()) {
                    byte[] buf = new byte[4096];
                    while (is.read(buf) != -1) {}
                } catch (IOException ignored) {}
            });
            Thread t2 = new Thread(() -> {
                try (InputStream is = process.getErrorStream()) {
                    byte[] buf = new byte[4096];
                    while (is.read(buf) != -1) {}
                } catch (IOException ignored) {}
            });
            t1.setDaemon(true);
            t2.setDaemon(true);
            t1.start();
            t2.start();
            // Do NOT wait — return immediately so the prompt comes back
            return;
        }

        // Foreground: forward streams and wait
        Thread stdoutThread = new Thread(() -> {
            try (InputStream is = process.getInputStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) != -1) outStream.write(buf, 0, n);
                outStream.flush();
            } catch (IOException ignored) {}
        });

        Thread stderrThread = new Thread(() -> {
            try (InputStream is = process.getErrorStream()) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = is.read(buf)) != -1) errStream.write(buf, 0, n);
                errStream.flush();
            } catch (IOException ignored) {}
        });

        stdoutThread.start();
        stderrThread.start();
        process.waitFor();
        stdoutThread.join();
        stderrThread.join();
    }

    private static String findInPath(String cmd) {
        File f = new File(cmd);
        if (f.isAbsolute() && f.isFile() && f.canExecute()) return cmd;

        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return null;
        for (String dir : pathEnv.split(":")) {
            File candidate = new File(dir, cmd);
            if (candidate.isFile() && candidate.canExecute()) return candidate.getAbsolutePath();
        }
        return null;
    }

    // -----------------------------------------------------------------------
    // Parsing
    // -----------------------------------------------------------------------

    static class ParsedCommand {
        List<String> args;
        String stdoutFile;
        boolean stdoutAppend;
        String stderrFile;
        boolean stderrAppend;
        boolean background;   // true when & was the last token

        ParsedCommand(List<String> args,
                      String stdoutFile, boolean stdoutAppend,
                      String stderrFile, boolean stderrAppend,
                      boolean background) {
            this.args         = args;
            this.stdoutFile   = stdoutFile;
            this.stdoutAppend = stdoutAppend;
            this.stderrFile   = stderrFile;
            this.stderrAppend = stderrAppend;
            this.background   = background;
        }
    }

    static ParsedCommand parseCommand(String line) {
        List<String> args = new ArrayList<>();
        String stdoutFile = null;
        boolean stdoutAppend = false;
        String stderrFile = null;
        boolean stderrAppend = false;

        int i = 0;
        int len = line.length();

        while (i < len) {
            while (i < len && Character.isWhitespace(line.charAt(i))) i++;
            if (i >= len) break;

            char c = line.charAt(i);

            // '>>' or '>'
            if (c == '>') {
                boolean append = (i + 1 < len && line.charAt(i + 1) == '>');
                i += append ? 2 : 1;
                while (i < len && Character.isWhitespace(line.charAt(i))) i++;
                TokenResult tr = parseToken(line, i, len);
                stdoutFile   = tr.token;
                stdoutAppend = append;
                i += tr.advance;
                continue;
            }

            // digit + '>>' or digit + '>'
            if (Character.isDigit(c) && i + 1 < len && line.charAt(i + 1) == '>') {
                int fd = c - '0';
                boolean append = (i + 2 < len && line.charAt(i + 2) == '>');
                i += append ? 3 : 2;
                while (i < len && Character.isWhitespace(line.charAt(i))) i++;
                TokenResult tr = parseToken(line, i, len);
                if (fd == 2) {
                    stderrFile   = tr.token;
                    stderrAppend = append;
                } else {
                    stdoutFile   = tr.token;
                    stdoutAppend = append;
                }
                i += tr.advance;
                continue;
            }

            // '&' as a standalone token — background operator
            if (c == '&') {
                // peek: if next non-ws is end-of-line, this is the background operator
                int j = i + 1;
                while (j < len && Character.isWhitespace(line.charAt(j))) j++;
                if (j >= len) {
                    i++; // consume &
                    // signal background via sentinel; handled after loop
                    args.add("&");
                    break;
                }
                // Otherwise treat & as a literal token character (rare, but safe)
                args.add("&");
                i++;
                continue;
            }

            TokenResult tr = parseToken(line, i, len);
            if (!tr.token.isEmpty()) args.add(tr.token);
            i += tr.advance;
        }

        // Check if last arg is the background sentinel
        boolean background = false;
        if (!args.isEmpty() && args.get(args.size() - 1).equals("&")) {
            args.remove(args.size() - 1);
            background = true;
        }

        return new ParsedCommand(args, stdoutFile, stdoutAppend, stderrFile, stderrAppend, background);
    }

    static class TokenResult {
        String token;
        int advance;
        TokenResult(String token, int advance) { this.token = token; this.advance = advance; }
    }

    static TokenResult parseToken(String line, int start, int len) {
        StringBuilder sb = new StringBuilder();
        int i = start;

        while (i < len) {
            char c = line.charAt(i);

            if (c == '\'') {
                i++;
                while (i < len && line.charAt(i) != '\'') sb.append(line.charAt(i++));
                if (i < len) i++;
            } else if (c == '"') {
                i++;
                while (i < len && line.charAt(i) != '"') {
                    char dc = line.charAt(i);
                    if (dc == '\\' && i + 1 < len) {
                        char next = line.charAt(i + 1);
                        if (next == '"' || next == '\\' || next == '$' || next == '\n') {
                            sb.append(next); i += 2;
                        } else {
                            sb.append(dc); i++;
                        }
                    } else {
                        sb.append(dc); i++;
                    }
                }
                if (i < len) i++;
            } else if (c == '\\') {
                if (i + 1 < len) { sb.append(line.charAt(i + 1)); i += 2; }
                else i++;
            } else if (Character.isWhitespace(c)) {
                break;
            } else if (c == '>') {
                break;
            } else if (c == '&') {
                break; // & is its own token, stop current token
            } else if (Character.isDigit(c) && i + 1 < len && line.charAt(i + 1) == '>') {
                break;
            } else {
                sb.append(c); i++;
            }
        }

        return new TokenResult(sb.toString(), i - start);
    }
}
