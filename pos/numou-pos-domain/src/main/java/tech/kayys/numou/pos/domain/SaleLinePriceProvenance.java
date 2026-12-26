package tech.kayys.numou.pos.domain;

import tech.kayys.numou.foundation.domain.valueobject.Money;
import java.util.List;
import java.util.Objects;

/** Domain-neutral evidence of how an accepted unit price was composed. */
public record SaleLinePriceProvenance(String priceListReference, Money baseUnitPrice,
        List<SaleLinePriceAdjustment> adjustments) {
    public SaleLinePriceProvenance {
        Objects.requireNonNull(priceListReference, "priceListReference cannot be null");
        Objects.requireNonNull(baseUnitPrice, "baseUnitPrice cannot be null");
        Objects.requireNonNull(adjustments, "adjustments cannot be null");
        priceListReference = priceListReference.trim();
        if (priceListReference.isEmpty()) throw new IllegalArgumentException("priceListReference cannot be blank");
        if (baseUnitPrice.isNegative()) throw new IllegalArgumentException("baseUnitPrice cannot be negative");
        adjustments = List.copyOf(adjustments);
        Money calculated = baseUnitPrice;
        for (SaleLinePriceAdjustment adjustment : adjustments) {
            Objects.requireNonNull(adjustment, "adjustments cannot contain null");
            if (!baseUnitPrice.currency().equals(adjustment.amount().currency()))
                throw new IllegalArgumentException("price adjustments must use the base price currency");
            calculated = calculated.add(adjustment.amount());
        }
        if (calculated.isNegative()) throw new IllegalArgumentException("provenance cannot produce a negative unit price");
    }

    public Money finalUnitPrice() {
        Money result = baseUnitPrice;
        for (SaleLinePriceAdjustment adjustment : adjustments) result = result.add(adjustment.amount());
        return result;
    }
}
