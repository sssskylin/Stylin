package wardrobe.presentation

import common.grpc.statusError
import io.grpc.Status
import io.grpc.StatusException
import wardrobe.domain.exceptions.BoardNotFoundException
import wardrobe.domain.exceptions.ImageStorageException
import wardrobe.domain.exceptions.ImageTooLargeException
import wardrobe.domain.exceptions.InvalidWardrobeDataException
import wardrobe.domain.exceptions.ItemNotFoundException
import wardrobe.domain.exceptions.PlanLimitExceededException
import wardrobe.domain.exceptions.UnsupportedImageTypeException

internal fun mapWardrobeError(e: Exception): StatusException? = when (e) {
    is InvalidWardrobeDataException -> statusError(Status.INVALID_ARGUMENT, "invalid_data", e.message ?: "Invalid data")
    is BoardNotFoundException -> statusError(Status.NOT_FOUND, "board_not_found", "Board not found")
    is ItemNotFoundException -> statusError(Status.NOT_FOUND, "item_not_found", "Item not found")
    is UnsupportedImageTypeException ->
        statusError(Status.INVALID_ARGUMENT, "unsupported_image", "Only JPEG, PNG and WebP images are supported")
    is ImageTooLargeException ->
        statusError(Status.INVALID_ARGUMENT, "image_too_large", "Image must not exceed ${e.maxBytes} bytes")
    is ImageStorageException ->
        statusError(Status.UNAVAILABLE, "storage_unavailable", "Image storage is temporarily unavailable", e)
    is PlanLimitExceededException -> statusError(Status.RESOURCE_EXHAUSTED, "plan_limit_exceeded", e.message ?: "Plan limit reached")
    else -> null
}
