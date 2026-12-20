package com.ugachat.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

internal fun fcmTokenKey(token: String): String =
    Base64.encodeToString(
        token.toByteArray(Charsets.UTF_8),
        Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
    )

class ChatMessagingService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return
        FirebaseDatabase.getInstance().reference.child("fcmTokens").child(userId)
            .child(fcmTokenKey(token)).setValue(token)
            .addOnFailureListener { error ->
                Log.e(TAG, "Unable to update the device's notification token.", error)
            }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val userId = FirebaseAuth.getInstance().currentUser?.uid ?: return
        val data = message.data
        if (data["recipientId"] != userId) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val notificationManager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Messages", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val notificationBuilder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        val chatId = data["chatId"].orEmpty()
        val contentIntent = PendingIntent.getActivity(
            this,
            chatId.hashCode(),
            Intent(this, MainActivity::class.java).putExtra("chatId", chatId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        notificationManager.notify(
            chatId.hashCode(),
            notificationBuilder
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle(data["senderName"] ?: "New message")
                .setContentText(data["body"] ?: "You have a new message")
                .setContentIntent(contentIntent)
                .setAutoCancel(true)
                .build()
        )
    }

    companion object {
        private const val TAG = "ChatMessagingService"
        private const val CHANNEL_ID = "chat_messages"
    }
}
