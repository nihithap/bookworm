package com.bookworm.engagement.web.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bookworm.api.model.PageOfWishlistItemResponse;
import com.bookworm.api.model.WishlistItemResponse;
import com.bookworm.api.model.WishlistResponse;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.IdentityPorts.CallerResolverPort;
import com.bookworm.engagement.application.service.WishlistService;
import com.bookworm.platform.security.ApiAccessDeniedHandler;
import com.bookworm.platform.security.ApiAuthenticationEntryPoint;
import com.bookworm.platform.security.SecurityConfig;
import com.bookworm.platform.web.ApiExceptionHandler;
import com.bookworm.platform.web.CallerArgumentResolver;
import com.bookworm.platform.web.CorrelationIdFilter;
import com.bookworm.platform.web.ProblemResponseWriter;
import com.bookworm.platform.web.WebConfig;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The web layer of the wishlist with the real security chain, caller resolution and error handling, and a mocked
 * service: routing, status codes, validation and the problem+json answers.
 */
@WebMvcTest(WishlistController.class)
@ContextConfiguration(classes = {WishlistController.class, SecurityConfig.class, ApiAuthenticationEntryPoint.class,
        ApiAccessDeniedHandler.class, ProblemResponseWriter.class, WebConfig.class, CallerArgumentResolver.class,
        ApiExceptionHandler.class, CorrelationIdFilter.class})
class WishlistControllerTest {

    private static final String MEMBER_TOKEN = "member-token";
    private static final String GUEST_TOKEN = "guest-token";

    @Autowired MockMvc mvc;
    @MockitoBean WishlistService wishlist;
    @MockitoBean CallerResolverPort resolver;

    private final UUID memberId = UUID.randomUUID();
    private final CallerPrincipal member = CallerPrincipal.member(memberId, List.of(), null);

    @BeforeEach
    void callers() {
        when(resolver.fromAccessToken(MEMBER_TOKEN)).thenReturn(member);
        when(resolver.fromGuestToken(GUEST_TOKEN)).thenReturn(CallerPrincipal.guest(UUID.randomUUID(), null));
    }

    @Test
    void memberReadsTheWishlist() throws Exception {
        UUID id = UUID.randomUUID();
        when(wishlist.get(any(), eq("addedAt,desc"), eq(0), eq(20)))
                .thenReturn(new WishlistResponse(id, 0, new PageOfWishlistItemResponse(0, 20, 0L, 0, List.of())));

        mvc.perform(get("/api/v1/wishlist").header("Authorization", "Bearer " + MEMBER_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));

        ArgumentCaptor<CallerPrincipal> caller = ArgumentCaptor.forClass(CallerPrincipal.class);
        verify(wishlist).get(caller.capture(), eq("addedAt,desc"), eq(0), eq(20));
        assertThat(caller.getValue()).isEqualTo(member);
    }

    @Test
    void storeHeaderReachesTheService() throws Exception {
        UUID storeId = UUID.randomUUID();
        when(wishlist.get(any(), any(), eq(0), eq(20)))
                .thenReturn(new WishlistResponse(UUID.randomUUID(), 0,
                        new PageOfWishlistItemResponse(0, 20, 0L, 0, List.of())));

        mvc.perform(get("/api/v1/wishlist").header("Authorization", "Bearer " + MEMBER_TOKEN)
                .header("X-Store-Id", storeId.toString())).andExpect(status().isOk());

        ArgumentCaptor<CallerPrincipal> caller = ArgumentCaptor.forClass(CallerPrincipal.class);
        verify(wishlist).get(caller.capture(), any(), eq(0), eq(20));
        assertThat(caller.getValue().storeId()).isEqualTo(storeId);
    }

    @Test
    void withoutATokenTheAnswerIs401Problem() throws Exception {
        mvc.perform(get("/api/v1/wishlist"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(jsonPath("$.type").value("urn:problem-type:bookworm:unauthenticated"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.instance").value("/api/v1/wishlist"));

        verifyNoInteractions(wishlist);
    }

    @Test
    void aGuestIsNotAMember() throws Exception {
        mvc.perform(get("/api/v1/wishlist").header("X-Guest-Token", GUEST_TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));

        verifyNoInteractions(wishlist);
    }

    @Test
    void addingABookAnswers201WithALocation() throws Exception {
        UUID bookId = UUID.randomUUID();
        when(wishlist.add(any(), any())).thenReturn(
                new WishlistItemResponse(UUID.randomUUID(), null, Instant.now(), null, null, false, true));

        mvc.perform(post("/api/v1/wishlist/items").header("Authorization", "Bearer " + MEMBER_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"bookId\":\"" + bookId + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/wishlist"))
                .andExpect(jsonPath("$.available").value(true));
    }

    @Test
    void aMissingFieldIsAValidationProblemWithDetails() throws Exception {
        mvc.perform(post("/api/v1/wishlist/items").header("Authorization", "Bearer " + MEMBER_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].field").value("bookId"));

        verifyNoInteractions(wishlist);
    }

    @Test
    void anUnknownPropertyIsRejected() throws Exception {
        mvc.perform(post("/api/v1/wishlist/items").header("Authorization", "Bearer " + MEMBER_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookId\":\"" + UUID.randomUUID() + "\",\"bogus\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void malformedJsonIsRejected() throws Exception {
        mvc.perform(post("/api/v1/wishlist/items").header("Authorization", "Bearer " + MEMBER_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    void aWrongContentTypeIs415() throws Exception {
        mvc.perform(post("/api/v1/wishlist/items").header("Authorization", "Bearer " + MEMBER_TOKEN)
                        .contentType(MediaType.TEXT_PLAIN).content("bookId=1"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
    }

    @Test
    void aBusinessExceptionBecomesItsProblem() throws Exception {
        UUID itemId = UUID.randomUUID();
        doThrow(DomainException.notFound("Wishlist item")).when(wishlist).remove(eq(itemId), any());

        mvc.perform(delete("/api/v1/wishlist/items/" + itemId).header("Authorization", "Bearer " + MEMBER_TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.correlationId").isNotEmpty());
    }

    @Test
    void anItemIdThatIsNotAUuidIs400() throws Exception {
        mvc.perform(delete("/api/v1/wishlist/items/not-a-uuid").header("Authorization", "Bearer " + MEMBER_TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void clearingAnswers204() throws Exception {
        mvc.perform(delete("/api/v1/wishlist/items").header("Authorization", "Bearer " + MEMBER_TOKEN))
                .andExpect(status().isNoContent());

        verify(wishlist).clear(member);
    }
}
