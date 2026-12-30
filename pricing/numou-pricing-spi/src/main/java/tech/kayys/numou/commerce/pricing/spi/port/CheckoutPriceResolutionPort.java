package tech.kayys.numou.commerce.pricing.spi.port;

import tech.kayys.numou.commerce.pricing.domain.PriceResult;
import tech.kayys.numou.commerce.pricing.domain.PricingContext;

import java.util.concurrent.CompletionStage;

/**
 * Tenant-scoped price resolution boundary for checkout.
 * Implementations must resolve the price book and option adjustments inside the
 * supplied tenant; a global or caller-selected tenant fallback is not permitted.
 */
public interface CheckoutPriceResolutionPort {
    CompletionStage<PriceResult> resolve(String tenantId, PricingContext context);
}
