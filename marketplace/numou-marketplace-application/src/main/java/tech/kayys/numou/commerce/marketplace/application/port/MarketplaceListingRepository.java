package tech.kayys.numou.commerce.marketplace.application.port;

import tech.kayys.numou.commerce.marketplace.domain.MarketplaceListing;
import java.util.Optional;
import java.util.UUID;

/** Persistence port; implementations must enforce tenant predicates and optimistic locking. */
public interface MarketplaceListingRepository {
    Optional<MarketplaceListing> findByTenantAndId(String tenantId, UUID listingId);
    MarketplaceListing save(MarketplaceListing listing);
}
