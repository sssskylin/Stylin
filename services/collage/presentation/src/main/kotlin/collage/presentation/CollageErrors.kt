package collage.presentation

import collage.domain.exceptions.CollageNotFoundException
import collage.domain.exceptions.InvalidCollageDataException
import collage.domain.exceptions.ItemsNotAvailableException
import collage.domain.exceptions.PlanLimitExceededException
import collage.domain.exceptions.RenderFailedException
import common.grpc.statusError
import io.grpc.Status
import io.grpc.StatusException

internal fun mapCollageError(e: Exception): StatusException? = when (e) {
    is InvalidCollageDataException -> statusError(Status.INVALID_ARGUMENT, "invalid_collage_data", e.message ?: "Invalid data")
    is ItemsNotAvailableException -> statusError(Status.INVALID_ARGUMENT, "items_not_available", e.message ?: "Items not available")
    is CollageNotFoundException -> statusError(Status.NOT_FOUND, "collage_not_found", "Collage not found")
    is PlanLimitExceededException -> statusError(Status.RESOURCE_EXHAUSTED, "plan_limit_exceeded", e.message ?: "Plan limit reached")
    is RenderFailedException -> statusError(Status.INTERNAL, "render_failed", "Rendering failed")
    else -> null
}
