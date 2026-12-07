package io.github.diovamny.inertia.core.protocol;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StateChangingMethodsTest {

    @Test
    void queryRequiresSeeOther() {
        assertTrue(HttpMethodSemantics.requiresSeeOther("QUERY"));
        assertTrue(HttpMethodSemantics.requiresSeeOther("query"));
        assertFalse(HttpMethodSemantics.requiresSeeOther("POST"));
        assertTrue(HttpMethodSemantics.requiresSeeOther("PUT"));
        assertTrue(HttpMethodSemantics.requiresSeeOther("PATCH"));
        assertTrue(HttpMethodSemantics.requiresSeeOther("DELETE"));
    }

    @Test
    void queryIsNotStateChanging() {
        assertTrue(HttpMethodSemantics.isStateChanging("POST"));
        assertTrue(HttpMethodSemantics.isStateChanging("PUT"));
        assertTrue(HttpMethodSemantics.isStateChanging("PATCH"));
        assertTrue(HttpMethodSemantics.isStateChanging("DELETE"));
        assertFalse(HttpMethodSemantics.isStateChanging("QUERY"));
        assertFalse(HttpMethodSemantics.isStateChanging("GET"));
        assertFalse(HttpMethodSemantics.isUnsafe("QUERY"));
    }

    @Test
    void queryIsSafe() {
        assertTrue(HttpMethodSemantics.isSafe("QUERY"));
        assertTrue(HttpMethodSemantics.isSafe("GET"));
        assertTrue(HttpMethodSemantics.isSafe("HEAD"));
        assertTrue(HttpMethodSemantics.isSafe("OPTIONS"));
        assertTrue(HttpMethodSemantics.isSafe("TRACE"));
        assertFalse(HttpMethodSemantics.isSafe("POST"));
    }

    @Test
    void querySupportsValidationWithoutBeingUnsafe() {
        assertTrue(HttpMethodSemantics.supportsInertiaValidation("QUERY"));
        assertTrue(HttpMethodSemantics.supportsInertiaValidation("POST"));
        assertTrue(HttpMethodSemantics.supportsInertiaValidation("PUT"));
        assertTrue(HttpMethodSemantics.supportsInertiaValidation("PATCH"));
        assertTrue(HttpMethodSemantics.supportsInertiaValidation("DELETE"));
        assertFalse(HttpMethodSemantics.supportsInertiaValidation("GET"));
        assertFalse(HttpMethodSemantics.isUnsafe("QUERY"));
    }

    @Test
    @SuppressWarnings("deprecation")
    void deprecatedFacadeDelegates() {
        assertTrue(StateChangingMethods.requiresSeeOther("QUERY"));
        assertFalse(StateChangingMethods.isStateChanging("QUERY"));
        assertTrue(StateChangingMethods.isSafe("QUERY"));
    }
}
