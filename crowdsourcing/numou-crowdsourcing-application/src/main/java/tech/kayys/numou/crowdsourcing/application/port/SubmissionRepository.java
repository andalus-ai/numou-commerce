package tech.kayys.numou.crowdsourcing.application.port;

import tech.kayys.numou.crowdsourcing.domain.CrowdSubmission;
import java.util.Optional;
import java.util.UUID;

public interface SubmissionRepository {
    Optional<CrowdSubmission> findByTenantAndId(String tenantId, UUID submissionId);
    CrowdSubmission save(CrowdSubmission submission);
}
