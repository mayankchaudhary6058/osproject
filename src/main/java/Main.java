import java.io.File;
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

            if (parts.isEmpty()) {
                continue;
            }

            String command = parts.get(0);

            // exit
            if (command.equals("exit")) {
                break;
            }

            // echo
            else if (command.equals("echo")) {

                if (parts.size() > 1) {
                    System.out.println(
                            String.join(" ",
                                    parts.subList(1, parts.size()))
                    );
                } else {
                    System.out.println();
                }
            }

            // pwd
            else if (command.equals("pwd")) {
                System.out.println(currentDirectory);
            }

            // cd
            else if (command.equals("cd")) {

                if (parts.size() < 2) {
                    continue;
                }

                String dir = parts.get(1);

                Path target;

                if (dir.equals("~")) {

                    String home = System.getenv("HOME");

                    if (home == null) {
                        home = System.getProperty("user.home");
                    }

                    target = Paths.get(home);
                }

                else if (Paths.get(dir).isAbsolute()) {
                    target = Paths.get(dir);
                }

                else {
                    target = currentDirectory.resolve(dir);
                }

                target = target.normalize();

                if (Files.exists(target)
                        && Files.isDirectory(target)) {

                    currentDirectory = target;

                } else {

                    System.out.println(
                            "cd: " + dir
                                    + ": No such file or directory");
                }
            }

            // type
            else if (command.equals("type")) {

                if (parts.size() < 2) {
                    continue;
                }

                String cmd = parts.get(1);

                if (cmd.equals("echo")
                        || cmd.equals("exit")
                        || cmd.equals("type")
                        || cmd.equals("pwd")
                        || cmd.equals("cd")) {

                    System.out.println(
                            cmd + " is a shell builtin");

                } else {

                    String executable =
                            findExecutable(cmd);

                    if (executable != null) {
                        System.out.println(
                                cmd + " is " + executable);
                    } else {
                        System.out.println(
                                cmd + ": not found");
                    }
                }
            }

            // external commands
            else {

                String executable =
                        findExecutable(command);

                if (executable != null) {

                    ProcessBuilder pb =
                            new ProcessBuilder(parts);

                    pb.directory(
                            currentDirectory.toFile());

                    pb.environment().put(
                            "PATH",
                            System.getenv("PATH"));

                    pb.inheritIO();

                    Process process = pb.start();
                    process.waitFor();

                } else {

                    System.out.println(
                            input + ": command not found");
                }
            }
        }
    }

    private static String findExecutable(
            String command) {

        String pathEnv = System.getenv("PATH");

        if (pathEnv == null) {
            return null;
        }

        for (String dir :
                pathEnv.split(File.pathSeparator)) {

            Path candidate =
                    Paths.get(dir, command);

            if (Files.exists(candidate)
                    && !Files.isDirectory(candidate)
                    && Files.isExecutable(candidate)) {

                return candidate.toString();
            }
        }

        return null;
    }

    private static List<String> parseArguments(
            String input) {

        List<String> args = new ArrayList<>();

        StringBuilder current =
                new StringBuilder();

        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < input.length(); i++) {

            char c = input.charAt(i);

            // Backslash escaping outside quotes
            if (c == '\\'
                    && !inSingleQuotes
                    && !inDoubleQuotes) {

                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                }

                continue;
            }

            if (c == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
                continue;
            }

            if (c == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
                continue;
            }

            if (Character.isWhitespace(c)
                    && !inSingleQuotes
                    && !inDoubleQuotes) {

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
