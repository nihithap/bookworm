package com.bookworm.api.model;

import jakarta.validation.constraints.Size;

public record ApproveReturnRequest(
        @Size(max = 300) String note
) {
}
