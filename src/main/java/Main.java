import java.util.*;
import java.io.*;
import java.nio.file.*;

public class Main {

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine();

            if (input.trim().isEmpty()) continue;

            List<String> tokens = tokenize(input);
            if (tokens.size() == 0) continue;

            String command = tokens.get(0);

            // exit
            if (command.equals("exit")) {
                break;
            }

            // echo
            if (command.equals("echo")) {
                for (int i = 1; i < tokens.size(); i++) {
                    System.out.print(tokens.get(i));
                    if (i < tokens.size() - 1) System.out.print(" ");
                }
                System.out.println();
            }

            // cat
            else if (command.equals("cat")) {
                for (int i = 1; i < tokens.size(); i++) {
                    Path path = Paths.get(tokens.get(i));
                    try {
                        String content = Files.readString(path);
                        System.out.print(content);
                        if (i < tokens.size() - 1) System.out.print(" ");
                    } catch (IOException e) {
                        System.out.print("cat: " + tokens.get(i) + ": No such file or directory");
                    }
                }
                System.out.println();
            }

            // fallback
            else {
                System.out.println(command + ": command not found");
            }
        }
    }

    // ---------------- TOKENIZER ----------------
    private static List<String> tokenize(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inDoubleQuotes = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (inDoubleQuotes) {
                if (c == '\\' && i + 1 < input.length()) {
                    char next = input.charAt(i + 1);

                    if (next == '"' ) {
                        current.append('"');
                        i++;
                    } 
                    else if (next == '\\') {
                        current.append('\\');
                        i++;
                    } 
                    else {
                        // backslash is literal here
                        current.append('\\');
                    }
                }
                else if (c == '"') {
                    inDoubleQuotes = false;
                }
                else {
                    current.append(c);
                }
            }
            else {
                if (c == '"') {
                    inDoubleQuotes = true;
                }
                else if (Character.isWhitespace(c)) {
                    if (current.length() > 0) {
                        tokens.add(current.toString());
                        current.setLength(0);
                    }
                }
                else {
                    current.append(c);
                }
            }
        }

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens;
    }
}
