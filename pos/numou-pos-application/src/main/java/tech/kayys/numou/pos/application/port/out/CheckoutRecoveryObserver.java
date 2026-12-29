package tech.kayys.numou.pos.application.port.out;

import tech.kayys.numou.pos.application.CheckoutRecoveryService;

import java.time.Duration;

/** Optional telemetry boundary; implementations must not participate in business decisions. */
@FunctionalInterface
public interface CheckoutRecoveryObserver {
    CheckoutRecoveryObserver NOOP = (report, duration) -> { };

    void recoveryCompleted(CheckoutRecoveryService.RecoveryReport report, Duration duration);
}
