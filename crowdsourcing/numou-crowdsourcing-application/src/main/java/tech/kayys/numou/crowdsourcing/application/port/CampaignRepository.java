package tech.kayys.numou.crowdsourcing.application.port;

import tech.kayys.numou.crowdsourcing.domain.CrowdCampaign;
import java.util.Optional;
import java.util.UUID;

/** Tenant-scoped persistence port. Implementations must enforce tenant predicates in SQL. */
public interface CampaignRepository {
    Optional<CrowdCampaign> findByTenantAndId(String tenantId, UUID campaignId);
    CrowdCampaign save(CrowdCampaign campaign);
}
