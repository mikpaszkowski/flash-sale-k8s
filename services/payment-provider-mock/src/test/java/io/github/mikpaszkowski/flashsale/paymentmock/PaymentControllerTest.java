package io.github.mikpaszkowski.flashsale.paymentmock;

import static org.hamcrest.Matchers.startsWith;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
class PaymentControllerTest {

    private static final String AUTHORIZE_BODY = authorizeBody(12000, "tok_ok");
    private static final String CAPTURE_BODY = captureBody(12000);

    @Autowired
    private MockMvc mvc;

    @Test
    void approvesAuthorization() throws Exception {
        mvc.perform(request("/authorize", "k1", AUTHORIZE_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.authorizationId", startsWith("auth_")));
    }

    @Test
    void sameIdempotencyKeyReturnsSameAuthorization() throws Exception {
        String first = read(request("/authorize", "k1", AUTHORIZE_BODY), "$.authorizationId");
        String repeated = read(request("/authorize", "k1", AUTHORIZE_BODY), "$.authorizationId");
        String other = read(request("/authorize", "k2", AUTHORIZE_BODY), "$.authorizationId");

        assertThat(repeated).isEqualTo(first);
        assertThat(other).isNotEqualTo(first);
    }

    @Test
    void declinesDeclinedToken() throws Exception {
        mvc.perform(request("/authorize", "k1", authorizeBody(12000, "tok_declined")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"))
                .andExpect(jsonPath("$.authorizationId").doesNotExist());
    }

    @Test
    void capturesIdempotently() throws Exception {
        String first = read(request("/capture", "k1", CAPTURE_BODY), "$.captureId");
        String repeated = read(request("/capture", "k1", CAPTURE_BODY), "$.captureId");

        assertThat(first).startsWith("cap_");
        assertThat(repeated).isEqualTo(first);
        mvc.perform(request("/capture", "k1", CAPTURE_BODY))
                .andExpect(jsonPath("$.status").value("CAPTURED"));
    }

    @ParameterizedTest
    @CsvSource({"/authorize", "/capture"})
    void rejectsMissingOrBlankIdempotencyKey(String path) throws Exception {
        String body = path.equals("/authorize") ? AUTHORIZE_BODY : CAPTURE_BODY;

        mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
        mvc.perform(request(path, "  ", body)).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @CsvSource({"/authorize,0", "/authorize,-1", "/capture,0", "/capture,-1"})
    void rejectsNonPositiveAmount(String path, long amount) throws Exception {
        String body = path.equals("/authorize") ? authorizeBody(amount, "tok_ok") : captureBody(amount);

        mvc.perform(request(path, "k1", body)).andExpect(status().isBadRequest());
    }

    private String read(MockHttpServletRequestBuilder request, String path) throws Exception {
        String json = mvc.perform(request)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(json, path);
    }

    private static MockHttpServletRequestBuilder request(String path, String key, String body) {
        return post(path)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static String authorizeBody(long amount, String cardToken) {
        return """
                {"amount":%d,"currency":"PLN","cardToken":"%s"}""".formatted(amount, cardToken);
    }

    private static String captureBody(long amount) {
        return """
                {"authorizationId":"auth_123","amount":%d}""".formatted(amount);
    }
}
