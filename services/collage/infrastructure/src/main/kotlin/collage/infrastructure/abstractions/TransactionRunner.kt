package collage.infrastructure.abstractions

interface TransactionRunner {

    fun <T> inTransaction(block: () -> T): T
}
