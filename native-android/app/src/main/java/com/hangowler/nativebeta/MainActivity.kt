private fun ContactsPanel(
    api: HangOwlerApi,
    signedIn: Boolean,
    openConversation: (String, String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<ApiResult?>(null) }
    var searching by remember { mutableStateOf(false) }
    var creatingGroup by remember { mutableStateOf(false) }
    var groupTitle by remember { mutableStateOf("") }
    var createdGroupId by remember { mutableStateOf<String?>(null) }
    var inviteUsername by remember { mutableStateOf("") }
    var actionError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val contactsContext = LocalContext.current
    var contactsMode by remember { mutableStateOf(false) }
    // Ignore late search/contact responses after the user changes the query or starts a new lookup.
    var requestGeneration by remember { mutableIntStateOf(0) }

    // Consent-first contact discovery: the email addresses in the person's address book are only
    // read after they tap the button and grant READ_CONTACTS, and are sent solely to find matches.
    val syncContacts: () -> Unit = {
        val generation = ++requestGeneration
        scope.launch {
            searching = true
            actionError = null
            contactsMode = true
            try {
                val emails = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { readDeviceEmails(contactsContext) }
                val merged = org.json.JSONArray()
                var failure: ApiResult? = null
                val seen = HashSet<String>()
                for (chunk in emails.chunked(100)) {
                    if (generation != requestGeneration) return@launch
                    val response = api.matchContacts(chunk)
                    if (generation != requestGeneration) return@launch
                    if (!response.isSuccess) { failure = response; break }
                    val users = response.json?.optJSONArray("users") ?: continue
                    for (i in 0 until users.length()) {
                        val match = users.optJSONObject(i) ?: continue
                        if (seen.add(match.optString("id"))) merged.put(match)
                    }
                }
                if (generation == requestGeneration) {
                    result = failure ?: ApiResult(200, merged.toString(), JSONObject().put("users", merged))
                }
            } catch (failure: Exception) {
                if (generation == requestGeneration) actionError = localizedExceptionError(failure, activeAppLanguage)
            } finally {
                if (generation == requestGeneration) searching = false
            }
        }
    }
    val contactsPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) syncContacts()
        else actionError = appText("Contacts permission was declined. Nothing was read or uploaded.", activeAppLanguage)
    }
    val findFromContacts: () -> Unit = {
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            contactsContext, android.Manifest.permission.READ_CONTACTS
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) syncContacts() else contactsPermission.launch(android.Manifest.permission.READ_CONTACTS)
    }
    val inviteFriends: () -> Unit = {
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, appText("Join me on HangOwler! Find me by my username and let's chat.", activeAppLanguage))
        }
        runCatching { contactsContext.startActivity(android.content.Intent.createChooser(send, appText("Invite friends", activeAppLanguage))) }
    }

    val search: () -> Unit = {
        val searchTerm = query.trim()
        if (searchTerm.length >= 2) {
            val generation = ++requestGeneration
            scope.launch {
                searching = true
                actionError = null
                contactsMode = false
                try {
                    val response = api.searchUsers(searchTerm)
                    if (generation == requestGeneration) result = response
                } catch (failure: Exception) {
                    if (generation == requestGeneration) actionError = localizedExceptionError(failure, activeAppLanguage)
                } finally {
                    if (generation == requestGeneration) searching = false
                }
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = LocalOwlPalette.current.surface,
            shape = RoundedCornerShape(24.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line)
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(appText(appText("Find someone new", activeAppLanguage), activeAppLanguage), color = LocalOwlPalette.current.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(appText(appText("Search using their public HangOwler username.", activeAppLanguage), activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = {
                            query = it
                            requestGeneration += 1
                            searching = false
                            result = null
                            actionError = null
                            contactsMode = false
                        },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = RoundedCornerShape(17.dp),
                        placeholder = { Text(appText(appText("@username", activeAppLanguage), activeAppLanguage), fontSize = 13.sp) },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = LocalOwlPalette.current.muted) }
                    )
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton(
                        onClick = search,
                        enabled = signedIn && query.trim().length >= 2 && !searching,
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 15.dp, vertical = 15.dp)
                    ) {
                        if (searching) CircularProgressIndicator(Modifier.size(17.dp), strokeWidth = 2.dp)
                        else Text(appText(appText("Find", activeAppLanguage), activeAppLanguage), fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = LocalOwlPalette.current.surfaceAlt,
            shape = RoundedCornerShape(50.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line)
        ) {
            Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(false, true).forEach { phoneContacts ->
                    val selectedMode = contactsMode == phoneContacts
                    Box(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(50.dp))
                            .background(if (selectedMode) LocalOwlPalette.current.primary else Color.Transparent)
                            .clickable(enabled = signedIn && !searching) {
                                if (phoneContacts) findFromContacts() else {
                                    requestGeneration += 1
                                    contactsMode = false
                                    result = null
                                    actionError = null
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            appText(if (phoneContacts) "Phone contacts" else "HangOwler users", activeAppLanguage),
                            color = if (selectedMode) Color.White else LocalOwlPalette.current.muted,
                            fontSize = 12.sp,
                            fontWeight = if (selectedMode) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = LocalOwlPalette.current.surfaceAlt,
            shape = RoundedCornerShape(20.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line)
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(appText("HangOwler checks the email addresses in your contacts for matching accounts and doesn't store them. You choose whether to allow access.", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = findFromContacts,
                        enabled = signedIn && !searching,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) { Text(appText("Find friends from your contacts", activeAppLanguage), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
                    OutlinedButton(
                        onClick = inviteFriends,
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = RoundedCornerShape(16.dp)
                    ) { Text(appText("Invite friends", activeAppLanguage), fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
        Button(
            onClick = { creatingGroup = true; createdGroupId = null; inviteUsername = ""; groupTitle = ""; actionError = null },
            enabled = signedIn && !busy,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(18.dp),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 13.dp)
        ) {
            Icon(Icons.Filled.GroupAdd, contentDescription = null)
            Spacer(Modifier.width(9.dp))
            Text(appText(appText("Create a group", activeAppLanguage), activeAppLanguage), fontWeight = FontWeight.SemiBold)
        }
        if (!signedIn) {
            Spacer(Modifier.height(12.dp))
            EmptyPanel(appText(appText("Sign in to find people", activeAppLanguage), activeAppLanguage), appText(appText("Your contacts and HangOwler user search will appear after you sign in.", activeAppLanguage), activeAppLanguage))
        } else if (result == null) {
            Spacer(Modifier.height(22.dp))
            EmptyPanel(appText(appText("Find your people", activeAppLanguage), activeAppLanguage), appText(appText("Search by a public HangOwler username. Email addresses are never used as public usernames.", activeAppLanguage), activeAppLanguage))
        } else if (result?.isSuccess != true) {
            ErrorPanel(appText(appText("Search failed", activeAppLanguage), activeAppLanguage), localizedApiError(result, activeAppLanguage) ?: appText(appText("Try again.", activeAppLanguage), activeAppLanguage), if (contactsMode) syncContacts else search)
        } else {
            val array = result?.json?.optJSONArray("users")
                ?: result?.json?.optJSONArray("results")
            if (array == null || array.length() == 0) {
                Spacer(Modifier.height(20.dp))
                if (contactsMode) EmptyPanel(appText("No contacts on HangOwler yet", activeAppLanguage), appText("None of your contacts have a discoverable HangOwler account yet. Invite them to join.", activeAppLanguage))
                else EmptyPanel(appText(appText("No users found", activeAppLanguage), activeAppLanguage), appText(appText("Try another username. Only discoverable HangOwler accounts appear here.", activeAppLanguage), activeAppLanguage))
            } else {
                val users = remember(result?.raw) { (0 until array.length()).mapNotNull { array.optJSONObject(it) } }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    item {
                        Text(appText(appText("HANGOWLER USERS", activeAppLanguage), activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp,
                            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp))
                    }
                    items(users) { user ->
                        val username = user.optString("username")
                        val displayName = user.optString("displayName").ifBlank { username.ifBlank { "HangOwler user" } }
                        val userId = user.optString("id")
                        var userMenuExpanded by remember(userId) { mutableStateOf(false) }
                        Surface(color = LocalOwlPalette.current.surface, shape = RoundedCornerShape(18.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line)) {
                            Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(44.dp).clip(CircleShape).background(LocalOwlPalette.current.lilac), contentAlignment = Alignment.Center) {
                                    Text(displayName.take(1).uppercase(), color = LocalOwlPalette.current.primary, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.width(11.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(displayName, color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text("@$username", color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                                }
                                IconButton(enabled = !busy && username.isNotBlank(), onClick = {
                                    scope.launch {
                                        busy = true
                                        actionError = null
                                        try {
                                            val created = api.createConversation(username, false)
                                            if (created.isSuccess) {
                                                val conversation = created.json?.optJSONObject("conversation")
                                                val id = conversation?.optString("id").orEmpty()
                                                if (id.isNotBlank()) openConversation(id, displayName)
                                                else actionError = appText("Chat created, but its conversation ID was missing.", activeAppLanguage)
                                            } else actionError = localizedApiError(created, activeAppLanguage)
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (failure: Exception) {
                                            actionError = localizedExceptionError(failure, activeAppLanguage)
                                                ?: appText("Check your connection and try again.", activeAppLanguage)
                                        } finally {
                                            busy = false
                                        }
                                    }
                                }) { Icon(Icons.Filled.Chat, contentDescription = appText(appText("Message contact", activeAppLanguage), activeAppLanguage) + " $displayName", tint = LocalOwlPalette.current.primary) }
                                Box {
                                    IconButton(onClick = { userMenuExpanded = true }) {
                                        Icon(Icons.Filled.MoreVert, contentDescription = appText(appText("More contact actions", activeAppLanguage), activeAppLanguage) + " $displayName", tint = LocalOwlPalette.current.muted)
                                    }
                                    DropdownMenu(
                                        expanded = userMenuExpanded,
                                        onDismissRequest = { userMenuExpanded = false },
                                        shape = RoundedCornerShape(20.dp),
                                        containerColor = LocalOwlPalette.current.surface
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(appText(appText("Block user", activeAppLanguage), activeAppLanguage), color = MaterialTheme.colorScheme.error) },
                                            onClick = {
                                                userMenuExpanded = false
                                                scope.launch {
                                                    busy = true
                                                    actionError = null
                                                    try {
                                                        val blocked = api.blockUser(userId)
                                                        if (blocked.isSuccess) {
                                                            if (contactsMode) syncContacts() else result = api.searchUsers(query.trim())
                                                        } else actionError = localizedApiError(blocked, activeAppLanguage)
                                                    } catch (cancelled: CancellationException) {
                                                        throw cancelled
                                                    } catch (failure: Exception) {
                                                        actionError = localizedExceptionError(failure, activeAppLanguage)
                                                            ?: appText("Check your connection and try again.", activeAppLanguage)
                                                    } finally {
                                                        busy = false
                                                    }
                                                }
                                            },
                                            enabled = userId.isNotBlank() && !busy
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        actionError?.let { Text(it, color = LocalOwlPalette.current.danger, fontSize = 12.sp, modifier = Modifier.padding(vertical = 8.dp)) }
    }

    if (creatingGroup) {
        AlertDialog(
            onDismissRequest = { if (!busy) creatingGroup = false },
            title = { Text(if (createdGroupId == null) appText(appText("Create a group", activeAppLanguage), activeAppLanguage) else appText(appText("Invite group members", activeAppLanguage), activeAppLanguage), color = LocalOwlPalette.current.ink, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (createdGroupId == null) {
                        Text(appText(appText("Choose a group name. You can invite members next. Groups support up to 250 participants.", activeAppLanguage), activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 13.sp)
                        OutlinedTextField(value = groupTitle, onValueChange = { groupTitle = it.take(60); actionError = null },
                            singleLine = true, label = { Text(appText(appText("Group name", activeAppLanguage), activeAppLanguage)) },
                            supportingText = { Text("${groupTitle.length}/60", color = LocalOwlPalette.current.muted) },
                            shape = RoundedCornerShape(14.dp))
                    } else {
                        Text(appText(appText("Invite people by their public HangOwler username. You can add more members later, up to 250 participants.", activeAppLanguage), activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 13.sp)
                        OutlinedTextField(
                            value = inviteUsername,
                            onValueChange = { inviteUsername = it.trim().removePrefix("@").take(24); actionError = null },
                            singleLine = true,
                            label = { Text(appText(appText("Member username", activeAppLanguage), activeAppLanguage)) },
                            leadingIcon = { Text(appText(appText("@", activeAppLanguage), activeAppLanguage), color = LocalOwlPalette.current.primary, fontWeight = FontWeight.Bold) },
                            shape = RoundedCornerShape(14.dp)
                        )
                        Text(appText(appText("You can also finish now and invite members later.", activeAppLanguage), activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                    }
                    actionError?.let {
                        Text(it, color = LocalOwlPalette.current.danger, fontSize = 12.sp, lineHeight = 17.sp)
                    }
                }
            },
            confirmButton = {
                if (createdGroupId == null) {
                    TextButton(enabled = groupTitle.trim().isNotEmpty() && !busy, onClick = {
                        scope.launch {
                            busy = true
                             actionError = null
                             try {
                                 val created = api.createConversation(groupTitle.trim(), true)
                                 if (created.isSuccess) {
                                     val conversation = created.json?.optJSONObject("conversation")
                                     val id = conversation?.optString("id").orEmpty()
                                     if (id.isNotBlank()) createdGroupId = id
                                     else actionError = appText(appText("Group created, but its ID was missing.", activeAppLanguage), activeAppLanguage)
                                 } else actionError = localizedApiError(created, activeAppLanguage)
                             } catch (failure: Exception) {
                                 actionError = localizedExceptionError(failure, activeAppLanguage)
                             } finally { busy = false }
                        }
                    }) { Text(if (busy) appText(appText("Creating…", activeAppLanguage), activeAppLanguage) else appText(appText("Create group", activeAppLanguage), activeAppLanguage), color = LocalOwlPalette.current.primary) }
                } else {
                    TextButton(enabled = inviteUsername.matches(Regex("^[A-Za-z0-9_]{3,24}$")) && !busy, onClick = {
                        scope.launch {
                            busy = true
                             actionError = null
                             try {
                                 val invited = api.inviteToGroup(createdGroupId!!, inviteUsername.trim())
                                 if (invited.isSuccess) inviteUsername = ""
                                 else actionError = localizedApiError(invited, activeAppLanguage)
                             } catch (failure: Exception) {
                                 actionError = localizedExceptionError(failure, activeAppLanguage)
                             } finally { busy = false }
                        }
                    }) { Text(if (busy) appText("Inviting…", activeAppLanguage) else appText("Invite", activeAppLanguage), color = LocalOwlPalette.current.primary) }
                    TextButton(enabled = !busy, onClick = {
                        val id = createdGroupId!!
                        creatingGroup = false
                        openConversation(id, groupTitle.trim())
                    }) { Text(appText(appText("Done", activeAppLanguage), activeAppLanguage), color = LocalOwlPalette.current.primary) }
                }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = {
                if (createdGroupId != null) {
                    val id = createdGroupId!!
                    creatingGroup = false
                    openConversation(id, groupTitle.trim())
                } else creatingGroup = false
            }) { Text(if (createdGroupId == null) "Cancel" else appText(appText("Finish later", activeAppLanguage), activeAppLanguage), color = LocalOwlPalette.current.muted) } }
        )
    }
}