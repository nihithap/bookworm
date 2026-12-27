package com.bookworm.api.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * @param body After trimming. Not only whitespace or repeated characters.
 */
public record CreateReviewRequest(
        @NotNull @Min(1) @Max(5) Integer rating,
        @Size(min = 1, max = 200) String title,
        @NotNull @Size(min = 10, max = 5000) @Pattern(regexp = "(?s).*\\S.*") String body
) {
}
