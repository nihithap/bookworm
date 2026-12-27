package com.bookworm.api.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RejectReturnRequest(
        @NotNull @Size(min = 3, max = 300) String reason
) {
}
