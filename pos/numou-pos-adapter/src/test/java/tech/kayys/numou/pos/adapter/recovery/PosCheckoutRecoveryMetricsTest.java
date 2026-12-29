package tech.kayys.numou.pos.adapter.recovery;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import tech.kayys.numou.pos.application.CheckoutRecoveryService;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PosCheckoutRecoveryMetricsTest {
    @Test
    void recordsPassAndCheckoutOutcomesWithoutHighCardinalityIdentifiers() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        PosCheckoutRecoveryMetrics metrics = new PosCheckoutRecoveryMetrics(registry);
        CheckoutRecoveryService.RecoveryReport report = new CheckoutRecoveryService.RecoveryReport(
                5, 1, 1, 1, 1, 1,
                List.of(new CheckoutRecoveryService.RecoveryFailure(
                        UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"), "IllegalStateException")));

        metrics.recoveryCompleted(report, Duration.ofMillis(250));

        assertEquals(1.0, registry.get("numou.pos.checkout.recovery.passes")
                .tag("outcome", "with_errors").counter().count());
        assertEquals(5.0, registry.get("numou.pos.checkout.recovery.checkouts")
                .tag("outcome", "attempted").counter().count());
        assertEquals(1.0, registry.get("numou.pos.checkout.recovery.checkouts")
                .tag("outcome", "completed").counter().count());
        assertEquals(1.0, registry.get("numou.pos.checkout.recovery.checkouts")
                .tag("outcome", "manual_review_required").counter().count());
        assertEquals(1.0, registry.get("numou.pos.checkout.recovery.checkouts")
                .tag("outcome", "error").counter().count());
        assertEquals(0.25, registry.get("numou.pos.checkout.recovery.duration")
                .timer().totalTime(java.util.concurrent.TimeUnit.SECONDS), 0.0001);
        assertEquals(9, registry.getMeters().size());
    }

    @Test
    void recordsSuccessfulEmptyPass() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        PosCheckoutRecoveryMetrics metrics = new PosCheckoutRecoveryMetrics(registry);

        metrics.recoveryCompleted(new CheckoutRecoveryService.RecoveryReport(0, 0, 0, 0, 0),
                Duration.ZERO);

        assertEquals(1.0, registry.get("numou.pos.checkout.recovery.passes")
                .tag("outcome", "success").counter().count());
        assertEquals(0.0, registry.get("numou.pos.checkout.recovery.checkouts")
                .tag("outcome", "attempted").counter().count());
    }
}
