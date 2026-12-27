package com.bookworm.app;

import com.bookworm.identity.application.port.AccessTokenIssuer;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@IntegrationTest
@AutoConfigureMockMvc
abstract class ApiTestBase {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired AccessTokenIssuer tokens;
    @Autowired CapturingNotifier notifier;
    @Autowired JdbcTemplate jdbc;
    @Autowired Fixtures fixtures;

    Api api;

    @BeforeEach
    void client() {
        api = new Api(mvc, mapper);
        fixtures.store();
    }

    /** Access token of a made-up member holding the given roles. */
    String token(UUID memberId, String... roles) {
        return tokens.issue(memberId, List.of(roles)).value();
    }

    String staff(String... roles) {
        return token(UUID.randomUUID(), roles);
    }

    static String unique() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
