import java.io.*;
import java.util.*;

public class Main {
    private static final List<Job> jobs = new ArrayList<>();

    static class Job {
        int jobNumber;
        long pid;
        String command;
        Process process;

        Job(int jobNumber, long pid, String command, Process process) {
            this.jobNumber = jobNumber;
            this.pid = pid;
            this.command = command;
            this.process = process;
        }
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        Set<String> builtins = Set.of("echo", "exit", "type", "pwd", "cd", "jobs");
        String currentDirectory = System.getProperty("user.dir");

        while (true) {
            reapCompletedJobs();
            System.out.print("$ ");

            String input = scanner.nextLine();
            List<String> parts = parseInput(input);

            if (parts.isEmpty()) continue;

            // Check for background
            boolean runInBackground = false;
            if (!parts.isEmpty() && parts.get(parts.size() - 1).equals("&")) {
                runInBackground = true;
                parts.remove(parts.size() - 1);
            }

            if (parts.contains("|")) {
                runPipeline(parts, currentDirectory, builtins, runInBackground);
                continue;
            }

            String command = parts.get(0);

            if (command.equals("exit")) {
                break;
            } else if (command.equals("echo")) {
                String[] outputFileHolder = new String[1];
                String[] errorFileHolder = new String[1];
                boolean[] appendOutputHolder = new boolean[1];
                removeRedirections(parts, outputFileHolder, errorFileHolder, appendOutputHolder);

                String output = String.join(" ", parts.subList(1, parts.size()));

                if (outputFileHolder[0] != null) {
                    try (FileOutputStream fos = new FileOutputStream(outputFileHolder[0], appendOutputHolder[0])) {
                        fos.write((output + System.lineSeparator()).getBytes());
                    }
                } else {
                    System.out.println(output);
                }

                if (errorFileHolder[0] != null) {
                    try (FileOutputStream fos = new FileOutputStream(errorFileHolder[0], true)) {}
                }
            } else if (command.equals("pwd")) {
                System.out.println(currentDirectory);
            } else if (command.equals("cd")) {
                String originalPath = parts.size() > 1 ? parts.get(1) : "";
                String path = originalPath;
                if (path.equals("~")) path = System.getenv("HOME");
                File dir = new File(path);
                if (!dir.isAbsolute()) dir = new File(currentDirectory, path);
                if (dir.exists() && dir.isDirectory()) {
                    currentDirectory = dir.getCanonicalPath();
                } else {
                    System.out.println("cd: " + originalPath + ": No such file or directory");
                }
            } else if (command.equals("jobs")) {
                printJobs();
            } else if (command.equals("type")) {
                String target = parts.get(1);
                if (builtins.contains(target)) {
                    System.out.println(target + " is a shell builtin");
                } else {
                    String path = findExecutable(target);
                    System.out.println(path != null ? target + " is " + path : target + ": not found");
                }
            } else {
                runExternalCommand(parts, currentDirectory, runInBackground);
            }
        }
    }

