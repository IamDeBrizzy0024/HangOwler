import React, { useEffect, useMemo, useRef, useState } from "react";
import { initializeApp } from "firebase/app";
import { getAuth, createUserWithEmailAndPassword, signInWithEmailAndPassword, sendEmailVerification, GoogleAuthProvider, signInWithPopup, signOut } from "firebase/auth";
import { firebaseConfig } from "../firebase";

const firebaseApp = initializeApp(firebaseConfig);
const firebaseAuth = getAuth(firebaseApp);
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
function decodeVapidKey(value: string): Uint8Array {
  const padded = value.replace(/-/g, "+").replace(/_/g, "/") + "===".slice((value.length + 3) % 4);
  return Uint8Array.from(atob(padded), (char) => char.charCodeAt(0));
}


type AuthLanguage = "en" | "sw" | "fr" | "ar" | "pt" | "es";
const AUTH_TRANSLATIONS: Record<AuthLanguage, Record<string, string>> = {
  en: { language: "English", create: "Create Account", welcome: "Welcome Back", join: "Join HangOwler and start chatting with friends, family and more.", introLogin: "Sign in to pick up where your conversations left off.", continue: "Continue with", google: "Google", orEmail: "Or use email", email: "Email address", emailOrUsername: "Email or username", password: "Password (at least 8 characters)", wait: "Please wait…", continueEmail: "Continue with Email", createAccount: "Create Account", signIn: "Sign In", back: "Back", existing: "Already have an account?", newUser: "New to HangOwler?", verify: "Account created! Check your inbox and verify your email, then sign in.", verifyRequired: "Please verify your email using the link we sent, then sign in again.", invalidEmail: "Enter a valid email address to continue." },
  sw: { language: "Kiswahili", create: "Fungua Akaunti", welcome: "Karibu Tena", join: "Jiunge na HangOwler na uanze kuzungumza na marafiki na familia.", introLogin: "Ingia ili kuendelea na mazungumzo yako.", continue: "Endelea kwa kutumia", google: "Google", orEmail: "Au tumia barua pepe", email: "Anwani ya barua pepe", emailOrUsername: "Barua pepe au jina la mtumiaji", password: "Nenosiri (angalau herufi 8)", wait: "Subiri tafadhali…", continueEmail: "Endelea kwa Barua Pepe", createAccount: "Fungua Akaunti", signIn: "Ingia", back: "Rudi", existing: "Tayari una akaunti?", newUser: "Huna akaunti ya HangOwler?", verify: "Akaunti imeundwa! Angalia kikasha chako na uthibitishe barua pepe, kisha ingia.", verifyRequired: "Tafadhali thibitisha barua pepe kupitia kiungo tulichotuma, kisha ingia tena.", invalidEmail: "Weka anwani sahihi ya barua pepe ili kuendelea." },
  fr: { language: "Français", create: "Créer un compte", welcome: "Bon retour", join: "Rejoignez HangOwler et discutez avec vos amis et votre famille.", introLogin: "Connectez-vous pour retrouver vos conversations.", continue: "Continuer avec", google: "Google", orEmail: "Ou utiliser l’e-mail", email: "Adresse e-mail", emailOrUsername: "E-mail ou nom d’utilisateur", password: "Mot de passe (8 caractères minimum)", wait: "Veuillez patienter…", continueEmail: "Continuer avec l’e-mail", createAccount: "Créer un compte", signIn: "Se connecter", back: "Retour", existing: "Vous avez déjà un compte ?", newUser: "Nouveau sur HangOwler ?", verify: "Compte créé ! Vérifiez votre boîte de réception, puis connectez-vous.", verifyRequired: "Veuillez vérifier votre adresse e-mail avec le lien envoyé, puis reconnectez-vous.", invalidEmail: "Saisissez une adresse e-mail valide." },
  ar: { language: "العربية", create: "إنشاء حساب", welcome: "مرحباً بعودتك", join: "انضم إلى HangOwler وابدأ الدردشة مع الأصدقاء والعائلة.", introLogin: "سجّل الدخول لمتابعة محادثاتك.", continue: "المتابعة باستخدام", google: "Google", orEmail: "أو استخدم البريد الإلكتروني", email: "عنوان البريد الإلكتروني", emailOrUsername: "البريد الإلكتروني أو اسم المستخدم", password: "كلمة المرور (8 أحرف على الأقل)", wait: "يرجى الانتظار…", continueEmail: "المتابعة بالبريد الإلكتروني", createAccount: "إنشاء حساب", signIn: "تسجيل الدخول", back: "رجوع", existing: "لديك حساب بالفعل؟", newUser: "جديد في HangOwler؟", verify: "تم إنشاء الحساب! تحقق من بريدك الإلكتروني ثم سجّل الدخول.", verifyRequired: "يرجى تأكيد بريدك الإلكتروني عبر الرابط المرسل ثم تسجيل الدخول مجدداً.", invalidEmail: "أدخل عنوان بريد إلكتروني صالحاً للمتابعة." },
  pt: { language: "Português", create: "Criar conta", welcome: "Bem-vindo de volta", join: "Entre no HangOwler e converse com amigos e familiares.", introLogin: "Entre para continuar suas conversas.", continue: "Continuar com", google: "Google", orEmail: "Ou use e-mail", email: "Endereço de e-mail", emailOrUsername: "E-mail ou nome de usuário", password: "Senha (pelo menos 8 caracteres)", wait: "Aguarde…", continueEmail: "Continuar com e-mail", createAccount: "Criar conta", signIn: "Entrar", back: "Voltar", existing: "Já tem uma conta?", newUser: "Novo no HangOwler?", verify: "Conta criada! Verifique sua caixa de entrada e confirme seu e-mail.", verifyRequired: "Confirme seu e-mail pelo link enviado e entre novamente.", invalidEmail: "Digite um endereço de e-mail válido." },
  es: { language: "Español", create: "Crear cuenta", welcome: "Bienvenido de nuevo", join: "Únete a HangOwler y charla con amigos y familiares.", introLogin: "Inicia sesión para continuar tus conversaciones.", continue: "Continuar con", google: "Google", orEmail: "O usa tu correo", email: "Correo electrónico", emailOrUsername: "Correo o nombre de usuario", password: "Contraseña (mínimo 8 caracteres)", wait: "Espera…", continueEmail: "Continuar con correo", createAccount: "Crear cuenta", signIn: "Iniciar sesión", back: "Atrás", existing: "¿Ya tienes una cuenta?", newUser: "¿Nuevo en HangOwler?", verify: "¡Cuenta creada! Revisa tu correo y verifica tu dirección.", verifyRequired: "Verifica tu correo con el enlace que enviamos e inicia sesión de nuevo.", invalidEmail: "Introduce un correo electrónico válido." }
};

