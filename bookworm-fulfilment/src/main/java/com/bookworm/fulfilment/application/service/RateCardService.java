package com.bookworm.fulfilment.application.service;

import com.bookworm.api.mapping.CurrencyCodes;
import com.bookworm.api.model.ActiveStatus;
import com.bookworm.api.model.PageOfRateCardResponse;
import com.bookworm.api.model.PageOfRateRuleResponse;
import com.bookworm.api.model.RateCardRequest;
import com.bookworm.api.model.RateCardResponse;
import com.bookworm.api.model.RateRuleRequest;
import com.bookworm.api.model.RateRuleResponse;
import com.bookworm.api.model.ZoneRef;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.Specs;
import com.bookworm.common.persistence.Versions;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.ReferenceDataPort;
import com.bookworm.contracts.port.StorePolicyPort;
import com.bookworm.fulfilment.domain.model.RateCard;
import com.bookworm.fulfilment.domain.model.RateRule;
import com.bookworm.fulfilment.domain.model.ShippingMethod;
import com.bookworm.fulfilment.domain.model.ShippingZone;
import com.bookworm.fulfilment.domain.repository.RateCardRepository;
import com.bookworm.fulfilment.domain.repository.RateRuleRepository;
import com.bookworm.fulfilment.domain.repository.ShippingMethodRepository;
import com.bookworm.fulfilment.domain.repository.ShippingZoneRepository;
import com.bookworm.fulfilment.web.mapper.RateCardMapper;
import com.bookworm.fulfilment.web.mapper.RateRuleMapper;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Rate cards (SH27 to SH30) and their rules (SH31 to SH34). A card belongs to one store; a rule prices one
 * zone and method for a weight band {@code [min, max)}, in the card's currency. Bands of the same card, zone
 * and method never overlap.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class RateCardService {

    private final RateCardRepository cards;
    private final RateRuleRepository rules;
    private final ShippingZoneRepository zones;
    private final ShippingMethodRepository methods;
    private final ReferenceDataPort referenceData;
    private final StorePolicyPort storePolicy;
    private final CurrencyCodes currencies;
    private final RateCardMapper cardMapper;
    private final RateRuleMapper ruleMapper;

    // ------------------------------------------------------------------ cards

    @Transactional(readOnly = true)
    public PageOfRateCardResponse listCards(CallerPrincipal caller, ActiveStatus status, Pageable pageable) {
        Specification<RateCard> spec = Specs.<RateCard>eq("storeId", storeId(caller));
        if (status != null) {
            spec = spec.and(Specs.eq("status", com.bookworm.common.model.ActiveStatus.valueOf(status.name())));
        }
        Page<RateCard> page = cards.findAll(spec, pageable);
        return new PageOfRateCardResponse(page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages(),
                page.getContent().stream().map(this::response).toList());
    }

    public RateCardResponse createCard(CallerPrincipal caller, RateCardRequest request) {
        UUID storeId = storeId(caller);
        RateCard card = cardMapper.toEntity(request);
        card.setStoreId(storeId);
        card.setCurrencyId(currency(request.currencyCode()));
        requirePeriod(card);
        if (cards.existsByStoreIdAndValidFrom(storeId, card.getValidFrom())) {
            throw new DomainException(ErrorCode.RATE_CARD_START_ALREADY_EXISTS);
        }
        cards.saveAndFlush(card);
        log.info("Rate card {} created by {}", card.getId(), caller.logId());
        return response(card);
    }

    public RateCardResponse updateCard(CallerPrincipal caller, UUID cardId, RateCardRequest request, Long expectedVersion) {
        RateCard card = requireCard(caller, cardId);
        Versions.check(card, expectedVersion);
        // Checked before the update: a query after it would flush the new start date and hit the unique constraint first.
        if (cards.findByStoreIdAndValidFrom(card.getStoreId(), request.validFrom()).filter(o -> !o.getId().equals(cardId)).isPresent()) {
            throw new DomainException(ErrorCode.RATE_CARD_START_ALREADY_EXISTS);
        }
        cardMapper.update(request, card);
        UUID currencyId = currency(request.currencyCode());
        if (!currencyId.equals(card.getCurrencyId())) {
            if (rules.exists(Specs.<RateRule>eq("rateCard.id", cardId))) {
                throw new DomainException(ErrorCode.VALIDATION_FAILED, "The currency cannot change while the card has rules");
            }
            card.setCurrencyId(currencyId);
        }
        requirePeriod(card);
        cards.saveAndFlush(card);
        log.info("Rate card {} updated by {}", cardId, caller.logId());
        return response(card);
    }

    public void deleteCard(CallerPrincipal caller, UUID cardId, Long expectedVersion) {
        RateCard card = requireCard(caller, cardId);
        Versions.check(card, expectedVersion);
        rules.findAll(Specs.<RateRule>eq("rateCard.id", cardId)).forEach(rules::delete);
        cards.delete(card);
        log.info("Rate card {} deleted by {}", cardId, caller.logId());
    }

    // ------------------------------------------------------------------ rules

    @Transactional(readOnly = true)
    public PageOfRateRuleResponse listRules(CallerPrincipal caller, UUID cardId, UUID zoneId, String methodCode, Pageable pageable) {
        requireCard(caller, cardId);
        Specification<RateRule> spec = Specs.<RateRule>eq("rateCard.id", cardId);
        if (zoneId != null) {
            spec = spec.and(Specs.eq("shippingZone.id", zoneId));
        }
        if (methodCode != null && !methodCode.isBlank()) {
            spec = spec.and(Specs.eq("shippingMethod.code", methodCode));
        }
        Page<RateRule> page = rules.findAll(spec, pageable);
        return new PageOfRateRuleResponse(page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages(),
                page.getContent().stream().map(this::response).toList());
    }

    public RateRuleResponse createRule(CallerPrincipal caller, UUID cardId, RateRuleRequest request) {
        RateCard card = requireCard(caller, cardId);
        RateRule rule = ruleMapper.toEntity(request);
        bind(rule, card, request);
        requireBandFree(card, rule, null);
        card.addRateRule(rule);
        rules.saveAndFlush(rule);
        log.info("Rate rule {} created on card {} by {}", rule.getId(), cardId, caller.logId());
        return response(rule);
    }

    public RateRuleResponse updateRule(CallerPrincipal caller, UUID cardId, UUID ruleId, RateRuleRequest request,
                                       Long expectedVersion) {
        RateCard card = requireCard(caller, cardId);
        RateRule rule = requireRule(cardId, ruleId);
        Versions.check(rule, expectedVersion);
        // The new band is checked on a copy first: a query after the update would flush it and hit the database constraint.
        RateRule candidate = ruleMapper.toEntity(request);
        bind(candidate, card, request);
        requireBandFree(card, candidate, ruleId);
        ruleMapper.update(request, rule);
        rule.setShippingZone(candidate.getShippingZone());
        rule.setShippingMethod(candidate.getShippingMethod());
        rules.saveAndFlush(rule);
        log.info("Rate rule {} updated by {}", ruleId, caller.logId());
        return response(rule);
    }

    public void deleteRule(CallerPrincipal caller, UUID cardId, UUID ruleId, Long expectedVersion) {
        RateCard card = requireCard(caller, cardId);
        RateRule rule = requireRule(cardId, ruleId);
        Versions.check(rule, expectedVersion);
        card.removeRateRule(rule);
        cards.saveAndFlush(card);
        log.info("Rate rule {} deleted by {}", ruleId, caller.logId());
    }

    // ------------------------------------------------------------------ helpers

    /** Resolves the zone and method and checks the weight band, the SLA window and the price currency. */
    private void bind(RateRule rule, RateCard card, RateRuleRequest request) {
        if (rule.getMinWeightGrams() >= rule.getMaxWeightGrams()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "maxWeightGrams must be above minWeightGrams");
        }
        if (rule.getSlaMinDays() > rule.getSlaMaxDays()) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "slaMaxDays must not be below slaMinDays");
        }
        ShippingZone zone = zones.findById(request.zoneId())
                .orElseThrow(() -> new DomainException(ErrorCode.RATE_RULE_REFERENCE_NOT_FOUND, "Unknown shipping zone"));
        ShippingMethod method = methods.findByCode(request.shippingMethodCode())
                .filter(m -> m.getStatus() == com.bookworm.common.model.ActiveStatus.ACTIVE)
                .orElseThrow(() -> new DomainException(ErrorCode.RATE_RULE_REFERENCE_NOT_FOUND, "Unknown shipping method"));
        if (!currencies.codeOf(card.getCurrencyId()).equals(request.price().currency())) {
            throw new DomainException(ErrorCode.RATE_RULE_REFERENCE_NOT_FOUND, "The price currency differs from the card");
        }
        rule.setShippingZone(zone);
        rule.setShippingMethod(method);
    }

    private void requireBandFree(RateCard card, RateRule rule, UUID selfId) {
        Specification<RateRule> spec = Specs.<RateRule>eq("rateCard.id", card.getId())
                .and(Specs.eq("shippingZone.id", rule.getShippingZone().getId()))
                .and(Specs.eq("shippingMethod.id", rule.getShippingMethod().getId()))
                .and(Specs.le("minWeightGrams", rule.getMaxWeightGrams() - 1))
                .and(Specs.ge("maxWeightGrams", rule.getMinWeightGrams() + 1));
        boolean overlap = rules.findAll(spec).stream().anyMatch(o -> !o.getId().equals(selfId));
        if (overlap) {
            throw new DomainException(ErrorCode.RATE_RULE_BAND_OVERLAP);
        }
    }

    private void requirePeriod(RateCard card) {
        if (card.getValidTo() != null && card.getValidTo().isBefore(card.getValidFrom())) {
            throw new DomainException(ErrorCode.VALIDATION_FAILED, "validTo must not be before validFrom");
        }
    }

    private UUID currency(String code) {
        return referenceData.currencyId(code).orElseThrow(() -> new DomainException(ErrorCode.RATE_CARD_CURRENCY_NOT_FOUND));
    }

    private UUID storeId(CallerPrincipal caller) {
        return caller.storeId() != null ? caller.storeId() : storePolicy.defaultStorePolicy().storeId();
    }

    private RateCard requireCard(CallerPrincipal caller, UUID cardId) {
        return cards.findById(cardId).filter(c -> c.getStoreId().equals(storeId(caller)))
                .orElseThrow(() -> DomainException.notFound("Rate card"));
    }

    private RateRule requireRule(UUID cardId, UUID ruleId) {
        return rules.findById(ruleId).filter(r -> r.getRateCard().getId().equals(cardId))
                .orElseThrow(() -> DomainException.notFound("Rate rule"));
    }

    private RateCardResponse response(RateCard c) {
        RateCardResponse b = cardMapper.toRateCardResponse(c, currencies);
        return new RateCardResponse(b.id(), b.storeId(), b.name(), b.currency(), b.validFrom(), b.validTo(), b.status(),
                (int) rules.count(Specs.<RateRule>eq("rateCard.id", c.getId())), b.createdAt(), b.createdBy(),
                b.updatedAt(), b.updatedBy(), b.version());
    }

    private RateRuleResponse response(RateRule r) {
        RateRuleResponse b = ruleMapper.toRateRuleResponse(r, currencies);
        return new RateRuleResponse(b.id(), b.rateCardId(), new ZoneRef(r.getShippingZone().getId(), r.getShippingZone().getCode()),
                new RateRuleResponse.ShippingMethod(r.getShippingMethod().getCode()), b.minWeightGrams(),
                b.maxWeightGrams(), b.price(), b.slaMinDays(), b.slaMaxDays(), b.version());
    }
}
