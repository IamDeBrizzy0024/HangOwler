package com.hangowler.nativebeta

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject

private val OwlPurple = Color(0xFF6847D8)
private val OwlDeepPurple = Color(0xFF39236F)
private val OwlCanvas = Color(0xFFF7F5FC)
private val OwlInk = Color(0xFF211B32)
private val OwlMuted = Color(0xFF777184)
private val OwlLine = Color(0xFFECE8F4)
private val OwlLilac = Color(0xFFF0ECFC)
private val OwlGreen = Color(0xFF299B70)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(247, 245, 252)
        window.navigationBarColor = android.graphics.Color.rgb(255, 255, 255)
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
    var loadError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    val refresh: () -> Unit = {
        scope.launch {
            loading = true
            loadError = null
            try {
                account = api.currentUser()
                chats = if (account?.isSuccess == true && account?.usernameRequired != true) {
                    api.conversations()
                } else null
                if (account?.isSuccess == true && chats?.isSuccess == false) {
                    loadError = chats?.errorMessage
                }
            } catch (error: Exception) {
                loadError = error.message ?: "Something went wrong. Please try again."
            } finally {
                loading = false
            }
        }
    }

    LaunchedEffect(Unit) { refresh() }

    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = OwlPurple,
            onPrimary = Color.White,
            secondary = OwlDeepPurple,
            background = OwlCanvas,
            surface = Color.White,
            onSurface = OwlInk,
            outline = OwlLine
        )
    ) {
        Scaffold(
            containerColor = OwlCanvas,
            bottomBar = {
                NavigationBar(
                    containerColor = Color.White,
                    tonalElevation = 0.dp,
                    windowInsets = NavigationBarDefaults.windowInsets
                ) {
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
                            label = { Text(destination.label, fontSize = 11.sp, fontWeight = if (selected == destination) FontWeight.SemiBold else FontWeight.Medium) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = OwlPurple,
                                selectedTextColor = OwlPurple,
                                unselectedIconColor = OwlMuted,
                                unselectedTextColor = OwlMuted,
                                indicatorColor = OwlLilac
                            )
                        )
                    }
                }
            }
        ) { padding ->
            AnimatedContent(
                targetState = selected,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "hangowler-page-transition",
                modifier = Modifier.padding(padding)
            ) { page ->
                NativePage(
                    destination = page,
                    account = account,
                    chats = chats,
                    loading = loading,
                    loadError = loadError,
                    refresh = refresh
                )
            }
        }
    }
}

@Composable
private fun NativePage(
    destination: Destination,
    account: ApiResult?,
    chats: ApiResult?,
    loading: Boolean,
    loadError: String?,
    refresh: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OwlCanvas)
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(34.dp).clip(RoundedCornerShape(12.dp)).background(OwlDeepPurple),
                    contentAlignment = Alignment.Center
                ) {
                    Text("H", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("HANGOWLER", color = OwlDeepPurple, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.5.sp)
                    Text("Stay close. Hang together.", color = OwlMuted, fontSize = 11.sp)
                }
                if (destination == Destination.Chats) {
                    Surface(shape = CircleShape, color = Color.White, border = androidx.compose.foundation.BorderStroke(1.dp, OwlLine)) {
                        TextButton(onClick = refresh, enabled = !loading, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp)) {
                            Text(if (loading) "Syncing…" else "Refresh", color = OwlPurple, fontSize = 12.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(23.dp))
            Text(destination.label, color = OwlInk, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.7).sp)
            Text(
                when (destination) {
                    Destination.Chats -> "Your conversations, all in one place"
                    Destination.Calls -> "Your calls and recent activity"
                    Destination.Contacts -> "Find people and start connecting"
                    Destination.Settings -> "Make HangOwler feel like yours"
                    Destination.Profile -> "Your identity on HangOwler"
                },
                color = OwlMuted,
                fontSize = 13.sp
            )
        }

        when (destination) {
            Destination.Chats -> {
                when {
                    account == null && loading -> LoadingPanel("Getting things ready", "Connecting securely to your account…")
                    account == null -> ErrorPanel("Couldn’t load your account", loadError ?: "Check your connection and try again.", refresh)
                    account.isUnauthorized -> EmptyPanel("You’re signed out", "Sign-in needs to be connected in this native beta before your conversations can appear.")
                    !account.isSuccess -> ErrorPanel("Account unavailable", account.errorMessage, refresh)
                    account.usernameRequired -> EmptyPanel("One last step", "Choose your unique HangOwler username before opening your chats.")
                    chats == null && loading -> LoadingPanel("Loading conversations", "Your account is connected. Getting your chats…")
                    chats == null -> ErrorPanel("Chats aren’t ready", loadError ?: "We couldn’t retrieve your conversations.", refresh)
                    !chats.isSuccess -> ErrorPanel("Chats unavailable", chats.errorMessage, refresh)
                    else -> ConversationList(chats)
                }
            }
            Destination.Calls -> EmptyPanel("Your call space", "Call history will appear here when native call history is connected and verified.")
            Destination.Contacts -> EmptyPanel("Your people, together", "Contact discovery, HangOwler-user matching and invitations are being integrated with the native contacts experience.")
            Destination.Settings -> EmptyPanel("Your HangOwler settings", "Notification sounds, owl-hoots, privacy, appearance and app-update controls will be added here as their Android integrations are implemented.")
            Destination.Profile -> ProfilePanel(account, refresh, loading)
        }
    }
}

