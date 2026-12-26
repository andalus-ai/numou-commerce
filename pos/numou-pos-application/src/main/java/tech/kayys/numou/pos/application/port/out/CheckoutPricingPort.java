package tech.kayys.numou.pos.application.port.out;

import tech.kayys.numou.foundation.domain.valueobject.Money;
import tech.kayys.numou.pos.domain.Sale;

/**
 * Resolves the authoritative payable amount for the exact persisted sale snapshot.
 *
 * <p>Implementations must price the supplied sale lines and their accepted unit-price
 * snapshots. They must not silently replace those prices with current catalog or
 * price-list values. A deliberate repricing operation belongs before checkout and
 * must update the sale through its normal versioned command path. Applicable tax,
 * discount and promotion effects may be included in the returned total, but their
 * policies remain owned by the Pricing and Promotion capabilities.</p>
 *
 * <p>The first successful checkout persists this amount in its checkout session.
 * Retries must reuse that persisted amount rather than invoke pricing again.</p>
 */
@FunctionalInterface
public interface CheckoutPricingPort {
    Money quote(String tenantId, Sale sale);
}
