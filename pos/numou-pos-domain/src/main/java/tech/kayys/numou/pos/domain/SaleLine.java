package tech.kayys.numou.pos.domain;

import tech.kayys.numou.foundation.domain.valueobject.Money;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.UUID;

/** Sale-time item and accepted unit-price snapshot; catalog and pricing rules remain external. */
public record SaleLine(UUID id, String itemReference, String displayName, String sku,
        BigDecimal quantity, String unitOfMeasure, Money unitPrice,
        String productOfferingReference, SaleLinePriceProvenance priceProvenance) {

    public SaleLine(UUID id, String itemReference, String displayName, String sku,
            BigDecimal quantity, String unitOfMeasure, Money unitPrice) {
        this(id, itemReference, displayName, sku, quantity, unitOfMeasure, unitPrice, null, null);
    }

    /** Compatibility constructor for callers supplying an Offering reference. */
    public SaleLine(UUID id, String itemReference, String displayName, String sku,
            BigDecimal quantity, String unitOfMeasure, Money unitPrice, String productOfferingReference) {
        this(id, itemReference, displayName, sku, quantity, unitOfMeasure, unitPrice,
                productOfferingReference, null);
    }

    public SaleLine {
        Objects.requireNonNull(id, "line id cannot be null");
        Objects.requireNonNull(itemReference, "item reference cannot be null");
        Objects.requireNonNull(displayName, "display name cannot be null");
        Objects.requireNonNull(quantity, "quantity cannot be null");
        Objects.requireNonNull(unitOfMeasure, "unit of measure cannot be null");
        Objects.requireNonNull(unitPrice, "unit price cannot be null");
        itemReference = itemReference.trim();
        displayName = displayName.trim();
        unitOfMeasure = unitOfMeasure.trim();
        if (itemReference.isEmpty()) throw new IllegalArgumentException("item reference cannot be blank");
        if (displayName.isEmpty()) throw new IllegalArgumentException("display name cannot be blank");
        if (unitOfMeasure.isEmpty()) throw new IllegalArgumentException("unit of measure cannot be blank");
        if (quantity.signum() <= 0) throw new IllegalArgumentException("quantity must be greater than zero");
        if (unitPrice.isNegative()) throw new IllegalArgumentException("unit price cannot be negative");
        if (sku != null) {
            sku = sku.trim();
            if (sku.isEmpty()) sku = null;
        }
        if (productOfferingReference != null) {
            productOfferingReference = productOfferingReference.trim();
            if (productOfferingReference.isEmpty()) productOfferingReference = null;
        }
        if (priceProvenance != null) {
            if (!unitPrice.currency().equals(priceProvenance.baseUnitPrice().currency()))
                throw new IllegalArgumentException("price provenance currency must match unit price currency");
            if (priceProvenance.finalUnitPrice().amount().compareTo(unitPrice.amount()) != 0)
                throw new IllegalArgumentException("price provenance must reconcile to accepted unit price");
        }
    }

    /** Returns the unrounded extended amount; rounding policy remains external. */
    public Money extendedAmount() { return unitPrice.multiply(quantity); }
}
