package subscription.presentation

fun interface WebhookAuthenticator {
    fun isValid(providedSecret: String?): Boolean
}