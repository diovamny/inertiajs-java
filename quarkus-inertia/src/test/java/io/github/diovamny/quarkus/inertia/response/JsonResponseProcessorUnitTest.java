package io.github.diovamny.quarkus.inertia.response;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.diovamny.inertia.core.model.PageObject;
import io.github.diovamny.quarkus.inertia.config.InertiaConfig;
import io.github.diovamny.quarkus.inertia.metrics.InertiaMetrics;
import io.github.diovamny.quarkus.inertia.qute.QuteSerializer;
import io.smallrye.mutiny.Uni;

/** Pure unit coverage for the Inertia JSON response decoration. */
class JsonResponseProcessorUnitTest {

    private PageObject page;
    private JsonResponseProcessor processor;

    @BeforeEach
    void setUp() {
        var serializer = mock(QuteSerializer.class);
        var config = mock(InertiaConfig.class);
        lenient().when(serializer.serialize(org.mockito.ArgumentMatchers.any()))
            .thenReturn(Uni.createFrom().item("{\"component\":\"Users/Index\"}"));
        lenient().when(config.maxPageBytes()).thenReturn(10_000_000L);
        lenient().when(config.pageSizeWarningBytes()).thenReturn(8_000_000L);

        page = mock(PageObject.class);
        lenient().when(page.component()).thenReturn("Users/Index");
        lenient().when(page.version()).thenReturn("v1");

        processor = new JsonResponseProcessor(serializer, config);
        processor.metrics = InertiaMetrics.noop();
    }

    @Test
    void serializesAndDecoratesJson() {
        assertThat(processor.serialize(page).await().indefinitely()).contains("Users/Index");
        assertThat(processor.serializeSync(page)).contains("Users/Index");
    }

    @Test
    void writeBuildsOkResponseWithInertiaHeaders() {
        var response = processor.writeSync(page, 200);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeaderString("X-Inertia")).isEqualTo("true");
        assertThat(response.getHeaderString("X-Inertia-Component")).isEqualTo("Users/Index");
        assertThat(response.getHeaderString("X-Inertia-Version")).isEqualTo("v1");
        assertThat(response.getHeaderString("Vary"))
            .contains("X-Inertia")
            .contains("X-Inertia-Version")
            .contains("X-Inertia-Partial-Component")
            .contains("X-Inertia-Partial-Data")
            .contains("X-Inertia-Partial-Except");
    }

    @Test
    void writeBuildsNonOkStatusAndReactiveVariant() {
        var response = processor.writeSync(page, 303);
        assertThat(response.getStatus()).isEqualTo(303);
        var reactive = processor.write(page).await().indefinitely();
        assertThat(reactive.getStatus()).isEqualTo(200);
        assertThat(reactive.getHeaderString("X-Inertia-Version")).isEqualTo("v1");
        assertThat(reactive.getHeaderString("Vary")).contains("X-Inertia-Version");
        assertThat(processor.write(page, 422).await().indefinitely().getStatus()).isEqualTo(422);
    }
}
