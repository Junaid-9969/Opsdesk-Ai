package com.opsdesk.testsupport;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A tiny browser stand-in for integration tests: keeps the cookies the server sets (session and XSRF token) and echoes
 * the XSRF token in the {@code X-XSRF-TOKEN} header of every request, exactly like Angular's HttpClient does.
 *
 * <pre>
 *   ApiClient agent = loginAs("agent@example.com");
 *   agent.get("/api/v1/tickets").andExpect(status().isOk());
 *   JsonNode created = agent.body(agent.postJson("/api/v1/tickets", body).andExpect(status().isCreated()));
 * </pre>
 */
public final class ApiClient {

    private static final String XSRF_COOKIE = "XSRF-TOKEN";
    private static final String XSRF_HEADER = "X-XSRF-TOKEN";

    private final MockMvc mvc;
    private final JsonMapper json;
    private final Map<String, String> cookies = new LinkedHashMap<>();

    private ApiClient(MockMvc mvc, JsonMapper json) {
        this.mvc = mvc;
        this.json = json;
    }

    /** A client without a session; it has fetched a CSRF token so that unauthenticated POSTs (login) work. */
    public static ApiClient anonymous(MockMvc mvc, JsonMapper json) throws Exception {
        ApiClient client = new ApiClient(mvc, json);
        client.get("/api/v1/auth/csrf").andExpect(status().isNoContent());
        return client;
    }

    /** Signs in through the real endpoint and fails the test when the credentials are not accepted. */
    public static ApiClient login(MockMvc mvc, JsonMapper json, String email, String password) throws Exception {
        ApiClient client = anonymous(mvc, json);
        client.postJson("/api/v1/auth/login", Map.of("email", email, "password", password))
                .andExpect(status().isOk());
        return client;
    }

    /** A copy of this client's cookies, e.g. to simulate the same browser session in a second tab. */
    public Map<String, String> cookies() {
        return Map.copyOf(cookies);
    }

    // ---- requests --------------------------------------------------------------------------

    public ResultActions get(String path, Object... uriVars) throws Exception {
        return perform(MockMvcRequestBuilders.get(path, uriVars));
    }

    public ResultActions postJson(String path, Object body, Object... uriVars) throws Exception {
        return perform(MockMvcRequestBuilders.post(path, uriVars)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    /** Like {@link #postJson} with extra request headers, e.g. {@code Idempotency-Key}. */
    public ResultActions postJsonWithHeaders(String path, Object body, Map<String, String> headers, Object... uriVars)
            throws Exception {
        var request = MockMvcRequestBuilders.post(path, uriVars)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        headers.forEach(request::header);
        return perform(request);
    }

    /** A POST without a body. */
    public ResultActions post(String path, Object... uriVars) throws Exception {
        return perform(MockMvcRequestBuilders.post(path, uriVars));
    }

    public ResultActions putJson(String path, Object body, Object... uriVars) throws Exception {
        return perform(MockMvcRequestBuilders.put(path, uriVars)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    public ResultActions patchJson(String path, Object body, Object... uriVars) throws Exception {
        return perform(MockMvcRequestBuilders.patch(path, uriVars)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    public ResultActions delete(String path, Object... uriVars) throws Exception {
        return perform(MockMvcRequestBuilders.delete(path, uriVars));
    }

    /** Multipart upload with one file part named {@code file} and optional extra form fields. */
    public ResultActions upload(String path, String fileName, String contentType, byte[] content,
                                Map<String, String> fields, Object... uriVars) throws Exception {
        var request = MockMvcRequestBuilders.multipart(path, uriVars)
                .file(new MockMultipartFile("file", fileName, contentType, content));
        fields.forEach(request::param);
        return perform(request);
    }

    /** Runs the request with this client's cookies and CSRF header, then remembers any cookies the server set. */
    public ResultActions perform(AbstractMockHttpServletRequestBuilder<?> request) throws Exception {
        if (!cookies.isEmpty()) {
            request.cookie(cookies.entrySet().stream()
                    .map(entry -> new Cookie(entry.getKey(), entry.getValue()))
                    .toArray(Cookie[]::new));
        }
        String xsrf = cookies.get(XSRF_COOKIE);
        if (xsrf != null) {
            request.header(XSRF_HEADER, xsrf);
        }
        ResultActions actions = mvc.perform(request);
        for (Cookie cookie : actions.andReturn().getResponse().getCookies()) {
            if (cookie.getMaxAge() == 0 || cookie.getValue() == null || cookie.getValue().isEmpty()) {
                cookies.remove(cookie.getName());
            } else {
                cookies.put(cookie.getName(), cookie.getValue());
            }
        }
        return actions;
    }

    // ---- reading responses -----------------------------------------------------------------

    public JsonNode body(ResultActions actions) throws Exception {
        return json.readTree(actions.andReturn().getResponse().getContentAsString());
    }

    public JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }
}
