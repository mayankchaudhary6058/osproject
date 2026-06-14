import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Main {
    public static void main(String[] args) throws Exception {

        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            String input = scanner.nextLine();

            // exit
            if (input.equals("exit 0")) {
                break;
            }

            // echo
            else if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
            }

            // pwd
            else if (input.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
            }

            // cd
            else if (input.startsWith("cd ")) {
                String dir = input.substring(3);

                Path path = Paths.get(dir);

                if (Files.exists(path) && Files.isDirectory(path)) {
                    System.setProperty(
                            "user.dir",
                            path.toAbsolutePath().normalize().toString()
                    );
                } else {
                    System.out.println(
                            "cd: " + dir + ": No such file or directory"
                    );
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
                    System.out.println(cmd + ": not found");
                }
            }

            // unknown command
            else {
                System.out.println(input + ": command not found");
            }
        }
    }
}
