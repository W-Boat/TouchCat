package io.github.wboat.touchcat

internal const val COAT_COUNT = 18

internal enum class VisitMode { OFF, MANUAL, SOCIAL }

internal data class VisitSettings(
    val mode: VisitMode = VisitMode.SOCIAL,
    val preferred: Int = -1,
    val limit: Int = 2,
    val relay: Boolean = true,
    val stay: Boolean = false,
)
