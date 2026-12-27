package com.bookworm.fulfilment.application.service;

import com.bookworm.api.mapping.CommonMappings;
import com.bookworm.api.mapping.CurrencyCodes;
import com.bookworm.api.model.DeliveryEstimate;
import com.bookworm.api.model.DeliveryEstimateResponse;
import com.bookworm.api.model.RateQuoteItem;
import com.bookworm.api.model.RateQuoteOption;
import com.bookworm.api.model.RateQuoteRequest;
import com.bookworm.api.model.RateQuoteResponse;
import com.bookworm.api.model.ShippingMethodResponse;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.Specs;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.CatalogQueryPort;
import com.bookworm.contracts.port.CatalogQueryPort.EditionView;
import com.bookworm.contracts.port.FulfilmentPorts.ShippingOptionView;
import com.bookworm.contracts.port.FulfilmentPorts.ShippingQuotePort;
import com.bookworm.contracts.port.IdentityPorts.MemberAddressPort;
import com.bookworm.contracts.port.ReferenceDataPort;
import com.bookworm.contracts.port.StorePolicyPort;
import com.bookworm.contracts.port.StorePolicyPort.PolicyView;
import com.bookworm.common.model.ActiveStatus;
import com.bookworm.fulfilment.domain.model.RateCard;
import com.bookworm.fulfilment.domain.model.RateRule;
import com.bookworm.fulfilment.domain.model.ShippingMethod;
import com.bookworm.fulfilment.domain.model.ZonePostalArea;
import com.bookworm.fulfilment.domain.repository.RateCardRepository;
import com.bookworm.fulfilment.domain.repository.RateRuleRepository;
import com.bookworm.fulfilment.domain.repository.ShippingMethodRepository;
import com.bookworm.fulfilment.domain.repository.ZonePostalAreaRepository;
import com.bookworm.fulfilment.web.mapper.ShippingMethodMapper;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shipping methods, rate quotes and delivery estimates (SH1 to SH3); also the quote port used by checkout.
 *
 * <p>A rate comes from the store's rate card that is valid today (the one with the latest start if several
 * are): the zone of the destination pincode, the method, and the weight band {@code min <= weight < max}.
 * Prices are before any free-shipping rule; the ordering module applies that.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ShippingRateService implements ShippingQuotePort {

    private final ShippingMethodRepository methods;
    private final RateCardRepository cards;
    private final RateRuleRepository rules;
    private final ZonePostalAreaRepository zoneAreas;
    private final ReferenceDataPort referenceData;
    private final CatalogQueryPort catalog;
    private final MemberAddressPort addresses;
    private final StorePolicyPort storePolicy;
    private final CurrencyCodes currencies;
    private final ShippingMethodMapper methodMapper;

    /** SH1. */
    public List<ShippingMethodResponse> listMethods() {
        return methodMapper.toShippingMethodResponseList(methods.findAll(Specs.<ShippingMethod>eq("status", ActiveStatus.ACTIVE),
                Sort.by("code")));
    }

    /** SH2. Digital items are ignored; at least one physical item is needed. */
    public RateQuoteResponse quote(CallerPrincipal caller, RateQuoteRequest request) {
        boolean hasPin = request.pincode() != null && !request.pincode().isBlank();
        if (hasPin == (request.addressId() != null)) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "Give exactly one of pincode or addressId");
        }
        PolicyView policy = policyOf(caller);
        UUID areaId;
        String pincode;
        if (hasPin) {
            var area = referenceData.postalAreaByPincode(request.pincode())
                    .orElseThrow(() -> new DomainException(ErrorCode.SHIPPING_NOT_SERVICEABLE));
            areaId = area.id();
            pincode = area.pincode();
        } else {
            UUID memberId = caller.requireMember();
            var address = addresses.find(memberId, request.addressId()).orElseThrow(() -> DomainException.notFound("Address"));
            areaId = address.postalAreaId();
            pincode = address.pincode();
        }
        Map<UUID, Integer> quantities = new java.util.LinkedHashMap<>();
        for (RateQuoteItem item : request.items()) {
            quantities.merge(item.editionId(), item.quantity(), Integer::sum);
        }
        Map<UUID, EditionView> editions = catalog.editions(quantities.keySet(), policy.currencyId());
        long weight = 0;
        boolean physical = false;
        for (Map.Entry<UUID, Integer> e : quantities.entrySet()) {
            EditionView v = editions.get(e.getKey());
            if (v == null) {
                throw new DomainException(ErrorCode.SHIPPING_ITEM_NOT_FOUND, "Edition not found: " + e.getKey());
            }
            if (!v.digital()) {
                physical = true;
                weight += (long) (v.weightGrams() == null ? 0 : v.weightGrams()) * e.getValue();
            }
        }
        if (!physical) {
            throw new DomainException(ErrorCode.SHIPPING_NO_PHYSICAL_ITEMS);
        }
        int totalWeight = (int) Math.min(weight, Integer.MAX_VALUE);
        List<ShippingOptionView> options = quote(policy.storeId(), areaId, totalWeight, policy.currencyId());
        if (options.isEmpty()) {
            throw new DomainException(zoneOf(areaId).isEmpty() || !anyRuleFor(policy, areaId)
                    ? ErrorCode.SHIPPING_NOT_SERVICEABLE : ErrorCode.SHIPPING_WEIGHT_EXCEEDED);
        }
        LocalDate today = today();
        return new RateQuoteResponse(pincode, totalWeight, options.stream().map(o -> new RateQuoteOption(o.methodCode(),
                o.methodName(), CommonMappings.money(o.amount(), policy.currencyId(), currencies), o.slaMinDays(),
                o.slaMaxDays(), today.plusDays(o.slaMinDays()), today.plusDays(o.slaMaxDays()))).toList());
    }

    /** SH3. The window of the cheapest method for each edition; eBooks come back with {@code digital = true}. */
    public List<DeliveryEstimateResponse> estimates(CallerPrincipal caller, String pincode, Collection<UUID> editionIds) {
        PolicyView policy = policyOf(caller);
        var area = referenceData.postalAreaByPincode(pincode)
                .orElseThrow(() -> new DomainException(ErrorCode.SHIPPING_NOT_SERVICEABLE));
        Map<UUID, EditionView> editions = catalog.editions(editionIds, policy.currencyId());
        LocalDate today = today();
        List<DeliveryEstimateResponse> result = new ArrayList<>();
        for (UUID id : new LinkedHashSet<>(editionIds)) {
            EditionView v = editions.get(id);
            if (v == null) {
                throw new DomainException(ErrorCode.SHIPPING_ITEM_NOT_FOUND, "Edition not found: " + id);
            }
            if (v.digital()) {
                result.add(new DeliveryEstimateResponse(id, new DeliveryEstimate(null, null, true), null));
                continue;
            }
            List<ShippingOptionView> options = quote(policy.storeId(), area.id(), v.weightGrams() == null ? 0 : v.weightGrams(),
                    policy.currencyId());
            if (options.isEmpty()) {
                throw new DomainException(ErrorCode.SHIPPING_NOT_SERVICEABLE);
            }
            ShippingOptionView cheapest = options.get(0);
            result.add(new DeliveryEstimateResponse(id, new DeliveryEstimate(today.plusDays(cheapest.slaMinDays()),
                    today.plusDays(cheapest.slaMaxDays()), false), cheapest.methodCode()));
        }
        return result;
    }

    // ------------------------------------------------------------------ ShippingQuotePort

    @Override
    public List<ShippingOptionView> quote(UUID storeId, UUID postalAreaId, int totalWeightGrams, UUID currencyId) {
        Optional<UUID> zoneId = zoneOf(postalAreaId);
        Optional<RateCard> card = cardOf(storeId, currencyId);
        if (zoneId.isEmpty() || card.isEmpty()) {
            return List.of();
        }
        Specification<RateRule> spec = Specs.<RateRule>eq("rateCard.id", card.get().getId())
                .and(Specs.eq("shippingZone.id", zoneId.get()))
                .and(Specs.le("minWeightGrams", totalWeightGrams))
                .and(Specs.ge("maxWeightGrams", totalWeightGrams + 1));
        return rules.findAll(spec).stream()
                .filter(r -> r.getShippingMethod().getStatus() == ActiveStatus.ACTIVE)
                .sorted(Comparator.comparing(RateRule::getPriceAmount).thenComparing(r -> r.getShippingMethod().getCode()))
                .map(r -> new ShippingOptionView(r.getShippingMethod().getId(), r.getShippingMethod().getCode(),
                        r.getShippingMethod().getName(), r.getPriceAmount(), r.getSlaMinDays(), r.getSlaMaxDays()))
                .toList();
    }

    @Override
    public String methodCode(UUID methodId) {
        return methods.findById(methodId).map(ShippingMethod::getCode).orElse(null);
    }

    // ------------------------------------------------------------------ helpers

    private Optional<UUID> zoneOf(UUID postalAreaId) {
        return zoneAreas.findByPostalAreaId(postalAreaId).map(ZonePostalArea::getShippingZone).map(z -> z.getId());
    }

    private Optional<RateCard> cardOf(UUID storeId, UUID currencyId) {
        LocalDate today = today();
        return cards.findAll(Specs.<RateCard>eq("storeId", storeId).and(Specs.eq("status", ActiveStatus.ACTIVE))
                        .and(Specs.eq("currencyId", currencyId)).and(Specs.le("validFrom", today)))
                .stream().filter(c -> c.getValidTo() == null || !c.getValidTo().isBefore(today))
                .max(Comparator.comparing(RateCard::getValidFrom));
    }

    /** True when the zone has a rule for some weight on the current card (told apart from "weight too high"). */
    private boolean anyRuleFor(PolicyView policy, UUID postalAreaId) {
        Optional<UUID> zone = zoneOf(postalAreaId);
        Optional<RateCard> card = cardOf(policy.storeId(), policy.currencyId());
        return zone.isPresent() && card.isPresent() && rules.exists(Specs.<RateRule>eq("rateCard.id", card.get().getId())
                .and(Specs.eq("shippingZone.id", zone.get())));
    }

    private PolicyView policyOf(CallerPrincipal caller) {
        return caller != null && caller.storeId() != null ? storePolicy.forStore(caller.storeId()) : storePolicy.defaultStorePolicy();
    }

    private static LocalDate today() {
        return LocalDate.now(ZoneOffset.UTC);
    }
}
