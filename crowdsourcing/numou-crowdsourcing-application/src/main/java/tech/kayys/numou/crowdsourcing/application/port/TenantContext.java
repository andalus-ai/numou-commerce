package tech.kayys.numou.crowdsourcing.application.port;

/** Supplies the authenticated tenant from trusted execution context, never request payload. */
public interface TenantContext {
    String requiredTenantId();
}
