package tech.kayys.numou.commerce.pricing.domain.checkout;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** Immutable, tenant- and buyer-scoped quote snapshot for one checkout request. */
public record CheckoutPriceQuote(
        UUID id,
        String tenantId,
        String buyerPartyId,
        UUID cartId,
        String currency,
        Instant issuedAt,
        Instant validUntil,
        List<CheckoutPriceQuoteLine> lines
) {
    public CheckoutPriceQuote {
        Objects.requireNonNull(id, "id is required");
        tenantId = required(tenantId, "tenantId");
        buyerPartyId = required(buyerPartyId, "buyerPartyId");
        Objects.requireNonNull(cartId, "cartId is required");
        currency = required(currency, "currency").toUpperCase(java.util.Locale.ROOT);
        if (!currency.matches("[A-Z]{3}")) throw new IllegalArgumentException("currency must be a three-letter code");
        Objects.requireNonNull(issuedAt, "issuedAt is required");
        Objects.requireNonNull(validUntil, "validUntil is required");
        if (!validUntil.isAfter(issuedAt)) throw new IllegalArgumentException("validUntil must be after issuedAt");
        lines = List.copyOf(Objects.requireNonNull(lines, "lines are required"));
        if (lines.isEmpty()) throw new IllegalArgumentException("quote must contain at least one line");
        var listingIds = new HashSet<UUID>();
        for (CheckoutPriceQuoteLine line : lines) {
            if (!listingIds.add(line.listingId())) throw new IllegalArgumentException("duplicate listingId in quote");
            if (!currency.equals(line.unitPrice().currency()))
                throw new IllegalArgumentException("all quote lines must use the quote currency");
        }
    }

    public String quoteId() { return id.toString(); }

    private static String required(String value, String field) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(field + " is required");
        return value.trim();
    }
}
