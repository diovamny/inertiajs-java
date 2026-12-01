package io.github.diovamny.quarkus.inertia.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.quarkus.runtime.StartupEvent;

/** Pure unit coverage for startup configuration guardrails. */
class InertiaConfigValidatorUnitTest {

    private InertiaConfig config;
    private InertiaConfigValidator validator;

    @BeforeEach
    void setUp() {
        config = mock(InertiaConfig.class);
        lenient().when(config.rootTemplate()).thenReturn("index.html");
        lenient().when(config.versionStrategy()).thenReturn("sha256");
        lenient().when(config.csrfRefreshPolicy()).thenReturn("lazy");
        lenient().when(config.maxPageBytes()).thenReturn(1_000_000L);
        lenient().when(config.pageSizeWarningBytes()).thenReturn(800_000L);
        lenient().when(config.ssrEnabled()).thenReturn(false);
        lenient().when(config.ssrRemoteEnabled()).thenReturn(false);
        lenient().when(config.ssrAllowedHosts()).thenReturn(Optional.of(List.of()));
        lenient().when(config.sessionEnabled()).thenReturn(true);
        lenient().when(config.jpaGuardrailMode()).thenReturn("warn");
        lenient().when(config.jpaGuardrailDepth()).thenReturn("shallow");
        lenient().when(config.jpaGuardrailMaxDepth()).thenReturn(3);
        lenient().when(config.jpaGuardrailCollectionSampleLimit()).thenReturn(20);
        lenient().when(config.securityMode()).thenReturn(Optional.empty());
        lenient().when(config.csrfEnabled()).thenReturn(Optional.empty());
        lenient().when(config.securityFailOnFallback()).thenReturn(false);
        lenient().when(config.securityAllowDisabledInProduction()).thenReturn(false);
        lenient().when(config.securityCookieSameSite()).thenReturn("Lax");
        lenient().when(config.securityLoginUrl()).thenReturn("/login");
        lenient().when(config.securityCsrfFailurePath()).thenReturn("/");
        lenient().when(config.securityReactiveCsrfPaths()).thenReturn(Optional.of(List.of()));
        validator = new InertiaConfigValidator(config);
    }

    private void validate() {
        validator.onStart(new StartupEvent());
    }

    @Test
    void acceptsValidConfiguration() {
        assertThatCode(this::validate).doesNotThrowAnyException();
    }

    @Test
    void rejectsBlankRootTemplateAndUnknownStrategy() {
        when(config.rootTemplate()).thenReturn(" ");
        assertThatThrownBy(this::validate).isInstanceOf(IllegalStateException.class);
        when(config.rootTemplate()).thenReturn("index.html");
        when(config.versionStrategy()).thenReturn("legacy");
        assertThatThrownBy(this::validate).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsInvalidCsrfRefreshAndPageLimits() {
        when(config.csrfRefreshPolicy()).thenReturn("sometimes");
        assertThatThrownBy(this::validate).isInstanceOf(IllegalArgumentException.class);
        when(config.csrfRefreshPolicy()).thenReturn("lazy");
        when(config.maxPageBytes()).thenReturn(0L);
        assertThatThrownBy(this::validate).isInstanceOf(IllegalArgumentException.class);
        when(config.maxPageBytes()).thenReturn(-1L);
        when(config.pageSizeWarningBytes()).thenReturn(0L);
        assertThatThrownBy(this::validate).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsInvalidJpaGuardrailSettings() {
        when(config.jpaGuardrailMode()).thenReturn("boom");
        assertThatThrownBy(this::validate).isInstanceOf(IllegalArgumentException.class);
        when(config.jpaGuardrailMode()).thenReturn("warn");
        when(config.jpaGuardrailDepth()).thenReturn("deep");
        assertThatThrownBy(this::validate).isInstanceOf(IllegalArgumentException.class);
        when(config.jpaGuardrailDepth()).thenReturn("shallow");
        when(config.jpaGuardrailMaxDepth()).thenReturn(11);
        assertThatThrownBy(this::validate).isInstanceOf(IllegalArgumentException.class);
        when(config.jpaGuardrailMaxDepth()).thenReturn(3);
        when(config.jpaGuardrailCollectionSampleLimit()).thenReturn(0);
        assertThatThrownBy(this::validate).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsInvalidSecuritySettings() {
        when(config.securityMode()).thenReturn(Optional.of("bogus"));
        assertThatThrownBy(this::validate).isInstanceOf(IllegalArgumentException.class);
        when(config.securityMode()).thenReturn(Optional.empty());
        when(config.securityCookieSameSite()).thenReturn("Sometimes");
        assertThatThrownBy(this::validate).isInstanceOf(IllegalArgumentException.class);
        when(config.securityCookieSameSite()).thenReturn("Strict");
        when(config.securityLoginUrl()).thenReturn(" ");
        assertThatThrownBy(this::validate).isInstanceOf(IllegalArgumentException.class);
    }
}
