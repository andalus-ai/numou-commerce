package tech.kayys.numou.pos.domain;

import tech.kayys.numou.foundation.domain.valueobject.Money;
import java.util.Objects;

/** A unit-price adjustment with an opaque reference to its source capability record. */
public record SaleLinePriceAdjustment(Kind kind, String sourceReference, Money amount) {
    public enum Kind { PRICE_ADJUSTMENT, PROMOTION }

    public SaleLinePriceAdjustment {
        Objects.requireNonNull(kind, "kind cannot be null");
        Objects.requireNonNull(sourceReference, "sourceReference cannot be null");
        Objects.requireNonNull(amount, "amount cannot be null");
        sourceReference = sourceReference.trim();
        if (sourceReference.isEmpty()) throw new IllegalArgumentException("sourceReference cannot be blank");
    }
}
