package com.bookworm.api.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * @param reasonCode Must exist in the return-reason reference list.
 * @param lines No duplicate `orderLineId`. Digital lines cannot be returned.
 */
public record CreateReturnRequest(
        @NotNull String reasonCode,
        @Size(max = 1000) String comment,
        @NotNull @Size(min = 1, max = 50) List<@NotNull @Valid ReturnLineRequest> lines
) {
    public CreateReturnRequest {
        lines = lines == null ? null : java.util.Collections.unmodifiableList(new java.util.ArrayList<>(lines));
    }
}
