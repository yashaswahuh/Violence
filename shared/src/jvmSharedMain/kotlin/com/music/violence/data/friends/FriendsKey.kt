package com.music.violence.data.friends

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * The secret a device holds for online friends, and the public profile id that goes with it.
 *
 * There is no password and nothing to register: whoever presents a key is the person whose id is
 * its one-way hash. The key is therefore also the recovery code, and the only thing that can move
 * an account to another phone. It is sent to the friends server and nowhere else, and never logged.
 *
 * The server computes the same id (`backend/friends/identity.go`); keep the two in step.
 */
object FriendsKey {

    /** 26 characters of 32 symbols: 130 random bits. */
    const val LENGTH = 26

    /** Crockford's base32: no I, L, O or U, so a key copied by hand survives. */
    private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    private const val ID_DOMAIN = "violence-friends-id-v1:"

    fun generate(random: SecureRandom = SecureRandom()): String =
        CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] }.concatToString()

    /** A key as somebody may have typed it back, or null if what is left is not one. */
    fun normalize(raw: String): String? {
        val out = StringBuilder()
        for (typed in raw.uppercase()) {
            val c = when (typed) {
                '-' -> continue
                'O' -> '0'
                'I', 'L' -> '1'
                else -> typed
            }
            if (c.isWhitespace()) continue
            if (c !in ALPHABET || out.length >= LENGTH) return null
            out.append(c)
        }
        return out.toString().takeIf { it.length == LENGTH }
    }

    /** The profile id of a normalised [key]: a version 8 UUID cut from its SHA-256. */
    fun idOf(key: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest((ID_DOMAIN + key).encodeToByteArray())
        val bytes = digest.copyOf(16)
        bytes[6] = ((bytes[6].toInt() and 0x0F) or 0x80).toByte()
        bytes[8] = ((bytes[8].toInt() and 0x3F) or 0x80).toByte()
        val hex = bytes.joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        return "${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-" +
            "${hex.substring(16, 20)}-${hex.substring(20)}"
    }

    /** The key in groups of five, to be read or copied. */
    fun grouped(key: String): String = key.chunked(5).joinToString("-")
}
