package io.github.diovamny.inertia.core.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

class LiveChannelTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void serializesPublicChannel() throws Exception {
        var json = mapper.writeValueAsString(LiveChannel.publicChannel("orders.1"));
        assertThat(json).isEqualTo("{\"name\":\"orders.1\",\"type\":\"public\"}");
    }

    @Test
    void serializesPrivateChannel() throws Exception {
        var json = mapper.writeValueAsString(LiveChannel.privateChannel("orders.1"));
        assertThat(json).isEqualTo("{\"name\":\"orders.1\",\"type\":\"private\"}");
    }

    @Test
    void serializesPresenceChannel() throws Exception {
        var json = mapper.writeValueAsString(LiveChannel.presence("chat.room.1"));
        assertThat(json).isEqualTo("{\"name\":\"chat.room.1\",\"type\":\"presence\"}");
    }

    @Test
    void serializesEncryptedPrivateChannel() throws Exception {
        var json = mapper.writeValueAsString(LiveChannel.encryptedPrivate("orders.1"));
        assertThat(json).isEqualTo("{\"name\":\"orders.1\",\"type\":\"encrypted-private\"}");
    }

    @Test
    void serializesCustomType() throws Exception {
        var json = mapper.writeValueAsString(LiveChannel.of("my.channel", "custom-type", null));
        assertThat(json).isEqualTo("{\"name\":\"my.channel\",\"type\":\"custom-type\"}");
    }

    @Test
    void serializesParams() throws Exception {
        var params = new java.util.LinkedHashMap<String, Object>();
        params.put("limit", 10);
        params.put("active", true);
        params.put("label", "recent");
        var channel = LiveChannel.of("orders.1", "public", params);
        var json = mapper.writeValueAsString(channel);
        assertThat(json).isEqualTo(
            "{\"name\":\"orders.1\",\"type\":\"public\",\"params\":{\"limit\":10,\"active\":true,\"label\":\"recent\"}}");
    }

    @Test
    void omitsParamsWhenNull() throws Exception {
        var json = mapper.writeValueAsString(LiveChannel.of("orders.1", "public", null));
        assertThat(json).isEqualTo("{\"name\":\"orders.1\",\"type\":\"public\"}");
    }

    @Test
    void resolvesChannelParameters() {
        assertThat(LiveChannel.resolve("orders.{orderId}.items", Map.of("orderId", 42)))
            .isEqualTo("orders.42.items");
    }

    @Test
    void identityIsTypePlusName() {
        assertThat(LiveChannel.publicChannel("orders.1").identity()).isEqualTo("public:orders.1");
        assertThat(LiveChannel.privateChannel("chat").identity()).isEqualTo("private:chat");
    }

    @Test
    void rejectsNullName() {
        assertThatThrownBy(() -> LiveChannel.of(null, "public", null))
            .isInstanceOf(InertiaConfigurationException.class);
    }

    @Test
    void rejectsBlankType() {
        assertThatThrownBy(() -> LiveChannel.of("orders.1", "   ", null))
            .isInstanceOf(InertiaConfigurationException.class);
    }

    @Test
    void rejectsLeadingTrailingWhitespace() {
        assertThatThrownBy(() -> LiveChannel.of(" orders.1 ", "public", null))
            .isInstanceOf(InertiaConfigurationException.class);
        assertThatThrownBy(() -> LiveChannel.of("orders.1", " public ", null))
            .isInstanceOf(InertiaConfigurationException.class);
    }

    @Test
    void rejectsControlCharacters() {
        assertThatThrownBy(() -> LiveChannel.of("orders\n.1", "public", null))
            .isInstanceOf(InertiaConfigurationException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void rejectsNonStringParamsKey() {
        var bad = (Map<String, Object>) (Map<?, ?>) java.util.Collections.singletonMap(1, "x");
        assertThatThrownBy(() -> LiveChannel.of("c", "public", bad))
            .isInstanceOf(InertiaConfigurationException.class);
    }

    @Test
    void rejectsNonFiniteNumber() {
        assertThatThrownBy(() -> LiveChannel.of("c", "public", Map.of("n", Double.NaN)))
            .isInstanceOf(InertiaConfigurationException.class);
        assertThatThrownBy(() -> LiveChannel.of("c", "public", Map.of("n", Double.POSITIVE_INFINITY)))
            .isInstanceOf(InertiaConfigurationException.class);
    }

    @Test
    void rejectsCyclicParams() {
        var map = new java.util.HashMap<String, Object>();
        map.put("self", map);
        assertThatThrownBy(() -> LiveChannel.of("c", "public", map))
            .isInstanceOf(InertiaConfigurationException.class);
    }

    @Test
    void paramsAreDefensivelyCopiedAndImmutable() {
        var inner = new java.util.HashMap<String, Object>();
        inner.put("v", 1);
        var outer = new java.util.HashMap<String, Object>();
        outer.put("nested", inner);
        var channel = LiveChannel.of("c", "public", outer);
        inner.put("v", 999);
        assertThat(channel.params().get("nested")).isNotEqualTo(999);
        assertThatThrownBy(() -> channel.params().put("x", 1))
            .isInstanceOf(java.lang.UnsupportedOperationException.class);
    }
}
