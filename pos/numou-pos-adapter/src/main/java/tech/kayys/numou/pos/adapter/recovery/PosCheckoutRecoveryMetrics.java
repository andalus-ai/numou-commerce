package tech.kayys.numou.pos.adapter.recovery;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import tech.kayys.numou.pos.application.CheckoutRecoveryService;
import tech.kayys.numou.pos.application.port.out.CheckoutRecoveryObserver;

import java.time.Duration;
import java.util.Objects;

/**
 * Low-cardinality Micrometer instrumentation for checkout recovery.
 * Tenant and checkout identifiers are deliberately excluded from metric tags.
 */
@ApplicationScoped
public class PosCheckoutRecoveryMetrics implements CheckoutRecoveryObserver {
    private final Counter successfulPasses;
    private final Counter passesWithErrors;
    private final Counter attempted;
    private final Counter completed;
    private final Counter cancelled;
    private final Counter pending;
    private final Counter manualReviewRequired;
    private final Counter errors;
    private final Timer duration;

    @Inject
    public PosCheckoutRecoveryMetrics(MeterRegistry registry) {
        Objects.requireNonNull(registry, "registry");
        successfulPasses = Counter.builder("numou.pos.checkout.recovery.passes")
                .tag("outcome", "success").register(registry);
        passesWithErrors = Counter.builder("numou.pos.checkout.recovery.passes")
                .tag("outcome", "with_errors").register(registry);
        attempted = checkoutCounter(registry, "attempted");
        completed = checkoutCounter(registry, "completed");
        cancelled = checkoutCounter(registry, "cancelled");
        pending = checkoutCounter(registry, "pending");
        manualReviewRequired = checkoutCounter(registry, "manual_review_required");
        errors = checkoutCounter(registry, "error");
        duration = Timer.builder("numou.pos.checkout.recovery.duration").register(registry);
    }

    @Override
    public void recoveryCompleted(CheckoutRecoveryService.RecoveryReport report, Duration elapsed) {
        Objects.requireNonNull(report, "report");
        Objects.requireNonNull(elapsed, "elapsed");
        if (elapsed.isNegative()) throw new IllegalArgumentException("elapsed must not be negative");

        if (report.errors() == 0) successfulPasses.increment();
        else passesWithErrors.increment();
        attempted.increment(report.attempted());
        completed.increment(report.completed());
        cancelled.increment(report.cancelled());
        pending.increment(report.pending());
        manualReviewRequired.increment(report.manualReviewRequired());
        errors.increment(report.errors());
        duration.record(elapsed);
    }

    private static Counter checkoutCounter(MeterRegistry registry, String outcome) {
        return Counter.builder("numou.pos.checkout.recovery.checkouts")
                .tag("outcome", outcome).register(registry);
    }
}
