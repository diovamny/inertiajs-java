package io.github.diovamny.spring.inertia.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * A04.2 / A04.3: the initial HTML document yields the same page object as its
 * JSON twin, and the utilities distinguish an absent key, an explicit null and
 * a big-integer marker whose digits must survive unrounded.
 */
class InertiaPageFromHtmlTest {

    private static final String PAYLOAD =
        "{\"component\":\"Users/Index\",\"props\":{"
            + "\"total\":3,\"empty\":null,"
            + "\"id\":{\"$bigint\":\"9007199254740993\"},"
            + "\"safe\":42,\"nested\":{\"a\":[1,{\"b\":null}]}},"
            + "\"url\":\"/users\",\"version\":\"v1\","
            + "\"flash\":{\"message\":\"Saved\"}}";

    private static String bootstrap(String payload) {
        return "<!doctype html><html><head><title>App</title></head><body>"
            + "<div id=\"app\"></div>"
            + "<script type=\"application/json\" data-page=\"app\">" + payload + "</script>"
            + "</body></html>";
    }

    @Test
    void fromHtmlParsesTheSameObjectAsTheJsonTwin() {
        var html = bootstrap(PAYLOAD);

        var fromHtml = InertiaPage.fromHtml(html);
        var fromJson = InertiaPage.fromJson(PAYLOAD);

        assertThat(fromHtml.component()).isEqualTo(fromJson.component());
        assertThat(fromHtml.props()).isEqualTo(fromJson.props());
        assertThat(fromHtml.url()).isEqualTo(fromJson.url());
        assertThat(fromHtml.version()).isEqualTo(fromJson.version());
        assertThat(fromHtml.flash()).isEqualTo(fromJson.flash());
    }

    @Test
    void fromHtmlAcceptsACustomMapper() {
        var html = bootstrap(PAYLOAD);

        var page = InertiaPage.fromHtml(html,
            new tools.jackson.databind.ObjectMapper());

        assertThat(page.component()).isEqualTo("Users/Index");
        assertThat(page.props()).containsEntry("total", 3);
    }

    @Test
    void absentNullAndBigIntAreDistinguished() {
        var page = InertiaPage.fromHtml(bootstrap(PAYLOAD));

        // Absent: the key is not present at all.
        assertThat(page.hasProp("missing")).isFalse();
        page.assertNoProp("missing");

        // Explicit null: present, and null.
        assertThat(page.hasProp("empty")).isTrue();
        page.assertPropIsNull("empty");

        // Big integer: digits survive exactly, with no rounding.
        page.assertBigIntProp("id", "9007199254740993");
        assertThat(page.prop("safe")).isEqualTo(42);

        // Nested null inside a list inside a map.
        page.assertPropIsNull("nested.a[1].b");
    }

    @Test
    void bigIntAssertionFailsOnAPlainNumber() {
        var page = InertiaPage.fromHtml(bootstrap(PAYLOAD));

        assertThatThrownBy(() -> page.assertBigIntProp("safe", "42"))
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("$bigint marker");
    }

    @Test
    void bigIntAssertionFailsOnMismatchedDigits() {
        var page = InertiaPage.fromHtml(bootstrap(PAYLOAD));

        assertThatThrownBy(() -> page.assertBigIntProp("id", "9007199254740992"))
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("9007199254740993");
    }

    @Test
    void nullAssertionFailsForAnAbsentKey() {
        var page = InertiaPage.fromHtml(bootstrap(PAYLOAD));

        assertThatThrownBy(() -> page.assertPropIsNull("missing"))
            .isInstanceOf(AssertionError.class)
            .hasMessageContaining("absent");
    }

    @Test
    void fromHtmlRejectsADocumentWithoutTheBootstrap() {
        assertThatThrownBy(() -> InertiaPage.fromHtml("<html><body>plain</body></html>"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("bootstrap");
    }
}
