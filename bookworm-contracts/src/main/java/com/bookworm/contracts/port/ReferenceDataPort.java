package com.bookworm.contracts.port;

import java.util.Optional;
import java.util.UUID;

/** Reference data owned by the catalog module (currency, language, postal areas). */
public interface ReferenceDataPort {

    record PostalAreaView(UUID id, String pincode, String city, String state, String countryIso2) {
    }

    String currencyCode(UUID currencyId);

    Optional<UUID> currencyId(String code);

    Optional<UUID> languageId(String isoCode);

    Optional<PostalAreaView> postalArea(UUID postalAreaId);

    Optional<PostalAreaView> postalAreaByPincode(String pincode);
}
