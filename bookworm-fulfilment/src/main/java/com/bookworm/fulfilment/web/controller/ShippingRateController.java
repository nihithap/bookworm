package com.bookworm.fulfilment.web.controller;

import com.bookworm.api.model.DeliveryEstimateResponse;
import com.bookworm.api.model.ErrorResponse;
import com.bookworm.api.model.RateQuoteRequest;
import com.bookworm.api.model.RateQuoteResponse;
import com.bookworm.api.model.ShippingMethodResponse;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.fulfilment.application.service.ShippingRateService;
import com.bookworm.platform.web.Caller;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Shipping methods, rate quotes and delivery estimates.
 *
 * <p>Operations SH1, SH2, SH3 of {@code openapi.yaml}. Role checks for staff-only operations are made here; ownership checks are made by the service.
 */
@RestController
@RequestMapping("/api/v1")
@Validated
@RequiredArgsConstructor
@Tag(name = "Shipping Rates")
public class ShippingRateController {

    private final ShippingRateService rates;

    @Operation(operationId = "listShippingMethods",
            summary = "List shipping methods",
            description = """
                **Access:** Public.
                """)
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = ShippingMethodResponse.class)))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/shipping/methods", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<ShippingMethodResponse>> listShippingMethods() {
        List<ShippingMethodResponse> result = rates.listMethods();
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "createShippingRateQuote",
            summary = "Create shipping rate quote",
            description = """
                **Access:** Guest.

                is used by the checkout page and by the cart for a quote before sign-in. The weight is the sum of `weightGrams × quantity` of the physical items. The rate is taken from the store's active rate card (`valid_from ≤ today ≤ valid_to`): zone of the pincode, method, and the weight band `min ≤ weight < max`. Digital items are ignored.
                """,
            security = {@SecurityRequirement(name = "bearerAuth"), @SecurityRequirement(name = "guestToken")})
    @Parameter(name = "X-Store-Id", in = ParameterIn.HEADER, description = "Store to use. Defaults to the platform default store.", schema = @Schema(type = "string", format = "uuid"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", schema = @Schema(implementation = RateQuoteResponse.class))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "401", description = "Missing, invalid or expired token (`UNAUTHENTICATED`).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`SHIPPING_NOT_SERVICEABLE`: No shipping zone covers the pincode, or no rate rule matches it. `SHIPPING_WEIGHT_EXCEEDED`: The total weight is above the highest weight band for the zone and method. `SHIPPING_NO_PHYSICAL_ITEMS`: The quote contains only eBooks. `SHIPPING_ITEM_NOT_FOUND`: An edition does not exist or is not visible.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @PostMapping(path = "/shipping/rate-quotes", produces = MediaType.APPLICATION_JSON_VALUE, consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<RateQuoteResponse> createShippingRateQuote(
            @Valid @RequestBody RateQuoteRequest body,
            @Parameter(hidden = true) @Caller(Caller.Mode.MEMBER_OR_GUEST) CallerPrincipal caller) {
        RateQuoteResponse result = rates.quote(caller, body);
        return ResponseEntity.ok()
                .body(result);
    }

    @Operation(operationId = "getDeliveryEstimates",
            summary = "Get delivery estimates",
            description = """
                **Access:** Public / Guest.

                gives the SLA window (`sla_min_days` to `sla_max_days`) of the cheapest method for each edition. Digital editions return `digital=true`.
                """,
            security = {@SecurityRequirement(name = "bearerAuth"), @SecurityRequirement(name = "guestToken")})
    @Parameter(name = "X-Store-Id", in = ParameterIn.HEADER, description = "Store to use. Defaults to the platform default store.", schema = @Schema(type = "string", format = "uuid"))
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = "application/json", array = @ArraySchema(schema = @Schema(implementation = DeliveryEstimateResponse.class)))),
            @ApiResponse(responseCode = "400", description = "Syntax or field validation failed (`VALIDATION_FAILED`, `MALFORMED_REQUEST`). `details[]` lists each field.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "422", description = "`SHIPPING_NOT_SERVICEABLE`: No shipping zone covers the pincode, or no rate rule matches it. `SHIPPING_ITEM_NOT_FOUND`: An edition does not exist or is not visible.", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class))),
            @ApiResponse(responseCode = "default", description = "Unexpected failure (`INTERNAL_ERROR` 500, `SERVICE_UNAVAILABLE` 503) or an unsupported media type (415).", content = @Content(mediaType = "application/problem+json", schema = @Schema(implementation = ErrorResponse.class)))})
    @GetMapping(path = "/shipping/delivery-estimates", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<DeliveryEstimateResponse>> getDeliveryEstimates(
            @RequestParam(name = "pincode") @Pattern(regexp = "^[0-9]{6}$") String pincode,
            @Parameter(description = "Comma-separated edition ids, 1 to 50.") @RequestParam(name = "editionIds") List<UUID> editionIds,
            @Parameter(hidden = true) @Caller(Caller.Mode.OPTIONAL) CallerPrincipal caller) {
        List<DeliveryEstimateResponse> result = rates.estimates(caller, pincode, editionIds);
        return ResponseEntity.ok()
                .body(result);
    }
}
