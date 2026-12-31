package io.github.wboat.touchcat

internal const val COAT_COUNT = 18
internal const val MAX_FRIENDS = 4

internal enum class VisitMode { OFF, MANUAL, SOCIAL }

/** A copy of the chosen appearance, independent of the host and the editable library. */
internal data class FriendLook(val coat: Int, val style: PetStyle = PetStyle()) {
    init { require(coat in 0 until COAT_COUNT) }
}

internal data class VisitSettings(
    val mode: VisitMode = VisitMode.SOCIAL,
    val limit: Int = 2,
    val relay: Boolean = true,
    val stay: Boolean = false,
    // Null asks for a random guest on each visit. Lowering the limit only hides later slots.
    val friends: List<FriendLook?> = List(MAX_FRIENDS) { null },
) {
    init { require(friends.size == MAX_FRIENDS && limit in 1..MAX_FRIENDS) }

    fun withFriend(index: Int, look: FriendLook?) = copy(friends = friends.toMutableList().also { it[index] = look })
}
