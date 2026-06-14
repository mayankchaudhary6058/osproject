import java.io.*;
import java.util.*;

public class Main {
    public static void main(String[] args) throws Exception {
        BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));

        while (true) {
            System.out.print("$ ");
            String input = reader.readLine();
            if (input == null) break;
            input = input.trim();

            if (input.isEmpty()) continue;

            // exit builtin
            if (input.equals("exit 0")) {
                break;
            }

            // Handle redirection
            String command = input;
            String fileName = null;
            boolean redirect = false;

            // check "1>" first
            int idx = command.indexOf("1>");
            if (idx != -1) {
                redirect = true;
                fileName = command.substring(idx + 2).trim();
                command = command.substring(0, idx).trim();
            } else {
                idx = command.indexOf(">");
                if (idx != -1) {
                    redirect = true;
                    fileName = command.substring(idx + 1).trim();
                    command = command.substring(0, idx).trim();
                }
            }

            List<String> tokens = new ArrayList<>();
            for (String part : command.split("\\s+")) {
                if (!part.isEmpty()) {
                    tokens.add(part);
                }
            }

            if (tokens.isEmpty()) continue;

            try {
                ProcessBuilder pb = new ProcessBuilder(tokens);

                // IMPORTANT: stderr still goes to terminal
                pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                if (redirect) {
                    File outFile = new File(fileName);
                    pb.redirectOutput(outFile); // overwrite file
                } else {
                    pb.inheritIO(); // normal behavior
                }

                Process process = pb.start();
                process.waitFor();

            } catch (Exception e) {
                System.out.println("Error executing command: " + e.getMessage());
            }
        }
    }
}
