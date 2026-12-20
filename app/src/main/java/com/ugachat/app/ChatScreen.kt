package com.ugachat.app

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.google.firebase.storage.FirebaseStorage

@Composable
fun ChatScreen(chatId: String, viewModel: ChatViewModel, onBack: () -> Unit) {
    val chats by viewModel.chats.collectAsState()
    val allMessages by viewModel.messages.collectAsState()
    val messageError by viewModel.messageError.collectAsState()
    val chat = chats.firstOrNull { it.id == chatId }
    val messages = allMessages[chatId].orEmpty()
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { viewModel.sendImage(chatId, it) }
    }

    DisposableEffect(chatId) {
        viewModel.listenToMessages(chatId)
        onDispose { viewModel.stopListeningToMessages(chatId) }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    Scaffold(
        topBar = {
            Row(
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.primary).padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBack) { Text("‹", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.headlineMedium) }
                BoxAvatar(name = chat?.name.orEmpty())
                Column(modifier = Modifier.padding(start = 12.dp)) {
                    Text(chat?.name ?: "Conversation", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleMedium)
                    Text("online", color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f), style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { imagePicker.launch("image/*") }) { Text("Photo") }
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("Message") },
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = {
                        viewModel.sendMessage(chatId, draft)
                        draft = ""
                    }),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(24.dp)
                )
                Spacer(Modifier.size(8.dp))
                Button(
                    onClick = {
                        viewModel.sendMessage(chatId, draft)
                        draft = ""
                    },
                    enabled = draft.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier.size(48.dp)
                ) {
                    Text("➤")
                }
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).background(MaterialTheme.colorScheme.background).padding(horizontal = 12.dp),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (messageError != null) {
                item {
                    Text(
                        messageError.orEmpty(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            items(messages, key = { it.id }) { message ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (message.fromMe) Arrangement.End else Arrangement.Start
                ) {
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (message.fromMe) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        if (!message.fromMe) {
                            Text(
                                message.senderName.ifBlank { "Unknown user" },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (message.imageUrl != null) {
                            ChatImage(message.imageUrl)
                        } else {
                            Text(message.text, style = MaterialTheme.typography.bodyLarge)
                        }
                        Row(
                            modifier = Modifier.align(Alignment.End),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(message.time, style = MaterialTheme.typography.labelSmall)
                            if (message.fromMe) {
                                Text(
                                    " ✓✓",
                                    color = if (message.isRead) Color(0xFF2196F3) else Color.Gray,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatImage(imageUrl: String) {
    var bitmap by remember(imageUrl) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var failed by remember(imageUrl) { mutableStateOf(false) }

    LaunchedEffect(imageUrl) {
        FirebaseStorage.getInstance().getReferenceFromUrl(imageUrl)
            .getBytes(10L * 1024L * 1024L)
            .addOnSuccessListener { bytes ->
                bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                failed = bitmap == null
            }
            .addOnFailureListener {
                failed = true
            }
    }

    val loadedBitmap = bitmap
    when {
        loadedBitmap != null -> Image(
            bitmap = loadedBitmap.asImageBitmap(),
            contentDescription = "Image message",
            contentScale = ContentScale.Crop,
            modifier = Modifier.width(220.dp).height(180.dp).clip(RoundedCornerShape(12.dp))
        )
        failed -> Text("Unable to load image", color = MaterialTheme.colorScheme.error)
        else -> CircularProgressIndicator(modifier = Modifier.size(32.dp))
    }
}

@Composable
private fun BoxAvatar(name: String) {
    androidx.compose.foundation.layout.Box(
        modifier = Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary),
        contentAlignment = Alignment.Center
    ) {
        Text(name.take(1).ifBlank { "?" }.uppercase())
    }
}
