package tech.kayys.numou.commerce.marketplace.application.port;

/** Authorization boundary delegated to Party/Identity and Access Control adapters. */
public interface SellerListingAuthorization {
    void requireCanManageListing(String tenantId, String actorPartyId, String sellerPartyId);
}
