package tech.kayys.numou.commerce.marketplace.application;

import tech.kayys.numou.commerce.marketplace.application.port.MarketplaceActorContext;
import tech.kayys.numou.commerce.marketplace.application.port.MarketplaceListingRepository;
import tech.kayys.numou.commerce.marketplace.application.port.MarketplaceTenantContext;
import tech.kayys.numou.commerce.marketplace.application.port.SellerListingAuthorization;
import tech.kayys.numou.commerce.marketplace.domain.MarketplaceListing;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Application use cases for seller-owned marketplace listing visibility. */
public final class MarketplaceListingApplicationService {
    private final MarketplaceListingRepository listings;
    private final MarketplaceTenantContext tenantContext;
    private final MarketplaceActorContext actorContext;
    private final SellerListingAuthorization authorization;

    public MarketplaceListingApplicationService(
            MarketplaceListingRepository listings,
            MarketplaceTenantContext tenantContext,
            MarketplaceActorContext actorContext,
            SellerListingAuthorization authorization) {
        this.listings = Objects.requireNonNull(listings, "listings");
        this.tenantContext = Objects.requireNonNull(tenantContext, "tenantContext");
        this.actorContext = Objects.requireNonNull(actorContext, "actorContext");
        this.authorization = Objects.requireNonNull(authorization, "authorization");
    }

    public MarketplaceListing publish(UUID listingId, Instant now) {
        return transition(listingId, now, Action.PUBLISH);
    }

    public MarketplaceListing pause(UUID listingId, Instant now) {
        return transition(listingId, now, Action.PAUSE);
    }

    public MarketplaceListing archive(UUID listingId, Instant now) {
        return transition(listingId, now, Action.ARCHIVE);
    }

    private MarketplaceListing transition(UUID listingId, Instant now, Action action) {
        Objects.requireNonNull(listingId, "listingId");
        Objects.requireNonNull(now, "now");
        String tenantId = tenantContext.requiredTenantId();
        String actorId = actorContext.requiredActorPartyId();
        MarketplaceListing listing = listings.findByTenantAndId(tenantId, listingId)
                .orElseThrow(() -> new IllegalArgumentException("Listing not found"));
        authorization.requireCanManageListing(tenantId, actorId, listing.sellerPartyId());

        MarketplaceListing changed = switch (action) {
            case PUBLISH -> listing.publish(now);
            case PAUSE -> listing.pause(now);
            case ARCHIVE -> listing.archive(now);
        };
        return listings.save(changed);
    }

    private enum Action { PUBLISH, PAUSE, ARCHIVE }
}
