package com.fanix.connect.transport

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Versioned, bounded application frame for FANIX CONNECT.
 *
 * The existing V0.1 PING/PONG transport remains untouched until the new
 * protocol has been integrated and tested end-to-end.
 */
data class WireFrame(
    val type: FrameType,
    val messageId: String = UUID.randomUUID().toString(),
    val senderId: String,
    val recipientId: String? = null,
    val payload: ByteArray = byteArrayOf(),
    val protocolVersion: Int = CURRENT_VERSION,
) {
    companion object {
        const val CURRENT_VERSION = 1
        const val MAX_PAYLOAD_BYTES = 1024 * 1024
        const val MAX_ID_BYTES = 128
        const val MAX_FRAME_BYTES = MAX_PAYLOAD_BYTES + 1024
    }

    init {
        require(protocolVersion == CURRENT_VERSION) { "Unsupported protocol version" }
        require(messageId.toByteArray(StandardCharsets.UTF_8).size in 1..MAX_ID_BYTES)
        require(senderId.toByteArray(StandardCharsets.UTF_8).size in 1..MAX_ID_BYTES)
        require(recipientId == null || recipientId.toByteArray(StandardCharsets.UTF_8).size <= MAX_ID_BYTES)
        require(payload.size <= MAX_PAYLOAD_BYTES) { "Payload too large" }
    }
}

enum class FrameType(val wireCode: Int) {
    TEXT_MESSAGE(1),
    DELIVERY_RECEIPT(2),
    READ_RECEIPT(3),
    GROUP_EVENT(4),
    FILE_OFFER(5),
    FILE_CHUNK(6),
    FILE_COMPLETE(7),
    CALL_SIGNAL(8),
    PING(9),
    PONG(10);

    companion object {
        fun fromWireCode(code: Int): FrameType =
            entries.firstOrNull { it.wireCode == code }
                ?: throw IOException("Unknown frame type: $code")
    }
}

/**
 * Binary codec. The caller must encrypt the encoded bytes before sending them
 * over the existing authenticated session.
 */
object WireFrameCodec {
    private const val MAGIC = 0x46414E58 // "FANX"

    @Throws(IOException::class)
    fun write(output: DataOutputStream, frame: WireFrame) {
        val body = java.io.ByteArrayOutputStream()
        DataOutputStream(body).use { data ->
            data.writeInt(MAGIC)
            data.writeShort(frame.protocolVersion)
            data.writeByte(frame.type.wireCode)
            writeString(data, frame.messageId)
            writeString(data, frame.senderId)
            data.writeBoolean(frame.recipientId != null)
            frame.recipientId?.let { writeString(data, it) }
            data.writeInt(frame.payload.size)
            data.write(frame.payload)
        }
        val bytes = body.toByteArray()
        if (bytes.size > WireFrame.MAX_FRAME_BYTES) throw IOException("Frame too large")
        output.writeInt(bytes.size)
        output.write(bytes)
        output.flush()
    }

    @Throws(IOException::class)
    fun read(input: DataInputStream): WireFrame {
        val frameSize = try {
            input.readInt()
        } catch (e: EOFException) {
            throw e
        }
        if (frameSize !in 12..WireFrame.MAX_FRAME_BYTES) {
            throw IOException("Invalid frame length: $frameSize")
        }
        val bytes = ByteArray(frameSize)
        input.readFully(bytes)
        val data = DataInputStream(bytes.inputStream())
        if (data.readInt() != MAGIC) throw IOException("Invalid frame signature")
        val version = data.readUnsignedShort()
        if (version != WireFrame.CURRENT_VERSION) throw IOException("Unsupported protocol version: $version")
        val type = FrameType.fromWireCode(data.readUnsignedByte())
        val messageId = readString(data)
        val senderId = readString(data)
        val recipient = if (data.readBoolean()) readString(data) else null
        val payloadSize = data.readInt()
        if (payloadSize !in 0..WireFrame.MAX_PAYLOAD_BYTES || payloadSize > data.available()) {
            throw IOException("Invalid payload length")
        }
        val payload = ByteArray(payloadSize)
        data.readFully(payload)
        if (data.available() != 0) throw IOException("Unexpected trailing frame data")
        return try {
            WireFrame(type, messageId, senderId, recipient, payload, version)
        } catch (e: IllegalArgumentException) {
            throw IOException("Invalid frame fields", e)
        }
    }

    private fun writeString(output: DataOutputStream, value: String) {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        if (bytes.isEmpty() || bytes.size > WireFrame.MAX_ID_BYTES) {
            throw IOException("Invalid string field length")
        }
        output.writeShort(bytes.size)
        output.write(bytes)
    }

    private fun readString(input: DataInputStream): String {
        val size = input.readUnsignedShort()
        if (size !in 1..WireFrame.MAX_ID_BYTES || size > input.available()) {
            throw IOException("Invalid string field length")
        }
        val bytes = ByteArray(size)
        input.readFully(bytes)
        return String(bytes, StandardCharsets.UTF_8)
    }
}
