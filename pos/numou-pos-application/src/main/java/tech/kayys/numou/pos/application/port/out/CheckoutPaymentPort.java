package tech.kayys.numou.pos.application.port.out;

import java.math.BigDecimal;
import java.util.Objects;
import java.util.Optional;

/** Outbound boundary to the Finance Payment capability. */
public interface CheckoutPaymentPort {
    PaymentSnapshot createOrGet(PaymentRequest request);

    Optional<PaymentSnapshot> find(String tenantId, String paymentId);

    record PaymentRequest(String tenantId, String idempotencyKey, String checkoutReference,
                          BigDecimal amount, String currency, String description) {
        public PaymentRequest {
            tenantId = required(tenantId, "tenantId");
            idempotencyKey = required(idempotencyKey, "idempotencyKey");
            checkoutReference = required(checkoutReference, "checkoutReference");
            Objects.requireNonNull(amount, "amount");
            if (amount.signum() <= 0) throw new IllegalArgumentException("amount must be positive");
            currency = required(currency, "currency");
            description = description == null ? "" : description;
        }
    }

    record PaymentSnapshot(String tenantId, String paymentId, BigDecimal amount,
                           String currency, Status status) {
        public PaymentSnapshot {
            tenantId = required(tenantId, "tenantId");
            paymentId = required(paymentId, "paymentId");
            Objects.requireNonNull(amount, "amount");
            currency = required(currency, "currency");
            Objects.requireNonNull(status, "status");
        }
    }

    enum Status {
        CREATED, REQUIRES_CUSTOMER_ACTION, PENDING, SUCCEEDED,
        FAILED, CANCELLED, EXPIRED, UNKNOWN
    }

    final class PaymentOperationRejectedException extends RuntimeException {
        public PaymentOperationRejectedException(String message) { super(message); }
        public PaymentOperationRejectedException(String message, Throwable cause) { super(message, cause); }
    }

    private static String required(String value, String name) {
        Objects.requireNonNull(value, name + " is required");
        String normalized = value.trim();
        if (normalized.isEmpty()) throw new IllegalArgumentException(name + " cannot be blank");
        return normalized;
    }
}
