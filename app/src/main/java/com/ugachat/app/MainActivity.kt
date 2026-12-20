package com.ugachat.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

private val UgaGreen = Color(0xFF075E54)
private val UgaLightGreen = Color(0xFFDCF8C6)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            UgaChatTheme {
                UgaChatApp(initialChatId = intent.getStringExtra("chatId"))
            }
        }
    }
}

@Composable
private fun UgaChatApp(chatViewModel: ChatViewModel = viewModel(), initialChatId: String? = null) {
    val navController = rememberNavController()
    val startDestination = remember(chatViewModel) {
        if (chatViewModel.isAuthenticated.value) "chats" else "auth"
    }

    NavHost(navController = navController, startDestination = startDestination) {
        composable("auth") {
            AuthScreen(chatViewModel) {
                navController.navigate("chats") {
                    popUpTo("auth") { inclusive = true }
                }
            }
        }
        composable("chats") {
            ChatListScreen(
                viewModel = chatViewModel,
                onChatSelected = { chatId -> navController.navigate("chat/$chatId") },
                onOpenProfile = { navController.navigate("profile") },
                onStartChat = { chatId -> navController.navigate("chat/$chatId") }
            )
        }
        composable(
            route = "chat/{chatId}",
            arguments = listOf(navArgument("chatId") { type = NavType.StringType })
        ) { entry ->
            val chatId = entry.arguments?.getString("chatId").orEmpty()
            ChatScreen(
                chatId = chatId,
                viewModel = chatViewModel,
                onBack = { navController.popBackStack() }
            )
        }
        composable("profile") {
            ProfileScreen(
                viewModel = chatViewModel,
                onBack = { navController.popBackStack() },
                onLogout = {
                    chatViewModel.logout()
                    navController.navigate("auth") {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }
    }

    LaunchedEffect(initialChatId) {
        if (initialChatId != null && chatViewModel.isAuthenticated.value) {
            navController.navigate("chat/$initialChatId")
        }
    }
}

@Composable
private fun UgaChatTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = UgaGreen,
            onPrimary = Color.White,
            secondary = UgaLightGreen,
            background = Color(0xFFF7F8F8),
            surface = Color.White
        ),
        content = content
    )
}
