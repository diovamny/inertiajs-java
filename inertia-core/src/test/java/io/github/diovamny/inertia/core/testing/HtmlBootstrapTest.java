package io.github.diovamny.inertia.core.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** A04.2: the v3 bootstrap script tag is extracted exactly as embedded. */
class HtmlBootstrapTest {

    private static final String PAYLOAD =
        "{\"component\":\"Users/Index\",\"props\":{\"total\":3},\"url\":\"/users\",\"version\":\"v1\"}";

    @Test
    void extractsTheJsonFromTheV3ScriptTag() {
        var html = "<!doctype html><html><head><title>App</title></head><body>"
            + "<div id=\"app\"></div>"
            + "<script type=\"application/json\" data-page=\"app\">" + PAYLOAD + "</script>"
            + "</body></html>";

        assertThat(HtmlBootstrap.pageJson(html)).isEqualTo(PAYLOAD);
    }

    @Test
    void acceptsTheAlternativeAttributeOrder() {
        var html = "<script data-page=\"app\" type=\"application/json\">" + PAYLOAD + "</script>";

        assertThat(HtmlBootstrap.pageJson(html)).isEqualTo(PAYLOAD);
    }

    @Test
    void keepsEscapedContentAndInnerBracesVerbatim() {
        var payload = "{\"props\":{\"html\":\"<div>a</div>\",\"nested\":{\"a\":[1,2]}}}";
        var html = "<script type=\"application/json\" data-page=\"app\">" + payload + "</script>";

        assertThat(HtmlBootstrap.pageJson(html)).isEqualTo(payload);
    }

    @Test
    void detectsPresenceAndAbsence() {
        var present = "<script type=\"application/json\" data-page=\"app\">{}</script>";
        assertThat(HtmlBootstrap.hasPageJson(present)).isTrue();
        assertThat(HtmlBootstrap.hasPageJson("<html><body>nothing</body></html>")).isFalse();
        assertThat(HtmlBootstrap.pageJson(present)).isEqualTo("{}");
    }

    @Test
    void rejectsADocumentWithoutTheV3Tag() {
        assertThatThrownBy(() -> HtmlBootstrap.pageJson("<html><body>plain</body></html>"))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("no Inertia v3 bootstrap script tag");
    }

    @Test
    void rejectsTheLegacyV1V2Root() {
        var legacy = "<div id=\"app\" data-page='{\"component\":\"X\"}'></div>";
        assertThat(HtmlBootstrap.isLegacy(legacy)).isTrue();
        assertThatThrownBy(() -> HtmlBootstrap.pageJson(legacy))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("legacy v1/v2");
    }

    @Test
    void rejectsNullOrBlankDocuments() {
        assertThatThrownBy(() -> HtmlBootstrap.pageJson(null))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> HtmlBootstrap.pageJson("   "))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
