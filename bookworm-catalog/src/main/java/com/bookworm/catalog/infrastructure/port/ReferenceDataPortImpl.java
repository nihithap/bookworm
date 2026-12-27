package com.bookworm.catalog.infrastructure.port;

import com.bookworm.catalog.domain.repository.CurrencyRepository;
import com.bookworm.catalog.domain.repository.LanguageRepository;
import com.bookworm.catalog.domain.repository.PostalAreaRepository;
import com.bookworm.catalog.domain.model.PostalArea;
import com.bookworm.common.error.DomainException;
import com.bookworm.contracts.port.ReferenceDataPort;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Reference data for other modules. Joins the caller's transaction. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReferenceDataPortImpl implements ReferenceDataPort {

    private final CurrencyRepository currencies;
    private final LanguageRepository languages;
    private final PostalAreaRepository postalAreas;

    @Override
    public String currencyCode(UUID currencyId) {
        return currencies.findById(currencyId).orElseThrow(() -> DomainException.notFound("Currency")).getCode();
    }

    @Override
    public Optional<UUID> currencyId(String code) {
        return currencies.findByCode(code).map(c -> c.getId());
    }

    @Override
    public Optional<UUID> languageId(String isoCode) {
        return languages.findByIsoCode(isoCode).map(l -> l.getId());
    }

    @Override
    public Optional<PostalAreaView> postalArea(UUID postalAreaId) {
        return postalAreas.findById(postalAreaId).map(ReferenceDataPortImpl::view);
    }

    /** When several states share a pincode the first one by id is returned; pincodes are unique in practice. */
    @Override
    public Optional<PostalAreaView> postalAreaByPincode(String pincode) {
        List<PostalArea> found = postalAreas.findByPincode(pincode);
        return found.stream().findFirst().map(ReferenceDataPortImpl::view);
    }

    private static PostalAreaView view(PostalArea a) {
        return new PostalAreaView(a.getId(), a.getPincode(), a.getCity(), a.getState().getName(),
                a.getState().getCountry().getIso2());
    }
}
