package tech.kayys.numou.commerce.pricing.application.command;

import tech.kayys.numou.commerce.offering.domain.ProductOfferingId;
import tech.kayys.numou.commerce.pricing.domain.PricingContext;

import java.math.BigDecimal;
import java.util.List;
import java.util.HashSet;
import java.util.Set;
import java.util.Objects;
import java.util.UUID;

/** Complete, normalized checkout pricing request; configuration is already validated by Commerce. */
public record ResolveCheckoutPriceQuoteCommand(
        String tenantId,
        String buyerPartyId,
        UUID cartId,
        String idempotencyKey,
        List<Line> lines
) {
    public ResolveCheckoutPriceQuoteCommand {
        tenantId = required(tenantId, "tenantId");
        buyerPartyId = required(buyerPartyId, "buyerPartyId");
        Objects.requireNonNull(cartId, "cartId is required");
        idempotencyKey = required(idempotencyKey, "idempotencyKey");
        if (idempotencyKey.length() > 200) throw new IllegalArgumentException("idempotencyKey exceeds 200 characters");
        lines = List.copyOf(Objects.requireNonNull(lines, "lines are required"));
        if (lines.isEmpty()) throw new IllegalArgumentException("at least one checkout line is required");
        Set<UUID> listingIds = new HashSet<>();
        for (Line line : lines) {
            if (!listingIds.add(line.listingId()))
                throw new IllegalArgumentException("listingId must be unique within a quote request");
            if (line.pricingContext().customerRef() != null
                    && !buyerPartyId.equals(line.pricingContext().customerRef()))
                throw new IllegalArgumentException("pricing context customer does not match buyerPartyId");
            if (!line.productId().equals(line.pricingContext().configuration().productId().toString()))
                throw new IllegalArgumentException("configuration product does not match checkout line");
            if (!"COMPLETED".equals(line.pricingContext().configuration().status().name()))
                throw new IllegalArgumentException("checkout pricing requires a completed validated configuration");
        }
    }

    public record Line(
            UUID listingId,
            ProductOfferingId offeringId,
            String sellerPartyId,
            String sourcePriceQuoteId,
            String productId,
            String description,
            BigDecimal quantity,
            String unit,
            PricingContext pricingContext
    ) {
        public Line {
            Objects.requireNonNull(listingId, "listingId is required");
            Objects.requireNonNull(offeringId, "offeringId is required");
            sellerPartyId = required(sellerPartyId, "sellerPartyId");
            sourcePriceQuoteId = required(sourcePriceQuoteId, "sourcePriceQuoteId");
            productId = required(productId, "productId");
            description = required(description, "description");
            Objects.requireNonNull(quantity, "quantity is required");
            if (quantity.signum() <= 0) throw new IllegalArgumentException("quantity must be positive");
            unit = required(unit, "unit");
            Objects.requireNonNull(pricingContext, "pricingContext is required");
            if (!offeringId.equals(pricingContext.offeringId()))
                throw new IllegalArgumentException("pricing context offering does not match checkout line");
        }
    }

    private static String required(String value, String field) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(field + " is required");
        return value.trim();
    }
}
