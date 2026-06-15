import java.io.*;
import java.util.*;

public class Main {
    static final Set<String> BUILTINS = new HashSet<>(Arrays.asList("echo", "exit", "type", "pwd", "cd"));
    static String currentDir = System.getProperty("user.dir");

    public static void main(String[] args) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
        while (true) {
            System.out.print("$ ");
            String line = reader.readLine();
            if (line == null) break;
            line = line.trim();
            if (line.isEmpty()) continue;

            List<String> tokens = tokenize(line);
            List<List<String>> stages = splitIntoStages(tokens);

            if (stages.size() == 1) {
                runSingle(stages.get(0));
            } else {
                runPipeline(stages);
            }
        }
    }

    static List<String> tokenize(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inSingle = false, inDouble = false, hasToken = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (inSingle) {
                if (c == '\'') inSingle = false;
                else cur.append(c);
            } else if (inDouble) {
                if (c == '"') inDouble = false;
                else if (c == '\\' && i + 1 < input.length() &&
                        "\\$\"`\n".indexOf(input.charAt(i + 1)) != -1) {
                    cur.append(input.charAt(++i));
                } else cur.append(c);
            } else {
                if (c == '\'') { inSingle = true; hasToken = true; }
                else if (c == '"') { inDouble = true; hasToken = true; }
                else if (c == '\\' && i + 1 < input.length()) {
                    cur.append(input.charAt(++i));
                    hasToken = true;
                } else if (Character.isWhitespace(c)) {
                    if (hasToken) { tokens.add(cur.toString()); cur.setLength(0); hasToken = false; }
                } else if (c == '|') {
                    if (hasToken) { tokens.add(cur.toString()); cur.setLength(0); hasToken = false; }
                    tokens.add("|");
                } else {
                    cur.append(c);
                    hasToken = true;
                }
            }
        }
        if (hasToken) tokens.add(cur.toString());
        return tokens;
    }

    static List<List<String>> splitIntoStages(List<String> tokens) {
        List<List<String>> stages = new ArrayList<>();
        List<String> cur = new ArrayList<>();
        for (String t : tokens) {
            if (t.equals("|")) {
                stages.add(cur);
                cur = new ArrayList<>();
            } else {
                cur.add(t);
            }
        }
        stages.add(cur);
        return stages;
    }

    static void runSingle(List<String> cmd) throws Exception {
        if (cmd.isEmpty()) return;
        String name = cmd.get(0);
        if (BUILTINS.contains(name)) {
            runBuiltin(cmd, System.in, System.out);
        } else {
            try {
                ProcessBuilder pb = new ProcessBuilder(cmd);
                pb.directory(new File(currentDir));
                pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                Process p = pb.start();
                p.waitFor();
            } catch (IOException e) {
                System.out.println(name + ": command not found");
            }
        }
    }

    static void runPipeline(List<List<String>> stages) throws Exception {
        int n = stages.size();

        // Separate builtin and external stages
        // Strategy: split pipeline at builtin boundaries, run external segments
        // via OS pipes (ProcessBuilder.startPipeline), handle builtins with threads.
        //
        // Simpler approach that works correctly: use OS-level pipes for ALL
        // external-to-external connections, and only use Java streams when a
        // builtin is involved.

        // Find if any stage is a builtin
        boolean anyBuiltin = false;
        for (List<String> cmd : stages) {
            if (!cmd.isEmpty() && BUILTINS.contains(cmd.get(0))) {
                anyBuiltin = true;
                break;
            }
        }

        if (!anyBuiltin) {
            runPipelineExternal(stages);
        } else {
            runPipelineMixed(stages);
        }
    }

    // All-external pipeline: use ProcessBuilder.startPipeline for true OS pipes
    static void runPipelineExternal(List<List<String>> stages) throws Exception {
        int n = stages.size();
        List<ProcessBuilder> pbs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            List<String> cmd = stages.get(i);
            ProcessBuilder pb = new ProcessBuilder(cmd);
            pb.directory(new File(currentDir));
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            if (i == 0)     pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
            if (i == n - 1) pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            pbs.add(pb);
        }

        List<Process> processes;
        try {
            processes = ProcessBuilder.startPipeline(pbs);
        } catch (IOException e) {
            System.out.println(stages.get(0).get(0) + ": command not found");
            return;
        }

        // Watch last process; when it exits kill upstream (handles tail -f etc.)
        Process last = processes.get(processes.size() - 1);
        List<Process> upstream = processes.subList(0, processes.size() - 1);
        Thread watcher = new Thread(() -> {
            try { last.waitFor(); } catch (InterruptedException ignored) {}
            for (Process p : upstream) p.destroyForcibly();
        });
        watcher.setDaemon(true);
        watcher.start();

        for (Process p : processes) p.waitFor();
        watcher.join();
    }

    // Mixed pipeline (some builtins): use Java streams with threads
    static void runPipelineMixed(List<List<String>> stages) throws Exception {
        int n = stages.size();

        PipedOutputStream[] pipeOut = new PipedOutputStream[n - 1];
        PipedInputStream[]  pipeIn  = new PipedInputStream[n - 1];
        for (int i = 0; i < n - 1; i++) {
            pipeOut[i] = new PipedOutputStream();
            pipeIn[i]  = new PipedInputStream(pipeOut[i], 65536);
        }

        List<Thread>  threads   = new ArrayList<>();
        List<Process> processes = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            List<String> cmd = stages.get(i);
            if (cmd.isEmpty()) continue;
            String  name    = cmd.get(0);
            boolean isFirst = (i == 0);
            boolean isLast  = (i == n - 1);

            InputStream  stageIn  = isFirst ? System.in  : pipeIn[i - 1];
            OutputStream stageOut = isLast  ? System.out : pipeOut[i];

            if (BUILTINS.contains(name)) {
                final InputStream  fin      = stageIn;
                final OutputStream fout     = stageOut;
                final boolean      flast    = isLast;
                final List<String> fcmd     = cmd;
                final List<Process> allProcs = processes;
                final PipedOutputStream[] allPipes = pipeOut;

                Thread t = new Thread(() -> {
                    // Drain stdin concurrently so upstream never deadlocks
                    Thread drainer = null;
                    if (fin != System.in) {
                        drainer = new Thread(() -> drainAndClose(fin));
                        drainer.setDaemon(true);
                        drainer.start();
                    }
                    try {
                        runBuiltin(fcmd, fin, fout);
                    } catch (Exception e) {
                        e.printStackTrace();
                    } finally {
                        if (!flast) closeQuietly(fout);
                        if (flast) {
                            for (Process p : allProcs) p.destroyForcibly();
                            for (PipedOutputStream po : allPipes) closeQuietly(po);
                        }
                        if (drainer != null) {
                            try { drainer.join(2000); } catch (InterruptedException ignored) {}
                        }
                    }
                });
                threads.add(t);
                t.start();

            } else {
                ProcessBuilder pb = new ProcessBuilder(cmd);
                pb.directory(new File(currentDir));
                pb.redirectInput(isFirst ? ProcessBuilder.Redirect.INHERIT
                                         : ProcessBuilder.Redirect.PIPE);
                pb.redirectOutput(isLast ? ProcessBuilder.Redirect.INHERIT
                                         : ProcessBuilder.Redirect.PIPE);
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                Process p;
                try {
                    p = pb.start();
                } catch (IOException e) {
                    System.out.println(name + ": command not found");
                    if (!isFirst) drainAndClose(stageIn);
                    if (!isLast)  closeQuietly(stageOut);
                    continue;
                }
                processes.add(p);

                if (!isFirst) {
                    final InputStream src = stageIn;
                    Thread t = new Thread(() -> {
                        try (OutputStream dest = p.getOutputStream()) {
                            src.transferTo(dest);
                        } catch (IOException ignored) {
                        } finally {
                            closeQuietly(src);
                        }
                    });
                    threads.add(t);
                    t.start();
                }

                if (!isLast) {
                    final OutputStream dest = stageOut;
                    Thread t = new Thread(() -> {
                        try (InputStream src = p.getInputStream()) {
                            src.transferTo(dest);
                        } catch (IOException ignored) {
                        } finally {
                            closeQuietly(dest);
                        }
                    });
                    threads.add(t);
                    t.start();
                }

                if (isLast) {
                    final List<Process> allProcs = new ArrayList<>(processes);
                    final Process lastProc = p;
                    final PipedOutputStream[] allPipes = pipeOut;
                    Thread watcher = new Thread(() -> {
                        try { lastProc.waitFor(); } catch (InterruptedException ignored) {}
                        for (Process up : allProcs) {
                            if (up != lastProc) up.destroyForcibly();
                        }
                        for (PipedOutputStream po : allPipes) closeQuietly(po);
                    });
                    watcher.setDaemon(true);
                    watcher.start();
                    threads.add(watcher);
                }
            }
        }

        for (Process p : processes) p.waitFor();
        for (Thread  t : threads)   t.join();
    }

    static void drainAndClose(InputStream in) {
        try { in.readAllBytes(); } catch (IOException ignored) {}
        closeQuietly(in);
    }

    static void closeQuietly(Closeable c) {
        try { c.close(); } catch (IOException ignored) {}
    }

    static void runBuiltin(List<String> cmd, InputStream in, OutputStream out) throws IOException {
        PrintStream ps = new PrintStream(out, true);
        String name = cmd.get(0);

        switch (name) {
            case "echo":
                ps.println(String.join(" ", cmd.subList(1, cmd.size())));
                break;

            case "pwd":
                ps.println(currentDir);
                break;

            case "cd": {
                String target = cmd.size() > 1 ? cmd.get(1) : System.getenv("HOME");
                if ("~".equals(target)) target = System.getenv("HOME");
                File dir = new File(target);
                if (!dir.isAbsolute()) dir = new File(currentDir, target);
                if (dir.isDirectory()) {
                    try {
                        currentDir = dir.getCanonicalPath();
                    } catch (IOException e) {
                        System.err.println("cd: " + target + ": No such file or directory");
                    }
                } else {
                    System.err.println("cd: " + target + ": No such file or directory");
                }
                break;
            }

            case "type": {
                String arg = cmd.size() > 1 ? cmd.get(1) : "";
                if (BUILTINS.contains(arg)) {
                    ps.println(arg + " is a shell builtin");
                } else {
                    String path = findInPath(arg);
                    if (path != null) ps.println(arg + " is " + path);
                    else ps.println(arg + ": not found");
                }
                break;
            }

            case "exit":
                ps.flush();
                System.exit(0);
                break;
        }
        ps.flush();
    }

    static String findInPath(String cmd) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return null;
        for (String dir : pathEnv.split(File.pathSeparator)) {
            File f = new File(dir, cmd);
            if (f.isFile() && f.canExecute()) return f.getAbsolutePath();
        }
        return null;
    }
}
