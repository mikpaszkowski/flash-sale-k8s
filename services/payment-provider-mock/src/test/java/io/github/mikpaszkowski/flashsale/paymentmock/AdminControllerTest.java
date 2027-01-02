package io.github.mikpaszkowski.flashsale.paymentmock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
class AdminControllerTest {

    private static final String DEFAULTS = """
            {"authorize":{"latencyP50Ms":80,"latencyP99Ms":300,"errorRate":0.0,"outage":false},
             "capture":{"latencyP50Ms":120,"latencyP99Ms":500,"errorRate":0.0,"outage":false}}""";

    @Autowired
    private MockMvc mvc;

    @AfterEach
    void restoreDefaults() throws Exception {
        change(DEFAULTS).andExpect(status().isOk());
    }

    @Test
    void returnsDefaults() throws Exception {
        expectState(DEFAULTS);
    }

    @Test
    void patchKeepsOmittedValues() throws Exception {
        String expected = """
                {"authorize":{"latencyP50Ms":80,"latencyP99Ms":300,"errorRate":0.5,"outage":false},
                 "capture":{"latencyP50Ms":120,"latencyP99Ms":500,"errorRate":0.0,"outage":false}}""";

        change("""
                {"authorize":{"errorRate":0.5}}""")
                .andExpect(status().isOk())
                .andExpect(content().json(expected, JsonCompareMode.STRICT));
        expectState(expected);
    }

    @Test
    void outageAffectsOnlyChosenEndpoint() throws Exception {
        change("""
                {"authorize":{"outage":true}}""");

        authorize("k1").andExpect(status().isServiceUnavailable());
        capture("k1").andExpect(status().isOk());
    }

    @Test
    void outageKeepsReadinessUp() throws Exception {
        change("""
                {"authorize":{"outage":true},"capture":{"outage":true}}""");

        mvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void latencyDelaysOnlyChosenEndpoint() throws Exception {
        change("""
                {"authorize":{"latencyP50Ms":0,"latencyP99Ms":0},"capture":{"latencyP50Ms":400,"latencyP99Ms":400}}""");

        assertThat(timed(() -> authorize("k1"))).isLessThan(Duration.ofMillis(400));
        assertThat(timed(() -> capture("k1"))).isGreaterThanOrEqualTo(Duration.ofMillis(400));
    }

    @Test
    void errorRateOneAlwaysFails() throws Exception {
        change("""
                {"capture":{"errorRate":1}}""");

        for (int i = 0; i < 5; i++) {
            capture("k" + i).andExpect(status().isInternalServerError());
        }
    }

    @Test
    void retryAfterErrorReturnsStableId() throws Exception {
        String before = authorizationId("retry");
        change("""
                {"authorize":{"errorRate":1}}""");
        authorize("retry").andExpect(status().isInternalServerError());
        change("""
                {"authorize":{"errorRate":0}}""");

        assertThat(authorizationId("retry")).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            """
            {"authorize":{"latencyP50Ms":500}}""",
            """
            {"authorize":{"errorRate":1.5}}""",
            """
            {"authorize":{"errorRate":-0.1}}""",
            """
            {"authorize":{"latencyP99Ms":120001}}""",
            """
            {"authorize":{"latencyP50Ms":-1}}""",
            """
            {"authorize":{"latencyP50Ms":0,"latencyP99Ms":100}}""",
            """
            {"authorize":{"outage":true},"capture":{"errorRate":2}}"""
    })
    void rejectsInvalidValues(String patch) throws Exception {
        change(patch).andExpect(status().isBadRequest());

        expectState(DEFAULTS);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            """
            {"authorize":{"latencyP50":10}}""",
            """
            {"authorise":{"outage":true}}"""
    })
    void rejectsUnknownField(String patch) throws Exception {
        change(patch).andExpect(status().isBadRequest());

        expectState(DEFAULTS);
    }

    private void expectState(String json) throws Exception {
        mvc.perform(get("/admin/behavior"))
                .andExpect(status().isOk())
                .andExpect(content().json(json, JsonCompareMode.STRICT));
    }

    private ResultActions change(String patch) throws Exception {
        return mvc.perform(post("/admin/behavior").contentType(MediaType.APPLICATION_JSON).content(patch));
    }

    private ResultActions authorize(String key) throws Exception {
        return mvc.perform(post("/authorize")
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"amount":12000,"currency":"PLN","cardToken":"tok_ok"}"""));
    }

    private ResultActions capture(String key) throws Exception {
        return mvc.perform(post("/capture")
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"authorizationId":"auth_123","amount":12000}"""));
    }

    private String authorizationId(String key) throws Exception {
        String json = authorize(key).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(json, "$.authorizationId");
    }

    private static Duration timed(Call call) throws Exception {
        long start = System.nanoTime();
        call.run().andExpect(status().isOk());
        return Duration.ofNanos(System.nanoTime() - start);
    }

    private interface Call {
        ResultActions run() throws Exception;
    }
}
