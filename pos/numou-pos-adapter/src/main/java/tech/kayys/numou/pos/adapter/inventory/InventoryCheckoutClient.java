package tech.kayys.numou.pos.adapter.inventory;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Host-provided client for the Inventory capability's sale-level reservation API.
 * The Inventory implementation must reserve all demand lines atomically and durably
 * under the tenant + idempotency key. This is a transport-neutral boundary.
 */
public interface InventoryCheckoutClient {
    ReservationReceipt reserve(ReserveSaleRequest request);
    void commit(String tenantId, String reservationReference, String idempotencyKey);
    void release(String tenantId, String reservationReference, String idempotencyKey);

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

    record ReservationReceipt(String tenantId, UUID checkoutId, String reservationReference) {
        public ReservationReceipt {
            tenantId = required(tenantId, "tenantId");
            Objects.requireNonNull(checkoutId, "checkoutId");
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
