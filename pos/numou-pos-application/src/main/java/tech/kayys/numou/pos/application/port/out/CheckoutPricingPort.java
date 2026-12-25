package tech.kayys.numou.pos.application.port.out;

import tech.kayys.numou.foundation.domain.valueobject.Money;
import tech.kayys.numou.pos.domain.Sale;

/** Resolves a trusted, authoritative quote for a persisted POS sale. */
@FunctionalInterface
public interface CheckoutPricingPort {
    Money quote(String tenantId, Sale sale);
}
