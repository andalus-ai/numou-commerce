package tech.kayys.numou.commerce.pricing.application;

import tech.kayys.numou.commerce.pricing.application.command.ResolveCheckoutPriceQuoteCommand;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Canonical fingerprint of all commercial identities and normalized pricing inputs. */
final class CheckoutPriceQuoteRequestFingerprint {
    private CheckoutPriceQuoteRequestFingerprint() { }

    static String calculate(ResolveCheckoutPriceQuoteCommand command) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            field(digest, command.tenantId());
            field(digest, command.buyerPartyId());
            field(digest, command.cartId().toString());
            digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(command.lines().size()).array());
            for (var line : command.lines()) {
                field(digest, line.listingId().toString());
                field(digest, line.offeringId().value().toString());
                field(digest, line.sellerPartyId());
                field(digest, line.sourcePriceQuoteId());
                field(digest, line.productId());
                field(digest, line.description());
                field(digest, line.quantity().stripTrailingZeros().toPlainString());
                field(digest, line.unit());
                var context = line.pricingContext();
                field(digest, context.quantity().toString());
                field(digest, context.customerRef() == null ? "" : context.customerRef());
                field(digest, context.channel().toString());
                field(digest, context.at().toString());
                field(digest, context.configuration().productId().toString());
                field(digest, context.configuration().specificationId() == null
                        ? "" : context.configuration().specificationId().toString());
                var selections = context.configuration().selections().stream()
                        .sorted(java.util.Comparator.comparing(s -> s.groupCode() + ":" + s.optionCode()))
                        .toList();
                digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(selections.size()).array());
                for (var selection : selections) {
                    field(digest, selection.groupCode());
                    field(digest, selection.optionCode());
                }
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by the Java runtime", impossible);
        }
    }

    private static void field(MessageDigest digest, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update(ByteBuffer.allocate(Integer.BYTES).putInt(bytes.length).array());
        digest.update(bytes);
    }
}