@Composable
private fun ConversationList(result: ApiResult?) {
    val list = result?.json?.optJSONArray("conversations")
    if (list == null || list.length() == 0) {
        EmptyPanel("It’s quiet in here", "Your conversations will show up here. Find someone in Contacts to start a chat.")
        return
    }
    val conversations = remember(result?.raw) {
        (0 until list.length()).mapNotNull { index -> list.optJSONObject(index) }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text("RECENT", color = OwlMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp, modifier = Modifier.padding(start = 4.dp, bottom = 3.dp))
        }
        items(conversations) { item -> ConversationRow(item) }
    }
}

@Composable
private fun ConversationRow(item: JSONObject) {
    val title = item.optString("title").ifBlank { "Conversation" }
    val preview = item.optString("last_message").ifBlank { "No messages yet" }
    val isGroup = item.optBoolean("is_group", false)
    Surface(
        color = Color.White,
        shape = RoundedCornerShape(20.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, OwlLine),
        tonalElevation = 0.dp
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(OwlLilac),
                contentAlignment = Alignment.Center
            ) {
                Text(title.take(1).uppercase(), color = OwlPurple, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = OwlInk, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                    if (isGroup) {
                        Spacer(Modifier.width(6.dp))
                        Text("GROUP", color = OwlPurple, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(preview, color = OwlMuted, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ProfilePanel(account: ApiResult?, refresh: () -> Unit, loading: Boolean) {
    val user = account?.json?.optJSONObject("user")
    if (user == null) {
        if (account == null && loading) LoadingPanel("Loading your profile", "Fetching your account details…")
        else ErrorPanel("Profile unavailable", account?.errorMessage ?: "Sign in to view your profile.", refresh)
        return
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(color = Color.White, shape = RoundedCornerShape(24.dp), border = androidx.compose.foundation.BorderStroke(1.dp, OwlLine)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(82.dp).clip(CircleShape).background(OwlLilac), contentAlignment = Alignment.Center) {
                    Text(user.optString("displayName", "H").take(1).uppercase(), color = OwlPurple, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(12.dp))
                Text(user.optString("displayName", "HangOwler member"), color = OwlInk, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Text("@${user.optString("publicUsername", "username-pending")}", color = OwlPurple, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                if (user.optString("bio").isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(user.optString("bio"), color = OwlMuted, fontSize = 13.sp)
                }
            }
        }
        Surface(color = Color.White, shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, OwlLine)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(OwlGreen))
                Spacer(Modifier.width(10.dp))
                Text("Presence", color = OwlInk, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(user.optString("status", "Online"), color = OwlMuted, fontSize = 13.sp)
            }
        }
        TextButton(onClick = refresh, enabled = !loading, modifier = Modifier.align(Alignment.End)) {
            Text(if (loading) "Refreshing…" else "Refresh profile", color = OwlPurple)
        }
    }
}

@Composable
private fun LoadingPanel(title: String, body: String) {
    StatePanel(title, body, loading = true)
}

@Composable
private fun EmptyPanel(title: String, body: String) {
    StatePanel(title, body)
}

@Composable
private fun ErrorPanel(title: String, body: String, retry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        StatePanel(title, body, error = true)
        OutlinedButton(onClick = retry, modifier = Modifier.align(Alignment.End), shape = RoundedCornerShape(14.dp)) {
            Text("Try again", color = OwlPurple)
        }
    }
}

@Composable
private fun StatePanel(title: String, body: String, loading: Boolean = false, error: Boolean = false) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
        color = Color.White,
        shape = RoundedCornerShape(24.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, OwlLine)
    ) {
        Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(54.dp).clip(RoundedCornerShape(18.dp)).background(if (error) Color(0xFFFFF0EF) else OwlLilac), contentAlignment = Alignment.Center) {
                if (loading) {
                    CircularProgressIndicator(modifier = Modifier.size(25.dp), strokeWidth = 2.5.dp, color = OwlPurple)
                } else {
                    Text(if (error) "!" else "H", color = if (error) Color(0xFFB94B43) else OwlPurple, fontSize = 23.sp, fontWeight = FontWeight.Black)
                }
            }
            Spacer(Modifier.height(15.dp))
            Text(title, color = OwlInk, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(7.dp))
            Text(body, color = OwlMuted, fontSize = 13.sp, lineHeight = 20.sp)
        }
    }
}
