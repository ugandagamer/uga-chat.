package com.ugachat.app

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class ChatPreview(
    val id: String,
    val name: String,
    val lastMessage: String,
    val time: String,
    val unreadCount: Int = 0
)

data class ChatMessage(
    val id: String,
    val text: String,
    val time: String,
    val fromMe: Boolean
)

class ChatViewModel : ViewModel() {
    private val _currentUser = MutableStateFlow("Guest")
    val currentUser: StateFlow<String> = _currentUser.asStateFlow()

    private val _chats = MutableStateFlow(
        listOf(
            ChatPreview("amina", "Amina", "Are we still meeting this afternoon?", "09:42", 2),
            ChatPreview("david", "David", "Thanks for the photos!", "Yesterday"),
            ChatPreview("family", "Family group", "Mum: Have a lovely day everyone", "Tue")
        )
    )
    val chats: StateFlow<List<ChatPreview>> = _chats.asStateFlow()

    private val _messages = MutableStateFlow(
        mapOf(
            "amina" to listOf(
                ChatMessage("a1", "Hi! How is your morning going?", "09:35", false),
                ChatMessage("a2", "Pretty well, thank you. How about yours?", "09:37", true),
                ChatMessage("a3", "Great! Are we still meeting this afternoon?", "09:42", false)
            ),
            "david" to listOf(
                ChatMessage("d1", "I sent you the photos from the trip.", "18:20", false),
                ChatMessage("d2", "Thanks for the photos!", "18:24", true)
            ),
            "family" to listOf(
                ChatMessage("f1", "Good morning, everyone!", "08:10", false),
                ChatMessage("f2", "Mum: Have a lovely day everyone", "08:15", false)
            )
        )
    )
    val messages: StateFlow<Map<String, List<ChatMessage>>> = _messages.asStateFlow()

    fun signIn(name: String) {
        _currentUser.value = name.ifBlank { "Guest" }
    }

    fun logout() {
        _currentUser.value = "Guest"
    }

    fun startNewChat(): String {
        val id = "chat-${UUID.randomUUID()}"
        val name = "New friend ${_chats.value.size + 1}"
        _chats.value = listOf(ChatPreview(id, name, "Start a conversation", now())) + _chats.value
        _messages.value = _messages.value + (id to emptyList())
        return id
    }

    fun sendMessage(chatId: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return

        val message = ChatMessage(UUID.randomUUID().toString(), trimmed, now(), fromMe = true)
        _messages.value = _messages.value + (chatId to (_messages.value[chatId].orEmpty() + message))
        _chats.value = _chats.value
            .map { chat ->
                if (chat.id == chatId) chat.copy(lastMessage = trimmed, time = message.time, unreadCount = 0) else chat
            }
            .sortedByDescending { it.time == message.time && it.id == chatId }
    }

    private fun now(): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
}