    private static void runPipeline(List<String> parts, String currentDirectory,
                                     Set<String> builtins, boolean runInBackground) throws Exception {
        // Split tokens into stages by "|"
        List<List<String>> stages = new ArrayList<>();
        List<String> cur = new ArrayList<>();
        for (String t : parts) {
            if (t.equals("|")) { stages.add(cur); cur = new ArrayList<>(); }
            else cur.add(t);
        }
        stages.add(cur);

        int n = stages.size();

        // Check if any stage is a builtin
        boolean anyBuiltin = false;
        for (List<String> stage : stages) {
            if (!stage.isEmpty() && builtins.contains(stage.get(0))) { anyBuiltin = true; break; }
        }

        if (!anyBuiltin) {
            // All external: use ProcessBuilder.startPipeline for true OS pipes
            List<ProcessBuilder> pbs = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                List<String> cmd = stages.get(i);
                if (cmd.isEmpty()) continue;
                ProcessBuilder pb = new ProcessBuilder(cmd);
                pb.directory(new File(currentDirectory));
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

            if (runInBackground) {
                Process last = processes.get(processes.size() - 1);
                int jobNum = getNextJobNumber();
                String cmdStr = String.join(" | ", stages.stream()
                    .map(s -> String.join(" ", s)).toArray(String[]::new)) + " &";
                jobs.add(new Job(jobNum, last.pid(), cmdStr, last));
                System.out.println("[" + jobNum + "] " + last.pid());
                // Kill upstream when last exits
                List<Process> upstream = new ArrayList<>(processes.subList(0, processes.size() - 1));
                new Thread(() -> {
                    try { last.waitFor(); } catch (InterruptedException ignored) {}
                    for (Process p : upstream) p.destroyForcibly();
                }).start();
            } else {
                Process last = processes.get(processes.size() - 1);
                List<Process> upstream = new ArrayList<>(processes.subList(0, processes.size() - 1));
                Thread watcher = new Thread(() -> {
                    try { last.waitFor(); } catch (InterruptedException ignored) {}
                    for (Process p : upstream) p.destroyForcibly();
                });
                watcher.setDaemon(true);
                watcher.start();
                for (Process p : processes) p.waitFor();
                watcher.join();
            }
            return;
        }

        // Mixed pipeline (some builtins): use Java PipedStreams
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

            if (builtins.contains(name)) {
                final InputStream        fin      = stageIn;
                final OutputStream       fout     = stageOut;
                final boolean            flast    = isLast;
                final List<String>       fcmd     = cmd;
                final Set<String>        fbuiltins = builtins;
                final List<Process>      allProcs = processes;
                final PipedOutputStream[] allPipes = pipeOut;

                Thread t = new Thread(() -> {
                    Thread drainer = null;
                    if (fin != System.in) {
                        drainer = new Thread(() -> { try { fin.readAllBytes(); fin.close(); } catch (IOException ignored) {} });
                        drainer.setDaemon(true);
                        drainer.start();
                    }
                    try {
                        runBuiltinInPipeline(fcmd, fin, fout, fbuiltins);
                    } catch (Exception e) {
                        e.printStackTrace();
                    } finally {
                        if (!flast) { try { fout.close(); } catch (IOException ignored) {} }
                        if (flast) {
                            for (Process p : allProcs) p.destroyForcibly();
                            for (PipedOutputStream po : allPipes) { try { po.close(); } catch (IOException ignored) {} }
                        }
                        if (drainer != null) { try { drainer.join(2000); } catch (InterruptedException ignored) {} }
                    }
                });
                threads.add(t); t.start();

            } else {
                ProcessBuilder pb = new ProcessBuilder(cmd);
                pb.directory(new File(currentDirectory));
                pb.redirectInput(isFirst ? ProcessBuilder.Redirect.INHERIT : ProcessBuilder.Redirect.PIPE);
                pb.redirectOutput(isLast  ? ProcessBuilder.Redirect.INHERIT : ProcessBuilder.Redirect.PIPE);
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                Process p;
                try { p = pb.start(); }
                catch (IOException e) {
                    System.out.println(name + ": command not found");
                    if (!isFirst) { try { stageIn.close(); } catch (IOException ignored) {} }
                    if (!isLast)  { try { stageOut.close(); } catch (IOException ignored) {} }
                    continue;
                }
                processes.add(p);

                if (!isFirst) {
                    final InputStream src = stageIn;
                    Thread t = new Thread(() -> {
                        try (OutputStream dest = p.getOutputStream()) { src.transferTo(dest); }
                        catch (IOException ignored) {} finally { try { src.close(); } catch (IOException ignored) {} }
                    });
                    threads.add(t); t.start();
                }
                if (!isLast) {
                    final OutputStream dest = stageOut;
                    Thread t = new Thread(() -> {
                        try (InputStream src = p.getInputStream()) { src.transferTo(dest); }
                        catch (IOException ignored) {} finally { try { dest.close(); } catch (IOException ignored) {} }
                    });
                    threads.add(t); t.start();
                }
                if (isLast) {
                    final List<Process>      allProcs = new ArrayList<>(processes);
                    final Process            lastProc = p;
                    final PipedOutputStream[] allPipes = pipeOut;
                    Thread watcher = new Thread(() -> {
                        try { lastProc.waitFor(); } catch (InterruptedException ignored) {}
                        for (Process up : allProcs) if (up != lastProc) up.destroyForcibly();
                        for (PipedOutputStream po : allPipes) { try { po.close(); } catch (IOException ignored) {} }
                    });
                    watcher.setDaemon(true); watcher.start(); threads.add(watcher);
                }
            }
        }

