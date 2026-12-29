package tech.kayys.numou.commerce.pricing.application;

import tech.kayys.numou.commerce.pricing.application.command.ResolveCheckoutPriceQuoteCommand;
import tech.kayys.numou.commerce.pricing.domain.PriceResult;
import tech.kayys.numou.commerce.pricing.domain.checkout.CheckoutPriceQuote;
import tech.kayys.numou.commerce.pricing.domain.checkout.CheckoutPriceQuoteLine;
import tech.kayys.numou.commerce.pricing.spi.port.CheckoutPriceQuoteRepository;
import tech.kayys.numou.commerce.pricing.spi.port.CheckoutPriceResolutionPort;
import tech.kayys.numou.commerce.pricing.spi.port.PricingCheckoutAuthorizationPort;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * Produces an immutable, tenant-scoped multi-line quote and stores it behind the
 * durable idempotency repository before returning it to checkout.
 */
public final class CheckoutPriceQuoteApplicationService {
    private final PricingCheckoutAuthorizationPort authorization;
    private final CheckoutPriceResolutionPort resolution;
    private final CheckoutPriceQuoteRepository quotes;
    private final Clock clock;
    private final Duration validity;

    public CheckoutPriceQuoteApplicationService(PricingCheckoutAuthorizationPort authorization,
            CheckoutPriceResolutionPort resolution, CheckoutPriceQuoteRepository quotes,
            Clock clock, Duration validity) {
        this.authorization = Objects.requireNonNull(authorization);
        this.resolution = Objects.requireNonNull(resolution);
        this.quotes = Objects.requireNonNull(quotes);
        this.clock = Objects.requireNonNull(clock);
        this.validity = Objects.requireNonNull(validity);
        if (validity.isZero() || validity.isNegative())
            throw new IllegalArgumentException("quote validity must be positive");
    }

    public CompletionStage<CheckoutPriceQuote> resolve(ResolveCheckoutPriceQuoteCommand command) {
        Objects.requireNonNull(command, "command is required");
        List<tech.kayys.numou.commerce.offering.domain.ProductOfferingId> offeringIds =
                command.lines().stream().map(ResolveCheckoutPriceQuoteCommand.Line::offeringId).distinct().toList();
        return authorization.authorize(command.tenantId(), command.buyerPartyId(), command.cartId(), offeringIds)
                .thenCompose(ignored -> resolveLines(command, 0, new ArrayList<>()))
                .thenCompose(lines -> persist(command, lines));
    }

    private CompletionStage<List<CheckoutPriceQuoteLine>> resolveLines(
            ResolveCheckoutPriceQuoteCommand command, int index, List<CheckoutPriceQuoteLine> resolved) {
        if (index >= command.lines().size()) return CompletableFuture.completedFuture(List.copyOf(resolved));
        var request = command.lines().get(index);
        return resolution.resolve(command.tenantId(), request.pricingContext())
                .thenCompose(result -> {
                    CheckoutPriceQuoteLine line = toQuoteLine(request, result);
                    resolved.add(line);
                    return resolveLines(command, index + 1, resolved);
                });
    }

    private CompletionStage<CheckoutPriceQuote> persist(
            ResolveCheckoutPriceQuoteCommand command, List<CheckoutPriceQuoteLine> lines) {
        String currency = lines.get(0).unitPrice().currency();
        for (CheckoutPriceQuoteLine line : lines) {
            if (!currency.equals(line.unitPrice().currency()))
                return CompletableFuture.failedFuture(
                        new IllegalArgumentException("all checkout quote lines must use one currency"));
        }
        var issuedAt = clock.instant();
        var proposed = new CheckoutPriceQuote(UUID.randomUUID(), command.tenantId(),
                command.buyerPartyId(), command.cartId(), currency, issuedAt,
                issuedAt.plus(validity), lines);
        return quotes.createOrGet(command.tenantId(), command.idempotencyKey(),
                CheckoutPriceQuoteRequestFingerprint.calculate(command), proposed)
                .thenApply(stored -> {
                    if (stored == null
                            || !command.tenantId().equals(stored.tenantId())
                            || !command.buyerPartyId().equals(stored.buyerPartyId())
                            || !command.cartId().equals(stored.cartId()))
                        throw new IllegalStateException("quote repository returned a snapshot outside the requested scope");
                    return stored;
                });
    }

    private static CheckoutPriceQuoteLine toQuoteLine(
            ResolveCheckoutPriceQuoteCommand.Line request, PriceResult result) {
        Objects.requireNonNull(result, "Pricing resolution returned no result");
        return new CheckoutPriceQuoteLine(request.listingId(), request.offeringId(),
                request.sellerPartyId(), request.sourcePriceQuoteId(), request.productId(),
                request.description(), request.quantity(), request.unit(), result.finalPrice());
    }
}
