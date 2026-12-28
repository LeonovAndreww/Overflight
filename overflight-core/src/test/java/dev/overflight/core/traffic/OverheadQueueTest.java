package dev.overflight.core.traffic;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OverheadQueueTest {

    @Test
    @DisplayName("each entry comes out once, at its tick and not before")
    void comesOutOnceWhenDue() {
        OverheadQueue<String> queue = new OverheadQueue<String>();
        queue.add(100L, "crate");
        assertTrue(queue.takeDue(99L).isEmpty());
        assertEquals(Collections.singletonList("crate"), queue.takeDue(100L));
        assertTrue(queue.takeDue(101L).isEmpty());
    }

    @Test
    @DisplayName("a skipped tick loses nothing, and the order is by time, then by order added")
    void lateAndInOrder() {
        OverheadQueue<String> queue = new OverheadQueue<String>();
        queue.add(30L, "c");
        queue.add(10L, "a");
        queue.add(30L, "d");
        queue.add(20L, "b");
        queue.add(90L, "later");
        assertEquals(Arrays.asList("a", "b", "c", "d"), queue.takeDue(50L));
        assertEquals(1, queue.size());
    }

    @Test
    @DisplayName("acting on what came due may order more")
    void addingWhileActing() {
        OverheadQueue<String> queue = new OverheadQueue<String>();
        queue.add(1L, "first");
        for (String what : queue.takeDue(1L)) {
            queue.add(1L, what + " again");
        }
        assertEquals(Collections.singletonList("first again"), queue.takeDue(1L));
    }

    @Test
    @DisplayName("the oldest go past the limit, and clearing says how many were waiting")
    void boundedAndCleared() {
        OverheadQueue<Integer> queue = new OverheadQueue<Integer>();
        for (int i = 0; i <= OverheadQueue.MAX_WAITING; i++) {
            queue.add(5L, i);
        }
        assertEquals(OverheadQueue.MAX_WAITING, queue.size());
        assertEquals(1, queue.takeDue(5L).get(0));
        queue.add(5L, 7);
        assertEquals(1, queue.clear());
        assertEquals(0, queue.size());
    }
}
