package collage.application.contracts

import collage.application.contracts.dto.CollageDto
import collage.application.contracts.dto.CollageListDto
import collage.application.contracts.requests.CreateCollageRequest
import java.util.UUID

interface CollageService {
    suspend fun create(req: CreateCollageRequest): CollageDto
    suspend fun get(userId: UUID, collageId: UUID): CollageDto
    suspend fun list(userId: UUID): CollageListDto
    suspend fun delete(userId: UUID, collageId: UUID)
    suspend fun purgeUser(userId: UUID)
}
