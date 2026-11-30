package io.github.diovamny.inertia.core.compat;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class LegacyBootstrapDetectorTest {

    @Test
    void acceptsV3ScriptBootstrap() {
        var html = """
            <div id="app"></div>
            <script type="application/json" data-page="app">{"component":"Home"}</script>
            """;
        assertDoesNotThrow(() -> LegacyBootstrapDetector.assertNotLegacyTemplate(html));
    }

    @Test
    void rejectsLegacyDivAttribute() {
        var html = """
            <div id="app" data-page='{"component":"Home"}'></div>
            """;
        var failure = assertThrows(InertiaLegacyTemplateException.class,
            () -> LegacyBootstrapDetector.assertNotLegacyTemplate(html));
        org.junit.jupiter.api.Assertions.assertTrue(failure.getMessage().contains("v3-only"));
        org.junit.jupiter.api.Assertions.assertTrue(failure.getMessage().contains("migration-from-inertia-v1-v2.md"));
    }

    @Test
    void ignoresNullAndUnrelatedTemplates() {
        assertDoesNotThrow(() -> LegacyBootstrapDetector.assertNotLegacyTemplate(null));
        assertDoesNotThrow(() -> LegacyBootstrapDetector.assertNotLegacyTemplate("<html></html>"));
    }
}
