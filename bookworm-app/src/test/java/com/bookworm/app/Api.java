package com.bookworm.app;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/** Thin JSON client over MockMvc. Paths are relative to /api/v1. */
final class Api {

    record Res(MockHttpServletResponse raw, JsonNode json) {
        int status() {
            return raw.getStatus();
        }

        String header(String name) {
            return raw.getHeader(name);
        }

        String text(String pointer) {
            JsonNode n = json.at(pointer);
            return n.isMissingNode() || n.isNull() ? null : n.asText();
        }

        UUID uuid(String pointer) {
            return UUID.fromString(text(pointer));
        }

        long number(String pointer) {
            return json.at(pointer).asLong();
        }

        /** The body's {@code version} as the quoted ETag form. */
        String etag() {
            return "\"" + json.get("version").asLong() + "\"";
        }
    }

    private final MockMvc mvc;
    private final ObjectMapper mapper;

    Api(MockMvc mvc, ObjectMapper mapper) {
        this.mvc = mvc;
        this.mapper = mapper;
    }

    static Map<String, String> bearer(String token) {
        return h("Authorization", "Bearer " + token);
    }

    static Map<String, String> guest(String token) {
        return h("X-Guest-Token", token);
    }

    static Map<String, String> h(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(kv[i], kv[i + 1]);
        }
        return m;
    }

    static Map<String, String> plus(Map<String, String> base, String... kv) {
        Map<String, String> m = new LinkedHashMap<>(base);
        m.putAll(h(kv));
        return m;
    }

    Res get(String path, Map<String, String> headers) {
        return send(HttpMethod.GET, path, null, headers);
    }

    Res get(String path) {
        return send(HttpMethod.GET, path, null, Map.of());
    }

    Res post(String path, Object body, Map<String, String> headers) {
        return send(HttpMethod.POST, path, body, headers);
    }

    Res put(String path, Object body, Map<String, String> headers) {
        return send(HttpMethod.PUT, path, body, headers);
    }

    Res patch(String path, Object body, Map<String, String> headers) {
        return send(HttpMethod.PATCH, path, body, headers);
    }

    Res delete(String path, Map<String, String> headers) {
        return send(HttpMethod.DELETE, path, null, headers);
    }

    Res send(HttpMethod method, String path, Object body, Map<String, String> headers) {
        return sendRaw(method, path, body == null ? null : write(body), MediaType.APPLICATION_JSON, headers);
    }

    Res sendRaw(HttpMethod method, String path, String body, MediaType contentType, Map<String, String> headers) {
        try {
            MockHttpServletRequestBuilder b = MockMvcRequestBuilders.request(method, "/api/v1" + path)
                    .accept(MediaType.APPLICATION_JSON);
            if (body != null) {
                b.contentType(contentType).content(body);
            }
            headers.forEach(b::header);
            MockHttpServletResponse raw = mvc.perform(b).andReturn().getResponse();
            String content = raw.getContentAsString();
            JsonNode json = content == null || content.isBlank() ? mapper.missingNode() : mapper.readTree(content);
            return new Res(raw, json);
        } catch (Exception e) {
            throw new IllegalStateException(method + " " + path, e);
        }
    }

    private String write(Object body) {
        try {
            return body instanceof String s ? s : mapper.writeValueAsString(body);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
