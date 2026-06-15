import java.util.*;
import java.io.*;
import java.nio.file.*;

public class Main {

    private static final Set<String> BUILTINS = new HashSet<>(Arrays.asList(
        "echo", "exit", "type", "pwd", "cd", "jobs"
    ));

    private static int nextJobNumber = 1;

    static class Job {
        int jobNum;
        long pid;
        String command;
        Process process;

        Job(int jobNum, long pid, String command, Process process) {
            this.jobNum   = jobNum;
            this.pid      = pid;
            this.command  = command;
            this.process  = process;
        }

        boolean isRunning() {
            return process.isAlive();
        }
    }

    private static final List<Job> bgJobs = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            reapJobs(System.out);
            System.out.print("$ ");
            System.out.flush();

            if (!scanner.hasNextLine()) break;

            String line = scanner.nextLine().trim();
            if (line.isEmpty()) continue;

            ParsedCommand parsed = parseCommand(line);
            if (parsed == null || parsed.args.isEmpty()) continue;

            String cmd = parsed.args.get(0);

            try {
                if (cmd.equals("exit")) {
                    int code = 0;
                    if (parsed.args.size() > 1) {
                        try { code = Integer.parseInt(parsed.args.get(1)); }
                        catch (NumberFormatException ignored) {}
                    }
                    System.exit(code);

                } else if (cmd.equals("echo")) {
                    PrintStream out = resolveOut(parsed.stdoutFile, parsed.stdoutAppend);
                    PrintStream err = resolveErr(parsed.stderrFile, parsed.stderrAppend);
                    StringBuilder sb = new StringBuilder();
                    for (int i = 1; i < parsed.args.size(); i++) {
                        if (i > 1) sb.append(" ");
                        sb.append(parsed.args.get(i));
                    }
                    out.println(sb.toString());
                    out.flush();
                    if (parsed.stdoutFile != null) out.close();
                    if (parsed.stderrFile != null) err.close();

                } else if (cmd.equals("pwd")) {
                    PrintStream out = resolveOut(parsed.stdoutFile, parsed.stdoutAppend);
                    PrintStream err = resolveErr(parsed.stderrFile, parsed.stderrAppend);
                    out.println(System.getProperty("user.dir"));
                    out.flush();
                    if (parsed.stdoutFile != null) out.close();
                    if (parsed.stderrFile != null) err.close();

                } else if (cmd.equals("type")) {
                    PrintStream out = resolveOut(parsed.stdoutFile, parsed.stdoutAppend);
                    PrintStream err = resolveErr(parsed.stderrFile, parsed.stderrAppend);
                    if (parsed.args.size() < 2) {
                        err.println("type: missing argument");
                        err.flush();
                    } else {
                        String target = parsed.args.get(1);
                        if (BUILTINS.contains(target)) {
                            out.println(target + " is a shell builtin");
                            out.flush();
                        } else {
                            String found = findInPath(target);
                            if (found != null) {
                                out.println(target + " is " + found);
                                out.flush();
                            } else {
                                err.println(target + ": not found");
                                err.flush();
                            }
                        }
                    }
                    if (parsed.stdoutFile != null) out.close();
                    if (parsed.stderrFile != null) err.close();

                } else if (cmd.equals("jobs")) {
                    PrintStream out = resolveOut(parsed.stdoutFile, parsed.stdoutAppend);
                    PrintStream err = resolveErr(parsed.stderrFile, parsed.stderrAppend);
                    listJobs(out);
                    if (parsed.stdoutFile != null) out.close();
                    if (parsed.stderrFile != null) err.close();

                } else if (cmd.equals("cd")) {
                    PrintStream err = resolveErr(parsed.stderrFile, parsed.stderrAppend);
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
                        err.println("cd: " + dir + ": No such file or directory");
                        err.flush();
                    }
                    if (parsed.stderrFile != null) err.close();

                } else {
                    runExternal(parsed.args,
                                parsed.stdoutFile, parsed.stdoutAppend,
                                parsed.stderrFile, parsed.stderrAppend,
                                parsed.background, parsed.originalLine);
                }
            } catch (Exception e) {
                System.err.println("Error: " + e.getMessage());
            }
        }
    }

    /**
     * Called before each prompt: prints only completed jobs as "Done",
     * then removes them. Running jobs are NOT printed here.
     */
    private static void reapJobs(PrintStream out) {
        if (bgJobs.isEmpty()) return;
        // Compute markers over the FULL current list before any removal
        List<Job> all = new ArrayList<>(bgJobs);
        int maxJobNum    = all.stream().mapToInt(j -> j.jobNum).max().orElse(-1);
        int secondMaxNum = all.stream().mapToInt(j -> j.jobNum)
            .filter(n -> n != maxJobNum).max().orElse(-1);
        // Only print jobs that have finished
        for (Job job : all) {
            if (job.isRunning()) continue;
            char marker = (job.jobNum == maxJobNum)    ? '+'
                        : (job.jobNum == secondMaxNum) ? '-' : ' ';
            String statusField = String.format("%-24s", "Done");
            out.println("[" + job.jobNum + "]" + marker + " " + statusField + job.command);
            out.flush();
        }
        bgJobs.removeIf(j -> !j.isRunning());
    }

    /**
     * Called by the "jobs" builtin: prints ALL jobs (Running and Done),
     * then removes completed ones.
     */
    private static void listJobs(PrintStream out) {
        if (bgJobs.isEmpty()) return;
        List<Job> snapshot = new ArrayList<>(bgJobs);
        int maxJobNum    = snapshot.stream().mapToInt(j -> j.jobNum).max().orElse(-1);
        int secondMaxNum = snapshot.stream().mapToInt(j -> j.jobNum)
            .filter(n -> n != maxJobNum).max().orElse(-1);
        for (Job job : snapshot) {
            char marker = (job.jobNum == maxJobNum)    ? '+'
                        : (job.jobNum == secondMaxNum) ? '-' : ' ';
            boolean running = job.isRunning();
            String status      = running ? "Running" : "Done";
            String statusField = String.format("%-24s", status);
            String suffix      = running ? " &" : "";
            out.println("[" + job.jobNum + "]" + marker + " " + statusField + job.command + suffix);
            out.flush();
        }
        bgJobs.removeIf(j -> !j.isRunning());
    }

    /** Returns the smallest positive integer not already in use as a job number. */
    private static int nextAvailableJobNum() {
        Set<Integer> used = new HashSet<>();
        for (Job j : bgJobs) used.add(j.jobNum);
        int n = 1;
        while (used.contains(n)) n++;
        return n;
    }

    private static void runExternal(List<String> args,
                                    String stdoutFile, boolean stdoutAppend,
                                    String stderrFile, boolean stderrAppend,
                                    boolean background, String originalLine)
            throws IOException, InterruptedException {

        String cmd = args.get(0);
        String fullPath = findInPath(cmd);
        if (fullPath == null) {
            System.err.println(cmd + ": command not found");
            return;
        }

        ProcessBuilder pb = new ProcessBuilder(args);
        pb.directory(new File(System.getProperty("user.dir")));

        // stdin always inherited
        pb.redirectInput(ProcessBuilder.Redirect.INHERIT);

        // stdout: file redirect OR inherit terminal
        if (stdoutFile != null) {
            File f = new File(stdoutFile);
            pb.redirectOutput(stdoutAppend
                ? ProcessBuilder.Redirect.appendTo(f)
                : ProcessBuilder.Redirect.to(f));
        } else {
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        }

        // stderr: file redirect OR inherit terminal
        if (stderrFile != null) {
            File f = new File(stderrFile);
            pb.redirectError(stderrAppend
                ? ProcessBuilder.Redirect.appendTo(f)
                : ProcessBuilder.Redirect.to(f));
        } else {
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        }

        Process process = pb.start();

        if (background) {
            long pid = process.pid();
            int jobNum = nextAvailableJobNum();
            String cmdStr = String.join(" ", args);
            bgJobs.add(new Job(jobNum, pid, cmdStr, process));
            System.out.println("[" + jobNum + "] " + pid);
            System.out.flush();
            return;
        }

        // Foreground: wait for completion
        process.waitFor();
    }

    private static PrintStream resolveOut(String file, boolean append) {
        if (file == null) return System.out;
        try { return new PrintStream(new FileOutputStream(file, append)); }
        catch (IOException e) { System.err.println("cannot open: " + file); return System.out; }
    }

    private static PrintStream resolveErr(String file, boolean append) {
        if (file == null) return System.err;
        try { return new PrintStream(new FileOutputStream(file, append)); }
        catch (IOException e) { System.err.println("cannot open: " + file); return System.err; }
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
        boolean background;
        String originalLine;

        ParsedCommand(List<String> args,
                      String stdoutFile, boolean stdoutAppend,
                      String stderrFile, boolean stderrAppend,
                      boolean background, String originalLine) {
            this.args         = args;
            this.stdoutFile   = stdoutFile;
            this.stdoutAppend = stdoutAppend;
            this.stderrFile   = stderrFile;
            this.stderrAppend = stderrAppend;
            this.background   = background;
            this.originalLine = originalLine;
        }
    }

    static ParsedCommand parseCommand(String line) {
        List<String> args        = new ArrayList<>();
        String stdoutFile        = null;
        boolean stdoutAppend     = false;
        String stderrFile        = null;
        boolean stderrAppend     = false;
        boolean background       = false;

        int i   = 0;
        int len = line.length();

        while (i < len) {
            // skip whitespace
            while (i < len && Character.isWhitespace(line.charAt(i))) i++;
            if (i >= len) break;

            char c = line.charAt(i);

            // '&' — background marker (may appear anywhere, including mid-line)
            if (c == '&') {
                background = true;
                i++;
                continue;
            }

            // "2>>" or "2>"
            if (Character.isDigit(c) && i + 1 < len && line.charAt(i + 1) == '>') {
                int fd     = c - '0';
                boolean ap = (i + 2 < len && line.charAt(i + 2) == '>');
                i += ap ? 3 : 2;
                while (i < len && Character.isWhitespace(line.charAt(i))) i++;
                TokenResult tr = parseToken(line, i, len);
                if (fd == 2) { stderrFile = tr.token; stderrAppend = ap; }
                else         { stdoutFile = tr.token; stdoutAppend = ap; }
                i += tr.advance;
                continue;
            }

            // ">>" or ">"
            if (c == '>') {
                boolean ap = (i + 1 < len && line.charAt(i + 1) == '>');
                i += ap ? 2 : 1;
                while (i < len && Character.isWhitespace(line.charAt(i))) i++;
                TokenResult tr = parseToken(line, i, len);
                stdoutFile   = tr.token;
                stdoutAppend = ap;
                i += tr.advance;
                continue;
            }

            // regular token
            TokenResult tr = parseToken(line, i, len);
            if (!tr.token.isEmpty()) args.add(tr.token);
            i += tr.advance;
        }

        String originalLine = String.join(" ", args);
        return new ParsedCommand(args, stdoutFile, stdoutAppend,
                                 stderrFile, stderrAppend, background, originalLine);
    }

    static class TokenResult {
        String token;
        int    advance;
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

            } else if (Character.isWhitespace(c) || c == '>' || c == '&') {
                // stop token at whitespace, redirect, or background operator
                break;

            } else if (Character.isDigit(c) && i + 1 < len && line.charAt(i + 1) == '>') {
                // stop token at fd redirect like "2>"
                break;

            } else {
                sb.append(c); i++;
            }
        }

        return new TokenResult(sb.toString(), i - start);
    }
}
