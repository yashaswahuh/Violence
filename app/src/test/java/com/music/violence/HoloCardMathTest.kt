package com.music.violence

import com.music.violence.data.settings.HoloFoilStyle
import com.music.violence.ui.components.HoloCardMath
import org.junit.Assert.assertEquals
import org.junit.Test

class HoloCardMathTest {

    @Test
    fun tiltClampsAndMapsToDegrees() {
        assertEquals(1f, HoloCardMath.clampAxis(2.5f), 0.0001f)
        assertEquals(-1f, HoloCardMath.clampAxis(-3.0f), 0.0001f)
        assertEquals(0f, HoloCardMath.toRotationDegrees(0f), 0.0001f)
        assertEquals(HoloCardMath.MAX_TILT_DEGREES, HoloCardMath.toRotationDegrees(1.5f), 0.0001f)
        assertEquals(-HoloCardMath.MAX_TILT_DEGREES, HoloCardMath.toRotationDegrees(-1.5f), 0.0001f)
    }

    @Test
    fun gyroDeltaNormalizesWithinBounds() {
        assertEquals(0f, HoloCardMath.normalizeGyroDelta(0f), 0.0001f)
        assertEquals(1f, HoloCardMath.normalizeGyroDelta(2f), 0.0001f)
        assertEquals(-1f, HoloCardMath.normalizeGyroDelta(-2f), 0.0001f)
    }

    @Test
    fun listenTimeFormatsCompactly() {
        assertEquals("0m", HoloCardMath.formatListenTime(0L))
        assertEquals("1m", HoloCardMath.formatListenTime(15_000L))
        assertEquals("45m", HoloCardMath.formatListenTime(45 * 60_000L))
        assertEquals("2h", HoloCardMath.formatListenTime(2 * 3_600_000L))
        assertEquals("2h 18m", HoloCardMath.formatListenTime((2 * 60 + 18) * 60_000L))
        assertEquals("120h", HoloCardMath.formatListenTime((120 * 60 + 35) * 60_000L))
    }

    @Test
    fun rarityTagFollowsRankAndLikePriority() {
        assertEquals("#1 ALL-TIME", HoloCardMath.rarityTag(rank = 1, isLiked = true, showRank = true))
        assertEquals("TOP #12", HoloCardMath.rarityTag(rank = 12, isLiked = false, showRank = true))
        assertEquals("FAVORITE", HoloCardMath.rarityTag(rank = 1, isLiked = true, showRank = false))
        assertEquals("FAVORITE", HoloCardMath.rarityTag(rank = 50, isLiked = true, showRank = true))
        assertEquals("TRACK CARD", HoloCardMath.rarityTag(rank = null, isLiked = false, showRank = true))
    }

    @Test
    fun foilStyleFallsBackToPrismOnUnknownKey() {
        assertEquals(HoloFoilStyle.GOLD, HoloFoilStyle.fromKey("gold"))
        assertEquals(HoloFoilStyle.SHARDS, HoloFoilStyle.fromKey("shards"))
        assertEquals(HoloFoilStyle.GLITTER, HoloFoilStyle.fromKey("glitter"))
        assertEquals(HoloFoilStyle.PRISM, HoloFoilStyle.fromKey("unknown"))
        assertEquals(HoloFoilStyle.PRISM, HoloFoilStyle.fromKey(null))
    }
}
