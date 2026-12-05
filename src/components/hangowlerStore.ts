export interface ChatMessage {
  id: string;
  sender: "me" | "them";
  text: string;
  timestamp: string;
  attachmentName?: string;
  attachmentDataUrl?: string;
}

export interface Conversation {
  id: string;
  title: string;
  isGroup: boolean;
  lastMessage: string;
  messages: ChatMessage[];
}

export interface AppPreferences {
  notificationsEnabled: boolean;
  compactMode: boolean;
  readReceipts: boolean;
  accentColor: string;
}

export interface UserProfileData {
  displayName: string;
  username: string;
  status: string;
  bio?: string;
  isAuthenticated: boolean;
}

const STORAGE_KEY = "hangowler_state_v1";

export const DEFAULT_CONVERSATIONS: Conversation[] = [
  {
    id: "conv-1",
    title: "Amina Hassan",
    isGroup: false,
    lastMessage: "Are we streaming tonight?",
    messages: [
      {
        id: "m-1",
        sender: "them",
        text: "Hey! Are we streaming tonight?",
        timestamp: "20:10",
      },
    ],
  },
  {
    id: "conv-2",
    title: "Squad & Clips",
    isGroup: true,
    lastMessage: "Dropped the highlight clip in here.",
    messages: [
      {
        id: "m-2",
        sender: "them",
        text: "Dropped the highlight clip in here.",
        timestamp: "19:42",
      },
    ],
  },
  {
    id: "conv-3",
    title: "David Kimaro",
    isGroup: false,
    lastMessage: "Send me the build notes when ready.",
    messages: [
      {
        id: "m-3",
        sender: "them",
        text: "Send me the build notes when ready.",
        timestamp: "18:05",
      },
    ],
  },
];

export const DEFAULT_PREFERENCES: AppPreferences = {
  notificationsEnabled: true,
  compactMode: false,
  readReceipts: true,
  accentColor: "#8b5cf6",
};

export const DEFAULT_PROFILE: UserProfileData = {
  displayName: "Brizzy",
  username: "iambrizzy01",
  status: "Online",
  bio: "",
  isAuthenticated: true,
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
      conversations:
        Array.isArray(parsed.conversations) && parsed.conversations.length > 0
          ? parsed.conversations
          : DEFAULT_CONVERSATIONS,
      preferences: { ...DEFAULT_PREFERENCES, ...(parsed.preferences ?? {}) },
      profile: { ...DEFAULT_PROFILE, ...(parsed.profile ?? {}) },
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
    window.localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
  } catch {
    // Ignore storage quota or restricted-mode errors
  }
}