        for (Process p : processes) p.waitFor();
        for (Thread  t : threads)   t.join();
    }

    private static void runBuiltinInPipeline(List<String> cmd, InputStream in,
                                              OutputStream out, Set<String> builtins) throws IOException {
        PrintStream ps = new PrintStream(out, true);
        String name = cmd.get(0);
        switch (name) {
            case "echo":
                ps.println(String.join(" ", cmd.subList(1, cmd.size())));
                break;
            case "pwd":
                ps.println(System.getProperty("user.dir"));
                break;
            case "type": {
                String arg = cmd.size() > 1 ? cmd.get(1) : "";
                if (builtins.contains(arg)) ps.println(arg + " is a shell builtin");
                else {
                    String path = findExecutable(arg);
                    ps.println(path != null ? arg + " is " + path : arg + ": not found");
                }
                break;
            }
            case "jobs":
                printJobsTo(ps);
                break;
        }
        ps.flush();
    }

    private static void printJobs() {
        printJobsTo(System.out);
    }

    private static void printJobsTo(PrintStream ps) {
        List<Job> jobsToRemove = new ArrayList<>();
        int highestJobNumber = -1, secondHighestJobNumber = -1;
        for (Job job : jobs) {
            if (job.jobNumber > highestJobNumber) { secondHighestJobNumber = highestJobNumber; highestJobNumber = job.jobNumber; }
            else if (job.jobNumber > secondHighestJobNumber) { secondHighestJobNumber = job.jobNumber; }
        }
        for (Job job : jobs) {
            char marker = getJobMarker(job.jobNumber, highestJobNumber, secondHighestJobNumber);
            if (job.process.isAlive()) {
                ps.printf("[%d]%c  %-24s%s%n", job.jobNumber, marker, "Running", job.command);
            } else {
                String cmd = removeTrailingAmpersand(job.command);
                ps.printf("[%d]%c  %-24s%s%n", job.jobNumber, marker, "Done", cmd);
                jobsToRemove.add(job);
            }
        }
        jobs.removeAll(jobsToRemove);
    }

    private static void reapCompletedJobs() {
        List<Job> jobsToRemove = new ArrayList<>();
        int highestJobNumber = -1, secondHighestJobNumber = -1;
        for (Job job : jobs) {
            if (job.jobNumber > highestJobNumber) { secondHighestJobNumber = highestJobNumber; highestJobNumber = job.jobNumber; }
            else if (job.jobNumber > secondHighestJobNumber) { secondHighestJobNumber = job.jobNumber; }
        }
        for (Job job : jobs) {
            if (!job.process.isAlive()) {
                char marker = getJobMarker(job.jobNumber, highestJobNumber, secondHighestJobNumber);
                String cmd = removeTrailingAmpersand(job.command);
                System.out.printf("[%d]%c  %-24s%s%n", job.jobNumber, marker, "Done", cmd);
                jobsToRemove.add(job);
            }
        }
        jobs.removeAll(jobsToRemove);
    }

    private static String removeTrailingAmpersand(String command) {
        if (command.endsWith(" &")) return command.substring(0, command.length() - 2);
        return command;
    }

    private static char getJobMarker(int jobNumber, int highestJobNumber, int secondHighestJobNumber) {
        if (jobNumber == highestJobNumber) return '+';
        if (jobNumber == secondHighestJobNumber) return '-';
        return ' ';
    }

    private static void removeRedirections(List<String> parts, String[] outputFileHolder,
                                            String[] errorFileHolder, boolean[] appendOutputHolder) {
        List<String> cleaned = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            String part = parts.get(i);
            if ((part.equals(">>") || part.equals("1>>")) && i + 1 < parts.size()) {
                outputFileHolder[0] = parts.get(i + 1); appendOutputHolder[0] = true; i++;
            } else if ((part.equals(">") || part.equals("1>")) && i + 1 < parts.size()) {
                outputFileHolder[0] = parts.get(i + 1); appendOutputHolder[0] = false; i++;
            } else if (part.equals("2>>") && i + 1 < parts.size()) {
                errorFileHolder[0] = parts.get(i + 1); i++;
            } else if (part.equals("2>") && i + 1 < parts.size()) {
                errorFileHolder[0] = parts.get(i + 1); i++;
            } else {
                cleaned.add(part);
            }
        }
        parts.clear(); parts.addAll(cleaned);
    }

    private static List<String> parseInput(String input) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuotes = false, inDoubleQuotes = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            if (ch == '\\') {
                if (inSingleQuotes) { current.append(ch); }
                else if (inDoubleQuotes) {
                    if (i + 1 < input.length()) {
                        char next = input.charAt(i + 1);
                        if (next == '"' || next == '\\') { current.append(next); i++; }
                        else { current.append(ch); }
                    } else { current.append(ch); }
                } else {
                    if (i + 1 < input.length()) { current.append(input.charAt(i + 1)); i++; }
                }
            } else if (ch == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
            } else if (ch == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
            } else if (Character.isWhitespace(ch) && !inSingleQuotes && !inDoubleQuotes) {
                if (current.length() > 0) { result.add(current.toString()); current.setLength(0); }
            } else if ((ch == '>' || ch == '<' || ch == '|') && !inSingleQuotes && !inDoubleQuotes) {
                if (current.length() > 0) { result.add(current.toString()); current.setLength(0); }
                if (ch == '>' && i + 1 < input.length() && input.charAt(i + 1) == '>') {
                    result.add(">>"); i++;
                } else if (ch == '|') {
                    result.add("|");
                } else {
                    result.add(String.valueOf(ch));
                }
            } else if (ch == '2' && !inSingleQuotes && !inDoubleQuotes
                    && current.length() == 0 && i + 1 < input.length() && input.charAt(i + 1) == '>') {
                i++;
                if (i + 1 < input.length() && input.charAt(i + 1) == '>') { result.add("2>>"); i++; }
                else { result.add("2>"); }
            } else if (ch == '1' && !inSingleQuotes && !inDoubleQuotes
                    && current.length() == 0 && i + 1 < input.length() && input.charAt(i + 1) == '>') {
                i++;
                if (i + 1 < input.length() && input.charAt(i + 1) == '>') { result.add("1>>"); i++; }
                else { result.add("1>"); }
            } else {
                current.append(ch);
            }
        }
        if (current.length() > 0) result.add(current.toString());
        return result;
    }

    private static void runExternalCommand(List<String> parts, String currentDirectory,
                                            boolean runInBackground) throws Exception {
        String outputFile = null, errorFile = null;
        boolean appendOutput = false, appendError = false;
        List<String> commandParts = new ArrayList<>();

        for (int i = 0; i < parts.size(); i++) {
            String part = parts.get(i);
            if ((part.equals(">>") || part.equals("1>>")) && i + 1 < parts.size()) {
                outputFile = parts.get(i + 1); appendOutput = true; i++;
            } else if ((part.equals(">") || part.equals("1>")) && i + 1 < parts.size()) {
                outputFile = parts.get(i + 1); appendOutput = false; i++;
            } else if (part.equals("2>>") && i + 1 < parts.size()) {
                errorFile = parts.get(i + 1); appendError = true; i++;
            } else if (part.equals("2>") && i + 1 < parts.size()) {
                errorFile = parts.get(i + 1); appendError = false; i++;
            } else {
                commandParts.add(part);
            }
        }

        if (commandParts.isEmpty()) return;
        String command = commandParts.get(0);

        if (findExecutable(command) == null) {
            System.out.println(command + ": command not found");
            return;
        }

        ProcessBuilder pb = new ProcessBuilder(commandParts);
        pb.directory(new File(currentDirectory));

        if (outputFile != null) {
            pb.redirectOutput(appendOutput
                ? ProcessBuilder.Redirect.appendTo(new File(outputFile))
                : ProcessBuilder.Redirect.to(new File(outputFile)));
        } else {
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        }
        if (errorFile != null) {
            pb.redirectError(appendError
                ? ProcessBuilder.Redirect.appendTo(new File(errorFile))
                : ProcessBuilder.Redirect.to(new File(errorFile)));
        } else {
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        }

        Process process = pb.start();

        String originalCommand = String.join(" ", commandParts);
        if (runInBackground) {
            originalCommand += " &";
            int jobNumber = getNextJobNumber();
            jobs.add(new Job(jobNumber, process.pid(), originalCommand, process));
            System.out.println("[" + jobNumber + "] " + process.pid());
        } else {
            process.waitFor();
        }
    }

    private static String findExecutable(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return null;
        for (String directory : pathEnv.split(File.pathSeparator)) {
            File file = new File(directory, command);
            if (file.exists() && file.isFile() && file.canExecute()) return file.getAbsolutePath();
        }
        return null;
    }

    private static int getNextJobNumber() {
        int number = 1;
        while (true) {
            boolean used = false;
            for (Job job : jobs) { if (job.jobNumber == number) { used = true; break; } }
            if (!used) return number;
            number++;
        }
    }
}