const EMOJIS = ["😀", "😂", "🔥", "❤️", "👍", "🎮", "😍", "🥳", "😭", "🙏", "💯", "✨", "👏", "🤔", "😎", "🎉"];

function describeGoogleSignInError(error: unknown): string {
  const code = typeof error === "object" && error !== null && "code" in error
    ? String((error as { code?: unknown }).code ?? "")
    : "";
  switch (code) {
    case "auth/popup-blocked":
      return "Your browser blocked the Google sign-in window. Allow pop-ups for this site and try again.";
    case "auth/popup-closed-by-user":
      return "Google sign-in was closed before it finished. Please try again.";
    case "auth/unauthorized-domain":
      return "This website domain is not authorized for Firebase Google sign-in. Add the domain in Firebase Authentication settings.";
    case "auth/operation-not-supported-in-this-environment":
    case "auth/web-storage-unsupported":
      return "This browser cannot complete Google sign-in. Try opening HangOwler in Chrome.";
    case "auth/network-request-failed":
      return "A network error interrupted Google sign-in. Check your connection and try again.";
    case "auth/account-exists-with-different-credential":
      return "An account already exists with this email. Sign in using the method you used first.";
    default:
      return error instanceof Error ? error.message : "Google sign-in failed. Please try again.";
  }
}

function describeEmailAuthError(error: unknown, fallback: string): string {
  const code = typeof error === "object" && error !== null && "code" in error
    ? String((error as { code?: unknown }).code ?? "")
    : "";
  switch (code) {
    case "auth/email-already-in-use":
      return "An account with this email already exists. Sign in instead, or use Google if you signed up with Google.";
    case "auth/weak-password":
      return "Please choose a stronger password and try again.";
    case "auth/invalid-email":
      return "Enter a valid email address.";
    case "auth/too-many-requests":
      return "Too many attempts. Please wait a few minutes and try again.";
    case "auth/network-request-failed":
      return "A network error occurred. Check your connection and try again.";
    case "auth/user-disabled":
      return "This account has been disabled.";
    case "auth/operation-not-allowed":
      return "Email sign-in is not enabled. Please try Google sign-in.";
    case "auth/invalid-credential":
    case "auth/wrong-password":
    case "auth/user-not-found":
      return "The email or password is incorrect. Check your details and try again.";
    default:
      return error instanceof Error ? error.message : fallback;
  }
}

