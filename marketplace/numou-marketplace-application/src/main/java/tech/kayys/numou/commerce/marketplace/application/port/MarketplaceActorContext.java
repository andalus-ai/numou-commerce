package tech.kayys.numou.commerce.marketplace.application.port;

/** Authenticated actor identity, resolved by the host security integration. */
public interface MarketplaceActorContext {
    String requiredActorPartyId();
}
