package com.music.violence.data.profile

/**
 * The rules of the friends list, as plain functions on a list, so the same behaviour is
 * testable without storage and shared by every screen.
 */
object Friends {

    /** A sanity bound on stored data, far above any circle of friends this app is for. */
    const val MAX = 200

    sealed interface AddResult {
        data class Added(val list: List<FriendCard>) : AddResult

        /** Already a friend: the stored copy took the card's newer name/avatar/colour. */
        data class Updated(val list: List<FriendCard>) : AddResult
        data object IsYou : AddResult
        data object ListFull : AddResult
    }

    fun add(list: List<FriendCard>, card: ProfileCard, selfId: String?, now: Long): AddResult {
        if (selfId != null && card.id == selfId) return AddResult.IsYou
        val existing = list.indexOfFirst { it.id == card.id }
        if (existing >= 0) {
            val old = list[existing]
            val updated = old.copy(displayName = card.displayName, avatarId = card.avatarId, color = card.color)
            return AddResult.Updated(list.toMutableList().also { it[existing] = updated })
        }
        if (list.size >= MAX) return AddResult.ListFull
        return AddResult.Added(list + FriendCard(card.id, card.displayName, card.avatarId, card.color, now))
    }

    /**
     * Sets or clears the local nickname of [id]. Blank clears it; an invalid nickname (control
     * characters, too long) leaves the list as it was and returns null.
     */
    fun rename(list: List<FriendCard>, id: String, nickname: String): List<FriendCard>? {
        val index = list.indexOfFirst { it.id == id }
        if (index < 0) return list
        val clean = if (nickname.isBlank()) {
            null
        } else {
            ProfileRules.normalizeName(nickname) ?: return null
        }
        return list.toMutableList().also { it[index] = it[index].copy(nickname = clean) }
    }

    fun remove(list: List<FriendCard>, id: String): List<FriendCard> = list.filterNot { it.id == id }

    /**
     * Brings the local list up to date with the friends a server says there are now. [online] are
     * added or have their name, avatar and colour refreshed (a nickname stays); somebody who was in
     * [previouslyOnline] and no longer is has ended the friendship, and leaves the list. Cards that
     * were never online are left alone.
     */
    fun mirror(
        list: List<FriendCard>,
        online: List<ProfileCard>,
        previouslyOnline: Set<String>,
        selfId: String?,
        now: Long,
    ): List<FriendCard> {
        val current = online.mapTo(HashSet()) { it.id }
        var result = list.filterNot { it.id in previouslyOnline && it.id !in current }
        for (card in online) {
            result = when (val added = add(result, card, selfId, now)) {
                is AddResult.Added -> added.list
                is AddResult.Updated -> added.list
                AddResult.IsYou, AddResult.ListFull -> result
            }
        }
        return result
    }

    /** Alphabetical by the name the user sees (nickname first), ignoring case. */
    fun sorted(list: List<FriendCard>): List<FriendCard> =
        list.sortedBy { it.shownName.lowercase() }
}
