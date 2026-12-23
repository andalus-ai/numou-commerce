package tech.kayys.numou.crowdsourcing.domain;

/** Publication and execution lifecycle of a crowdsourcing campaign. */
public enum CampaignStatus {
    DRAFT,
    PUBLISHED,
    PAUSED,
    COMPLETED,
    CANCELLED
}
