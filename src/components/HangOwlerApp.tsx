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
  const [nameDraft, setNameDraft] = useState(initial.profile.displayName);\n  const [bioDraft, setBioDraft] = useState(initial.profile.bio ?? "");\n  const [profileBio, setProfileBio] = useState(initial.profile.bio ?? "");\n  const [supportMessage, setSupportMessage] = useState("");

  useEffect(() => {
    saveHangOwlerState({ conversations, preferences, profile });
  }, [conversations, preferences, profile]);

  // Back button / history handler: closes open chat or steps back from settings subviews; NEVER signs out
  useEffect(() => {
    function handlePopState() {
      setMenuOpen(false);
      setEmojiOpen(false);
      setActiveChatId((current) => (current ? null : current));\n      setCreatingChat(false);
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
    if (filterType === "private") {
      return conversations.filter((c) => !c.isGroup);
    }
    if (filterType === "group") {
      return conversations.filter((c) => c.isGroup);
    }
    return conversations;
  }, [conversations, filterType]);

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

  function handleSendMessage(e: React.FormEvent) {
    e.preventDefault();
    if (!activeConversation) return;

    const trimmed = draftText.trim();
    if (!trimmed && !attachedFile) return;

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
    };

    const previewText =
      trimmed || (attachedFile ? `Attachment: ${attachedFile.name}` : "");

    setConversations((prev) =>
      prev.map((conv) =>
        conv.id === activeConversation.id
          ? {
              ...conv,
              lastMessage: previewText,
              messages: [...conv.messages, newMsg],
            }
          : conv
      )
    );

    setDraftText("");
    setAttachedFile(null);
    setEmojiOpen(false);
    if (fileInputRef.current) {
      fileInputRef.current.value = "";
    }
  }

  function handleClearMessages(conversationId: string) {
    setConversations((prev) =>
      prev.map((conv) =>
        conv.id === conversationId
          ? { ...conv, lastMessage: "No messages yet", messages: [] }
          : conv
      )
    );
    setMenuOpen(false);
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
                <small>Attachment: {msg.attachmentName}</small>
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
              <label>
                <input
                  type="checkbox"
                  checked={newChatIsGroup}
                  onChange={(e) => setNewChatIsGroup(e.target.checked)}
                />
                Group chat
              </label>
              <button type="submit">Start</button>
            </form>
          )}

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
        </section>
      )}

      {activeTab === "calls" && (
        <section className="calls-screen">
          <header className="top-bar">
            <h1>Calls</h1>
          </header>
          <p>Recent HangOwler voice and video call logs will appear here.</p>
        </section>
      )}

      {activeTab === "contacts" && (
        <section className="contacts-screen">
          <header className="top-bar">
            <h1>Contacts</h1>
          </header>
          <p>{contactStatusMsg}</p>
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
              <p>Need assistance with HangOwler?</p>
              <ul>
                <li>Check your connection if messages or attachments delay.</li>
                <li>Review device permissions if contacts or files are blocked.</li>
                <li>Contact support: support@hangowler.app</li>
              </ul>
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
          </div>

          {editingProfile ? (
            <form
              onSubmit={(e) => {
                e.preventDefault();
                const cleaned = nameDraft.trim();
                if (cleaned) {
                  setProfile((prev) => ({ ...prev, displayName: cleaned }));
                }
                setEditingProfile(false);
              }}
            >
              <input
                type="text"
                value={nameDraft}
                onChange={(e) => setNameDraft(e.target.value)}
                aria-label="Display name"
              />
              <button type="submit">Save</button>
              <button type="button" onClick={() => setEditingProfile(false)}>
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

          <div className="profile-details">\n            <p><strong>Account</strong></p>\n            <p>Username: @{profile.username}</p>\n            <p>App version: 1.0.0</p>\n            <button type="button" onClick={() => { setActiveTab("settings"); setSettingsView("support"); }}>Help &amp; Support</button>\n          </div>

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
