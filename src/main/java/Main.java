import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Main {

    public static void main(String[] args) throws Exception {

        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            String input = scanner.nextLine().trim();

            if (input.equals("exit 0")) {
                break;
            }

            else if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
            }

            else if (input.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
            }

            else if (input.startsWith("cd ")) {
                String dir = input.substring(3);

                Path path = Paths.get(dir);

                if (Files.exists(path) && Files.isDirectory(path)) {
                    System.setProperty("user.dir",
                            path.toAbsolutePath().normalize().toString());
                } else {
                    System.out.println("cd: " + dir + ": No such file or directory");
                }
            }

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

            else {

                String[] parts = input.split(" ");
                String command = parts[0];

                String executable = findExecutable(command);

                if (executable != null) {

                    List<String> cmd = new ArrayList<>();
                    cmd.add(executable);

                    for (int i = 1; i < parts.length; i++) {
                        cmd.add(parts[i]);
                    }

                    Process process = new ProcessBuilder(cmd)
                            .inheritIO()
                            .start();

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
