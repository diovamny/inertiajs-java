package io.github.diovamny.inertia.core.protocol;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StateChangingMethodsTest {

    @Test
    void queryRequiresSeeOther() {
        assertTrue(StateChangingMethods.requiresSeeOther("QUERY"));
        assertTrue(StateChangingMethods.requiresSeeOther("query"));
        assertFalse(StateChangingMethods.requiresSeeOther("POST"));
        assertTrue(StateChangingMethods.requiresSeeOther("PUT"));
        assertTrue(StateChangingMethods.requiresSeeOther("PATCH"));
        assertTrue(StateChangingMethods.requiresSeeOther("DELETE"));
    }

    @Test
    void stateChangingIncludesPost() {
        assertTrue(StateChangingMethods.isStateChanging("POST"));
        assertTrue(StateChangingMethods.isStateChanging("QUERY"));
        assertFalse(StateChangingMethods.isStateChanging("GET"));
    }

    @Test
    void safeMethodsDoNot() {
        assertFalse(StateChangingMethods.requiresSeeOther("GET"));
        assertFalse(StateChangingMethods.requiresSeeOther("HEAD"));
        assertFalse(StateChangingMethods.requiresSeeOther("OPTIONS"));
    }

    @Test
    void queryIsNotSafe() {
        assertFalse(StateChangingMethods.isSafe("QUERY"));
        assertTrue(StateChangingMethods.isSafe("GET"));
    }
}
