package subscription.infrastructure.abstractions

interface TransactionRunner {

    fun <T> inTransaction(block: () -> T): T
}
