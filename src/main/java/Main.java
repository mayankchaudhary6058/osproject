import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Main {

    private static Path currentDir =
            Paths.get(System.getProperty("user.dir"))
                    .toAbsolutePath()
                    .normalize();

    public static void main(String[] args) throws Exception {

        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            String line;
            try {
                line = sc.nextLine();
            } catch (Exception e) {
                break;
            }

            List<String> tokens = tokenize(line);
            if (tokens.isEmpty()) continue;

            // ✅ REDIRECTION HANDLED FIRST (IMPORTANT FIX)
            Redirect r = extractRedirect(tokens);

            List<String> cleaned = r.args;
            String outputFile = r.file;

            String cmd = cleaned.get(0);
            List<String> argsList = cleaned.subList(1, cleaned.size());

            // EXIT
            if (cmd.equals("exit")) {
                return;
            }

            // PWD
            if (cmd.equals("pwd")) {
                writeOutput(String.valueOf(currentDir), outputFile);
                continue;
            }

            // CD
            if (cmd.equals("cd")) {
                if (argsList.isEmpty()) continue;

                String dir = argsList.get(0);
                Path target;

                if (dir.equals("~")) {
                    target = Paths.get(System.getenv("HOME"));
                } else if (Paths.get(dir).isAbsolute()) {
                    target = Paths.get(dir);
                } else {
                    target = currentDir.resolve(dir);
                }

                target = target.normalize();

                if (Files.exists(target) && Files.isDirectory(target)) {
                    currentDir = target;
                } else {
                    System.out.println("cd: " + dir + ": No such file or directory");
                }
                continue;
            }

            // ECHO (🔥 FIXED REDIRECTION SUPPORT)
            if (cmd.equals("echo")) {
                String out = String.join(" ", argsList);
                writeOutput(out, outputFile);
                continue;
            }

            // TYPE
            if (cmd.equals("type")) {
                if (argsList.isEmpty()) continue;

                String name = argsList.get(0);

                String out;
                if (Set.of("echo", "exit", "pwd", "type", "cd").contains(name)) {
                    out = name + " is a shell builtin";
                } else {
                    String p = findExecutable(name);
                    out = (p != null) ? (name + " is " + p) : (name + ": not found");
                }

                writeOutput(out, outputFile);
                continue;
            }

            // EXTERNAL COMMAND
            String exe = findExecutable(cmd);

            if (exe == null) {
                System.out.println(cmd + ": command not found");
                continue;
            }

            List<String> command = new ArrayList<>();
            command.add(exe);
            command.addAll(argsList);

            try {
                ProcessBuilder pb = new ProcessBuilder(command);
                pb.directory(currentDir.toFile());

                if (outputFile != null) {
                    File f = new File(outputFile);
                    if (f.getParentFile() != null) {
                        f.getParentFile().mkdirs();
                    }

                    pb.redirectOutput(f);
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                } else {
                    pb.inheritIO();
                }

                Process p = pb.start();
                p.waitFor();

            } catch (Exception e) {
                System.out.println("Error executing command: " + e.getMessage());
            }
        }
    }

    // ================= REDIRECTION =================
    static class Redirect {
        List<String> args;
        String file;

        Redirect(List<String> args, String file) {
            this.args = args;
            this.file = file;
        }
    }

    private static Redirect extractRedirect(List<String> tokens) {
        List<String> clean = new ArrayList<>();
        String file = null;

        for (int i = 0; i < tokens.size(); i++) {
            String t = tokens.get(i);

            if (t.equals(">") || t.equals("1>")) {
                if (i + 1 < tokens.size()) {
                    file = tokens.get(i + 1);
                }
                break;
            }

            clean.add(t);
        }

        return new Redirect(clean, file);
    }

    // ================= OUTPUT HANDLER =================
    private static void writeOutput(String out, String file) {
        if (file == null) {
            System.out.println(out);
            return;
        }

        try {
            File f = new File(file);
            if (f.getParentFile() != null) {
                f.getParentFile().mkdirs();
            }

            FileWriter fw = new FileWriter(f);
            fw.write(out);
            fw.close();

        } catch (Exception e) {
            System.out.println("Error writing file: " + e.getMessage());
        }
    }

    // ================= PATH =================
    private static String findExecutable(String cmd) {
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
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();

        boolean single = false;
        boolean doubleQ = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (c == '\'' && !doubleQ) {
                single = !single;
                continue;
            }

            if (c == '"' && !single) {
                doubleQ = !doubleQ;
                continue;
            }

            if (!single && !doubleQ && c == '\\') {
                if (i + 1 < input.length()) {
                    cur.append(input.charAt(++i));
                }
                continue;
            }

            if (!single && !doubleQ && Character.isWhitespace(c)) {
                if (cur.length() > 0) {
                    out.add(cur.toString());
                    cur.setLength(0);
                }
                continue;
            }

            cur.append(c);
        }

        if (cur.length() > 0) out.add(cur.toString());

        return out;
    }
}
