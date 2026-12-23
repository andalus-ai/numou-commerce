package tech.kayys.numou.crowdsourcing.application.port;

import tech.kayys.numou.crowdsourcing.domain.CrowdTask;
import java.util.Optional;
import java.util.UUID;

public interface TaskRepository {
    Optional<CrowdTask> findByTenantAndId(String tenantId, UUID taskId);
    CrowdTask save(CrowdTask task);
    long countActiveAssignments(String tenantId, UUID taskId);
}
