package tech.kayys.numou.pos.application.port.out;

import tech.kayys.numou.foundation.domain.valueobject.Money;
import tech.kayys.numou.pos.domain.Sale;

/** Resolves a trusted, persisted sale quote; callers cannot supply the payable total. */
@FunctionalInterface
public interface CheckoutPricingPort {
    Money quote(String tenantId, Sale sale);
}
