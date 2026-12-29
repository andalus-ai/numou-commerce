package tech.kayys.numou.commerce.pricing.domain.checkout;

import tech.kayys.numou.commerce.offering.domain.ProductOfferingId;
import tech.kayys.numou.foundation.domain.valueobject.Money;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/** Immutable, per-listing price snapshot returned by Pricing for checkout. */
public record CheckoutPriceQuoteLine(
        UUID listingId,
        ProductOfferingId offeringId,
        String sellerPartyId,
        String sourcePriceQuoteId,
        String productId,
        String description,
        BigDecimal quantity,
        String unit,
        Money unitPrice
) {
    public CheckoutPriceQuoteLine {
        Objects.requireNonNull(listingId, "listingId is required");
        Objects.requireNonNull(offeringId, "offeringId is required");
        sellerPartyId = required(sellerPartyId, "sellerPartyId");
        sourcePriceQuoteId = required(sourcePriceQuoteId, "sourcePriceQuoteId");
        productId = required(productId, "productId");
        description = required(description, "description");
        Objects.requireNonNull(quantity, "quantity is required");
        if (quantity.signum() <= 0) throw new IllegalArgumentException("quantity must be positive");
        unit = required(unit, "unit");
        Objects.requireNonNull(unitPrice, "unitPrice is required");
        if (unitPrice.amount().signum() < 0) throw new IllegalArgumentException("unitPrice cannot be negative");
    }

    private static String required(String value, String field) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(field + " is required");
        return value.trim();
    }
}
