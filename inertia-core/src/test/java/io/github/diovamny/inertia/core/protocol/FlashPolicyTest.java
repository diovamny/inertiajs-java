package io.github.diovamny.inertia.core.protocol;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

class FlashPolicyTest {

    @Test
    void messagesGoOnlyToPageFlashByDefault() {
        var p = FlashPolicy.project(
            Map.of("message", "Saved", "warning", "Careful"), Set.of(), false);

        assertThat(p.pageFlash()).containsExactlyInAnyOrderEntriesOf(
            Map.of("message", "Saved", "warning", "Careful"));
        assertThat(p.flashedErrors()).isNull();
        assertThat(p.mirroredProps()).isEmpty();
    }

    @Test
    void errorsAreSeparatedFromMessagesAndAlwaysExemptFromAllowlist() {
        var p = FlashPolicy.project(
            Map.of("message", "Saved", "errors", Map.of("name", "required")),
            Set.of("message"), false);

        assertThat(p.pageFlash()).containsExactlyEntriesOf(Map.of("message", "Saved"));
        assertThat(p.flashedErrors()).containsExactlyEntriesOf(Map.of("name", "required"));
        assertThat(p.mirroredProps()).isEmpty();
    }

    @Test
    void legacyMirrorCopiesMessagesButNeverErrors() {
        var p = FlashPolicy.project(
            Map.of("message", "Saved", "errors", Map.of("name", "required")),
            Set.of(), true);

        assertThat(p.mirroredProps()).containsExactlyEntriesOf(Map.of("message", "Saved"));
        assertThat(p.flashedErrors()).isNotNull();
    }

    @Test
    void restoreMergeDoesNotClobberValuesWrittenAfterSnapshot() {
        var restored = FlashPolicy.restoreMerge(
            Map.of("new", "later"), Map.of("new", "old", "message", "Saved"));

        assertThat(restored).containsExactlyInAnyOrderEntriesOf(
            Map.of("new", "later", "message", "Saved"));
    }
}
