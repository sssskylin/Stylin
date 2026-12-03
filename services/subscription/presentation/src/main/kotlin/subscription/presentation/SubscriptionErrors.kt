package subscription.presentation

import common.grpc.statusError
import io.grpc.Status
import io.grpc.StatusException
import subscription.domain.exceptions.InvalidSubscriptionDataException

internal fun mapSubscriptionError(e: Exception): StatusException? = when (e) {
    is InvalidSubscriptionDataException ->
        statusError(Status.INVALID_ARGUMENT, "invalid_subscription_data", e.message ?: "Invalid data")
    else -> null
}
