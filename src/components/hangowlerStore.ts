export interface ChatMessage {
  id: string;
  sender: "me" | "them";
  text: string;
  timestamp: string;
  attachmentName?: string;
  attachmentDataUrl?: string;
  readByCount?: number;
  editedAt?: string;
  deletedAt?: string;
  pinnedAt?: string;
  expiresAt?: string;
  reactions?: Array<{ emoji: string; count: number }>;
  replyToMessageId?: string;
  replyToText?: string;
  replyToSenderId?: string;
}

export interface Conversation {
  id: string;
  title: string;
  isGroup: boolean;
  /** The other member of a private chat (used to address calls); undefined for groups. */
  peerId?: string;
  lastMessage: string;
  messages: ChatMessage[];
}

export type AppTheme = "dark" | "light" | "system";

export interface AppPreferences {
  notificationsEnabled: boolean;
  inChatSoundEnabled: boolean;
  compactMode: boolean;
  readReceipts: boolean;
  accentColor: string;
  theme: AppTheme;
  defaultHangoutType: "group" | "private";
  maxParticipants: number;
}

export interface UserProfileData {
  displayName: string;
  username: string;
  status: string;
  bio?: string;
  profileVisibility?: "public" | "private";
  isAuthenticated: boolean;
}

const STORAGE_KEY = "hangowler_state_v1";

export const DEFAULT_CONVERSATIONS: Conversation[] = [];

export const DEFAULT_PREFERENCES: AppPreferences = {
  notificationsEnabled: false,
  inChatSoundEnabled: true,
  compactMode: false,
  readReceipts: true,
  accentColor: "#8b5cf6",
  theme: "dark",
  defaultHangoutType: "group",
  maxParticipants: 250,
};

export const DEFAULT_PROFILE: UserProfileData = {
  displayName: "",
  username: "",
  status: "Online",
  bio: "",
  profileVisibility: "public",
  isAuthenticated: false,
};

export interface HangOwlerPersistedState {
  conversations: Conversation[];
  preferences: AppPreferences;
  profile: UserProfileData;
}

export function loadHangOwlerState(): HangOwlerPersistedState {
  try {
    const raw = window.localStorage.getItem(STORAGE_KEY);
    if (!raw) {
      return {
        conversations: DEFAULT_CONVERSATIONS,
        preferences: DEFAULT_PREFERENCES,
        profile: DEFAULT_PROFILE,
      };
    }
    const parsed = JSON.parse(raw) as Partial<HangOwlerPersistedState>;
    return {
      // Chats and identity always come from the server session, never from browser storage.
      conversations: DEFAULT_CONVERSATIONS,
      preferences: { ...DEFAULT_PREFERENCES, ...(parsed.preferences ?? {}) },
      profile: { ...DEFAULT_PROFILE, status: parsed.profile?.status ?? DEFAULT_PROFILE.status },
    };
  } catch {
    return {
      conversations: DEFAULT_CONVERSATIONS,
      preferences: DEFAULT_PREFERENCES,
      profile: DEFAULT_PROFILE,
    };
  }
}

export function saveHangOwlerState(state: HangOwlerPersistedState): void {
  try {
    // Only device preferences and availability are stored locally; messages and account details are not.
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify({ preferences: state.preferences, profile: { status: state.profile.status } }));
  } catch {
    // Ignore storage quota or restricted-mode errors
  }
}
