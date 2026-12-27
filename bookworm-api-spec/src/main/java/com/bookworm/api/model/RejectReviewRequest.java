package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RejectReviewRequest(
        @NotNull @Size(min = 3, max = 500) String reason
) {
}
