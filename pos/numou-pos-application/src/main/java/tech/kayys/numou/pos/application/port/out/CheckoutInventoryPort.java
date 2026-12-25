package tech.kayys.numou.pos.application.port.out;

import java.util.Objects;
import java.util.UUID;

/**
 * Outbound boundary to the Inventory capability.
 *
 * <p>Implementations must use tenant-scoped, durable idempotency for every
 * operation. Reservation identity and stock truth remain owned by Inventory.
 * Transport failures are ambiguous: implementations must recover by retrying
 * the same key or querying the durable operation, never by generating a new key.</p>
 */
public interface CheckoutInventoryPort {
    /**
     * Reserves the sale's required stock and returns Inventory's durable
     * reservation reference. Replaying the same key and request returns the
     * same reference; changing the request under that key must conflict.
     */
    Reservation reserve(String tenantId, UUID checkoutId, UUID saleId, String idempotencyKey);

    /**
     * Atomically consumes the reservation in Inventory. Replays must be safe;
     * a reservation released or committed already must return its durable
     * terminal outcome rather than creating another stock movement.
     */
    void commit(String tenantId, String reservationReference, String idempotencyKey);

    /**
     * Releases an active reservation. Replays must be safe and must not undo
     * a committed stock issue.
     */
    void release(String tenantId, String reservationReference, String idempotencyKey);

    record Reservation(String reference) {
        public Reservation {
            Objects.requireNonNull(reference, "reservation reference is required");
            if (reference.isBlank()) throw new IllegalArgumentException("reservation reference cannot be blank");
            reference = reference.trim();
        }
    }
}
