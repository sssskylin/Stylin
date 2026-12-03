package common.errors

/** A downstream service did not answer in time or is down. Safe to retry for idempotent calls. */
class DependencyUnavailableException(
    val service: String,
    cause: Throwable? = null,
) : RuntimeException("Service '$service' is unavailable", cause)
