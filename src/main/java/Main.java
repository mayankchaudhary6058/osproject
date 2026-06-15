import builtins.Builtin;
import builtins.BuiltinRegistry;

import org.jline.reader.LineReader;
import org.jline.reader.LineReaderBuilder;
import org.jline.terminal.TerminalBuilder;

import records.ParsedCommand;
import records.Redirect;

import shell.BuiltinCompleter;
import shell.CompleteWidget;
import shell.InputParser;
import shell.PathResolver;

import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.List;
import java.util.Objects;

public class Main {
    private static int jobCounter = 0;

    public static void main(String[] args) throws Exception {
        BuiltinCompleter completer = new BuiltinCompleter();
        LineReader reader =
                LineReaderBuilder.builder()
                        .terminal(TerminalBuilder.terminal())
                        .option(LineReader.Option.DISABLE_EVENT_EXPANSION, true)
                        .build();
        reader.getKeyMaps().get(LineReader.MAIN).bind(new CompleteWidget(reader, completer), "\t");
        while (true) {
            String input = reader.readLine("$ ");
            ParsedCommand parsed = InputParser.parse(input);
            if (parsed.tokens().isEmpty()) {
                continue;
            }
            String cmd = parsed.tokens().getFirst();
            Builtin builtin = BuiltinRegistry.get(cmd);
            if (Objects.nonNull(builtin)) {
                executeBuiltin(builtin, parsed.tokens().subList(1, parsed.tokens().size()), parsed);
            } else {
                executeExternal(parsed);
            }
        }
    }

    private static void executeBuiltin(Builtin builtin, List<String> args, ParsedCommand parsed)
            throws Exception {
        PrintStream originalOut = System.out;
        PrintStream originalErr = System.err;
        try {
            if (parsed.hasStdoutRedirect())
                System.setOut(
                        new PrintStream(
                                new FileOutputStream(
                                        parsed.stdout().file(), parsed.stdout().isAppend())));
            if (parsed.hasStderrRedirect())
                System.setErr(
                        new PrintStream(
                                new FileOutputStream(
                                        parsed.stderr().file(), parsed.stderr().isAppend())));
            builtin.execute(args);
        } finally {
            System.setOut(originalOut);
            System.setErr(originalErr);
        }
    }

    private static void executeExternal(ParsedCommand parsed) throws Exception {
        String cmd = parsed.tokens().getFirst();
        String path = PathResolver.findInPath(cmd);
        if (Objects.isNull(path)) {
            System.out.println(cmd + ": command not found");
            return;
        }
        ProcessBuilder pb = new ProcessBuilder(parsed.tokens()).inheritIO();
        if (parsed.hasStdoutRedirect())
            pb.redirectOutput(toProcessBuilderRedirect(parsed.stdout()));
        if (parsed.hasStderrRedirect()) pb.redirectError(toProcessBuilderRedirect(parsed.stderr()));
        Process process = pb.start();
        if (parsed.background()) {
            System.out.println("[" + (++jobCounter) + "] " + process.pid());
        } else {
            process.waitFor();
        }
    }

    private static ProcessBuilder.Redirect toProcessBuilderRedirect(Redirect redirect) {
        return redirect.isAppend()
                ? ProcessBuilder.Redirect.appendTo(new File(redirect.file()))
                : ProcessBuilder.Redirect.to(new File(redirect.file()));
    }
}
