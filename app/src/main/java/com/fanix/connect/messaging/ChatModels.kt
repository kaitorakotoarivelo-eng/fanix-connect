package com.fanix.connect.messaging

import java.util.UUID

/** Domain model shared by the local database and LAN message protocol. */
enum class ConversationKind { DIRECT, GROUP }
enum class MessageKind { TEXT, IMAGE, FILE, SYSTEM }
enum class DeliveryState { QUEUED, SENT, DELIVERED, READ, FAILED }

data class Conversation(
    val id: String = UUID.randomUUID().toString(),
    val kind: ConversationKind,
    val title: String,
    val memberIds: Set<String>,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val updatedAtEpochMs: Long = createdAtEpochMs,
) {
    init {
        require(id.isNotBlank())
        require(title.isNotBlank())
        require(memberIds.size in 2..MAX_FAMILY_DEVICES)
        require(createdAtEpochMs > 0L)
        require(updatedAtEpochMs >= createdAtEpochMs)
        if (kind == ConversationKind.DIRECT) require(memberIds.size == 2)
    }

    companion object {
        const val MAX_FAMILY_DEVICES = 8
    }
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val conversationId: String,
    val senderDeviceId: String,
    val kind: MessageKind = MessageKind.TEXT,
    val text: String = "",
    val attachmentId: String? = null,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val deliveryState: DeliveryState = DeliveryState.QUEUED,
) {
    init {
        require(id.isNotBlank())
        require(conversationId.isNotBlank())
        require(senderDeviceId.isNotBlank())
        require(createdAtEpochMs > 0L)
        require(text.length <= MAX_TEXT_LENGTH)
        when (kind) {
            MessageKind.TEXT -> require(text.isNotBlank() && attachmentId == null)
            MessageKind.IMAGE, MessageKind.FILE -> require(attachmentId?.isNotBlank() == true)
            MessageKind.SYSTEM -> require(text.isNotBlank())
        }
    }

    companion object {
        const val MAX_TEXT_LENGTH = 16_000
    }
}

/** Immutable family membership snapshot; changes increment revision. */
data class GroupMembership(
    val conversationId: String,
    val revision: Long,
    val memberDeviceIds: Set<String>,
) {
    init {
        require(conversationId.isNotBlank())
        require(revision >= 1L)
        require(memberDeviceIds.size in 2..Conversation.MAX_FAMILY_DEVICES)
    }
}
