package com.bookworm.api.model;

import jakarta.validation.constraints.Size;

public record ApproveReviewRequest(
        @Size(max = 500) String note
) {
}
