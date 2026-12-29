package tech.kayys.numou.pos.adapter.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import tech.kayys.numou.pos.application.CheckoutManualReviewResolutionService.ResolutionReceipt;
import tech.kayys.numou.pos.application.CheckoutManualReviewResolutionService.ResolutionRepository;
import tech.kayys.numou.pos.application.CheckoutManualReviewResolutionService.ResolutionRequest;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Persists the operator decision and its integration event in one PostgreSQL
 * transaction. The checkout row is only locked/read; its state is never changed.
 */
@ApplicationScoped
public class PostgresCheckoutManualReviewResolutionRepository implements ResolutionRepository {
    private final DataSource dataSource;
    private final ObjectMapper mapper;

    @Inject
    public PostgresCheckoutManualReviewResolutionRepository(DataSource dataSource, ObjectMapper mapper) {
        this.dataSource = Objects.requireNonNull(dataSource);
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public ResolutionReceipt record(ResolutionRequest request) {
        Objects.requireNonNull(request, "request");
        final UUID tenantUuid;
        try {
            tenantUuid = UUID.fromString(request.tenantId());
        } catch (IllegalArgumentException invalidTenant) {
            throw new IllegalArgumentException("POS manual-review tenantId must be a UUID", invalidTenant);
        }
        final String tenant = request.tenantId();

        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try {
                // Serialize retries for one tenant-scoped idempotency key before checking
                // for an existing receipt. Hash collisions only serialize unrelated keys.
                try (PreparedStatement lock = c.prepareStatement(
                        "SELECT pg_advisory_xact_lock(hashtextextended(?, 0))")) {
                    lock.setString(1, tenant + ":" + request.idempotencyKey());
                    lock.execute();
                }

                ResolutionReceipt replay = findReplay(c, tenant, request);
                if (replay != null) {
                    c.commit();
                    return replay;
                }

                String checkoutSql = "SELECT status, version FROM pos_checkout_session "
                        + "WHERE tenant_id = ? AND checkout_id = ? FOR UPDATE";
                try (PreparedStatement ps = c.prepareStatement(checkoutSql)) {
                    ps.setString(1, tenant);
                    ps.setObject(2, request.checkoutId());
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("checkout not found in tenant");
                        if (!"MANUAL_REVIEW_REQUIRED".equals(rs.getString("status")))
                            throw new IllegalStateException("checkout is no longer in MANUAL_REVIEW_REQUIRED");
                        long actualVersion = rs.getLong("version");
                        if (actualVersion != request.expectedCheckoutVersion())
                            throw new StaleManualReviewResolutionException(request.checkoutId(),
                                    request.expectedCheckoutVersion(), actualVersion);
                    }
                }

                UUID resolutionId = UUID.randomUUID();
                String insert = """
                        INSERT INTO pos_checkout_manual_review_resolution
                            (resolution_id, tenant_id, checkout_id, checkout_version, idempotency_key,
                             actor_id, reason, decision, requested_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                        """;
                try (PreparedStatement ps = c.prepareStatement(insert)) {
                    ps.setObject(1, resolutionId);
                    ps.setString(2, tenant);
                    ps.setObject(3, request.checkoutId());
                    ps.setLong(4, request.expectedCheckoutVersion());
                    ps.setString(5, request.idempotencyKey());
                    ps.setString(6, request.actorId());
                    ps.setString(7, request.reason());
                    ps.setString(8, request.decision().name());
                    ps.setTimestamp(9, Timestamp.from(request.requestedAt()));
                    ps.executeUpdate();
                }

                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("resolutionId", resolutionId);
                payload.put("tenantId", tenantUuid);
                payload.put("checkoutId", request.checkoutId());
                payload.put("checkoutVersion", request.expectedCheckoutVersion());
                payload.put("idempotencyKey", request.idempotencyKey());
                payload.put("actorId", request.actorId());
                payload.put("reason", request.reason());
                payload.put("decision", request.decision().name());
                payload.put("requestedAt", request.requestedAt().toString());
                String eventSql = """
                        INSERT INTO pos_outbox_event
                            (event_id, tenant_id, aggregate_type, aggregate_id, event_type,
                             schema_version, occurred_at, payload)
                        VALUES (?, ?, 'POS_CHECKOUT', ?, 'PosCheckoutManualReviewResolutionRequested',
                                1, ?, ?::jsonb)
                        """;
                try (PreparedStatement ps = c.prepareStatement(eventSql)) {
                    ps.setObject(1, resolutionId);
                    ps.setObject(2, tenantUuid);
                    ps.setString(3, request.checkoutId().toString());
                    ps.setTimestamp(4, Timestamp.from(request.requestedAt()));
                    ps.setString(5, mapper.writeValueAsString(payload));
                    ps.executeUpdate();
                } catch (JsonProcessingException serializationFailure) {
                    throw new IllegalStateException("Unable to serialize manual-review resolution event",
                            serializationFailure);
                }

                c.commit();
                return new ResolutionReceipt(resolutionId, request.checkoutId(), request.tenantId(),
                        request.expectedCheckoutVersion(), request.idempotencyKey(), request.decision(),
                        request.requestedAt(), false);
            } catch (RuntimeException | SQLException failure) {
                try { c.rollback(); } catch (SQLException rollbackFailure) { failure.addSuppressed(rollbackFailure); }
                throw failure;
            }
        } catch (SQLException failure) {
            throw new IllegalStateException("Unable to persist POS manual-review resolution", failure);
        }
    }

    private ResolutionReceipt findReplay(Connection c, String tenant, ResolutionRequest request) throws SQLException {
        String sql = "SELECT resolution_id, checkout_id, checkout_version, idempotency_key, actor_id, "
                + "reason, decision, requested_at FROM pos_checkout_manual_review_resolution "
                + "WHERE tenant_id = ? AND idempotency_key = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, tenant);
            ps.setString(2, request.idempotencyKey());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                boolean same = request.checkoutId().equals(rs.getObject("checkout_id", UUID.class))
                        && request.expectedCheckoutVersion() == rs.getLong("checkout_version")
                        && request.actorId().equals(rs.getString("actor_id"))
                        && request.reason().equals(rs.getString("reason"))
                        && request.decision().name().equals(rs.getString("decision"));
                if (!same) throw new IdempotencyConflictException(request.idempotencyKey());
                return new ResolutionReceipt(rs.getObject("resolution_id", UUID.class),
                        rs.getObject("checkout_id", UUID.class), request.tenantId(),
                        rs.getLong("checkout_version"), rs.getString("idempotency_key"),
                        request.decision(), rs.getTimestamp("requested_at").toInstant(), true);
            }
        }
    }

    public static final class IdempotencyConflictException extends RuntimeException {
        public IdempotencyConflictException(String key) {
            super("Manual-review resolution idempotency key was reused with different semantics: " + key);
        }
    }

    public static final class StaleManualReviewResolutionException extends RuntimeException {
        public StaleManualReviewResolutionException(UUID checkoutId, long expected, long actual) {
            super("Checkout " + checkoutId + " version changed; expected " + expected + " but was " + actual);
        }
    }
}
