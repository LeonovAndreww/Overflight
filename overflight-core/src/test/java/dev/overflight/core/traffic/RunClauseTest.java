package dev.overflight.core.traffic;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RunClauseTest {

    /** As the game does it: split at every space, and Tab keeps the empty last word. */
    private static String[] words(String line) {
        return line.split(" ", -1);
    }

    @Test
    @DisplayName("without run the order is left alone")
    void noRun() {
        String[] words = words("spawn airliner_widebody 380 90 smoking");
        assertArrayEquals(words, RunClause.order(words));
        assertNull(RunClause.command(words));
        assertNull(RunClause.command(new String[0]));
    }

    @Test
    @DisplayName("the command is what follows the first run, spaces and later runs included")
    void splitsAtTheFirstRun() {
        String[] words = words("spawn cargo run airspace spawn cargo run say  hi ");
        assertArrayEquals(words("spawn cargo"), RunClause.order(words));
        assertEquals("airspace spawn cargo run say  hi ", RunClause.command(words));
    }

    @Test
    @DisplayName("one leading slash is optional")
    void slash() {
        assertEquals("setblock ~ ~ ~ stone", RunClause.command(words("spawn cargo run /setblock ~ ~ ~ stone")));
        assertEquals("/pos1", RunClause.command(words("spawn cargo run //pos1")));
    }

    @Test
    @DisplayName("nothing after run is an empty command, not a missing one")
    void nothingAfterRun() {
        assertEquals("", RunClause.command(words("spawn cargo run")));
        assertEquals("", RunClause.command(words("spawn cargo run ")));
        assertEquals("", RunClause.command(words("spawn cargo run /")));
    }

    @Test
    @DisplayName("the name is the first word")
    void name() {
        assertEquals("say", RunClause.name("say hi there"));
        assertEquals("stop", RunClause.name("stop"));
        assertEquals("", RunClause.name(""));
    }
}
