package com.bookworm.api.mapping;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.UUID;

import org.mapstruct.Named;
import org.springframework.stereotype.Component;

import com.bookworm.api.model.Money;
import com.bookworm.api.model.PositiveMoney;

/**
 * Conversions shared by all mappers. Every method is {@link Named} (or static and called from a generated
 * expression), so MapStruct never applies one implicitly to an unrelated property.
 */
@Component
public class CommonMappings {

    /** Money amounts are exchanged as strings with exactly two decimals. */
    private static final int SCALE = 2;

    /** Request strings: blank becomes {@code null}, otherwise trimmed. */
    @Named("trimToNull")
    public String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.strip();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Request strings that are compared case-insensitively (e-mail, slugs): trimmed and lower-cased. */
    @Named("trimToLowerNull")
    public String trimToLowerNull(String value) {
        String trimmed = trimToNull(value);
        return trimmed == null ? null : trimmed.toLowerCase(Locale.ROOT);
    }

    /** {@code 12.5 -> "12.50"}; {@code null -> null}. Plain notation, never an exponent. */
    @Named("amountText")
    public String amountText(BigDecimal amount) {
        return amount == null ? null : amount.setScale(SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    /** {@code "12.50" -> 12.50}; {@code null -> null}. */
    @Named("amountValue")
    public BigDecimal amountValue(Money money) {
        return money == null || money.amount() == null ? null : new BigDecimal(money.amount());
    }

    /** {@code null} when the amount or the currency is unknown, so optional prices stay absent. */
    public static Money money(BigDecimal amount, UUID currencyId, CurrencyCodes currencies) {
        if (amount == null || currencyId == null) {
            return null;
        }
        return new Money(amountOf(amount), currencies.codeOf(currencyId));
    }

    /** As {@link #money(BigDecimal, UUID, CurrencyCodes)} for a currency code that is already known. */
    public static Money money(BigDecimal amount, String currencyCode) {
        if (amount == null || currencyCode == null) {
            return null;
        }
        return new Money(amountOf(amount), currencyCode);
    }

    /** Variant for amounts the API declares strictly positive. */
    public static PositiveMoney positiveMoney(BigDecimal amount, UUID currencyId, CurrencyCodes currencies) {
        if (amount == null || currencyId == null) {
            return null;
        }
        return new PositiveMoney(amountOf(amount), currencies.codeOf(currencyId));
    }

    /** ISO code for a currency primary key; {@code null} when the key is unknown. */
    public static String currencyCode(UUID currencyId, CurrencyCodes currencies) {
        return currencyId == null ? null : currencies.codeOf(currencyId);
    }

    private static String amountOf(BigDecimal amount) {
        return amount.setScale(SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}
