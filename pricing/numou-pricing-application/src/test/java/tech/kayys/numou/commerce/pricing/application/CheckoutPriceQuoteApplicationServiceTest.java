package tech.kayys.numou.commerce.pricing.application;

import org.junit.jupiter.api.Test;
import tech.kayys.numou.commerce.configuration.domain.ProductConfiguration;
import tech.kayys.numou.commerce.offering.domain.ChannelId;
import tech.kayys.numou.commerce.offering.domain.ProductOfferingId;
import tech.kayys.numou.commerce.pricing.application.command.ResolveCheckoutPriceQuoteCommand;
import tech.kayys.numou.commerce.pricing.domain.PriceResult;
import tech.kayys.numou.commerce.pricing.domain.PricingContext;
import tech.kayys.numou.commerce.pricing.domain.checkout.CheckoutPriceQuote;
import tech.kayys.numou.commerce.pricing.spi.port.CheckoutPriceQuoteRepository;
import tech.kayys.numou.commerce.pricing.spi.port.CheckoutPriceResolutionPort;
import tech.kayys.numou.commerce.pricing.spi.port.PricingCheckoutAuthorizationPort;
import tech.kayys.numou.foundation.domain.valueobject.Money;
import tech.kayys.numou.foundation.domain.valueobject.Quantity;
import tech.kayys.numou.foundation.domain.valueobject.Unit;
import tech.kayys.numou.product.domain.product.ProductId;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class CheckoutPriceQuoteApplicationServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-29T10:00:00Z");

    @Test
    void resolvesAndPersistsTenantScopedMultiLineQuote() {
        var repository = new InMemoryQuoteRepository();
        var authorized = new AtomicInteger();
        PricingCheckoutAuthorizationPort authorization = (tenant, buyer, cart, offerings) -> {
            assertEquals("tenant-a", tenant);
            assertEquals("buyer-a", buyer);
            assertEquals(2, offerings.size());
            authorized.incrementAndGet();
            return CompletableFuture.completedFuture(null);
        };
        CheckoutPriceResolutionPort resolver = (tenant, context) -> {
            assertEquals("tenant-a", tenant);
            return CompletableFuture.completedFuture(PriceResult.flat(
                    Money.of(new BigDecimal("12500"), "IDR")));
        };
        var service = service(authorization, resolver, repository);
        var command = command("quote-key-1", List.of(line(), lineWithDifferentListing()));

        CheckoutPriceQuote quote = service.resolve(command).toCompletableFuture().join();

        assertEquals("tenant-a", quote.tenantId());
        assertEquals("buyer-a", quote.buyerPartyId());
        assertEquals(command.cartId(), quote.cartId());
        assertEquals("IDR", quote.currency());
        assertEquals(2, quote.lines().size());
        assertEquals(new BigDecimal("12500"), quote.lines().get(0).unitPrice().amount());
        assertTrue(quote.validUntil().isAfter(NOW));
        assertEquals(1, authorized.get());
    }

    @Test
    void sameTenantKeyAndPayloadReturnsOriginalDurableSnapshot() {
        var repository = new InMemoryQuoteRepository();
        var service = service(allow(), pricedAt("IDR"), repository);
        var command = command("quote-key-replay", List.of(line()));

        CheckoutPriceQuote first = service.resolve(command).toCompletableFuture().join();
        CheckoutPriceQuote replay = service.resolve(command).toCompletableFuture().join();

        assertEquals(first.id(), replay.id());
        assertEquals(first.issuedAt(), replay.issuedAt());
        assertEquals(first.validUntil(), replay.validUntil());
        assertEquals(1, repository.insertCount.get());
    }

    @Test
    void sameTenantKeyWithChangedPayloadConflicts() {
        var service = service(allow(), pricedAt("IDR"), new InMemoryQuoteRepository());
        service.resolve(command("quote-key-conflict", List.of(line())))
                .toCompletableFuture().join();

        CompletionException failure = assertThrows(CompletionException.class,
                () -> service.resolve(command("quote-key-conflict", List.of(lineWithDifferentListing())))
                        .toCompletableFuture().join());
        assertInstanceOf(CheckoutPriceQuoteIdempotencyConflictException.class, failure.getCause());
    }

    @Test
    void mixedCurrenciesAreRejectedBeforeQuotePersistence() {
        var count = new AtomicInteger();
        CheckoutPriceResolutionPort resolver = (tenant, context) ->
                CompletableFuture.completedFuture(PriceResult.flat(
                        Money.of(BigDecimal.ONE, count.incrementAndGet() == 1 ? "IDR" : "USD")));
        var repository = new InMemoryQuoteRepository();
        var service = service(allow(), resolver, repository);

        CompletionException failure = assertThrows(CompletionException.class,
                () -> service.resolve(command("quote-key-currency", List.of(line(), lineWithDifferentListing())))
                        .toCompletableFuture().join());
        assertInstanceOf(IllegalArgumentException.class, failure.getCause());
        assertEquals(0, repository.insertCount.get());
    }

    private static CheckoutPriceQuoteApplicationService service(
            PricingCheckoutAuthorizationPort authorization,
            CheckoutPriceResolutionPort resolver,
            CheckoutPriceQuoteRepository repository) {
        return new CheckoutPriceQuoteApplicationService(authorization, resolver, repository,
                Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofMinutes(5));
    }

    private static PricingCheckoutAuthorizationPort allow() {
        return (tenant, buyer, cart, offerings) -> CompletableFuture.completedFuture(null);
    }

    private static CheckoutPriceResolutionPort pricedAt(String currency) {
        return (tenant, context) -> CompletableFuture.completedFuture(PriceResult.flat(
                Money.of(new BigDecimal("1000"), currency)));
    }

    private static ResolveCheckoutPriceQuoteCommand command(String key,
            List<ResolveCheckoutPriceQuoteCommand.Line> lines) {
        return new ResolveCheckoutPriceQuoteCommand("tenant-a", "buyer-a",
                UUID.fromString("00000000-0000-0000-0000-000000000001"), key, lines);
    }

    private static ResolveCheckoutPriceQuoteCommand.Line line() {
        return line(UUID.fromString("00000000-0000-0000-0000-000000000011"));
    }

    private static ResolveCheckoutPriceQuoteCommand.Line lineWithDifferentListing() {
        return line(UUID.fromString("00000000-0000-0000-0000-000000000012"));
    }

    private static ResolveCheckoutPriceQuoteCommand.Line line(UUID listingId) {
        var offeringId = ProductOfferingId.generate();
        var productId = ProductId.generate();
        var configuration = ProductConfiguration.empty(productId);
        configuration.complete();
        var context = new PricingContext(offeringId, Quantity.of(2, Unit.of("EA")),
                "buyer-a", ChannelId.of("WEB"), configuration, NOW);
        return new ResolveCheckoutPriceQuoteCommand.Line(listingId, offeringId, "seller-a",
                "price-source-v1", productId.toString(), "Sample product",
                new BigDecimal("2"), "EA", context);
    }

    private static final class InMemoryQuoteRepository implements CheckoutPriceQuoteRepository {
        private final Map<String, Stored> quotes = new HashMap<>();
        private final AtomicInteger insertCount = new AtomicInteger();

        @Override
        public synchronized CompletionStage<CheckoutPriceQuote> createOrGet(
                String tenantId, String key, String fingerprint, CheckoutPriceQuote proposed) {
            String scopedKey = tenantId + ":" + key;
            Stored existing = quotes.get(scopedKey);
            if (existing != null) {
                if (!existing.fingerprint.equals(fingerprint))
                    return CompletableFuture.failedFuture(
                            new CheckoutPriceQuoteIdempotencyConflictException("key reused for changed request"));
                return CompletableFuture.completedFuture(existing.quote);
            }
            quotes.put(scopedKey, new Stored(fingerprint, proposed));
            insertCount.incrementAndGet();
            return CompletableFuture.completedFuture(proposed);
        }
    }

    private record Stored(String fingerprint, CheckoutPriceQuote quote) { }
}
