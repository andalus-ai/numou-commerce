package tech.kayys.numou.commerce.pricing.adapter.postgres;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import tech.kayys.numou.commerce.offering.domain.ProductOfferingId;
import tech.kayys.numou.commerce.pricing.application.CheckoutPriceQuoteIdempotencyConflictException;
import tech.kayys.numou.commerce.pricing.domain.checkout.CheckoutPriceQuote;
import tech.kayys.numou.commerce.pricing.domain.checkout.CheckoutPriceQuoteLine;
import tech.kayys.numou.foundation.domain.valueobject.Money;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
class PostgresCheckoutPriceQuoteRepositoryTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    private PostgresCheckoutPriceQuoteRepository repository;

    @BeforeEach
    void setUp() {
        PGSimpleDataSource dataSource = new PGSimpleDataSource();
        dataSource.setURL(POSTGRES.getJdbcUrl());
        dataSource.setUser(POSTGRES.getUsername());
        dataSource.setPassword(POSTGRES.getPassword());
        Flyway.configure().dataSource(dataSource).cleanDisabled(false).load().clean();
        Flyway.configure().dataSource(dataSource).load().migrate();
        repository = new PostgresCheckoutPriceQuoteRepository(dataSource);
    }

    @Test
    void persistsAndReplaysTheOriginalImmutableQuoteSnapshot() {
        CheckoutPriceQuote proposed = quote("tenant-a");
        CheckoutPriceQuote created = repository.createOrGet("tenant-a", "checkout-quote-1",
                "a".repeat(64), proposed).toCompletableFuture().join();
        CheckoutPriceQuote replay = repository.createOrGet("tenant-a", "checkout-quote-1",
                "a".repeat(64), quote("tenant-a")).toCompletableFuture().join();

        assertEquals(proposed.id(), created.id());
        assertEquals(created.id(), replay.id());
        assertEquals(created.issuedAt(), replay.issuedAt());
        assertEquals(created.validUntil(), replay.validUntil());
        assertEquals(created.lines(), replay.lines());
        assertEquals(new BigDecimal("12500.00"), replay.lines().get(0).unitPrice().amount());
        assertEquals("IDR", replay.currency());
    }

    @Test
    void changedRequestFingerprintConflictsWithoutReplacingOriginalQuote() {
        CheckoutPriceQuote proposed = quote("tenant-a");
        repository.createOrGet("tenant-a", "checkout-quote-2", "b".repeat(64), proposed)
                .toCompletableFuture().join();

        var failure = assertThrows(java.util.concurrent.CompletionException.class,
                () -> repository.createOrGet("tenant-a", "checkout-quote-2", "c".repeat(64), quote("tenant-a"))
                        .toCompletableFuture().join());
        assertInstanceOf(CheckoutPriceQuoteIdempotencyConflictException.class, failure.getCause());

        CheckoutPriceQuote replay = repository.createOrGet("tenant-a", "checkout-quote-2",
                "b".repeat(64), quote("tenant-a")).toCompletableFuture().join();
        assertEquals(proposed.id(), replay.id());
    }

    @Test
    void idempotencyKeysAreIsolatedByTenant() {
        CheckoutPriceQuote tenantA = repository.createOrGet("tenant-a", "shared-key",
                "d".repeat(64), quote("tenant-a")).toCompletableFuture().join();
        CheckoutPriceQuote tenantB = repository.createOrGet("tenant-b", "shared-key",
                "d".repeat(64), quote("tenant-b")).toCompletableFuture().join();

        assertNotEquals(tenantA.id(), tenantB.id());
        assertEquals("tenant-a", tenantA.tenantId());
        assertEquals("tenant-b", tenantB.tenantId());
    }

    @Test
    void concurrentSameKeyClaimsReturnOneQuoteIdentity() {
        CheckoutPriceQuote proposed = quote("tenant-a");
        var first = CompletableFuture.supplyAsync(() -> repository.createOrGet(
                "tenant-a", "concurrent-key", "e".repeat(64), proposed).toCompletableFuture().join());
        var second = CompletableFuture.supplyAsync(() -> repository.createOrGet(
                "tenant-a", "concurrent-key", "e".repeat(64), quote("tenant-a")).toCompletableFuture().join());

        CheckoutPriceQuote left = first.join();
        CheckoutPriceQuote right = second.join();
        assertEquals(left.id(), right.id());
    }

    private static CheckoutPriceQuote quote(String tenantId) {
        Instant issued = Instant.parse("2026-12-29T10:00:00Z");
        var line = new CheckoutPriceQuoteLine(UUID.fromString("00000000-0000-0000-0000-000000000011"),
                ProductOfferingId.generate(), "seller-a", "source-price-v1", "product-a",
                "Sample product", new BigDecimal("2.00"), "EA",
                Money.of(new BigDecimal("12500.00"), "IDR"));
        return new CheckoutPriceQuote(UUID.randomUUID(), tenantId, "buyer-a",
                UUID.fromString("00000000-0000-0000-0000-000000000001"), "IDR",
                issued, issued.plusSeconds(300), List.of(line));
    }
}
