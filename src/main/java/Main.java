import java.io.File;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {

        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");

            String input = sc.nextLine();

            // exit
            if (input.equals("exit") || input.equals("exit 0")) {
                break;
            }

            // echo
            else if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
            }
		
	   //pwd
	   else if (input.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
            }

            // type
            else if (input.startsWith("type ")) {

                String cmd = input.substring(5);

                if (cmd.equals("echo")
                        || cmd.equals("exit")
                        || cmd.equals("type")
			|| cmd.equals("pwd")) {

                    System.out.println(cmd + " is a shell builtin");
                } else {

                    String[] paths = System.getenv("PATH").split(":");
                    boolean found = false;

                    for (String path : paths) {
                        File file = new File(path, cmd);

                        if (file.exists() && file.canExecute()) {
                            System.out.println(cmd + " is " + file.getAbsolutePath());
                            found = true;
                            break;
                        }
                    }

                    if (!found) {
                        System.out.println(cmd + ": not found");
                    }
                }
            }

            // external commands
            else {

                String[] parts = input.split(" ");
                String command = parts[0];

                boolean found = false;

                String[] paths = System.getenv("PATH").split(":");

                for (String path : paths) {
                    File file = new File(path, command);

                    if (file.exists() && file.canExecute()) {
                        found = true;

                        ProcessBuilder pb = new ProcessBuilder(parts);
                        pb.inheritIO();

                        Process process = pb.start();
                        process.waitFor();

                        break;
                    }
                }

                if (!found) {
                    System.out.println(command + ": command not found");
                }
            }
        }

        sc.close();
    }
}
