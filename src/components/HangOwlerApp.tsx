import React, { useEffect, useMemo, useRef, useState } from "react";
import {
  type AppPreferences,
  type Conversation,
  loadHangOwlerState,
  saveHangOwlerState,
  type UserProfileData,
} from "./hangowlerStore";

type TabKey = "chats" | "calls" | "contacts" | "settings" | "profile";
type FilterType = "all" | "private" | "group";
type SettingsSubView = "menu" | "preferences" | "support";

const EMOJIS = ["😀", "😂", "🔥", "❤️", "👍", "🎮", "😍", "🥳", "😭", "🙏", "💯", "✨", "👏", "🤔", "😎", "🎉"];

export function HangOwlerApp() {
  const initial = useMemo(() => loadHangOwlerState(), []);

  const [conversations, setConversations] = useState<Conversation[]>(
    initial.conversations
  );
  const [preferences, setPreferences] = useState<AppPreferences>(
    initial.preferences
  );
  const [profile, setProfile] = useState<UserProfileData>(initial.profile);

  const [activeTab, setActiveTab] = useState<TabKey>("chats");
  const [activeChatId, setActiveChatId] = useState<string | null>(null);
  const [filterType, setFilterType] = useState<FilterType>("all");
  const [searchTerm, setSearchTerm] = useState("");

  const [creatingChat, setCreatingChat] = useState(false);
  const [newChatName, setNewChatName] = useState("");
  const [newChatIsGroup, setNewChatIsGroup] = useState(false);

  const [draftText, setDraftText] = useState("");
  const [menuOpen, setMenuOpen] = useState(false);
  const [emojiOpen, setEmojiOpen] = useState(false);
  const [attachedFile, setAttachedFile] = useState<File | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const [contactStatusMsg, setContactStatusMsg] = useState(
    "Tap below to request contact access."
  );
  const [settingsView, setSettingsView] = useState<SettingsSubView>("menu");
  const [editingProfile, setEditingProfile] = useState(false);
  const [nameDraft, setNameDraft] = useState(initial.profile.displayName);
  const [bioDraft, setBioDraft] = useState(initial.profile.bio ?? "");
  const [profileBio, setProfileBio] = useState(initial.profile.bio ?? "");
  const [supportMessage, setSupportMessage] = useState("");

  useEffect(() => {
    saveHangOwlerState({ conversations, preferences, profile });
  }, [conversations, preferences, profile]);

  // Back button / history handler: closes open chat or steps back from settings subviews; NEVER signs out
  useEffect(() => {
    function handlePopState() {
      setMenuOpen(false);
      setEmojiOpen(false);
      setActiveChatId((current) => (current ? null : current));
      setCreatingChat(false);
      setSettingsView((current) => (current !== "menu" ? "menu" : current));
    }

    window.addEventListener("popstate", handlePopState);
    return () => window.removeEventListener("popstate", handlePopState);
  }, []);

  const activeConversation = useMemo(
    () => conversations.find((c) => c.id === activeChatId) ?? null,
    [conversations, activeChatId]
  );

  const filteredConversations = useMemo(() => {
    const query = searchTerm.trim().toLocaleLowerCase();
    return conversations.filter((conversation) => {
      const matchesType =
        filterType === "all" ||
        (filterType === "group" ? conversation.isGroup : !conversation.isGroup);
      const matchesSearch =
        !query ||
        conversation.title.toLocaleLowerCase().includes(query) ||
        conversation.lastMessage.toLocaleLowerCase().includes(query);
      return matchesType && matchesSearch;
    });
  }, [conversations, filterType, searchTerm]);

  function openConversation(id: string) {
    window.history.pushState({ chatId: id }, "", `#chat-${id}`);
    setMenuOpen(false);
    setEmojiOpen(false);
    setAttachedFile(null);
    setActiveChatId(id);
  }

  function closeConversation() {
    setMenuOpen(false);
    setEmojiOpen(false);
    setAttachedFile(null);
    setActiveChatId(null);
    if (window.location.hash.startsWith("#chat-")) {
      window.history.replaceState({}, "", window.location.pathname + window.location.search);
    }
  }

  function handleCreateConversation(e: React.FormEvent) {
    e.preventDefault();
    const cleaned = newChatName.trim();
    if (!cleaned) return;

    const newConv: Conversation = {
      id: `conv-${Date.now()}`,
      title: cleaned,
      isGroup: newChatIsGroup,
      lastMessage: "Conversation started",
      messages: [],
    };

    setConversations((prev) => [newConv, ...prev]);
    setNewChatName("");
    setNewChatIsGroup(false);
    setCreatingChat(false);
    openConversation(newConv.id);
  }

  async function handleSendMessage(e: React.FormEvent) {
    e.preventDefault();
    if (!activeConversation) return;

    const trimmed = draftText.trim();
    if (!trimmed && !attachedFile) return;
    if (attachedFile && attachedFile.size > 3 * 1024 * 1024) {
      window.alert("Please choose a file smaller than 3 MB for now.");
      return;
    }

    let attachmentDataUrl: string | undefined;
    if (attachedFile) {
      try {
        attachmentDataUrl = await new Promise<string>((resolve, reject) => {
          const reader = new FileReader();
          reader.onload = () => typeof reader.result === "string" ? resolve(reader.result) : reject(new Error("Could not read file"));
          reader.onerror = () => reject(new Error("Could not read file"));
          reader.readAsDataURL(attachedFile);
        });
      } catch {
        window.alert("This file could not be opened. Please try another file.");
        return;
      }
    }

    const nowTime = new Date().toLocaleTimeString([], {
      hour: "2-digit",
      minute: "2-digit",
    });
    const newMsg = {
      id: `msg-${Date.now()}`,
      sender: "me" as const,
      text: trimmed,
      timestamp: nowTime,
      attachmentName: attachedFile?.name,
      attachmentDataUrl,
    };
    const previewText = trimmed || (attachedFile ? `Attachment: ${attachedFile.name}` : "");
    setConversations((prev) =>
      prev.map((conv) =>
        conv.id === activeConversation.id
          ? { ...conv, lastMessage: previewText, messages: [...conv.messages, newMsg] }
          : conv
      )
    );
    setDraftText("");
    setAttachedFile(null);
    setEmojiOpen(false);
    if (fileInputRef.current) fileInputRef.current.value = "";
  }

  function handleClearMessages(conversationId: string) {
    if (!window.confirm("Clear all messages in this conversation?")) return;
    setConversations((prev) =>
      prev.map((conv) =>
        conv.id === conversationId
          ? { ...conv, lastMessage: "No messages yet", messages: [] }
          : conv
      )
    );
    setMenuOpen(false);
  }

  function handleDeleteConversation(conversationId: string) {
    if (!window.confirm("Delete this conversation and its messages from this device?")) return;
    setConversations((prev) => prev.filter((conv) => conv.id !== conversationId));
    setMenuOpen(false);
    closeConversation();
  }

  async function handleRequestContactsPermission() {
    const navContacts = (
      navigator as Navigator & {
        contacts?: {
          select?: (
            props: string[],
            opts: { multiple: boolean }
          ) => Promise<Array<{ name?: string[] }>>;
        };
      }
    ).contacts;

    if (!navContacts?.select) {
      setContactStatusMsg(
        "Phone contacts permission is not available in this web view. In a Capacitor mobile build, connect a native Contacts plugin to read device contacts."
      );
      return;
    }

    try {
      const selected = await navContacts.select(["name", "tel"], {
        multiple: true,
      });
      setContactStatusMsg(
        `Contacts permission granted (${selected.length} contact${
          selected.length === 1 ? "" : "s"
        } loaded).`
      );
    } catch {
      setContactStatusMsg("Contacts permission was denied or cancelled.");
    }
  }

  function handleExplicitSignOut() {
    setActiveChatId(null);
    setProfile((prev) => ({ ...prev, isAuthenticated: false }));
  }

  function handleSignBackIn() {
    setProfile((prev) => ({ ...prev, isAuthenticated: true }));
    setActiveTab("chats");
  }

  if (!profile.isAuthenticated) {
    return (
      <div className="hangowler-signed-out">
        <h2>Signed out of HangOwler</h2>
        <p>You signed out intentionally. Back button presses will not log you out.</p>
        <button type="button" onClick={handleSignBackIn}>
          Sign back in as @{profile.username}
        </button>
      </div>
    );
  }

  if (activeConversation) {
    const headerLabel =
      activeConversation.title.trim() ||
      (activeConversation.isGroup ? "Group Chat" : "Chat");

    return (
      <div className="hangowler-chat-room">
        <header className="chat-room-header">
          <button type="button" onClick={closeConversation}>
            Back
          </button>
          <h2>{headerLabel}</h2>
          <div className="chat-room-menu">
            <button
              type="button"
              aria-label="Conversation options"
              aria-expanded={menuOpen}
              onClick={() => setMenuOpen((prev) => !prev)}
            >
              ⋮
            </button>
            {menuOpen && (
              <div className="chat-dropdown" role="menu">
                <button
                  type="button"
                  role="menuitem"
                  onClick={() => handleClearMessages(activeConversation.id)}
                >
                  Clear messages
                </button>
                <button
                  type="button"
                  role="menuitem"
                  onClick={() => handleDeleteConversation(activeConversation.id)}
                >
                  Delete conversation
                </button>
                <button
                  type="button"
                  role="menuitem"
                  onClick={() => setMenuOpen(false)}
                >
                  Close menu
                </button>
              </div>
            )}
          </div>
        </header>

        <div className="chat-room-messages">
          {activeConversation.messages.map((msg) => (
            <div key={msg.id} className={`bubble bubble-${msg.sender}`}>
              {msg.text && <p>{msg.text}</p>}
              {msg.attachmentName && (
                <div className="message-attachment">
                  <small>Attachment: {msg.attachmentName}</small>
                  {msg.attachmentDataUrl && (
                    <a href={msg.attachmentDataUrl} download={msg.attachmentName}>
                      Open / Download file
                    </a>
                  )}
                </div>
              )}
              <span>{msg.timestamp}</span>
            </div>
          ))}
        </div>

        {emojiOpen && (
          <div className="emoji-bar" aria-label="Emoji picker">
            {EMOJIS.map((emoji) => (
              <button
                key={emoji}
                type="button"
                onClick={() => setDraftText((prev) => `${prev}${emoji}`)}
              >
                {emoji}
              </button>
            ))}
          </div>
        )}

        {attachedFile && (
          <div className="attachment-bar">
            <span>{attachedFile.name}</span>
            <button
              type="button"
              onClick={() => {
                setAttachedFile(null);
                if (fileInputRef.current) fileInputRef.current.value = "";
              }}
            >
              Remove
            </button>
          </div>
        )}

        <form className="chat-input-bar" onSubmit={handleSendMessage}>
          <input
            ref={fileInputRef}
            type="file"
            hidden
            onChange={(e) => setAttachedFile(e.target.files?.[0] ?? null)}
          />
          <button
            type="button"
            aria-label="Attach file"
            onClick={() => fileInputRef.current?.click()}
          >
            Attach
          </button>
          <button
            type="button"
            aria-label="Toggle emoji picker"
            onClick={() => setEmojiOpen((prev) => !prev)}
          >
            Emoji
          </button>
          <input
            type="text"
            value={draftText}
            onChange={(e) => setDraftText(e.target.value)}
            placeholder={`Message ${headerLabel}...`}
          />
          <button type="submit">Send</button>
        </form>
      </div>
    );
  }

  return (
    <div
      className={`hangowler-main ${preferences.compactMode ? "is-compact" : ""}`}
    >
      {activeTab === "chats" && (
        <section className="chats-screen">
          <header className="top-bar">
            <h1>HangOwler</h1>
            <button
              type="button"
              onClick={() => setCreatingChat((prev) => !prev)}
            >
              + New chat
            </button>
          </header>

          {creatingChat && (
            <form className="new-chat-form" onSubmit={handleCreateConversation}>
              <input
                type="text"
                value={newChatName}
                onChange={(e) => setNewChatName(e.target.value)}
                placeholder="Person or group name..."
              />
              <div className="chat-type-choice" role="group" aria-label="Conversation type">
                <button type="button" className={!newChatIsGroup ? "active" : ""} aria-pressed={!newChatIsGroup} onClick={() => setNewChatIsGroup(false)}>Private chat</button>
                <button type="button" className={newChatIsGroup ? "active" : ""} aria-pressed={newChatIsGroup} onClick={() => setNewChatIsGroup(true)}>Group chat</button>
              </div>
              <button type="submit">Start</button>
            </form>
          )}

          <div className="chat-search">
            <input
              type="search"
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
              placeholder="Search chats and messages..."
              aria-label="Search chats and messages"
            />
          </div>

          <div className="filter-row" role="group" aria-label="Chat filters">
            <button
              type="button"
              aria-pressed={filterType === "private"}
              className={filterType === "private" ? "active" : ""}
              onClick={() =>
                setFilterType((prev) => (prev === "private" ? "all" : "private"))
              }
            >
              Private
            </button>
            <button
              type="button"
              aria-pressed={filterType === "group"}
              className={filterType === "group" ? "active" : ""}
              onClick={() =>
                setFilterType((prev) => (prev === "group" ? "all" : "group"))
              }
            >
              Group
            </button>
          </div>

          {filteredConversations.length === 0 ? (
            <div className="empty-chats">
              <strong>{searchTerm.trim() ? "No matches found" : "No conversations yet"}</strong>
              <p>{searchTerm.trim() ? "Try another name or message." : "Start a new chat to get things going."}</p>
            </div>
          ) : (
          <ul className="thread-list">
            {filteredConversations.map((conv) => (
              <li key={conv.id}>
                <button
                  type="button"
                  className="thread-item"
                  onClick={() => openConversation(conv.id)}
                >
                  <strong>{conv.title}</strong>
                  <span>{conv.lastMessage}</span>
                </button>
              </li>
            ))}
          </ul>
          )}
        </section>
      )}

      {activeTab === "calls" && (
        <section className="calls-screen">
          <header className="top-bar">
            <h1>Calls</h1>
          </header>
          <div className="feature-placeholder">
          <strong>Calling is coming next</strong>
          <p>Voice and video calls are not connected yet. Your call history will appear here once calling is enabled.</p>
        </div>
        </section>
      )}

      {activeTab === "contacts" && (
        <section className="contacts-screen">
          <header className="top-bar">
            <h1>Contacts</h1>
          </header>
          <p>{contactStatusMsg}</p>
        <div className="feature-placeholder">
          <strong>Find your people</strong>
          <p>Contact selection depends on browser support. Selected contacts are not uploaded or added to chat yet.</p>
        </div>
          <button type="button" onClick={handleRequestContactsPermission}>
            Request Phone Permission
          </button>
        </section>
      )}

      {activeTab === "settings" && (
        <section className="settings-screen">
          <header className="top-bar">
            <h1>Settings</h1>
          </header>

          {settingsView === "menu" && (
            <div className="settings-list">
              <button
                type="button"
                onClick={() => setSettingsView("preferences")}
              >
                App Preferences
              </button>
              <button
                type="button"
                onClick={() => setSettingsView("support")}
              >
                Help and Support
              </button>
            </div>
          )}

          {settingsView === "preferences" && (
            <div className="settings-detail">
              <button type="button" onClick={() => setSettingsView("menu")}>
                Back to Settings
              </button>
              <h2>App Preferences</h2>
              <label>
                <input
                  type="checkbox"
                  checked={preferences.notificationsEnabled}
                  onChange={(e) =>
                    setPreferences((prev) => ({
                      ...prev,
                      notificationsEnabled: e.target.checked,
                    }))
                  }
                />
                Message notifications
              </label>
              <label>
                <input
                  type="checkbox"
                  checked={preferences.compactMode}
                  onChange={(e) =>
                    setPreferences((prev) => ({
                      ...prev,
                      compactMode: e.target.checked,
                    }))
                  }
                />
                Compact chat density
              </label>
              <label>
                <input
                  type="checkbox"
                  checked={preferences.readReceipts}
                  onChange={(e) =>
                    setPreferences((prev) => ({
                      ...prev,
                      readReceipts: e.target.checked,
                    }))
                  }
                />
                Send read receipts
              </label>
            </div>
          )}

          {settingsView === "support" && (
            <div className="settings-detail">
              <button type="button" onClick={() => setSettingsView("menu")}>
                Back to Settings
              </button>
              <h2>Help and Support</h2>
              <p>Tell our support team what you need help with.</p>
              <textarea rows={4} value={supportMessage} onChange={(e) => setSupportMessage(e.target.value)} placeholder="Describe the issue..." />
              <a className="support-email" href={`mailto:support@hangowler.app?subject=${encodeURIComponent("HangOwler support")}&body=${encodeURIComponent(supportMessage || "Hello HangOwler support, I need help with...")}`}>Email HangOwler Support</a>
              <p className="helper-text">If your email app is not set up, write to support@hangowler.app.</p>
            </div>
          )}
        </section>
      )}

      {activeTab === "profile" && (
        <section className="profile-screen">
          <header className="top-bar">
            <h1>Profile</h1>
          </header>

          <div className="profile-summary">
            <strong>{profile.displayName}</strong>
            <span>@{profile.username}</span>
            <span>Status: {profile.status}</span>
            {profile.bio && <span>{profile.bio}</span>}
          </div>

          {editingProfile ? (
            <form
              onSubmit={(e) => {
                e.preventDefault();
                const cleaned = nameDraft.trim();
                if (cleaned) {
                  setProfile((prev) => ({ ...prev, displayName: cleaned, bio: bioDraft.trim() }));
                }
                setEditingProfile(false);
              }}
            >
              <input
                type="text"
                value={nameDraft}
                onChange={(e) => setNameDraft(e.target.value)}
                aria-label="Display name"
                maxLength={40}
                placeholder="Display name"
              />
              <textarea
                rows={3}
                value={bioDraft}
                onChange={(e) => setBioDraft(e.target.value)}
                aria-label="Profile bio"
                maxLength={160}
                placeholder="A little about you..."
              />
              <button type="submit">Save</button>
              <button type="button" onClick={() => { setNameDraft(profile.displayName); setBioDraft(profile.bio ?? ""); setEditingProfile(false); }}>
                Cancel
              </button>
            </form>
          ) : (
            <button
              type="button"
              onClick={() => {
                setNameDraft(profile.displayName);
                setEditingProfile(true);
              }}
            >
              Edit Profile
            </button>
          )}

          <button
            type="button"
            onClick={() =>
              setProfile((prev) => ({
                ...prev,
                status: prev.status === "Online" ? "Away" : "Online",
              }))
            }
          >
            Toggle Status ({profile.status})
          </button>

          <button
            type="button"
            onClick={() => {
              setSettingsView("preferences");
              setActiveTab("settings");
            }}
          >
            App Preferences
          </button>

          <div className="profile-details">
            <p><strong>Account</strong></p>
            <p>Username: @{profile.username}</p>
            <p>App version: 1.0.0</p>
            <button type="button" onClick={() => { setActiveTab("settings"); setSettingsView("support"); }}>Help &amp; Support</button>
          </div>

          <button type="button" onClick={handleExplicitSignOut}>
            Sign out
          </button>
        </section>
      )}

      <nav className="bottom-nav" aria-label="Main tabs">
        {(
          [
            ["chats", "Chats"],
            ["calls", "Calls"],
            ["contacts", "Contacts"],
            ["settings", "Settings"],
            ["profile", "Profile"],
          ] as Array<[TabKey, string]>
        ).map(([key, label]) => (
          <button
            key={key}
            type="button"
            aria-current={activeTab === key ? "page" : undefined}
            className={activeTab === key ? "nav-tab active" : "nav-tab"}
            onClick={() => {
              setActiveChatId(null);
              setActiveTab(key);
            }}
          >
            {label}
          </button>
        ))}
      </nav>
    </div>
  );
}
