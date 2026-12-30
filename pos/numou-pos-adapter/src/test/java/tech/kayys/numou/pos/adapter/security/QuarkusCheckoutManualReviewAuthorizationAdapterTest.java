package tech.kayys.numou.pos.adapter.security;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.security.TestSecurity;
import jakarta.inject.Inject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@QuarkusTest
class QuarkusCheckoutManualReviewAuthorizationAdapterTest {
    private static final String TENANT = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";

    @Inject
    QuarkusCheckoutManualReviewAuthorizationAdapter authorization;

    @Test
    @TestSecurity(user = "operator-17", roles = "POS_CHECKOUT_MANUAL_REVIEW_RESOLVE",
            attributes = {"tenant_id=" + TENANT})
    void acceptsAuthenticatedActorOnlyForClaimedTenant() {
        assertEquals("operator-17", authorization.requireCanResolve(TENANT));
    }

    @Test
    @TestSecurity(user = "operator-17", roles = "POS_CHECKOUT_MANUAL_REVIEW_RESOLVE",
            attributes = {"tenant_id=" + TENANT})
    void rejectsDifferentTenant() {
        assertThrows(SecurityException.class,
                () -> authorization.requireCanResolve("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"));
    }

    @Test
    @TestSecurity(user = "operator-17", attributes = {"tenant_id=" + TENANT})
    void rejectsMissingResolutionRole() {
        assertThrows(SecurityException.class, () -> authorization.requireCanResolve(TENANT));
    }
}
