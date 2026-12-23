package tech.kayys.numou.crowdsourcing.application;

import tech.kayys.numou.crowdsourcing.application.port.CampaignRepository;
import tech.kayys.numou.crowdsourcing.application.port.TenantContext;
import tech.kayys.numou.crowdsourcing.domain.CrowdCampaign;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Tenant-scoped campaign use cases. Authorization policy is enforced before repository writes. */
public final class CampaignApplicationService {
    private final CampaignRepository campaigns;
    private final TenantContext tenantContext;

    public CampaignApplicationService(CampaignRepository campaigns, TenantContext tenantContext) {
        this.campaigns = Objects.requireNonNull(campaigns, "campaigns");
        this.tenantContext = Objects.requireNonNull(tenantContext, "tenantContext");
    }

    public CrowdCampaign publish(UUID campaignId, Instant now) {
        String tenantId = tenantContext.requiredTenantId();
        CrowdCampaign campaign = campaigns.findByTenantAndId(tenantId, campaignId)
                .orElseThrow(() -> new IllegalArgumentException("Campaign not found"));
        return campaigns.save(campaign.publish(now));
    }

    public CrowdCampaign pause(UUID campaignId, Instant now) {
        String tenantId = tenantContext.requiredTenantId();
        CrowdCampaign campaign = campaigns.findByTenantAndId(tenantId, campaignId)
                .orElseThrow(() -> new IllegalArgumentException("Campaign not found"));
        return campaigns.save(campaign.pause(now));
    }

    public CrowdCampaign resume(UUID campaignId, Instant now) {
        String tenantId = tenantContext.requiredTenantId();
        CrowdCampaign campaign = campaigns.findByTenantAndId(tenantId, campaignId)
                .orElseThrow(() -> new IllegalArgumentException("Campaign not found"));
        return campaigns.save(campaign.resume(now));
    }
}
