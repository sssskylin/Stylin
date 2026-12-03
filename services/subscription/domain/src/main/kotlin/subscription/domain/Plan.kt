package subscription.domain

enum class Plan(val limits: PlanLimits) {
    FREE(PlanLimits(maxItems = 30, maxOutfits = 5)),
    PREMIUM(PlanLimits(maxItems = Int.MAX_VALUE, maxOutfits = Int.MAX_VALUE))
}