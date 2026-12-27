package com.bookworm.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.yaml.snakeyaml.Yaml;

/** The generated description of the running controllers must match openapi.yaml operation by operation. */
@IntegrationTest
@AutoConfigureMockMvc
class OpenApiParityTest {

    /** The spec sits at the repository root, one level above this module. */
    private static final Path SPEC = Path.of(System.getProperty("openapi.spec", "../openapi.yaml"));
    private static final Set<String> METHODS = Set.of("get", "post", "put", "patch", "delete");

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    record Op(String operationId, String tag, Set<String> parameters, Set<String> responses, String body,
              Set<String> security) {
    }

    @Test
    @SuppressWarnings("unchecked")
    void everyOperationOfTheSpecIsServedWithTheSameContract() throws Exception {
        Map<String, Object> spec;
        try (var in = Files.newBufferedReader(SPEC)) {
            spec = new Yaml().load(in);
        }
        String body = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString();
        Map<String, Object> actual = json.readValue(body, Map.class);

        Map<String, Op> expectedOps = operations(spec);
        Map<String, Op> actualOps = operations(actual);
        assertThat(expectedOps).hasSize(145);
        assertThat(actualOps.keySet()).isEqualTo(expectedOps.keySet());

        List<String> differences = new ArrayList<>();
        expectedOps.forEach((key, expected) -> {
            Op got = actualOps.get(key);
            if (!expected.equals(got)) {
                differences.add(key + "\n  expected " + expected + "\n  actual   " + got);
            }
        });
        assertThat(differences).as("operations that differ from openapi.yaml").isEmpty();

        Map<String, Object> servers = ((List<Map<String, Object>>) actual.get("servers")).get(0);
        assertThat(servers.get("url")).isEqualTo(((List<Map<String, Object>>) spec.get("servers")).get(0).get("url"));
        assertThat(((Map<String, Object>) ((Map<String, Object>) actual.get("components")).get("securitySchemes"))
                .keySet()).containsExactlyInAnyOrder("bearerAuth", "guestToken", "webhookSignature");
        assertThat(((List<Map<String, Object>>) actual.get("tags")).stream().map(t -> t.get("name")).toList())
                .isEqualTo(((List<Map<String, Object>>) spec.get("tags")).stream().map(t -> t.get("name")).toList());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Op> operations(Map<String, Object> doc) {
        Map<String, Object> components = (Map<String, Object>) doc.getOrDefault("components", Map.of());
        Map<String, Object> sharedParameters = (Map<String, Object>) components.getOrDefault("parameters", Map.of());
        Map<String, Op> result = new TreeMap<>();
        ((Map<String, Object>) doc.get("paths")).forEach((path, rawItem) -> {
            Map<String, Object> item = (Map<String, Object>) rawItem;
            List<Object> pathParameters = (List<Object>) item.getOrDefault("parameters", List.of());
            item.forEach((method, rawOp) -> {
                if (!METHODS.contains(method)) {
                    return;
                }
                Map<String, Object> op = (Map<String, Object>) rawOp;
                Set<String> parameters = new TreeSet<>();
                List<Object> all = new ArrayList<>(pathParameters);
                all.addAll((List<Object>) op.getOrDefault("parameters", List.of()));
                for (Object raw : all) {
                    Map<String, Object> p = (Map<String, Object>) raw;
                    if (p.containsKey("$ref")) {
                        String ref = (String) p.get("$ref");
                        p = (Map<String, Object>) sharedParameters.get(ref.substring(ref.lastIndexOf('/') + 1));
                    }
                    parameters.add(p.get("in") + ":" + p.get("name"));
                }
                Set<String> responses = new TreeSet<>();
                ((Map<Object, Object>) op.get("responses")).keySet().forEach(k -> responses.add(String.valueOf(k)));
                Map<String, Object> requestBody = (Map<String, Object>) op.get("requestBody");
                String bodyKind = requestBody == null ? "none"
                        : Boolean.TRUE.equals(requestBody.get("required")) ? "required" : "optional";
                Set<String> security = new TreeSet<>();
                for (Object s : (List<Object>) op.getOrDefault("security", List.of())) {
                    ((Map<String, Object>) s).keySet().forEach(security::add);
                }
                List<String> tags = (List<String>) op.get("tags");
                result.put(method.toUpperCase() + " " + path,
                        new Op((String) op.get("operationId"), tags.get(0), parameters, responses, bodyKind, security));
            });
        });
        return result;
    }
}
