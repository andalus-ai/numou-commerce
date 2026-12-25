package tech.kayys.numou.pos.application.port.out;

import java.util.Objects;
import java.util.UUID;

/**
 * Outbound boundary to the Inventory capability.
 *
 * <p>Implementations must use tenant-scoped, durable idempotency for every
 * operation. Reservation identity and stock truth remain owned by Inventory.</p>
 */
public interface CheckoutInventoryPort {
    Reservation reserve(String tenantId, UUID checkoutId, UUID saleId, String idempotencyKey);

    void commit(String tenantId, String reservationReference, String idempotencyKey);

    void release(String tenantId, String reservationReference, String idempotencyKey);

    record Reservation(String reference) {
        public Reservation {
            Objects.requireNonNull(reference, "reservation reference is required");
            if (reference.isBlank()) throw new IllegalArgumentException("reservation reference cannot be blank");
            reference = reference.trim();
        }
    }
}
