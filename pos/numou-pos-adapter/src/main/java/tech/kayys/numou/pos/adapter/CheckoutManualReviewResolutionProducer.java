package tech.kayys.numou.pos.adapter;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import tech.kayys.numou.pos.adapter.persistence.PostgresCheckoutManualReviewResolutionRepository;
import tech.kayys.numou.pos.adapter.security.QuarkusCheckoutManualReviewAuthorizationAdapter;
import tech.kayys.numou.pos.application.CheckoutManualReviewResolutionService;

import java.time.Clock;

/** Wires the manual-review use case to the authenticated host and PostgreSQL adapters. */
@ApplicationScoped
public class CheckoutManualReviewResolutionProducer {
    @Inject QuarkusCheckoutManualReviewAuthorizationAdapter authorization;
    @Inject PostgresCheckoutManualReviewResolutionRepository resolutions;

    @Produces
    @ApplicationScoped
    CheckoutManualReviewResolutionService checkoutManualReviewResolutionService() {
        return new CheckoutManualReviewResolutionService(authorization, resolutions, Clock.systemUTC());
    }
}
