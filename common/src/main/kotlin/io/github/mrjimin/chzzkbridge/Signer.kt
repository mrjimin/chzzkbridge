package io.github.mrjimin.chzzkbridge

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.*
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** 프록시가 보낸 메시지인지 확인. 대상 플레이어까지 서명 */
class Signer(key: String) {
    private val key = SecretKeySpec(key.trim().also { require(it.length >= 32) { "bridge.key is too short" } }.toByteArray(), ALGORITHM)

    fun sign(player: UUID, data: ByteArray): ByteArray = data + mac(player, data)

    /** 서명이 틀리면 null */
    fun verify(player: UUID, signed: ByteArray): ByteArray? {
        if (signed.size <= MAC_BYTES) return null
        val data = signed.copyOfRange(0, signed.size - MAC_BYTES)
        val given = signed.copyOfRange(signed.size - MAC_BYTES, signed.size)
        return data.takeIf { MessageDigest.isEqual(given, mac(player, data)) }
    }

    private fun mac(player: UUID, data: ByteArray): ByteArray = Mac.getInstance(ALGORITHM).run {
        init(key)
        update(ByteBuffer.allocate(16).putLong(player.mostSignificantBits).putLong(player.leastSignificantBits).array())
        doFinal(data)
    }

    private companion object {
        const val ALGORITHM = "HmacSHA256"
        const val MAC_BYTES = 32
    }
}
