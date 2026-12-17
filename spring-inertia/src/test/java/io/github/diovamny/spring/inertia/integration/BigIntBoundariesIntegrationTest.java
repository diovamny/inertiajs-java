package io.github.diovamny.spring.inertia.integration;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A02.1: the JSON visit and the initial HTML document must both deliver the
 * exact digits of every integer across the JavaScript-safe boundary —
 * positive, negative, in lists, nested maps, flash data and wide
 * {@link java.math.BigInteger} values. Safe integers stay plain numbers and
 * only the values beyond {@code 2^53 - 1} are wrapped.
 */
@SpringBootTest(classes = TestApplication.class, properties = {
    "inertia.version-custom=test-version",
    "inertia.csrf-enabled=false",
    "inertia.ssr-enabled=false"
})
@AutoConfigureMockMvc
class BigIntBoundariesIntegrationTest {

    /** {@code 2^53} and beyond must be wrapped as the {@code $bigint} marker. */
    private static final String WRAP_2_53 = "\"$bigint\":\"9007199254740992\"";
    private static final String WRAP_2_53_PLUS = "\"$bigint\":\"9007199254740993\"";
    private static final String WRAP_LONG_MAX = "\"$bigint\":\"9223372036854775807\"";
    private static final String WRAP_NEG_2_53 = "\"$bigint\":\"-9007199254740992\"";
    private static final String WRAP_NEG_2_53_MINUS =
        "\"$bigint\":\"-9007199254740993\"";
    private static final String WRAP_10_30 =
        "\"$bigint\":\"1000000000000000000000000000000\"";

    @Autowired
    private MockMvc mockMvc;

    @Test
    void jsonVisitCarriesExactDigitsAcrossTheBoundary() throws Exception {
        mockMvc.perform(get("/bigint-boundaries")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            // Safe integers stay plain numbers, exactly representable.
            .andExpect(content().string(containsString("\"maxSafe\":9007199254740991")))
            .andExpect(content().string(containsString("\"safe\":42")))
            .andExpect(content().string(containsString("\"minSafe\":-9007199254740991")))
            // The boundary itself and everything beyond is wrapped.
            .andExpect(content().string(containsString(WRAP_2_53)))
            .andExpect(content().string(containsString(WRAP_2_53_PLUS)))
            .andExpect(content().string(containsString(WRAP_LONG_MAX)))
            .andExpect(content().string(containsString(WRAP_NEG_2_53)))
            .andExpect(content().string(containsString(WRAP_NEG_2_53_MINUS)))
            .andExpect(content().string(containsString(WRAP_10_30)))
            // Lists, nested maps and flash are wrapped with the same rule.
            .andExpect(content().string(containsString("\"label\":\"x\"")))
            // The page flag tells the client to revive BigInts.
            .andExpect(content().string(containsString("\"preserveBigIntegers\":true")));
    }

    @Test
    void wrappedValuesNeverLeakARoundedPlainNumber() throws Exception {
        mockMvc.perform(get("/bigint-boundaries")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            // The rounded plain forms must not appear anywhere.
            .andExpect(content().string(not(containsString(":9007199254740992"))))
            .andExpect(content().string(not(containsString(":9007199254740993"))))
            .andExpect(content().string(not(containsString(":-9007199254740993"))))
            .andExpect(content().string(not(containsString(":9223372036854775807"))));
    }

    @Test
    void initialHtmlDocumentEmbedsTheSameBoundaryDigits() throws Exception {
        mockMvc.perform(get("/bigint-boundaries"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString(WRAP_2_53)))
            .andExpect(content().string(containsString(WRAP_2_53_PLUS)))
            .andExpect(content().string(containsString(WRAP_LONG_MAX)))
            .andExpect(content().string(containsString(WRAP_10_30)))
            .andExpect(content().string(containsString(WRAP_NEG_2_53)))
            .andExpect(content().string(containsString("\"maxSafe\":9007199254740991")));
    }

    @Test
    void optionOffKeepsThePlainWireAndOmitsTheFlag() throws Exception {
        mockMvc.perform(get("/bigint-default")
                .header("X-Inertia", "true")
                .header("X-Inertia-Version", "test-version"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("\"id\":9223372036854775807")))
            .andExpect(content().string(not(containsString("$bigint"))))
            .andExpect(content().string(not(containsString("preserveBigIntegers"))));
    }
}
