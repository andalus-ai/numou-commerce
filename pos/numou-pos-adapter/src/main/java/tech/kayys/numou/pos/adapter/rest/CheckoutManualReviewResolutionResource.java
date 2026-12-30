package tech.kayys.numou.pos.adapter.rest;

import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import tech.kayys.numou.pos.adapter.persistence.PostgresCheckoutManualReviewResolutionRepository.IdempotencyConflictException;
import tech.kayys.numou.pos.adapter.persistence.PostgresCheckoutManualReviewResolutionRepository.StaleManualReviewResolutionException;
import tech.kayys.numou.pos.application.CheckoutManualReviewResolutionService;
import tech.kayys.numou.pos.application.CheckoutManualReviewResolutionService.Decision;
import tech.kayys.numou.pos.application.CheckoutManualReviewResolutionService.ResolveCommand;
import tech.kayys.numou.pos.application.CheckoutManualReviewResolutionService.ResolutionReceipt;

import java.util.UUID;

/**
 * Operator command endpoint. Tenant and actor are checked against the validated
 * SecurityIdentity by the authorization adapter; neither is accepted in the body.
 */
@Path("/api/v1/pos/checkouts")
@Authenticated
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
public class CheckoutManualReviewResolutionResource {
    private final CheckoutManualReviewResolutionService resolutions;

    @Inject
    public CheckoutManualReviewResolutionResource(CheckoutManualReviewResolutionService resolutions) {
        this.resolutions = resolutions;
    }

    @POST
    @Path("/{checkoutId}/manual-review/resolutions")
    public Response resolve(
            @PathParam("checkoutId") UUID checkoutId,
            @HeaderParam("X-Tenant-ID") String tenantId,
            @HeaderParam("Idempotency-Key") String idempotencyKey,
            @Valid ResolveRequest request) {
        if (tenantId == null || tenantId.isBlank()) {
            return error(Response.Status.BAD_REQUEST, "X-Tenant-ID header is required");
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return error(Response.Status.BAD_REQUEST, "Idempotency-Key header is required");
        }

        try {
            ResolutionReceipt receipt = resolutions.resolve(new ResolveCommand(
                    tenantId.trim(), checkoutId, request.expectedCheckoutVersion(),
                    idempotencyKey.trim(), request.reason(), request.decision()));
            return Response.ok(receipt).build();
        } catch (SecurityException denied) {
            return error(Response.Status.FORBIDDEN, "Not authorized to resolve manual-review checkouts");
        } catch (IdempotencyConflictException | StaleManualReviewResolutionException conflict) {
            return error(Response.Status.CONFLICT, conflict.getMessage());
        } catch (IllegalStateException conflict) {
            return error(Response.Status.CONFLICT, conflict.getMessage());
        } catch (IllegalArgumentException invalid) {
            return error(Response.Status.BAD_REQUEST, invalid.getMessage());
        }
    }

    private static Response error(Response.Status status, String message) {
        return Response.status(status).entity(new ErrorResponse(status.getStatusCode(), message)).build();
    }

    public record ResolveRequest(
            @PositiveOrZero long expectedCheckoutVersion,
            @NotBlank String reason,
            @NotNull Decision decision) { }

    public record ErrorResponse(int status, String message) { }
}
