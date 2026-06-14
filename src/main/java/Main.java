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

            // exit
            if (input.equals("exit") || input.equals("exit 0")) {
                break;
            }

            // echo
            else if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
            }

            // pwd
            else if (input.equals("pwd")) {
                System.out.println(currentDirectory);
            }

            // cd
            else if (input.startsWith("cd ")) {

                String dir = input.substring(3).trim();

                Path target;

                // cd ~
                if (dir.equals("~")) {

                    String home = System.getenv("HOME");

                    if (home == null) {
                        home = System.getProperty("user.home");
                    }

                    target = Paths.get(home);
                }

                // absolute path
                else if (Paths.get(dir).isAbsolute()) {
                    target = Paths.get(dir);
                }

                // relative path
                else {
                    target = currentDirectory.resolve(dir);
                }

                target = target.normalize();

                if (Files.exists(target) && Files.isDirectory(target)) {
                    currentDirectory = target;
                } else {
                    System.out.println(
                            "cd: " + dir + ": No such file or directory");
                }
            }

            // type
            else if (input.startsWith("type ")) {

                String cmd = input.substring(5);

                if (cmd.equals("echo")
                        || cmd.equals("exit")
                        || cmd.equals("type")
                        || cmd.equals("pwd")
                        || cmd.equals("cd")) {

                    System.out.println(cmd + " is a shell builtin");
                } else {

                    String executable = findExecutable(cmd);

                    if (executable != null) {
                        System.out.println(cmd + " is " + executable);
                    } else {
                        System.out.println(cmd + ": not found");
                    }
                }
            }

            // run external program
            else {

                String[] parts = input.split(" ");
                String command = parts[0];

                String executable = findExecutable(command);

                if (executable != null) {

                    ProcessBuilder pb = new ProcessBuilder(parts);

                    pb.directory(currentDirectory.toFile());

                    pb.environment().put(
                            "PATH",
                            System.getenv("PATH"));

                    pb.inheritIO();

                    Process process = pb.start();
                    process.waitFor();

                } else {
                    System.out.println(input + ": command not found");
                }
            }
        }
    }

    private static String findExecutable(String command) {

        String pathEnv = System.getenv("PATH");

        if (pathEnv == null) {
            return null;
        }

        for (String dir : pathEnv.split(File.pathSeparator)) {

            Path candidate = Paths.get(dir, command);

            if (Files.exists(candidate)
                    && !Files.isDirectory(candidate)
                    && Files.isExecutable(candidate)) {

                return candidate.toString();
            }
        }

        return null;
    }
}
