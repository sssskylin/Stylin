package subscription.domain.exceptions

class PlanLimitExceededException(
    val resource: String,
    val limit: Int
) : RuntimeException("plan limit reached for $resource (max $limit), upgrade to add more.")