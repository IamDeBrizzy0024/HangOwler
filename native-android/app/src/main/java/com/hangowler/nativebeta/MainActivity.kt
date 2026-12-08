package com.hangowler.nativebeta

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import org.json.JSONObject
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFF171326)
private val Purple = Color(0xFF6C4CE3)
private val Canvas = Color(0xFFF7F5FB)
private val Muted = Color(0xFF777184)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { HangOwlerNativeApp() }
    }
}

private enum class Destination(val label: String) {
    Chats("Chats"), Calls("Calls"), Contacts("Contacts"), Settings("Settings"), Profile("Profile")
}

@Composable
private fun HangOwlerNativeApp() {
    var selected by remember { mutableStateOf(Destination.Chats) }
    val api = remember { HangOwlerApi() }
    var account by remember { mutableStateOf<ApiResult?>(null) }
    var chats by remember { mutableStateOf<ApiResult?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val refresh: () -> Unit = {
        scope.launch {
            loading = true
            account = api.currentUser()
            chats = if (account?.isSuccess == true && account?.usernameRequired != true) api.conversations() else null
            loading = false
        }
    }
    LaunchedEffect(Unit) { refresh() }
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Purple,
            background = Canvas,
            surface = Color.White,
            onSurface = Ink
        )
    ) {
        Scaffold(
            containerColor = Canvas,
            bottomBar = {
                NavigationBar(containerColor = Color.White) {
                    Destination.entries.forEach { destination ->
                        val icon = when (destination) {
                            Destination.Chats -> Icons.Filled.Chat
                            Destination.Calls -> Icons.Filled.Call
                            Destination.Contacts -> Icons.Filled.Contacts
                            Destination.Settings -> Icons.Filled.Settings
                            Destination.Profile -> Icons.Filled.Person
                        }
                        NavigationBarItem(
                            selected = selected == destination,
                            onClick = { selected = destination },
                            icon = { Icon(icon, contentDescription = destination.label) },
                            label = { Text(destination.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Purple,
                                selectedTextColor = Purple,
                                indicatorColor = Purple.copy(alpha = 0.12f)
                            )
                        )
                    }
                }
            }
        ) { padding ->
            AnimatedContent(
                targetState = selected,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "native-tab-transition",
                modifier = Modifier.padding(padding)
            ) { page ->
                NativePage(page, account, chats, loading, refresh)
            }
        }
    }
}

@Composable
private fun NativePage(destination: Destination, account: ApiResult?, chats: ApiResult?, loading: Boolean, refresh: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Text("HangOwler", color = Purple, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(destination.label, color = Ink, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(18.dp))
        when (destination) {
            Destination.Chats -> {
                Text("Your conversations", color = Muted, fontSize = 14.sp)
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = refresh, enabled = !loading) { Text(if (loading) "Refreshing…" else "Refresh") }
                }
                when {
                    account == null -> NativeNotice("Loading account", "Connecting to HangOwler…")
                    account.isUnauthorized -> NativeNotice("Sign in required", "Your session is not active. Firebase sign-in still needs to be connected.")
                    !account.isSuccess -> NativeNotice("Account unavailable", account.errorMessage)
                    account.usernameRequired -> NativeNotice("Choose a username", "A unique username is required before chats and contacts can load.")
                    chats == null -> NativeNotice("Loading conversations", "Your account is connected.")
                    !chats.isSuccess -> NativeNotice("Chats unavailable", chats.errorMessage)
                    else -> ConversationList(chats)
                }
            }
            Destination.Calls -> NativeNotice("Calls", "Call history and calling will be connected only after the existing call API and media/signalling support have been verified.")
            Destination.Contacts -> NativeNotice("Contacts", "HangOwler contacts, invitations and group creation are the next native feature integration.")
            Destination.Settings -> NativeNotice("Settings", "Notification, privacy, appearance and update controls will be connected to their native Android services.")
            Destination.Profile -> {
                val user = account?.json?.optJSONObject("user")
                if (user != null) {
                    Text(user.optString("displayName", "HangOwler"), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text("@${user.optString("publicUsername", "username-pending")}", color = Purple)
                    Text(user.optString("bio", ""), color = Muted)
                    Text("Status: ${user.optString("status", "Online")}", color = Muted)
                } else NativeNotice("Profile", account?.errorMessage ?: "Loading account details…")
                TextButton(onClick = refresh, enabled = !loading) { Text("Refresh account") }
            }
        }
    }
}

@Composable
private fun NativeNotice(title: String, body: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = Color.White,
        shadowElevation = 1.dp
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(38.dp).background(Purple.copy(alpha = 0.12f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Chat, contentDescription = null, tint = Purple)
                }
                Spacer(Modifier.width(12.dp))
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            }
            Spacer(Modifier.height(12.dp))
            Text(body, fontSize = 14.sp, lineHeight = 21.sp, color = Muted)
        }
    }
}

@Composable
private fun ConversationList(result: ApiResult?) {
    val list = result?.json?.optJSONArray("conversations")
    if (list == null || list.length() == 0) {
        NativeNotice("No conversations yet", "Start a chat from Contacts. New conversations will appear here.")
    } else {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(list.length()) { index ->
                val item = list.optJSONObject(index)
                if (item != null) Surface(shape = RoundedCornerShape(18.dp), color = Color.White) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(item.optString("title", "Conversation"), fontWeight = FontWeight.SemiBold, color = Ink)
                        Text(item.optString("lastMessage", "No messages yet"), color = Muted, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}
