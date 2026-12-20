package com.ugachat.app

import android.net.Uri
import androidx.lifecycle.ViewModel
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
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

data class ChatContact(
    val id: String,
    val displayName: String,
    val photoUrl: String
)

data class ChatMessage(
    val id: String,
    val text: String,
    val senderId: String,
    val timestamp: Long,
    val fromMe: Boolean,
    val isRead: Boolean,
    val senderName: String = "",
    val imageUrl: String? = null
) {
    val time: String
        get() = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))
}

class ChatViewModel : ViewModel() {
    private val auth = FirebaseAuth.getInstance()
    private val database = FirebaseDatabase.getInstance().reference
    private val storage = FirebaseStorage.getInstance().reference

    private val _currentUser = MutableStateFlow(auth.currentUser?.let(::displayName).orEmpty())
    val currentUser: StateFlow<String> = _currentUser.asStateFlow()
    private val _isAuthenticated = MutableStateFlow(auth.currentUser != null)
    val isAuthenticated: StateFlow<Boolean> = _isAuthenticated.asStateFlow()
    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()
    private val _isAuthenticating = MutableStateFlow(false)
    val isAuthenticating: StateFlow<Boolean> = _isAuthenticating.asStateFlow()
    private val _messageError = MutableStateFlow<String?>(null)
    val messageError: StateFlow<String?> = _messageError.asStateFlow()
    private val _notificationError = MutableStateFlow<String?>(null)
    val notificationError: StateFlow<String?> = _notificationError.asStateFlow()
    private val _contacts = MutableStateFlow<List<ChatContact>>(emptyList())
    val contacts: StateFlow<List<ChatContact>> = _contacts.asStateFlow()
    private val _isLoadingContacts = MutableStateFlow(false)
    val isLoadingContacts: StateFlow<Boolean> = _isLoadingContacts.asStateFlow()
    private val _contactError = MutableStateFlow<String?>(null)
    val contactError: StateFlow<String?> = _contactError.asStateFlow()

    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val user = firebaseAuth.currentUser
        _isAuthenticated.value = user != null
        _currentUser.value = user?.let(::displayName).orEmpty()
        user?.let { syncFcmToken(it.uid) }
    }

    init {
        auth.addAuthStateListener(authStateListener)
    }

    private val _chats = MutableStateFlow(
        listOf(
            ChatPreview("amina", "Amina", "Are we still meeting this afternoon?", "09:42", 2),
            ChatPreview("david", "David", "Thanks for the photos!", "Yesterday"),
            ChatPreview("family", "Family group", "Mum: Have a lovely day everyone", "Tue")
        )
    )
    val chats: StateFlow<List<ChatPreview>> = _chats.asStateFlow()

    private val _messages = MutableStateFlow<Map<String, List<ChatMessage>>>(emptyMap())
    val messages: StateFlow<Map<String, List<ChatMessage>>> = _messages.asStateFlow()

    private val messageListeners = mutableMapOf<String, ValueEventListener>()
    private val userNames = mutableMapOf<String, String>()
    private val requestedUserNames = mutableSetOf<String>()

    fun signIn(email: String, password: String, onSuccess: () -> Unit) {
        _authError.value = null
        _isAuthenticating.value = true
        auth.signInWithEmailAndPassword(email, password)
            .addOnCompleteListener { task ->
                _isAuthenticating.value = false
                if (task.isSuccessful) {
                    onSuccess()
                } else {
                    _authError.value = task.exception?.localizedMessage ?: "Unable to log in."
                }
            }
    }

    fun createAccount(name: String, email: String, password: String, onSuccess: () -> Unit) {
        _authError.value = null
        _isAuthenticating.value = true
        auth.createUserWithEmailAndPassword(email, password)
            .addOnCompleteListener { task ->
                if (!task.isSuccessful) {
                    _isAuthenticating.value = false
                    _authError.value = task.exception?.localizedMessage ?: "Unable to create account."
                    return@addOnCompleteListener
                }

                val profile = UserProfileChangeRequest.Builder()
                    .setDisplayName(name)
                    .build()
                val user = task.result.user
                if (user == null) {
                    _isAuthenticating.value = false
                    _authError.value = "Account created, but the user profile is unavailable."
                    onSuccess()
                    return@addOnCompleteListener
                }
                user.updateProfile(profile).addOnCompleteListener { profileTask ->
                    database.child("users").child(user.uid).setValue(
                        mapOf(
                            "displayName" to name,
                            "photoUrl" to (user.photoUrl?.toString() ?: "")
                        )
                    ).addOnCompleteListener { userRecordTask ->
                        _isAuthenticating.value = false
                        _currentUser.value = name
                        _authError.value = when {
                            !profileTask.isSuccessful -> profileTask.exception?.localizedMessage
                                ?: "Account created, but the profile name could not be saved."
                            !userRecordTask.isSuccessful -> userRecordTask.exception?.localizedMessage
                                ?: "Account created, but the user record could not be saved."
                            else -> null
                        }
                        onSuccess()
                    }
                }
            }
    }

    fun clearAuthError() {
        _authError.value = null
    }

    fun logout() {
        val userId = auth.currentUser?.uid
        if (userId != null) {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                database.child("fcmTokens").child(userId).child(fcmTokenKey(token)).removeValue()
            }
        }
        auth.signOut()
    }

    fun listenToMessages(chatId: String) {
        if (messageListeners.containsKey(chatId)) return

        val messagesReference = database.child("chats").child(chatId).child("messages")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val userId = auth.currentUser?.uid
                val chatMessages = snapshot.children.mapNotNull { message ->
                    val imageUrl = message.child("imageUrl").getValue(String::class.java)
                    val text = message.child("text").getValue(String::class.java)
                        ?: if (imageUrl != null) "" else return@mapNotNull null
                    val senderId = message.child("senderId").getValue(String::class.java) ?: return@mapNotNull null
                    val timestamp = message.child("timestamp").getValue(Long::class.java) ?: 0L
                    val isRead = message.child("read").getValue(Boolean::class.java) ?: false
                    ChatMessage(
                        id = message.key ?: return@mapNotNull null,
                        text = text,
                        senderId = senderId,
                        timestamp = timestamp,
                        fromMe = senderId == userId,
                        isRead = isRead,
                        senderName = userNames[senderId].orEmpty(),
                        imageUrl = imageUrl
                    )
                }.sortedBy(ChatMessage::timestamp)
                chatMessages.asSequence()
                    .filterNot(ChatMessage::fromMe)
                    .map(ChatMessage::senderId)
                    .distinct()
                    .forEach(::loadUserName)
                if (userId != null) {
                    snapshot.children.forEach { message ->
                        val senderId = message.child("senderId").getValue(String::class.java)
                        val read = message.child("read").getValue(Boolean::class.java) ?: false
                        if (senderId != null && senderId != userId && !read) {
                            message.key?.let { messageId ->
                                messagesReference.child(messageId).child("read").setValue(true)
                                    .addOnFailureListener { error ->
                                        _messageError.value = error.localizedMessage ?: "Unable to mark message as read."
                                    }
                            }
                        }
                    }
                }
                _messages.value = _messages.value + (chatId to chatMessages)
                chatMessages.lastOrNull()?.let { latestMessage ->
                    _chats.value = _chats.value
                        .map { chat ->
                            if (chat.id == chatId) {
                                chat.copy(
                                    lastMessage = if (latestMessage.imageUrl != null) "Photo" else latestMessage.text,
                                    time = latestMessage.time,
                                    unreadCount = 0
                                )
                            } else {
                                chat
                            }
                        }
                        .sortedByDescending { it.id == chatId }
                }
                _messageError.value = null
            }

            override fun onCancelled(error: DatabaseError) {
                _messageError.value = error.message
            }
        }
        messageListeners[chatId] = listener
        messagesReference.addValueEventListener(listener)
    }

    fun stopListeningToMessages(chatId: String) {
        val listener = messageListeners.remove(chatId) ?: return
        database.child("chats").child(chatId).child("messages").removeEventListener(listener)
    }

    fun loadContacts() {
        val currentUserId = auth.currentUser?.uid ?: return
        _isLoadingContacts.value = true
        _contactError.value = null
        database.child("users").get()
            .addOnSuccessListener { snapshot ->
                _contacts.value = snapshot.children.mapNotNull { user ->
                    val userId = user.key ?: return@mapNotNull null
                    if (userId == currentUserId) return@mapNotNull null
                    val name = user.child("displayName").getValue(String::class.java)
                        ?.takeIf(String::isNotBlank) ?: return@mapNotNull null
                    ChatContact(
                        id = userId,
                        displayName = name,
                        photoUrl = user.child("photoUrl").getValue(String::class.java).orEmpty()
                    )
                }.sortedBy(ChatContact::displayName)
                _isLoadingContacts.value = false
            }
            .addOnFailureListener { error ->
                _isLoadingContacts.value = false
                _contactError.value = error.localizedMessage ?: "Unable to load contacts."
            }
    }

    fun startNewChat(contact: ChatContact, onReady: (String) -> Unit) {
        val userId = auth.currentUser?.uid
        if (userId == null) {
            _contactError.value = "Log in before starting a chat."
            return
        }
        if (contact.id == userId) {
            _contactError.value = "You cannot start a chat with yourself."
            return
        }

        _contactError.value = null
        val participants = listOf(userId, contact.id).sorted()
        val chatId = UUID.nameUUIDFromBytes(participants.joinToString(":").toByteArray()).toString()
        database.child("chats").child(chatId).child("participants")
            .updateChildren(participants.associateWith { true })
            .addOnSuccessListener {
                val preview = ChatPreview(chatId, contact.displayName, "Start a conversation", now())
                _chats.value = listOf(preview) + _chats.value.filterNot { it.id == chatId }
                onReady(chatId)
            }
            .addOnFailureListener { error ->
                _contactError.value = error.localizedMessage ?: "Unable to start chat."
            }
    }

    fun sendMessage(chatId: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val userId = auth.currentUser?.uid
        if (userId == null) {
            _messageError.value = "Log in before sending a message."
            return
        }

        _messageError.value = null
        database.child("chats").child(chatId).child("messages").push()
            .setValue(
                mapOf(
                    "text" to trimmed,
                    "senderId" to userId,
                    "timestamp" to ServerValue.TIMESTAMP,
                    "read" to false
                )
            )
            .addOnFailureListener { error ->
                _messageError.value = error.localizedMessage ?: "Unable to send message."
            }
    }

    fun sendImage(chatId: String, imageUri: Uri) {
        val userId = auth.currentUser?.uid
        if (userId == null) {
            _messageError.value = "Log in before sending an image."
            return
        }

        _messageError.value = null
        val imageReference = storage.child("chat-images").child(chatId).child("${UUID.randomUUID()}")
        val metadata = StorageMetadata.Builder().setContentType("image/*").build()
        imageReference.putFile(imageUri, metadata)
            .continueWithTask { uploadTask ->
                if (!uploadTask.isSuccessful) {
                    throw uploadTask.exception ?: IllegalStateException("Unable to upload image.")
                }
                imageReference.downloadUrl
            }
            .addOnSuccessListener { downloadUrl ->
                database.child("chats").child(chatId).child("messages").push()
                    .setValue(
                        mapOf(
                            "imageUrl" to downloadUrl.toString(),
                            "senderId" to userId,
                            "timestamp" to ServerValue.TIMESTAMP,
                            "read" to false
                        )
                    )
                    .addOnFailureListener { error ->
                        _messageError.value = error.localizedMessage ?: "Unable to send image."
                    }
            }
            .addOnFailureListener { error ->
                _messageError.value = error.localizedMessage ?: "Unable to upload image."
            }
    }

    override fun onCleared() {
        auth.removeAuthStateListener(authStateListener)
        messageListeners.keys.toList().forEach(::stopListeningToMessages)
    }

    private fun displayName(user: com.google.firebase.auth.FirebaseUser): String =
        user.displayName ?: user.email?.substringBefore("@").orEmpty()

    private fun syncFcmToken(userId: String) {
        FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token ->
                database.child("fcmTokens").child(userId)
                    .child(fcmTokenKey(token)).setValue(token)
                    .addOnSuccessListener { _notificationError.value = null }
                    .addOnFailureListener { error ->
                        _notificationError.value = error.localizedMessage ?: "Unable to register this device for notifications."
                    }
            }
            .addOnFailureListener { error ->
                _notificationError.value = error.localizedMessage ?: "Unable to get this device's notification token."
            }
    }

    private fun loadUserName(userId: String) {
        if (!requestedUserNames.add(userId)) return
        database.child("users").child(userId).child("displayName").get()
            .addOnSuccessListener { snapshot ->
                val name = snapshot.getValue(String::class.java)
                if (name != null) {
                    userNames[userId] = name
                    _messages.value = _messages.value.mapValues { (_, messages) ->
                        messages.map { message ->
                            if (message.senderId == userId) message.copy(senderName = name) else message
                        }
                    }
                }
            }
            .addOnFailureListener { error ->
                requestedUserNames.remove(userId)
                _messageError.value = error.localizedMessage ?: "Unable to load sender profile."
            }
    }

    private fun now(): String = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
}
