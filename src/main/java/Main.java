import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public class Command {
    private final Set<String> builtin = Set.of("echo", "exit", "pwd", "type");
    private final Set<Character> escapableCharacters = Set.of('"', '\\');
    private final String command;
    private final String[] arguments;

    private List<String> tokenize(String cmdLine) {
        List<String> tokens = new ArrayList<>();

        StringBuilder tokenBuilder = new StringBuilder();
        boolean inSingle = false, inDouble = false;
        for (int i = 0; i < cmdLine.length(); i++) {
            char c = cmdLine.charAt(i);
            if (!inDouble && c == '\'') {
                inSingle = !inSingle;
                continue;
            }
            if (!inSingle && c == '"') {
                inDouble = !inDouble;
                continue;
            }
            if (!inSingle && !inDouble) {
                if (Character.isWhitespace(c)) {
                    if (!tokenBuilder.isEmpty()) {
                        tokens.add(tokenBuilder.toString());
                        tokenBuilder.setLength(0);
                    }
                    continue;
                }
                if (c == '\\') {
                    if (i + 1 < cmdLine.length()) {
                        tokenBuilder.append(cmdLine.charAt(++i));
                    }
                    continue;
                }
            }
            if (inDouble && c == '\\') {
                if (i + 1 < cmdLine.length()
                        && escapableCharacters.contains(cmdLine.charAt(i + 1))) {
                    tokenBuilder.append(cmdLine.charAt(++i));
                    continue;
                }
                tokenBuilder.append(cmdLine.charAt(i));
                continue;
            }
            tokenBuilder.append(c);
        }
        if (!tokenBuilder.isEmpty()) {
            tokens.add(tokenBuilder.toString());
        }
        return tokens;
    }

    public Command(String rawLine) {
        List<String> tokens = tokenize(rawLine);
        command = tokens.getFirst();
        arguments = tokens.subList(1, tokens.size()).toArray(new String[0]);
    }

    public Path getPath() {
        if (System.getenv("PATH") == null) return null;

        for (String directoryName : System.getenv("PATH").split(":")) {
            File directory = Paths.get(directoryName).toFile();
            if (!directory.exists() || directory.listFiles() == null) continue;
            for (File file : directory.listFiles()) {
                if (file.getName().equals(command) && file.canExecute()) {
                    return file.toPath();
                }
            }
        }
        return null;
    }

    public String getName() {
        return command;
    }

    public String[] getArguments() {
        return arguments;
    }

    public boolean isBuiltin() {
        return builtin.contains(command);
    }

    public ProcessBuilder externalProcessBuilder() {
        List<String> components = List.of(arguments);
        List<String> extCommand = new ArrayList<>(List.of(command));
        int redirectIndex = Math.max(components.indexOf(">"), components.indexOf("1>"));
        if (redirectIndex == -1) {
            extCommand.addAll(components.subList(0, components.size()));
        } else {
            extCommand.addAll(components.subList(0, redirectIndex));
        }

        ProcessBuilder processBuilder = new ProcessBuilder(extCommand);
        processBuilder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        processBuilder.redirectError(ProcessBuilder.Redirect.INHERIT);
        if (redirectIndex > -1) {
            File stdout = Path.of(components.get(redirectIndex + 1)).toFile();
            stdout.getParentFile().mkdirs();
            try {
                stdout.createNewFile();
            } catch (IOException e) {
                System.out.println("Error creating new file: " + e);
                return null;
            }
            processBuilder.redirectOutput(stdout);
        }
        return processBuilder;
    }
}
