package common.errors

/** A downstream service answered with a non-retryable error. */
class DependencyFailedException(
    val service: String,
    cause: Throwable? = null,
) : RuntimeException("Service '$service' returned an error", cause)
