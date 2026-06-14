import java.io.File;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine().trim();

            if (input.equals("exit") || input.equals("exit 0")) {
                break;
            }

            else if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
            }

            else if (input.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
            }

            else if (input.startsWith("cd ")) {
                String path = input.substring(3).trim();

                File target;

                if (path.startsWith("/")) {
                    target = new File(path);
                } else {
                    target = new File(System.getProperty("user.dir"), path);
                }

                try {
                    target = target.getCanonicalFile();

                    if (target.exists() && target.isDirectory()) {
                        System.setProperty("user.dir", target.getAbsolutePath());
                    } else {
                        System.out.println("cd: " + path + ": No such file or directory");
                    }
                } catch (Exception e) {
                    System.out.println("cd: " + path + ": No such file or directory");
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
                    String pathEnv = System.getenv("PATH");
                    boolean found = false;

                    if (pathEnv != null) {
                        String[] paths = pathEnv.split(":");

                        for (String path : paths) {
                            File file = new File(path, cmd);

                            if (file.exists() && file.canExecute()) {
                                System.out.println(cmd + " is " + file.getAbsolutePath());
                                found = true;
                                break;
                            }
                        }
                    }

                    if (!found) {
                        System.out.println(cmd + ": not found");
                    }
                }
            }

            else {
                String[] parts = input.split(" ");
                String command = parts[0];

                String pathEnv = System.getenv("PATH");
                boolean found = false;

                if (pathEnv != null) {
                    String[] paths = pathEnv.split(":");

                    for (String path : paths) {
                        File executable = new File(path, command);

                        if (executable.exists() && executable.canExecute()) {
                            found = true;

                            String[] cmd = new String[parts.length];
                            cmd[0] = executable.getAbsolutePath();

                            for (int i = 1; i < parts.length; i++) {
                                cmd[i] = parts[i];
                            }

                            ProcessBuilder pb = new ProcessBuilder(cmd);
                            pb.inheritIO();

                            Process process = pb.start();
                            process.waitFor();

                            break;
                        }
                    }
                }

                if (!found) {
                    System.out.println(input + ": command not found");
                }
            }
        }

        scanner.close();
    }
}
