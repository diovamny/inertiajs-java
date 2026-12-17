package io.github.diovamny.inertia.core.ssr;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * A03.5: sidecar-reported browserApi/sourceLocation are carried in a typed,
 * server-side holder. The holder never reaches clients by itself.
 */
class SsrDiagnosticsTest {

    @Test
    void emptyHolderIsNotPresent() {
        assertThat(SsrDiagnostics.EMPTY.present()).isFalse();
        assertThat(SsrDiagnostics.EMPTY.browserApi()).isNull();
        assertThat(SsrDiagnostics.EMPTY.sourceLocation()).isNull();
    }

    @Test
    void parsesReportedFieldsAndTrimsBlanks() {
        var details = SsrDiagnostics.of("  chromium  ", " Welcome.vue:12 ");
        assertThat(details.present()).isTrue();
        assertThat(details.browserApi()).isEqualTo("chromium");
        assertThat(details.sourceLocation()).isEqualTo("Welcome.vue:12");
    }

    @Test
    void blankOrNullFieldsAreAbsent() {
        var details = SsrDiagnostics.of("  ", null);
        assertThat(details.present()).isFalse();
        assertThat(details.browserApi()).isNull();
    }

    @Test
    void toStringIsSafeForServerLogsOnly() {
        var details = SsrDiagnostics.of("chromium", "app.ts:7");
        assertThat(details.toString())
            .contains("browserApi=chromium")
            .contains("sourceLocation=app.ts:7");
    }
}
