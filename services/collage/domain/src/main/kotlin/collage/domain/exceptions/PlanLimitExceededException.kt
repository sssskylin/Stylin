package collage.domain.exceptions

class PlanLimitExceededException(
    val resource: String,
    val limit: Int,
) : CollageException("plan limit reached for $resource (max $limit), upgrade to add more.")
