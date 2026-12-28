package dev.overflight.core.traffic;

import java.util.Arrays;

/**
 * The "run &lt;command&gt;" at the end of an order, for the games whose commands
 * arrive as nothing but words: Minecraft 1.12.2 and older.
 */
public final class RunClause {
    private RunClause() {}

    /** The words before the first "run"; all of them if there is none. */
    public static String[] order(String[] words) {
        int run = indexOfRun(words);
        return run < 0 ? words : Arrays.copyOf(words, run);
    }

    /**
     * Everything after the first "run", spacing kept and a leading slash dropped.
     * Null if there is no "run", empty if nothing follows it.
     */
    public static String command(String[] words) {
        int run = indexOfRun(words);
        if (run < 0) {
            return null;
        }
        StringBuilder command = new StringBuilder();
        for (int i = run + 1; i < words.length; i++) {
            if (i > run + 1) {
                command.append(' ');
            }
            command.append(words[i]);
        }
        return command.length() > 0 && command.charAt(0) == '/' ? command.substring(1) : command.toString();
    }

    /** The name a command is registered under: its first word. */
    public static String name(String command) {
        int space = command.indexOf(' ');
        return space < 0 ? command : command.substring(0, space);
    }

    private static int indexOfRun(String[] words) {
        return Arrays.asList(words).indexOf("run");
    }
}
