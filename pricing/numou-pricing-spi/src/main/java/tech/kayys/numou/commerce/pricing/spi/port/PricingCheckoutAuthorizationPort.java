package tech.kayys.numou.commerce.pricing.spi.port;

import tech.kayys.numou.commerce.offering.domain.ProductOfferingId;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionStage;

/** Verifies the authenticated tenant/buyer may obtain a quote for every requested offering. */
public interface PricingCheckoutAuthorizationPort {
    CompletionStage<Void> authorize(String tenantId, String buyerPartyId, UUID cartId,
                                    List<ProductOfferingId> offeringIds);
}
