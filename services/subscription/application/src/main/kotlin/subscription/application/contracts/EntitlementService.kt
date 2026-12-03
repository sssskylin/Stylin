package subscription.application.contracts

import subscription.domain.Plan
import subscription.domain.PlanLimits
import java.util.UUID

interface EntitlementService {
    fun planOf(userId: UUID): Plan
    fun limitsOf(userId: UUID): PlanLimits
    fun requireItemSlot(userId: UUID, currentItems: Int)
    fun requireOutfitSlot(userId: UUID, currentOutfits: Int)
}
