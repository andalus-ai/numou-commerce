package tech.kayys.numou.pos.adapter.security;

import io.quarkus.security.identity.SecurityIdentity;
import jakarta.enterprise.context.RequestScoped;
import jakarta.inject.Inject;
import tech.kayys.numou.pos.application.CheckoutManualReviewResolutionService.AuthorizationPort;

import java.security.Principal;
import java.util.Objects;

/**
 * Binds the POS authorization port to the authenticated Quarkus identity.
 *
 * The tenant claim must be populated by the trusted authentication mechanism
 * (for example, a validated JWT claim mapper). A request header is never treated
 * as proof of tenant membership.
 */
@RequestScoped
public class QuarkusCheckoutManualReviewAuthorizationAdapter implements AuthorizationPort {
    public static final String RESOLVE_ROLE = "POS_CHECKOUT_MANUAL_REVIEW_RESOLVE";
    public static final String TENANT_ATTRIBUTE = "tenant_id";

    private final SecurityIdentity identity;

    @Inject
    public QuarkusCheckoutManualReviewAuthorizationAdapter(SecurityIdentity identity) {
        this.identity = Objects.requireNonNull(identity, "identity");
    }

    @Override
    public String requireCanResolve(String tenantId) {
        if (identity.isAnonymous()) {
            throw new SecurityException("Authentication is required");
        }
        if (!identity.hasRole(RESOLVE_ROLE)) {
            throw new SecurityException("Missing permission " + RESOLVE_ROLE);
        }

        String authenticatedTenant = identity.getAttribute(TENANT_ATTRIBUTE);
        if (authenticatedTenant == null || !authenticatedTenant.equals(tenantId)) {
            // No cross-tenant override, fallback, or caller-supplied actor is accepted.
            throw new SecurityException("Authenticated identity is not authorized for this tenant");
        }

        Principal principal = identity.getPrincipal();
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            throw new SecurityException("Authenticated identity has no stable actor identifier");
        }
        return principal.getName();
    }
}
