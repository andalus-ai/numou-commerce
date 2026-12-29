package tech.kayys.numou.commerce.pricing.adapter.postgres;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import tech.kayys.numou.commerce.offering.domain.ProductOfferingId;
import tech.kayys.numou.commerce.pricing.application.CheckoutPriceQuoteIdempotencyConflictException;
import tech.kayys.numou.commerce.pricing.domain.checkout.CheckoutPriceQuote;
import tech.kayys.numou.commerce.pricing.domain.checkout.CheckoutPriceQuoteLine;
import tech.kayys.numou.commerce.pricing.spi.port.CheckoutPriceQuoteRepository;
import tech.kayys.numou.foundation.domain.valueobject.Money;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * Atomic PostgreSQL persistence for tenant-scoped checkout quote snapshots.
 * The unique tenant/idempotency key and all quote lines commit in one transaction.
 */
@ApplicationScoped
public class PostgresCheckoutPriceQuoteRepository implements CheckoutPriceQuoteRepository {
    private final DataSource dataSource;

    @Inject
    public PostgresCheckoutPriceQuoteRepository(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public CompletionStage<CheckoutPriceQuote> createOrGet(String tenantId, String idempotencyKey,
            String requestFingerprint, CheckoutPriceQuote proposedQuote) {
        if (tenantId == null || tenantId.isBlank() || idempotencyKey == null || idempotencyKey.isBlank()
                || requestFingerprint == null || !requestFingerprint.matches("[0-9a-f]{64}")
                || proposedQuote == null || !tenantId.equals(proposedQuote.tenantId())) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("invalid checkout quote persistence request"));
        }
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try {
                int inserted;
                try (PreparedStatement statement = connection.prepareStatement("""
                        INSERT INTO pricing_checkout_quote
                            (quote_id, tenant_id, buyer_party_id, cart_id, idempotency_key,
                             request_fingerprint, currency, issued_at, valid_until)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT (tenant_id, idempotency_key) DO NOTHING
                        """)) {
                    statement.setObject(1, proposedQuote.id());
                    statement.setString(2, tenantId);
                    statement.setString(3, proposedQuote.buyerPartyId());
                    statement.setObject(4, proposedQuote.cartId());
                    statement.setString(5, idempotencyKey);
                    statement.setString(6, requestFingerprint);
                    statement.setString(7, proposedQuote.currency());
                    statement.setTimestamp(8, Timestamp.from(proposedQuote.issuedAt()));
                    statement.setTimestamp(9, Timestamp.from(proposedQuote.validUntil()));
                    inserted = statement.executeUpdate();
                }

                Header header = findHeader(connection, tenantId, idempotencyKey)
                        .orElseThrow(() -> new IllegalStateException(
                                "quote insert was not visible after idempotency claim"));
                if (!header.requestFingerprint().equals(requestFingerprint)) {
                    throw new CheckoutPriceQuoteIdempotencyConflictException(
                            "checkout quote idempotency key was reused for a different request");
                }
                if (inserted == 1) {
                    insertLines(connection, tenantId, proposedQuote);
                    connection.commit();
                    return CompletableFuture.completedFuture(proposedQuote);
                }

                CheckoutPriceQuote stored = loadQuote(connection, header);
                connection.commit();
                return CompletableFuture.completedFuture(stored);
            } catch (RuntimeException | SQLException failure) {
                rollback(connection, failure);
                if (failure instanceof SQLException sql) {
                    throw storageFailure("create or retrieve checkout quote", sql);
                }
                throw failure;
            } finally {
                connection.setAutoCommit(true);
            }
        } catch (SQLException failure) {
            return CompletableFuture.failedFuture(storageFailure("create or retrieve checkout quote", failure));
        } catch (RuntimeException failure) {
            return CompletableFuture.failedFuture(failure);
        }
    }

    private static Optional<Header> findHeader(Connection connection, String tenantId, String key)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT quote_id, tenant_id, buyer_party_id, cart_id, request_fingerprint,
                       currency, issued_at, valid_until
                  FROM pricing_checkout_quote
                 WHERE tenant_id = ? AND idempotency_key = ?
                 FOR UPDATE
                """)) {
            statement.setString(1, tenantId);
            statement.setString(2, key);
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                return Optional.of(new Header(
                        rs.getObject("quote_id", UUID.class),
                        rs.getString("tenant_id"),
                        rs.getString("buyer_party_id"),
                        rs.getObject("cart_id", UUID.class),
                        rs.getString("request_fingerprint").trim(),
                        rs.getString("currency").trim(),
                        rs.getTimestamp("issued_at").toInstant(),
                        rs.getTimestamp("valid_until").toInstant()));
            }
        }
    }

    private static void insertLines(Connection connection, String tenantId, CheckoutPriceQuote quote)
            throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO pricing_checkout_quote_line
                    (tenant_id, quote_id, line_number, listing_id, offering_id, seller_party_id,
                     source_price_quote_id, product_id, description, quantity, unit, unit_price, currency)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """)) {
            for (int index = 0; index < quote.lines().size(); index++) {
                CheckoutPriceQuoteLine line = quote.lines().get(index);
                statement.setString(1, tenantId);
                statement.setObject(2, quote.id());
                statement.setInt(3, index);
                statement.setObject(4, line.listingId());
                statement.setObject(5, line.offeringId().value());
                statement.setString(6, line.sellerPartyId());
                statement.setString(7, line.sourcePriceQuoteId());
                statement.setString(8, line.productId());
                statement.setString(9, line.description());
                statement.setBigDecimal(10, line.quantity());
                statement.setString(11, line.unit());
                statement.setBigDecimal(12, line.unitPrice().amount());
                statement.setString(13, line.unitPrice().currency());
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private static CheckoutPriceQuote loadQuote(Connection connection, Header header) throws SQLException {
        List<CheckoutPriceQuoteLine> lines = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement("""
                SELECT listing_id, offering_id, seller_party_id, source_price_quote_id,
                       product_id, description, quantity, unit, unit_price, currency
                  FROM pricing_checkout_quote_line
                 WHERE tenant_id = ? AND quote_id = ?
                 ORDER BY line_number
                """)) {
            statement.setString(1, header.tenantId());
            statement.setObject(2, header.quoteId());
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    lines.add(new CheckoutPriceQuoteLine(
                            rs.getObject("listing_id", UUID.class),
                            ProductOfferingId.of(rs.getObject("offering_id", UUID.class)),
                            rs.getString("seller_party_id"),
                            rs.getString("source_price_quote_id"),
                            rs.getString("product_id"),
                            rs.getString("description"),
                            rs.getBigDecimal("quantity"),
                            rs.getString("unit"),
                            Money.of(rs.getBigDecimal("unit_price"), rs.getString("currency").trim())));
                }
            }
        }
        if (lines.isEmpty()) throw new IllegalStateException("persisted checkout quote has no line snapshot");
        return new CheckoutPriceQuote(header.quoteId(), header.tenantId(), header.buyerPartyId(),
                header.cartId(), header.currency(), header.issuedAt(), header.validUntil(), lines);
    }

    private static void rollback(Connection connection, Throwable failure) {
        try {
            connection.rollback();
        } catch (SQLException rollbackFailure) {
            failure.addSuppressed(rollbackFailure);
        }
    }

    private static IllegalStateException storageFailure(String operation, SQLException cause) {
        return new IllegalStateException("Unable to " + operation, cause);
    }

    private record Header(UUID quoteId, String tenantId, String buyerPartyId, UUID cartId,
                          String requestFingerprint, String currency, java.time.Instant issuedAt,
                          java.time.Instant validUntil) { }
}
