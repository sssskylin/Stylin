package common.config

object Env {
    fun optional(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() }

    fun required(name: String): String = optional(name) ?: error("Environment variable $name is required")

    fun int(name: String, default: Int): Int = optional(name)?.toInt() ?: default

    fun long(name: String, default: Long): Long = optional(name)?.toLong() ?: default
}
