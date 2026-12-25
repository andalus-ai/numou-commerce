package tech.kayys.numou.pos.application.port.out;

import tech.kayys.numou.pos.domain.CheckoutSession;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Tenant-scoped persistence boundary for the POS checkout saga state.
 * Updates use optimistic version checks; implementations must not silently
 * accept stale writes.
 */
public interface CheckoutRepository {
    Optional<CheckoutSession> find(String tenantId, UUID checkoutId);

    CheckoutSession create(CheckoutSession checkout);

    CheckoutSession update(CheckoutSession checkout, long expectedVersion);

    /** Returns a bounded, tenant-scoped batch of sessions eligible for reconciliation. */
    List<CheckoutSession> findRecoverable(String tenantId, int limit);
}
