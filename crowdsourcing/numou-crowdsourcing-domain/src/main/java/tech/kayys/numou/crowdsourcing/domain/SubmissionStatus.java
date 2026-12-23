package tech.kayys.numou.crowdsourcing.domain;

/** Review state. Approval is distinct from the eventual Finance payout state. */
public enum SubmissionStatus {
    SUBMITTED,
    UNDER_REVIEW,
    REVISION_REQUESTED,
    APPROVED,
    REJECTED,
    WITHDRAWN
}
