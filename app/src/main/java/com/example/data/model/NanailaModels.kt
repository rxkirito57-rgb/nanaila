package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val memoryEnabled: Boolean = false,
    val autoSpeakResponses: Boolean = false,
    val preferredLanguage: String = "auto",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class PersonalMemory(
    @DocumentId val id: String = "",
    val userId: String = "",
    val content: String = "",
    val category: String = "context",
    val source: String = "manual",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatConversation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val lastMessagePreview: String = "",
    val languageHint: String = "en",
    val messageCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val conversationId: String = "",
    val role: String = "user",
    val text: String = "",
    val status: String = "completed",
    val errorMessage: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

enum class MessageStatus(val value: String) {
    COMPLETED("completed"),
    ERROR("error"),
    STOPPED("stopped");

    companion object {
        fun fromRaw(raw: String): MessageStatus =
            entries.firstOrNull { it.value == raw } ?: COMPLETED
    }
}

enum class PreferredLanguage(val code: String, val label: String) {
    AUTO("auto", "Auto (বাংলা / EN)"),
    BENGALI("bn", "বাংলা"),
    ENGLISH("en", "English");

    companion object {
        fun fromCode(code: String): PreferredLanguage =
            entries.firstOrNull { it.code == code } ?: AUTO
    }
}

enum class MemoryCategory(val value: String, val displayLabel: String) {
    PREFERENCE("preference", "Preference"),
    FACT("fact", "Personal Fact"),
    GOAL("goal", "Goal"),
    CONTEXT("context", "Context");

    companion object {
        fun fromRaw(raw: String): MemoryCategory =
            entries.firstOrNull { it.value == raw } ?: CONTEXT
    }
}

object LanguageUtils {
    private val BENGALI_CHAR_RANGE = '\u0980'..'\u09FF'

    fun containsBengali(text: String): Boolean =
        text.any { it in BENGALI_CHAR_RANGE }

    fun detectLanguageHint(text: String): String {
        val hasBengali = containsBengali(text)
        val hasLatin = text.any { it in 'A'..'Z' || it in 'a'..'z' }
        return when {
            hasBengali && hasLatin -> "mixed"
            hasBengali -> "bn"
            else -> "en"
        }
    }
}
