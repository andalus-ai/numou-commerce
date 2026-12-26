package tech.kayys.numou.pos.application.port.out;

import java.util.UUID;

/**
 * Outbound boundary to the Inventory capability. Implementations belong to the
 * host/integration layer; POS never owns stock or reservation persistence.
 *
 * <p>Every operation must be tenant-scoped and durably idempotent. A replay
 * with the same key and semantic request returns the original outcome; a
 * changed request under the same key must fail explicitly. Transport failures
 * are ambiguous and must be retried with the same key.</p>
 */
public interface CheckoutInventoryPort {
    Reservation reserve(String tenantId, UUID checkoutId, UUID saleId, String idempotencyKey);

    /** Reads authoritative reservation state; POS never infers expiry from its own clock. */
    ReservationSnapshot inspect(String tenantId, String reservationReference);

    /** Atomically consumes the reservation through Inventory's stock-issue operation. */
    void commit(String tenantId, String reservationReference, String idempotencyKey);

    /** Releases an active reservation; repeated identical releases are safe. */
    void release(String tenantId, String reservationReference, String idempotencyKey);

    enum ReservationStatus { ACTIVE, COMMITTED, RELEASED, EXPIRED, UNKNOWN }

    record ReservationSnapshot(ReservationStatus status) {
        public ReservationSnapshot { java.util.Objects.requireNonNull(status, "status"); }
    }

    record Reservation(String reference) {
        public Reservation {
            if (reference == null || reference.isBlank()) {
                throw new IllegalArgumentException("reservation reference cannot be blank");
            }
            reference = reference.trim();
        }
    }
}
