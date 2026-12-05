package io.github.diovamny.inertia.tck;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.diovamny.inertia.core.head.HeadBuilder;
import io.github.diovamny.inertia.core.http.InertiaHeaders;
import io.github.diovamny.inertia.core.model.LiveChannel;
import io.github.diovamny.inertia.core.protocol.RedirectClassifier;

/**
 * TCK-level checks for the v3.11 wire primitives (client line 3.11.0):
 * encrypted-private channels, parameterized channel names, X-Socket-Id and
 * the escaped HTML-string serverHead payload. The HTTP execution of these
 * primitives is certified by the adapter suites and the E2E matrix.
 */
class V3_11ProtocolTckTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void encryptedPrivateChannelIsOnTheWire() throws Exception {
        var channel = LiveChannel.encryptedPrivate("orders.{orderId}");
        assertThat(mapper.readTree(mapper.writeValueAsString(channel))
            .get("type").asText()).isEqualTo("encrypted-private");
        assertThat(channel.name()).isEqualTo("orders.{orderId}");
    }

    @Test
    void channelParametersResolve() {
        assertThat(LiveChannel.resolve("orders.{orderId}.items", Map.of("orderId", 42)))
            .isEqualTo("orders.42.items");
    }

    @Test
    void socketIdHeaderIsCanonical() {
        assertThat(InertiaHeaders.X_SOCKET_ID).isEqualTo("X-Socket-Id");
    }

    @Test
    void queryRedirectRequiresSeeOther() {
        assertThat(RedirectClassifier.requiresSeeOther("QUERY")).isTrue();
        assertThat(RedirectClassifier.requiresSeeOther("PUT")).isTrue();
        assertThat(RedirectClassifier.requiresSeeOther("GET")).isFalse();
    }

    @Test
    void serverHeadIsAnEscapedHtmlString() {
        var html = new HeadBuilder().title("A & B").meta("description", "\"<script>").toHtmlList();
        assertThat(html).allSatisfy((element) -> assertThat(element).isNotBlank());
        assertThat(html.get(0)).contains("data-inertia=\"title\"").contains("A &amp; B");
        assertThat(html).anySatisfy((element) -> assertThat(element)
            .contains("data-inertia=\"meta-description\"")
            .contains("&quot;&lt;script&gt;"));
    }
}
