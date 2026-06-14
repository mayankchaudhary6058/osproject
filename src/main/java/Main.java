import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Main {
    public static void main(String[] args) throws Exception {

        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            String input = scanner.nextLine();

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

            else {
                System.out.println(input + ": command not found");
            }
        }
    }
}
