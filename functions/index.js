const admin = require("firebase-admin");
const functions = require("firebase-functions/v1");

admin.initializeApp();

exports.notifyChatParticipants = functions.database
  .ref("/chats/{chatId}/messages/{messageId}")
  .onCreate(async (snapshot, context) => {
    const message = snapshot.val();
    if (!message || typeof message.senderId !== "string") return null;

    const database = admin.database();
    const participantsSnapshot = await database
      .ref(`/chats/${context.params.chatId}/participants`)
      .once("value");
    const recipientIds = Object.keys(participantsSnapshot.val() || {})
      .filter((userId) => userId !== message.senderId);
    if (recipientIds.length === 0) return null;

    const [senderSnapshot, ...tokenSnapshots] = await Promise.all([
      database.ref(`/users/${message.senderId}/displayName`).once("value"),
      ...recipientIds.map((userId) =>
        database.ref(`/fcmTokens/${userId}`).once("value")
      ),
    ]);
    const senderName = senderSnapshot.val() || "New message";
    const body = message.imageUrl
      ? "Photo"
      : String(message.text || "New message").slice(0, 180);
    const messaging = admin.messaging();

    await Promise.all(recipientIds.map(async (userId, index) => {
      const tokenSnapshot = tokenSnapshots[index];
      const registrations = Object.entries(tokenSnapshot.val() || {})
        .filter(([, token]) => typeof token === "string" && token.length > 0);
      if (registrations.length === 0) return;

      const response = await messaging.sendEachForMulticast({
        tokens: registrations.map(([, token]) => token),
        data: {
          type: "message",
          chatId: context.params.chatId,
          recipientId: userId,
          senderName: String(senderName),
          body,
        },
        android: { priority: "high" },
      });

      const staleTokenRemovals = response.responses.flatMap((result, tokenIndex) => {
        const code = result.error && result.error.code;
        if (result.success || ![
          "messaging/invalid-registration-token",
          "messaging/registration-token-not-registered",
        ].includes(code)) {
          return [];
        }

        const tokenKey = registrations[tokenIndex][0];
        return [database.ref(`/fcmTokens/${userId}/${tokenKey}`).remove()];
      });
      await Promise.all(staleTokenRemovals);
    }));

    return null;
  });
