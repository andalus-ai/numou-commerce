package tech.kayys.numou.pos.application.port.out;

import tech.kayys.numou.pos.domain.CheckoutSession;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped persistence boundary for the POS checkout saga state.
 * Updates use optimistic version checks; implementations must not silently
 * accept stale writes. Recovery claims are short-lived coordination leases;
 * domain state remains authoritative.
 */
public interface CheckoutRepository {
    Optional<CheckoutSession> find(String tenantId, UUID checkoutId);

    CheckoutSession create(CheckoutSession checkout);

    CheckoutSession update(CheckoutSession checkout, long expectedVersion);

    /**
     * Atomically claims a bounded batch for one recovery invocation. Implementations
     * must skip rows with an unexpired claim and use the supplied lease timestamps consistently.
     */
    List<CheckoutSession> claimRecoverable(String tenantId, UUID claimToken,
            Instant now, Instant leaseUntil, int limit);

    /** Lists operator-actionable checkouts without placing them back in automatic recovery. */
    List<CheckoutSession> findManualReviewRequired(String tenantId, int limit);

    /** Releases only claims owned by the supplied invocation token. */
    void releaseRecoveryClaims(String tenantId, UUID claimToken);
}