export function HangOwlerApp() {
  const initial = useMemo(() => loadHangOwlerState(), []);

  const [conversations, setConversations] = useState<Conversation[]>(
    initial.conversations
  );
  async function setPushSubscription(token: string, enabled: boolean): Promise<void> {
  if (!("serviceWorker" in navigator) || !("PushManager" in window) || !("Notification" in window)) throw new Error("Push notifications are not supported by this browser.");
  const registration = await navigator.serviceWorker.register("/sw.js");
  if (!enabled) {
    const existing = await registration.pushManager.getSubscription();
    if (existing) {
      await fetch("/api/push/unsubscribe", { method: "POST", headers: { "content-type": "application/json", authorization: `Bearer ${token}` }, body: JSON.stringify({ endpoint: existing.endpoint }) });
      await existing.unsubscribe();
    }
    return;
  }
  if (Notification.permission !== "granted" && await Notification.requestPermission() !== "granted") throw new Error("Notification permission was not granted.");
  const keyResponse = await fetch("/api/push/public-key");
  if (!keyResponse.ok) throw new Error("Background notifications are not configured yet.");
  const { publicKey } = await keyResponse.json() as { publicKey: string };
  let subscription = await registration.pushManager.getSubscription();
  if (!subscription) subscription = await registration.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: decodeVapidKey(publicKey).buffer as ArrayBuffer });
  const response = await fetch("/api/push/subscribe", { method: "POST", headers: { "content-type": "application/json", authorization: `Bearer ${token}` }, body: JSON.stringify(subscription.toJSON()) });
  if (!response.ok) throw new Error("Could not register this device for push notifications.");
}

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
  const [userSearchResults, setUserSearchResults] = useState<Array<{ id: string; username: string; displayName: string }>>([]);
  const [userSearchLoading, setUserSearchLoading] = useState(false);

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

  const [userId, setUserId] = useState("");
  const [authToken, setAuthToken] = useState<string>(() => window.localStorage.getItem("hangowler_token") ?? "");
  const [authLoading, setAuthLoading] = useState(true);
  const [authMode, setAuthMode] = useState<"login" | "register">("register");
  const [authLanguage, setAuthLanguage] = useState<AuthLanguage>(() => (["en", "sw", "fr", "ar", "pt", "es"].includes(window.localStorage.getItem("hangowler_auth_language") ?? "") ? window.localStorage.getItem("hangowler_auth_language") as AuthLanguage : "en"));
  const authText = AUTH_TRANSLATIONS[authLanguage];
  function changeAuthLanguage(language: AuthLanguage) { setAuthLanguage(language); window.localStorage.setItem("hangowler_auth_language", language); }
  const [signupStep, setSignupStep] = useState<1 | 2>(1);
  const [authUsername, setAuthUsername] = useState("");
  const [authPassword, setAuthPassword] = useState("");
  const [authDisplayName, setAuthDisplayName] = useState("");
  const [authError, setAuthError] = useState("");
  const [authBusy, setAuthBusy] = useState(false);
  const [locationSharing, setLocationSharing] = useState(false);
  const [sharedLocations, setSharedLocations] = useState<Array<{id:string;owner_id:string;display_name:string;latitude:number;longitude:number;accuracy:number|null;expires_at:string}>>([]);
  const [locationStatus, setLocationStatus] = useState("");

  async function api(path: string, options: RequestInit = {}) {
    const response = await fetch(path, {
      ...options,
      headers: { "content-type": "application/json", ...(authToken ? { authorization: `Bearer ${authToken}` } : {}), ...(options.headers ?? {}) },
    });
    const data = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(data.error || "Request failed. Please try again.");
    return data;
  }

  async function loadRemoteConversations(token: string, currentUserId: string) {
    const response = await fetch("/api/conversations", { headers: { authorization: `Bearer ${token}` } });
    if (!response.ok) throw new Error("Could not load your conversations.");
    const data = await response.json();
    const remote = await Promise.all((data.conversations ?? []).map(async (item: { id: string; title: string; is_group: number; last_message?: string }) => {
      const messagesResponse = await fetch(`/api/conversations/${item.id}/messages`, { headers: { authorization: `Bearer ${token}` } });
      const messagesData = messagesResponse.ok ? await messagesResponse.json() : { messages: [] };
      return { id: item.id, title: item.title, isGroup: !!item.is_group, lastMessage: item.last_message || "No messages yet", messages: (messagesData.messages ?? []).map((m: { id: string; text: string; created_at: string; sender_id: string }) => ({ id: m.id, sender: m.sender_id === currentUserId ? "me" as const : "them" as const, text: m.text, timestamp: new Date(m.created_at).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }) })) };
    }));
    setConversations(remote);
  }

  async function finishFirebaseSignIn(firebaseUser: import("firebase/auth").User) {
    if (!firebaseUser.emailVerified) {
      const signedInWithGoogle = firebaseUser.providerData.some(
        (provider) => provider.providerId === "google.com"
      );
      if (signedInWithGoogle) {
        await signOut(firebaseAuth).catch(() => undefined);
        throw new Error("Google has not confirmed this email address. Please verify it with Google and try again.");
      }
      try { await sendEmailVerification(firebaseUser); }
      catch { /* The existing verification link remains valid if Firebase rate-limits a resend. */ }
      await signOut(firebaseAuth).catch(() => undefined);
      throw new Error(authText.verifyRequired);
    }
    const idToken = await firebaseUser.getIdToken(true);
    const response = await fetch("/api/auth/firebase", {
      method: "POST", headers: { "content-type": "application/json" }, body: JSON.stringify({ idToken })
    });
    const data = await response.json().catch(() => ({}));
    if (!response.ok) throw new Error(data.error || "Could not finish Firebase sign-in.");
    window.localStorage.setItem("hangowler_token", data.token);
    setConversations([]);
    setAuthToken(data.token); setUserId(data.user.id);
    setProfile({ displayName: data.user.displayName, username: data.user.username, bio: data.user.bio, status: "Online", isAuthenticated: true });
    await loadRemoteConversations(data.token, data.user.id);
  }

  async function handleGoogleSignIn() {
    setAuthBusy(true); setAuthError("");
    try {
      const provider = new GoogleAuthProvider();
      provider.setCustomParameters({ prompt: "select_account" });
      const result = await signInWithPopup(firebaseAuth, provider);
      await finishFirebaseSignIn(result.user);
    } catch (error) { setAuthError(describeGoogleSignInError(error)); }
    finally { setAuthBusy(false); }
  }

  async function handleAuthSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (authMode === "register" && signupStep === 1) {
      const email = authUsername.trim().toLowerCase();
      if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) { setAuthError(authText.invalidEmail); return; }
      setAuthUsername(email); setAuthDisplayName(email.split("@")[0].slice(0, 40)); setSignupStep(2); setAuthError(""); return;
    }
    setAuthBusy(true); setAuthError("");
    try {
      if (authMode === "register") {
        const credential = await createUserWithEmailAndPassword(firebaseAuth, authUsername.trim().toLowerCase(), authPassword);
        if (authDisplayName.trim()) await (await import("firebase/auth")).updateProfile(credential.user, { displayName: authDisplayName.trim() });
        await sendEmailVerification(credential.user);
        await signOut(firebaseAuth);
        setAuthError(authText.verify);
        setAuthMode("login"); setSignupStep(1); setAuthPassword("");
        return;
      }
      try {
        const credential = await signInWithEmailAndPassword(firebaseAuth, authUsername.trim().toLowerCase(), authPassword);
        await finishFirebaseSignIn(credential.user);
      } catch (firebaseError) {
        const code = (firebaseError as {code?:string}).code ?? "";
        if (code === "auth/email-not-verified") throw firebaseError;
        if (code === "auth/user-not-found" || code === "auth/invalid-email" || code === "auth/invalid-credential" || code === "auth/operation-not-allowed") {
          const legacy = await fetch("/api/auth/login", {
            method: "POST", headers: { "content-type": "application/json" },
            body: JSON.stringify({ username: authUsername, password: authPassword })
          }).then(async response => { const result = await response.json(); if (!response.ok) throw new Error(result.error || "Sign in failed."); return result; });
          window.localStorage.setItem("hangowler_token", legacy.token);
          setConversations([]);
          setAuthToken(legacy.token); setUserId(legacy.user.id);
          setProfile({ displayName: legacy.user.displayName, username: legacy.user.username, bio: legacy.user.bio, status: "Online", isAuthenticated: true });
          await loadRemoteConversations(legacy.token, legacy.user.id);
        } else throw firebaseError;
      }
    } catch (error) { setAuthError(describeEmailAuthError(error, "Could not sign in.")); }
    finally { setAuthBusy(false); }
  }

  useEffect(() => {
    let cancelled = false;
    (async () => {
      if (!authToken) { setProfile(prev => ({ ...prev, isAuthenticated: false })); setAuthLoading(false); return; }
      try {
        const response = await fetch("/api/auth/me", { headers: { authorization: `Bearer ${authToken}` } });
        if (response.status === 401) {
          // Only a definitive "not signed in" answer from the server ends the session.
          window.localStorage.removeItem("hangowler_token");
          if (!cancelled) { setConversations([]); setAuthToken(""); setProfile(prev => ({ ...prev, isAuthenticated: false })); }
          return;
        }
        if (!response.ok) throw new Error("Session check failed");
        const data = await response.json();
        if (cancelled) return;
        setConversations([]);
        setUserId(data.user.id);
        setProfile(prev => ({ ...prev, displayName: data.user.displayName, username: data.user.username, bio: data.user.bio, isAuthenticated: true }));
        await loadRemoteConversations(authToken, data.user.id);
      } catch {
        // Offline, timeout or a temporary server error must never sign the user out:
        // keep the saved token and the cached profile, and let the next request retry.
        if (!cancelled) setProfile(prev => ({ ...prev, isAuthenticated: true }));
      } finally { if (!cancelled) setAuthLoading(false); }
    })();
    return () => { cancelled = true; };
  }, []);

  useEffect(() => {
    if (!authToken || !activeChatId) { setSharedLocations([]); return; }
    let cancelled = false;
    const refreshLocations = async () => {
      try {
        const response = await fetch(`/api/conversations/${activeChatId}/locations`, { headers: { authorization: `Bearer ${authToken}` } });
        if (!response.ok) return;
        const data = await response.json();
        if (!cancelled) setSharedLocations(data.locations ?? []);
      } catch { /* keep last known shares */ }
    };
    void refreshLocations();
    const timer = window.setInterval(refreshLocations, 10000);
    return () => { cancelled = true; window.clearInterval(timer); };
  }, [authToken, activeChatId]);

  useEffect(() => {
    if (!locationSharing || !authToken || !activeChatId) return;
    if (!navigator.geolocation) { setLocationStatus("GPS is not available in this browser."); setLocationSharing(false); return; }
    setLocationStatus("Waiting for GPS permission…");
    const watchId = navigator.geolocation.watchPosition(async position => {
      try {
        await fetch(`/api/conversations/${activeChatId}/locations`, {
          method: "POST",
          headers: { "content-type": "application/json", authorization: `Bearer ${authToken}` },
          body: JSON.stringify({ latitude: position.coords.latitude, longitude: position.coords.longitude, accuracy: position.coords.accuracy })
        });
        setLocationStatus("Live location is sharing in this chat (expires after 1 hour).");
        const response = await fetch(`/api/conversations/${activeChatId}/locations`, { headers: { authorization: `Bearer ${authToken}` } });
        const data = await response.json();
        setSharedLocations(data.locations ?? []);
      } catch { setLocationStatus("Could not update location. Check your connection."); }
    }, error => {
      setLocationStatus(error.code === 1 ? "Location permission was denied." : "Could not get GPS location.");
      setLocationSharing(false);
    }, { enableHighAccuracy: true, maximumAge: 5000, timeout: 20000 });
    return () => {
      navigator.geolocation.clearWatch(watchId);
      // Stop the previous chat's share when the user leaves the chat or disables sharing.
      void fetch(`/api/conversations/${activeChatId}/locations`, {
        method: "POST",
        headers: { "content-type": "application/json", authorization: `Bearer ${authToken}` },
        body: JSON.stringify({ action: "stop" })
      }).catch(() => {
        // Server-side shares still expire automatically after one hour.
      });
    };
  }, [locationSharing, authToken, activeChatId]);

  async function stopLocationSharing() {
    if (authToken && activeChatId) {
      try {
        await fetch(`/api/conversations/${activeChatId}/locations`, { method: "POST", headers: { "content-type": "application/json", authorization: `Bearer ${authToken}` }, body: JSON.stringify({ action: "stop" }) });
        const response = await fetch(`/api/conversations/${activeChatId}/locations`, { headers: { authorization: `Bearer ${authToken}` } });
        const data = await response.json(); setSharedLocations(data.locations ?? []);
      } catch { /* server expiry remains a safety limit */ }
    }
    setLocationSharing(false); setLocationStatus("Location sharing stopped.");
  }

  useEffect(() => {
    if (!authToken || !activeChatId) return;
    let stopped = false;
    let fallbackTimer: number | undefined;
    let socket: WebSocket | undefined;
    const refresh = async () => {
      try {
        const response = await fetch(`/api/conversations/${activeChatId}/messages`, { headers: { authorization: `Bearer ${authToken}` } });
        if (!response.ok) return;
        const data = await response.json();
        if (stopped) return;
        const messages = (data.messages ?? []).map((m: { id: string; text: string; created_at: string; sender_id: string }) => ({
          id: m.id, sender: m.sender_id === userId ? "me" as const : "them" as const, text: m.text,
          timestamp: new Date(m.created_at).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" })
        }));
        setConversations(prev => prev.map(conv => conv.id === activeChatId ? { ...conv, messages, lastMessage: messages[messages.length - 1]?.text ?? "No messages yet" } : conv));
      } catch { /* keep the last successfully loaded messages visible */ }
    };
    const startFallback = () => {
      if (!stopped && fallbackTimer === undefined) fallbackTimer = window.setInterval(refresh, 4000);
    };
    void refresh();
    try {
      const scheme = window.location.protocol === "https:" ? "wss:" : "ws:";
      socket = new WebSocket(`${scheme}//${window.location.host}/api/conversations/${activeChatId}/live`, ["hangowler", `bearer.${authToken}`]);
      socket.onmessage = event => {
        if (stopped) return;
        try {
          const message = JSON.parse(String(event.data)) as { id: string; senderId: string; text: string; createdAt: string };
          if (!message.id || typeof message.text !== "string") return;
          const mapped = { id: message.id, sender: message.senderId === userId ? "me" as const : "them" as const, text: message.text, timestamp: new Date(message.createdAt).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }) };
          if (message.senderId !== userId && document.visibilityState === "hidden" && preferences.notificationsEnabled && "Notification" in window && Notification.permission === "granted") {
            navigator.serviceWorker?.ready.then(registration => registration.showNotification("New HangOwler message", {
              body: message.text.slice(0, 120), icon: "/icon.svg", tag: "hangowler-" + message.id,
              data: { url: "/#chat-" + activeChatId }
            })).catch(() => {});
          }
          setConversations(prev => prev.map(conv => conv.id === activeChatId
            ? { ...conv, lastMessage: mapped.text, messages: conv.messages.some(item => item.id === mapped.id) ? conv.messages : [...conv.messages, mapped] }
            : conv));
        } catch { /* ignore malformed socket events */ }
      };
      socket.onopen = () => { if (fallbackTimer !== undefined) { window.clearInterval(fallbackTimer); fallbackTimer = undefined; } };
      socket.onclose = startFallback;
      socket.onerror = () => { try { socket?.close(); } catch {} };
    } catch { startFallback(); }
    return () => {
      stopped = true;
      if (fallbackTimer !== undefined) window.clearInterval(fallbackTimer);
      socket?.close();
    };
  }, [authToken, activeChatId, userId, preferences.notificationsEnabled]);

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

  useEffect(() => {
    if (!authToken || activeChatId) return;
    const match = window.location.hash.match(/^#chat-([a-f0-9-]+)$/i);
    if (match && conversations.some(conv => conv.id === match[1])) setActiveChatId(match[1]);
  }, [authToken, conversations, activeChatId]);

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

  useEffect(() => {
    const query = newChatName.trim().replace(/^@/, "");
    if (!authToken || !creatingChat || newChatIsGroup || query.length < 2) {
      setUserSearchResults([]);
      setUserSearchLoading(false);
      return;
    }
    let cancelled = false;
    const timer = window.setTimeout(async () => {
      setUserSearchLoading(true);
      try {
        const response = await fetch(`/api/users/search?q=${encodeURIComponent(query)}`, { headers: { authorization: `Bearer ${authToken}` } });
        const data = response.ok ? await response.json() : { users: [] };
        if (!cancelled) setUserSearchResults(data.users ?? []);
      } catch {
        if (!cancelled) setUserSearchResults([]);
      } finally {
        if (!cancelled) setUserSearchLoading(false);
      }
    }, 250);
    return () => { cancelled = true; window.clearTimeout(timer); };
  }, [authToken, creatingChat, newChatIsGroup, newChatName]);

  async function handleCreateConversation(e: React.FormEvent) {
    e.preventDefault();
    const cleaned = newChatName.trim();
    if (!cleaned) return;

    if (authToken) {
      try {
        const data = await api("/api/conversations", { method: "POST", body: JSON.stringify({ title: cleaned, isGroup: newChatIsGroup }) });
        const newConv: Conversation = { ...data.conversation, messages: [] };
        setConversations(prev => [newConv, ...prev]); setNewChatName(""); setNewChatIsGroup(false); setCreatingChat(false); openConversation(newConv.id); return;
      } catch (error) { alert(error instanceof Error ? error.message : "Could not create chat."); return; }
    }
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
      alert("Please choose a file smaller than 3 MB for now.");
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
        alert("This file could not be opened. Please try another file.");
        return;
      }
    }

    if (authToken) {
      if (!trimmed) { alert("Attachments are not supported on cloud chats yet. Please send a text message."); return; }
      try {
        await api(`/api/conversations/${activeConversation.id}/messages`, { method: "POST", body: JSON.stringify({ text: trimmed }) });
        const response = await fetch(`/api/conversations/${activeConversation.id}/messages`, { headers: { authorization: `Bearer ${authToken}` } });
        const data = await response.json();
        setConversations(prev => prev.map(conv => conv.id === activeConversation.id ? { ...conv, lastMessage: trimmed, messages: (data.messages ?? []).map((m: { id: string; text: string; created_at: string; sender_id: string }) => ({ id: m.id, sender: m.sender_id === userId ? "me" as const : "them" as const, text: m.text, timestamp: new Date(m.created_at).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }) })) } : conv));
        setDraftText(""); setEmojiOpen(false); return;
      } catch (error) { alert(error instanceof Error ? error.message : "Message could not be sent."); return; }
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

  async function handleDeleteConversation(conversationId: string) {
    if (!window.confirm(authToken ? "Leave this conversation? It will be removed from your chats; other members keep their copy." : "Delete this conversation and its messages from this device?")) return;
    if (authToken) {
      try { await api(`/api/conversations/${conversationId}`, { method: "DELETE" }); }
      catch (error) { alert(error instanceof Error ? error.message : "Could not leave this conversation."); return; }
    }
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
    void signOut(firebaseAuth).catch(() => {
      // The HangOwler session is cleared even if Firebase cleanup fails.
    });
    window.localStorage.removeItem("hangowler_token");
    window.localStorage.removeItem("hangowler_state_v1");
    setConversations([]);
    setAuthToken("");
    setUserId("");
    setActiveChatId(null);
    setProfile((prev) => ({ ...prev, isAuthenticated: false }));
  }

  function handleSignBackIn() {
    setProfile((prev) => ({ ...prev, isAuthenticated: true }));
    setActiveTab("chats");
  }

  const [systemTheme, setSystemTheme] = useState<"dark" | "light">(() =>
    window.matchMedia?.("(prefers-color-scheme: light)").matches ? "light" : "dark"
  );
  const effectiveTheme = preferences.theme === "system" ? systemTheme : preferences.theme;

  useEffect(() => {
    if (!window.matchMedia) return;
    const media = window.matchMedia("(prefers-color-scheme: light)");
    const update = () => setSystemTheme(media.matches ? "light" : "dark");
    update();
    media.addEventListener?.("change", update);
    return () => media.removeEventListener?.("change", update);
  }, []);

  if (authLoading) return <div className="hangowler-signed-out"><h2>HangOwler</h2><p>Checking your secure session…</p></div>;

  if (!profile.isAuthenticated) {
    return (
      <div className="hangowler-signed-out auth-premium">
        <div className="auth-orb auth-orb-one" />
        <div className="auth-orb auth-orb-two" />
        <label className="auth-language" aria-label="Choose language"><span>◎</span><select value={authLanguage} onChange={e => changeAuthLanguage(e.target.value as AuthLanguage)}><option value="en">English</option><option value="sw">Kiswahili</option><option value="fr">Français</option><option value="ar">العربية</option><option value="pt">Português</option><option value="es">Español</option></select><span>⌄</span></label>
        <header className="auth-brand">
          <div className="auth-mascot" aria-hidden="true"><span>🦉</span><i>•••</i></div>
          <h1><span>Hang</span><strong>Owler</strong></h1>
          <p>Connect <b>•</b> Chat <b>•</b> Belong</p>
        </header>
        <main className="auth-main">
          <h2>{authMode === "register" ? authText.create : authText.welcome}</h2>
          <p className="auth-intro">{authMode === "register" ? authText.join : authText.introLogin}</p>
          <section className="auth-methods">
            {(authMode === "login" || signupStep === 2) && (
              <>
                <div className="auth-provider-divider"><span>{authText.continue}</span></div>
                <div className="auth-provider-options">
                  <button className="auth-provider-button" type="button" disabled={authBusy} onClick={handleGoogleSignIn}>
                    <span className="auth-provider-icon google-provider-icon" aria-hidden="true">G</span><span>{authText.google}</span><b>›</b>
                  </button>
                </div>
                <div className="auth-provider-divider auth-or-divider"><span>{authText.orEmail}</span></div>
              </>
            )}
            <form className="auth-form-premium" onSubmit={handleAuthSubmit}>
              {authMode === "register" && signupStep === 1 ? (
                <input type="email" inputMode="email" autoComplete="email" value={authUsername} onChange={e => setAuthUsername(e.target.value)} placeholder={authText.email} required />
              ) : (
                <>
                  {authMode === "login" && <input value={authUsername} onChange={e => setAuthUsername(e.target.value)} placeholder={authText.emailOrUsername} autoComplete="username" required />}
                  <input type="password" value={authPassword} onChange={e => setAuthPassword(e.target.value)} placeholder={authText.password} minLength={8} autoComplete={authMode === "register" ? "new-password" : "current-password"} required />
                </>
              )}
              {authError && <p className="auth-error" role="alert">{authError}</p>}
              <button className="auth-primary-button" type="submit" disabled={authBusy}>
                <span>{authBusy ? authText.wait : authMode === "register" ? (signupStep === 1 ? authText.continueEmail : authText.createAccount) : authText.signIn}</span><b>›</b>
              </button>
            </form>
            {authMode === "register" && signupStep === 2 && <button className="auth-back-button" type="button" onClick={() => { setSignupStep(1); setAuthPassword(""); setAuthError(""); }}>{authText.back}</button>}
          </section>
          <button className="auth-switch-button" type="button" onClick={() => { setAuthMode(authMode === "register" ? "login" : "register"); setSignupStep(1); setAuthPassword(""); setAuthError(""); }}>
            {authMode === "register" ? <>{authText.existing} <strong>{authText.signIn} ›</strong></> : <>{authText.newUser} <strong>{authText.createAccount} ›</strong></>}
          </button>
        </main>
        <div className="auth-wave auth-wave-one" /><div className="auth-wave auth-wave-two" />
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
                {activeConversation.isGroup && <button type="button" role="menuitem" onClick={async () => {
                  try {
                    const data = await api(`/api/conversations/${activeConversation.id}/members`);
                    const names = (data.members ?? []).map((member: { displayName: string; username: string }) => `${member.displayName} (@${member.username})`);
                    alert(names.length ? `Group members:\n${names.join("\n")}` : "No members found.");
                    setMenuOpen(false);
                  } catch (error) { alert(error instanceof Error ? error.message : "Could not load group members."); }
                }}>View members</button>}
                {activeConversation.isGroup && <button type="button" role="menuitem" onClick={async () => {
                  const username = window.prompt("Enter the HangOwler @username to invite:");
                  if (!username) return;
                  try { await api(`/api/conversations/${activeConversation.id}/members`, { method: "POST", body: JSON.stringify({ username }) }); alert("Member added to the group."); setMenuOpen(false); }
                  catch (error) { alert(error instanceof Error ? error.message : "Could not invite this person."); }
                }}>Invite member</button>}
                {!authToken && <button
                  type="button"
                  role="menuitem"
                  onClick={() => handleClearMessages(activeConversation.id)}
                >
                  Clear messages
                </button>}
                <button
                  type="button"
                  role="menuitem"
                  onClick={() => handleDeleteConversation(activeConversation.id)}
                >
                  {authToken ? "Leave conversation" : "Delete conversation"}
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

        <div className="location-share-tools">
          <button type="button" onClick={() => { setLocationStatus(""); setLocationSharing(true); }}>Share live location</button>
          {locationSharing && <button type="button" onClick={stopLocationSharing}>Stop sharing</button>}
          {locationStatus && <small role="status">{locationStatus}</small>}
          {sharedLocations.map(location => <div key={location.id}>
            <strong>{location.owner_id === userId ? "Your live location" : `${location.display_name}'s live location`}</strong>
            <a href={`https://www.google.com/maps?q=${location.latitude},${location.longitude}`} target="_blank" rel="noreferrer">View on map</a>
            <small>Expires {new Date(location.expires_at).toLocaleTimeString()}</small>
          </div>)}
        </div>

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
      data-theme={effectiveTheme}
      style={{ ["--app-accent" as string]: preferences.accentColor } as React.CSSProperties}
      className={`hangowler-main ${preferences.compactMode ? "is-compact" : ""}`}
    >
      {activeTab === "chats" && (
        <section className="chats-screen chats-screen-redesign">
          <header className="top-bar chats-top-redesign">
            <div><h1>Chats</h1><p>All active conversations</p></div>
            <button type="button" onClick={() => { setCreatingChat(true); setNewChatName(""); setNewChatIsGroup(false); setActiveTab("contacts"); }}><span aria-hidden="true">＋</span> New chat</button>
          </header>

          <div className="chat-search chat-search-redesign">
            <span aria-hidden="true">⌕</span>
            <input type="search" value={searchTerm} onChange={e => setSearchTerm(e.target.value)} placeholder="Search messages, people, or groups..." aria-label="Search chats and messages" />
          </div>

          <div className="filter-row chat-filter-redesign" role="group" aria-label="Chat filters">
            <button type="button" aria-pressed={filterType === "all"} className={filterType === "all" ? "active" : ""} onClick={() => setFilterType("all")}>All <span>{conversations.length}</span></button>
            <button type="button" aria-pressed={filterType === "private"} className={filterType === "private" ? "active" : ""} onClick={() => setFilterType("private")}>Private <span>{conversations.filter(chat => !chat.isGroup).length}</span></button>
            <button type="button" aria-pressed={filterType === "group"} className={filterType === "group" ? "active" : ""} onClick={() => setFilterType("group")}>Group <span>{conversations.filter(chat => chat.isGroup).length}</span></button>
          </div>


          {filteredConversations.length === 0 ? (
            <div className="empty-chats"><strong>{searchTerm.trim() ? "No matches found" : "No conversations yet"}</strong><p>{searchTerm.trim() ? "Try another name or message." : "Start a new chat to get things going."}</p></div>
          ) : (
            <ul className="thread-list thread-list-redesign">
              {filteredConversations.map((conv, index) => {
                const initials = conv.title.trim().split(/\s+/).slice(0, 2).map(part => part[0]?.toUpperCase() ?? "").join("");
                const latest = conv.messages[conv.messages.length - 1];
                return <li key={conv.id}>
                  <button type="button" className="thread-item thread-item-redesign" onClick={() => openConversation(conv.id)}>
                    <span className={`thread-avatar thread-avatar-${index % 5}`}>{initials || "?"}{conv.isGroup && <small>GRP</small>}</span>
                    <span className="thread-copy"><strong>{conv.title}</strong><span>{conv.lastMessage || "No messages yet"}</span></span>
                    <span className="thread-meta">{latest?.timestamp ? <time>{latest.timestamp}</time> : null}</span>
                  </button>
                </li>;
              })}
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
          <header className="top-bar contacts-top">
            <div><h1>Contacts</h1><p>Find people to chat with</p></div>
            <span className="sync-pill">Contacts</span>
          </header>
          {creatingChat ? (
            <div className="contact-picker">
              <div className="contact-picker-heading">
                <span className="contact-picker-kicker">HANGOWLER DIRECTORY</span>
                <h2>Who do you want to talk to?</h2>
                <p>Start a private conversation or bring people together.</p>
              </div>
              <div className="contact-picker-actions">
                <button type="button" className={newChatIsGroup ? "contact-action selected" : "contact-action"} onClick={() => { setNewChatIsGroup(true); setNewChatName(""); }}>
                  <span className="contact-action-icon">＋</span>
                  <span><strong>New group</strong><small>Create a space for your people</small></span>
                  <span className="contact-action-arrow">›</span>
                </button>
                <button type="button" className={!newChatIsGroup ? "contact-action selected" : "contact-action"} onClick={() => { setNewChatIsGroup(false); setNewChatName(""); }}>
                  <span className="contact-action-icon">◉</span>
                  <span><strong>Private chat</strong><small>Message someone one-to-one</small></span>
                  <span className="contact-action-arrow">›</span>
                </button>
              </div>
              {newChatIsGroup ? (
                <form className="contact-picker-form" onSubmit={handleCreateConversation}>
                  <label>Group name<input type="text" value={newChatName} onChange={e => setNewChatName(e.target.value)} placeholder="Give your group a name..." /></label>
                  <p className="contact-picker-hint">You can invite people after creating the group.</p>
                  <button className="contact-start-button" type="submit">Create group</button>
                </form>
              ) : (
                <form className="contact-directory" onSubmit={handleCreateConversation}>
                  <label className="contact-directory-search"><span>⌕</span><input type="search" value={newChatName} onChange={e => setNewChatName(e.target.value)} placeholder="Search name or @username..." /></label>
                  {userSearchLoading && <p className="contact-picker-hint">Searching HangOwler…</p>}
                  {newChatName.trim().length < 2 && <div className="contact-directory-empty"><strong>Find your people</strong><p>Type at least 2 letters to discover HangOwler users.</p></div>}
                  {!userSearchLoading && newChatName.trim().length >= 2 && userSearchResults.length === 0 && <div className="contact-directory-empty"><strong>No people found</strong><p>Try another name or username.</p></div>}
                  <div className="contact-directory-list">
                    {userSearchResults.map(person => <button type="button" className="contact-person-row" key={person.id} onClick={() => { setNewChatName(person.username); }}>
                      <span className="contact-person-avatar">{person.displayName.trim().charAt(0).toUpperCase()}</span>
                      <span className="contact-person-info"><strong>{person.displayName}</strong><small>@{person.username}</small></span>
                      <span className="contact-person-arrow">›</span>
                    </button>)}
                  </div>
                  {userSearchResults.some(person => person.username === newChatName.replace(/^@/, "").toLowerCase()) && <button className="contact-start-button" type="submit">Start private chat</button>}
                </form>
              )}
              <button className="contact-cancel-button" type="button" onClick={() => { setCreatingChat(false); setNewChatName(""); }}>Cancel</button>
            </div>
          ) : (
            <div className="contacts-welcome">
              <div className="contacts-welcome-icon">✦</div>
              <h2>Your HangOwler people</h2>
              <p>Find someone to message or start a group conversation.</p>
              <button type="button" onClick={() => { setCreatingChat(true); setNewChatName(""); setNewChatIsGroup(false); }}>＋ New chat</button>
            </div>
          )}
        </section>
      )}

      {activeTab === "settings" && (
        <section className="settings-screen settings-screen-premium" style={{ ["--settings-accent" as string]: preferences.accentColor } as React.CSSProperties}>
          <header className="settings-heading"><div className="settings-heading-icon">⚙</div><div><h1>Settings</h1><p>Customize your HangOwler experience</p></div></header>
          <div className="settings-content">
            <section className="settings-card"><div className="settings-card-heading"><span className="settings-card-icon">♧</span><div><h2>Notifications</h2><p>Choose what you want to be notified about</p></div></div>
              <div className="settings-option"><div><strong>Message notifications</strong><small>Get notified about new messages</small></div><label className="settings-switch"><input type="checkbox" checked={preferences.notificationsEnabled} onChange={async e => { const enabled=e.target.checked; if(enabled && "Notification" in window && Notification.permission!=="granted"){const permission=await Notification.requestPermission();if(permission!=="granted"){setPreferences(p=>({...p,notificationsEnabled:false}));alert("Notifications were not allowed. You can enable them in browser settings.");return;}} if(enabled && !("Notification" in window)){alert("This browser does not support notifications.");return;} try{if(!authToken)throw new Error("Sign in to enable device notifications.");await setPushSubscription(authToken,enabled);setPreferences(p=>({...p,notificationsEnabled:enabled}));}catch(error){setPreferences(p=>({...p,notificationsEnabled:false}));alert(error instanceof Error?error.message:"Notification setup failed.");} }}/><span/></label></div>
              <div className="settings-option settings-option-muted"><div><strong>Event reminders</strong><small>Hangout reminders will be available soon</small></div><span className="settings-soon">Coming soon</span></div>
              <div className="settings-option settings-option-muted"><div><strong>New Hangout invites</strong><small>Invite alerts will be available soon</small></div><span className="settings-soon">Coming soon</span></div>
              <div className="settings-option settings-option-muted"><div><strong>Marketing updates</strong><small>Optional product news and announcements</small></div><span className="settings-soon">Coming soon</span></div></section>
            <section className="settings-card"><div className="settings-card-heading"><span className="settings-card-icon">♢</span><div><h2>Privacy &amp; Visibility</h2><p>Manage your messaging preferences</p></div></div>
              <div className="settings-option"><div><strong>Send read receipts</strong><small>Save your read receipt preference</small></div><label className="settings-switch"><input type="checkbox" checked={preferences.readReceipts} onChange={e=>setPreferences(p=>({...p,readReceipts:e.target.checked}))}/><span/></label></div>
              <button className="settings-link-row" type="button" onClick={()=>setActiveTab("profile")}><span><strong>Online status</strong><small>Manage your availability on your profile</small></span><b>›</b></button>
              <div className="settings-option settings-option-muted"><div><strong>Profile visibility</strong><small>Visibility controls are not available yet</small></div><span className="settings-soon">Coming soon</span></div></section>
            <section className="settings-card"><div className="settings-card-heading"><span className="settings-card-icon">▦</span><div><h2>Hangout Preferences</h2><p>Your default hangout settings</p></div></div>
              <div className="settings-option settings-option-muted"><div><strong>Default hangout type</strong><small>Group hangout</small></div><span className="settings-soon">Coming soon</span></div>
              <div className="settings-option settings-option-muted"><div><strong>Maximum participants</strong><small>Participant limits will be configurable later</small></div><span className="settings-soon">Coming soon</span></div></section>
            <section className="settings-card"><div className="settings-card-heading"><span className="settings-card-icon">◉</span><div><h2>Appearance</h2><p>Personalize the look and feel</p></div></div>
              <div className="settings-theme-row"><strong>Theme</strong><div className="settings-theme-choice" role="group" aria-label="Theme">{([{value:"dark",label:"☾ Dark"},{value:"light",label:"☀ Light"},{value:"system",label:"▣ System"}] as const).map(option=><button key={option.value} type="button" aria-pressed={preferences.theme===option.value} className={preferences.theme===option.value?"selected":""} onClick={()=>setPreferences(p=>({...p,theme:option.value}))}>{option.label}</button>)}</div></div>
              <div className="settings-colour-row"><strong>Accent colour</strong><div className="settings-colours" role="group" aria-label="Accent colour">{["#8b5cf6","#3568ff","#08b69a","#a7c900","#ff922e","#e12b88"].map(color=><button key={color} type="button" aria-label={"Use "+color+" accent"} aria-pressed={preferences.accentColor===color} className={preferences.accentColor===color?"selected":""} style={{backgroundColor:color}} onClick={()=>setPreferences(p=>({...p,accentColor:color}))}/>)}</div></div><p className="settings-footnote">Your colour choice is saved automatically on this device.</p></section>
            <section className="settings-card"><div className="settings-card-heading"><span className="settings-card-icon">⚒</span><div><h2>Advanced</h2><p>Fine-tune your experience</p></div></div>
              <div className="settings-option"><div><strong>Compact chat layout</strong><small>Show conversations with less spacing</small></div><label className="settings-switch"><input type="checkbox" checked={preferences.compactMode} onChange={e=>setPreferences(p=>({...p,compactMode:e.target.checked}))}/><span/></label></div>
              <button className="settings-action-row" type="button" onClick={()=>{const payload={exportedAt:new Date().toISOString(),conversations,preferences,profile};const file=new Blob([JSON.stringify(payload,null,2)],{type:"application/json"});const url=URL.createObjectURL(file);const link=document.createElement("a");link.href=url;link.download="hangowler-data.json";link.click();URL.revokeObjectURL(url);}}><span><strong>Export your data</strong><small>Download a copy of your local HangOwler data</small></span><b>Export</b></button>
              <button className="settings-action-row" type="button" onClick={handleExplicitSignOut}><span><strong>Sign out</strong><small>Sign out of this HangOwler account</small></span><b>Sign out</b></button></section>
            <button className="settings-about" type="button" onClick={()=>setSettingsView("support")}><span className="settings-about-icon">♡</span><span><strong>About HangOwler</strong><small>Version 1.0.0 · Made with ♥ for our community</small></span><b>›</b></button>
          </div>
          {settingsView==="support" && <div className="settings-support-panel"><div className="settings-support-heading"><h2>Help &amp; Support</h2><button type="button" onClick={()=>setSettingsView("menu")}>Close</button></div><p>Tell our support team what you need help with.</p><textarea rows={4} value={supportMessage} onChange={e=>setSupportMessage(e.target.value)} placeholder="Describe the issue..."/><a className="support-email" href={"mailto:support@hangowler.app?subject="+encodeURIComponent("HangOwler support")+"&body="+encodeURIComponent(supportMessage||"Hello HangOwler support, I need help with...")}>Email HangOwler Support</a></div>}
        </section>
      )}

      {activeTab === "profile" && (
        <section className="profile-screen profile-screen-redesign">
          <header className="top-bar profile-top profile-top-redesign">
            <div><h1>My Profile</h1><p>Manage your identity &amp; availability</p></div>
            <button type="button" onClick={() => {
              if (editingProfile) {
                const cleaned = nameDraft.trim();
                if (!cleaned) return;
                const save = async () => {
                  try {
                    if (authToken) await api("/api/auth/me", { method: "PATCH", body: JSON.stringify({ displayName: cleaned, bio: bioDraft.trim() }) });
                    setProfile(prev => ({ ...prev, displayName: cleaned, bio: bioDraft.trim() }));
                    setEditingProfile(false);
                  } catch (error) { alert(error instanceof Error ? error.message : "Profile could not be saved."); }
                };
                void save();
              } else {
                setNameDraft(profile.displayName);
                setBioDraft(profile.bio ?? "");
                setEditingProfile(true);
              }
            }}>{editingProfile ? "Save Profile" : "Edit Profile"}</button>
          </header>

          <div className="profile-stats-card">
            <div><b>{conversations.length}</b><small>Active Chats</small></div>
            <div><b>{conversations.reduce((sum, chat) => sum + chat.messages.length, 0)}</b><small>Messages</small></div>
            <div><b>{conversations.filter(chat => chat.isGroup).length}</b><small>Groups</small></div>
          </div>

          <div className="profile-status-card">
            <strong>AVAILABILITY STATUS</strong>
            <div>
              {(["Online", "Away", "Busy"] as const).map(status => (
                <button key={status} type="button" className={profile.status === status ? "selected" : ""} onClick={() => setProfile(prev => ({ ...prev, status }))}>
                  <span className={`status-dot ${status.toLowerCase()}`}/>{status}
                </button>
              ))}
            </div>
          </div>

          <form className="profile-form-card profile-form-redesign" onSubmit={async (e) => {
            e.preventDefault();
            const cleaned = nameDraft.trim();
            if (!cleaned) return;
            try {
              if (authToken) await api("/api/auth/me", { method: "PATCH", body: JSON.stringify({ displayName: cleaned, bio: bioDraft.trim() }) });
              setProfile(prev => ({ ...prev, displayName: cleaned, bio: bioDraft.trim() }));
              setEditingProfile(false);
            } catch (error) { alert(error instanceof Error ? error.message : "Profile could not be saved."); }
          }}>
            <label><span>Display Name</span><input type="text" value={editingProfile ? nameDraft : profile.displayName} onChange={e => setNameDraft(e.target.value)} readOnly={!editingProfile} maxLength={40} /></label>
            <label><span>Username Handle</span><input type="text" value={`@${profile.username}`} readOnly /></label>
            <label><span>Bio / Custom Status</span><textarea rows={3} value={editingProfile ? bioDraft : (profile.bio ?? "")} onChange={e => setBioDraft(e.target.value)} readOnly={!editingProfile} maxLength={160} placeholder="Add a little about yourself..." /></label>
            <div className="profile-info-row"><small>ACCOUNT EMAIL</small><strong>{profile.username.includes("@") ? profile.username : "Email not added"}</strong></div>
            {editingProfile && <button className="profile-cancel" type="button" onClick={() => { setNameDraft(profile.displayName); setBioDraft(profile.bio ?? ""); setEditingProfile(false); }}>Cancel Editing</button>}
          </form>

          <button type="button" className="profile-signout" onClick={handleExplicitSignOut}>⇥ &nbsp; Sign Out of HangOwler</button>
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
            <span className={`nav-icon nav-icon-${key}`} aria-hidden="true">
              {key === "chats" && <svg viewBox="0 0 24 24"><path d="M21 11.5a8.4 8.4 0 0 1-.9 3.8 8.5 8.5 0 0 1-7.6 4.7 8.4 8.4 0 0 1-3.8-.9L3 21l1.9-5.7a8.4 8.4 0 0 1-.9-3.8 8.5 8.5 0 0 1 4.7-7.6 8.4 8.4 0 0 1 3.8-.9h.5a8.5 8.5 0 0 1 8 8v.5Z"/></svg>}
              {key === "calls" && <svg viewBox="0 0 24 24"><path d="M22 16.9v3a2 2 0 0 1-2.2 2 19.8 19.8 0 0 1-8.6-3.1 19.4 19.4 0 0 1-6-6A19.8 19.8 0 0 1 2.1 4.2 2 2 0 0 1 4.1 2h3a2 2 0 0 1 2 1.7l.5 3a2 2 0 0 1-.6 1.7L7.1 10.3a16 16 0 0 0 6 6l1.9-1.9a2 2 0 0 1 1.7-.6l3 .5a2 2 0 0 1 2.3 2.6Z"/></svg>}
              {key === "contacts" && <svg viewBox="0 0 24 24"><path d="M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8ZM20 8v6M23 11h-6"/></svg>}
              {key === "settings" && <svg viewBox="0 0 24 24"><path d="M9.7 2.8h4.6l.55 2.25a7.4 7.4 0 0 1 1.55.9l2.2-.7 2.3 4-1.65 1.65a7.4 7.4 0 0 1 0 1.8l1.65 1.65-2.3 4-2.2-.7a7.4 7.4 0 0 1-1.55.9L14.3 20.8H9.7l-.55-2.25a7.4 7.4 0 0 1-1.55-.9l-2.2.7-2.3-4 1.65-1.65a7.4 7.4 0 0 1 0-1.8L3.1 9.25l2.3-4 2.2.7a7.4 7.4 0 0 1 1.55-.9L9.7 2.8Z"/><circle cx="12" cy="11.8" r="3"/></svg>}
              {key === "profile" && <svg viewBox="0 0 24 24"><circle cx="12" cy="8" r="3.5"/><path d="M5 21a7 7 0 0 1 14 0"/></svg>}
            </span>
            <span className="nav-label">{label}</span>
          </button>
        ))}
      </nav>
    </div>
  );
}
