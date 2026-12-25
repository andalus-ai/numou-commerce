package tech.kayys.numou.pos.application.port.out;

import tech.kayys.numou.pos.domain.CheckoutSession;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Tenant-scoped persistence boundary for the local checkout saga state. */
public interface CheckoutRepository {
    Optional<CheckoutSession> find(String tenantId, UUID checkoutId);

    List<CheckoutSession> findRecoverable(String tenantId, int limit);

    CheckoutSession create(CheckoutSession checkout);

    CheckoutSession update(CheckoutSession checkout, long expectedVersion);
}
