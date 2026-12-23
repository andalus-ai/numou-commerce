package tech.kayys.numou.commerce.marketplace.application.port;

/** Resolves tenant identity from authenticated execution context, never from request data. */
public interface MarketplaceTenantContext {
    String requiredTenantId();
}
