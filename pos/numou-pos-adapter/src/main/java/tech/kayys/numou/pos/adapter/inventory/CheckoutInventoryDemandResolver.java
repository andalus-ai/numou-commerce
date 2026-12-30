package tech.kayys.numou.pos.adapter.inventory;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Resolves the immutable demand snapshot associated with a specific checkout.
 * Implementations must not re-read a mutable live cart when retrying a reservation.
 */
@FunctionalInterface
public interface CheckoutInventoryDemandResolver {
    List<ReservationLine> resolve(String tenantId, UUID checkoutId, UUID saleId);

    record ReservationLine(UUID saleLineId, String inventoryItemId, String warehouseId,
                           BigDecimal quantity, String unitOfMeasure) {
        public ReservationLine {
            Objects.requireNonNull(saleLineId, "saleLineId");
            inventoryItemId = required(inventoryItemId, "inventoryItemId");
            warehouseId = required(warehouseId, "warehouseId");
            Objects.requireNonNull(quantity, "quantity");
            if (quantity.signum() <= 0) throw new IllegalArgumentException("quantity must be positive");
            unitOfMeasure = required(unitOfMeasure, "unitOfMeasure");
        }
    }

    private static String required(String value, String name) {
        Objects.requireNonNull(value, name + " is required");
        String normalized = value.trim();
        if (normalized.isEmpty()) throw new IllegalArgumentException(name + " cannot be blank");
        return normalized;
    }
}
