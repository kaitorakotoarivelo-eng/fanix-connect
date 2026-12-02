package com.fanix.connect.transport

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WireFrameCodecTest {
    @Test
    fun roundTripPreservesMessageFieldsAndPayload() {
        val original = WireFrame(
            type = FrameType.TEXT_MESSAGE,
            messageId = "msg-001",
            senderId = "phone-a",
            recipientId = "phone-b",
            payload = "Bonjour famille".toByteArray(Charsets.UTF_8),
        )
        val bytes = ByteArrayOutputStream()
        WireFrameCodec.write(DataOutputStream(bytes), original)

        val decoded = WireFrameCodec.read(DataInputStream(ByteArrayInputStream(bytes.toByteArray())))
        assertEquals(original.protocolVersion, decoded.protocolVersion)
        assertEquals(original.type, decoded.type)
        assertEquals(original.messageId, decoded.messageId)
        assertEquals(original.senderId, decoded.senderId)
        assertEquals(original.recipientId, decoded.recipientId)
        assertArrayEquals(original.payload, decoded.payload)
    }

    @Test
    fun roundTripSupportsBroadcastWithoutRecipient() {
        val original = WireFrame(
            type = FrameType.GROUP_EVENT,
            messageId = "group-1",
            senderId = "phone-a",
        )
        val bytes = ByteArrayOutputStream()
        WireFrameCodec.write(DataOutputStream(bytes), original)
        val decoded = WireFrameCodec.read(DataInputStream(ByteArrayInputStream(bytes.toByteArray())))
        assertNull(decoded.recipientId)
        assertEquals(FrameType.GROUP_EVENT, decoded.type)
    }

    @Test(expected = java.io.IOException::class)
    fun rejectsInvalidOuterLength() {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).writeInt(Int.MAX_VALUE)
        WireFrameCodec.read(DataInputStream(ByteArrayInputStream(bytes.toByteArray())))
    }
}
