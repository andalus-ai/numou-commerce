package tech.kayys.numou.pos.adapter.inventory;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Host-provided client for Inventory's atomic sale-level reservation API.
 * This transport-neutral contract does not implement stock or reservation state.
 */
public interface InventoryCheckoutClient {
    ReservationReceipt reserve(ReserveSaleRequest request);
    ReservationStatusSnapshot inspect(String tenantId, String reservationReference);
    void commit(String tenantId, String reservationReference, String idempotencyKey);
    void release(String tenantId, String reservationReference, String idempotencyKey);

    enum ReservationStatus { ACTIVE, COMMITTED, RELEASED, EXPIRED, UNKNOWN }

    record ReservationStatusSnapshot(ReservationStatus status) {
        public ReservationStatusSnapshot { Objects.requireNonNull(status, "status"); }
    }

    record ReserveSaleRequest(String tenantId, UUID checkoutId, UUID saleId, String idempotencyKey,
                              List<CheckoutInventoryDemandResolver.ReservationLine> lines) {
        public ReserveSaleRequest {
            tenantId = required(tenantId, "tenantId");
            Objects.requireNonNull(checkoutId, "checkoutId");
            Objects.requireNonNull(saleId, "saleId");
            idempotencyKey = required(idempotencyKey, "idempotencyKey");
            lines = List.copyOf(Objects.requireNonNull(lines, "lines"));
            if (lines.isEmpty()) throw new IllegalArgumentException("reservation demand cannot be empty");
        }
    }

    record ReservationReceipt(String tenantId, UUID checkoutId, UUID saleId, String reservationReference) {
        public ReservationReceipt {
            tenantId = required(tenantId, "tenantId");
            Objects.requireNonNull(checkoutId, "checkoutId");
            Objects.requireNonNull(saleId, "saleId");
            reservationReference = required(reservationReference, "reservationReference");
        }
    }

    private static String required(String value, String name) {
        Objects.requireNonNull(value, name + " is required");
        String normalized = value.trim();
        if (normalized.isEmpty()) throw new IllegalArgumentException(name + " cannot be blank");
        return normalized;
    }
}
