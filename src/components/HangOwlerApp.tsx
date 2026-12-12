import { checkForAppUpdate } from "../appUpdate";
import { checkNativeApkUpdate } from "../nativeApkUpdater";
import { UpdateCenter } from "./UpdateCenter";
import { UPDATE_TEXT } from "../updateText";
import { CHAT_TEXT } from "../chatText";
import { CONTACTS_TEXT, GOOGLE_SETUP_TEXT } from "../contactsText";
import React, { useEffect, useMemo, useRef, useState } from "react";
import { initializeApp } from "firebase/app";
import { getAuth, createUserWithEmailAndPassword, signInWithEmailAndPassword, sendEmailVerification, sendPasswordResetEmail, GoogleAuthProvider, signInWithPopup, signOut, browserLocalPersistence, setPersistence } from "firebase/auth";
import { Capacitor, registerPlugin } from "@capacitor/core";
type HangOwlerNativeRinger = { startIncomingAlert(): Promise<void>; stopIncomingAlert(): Promise<void>; openNotificationSettings(): Promise<void>; openRingtoneSettings(): Promise<void>; openNotificationChannelSettings(options: { channelId: string }): Promise<void> };
const HangOwlerRinger = registerPlugin<HangOwlerNativeRinger>("HangOwlerPush");
import { FirebaseAuthentication } from "@capacitor-firebase/authentication";
import { firebaseConfig } from "../firebase";
import { CallController, type CallState } from "../calls";
import { CallOverlay } from "./CallOverlay";
import { callText } from "../callText";
import { APP_LANGUAGES, LANGUAGE_LABELS, resolveAppLanguage, withLanguageFallback, type AppLanguage } from "../language";
import { APP_TRANSLATIONS_ASIAN } from "../appLanguageText";
import { AUTH_EXTRA_ASIAN, AUTH_TRANSLATIONS_ASIAN, CHANNEL_TRANSLATIONS_ASIAN, GROUP_PANEL_TRANSLATIONS_ASIAN } from "../secondaryLanguageText";

const firebaseApp = initializeApp(firebaseConfig);
const firebaseAuth = getAuth(firebaseApp);
// Persist the Firebase refresh credential across app restarts so the backend session can be restored if the HttpOnly cookie is cleared by the Android WebView.
const firebasePersistenceReady = setPersistence(firebaseAuth, browserLocalPersistence);

// Android's bundled WebView has a localhost origin. Route API and realtime traffic to the beta Worker.
const API_BASE_URL = (((import.meta as ImportMeta & { env?: { VITE_API_BASE_URL?: string } }).env?.VITE_API_BASE_URL) ?? "").replace(/\/+$/, "");
function apiUrl(path: string): string {
  return API_BASE_URL ? new URL(path, API_BASE_URL + "/").toString() : path;
}

import {
  type AppPreferences,
  type Conversation,
  loadHangOwlerState,
  saveHangOwlerState,
  type UserProfileData,
} from "./hangowlerStore";

type TabKey = "chats" | "calls" | "contacts" | "settings" | "profile";
type FilterType = "all" | "private" | "group" | "archived";
type SettingsSubView = "menu" | "notifications" | "sounds" | "privacy" | "appearance" | "language" | "advanced" | "support" | "updates";
type CallHistoryEntry = { callId:string; conversationId:string; peerId:string; peerName:string; media:"audio"|"video"; direction:"incoming"|"outgoing"; startedAt:number; endedAt:number; connectedAt:number|null; error:string|null };
type CallHistoryFilter = "all" | "missed" | "recent";
class ApiError extends Error {
  constructor(message: string, readonly status: number) {
    super(message);
    this.name = "ApiError";
  }
}
function decodeVapidKey(value: string): Uint8Array {
  const padded = value.replace(/-/g, "+").replace(/_/g, "/") + "===".slice((value.length + 3) % 4);
  return Uint8Array.from(atob(padded), (char) => char.charCodeAt(0));
}


export type AuthLanguage = AppLanguage;
const AUTH_TRANSLATIONS = withLanguageFallback<Record<string, string>>({
  en: { language: "English", create: "Create your account", welcome: "Welcome Back", join: "Join HangOwler and stay close to your people.", introLogin: "Sign in to pick up where your conversations left off.", continue: "Continue with", google: "Google", orEmail: "Or use email", name:"Your name", email: "Email address", emailOrUsername: "Email or username", password: "Password (at least 8 characters)", wait: "Please wait…", continueEmail: "Continue with Email", createAccount: "Create Account", signIn: "Sign In", back: "Back", existing: "Already have an account?", newUser: "New to HangOwler?", verify: "Account created! Check your inbox and verify your email, then sign in.", verifyRequired: "Please verify your email using the link we sent, then sign in again.", invalidEmail: "Enter a valid email address to continue.", forgotPassword: "Forgot password?", resetSent: "If an account uses that email, a password reset link has been sent. Check your inbox and spam folder.", resetEmailRequired: "Enter the email address linked to your account (not your username) first.", resetFailed: "Could not send a reset email. Check the address and try again." },
  sw: { language: "Kiswahili", create: "Fungua Akaunti", welcome: "Karibu Tena", join: "Jiunge na HangOwler na uanze kuzungumza na marafiki na familia.", introLogin: "Ingia ili kuendelea na mazungumzo yako.", continue: "Endelea kwa kutumia", google: "Google", orEmail: "Au tumia barua pepe", name:"Jina lako", email: "Anwani ya barua pepe", emailOrUsername: "Barua pepe au jina la mtumiaji", password: "Nenosiri (angalau herufi 8)", wait: "Subiri tafadhali…", continueEmail: "Endelea kwa Barua Pepe", createAccount: "Fungua Akaunti", signIn: "Ingia", back: "Rudi", existing: "Tayari una akaunti?", newUser: "Huna akaunti ya HangOwler?", verify: "Akaunti imeundwa! Angalia kikasha chako na uthibitishe barua pepe, kisha ingia.", verifyRequired: "Tafadhali thibitisha barua pepe kupitia kiungo tulichotuma, kisha ingia tena.", invalidEmail: "Weka anwani sahihi ya barua pepe ili kuendelea.", forgotPassword: "Umesahau nenosiri?", resetSent: "Ikiwa akaunti inatumia barua pepe hiyo, kiungo cha kubadilisha nenosiri kimetumwa. Angalia kikasha na barua taka.", resetEmailRequired: "Kwanza weka barua pepe iliyounganishwa na akaunti yako, si jina la mtumiaji.", resetFailed: "Imeshindikana kutuma barua pepe ya kurejesha nenosiri. Hakiki anwani ujaribu tena." },
  fr: { language: "Français", create: "Créer un compte", welcome: "Bon retour", join: "Rejoignez HangOwler et discutez avec vos amis et votre famille.", introLogin: "Connectez-vous pour retrouver vos conversations.", continue: "Continuer avec", google: "Google", orEmail: "Ou utiliser l’e-mail", name:"Votre nom", email: "Adresse e-mail", emailOrUsername: "E-mail ou nom d’utilisateur", password: "Mot de passe (8 caractères minimum)", wait: "Veuillez patienter…", continueEmail: "Continuer avec l’e-mail", createAccount: "Créer un compte", signIn: "Se connecter", back: "Retour", existing: "Vous avez déjà un compte ?", newUser: "Nouveau sur HangOwler ?", verify: "Compte créé ! Vérifiez votre boîte de réception, puis connectez-vous.", verifyRequired: "Veuillez vérifier votre adresse e-mail avec le lien envoyé, puis reconnectez-vous.", invalidEmail: "Saisissez une adresse e-mail valide.", forgotPassword: "Mot de passe oublié ?", resetSent: "Si un compte utilise cette adresse, un lien de réinitialisation a été envoyé. Vérifiez votre boîte de réception et les spams.", resetEmailRequired: "Saisissez d’abord l’adresse e-mail du compte, pas votre nom d’utilisateur.", resetFailed: "Impossible d’envoyer l’e-mail. Vérifiez l’adresse et réessayez." },
  ar: { language: "العربية", create: "إنشاء حساب", welcome: "مرحباً بعودتك", join: "انضم إلى HangOwler وابدأ الدردشة مع الأصدقاء والعائلة.", introLogin: "سجّل الدخول لمتابعة محادثاتك.", continue: "المتابعة باستخدام", google: "Google", orEmail: "أو استخدم البريد الإلكتروني", name:"اسمك", email: "عنوان البريد الإلكتروني", emailOrUsername: "البريد الإلكتروني أو اسم المستخدم", password: "كلمة المرور (8 أحرف على الأقل)", wait: "يرجى الانتظار…", continueEmail: "المتابعة بالبريد الإلكتروني", createAccount: "إنشاء حساب", signIn: "تسجيل الدخول", back: "رجوع", existing: "لديك حساب بالفعل؟", newUser: "جديد في HangOwler؟", verify: "تم إنشاء الحساب! تحقق من بريدك الإلكتروني ثم سجّل الدخول.", verifyRequired: "يرجى تأكيد بريدك الإلكتروني عبر الرابط المرسل ثم تسجيل الدخول مجدداً.", invalidEmail: "أدخل عنوان بريد إلكتروني صالحاً للمتابعة.", forgotPassword: "هل نسيت كلمة المرور؟", resetSent: "إذا كان هناك حساب يستخدم هذا البريد، فسيتم إرسال رابط إعادة التعيين. تحقق من الوارد والبريد العشوائي.", resetEmailRequired: "أدخل أولاً البريد الإلكتروني المرتبط بحسابك، وليس اسم المستخدم.", resetFailed: "تعذر إرسال رسالة الاستعادة. تحقق من العنوان وحاول مرة أخرى." },
  pt: { language: "Português", create: "Criar conta", welcome: "Bem-vindo de volta", join: "Entre no HangOwler e converse com amigos e familiares.", introLogin: "Entre para continuar suas conversas.", continue: "Continuar com", google: "Google", orEmail: "Ou use e-mail", name:"Seu nome", email: "Endereço de e-mail", emailOrUsername: "E-mail ou nome de usuário", password: "Senha (pelo menos 8 caracteres)", wait: "Aguarde…", continueEmail: "Continuar com e-mail", createAccount: "Criar conta", signIn: "Entrar", back: "Voltar", existing: "Já tem uma conta?", newUser: "Novo no HangOwler?", verify: "Conta criada! Verifique sua caixa de entrada e confirme seu e-mail.", verifyRequired: "Confirme seu e-mail pelo link enviado e entre novamente.", invalidEmail: "Digite um endereço de e-mail válido.", forgotPassword: "Esqueceu a senha?", resetSent: "Se uma conta usar esse e-mail, um link de redefinição foi enviado. Verifique a caixa de entrada e o spam.", resetEmailRequired: "Digite primeiro o e-mail associado à conta, não o nome de usuário.", resetFailed: "Não foi possível enviar o e-mail. Confira o endereço e tente novamente." },
  es: { language: "Español", create: "Crear cuenta", welcome: "Bienvenido de nuevo", join: "Únete a HangOwler y charla con amigos y familiares.", introLogin: "Inicia sesión para continuar tus conversaciones.", continue: "Continuar con", google: "Google", orEmail: "O usa tu correo", name:"Tu nombre", email: "Correo electrónico", emailOrUsername: "Correo o nombre de usuario", password: "Contraseña (mínimo 8 caracteres)", wait: "Espera…", continueEmail: "Continuar con correo", createAccount: "Crear cuenta", signIn: "Iniciar sesión", back: "Atrás", existing: "¿Ya tienes una cuenta?", newUser: "¿Nuevo en HangOwler?", verify: "¡Cuenta creada! Revisa tu correo y verifica tu dirección.", verifyRequired: "Verifica tu correo con el enlace que enviamos e inicia sesión de nuevo.", invalidEmail: "Introduce un correo electrónico válido.", forgotPassword: "¿Olvidaste tu contraseña?", resetSent: "Si una cuenta usa ese correo, se ha enviado un enlace para restablecer la contraseña. Revisa la bandeja de entrada y el spam.", resetEmailRequired: "Primero introduce el correo asociado a tu cuenta, no tu nombre de usuario.", resetFailed: "No se pudo enviar el correo. Comprueba la dirección e inténtalo de nuevo." }
});




const AUTH_EXTRA = withLanguageFallback<Record<string, string>>({
  en: { nameLabel: "Your name", emailLabel: "Email address", passwordLabel: "Password", hint8: "Use at least 8 characters", verifyNote: "We'll send you a link to verify your email.", nameRequired: "Enter your name to create an account.", usernameStep:"One last step to join the conversation", chooseUsername:"Choose your username", usernameIntro:"Your username is required to use HangOwler. Friends can find you with this public handle. Your email stays private.", publicUsername:"Public username", usernameHelp:"3–24 letters, numbers or underscores. You can change it later.", usernamePlaceholder:"e.g. owl_friend", usernameSaving:"Saving…", createUsername:"Create username", signOut:"Sign out", usernameInvalid:"Choose 3–24 characters using letters, numbers or underscores.", usernameSaveFailed:"Could not save your username.", showPassword: "Show", hidePassword: "Hide", or: "OR" },
  sw: { nameLabel: "Jina lako", emailLabel: "Barua pepe", passwordLabel: "Nenosiri", hint8: "Tumia angalau herufi 8", verifyNote: "Tutakutumia kiungo cha kuthibitisha barua pepe yako.", nameRequired: "Weka jina lako ili kufungua akaunti.", usernameStep:"Hatua ya mwisho kujiunga na mazungumzo", chooseUsername:"Chagua jina lako la mtumiaji", usernameIntro:"Jina la mtumiaji linahitajika kutumia HangOwler. Marafiki wanaweza kukupata kwa jina hili la umma. Barua pepe yako ni siri.", publicUsername:"Jina la mtumiaji la umma", usernameHelp:"Herufi, nambari au mistari ya chini 3–24. Unaweza kulibadilisha baadaye.", usernamePlaceholder:"mf. rafiki_owl", usernameSaving:"Inahifadhi…", createUsername:"Unda jina la mtumiaji", signOut:"Toka", usernameInvalid:"Chagua herufi, nambari au mistari ya chini 3–24.", usernameSaveFailed:"Imeshindikana kuhifadhi jina la mtumiaji.", showPassword: "Onyesha", hidePassword: "Ficha", or: "AU" },
  fr: { nameLabel: "Votre nom", emailLabel: "Adresse e-mail", passwordLabel: "Mot de passe", hint8: "Utilisez au moins 8 caractères", verifyNote: "Nous vous enverrons un lien pour vérifier votre e-mail.", nameRequired: "Saisissez votre nom pour créer un compte.", usernameStep:"Une dernière étape pour rejoindre la conversation", chooseUsername:"Choisissez votre nom d’utilisateur", usernameIntro:"Un nom d’utilisateur est nécessaire pour utiliser HangOwler. Vos amis peuvent vous trouver avec cet identifiant public. Votre e-mail reste privé.", publicUsername:"Nom d’utilisateur public", usernameHelp:"3 à 24 lettres, chiffres ou traits de soulignement. Modifiable plus tard.", usernamePlaceholder:"ex. ami_hibou", usernameSaving:"Enregistrement…", createUsername:"Créer le nom d’utilisateur", signOut:"Se déconnecter", usernameInvalid:"Choisissez 3 à 24 lettres, chiffres ou traits de soulignement.", usernameSaveFailed:"Impossible d’enregistrer le nom d’utilisateur.", showPassword: "Afficher", hidePassword: "Masquer", or: "OU" },
  ar: { nameLabel: "اسمك", emailLabel: "البريد الإلكتروني", passwordLabel: "كلمة المرور", hint8: "استخدم 8 أحرف على الأقل", verifyNote: "سنرسل لك رابطًا لتأكيد بريدك الإلكتروني.", nameRequired: "أدخل اسمك لإنشاء حساب.", usernameStep:"خطوة أخيرة للانضمام إلى المحادثة", chooseUsername:"اختر اسم المستخدم", usernameIntro:"اسم المستخدم مطلوب لاستخدام HangOwler. يمكن لأصدقائك العثور عليك بهذا المعرّف العام. بريدك الإلكتروني يظل خاصاً.", publicUsername:"اسم المستخدم العام", usernameHelp:"من 3 إلى 24 حرفاً أو رقماً أو شرطة سفلية. يمكنك تغييره لاحقاً.", usernamePlaceholder:"مثال: owl_friend", usernameSaving:"جارٍ الحفظ…", createUsername:"إنشاء اسم المستخدم", signOut:"تسجيل الخروج", usernameInvalid:"اختر من 3 إلى 24 حرفاً أو رقماً أو شرطة سفلية.", usernameSaveFailed:"تعذر حفظ اسم المستخدم.", showPassword: "إظهار", hidePassword: "إخفاء", or: "أو" },
  pt: { nameLabel: "Seu nome", emailLabel: "Endereço de e-mail", passwordLabel: "Senha", hint8: "Use pelo menos 8 caracteres", verifyNote: "Enviaremos um link para verificar seu e-mail.", nameRequired: "Digite seu nome para criar uma conta.", usernameStep:"Só mais uma etapa para entrar na conversa", chooseUsername:"Escolha seu nome de usuário", usernameIntro:"Seu nome de usuário é necessário para usar o HangOwler. Seus amigos podem encontrar você por esse identificador público. Seu e-mail permanece privado.", publicUsername:"Nome de usuário público", usernameHelp:"De 3 a 24 letras, números ou sublinhados. Você pode alterar depois.", usernamePlaceholder:"ex.: amigo_coruja", usernameSaving:"Salvando…", createUsername:"Criar nome de usuário", signOut:"Sair", usernameInvalid:"Escolha de 3 a 24 letras, números ou sublinhados.", usernameSaveFailed:"Não foi possível salvar seu nome de usuário.", showPassword: "Mostrar", hidePassword: "Ocultar", or: "OU" },
  es: { nameLabel: "Tu nombre", emailLabel: "Correo electrónico", passwordLabel: "Contraseña", hint8: "Usa al menos 8 caracteres", verifyNote: "Te enviaremos un enlace para verificar tu correo.", nameRequired: "Introduce tu nombre para crear una cuenta.", usernameStep:"Un último paso para unirte a la conversación", chooseUsername:"Elige tu nombre de usuario", usernameIntro:"Necesitas un nombre de usuario para usar HangOwler. Tus amigos podrán encontrarte con este identificador público. Tu correo sigue siendo privado.", publicUsername:"Nombre de usuario público", usernameHelp:"De 3 a 24 letras, números o guiones bajos. Puedes cambiarlo después.", usernamePlaceholder:"p. ej. amigo_buho", usernameSaving:"Guardando…", createUsername:"Crear nombre de usuario", signOut:"Cerrar sesión", usernameInvalid:"Elige de 3 a 24 letras, números o guiones bajos.", usernameSaveFailed:"No se pudo guardar el nombre de usuario.", showPassword: "Mostrar", hidePassword: "Ocultar", or: "O" },
});


const APP_TRANSLATIONS = withLanguageFallback<Record<string, string>>({
  en: { chats:"Chats", calls:"Calls", contacts:"Contacts", settings:"Settings", profile:"Profile", newChat:"New chat",contactsWelcomeTitle:"Your HangOwler people",contactsWelcomeBody:"Find someone to message or start a group conversation.", activeConversations:"All active conversations", search:"Search messages, people, or groups...", all:"All", private:"Private", group:"Group", noMatches:"No matches found", noConversations:"No conversations yet", tryAnother:"Try another name or message.", startChat:"Start a new chat.", callingNext:"Audio and video calling", callingInfo:"Call your people with voice or video.", contactsHeading:"Find your people",contactsSubtitle:"Start a conversation or bring everyone together",searchPeople:"Search name or @username...",people:"People",messageAction:"Message",groupCtaTitle:"Bring your people together",groupCtaBody:"Create a group space for shared plans.",findPrompt:"Search for someone by name or @username to start a conversation.",chatsSubtitle:"Your people, all in one place",chatsSection:"YOUR CONVERSATIONS",callsSubtitle:"Stay connected, wherever you are",newCallSoon:"New call",allCalls:"All calls",missedCalls:"Missed",recentCalls:"Recent",today:"TODAY",profileHeading:"Your profile",profileSubtitle:"Your space, your people",settingsSubtitle:"Make HangOwler feel like yours",preferencesLabel:"PREFERENCES",accountLabel:"ACCOUNT",personalInfo:"Personal information",personalInfoHint:"Update your name and details",privacySecurity:"Privacy and security",privacySecurityHint:"Manage who can reach you",notificationSettings:"Notifications",notificationSettingsHint:"Choose what you hear about",helpSupport:"Help and support",helpSupportHint:"We are here if you need us",findPeople:"Discover your people", directory:"HANGOWLER DIRECTORY", who:"Who do you want to talk to?", privateOrGroup:"Start a private conversation or bring people together.", newGroup:"New group", createSpace:"Create a space for your people", privateChat:"Private chat", oneToOne:"Message someone one-to-one", groupName:"Group name", groupPlaceholder:"Give your group a name...", inviteLater:"You can invite people after creating the group.", createGroup:"Create group", searching:"Searching HangOwler…", typeTwo:"Type at least 2 letters to search.", noPeople:"No people found", tryName:"Try another name or username.", startPrivate:"Start private chat", cancel:"Cancel", customize:"Customize your HangOwler experience", notifications:"Notifications", notificationInfo:"Choose what you want to hear about", messageNotifications:"Message notifications", newMessages:"Get notified about new messages", eventReminders:"Event reminders", remindersSoon:"Hangout reminders will be available soon", invites:"Group invitations", invitesSoon:"Accept or decline group invitations in Contacts.", marketing:"Marketing updates", marketingInfo:"Optional product news and announcements", comingSoon:"Coming soon", privacy:"Privacy and visibility", privacyInfo:"Control your messaging preferences", readReceipts:"Send read receipts", saveReceipts:"Save your read receipt preference", onlineStatus:"Online status", manageAvailability:"Manage your availability on your profile", visibility:"Profile visibility", visibilitySoon:"Visibility controls are not available yet", publicProfile:"Public", privateProfile:"Private", visibilityHint:"Your profile appears in HangOwler search.", hangoutPrefs:"Hangout Preferences", hangoutInfo:"Your default hangout settings", hangoutType:"Default hangout type", groupHangout:"Group hangout", maxParticipants:"Maximum participants", participantInfo:"Set the maximum number of people in new groups.", appearance:"Appearance", appearanceInfo:"Theme, colour and chat layout", theme:"Theme", dark:"☾ Dark", light:"☀ Light", system:"▣ System", accent:"Accent colour", colourSaved:"Your selected colour is saved on this device.", advanced:"Advanced", advancedInfo:"Fine-tune your experience", compact:"Compact chat layout", compactInfo:"Show conversations with less spacing", export:"Export your data", exportInfo:"Download a copy of your local HangOwler data", signOut:"Sign out", signOutInfo:"Sign out of this HangOwler account", about:"About HangOwler", version:"Version 1.0.0 · Made with ♥ for our community", help:"Help and support", supportInfo:"Tell our support team what you need help with.", describeIssue:"Describe the issue...", emailSupport:"Email HangOwler Support", myProfile:"My Profile", identity:"Manage your identity & availability", editProfile:"Edit Profile", saveProfile:"Save Profile", activeChats:"Active Chats", messages:"Messages", groups:"Groups", availability:"AVAILABILITY STATUS", online:"Online", away:"Away", busy:"Busy", displayName:"Display Name", username:"Username Handle", bio:"Bio / Custom Status", addBio:"Add a little about yourself...", accountEmail:"ACCOUNT EMAIL", cancelEditing:"Cancel Editing", signOutProfile:"Sign Out of HangOwler", back:"Back", conversationOptions:"Conversation options", viewMembers:"View members", inviteMember:"Invite member", clearMessages:"Clear messages", leaveConversation:"Leave conversation", deleteConversation:"Delete conversation", closeMenu:"Close menu", shareLocation:"Share live location", stopSharing:"Stop sharing", yourLocation:"Your live location", viewMap:"View on map", openDownload:"Open / Download file", remove:"Remove", attach:"Attach", emoji:"Emoji", send:"Send", sendMessage:"Message", language:"Language" , loadingCallHistory: "{appText.loadingCallHistory}", noCallHistory: "No call history yet. Your calls will appear here on every device."},
  sw: { chats:"Gumzo", calls:"Simu", contacts:"Mawasiliano", settings:"Mipangilio", profile:"Wasifu", newChat:"Gumzo jipya",contactsWelcomeTitle:"Watu wako wa HangOwler",contactsWelcomeBody:"Tafuta mtu wa kumtumia ujumbe au anzisha mazungumzo ya kikundi.", activeConversations:"Mazungumzo yote yanayoendelea", search:"Tafuta ujumbe, watu au vikundi...", all:"Yote", private:"Binafsi", group:"Kikundi", noMatches:"Hakuna matokeo", noConversations:"Bado hakuna mazungumzo", tryAnother:"Jaribu jina au ujumbe mwingine.", startChat:"Anzisha gumzo jipya.", callingNext:"Kupiga simu kunakuja hivi karibuni", callingInfo:"Simu za sauti na video bado hazijaunganishwa. Historia ya simu itaonekana huduma ikiwashwa.", contactsHeading:"Tafuta watu wako",contactsSubtitle:"Anzisha mazungumzo au wakusanye wote pamoja",searchPeople:"Tafuta jina au @jina-la-mtumiaji...",people:"Watu",messageAction:"Ujumbe",groupCtaTitle:"Kusanya watu wako pamoja",groupCtaBody:"Unda kikundi kwa mipango ya pamoja.",findPrompt:"Tafuta mtu kwa jina au @jina-la-mtumiaji ili kuanza mazungumzo.",chatsSubtitle:"Watu wako, wote sehemu moja",chatsSection:"MAZUNGUMZO YAKO",callsSubtitle:"Endelea kuwasiliana popote ulipo",newCallSoon:"Simu mpya · Hivi karibuni",allCalls:"Simu zote",missedCalls:"Zilizokosa",recentCalls:"Za hivi karibuni",today:"LEO",profileHeading:"Wasifu wako",profileSubtitle:"Nafasi yako, watu wako",settingsSubtitle:"Fanya HangOwler iwe yako",preferencesLabel:"MAPENDELEO",accountLabel:"AKAUNTI",personalInfo:"Taarifa binafsi",personalInfoHint:"Sasisha jina na maelezo yako",privacySecurity:"Faragha na usalama",privacySecurityHint:"Dhibiti wanaoweza kukufikia",notificationSettings:"Arifa",notificationSettingsHint:"Chagua arifa unazotaka",helpSupport:"Msaada na usaidizi",helpSupportHint:"Tupo kukusaidia unapohitaji",findPeople:"Tafuta watu wa kuzungumza nao", directory:"SARAKA YA HANGOWLER", who:"Unataka kuzungumza na nani?", privateOrGroup:"Anzisha mazungumzo binafsi au unda kikundi.", newGroup:"Kikundi kipya", createSpace:"Tengeneza nafasi ya watu wako", privateChat:"Gumzo binafsi", oneToOne:"Mtumie mtu ujumbe binafsi", groupName:"Jina la kikundi", groupPlaceholder:"Weka jina la kikundi...", inviteLater:"Unaweza kuwaalika watu baada ya kuunda kikundi.", createGroup:"Unda kikundi", searching:"Inatafuta HangOwler…", typeTwo:"Andika angalau herufi 2 kutafuta watumiaji.", noPeople:"Hakuna watu waliopatikana", tryName:"Jaribu jina au jina la mtumiaji jingine.", startPrivate:"Anzisha gumzo binafsi", cancel:"Ghairi", customize:"Badilisha matumizi yako ya HangOwler", notifications:"Arifa", notificationInfo:"Chagua arifa unazotaka kupokea", messageNotifications:"Arifa za ujumbe", newMessages:"Pata arifa za ujumbe mpya", eventReminders:"Vikumbusho vya matukio", remindersSoon:"Vikumbusho vya Hangout vitapatikana baadaye", invites:"Mialiko ya vikundi", invitesSoon:"Kubali au kataa mialiko ya vikundi kwenye Mawasiliano.", marketing:"Taarifa za matangazo", marketingInfo:"Habari na matangazo ya hiari ya bidhaa", comingSoon:"Inakuja hivi karibuni", privacy:"Faragha na Mwonekano", privacyInfo:"Dhibiti mapendeleo ya ujumbe", readReceipts:"Tuma risiti za kusoma", saveReceipts:"Hifadhi chaguo la risiti za kusoma", onlineStatus:"Hali ya mtandaoni", manageAvailability:"Dhibiti upatikanaji wako kwenye wasifu", visibility:"Mwonekano wa wasifu", visibilitySoon:"Mipangilio ya mwonekano bado haipatikani", publicProfile:"Hadharani", privateProfile:"Binafsi", visibilityHint:"Wasifu wako utaonekana kwenye utafutaji wa HangOwler.", hangoutPrefs:"Mapendeleo ya Hangout", hangoutInfo:"Mipangilio yako ya kawaida ya Hangout", hangoutType:"Aina ya kawaida ya Hangout", groupHangout:"Hangout ya kikundi", maxParticipants:"Idadi ya juu ya washiriki", participantInfo:"Weka idadi ya juu ya watu katika vikundi vipya.", appearance:"Muonekano", appearanceInfo:"Binafsisha mwonekano wa programu", theme:"Mandhari", dark:"☾ Nyeusi", light:"☀ Nyeupe", system:"▣ Mfumo", accent:"Rangi ya msisitizo", colourSaved:"Rangi uliyochagua imehifadhiwa kwenye kifaa hiki.", advanced:"Ya Juu", advancedInfo:"Rekebisha matumizi yako", compact:"Muundo mfupi wa gumzo", compactInfo:"Onyesha mazungumzo kwa nafasi ndogo", export:"Hamisha data yako", exportInfo:"Pakua nakala ya data yako ya HangOwler", signOut:"Toka", signOutInfo:"Toka kwenye akaunti hii ya HangOwler", about:"Kuhusu HangOwler", version:"Toleo 1.0.0 · Imetengenezwa kwa ♥ kwa jamii yetu", help:"Msaada na Usaidizi", supportInfo:"Eleza timu yetu ya usaidizi unachohitaji.", describeIssue:"Eleza tatizo...", emailSupport:"Tuma barua kwa Usaidizi", myProfile:"Wasifu Wangu", identity:"Dhibiti utambulisho na upatikanaji wako", editProfile:"Hariri Wasifu", saveProfile:"Hifadhi Wasifu", activeChats:"Magumzo Hai", messages:"Ujumbe", groups:"Vikundi", availability:"HALI YA UPATIKANAJI", online:"Mtandaoni", away:"Sipo", busy:"Nina shughuli", displayName:"Jina la Kuonyesha", username:"Jina la Mtumiaji", bio:"Wasifu / Hali", addBio:"Andika machache kukuhusu...", accountEmail:"BARUA PEPE YA AKAUNTI", cancelEditing:"Ghairi Kuhariri", signOutProfile:"Toka HangOwler", back:"Rudi", conversationOptions:"Chaguo za mazungumzo", viewMembers:"Tazama wanachama", inviteMember:"Alika mwanachama", clearMessages:"Futa ujumbe", leaveConversation:"Ondoka kwenye mazungumzo", deleteConversation:"Futa mazungumzo", closeMenu:"Funga menyu", shareLocation:"Shiriki eneo la moja kwa moja", stopSharing:"Acha kushiriki", yourLocation:"Eneo lako la moja kwa moja", viewMap:"Tazama ramani", openDownload:"Fungua / Pakua faili", remove:"Ondoa", attach:"Ambatisha", emoji:"Emoji", send:"Tuma", sendMessage:"Ujumbe", language:"Lugha" , loadingCallHistory: "Inapakia historia ya simu…", noCallHistory: "Bado hakuna historia ya simu. Simu zako zitaonekana hapa kwenye vifaa vyote."},
  fr: { chats:"Discussions", calls:"Appels", contacts:"Contacts", settings:"Paramètres", profile:"Profil", newChat:"Nouvelle discussion",contactsWelcomeTitle:"Vos contacts HangOwler",contactsWelcomeBody:"Trouvez quelqu’un à qui écrire ou démarrez une conversation de groupe.", activeConversations:"Toutes les conversations actives", search:"Rechercher messages, personnes ou groupes...", all:"Tout", private:"Privé", group:"Groupe", noMatches:"Aucun résultat", noConversations:"Aucune conversation", tryAnother:"Essayez un autre nom ou message.", startChat:"Commencez une nouvelle discussion.", callingNext:"Les appels arrivent bientôt", callingInfo:"Les appels audio et vidéo ne sont pas encore disponibles. L’historique apparaîtra lorsqu’ils seront activés.", contactsHeading:"Trouvez vos proches",contactsSubtitle:"Démarrez une discussion ou réunissez tout le monde",searchPeople:"Rechercher un nom ou @identifiant...",people:"Personnes",messageAction:"Message",groupCtaTitle:"Réunissez vos proches",groupCtaBody:"Créez un groupe pour vos projets communs.",findPrompt:"Recherchez un nom ou un identifiant pour commencer une discussion.",chatsSubtitle:"Vos proches, réunis au même endroit",chatsSection:"VOS CONVERSATIONS",callsSubtitle:"Restez connecté où que vous soyez",newCallSoon:"Nouvel appel · Bientôt",allCalls:"Tous les appels",missedCalls:"Manqués",recentCalls:"Récents",today:"AUJOURD’HUI",profileHeading:"Votre profil",profileSubtitle:"Votre espace, vos proches",settingsSubtitle:"Personnalisez HangOwler",preferencesLabel:"PRÉFÉRENCES",accountLabel:"COMPTE",personalInfo:"Informations personnelles",personalInfoHint:"Mettez à jour votre nom et vos détails",privacySecurity:"Confidentialité et sécurité",privacySecurityHint:"Gérez qui peut vous contacter",notificationSettings:"Notifications",notificationSettingsHint:"Choisissez vos notifications",helpSupport:"Aide et assistance",helpSupportHint:"Nous sommes là pour vous aider",findPeople:"Trouver des personnes", directory:"ANNUAIRE HANGOWLER", who:"Avec qui souhaitez-vous parler ?", privateOrGroup:"Démarrez une discussion privée ou créez un groupe.", newGroup:"Nouveau groupe", createSpace:"Créer un espace pour vos proches", privateChat:"Discussion privée", oneToOne:"Écrire à une personne", groupName:"Nom du groupe", groupPlaceholder:"Nom de votre groupe...", inviteLater:"Vous pourrez inviter des personnes après la création.", createGroup:"Créer le groupe", searching:"Recherche sur HangOwler…", typeTwo:"Saisissez au moins 2 lettres pour rechercher.", noPeople:"Personne trouvé", tryName:"Essayez un autre nom ou identifiant.", startPrivate:"Démarrer une discussion privée", cancel:"Annuler", customize:"Personnalisez votre expérience HangOwler", notifications:"Notifications", notificationInfo:"Choisissez les notifications à recevoir", messageNotifications:"Notifications de messages", newMessages:"Recevoir les nouveaux messages", eventReminders:"Rappels d’événements", remindersSoon:"Les rappels Hangout seront bientôt disponibles", invites:"Invitations de groupe", invitesSoon:"Acceptez ou refusez les invitations dans Contacts.", marketing:"Actualités marketing", marketingInfo:"Actualités et annonces facultatives", comingSoon:"Bientôt disponible", privacy:"Confidentialité et visibilité", privacyInfo:"Gérez vos préférences de messagerie", readReceipts:"Accusés de lecture", saveReceipts:"Enregistrer votre préférence", onlineStatus:"Statut en ligne", manageAvailability:"Gérer votre disponibilité sur votre profil", visibility:"Visibilité du profil", visibilitySoon:"Les contrôles de visibilité ne sont pas encore disponibles", publicProfile:"Public", privateProfile:"Privé", visibilityHint:"Votre profil apparaît dans la recherche HangOwler.", hangoutPrefs:"Préférences Hangout", hangoutInfo:"Vos paramètres Hangout par défaut", hangoutType:"Type de Hangout par défaut", groupHangout:"Hangout de groupe", maxParticipants:"Nombre maximum de participants", participantInfo:"Définissez le nombre maximal de personnes dans les nouveaux groupes.", appearance:"Apparence", appearanceInfo:"Personnalisez l’apparence", theme:"Thème", dark:"☾ Sombre", light:"☀ Clair", system:"▣ Système", accent:"Couleur d’accent", colourSaved:"Votre couleur est enregistrée sur cet appareil.", advanced:"Avancé", advancedInfo:"Affinez votre expérience", compact:"Discussion compacte", compactInfo:"Réduire l’espacement des conversations", export:"Exporter vos données", exportInfo:"Télécharger une copie de vos données HangOwler", signOut:"Se déconnecter", signOutInfo:"Se déconnecter de ce compte HangOwler", about:"À propos de HangOwler", version:"Version 1.0.0 · Fait avec ♥ pour notre communauté", help:"Aide et assistance", supportInfo:"Indiquez à notre équipe comment vous aider.", describeIssue:"Décrivez le problème...", emailSupport:"Contacter l’assistance", myProfile:"Mon profil", identity:"Gérez votre identité et disponibilité", editProfile:"Modifier le profil", saveProfile:"Enregistrer le profil", activeChats:"Discussions actives", messages:"Messages", groups:"Groupes", availability:"ÉTAT DE DISPONIBILITÉ", online:"En ligne", away:"Absent", busy:"Occupé", displayName:"Nom affiché", username:"Nom d’utilisateur", bio:"Bio / Statut", addBio:"Parlez un peu de vous...", accountEmail:"E-MAIL DU COMPTE", cancelEditing:"Annuler la modification", signOutProfile:"Quitter HangOwler", back:"Retour", conversationOptions:"Options de conversation", viewMembers:"Voir les membres", inviteMember:"Inviter un membre", clearMessages:"Effacer les messages", leaveConversation:"Quitter la conversation", deleteConversation:"Supprimer la conversation", closeMenu:"Fermer le menu", shareLocation:"Partager la position en direct", stopSharing:"Arrêter le partage", yourLocation:"Votre position en direct", viewMap:"Voir la carte", openDownload:"Ouvrir / Télécharger", remove:"Retirer", attach:"Joindre", emoji:"Emoji", send:"Envoyer", sendMessage:"Message", language:"Langue" , loadingCallHistory: "Chargement de l’historique des appels…", noCallHistory: "Aucun historique d’appel pour le moment. Vos appels apparaîtront ici sur tous vos appareils."},
  ar: { chats:"المحادثات", calls:"المكالمات", contacts:"جهات الاتصال", settings:"الإعدادات", profile:"الملف الشخصي", newChat:"محادثة جديدة",contactsWelcomeTitle:"أشخاصك على HangOwler",contactsWelcomeBody:"ابحث عن شخص لمراسلته أو ابدأ محادثة جماعية.", activeConversations:"كل المحادثات النشطة", search:"ابحث عن الرسائل أو الأشخاص أو المجموعات...", all:"الكل", private:"خاص", group:"مجموعة", noMatches:"لا توجد نتائج", noConversations:"لا توجد محادثات بعد", tryAnother:"جرّب اسماً أو رسالة أخرى.", startChat:"ابدأ محادثة جديدة.", callingNext:"المكالمات قريباً", callingInfo:"المكالمات الصوتية والمرئية غير متاحة بعد. سيظهر السجل عند تفعيلها.", contactsHeading:"اعثر على أشخاصك",contactsSubtitle:"ابدأ محادثة أو اجمع الجميع معاً",searchPeople:"ابحث بالاسم أو @اسم المستخدم...",people:"الأشخاص",messageAction:"رسالة",groupCtaTitle:"اجمع أشخاصك معاً",groupCtaBody:"أنشئ مجموعة للخطط المشتركة.",findPrompt:"ابحث بالاسم أو اسم المستخدم لبدء محادثة.",chatsSubtitle:"أشخاصك، جميعهم في مكان واحد",chatsSection:"محادثاتك",callsSubtitle:"ابقَ على اتصال أينما كنت",newCallSoon:"مكالمة جديدة · قريباً",allCalls:"كل المكالمات",missedCalls:"الفائتة",recentCalls:"الأخيرة",today:"اليوم",profileHeading:"ملفك الشخصي",profileSubtitle:"مساحتك وأشخاصك",settingsSubtitle:"اجعل HangOwler يناسبك",preferencesLabel:"التفضيلات",accountLabel:"الحساب",personalInfo:"المعلومات الشخصية",personalInfoHint:"حدّث اسمك وتفاصيلك",privacySecurity:"الخصوصية والأمان",privacySecurityHint:"تحكم بمن يمكنه التواصل معك",notificationSettings:"الإشعارات",notificationSettingsHint:"اختر الإشعارات التي تصلك",helpSupport:"المساعدة والدعم",helpSupportHint:"نحن هنا لمساعدتك",findPeople:"ابحث عن أشخاص للدردشة", directory:"دليل HANGOWLER", who:"مع من تريد التحدث؟", privateOrGroup:"ابدأ محادثة خاصة أو أنشئ مجموعة.", newGroup:"مجموعة جديدة", createSpace:"أنشئ مساحة لأصدقائك", privateChat:"محادثة خاصة", oneToOne:"راسل شخصاً واحداً", groupName:"اسم المجموعة", groupPlaceholder:"اكتب اسم المجموعة...", inviteLater:"يمكنك دعوة الأشخاص بعد إنشاء المجموعة.", createGroup:"إنشاء مجموعة", searching:"جارٍ البحث في HangOwler…", typeTwo:"اكتب حرفين على الأقل للبحث.", noPeople:"لم يتم العثور على أشخاص", tryName:"جرّب اسماً آخر.", startPrivate:"بدء محادثة خاصة", cancel:"إلغاء", customize:"خصص تجربة HangOwler", notifications:"الإشعارات", notificationInfo:"اختر الإشعارات التي تريد تلقيها", messageNotifications:"إشعارات الرسائل", newMessages:"تلقي إشعار بالرسائل الجديدة", eventReminders:"تذكيرات الأحداث", remindersSoon:"تذكيرات Hangout قريباً", invites:"دعوات المجموعات", invitesSoon:"اقبل دعوات المجموعات أو ارفضها من جهات الاتصال.", marketing:"تحديثات تسويقية", marketingInfo:"أخبار وإعلانات اختيارية", comingSoon:"قريباً", privacy:"الخصوصية والظهور", privacyInfo:"إدارة تفضيلات المراسلة", readReceipts:"إيصالات القراءة", saveReceipts:"حفظ تفضيل إيصالات القراءة", onlineStatus:"حالة الاتصال", manageAvailability:"إدارة التوفر في ملفك الشخصي", visibility:"ظهور الملف الشخصي", visibilitySoon:"إعدادات الظهور غير متاحة بعد", publicProfile:"عام", privateProfile:"خاص", visibilityHint:"يظهر ملفك الشخصي في بحث HangOwler.", hangoutPrefs:"تفضيلات Hangout", hangoutInfo:"إعدادات Hangout الافتراضية", hangoutType:"نوع Hangout الافتراضي", groupHangout:"Hangout جماعي", maxParticipants:"الحد الأقصى للمشاركين", participantInfo:"حدد الحد الأقصى للأشخاص في المجموعات الجديدة.", appearance:"المظهر", appearanceInfo:"خصص شكل التطبيق", theme:"السمة", dark:"☾ داكن", light:"☀ فاتح", system:"▣ النظام", accent:"لون التمييز", colourSaved:"تم حفظ اللون على هذا الجهاز.", advanced:"متقدم", advancedInfo:"اضبط تجربتك", compact:"تخطيط دردشة مضغوط", compactInfo:"تقليل المسافات بين المحادثات", export:"تصدير بياناتك", exportInfo:"تنزيل نسخة من بيانات HangOwler", signOut:"تسجيل الخروج", signOutInfo:"تسجيل الخروج من هذا الحساب", about:"حول HangOwler", version:"الإصدار 1.0.0 · صُنع ♥ لمجتمعنا", help:"المساعدة والدعم", supportInfo:"أخبر فريق الدعم بما تحتاج إليه.", describeIssue:"صف المشكلة...", emailSupport:"راسل دعم HangOwler", myProfile:"ملفي الشخصي", identity:"إدارة هويتك وحالتك", editProfile:"تعديل الملف الشخصي", saveProfile:"حفظ الملف الشخصي", activeChats:"المحادثات النشطة", messages:"الرسائل", groups:"المجموعات", availability:"حالة التوفر", online:"متصل", away:"بعيد", busy:"مشغول", displayName:"الاسم المعروض", username:"اسم المستخدم", bio:"نبذة / الحالة", addBio:"اكتب نبذة قصيرة عنك...", accountEmail:"البريد الإلكتروني للحساب", cancelEditing:"إلغاء التعديل", signOutProfile:"تسجيل الخروج من HangOwler", back:"رجوع", conversationOptions:"خيارات المحادثة", viewMembers:"عرض الأعضاء", inviteMember:"دعوة عضو", clearMessages:"مسح الرسائل", leaveConversation:"مغادرة المحادثة", deleteConversation:"حذف المحادثة", closeMenu:"إغلاق القائمة", shareLocation:"مشاركة الموقع المباشر", stopSharing:"إيقاف المشاركة", yourLocation:"موقعك المباشر", viewMap:"عرض الخريطة", openDownload:"فتح / تنزيل الملف", remove:"إزالة", attach:"إرفاق", emoji:"رمز تعبيري", send:"إرسال", sendMessage:"رسالة", language:"اللغة" , loadingCallHistory: "جارٍ تحميل سجل المكالمات…", noCallHistory: "لا يوجد سجل مكالمات بعد. ستظهر مكالماتك هنا على جميع أجهزتك."},
  pt: { chats:"Conversas", calls:"Chamadas", contacts:"Contatos", settings:"Configurações", profile:"Perfil", newChat:"Nova conversa",contactsWelcomeTitle:"Seus contatos do HangOwler",contactsWelcomeBody:"Encontre alguém para enviar mensagem ou inicie uma conversa em grupo.", activeConversations:"Todas as conversas ativas", search:"Pesquisar mensagens, pessoas ou grupos...", all:"Todas", private:"Privadas", group:"Grupo", noMatches:"Nenhum resultado", noConversations:"Ainda não há conversas", tryAnother:"Tente outro nome ou mensagem.", startChat:"Comece uma nova conversa.", callingNext:"Chamadas em breve", callingInfo:"Chamadas de voz e vídeo ainda não estão conectadas. O histórico aparecerá quando estiverem disponíveis.", contactsHeading:"Encontre suas pessoas",contactsSubtitle:"Comece uma conversa ou reúna todo mundo",searchPeople:"Buscar nome ou @usuário...",people:"Pessoas",messageAction:"Mensagem",groupCtaTitle:"Reúna sua galera",groupCtaBody:"Crie um grupo para planos compartilhados.",findPrompt:"Busque por nome ou @usuário para iniciar uma conversa.",chatsSubtitle:"Sua gente, toda em um só lugar",chatsSection:"SUAS CONVERSAS",callsSubtitle:"Fique conectado onde estiver",newCallSoon:"Nova chamada · Em breve",allCalls:"Todas as chamadas",missedCalls:"Perdidas",recentCalls:"Recentes",today:"HOJE",profileHeading:"Seu perfil",profileSubtitle:"Seu espaço, sua gente",settingsSubtitle:"Deixe o HangOwler com a sua cara",preferencesLabel:"PREFERÊNCIAS",accountLabel:"CONTA",personalInfo:"Informações pessoais",personalInfoHint:"Atualize seu nome e seus dados",privacySecurity:"Privacidade e segurança",privacySecurityHint:"Gerencie quem pode falar com você",notificationSettings:"Notificações",notificationSettingsHint:"Escolha o que deseja receber",helpSupport:"Ajuda e suporte",helpSupportHint:"Estamos aqui se precisar",findPeople:"Encontre pessoas para conversar", directory:"DIRETÓRIO HANGOWLER", who:"Com quem deseja conversar?", privateOrGroup:"Inicie uma conversa privada ou crie um grupo.", newGroup:"Novo grupo", createSpace:"Crie um espaço para seus amigos", privateChat:"Conversa privada", oneToOne:"Envie mensagem individual", groupName:"Nome do grupo", groupPlaceholder:"Dê um nome ao grupo...", inviteLater:"Você poderá convidar pessoas depois.", createGroup:"Criar grupo", searching:"Pesquisando HangOwler…", typeTwo:"Digite pelo menos 2 letras para pesquisar.", noPeople:"Ninguém encontrado", tryName:"Tente outro nome ou usuário.", startPrivate:"Iniciar conversa privada", cancel:"Cancelar", customize:"Personalize sua experiência HangOwler", notifications:"Notificações", notificationInfo:"Escolha quais notificações deseja receber", messageNotifications:"Notificações de mensagens", newMessages:"Receba avisos de novas mensagens", eventReminders:"Lembretes de eventos", remindersSoon:"Lembretes de Hangout estarão disponíveis em breve", invites:"Convites para grupos", invitesSoon:"Aceite ou recuse convites de grupo em Contatos.", marketing:"Atualizações de marketing", marketingInfo:"Novidades e anúncios opcionais", comingSoon:"Em breve", privacy:"Privacidade e visibilidade", privacyInfo:"Gerencie suas preferências de mensagens", readReceipts:"Confirmações de leitura", saveReceipts:"Salvar preferência de leitura", onlineStatus:"Status online", manageAvailability:"Gerencie sua disponibilidade no perfil", visibility:"Visibilidade do perfil", visibilitySoon:"Controles de visibilidade ainda não disponíveis", publicProfile:"Público", privateProfile:"Privado", visibilityHint:"Seu perfil aparece na pesquisa do HangOwler.", hangoutPrefs:"Preferências de Hangout", hangoutInfo:"Configurações padrão de Hangout", hangoutType:"Tipo padrão de Hangout", groupHangout:"Hangout em grupo", maxParticipants:"Máximo de participantes", participantInfo:"Defina o número máximo de pessoas em novos grupos.", appearance:"Aparência", appearanceInfo:"Personalize o visual", theme:"Tema", dark:"☾ Escuro", light:"☀ Claro", system:"▣ Sistema", accent:"Cor de destaque", colourSaved:"Sua cor foi salva neste dispositivo.", advanced:"Avançado", advancedInfo:"Ajuste sua experiência", compact:"Layout compacto de conversa", compactInfo:"Mostrar conversas com menos espaçamento", export:"Exportar seus dados", exportInfo:"Baixar uma cópia dos seus dados HangOwler", signOut:"Sair", signOutInfo:"Sair desta conta HangOwler", about:"Sobre o HangOwler", version:"Versão 1.0.0 · Feito com ♥ para nossa comunidade", help:"Ajuda e suporte", supportInfo:"Conte à equipe de suporte como podemos ajudar.", describeIssue:"Descreva o problema...", emailSupport:"Enviar e-mail ao suporte", myProfile:"Meu perfil", identity:"Gerencie sua identidade e disponibilidade", editProfile:"Editar perfil", saveProfile:"Salvar perfil", activeChats:"Conversas ativas", messages:"Mensagens", groups:"Grupos", availability:"STATUS DE DISPONIBILIDADE", online:"Online", away:"Ausente", busy:"Ocupado", displayName:"Nome de exibição", username:"Nome de usuário", bio:"Bio / Status", addBio:"Conte um pouco sobre você...", accountEmail:"E-MAIL DA CONTA", cancelEditing:"Cancelar edição", signOutProfile:"Sair do HangOwler", back:"Voltar", conversationOptions:"Opções da conversa", viewMembers:"Ver membros", inviteMember:"Convidar membro", clearMessages:"Limpar mensagens", leaveConversation:"Sair da conversa", deleteConversation:"Excluir conversa", closeMenu:"Fechar menu", shareLocation:"Compartilhar localização ao vivo", stopSharing:"Parar compartilhamento", yourLocation:"Sua localização ao vivo", viewMap:"Ver mapa", openDownload:"Abrir / Baixar arquivo", remove:"Remover", attach:"Anexar", emoji:"Emoji", send:"Enviar", sendMessage:"Mensagem", language:"Idioma" , loadingCallHistory: "Carregando histórico de chamadas…", noCallHistory: "Ainda não há histórico de chamadas. Suas chamadas aparecerão aqui em todos os dispositivos."},
  es: { chats:"Chats", calls:"Llamadas", contacts:"Contactos", settings:"Ajustes", profile:"Perfil", newChat:"Nuevo chat",contactsWelcomeTitle:"Tu gente de HangOwler",contactsWelcomeBody:"Encuentra a alguien para escribirle o inicia una conversación grupal.", activeConversations:"Todas las conversaciones activas", search:"Buscar mensajes, personas o grupos...", all:"Todo", private:"Privado", group:"Grupo", noMatches:"No se encontraron resultados", noConversations:"Aún no hay conversaciones", tryAnother:"Prueba con otro nombre o mensaje.", startChat:"Inicia un nuevo chat.", callingNext:"Las llamadas llegarán pronto", callingInfo:"Las llamadas de voz y vídeo aún no están conectadas. El historial aparecerá cuando estén disponibles.", contactsHeading:"Encuentra a tu gente",contactsSubtitle:"Inicia una conversación o reúne a todos",searchPeople:"Buscar nombre o @usuario...",people:"Personas",messageAction:"Mensaje",groupCtaTitle:"Reúne a tu gente",groupCtaBody:"Crea un grupo para compartir planes.",findPrompt:"Busca por nombre o @usuario para iniciar una conversación.",chatsSubtitle:"Tu gente, toda en un solo lugar",chatsSection:"TUS CONVERSACIONES",callsSubtitle:"Mantente conectado donde estés",newCallSoon:"Nueva llamada · Pronto",allCalls:"Todas las llamadas",missedCalls:"Perdidas",recentCalls:"Recientes",today:"HOY",profileHeading:"Tu perfil",profileSubtitle:"Tu espacio, tu gente",settingsSubtitle:"Haz que HangOwler sea tuyo",preferencesLabel:"PREFERENCIAS",accountLabel:"CUENTA",personalInfo:"Información personal",personalInfoHint:"Actualiza tu nombre y tus datos",privacySecurity:"Privacidad y seguridad",privacySecurityHint:"Administra quién puede contactarte",notificationSettings:"Notificaciones",notificationSettingsHint:"Elige qué notificaciones recibes",helpSupport:"Ayuda y soporte",helpSupportHint:"Estamos aquí para ayudarte",findPeople:"Encuentra personas para chatear", directory:"DIRECTORIO HANGOWLER", who:"¿Con quién quieres hablar?", privateOrGroup:"Inicia una conversación privada o crea un grupo.", newGroup:"Nuevo grupo", createSpace:"Crea un espacio para tu gente", privateChat:"Chat privado", oneToOne:"Envía un mensaje individual", groupName:"Nombre del grupo", groupPlaceholder:"Pon nombre a tu grupo...", inviteLater:"Podrás invitar a personas después de crearlo.", createGroup:"Crear grupo", searching:"Buscando en HangOwler…", typeTwo:"Escribe al menos 2 letras para buscar.", noPeople:"No se encontraron personas", tryName:"Prueba otro nombre o usuario.", startPrivate:"Iniciar chat privado", cancel:"Cancelar", customize:"Personaliza tu experiencia HangOwler", notifications:"Notificaciones", notificationInfo:"Elige qué notificaciones quieres recibir", messageNotifications:"Notificaciones de mensajes", newMessages:"Recibe avisos de mensajes nuevos", eventReminders:"Recordatorios de eventos", remindersSoon:"Los recordatorios de Hangout estarán disponibles pronto", invites:"Invitaciones de grupo", invitesSoon:"Acepta o rechaza invitaciones en Contactos.", marketing:"Novedades de marketing", marketingInfo:"Noticias y anuncios opcionales", comingSoon:"Próximamente", privacy:"Privacidad y visibilidad", privacyInfo:"Administra tus preferencias de mensajes", readReceipts:"Confirmaciones de lectura", saveReceipts:"Guardar preferencia de lectura", onlineStatus:"Estado en línea", manageAvailability:"Administra tu disponibilidad en el perfil", visibility:"Visibilidad del perfil", visibilitySoon:"Los controles de visibilidad aún no están disponibles", publicProfile:"Público", privateProfile:"Privado", visibilityHint:"Tu perfil aparece en la búsqueda de HangOwler.", hangoutPrefs:"Preferencias de Hangout", hangoutInfo:"Configuración predeterminada de Hangout", hangoutType:"Tipo de Hangout predeterminado", groupHangout:"Hangout grupal", maxParticipants:"Máximo de participantes", participantInfo:"Define el máximo de personas en grupos nuevos.", appearance:"Apariencia", appearanceInfo:"Personaliza el aspecto", theme:"Tema", dark:"☾ Oscuro", light:"☀ Claro", system:"▣ Sistema", accent:"Color de acento", colourSaved:"Tu color se guarda en este dispositivo.", advanced:"Avanzado", advancedInfo:"Ajusta tu experiencia", compact:"Diseño compacto del chat", compactInfo:"Mostrar conversaciones con menos espacio", export:"Exportar tus datos", exportInfo:"Descarga una copia de tus datos de HangOwler", signOut:"Cerrar sesión", signOutInfo:"Cerrar sesión en esta cuenta", about:"Acerca de HangOwler", version:"Versión 1.0.0 · Hecho con ♥ para nuestra comunidad", help:"Ayuda y soporte", supportInfo:"Cuéntale al equipo de soporte qué necesitas.", describeIssue:"Describe el problema...", emailSupport:"Enviar correo al soporte", myProfile:"Mi perfil", identity:"Administra tu identidad y disponibilidad", editProfile:"Editar perfil", saveProfile:"Guardar perfil", activeChats:"Chats activos", messages:"Mensajes", groups:"Grupos", availability:"ESTADO DE DISPONIBILIDAD", online:"En línea", away:"Ausente", busy:"Ocupado", displayName:"Nombre visible", username:"Nombre de usuario", bio:"Bio / Estado", addBio:"Cuéntanos un poco sobre ti...", accountEmail:"CORREO DE LA CUENTA", cancelEditing:"Cancelar edición", signOutProfile:"Salir de HangOwler", back:"Atrás", conversationOptions:"Opciones de conversación", viewMembers:"Ver miembros", inviteMember:"Invitar miembro", clearMessages:"Borrar mensajes", leaveConversation:"Salir de la conversación", deleteConversation:"Eliminar conversación", closeMenu:"Cerrar menú", shareLocation:"Compartir ubicación en directo", stopSharing:"Dejar de compartir", yourLocation:"Tu ubicación en directo", viewMap:"Ver mapa", openDownload:"Abrir / Descargar archivo", remove:"Quitar", attach:"Adjuntar", emoji:"Emoji", send:"Enviar", sendMessage:"Mensaje", language:"Idioma" , loadingCallHistory: "Cargando historial de llamadas…", noCallHistory: "Aún no hay historial de llamadas. Tus llamadas aparecerán aquí en todos los dispositivos."}
});

type ChannelText = {
  channels:string; feed:string; allChannels:string; invite:string; invitePlaceholder:string; inviteSent:string; inviteError:string;
  postPlaceholder:string; publishPost:string; noPosts:string; admin:string; createChannel:string; channelName:string; channelUsername:string;
  channelDescription:string; privateChannel:string; discoverChannels:string; noPublicChannels:string; publicChannel:string; owner:string;
  leave:string; acceptInvite:string; subscribe:string; inviteOnly:string; groupInvitations:string; invitedBy:string; accept:string; decline:string;
};


const CHANNEL_TRANSLATIONS = withLanguageFallback<ChannelText>({
  en:{channels:"Channels",feed:"Channel feed",allChannels:"All channels",invite:"Invite",invitePlaceholder:"Invite @username",inviteSent:"Invitation sent.",inviteError:"Could not invite member.",postPlaceholder:"Write an announcement for your subscribers…",publishPost:"Publish post",noPosts:"No posts yet. Be the first to publish an update.",admin:"Channel admin",createChannel:"Create a channel",channelName:"Channel name",channelUsername:"@channelusername",channelDescription:"What is this channel about? (optional)",privateChannel:"Private channel (invite-only)",discoverChannels:"Discover channels",noPublicChannels:"No public channels yet. Create the first one.",publicChannel:"Public HangOwler channel",owner:"Owner",leave:"Leave",acceptInvite:"Accept invite",subscribe:"Subscribe",inviteOnly:"Invite only",groupInvitations:"Group invitations",invitedBy:"Invited by",accept:"Accept",decline:"Decline"},
  sw:{channels:"Vituo",feed:"Machapisho ya kituo",allChannels:"Vituo vyote",invite:"Alika",invitePlaceholder:"Alika @jina_la_mtumiaji",inviteSent:"Mwaliko umetumwa.",inviteError:"Imeshindikana kumwalika mwanachama.",postPlaceholder:"Andika tangazo kwa wanaokufuata…",publishPost:"Chapisha",noPosts:"Bado hakuna machapisho. Kuwa wa kwanza kuchapisha.",admin:"Msimamizi wa kituo",createChannel:"Unda kituo",channelName:"Jina la kituo",channelUsername:"@jina_lakituo",channelDescription:"Kituo hiki kinahusu nini? (si lazima)",privateChannel:"Kituo cha faragha (kwa mwaliko)",discoverChannels:"Gundua vituo",noPublicChannels:"Bado hakuna vituo vya umma. Unda cha kwanza.",publicChannel:"Kituo cha umma cha HangOwler",owner:"Mmiliki",leave:"Ondoka",acceptInvite:"Kubali mwaliko",subscribe:"Jiunge",inviteOnly:"Kwa mwaliko pekee",groupInvitations:"Mialiko ya vikundi",invitedBy:"Umealikwa na",accept:"Kubali",decline:"Kataa"},
  fr:{channels:"Chaînes",feed:"Fil de la chaîne",allChannels:"Toutes les chaînes",invite:"Inviter",invitePlaceholder:"Inviter @nomutilisateur",inviteSent:"Invitation envoyée.",inviteError:"Impossible d’inviter ce membre.",postPlaceholder:"Publiez une annonce pour vos abonnés…",publishPost:"Publier",noPosts:"Aucune publication. Soyez le premier à partager une mise à jour.",admin:"Administrateur de la chaîne",createChannel:"Créer une chaîne",channelName:"Nom de la chaîne",channelUsername:"@nomdelachaine",channelDescription:"De quoi parle cette chaîne ? (facultatif)",privateChannel:"Chaîne privée (sur invitation)",discoverChannels:"Découvrir des chaînes",noPublicChannels:"Aucune chaîne publique. Créez la première.",publicChannel:"Chaîne publique HangOwler",owner:"Propriétaire",leave:"Quitter",acceptInvite:"Accepter l’invitation",subscribe:"S’abonner",inviteOnly:"Sur invitation",groupInvitations:"Invitations de groupe",invitedBy:"Invité par",accept:"Accepter",decline:"Refuser"},
  ar:{channels:"القنوات",feed:"منشورات القناة",allChannels:"كل القنوات",invite:"دعوة",invitePlaceholder:"دعوة @اسم_المستخدم",inviteSent:"تم إرسال الدعوة.",inviteError:"تعذرت دعوة العضو.",postPlaceholder:"اكتب إعلاناً للمشتركين…",publishPost:"نشر",noPosts:"لا توجد منشورات بعد. كن أول من ينشر تحديثاً.",admin:"مشرف القناة",createChannel:"إنشاء قناة",channelName:"اسم القناة",channelUsername:"@اسم_القناة",channelDescription:"ما موضوع هذه القناة؟ (اختياري)",privateChannel:"قناة خاصة (بدعوة فقط)",discoverChannels:"اكتشف القنوات",noPublicChannels:"لا توجد قنوات عامة بعد. أنشئ الأولى.",publicChannel:"قناة HangOwler عامة",owner:"المالك",leave:"مغادرة",acceptInvite:"قبول الدعوة",subscribe:"اشتراك",inviteOnly:"بدعوة فقط",groupInvitations:"دعوات المجموعات",invitedBy:"بدعوة من",accept:"قبول",decline:"رفض"},
  pt:{channels:"Canais",feed:"Publicações do canal",allChannels:"Todos os canais",invite:"Convidar",invitePlaceholder:"Convidar @usuário",inviteSent:"Convite enviado.",inviteError:"Não foi possível convidar a pessoa.",postPlaceholder:"Escreva um anúncio para seus inscritos…",publishPost:"Publicar",noPosts:"Ainda não há publicações. Seja o primeiro a compartilhar.",admin:"Administrador do canal",createChannel:"Criar canal",channelName:"Nome do canal",channelUsername:"@nomedocanal",channelDescription:"Sobre o que é este canal? (opcional)",privateChannel:"Canal privado (somente por convite)",discoverChannels:"Descobrir canais",noPublicChannels:"Ainda não há canais públicos. Crie o primeiro.",publicChannel:"Canal público do HangOwler",owner:"Proprietário",leave:"Sair",acceptInvite:"Aceitar convite",subscribe:"Inscrever-se",inviteOnly:"Somente por convite",groupInvitations:"Convites para grupos",invitedBy:"Convidado por",accept:"Aceitar",decline:"Recusar"},
  es:{channels:"Canales",feed:"Publicaciones del canal",allChannels:"Todos los canales",invite:"Invitar",invitePlaceholder:"Invitar a @usuario",inviteSent:"Invitación enviada.",inviteError:"No se pudo invitar a la persona.",postPlaceholder:"Escribe un anuncio para tus suscriptores…",publishPost:"Publicar",noPosts:"Aún no hay publicaciones. Sé el primero en compartir una actualización.",admin:"Administrador del canal",createChannel:"Crear un canal",channelName:"Nombre del canal",channelUsername:"@nombrecanal",channelDescription:"¿De qué trata este canal? (opcional)",privateChannel:"Canal privado (solo por invitación)",discoverChannels:"Descubrir canales",noPublicChannels:"Aún no hay canales públicos. Crea el primero.",publicChannel:"Canal público de HangOwler",owner:"Propietario",leave:"Salir",acceptInvite:"Aceptar invitación",subscribe:"Suscribirse",inviteOnly:"Solo por invitación",groupInvitations:"Invitaciones de grupo",invitedBy:"Invitado por",accept:"Aceptar",decline:"Rechazar"}
});



type GroupPanelText = { membersTitle:string; closeMembers:string; loadingMembers:string; noMembers:string; invitePlaceholder:string; adding:string; invite:string; inviteSent:string; inviteError:string };
const GROUP_PANEL_TRANSLATIONS = withLanguageFallback<GroupPanelText>({
  en:{membersTitle:"Group members",closeMembers:"Close members",loadingMembers:"Loading members…",noMembers:"No members found.",invitePlaceholder:"Invite by @username",adding:"Adding…",invite:"Invite",inviteSent:"Invitation sent. They must accept before joining.",inviteError:"Could not invite this person."},
  sw:{membersTitle:"Wanachama wa kikundi",closeMembers:"Funga wanachama",loadingMembers:"Inapakia wanachama…",noMembers:"Hakuna wanachama waliopatikana.",invitePlaceholder:"Alika kwa @jina_la_mtumiaji",adding:"Inaongeza…",invite:"Alika",inviteSent:"Mwaliko umetumwa. Lazima akubali kabla ya kujiunga.",inviteError:"Imeshindikana kumwalika mtu huyu."},
  fr:{membersTitle:"Membres du groupe",closeMembers:"Fermer les membres",loadingMembers:"Chargement des membres…",noMembers:"Aucun membre trouvé.",invitePlaceholder:"Inviter avec @nomutilisateur",adding:"Ajout…",invite:"Inviter",inviteSent:"Invitation envoyée. La personne doit accepter avant de rejoindre le groupe.",inviteError:"Impossible d’inviter cette personne."},
  ar:{membersTitle:"أعضاء المجموعة",closeMembers:"إغلاق الأعضاء",loadingMembers:"جارٍ تحميل الأعضاء…",noMembers:"لم يتم العثور على أعضاء.",invitePlaceholder:"دعوة عبر @اسم_المستخدم",adding:"جارٍ الإضافة…",invite:"دعوة",inviteSent:"تم إرسال الدعوة. يجب قبولها قبل الانضمام.",inviteError:"تعذرت دعوة هذا الشخص."},
  pt:{membersTitle:"Membros do grupo",closeMembers:"Fechar membros",loadingMembers:"Carregando membros…",noMembers:"Nenhum membro encontrado.",invitePlaceholder:"Convidar por @usuário",adding:"Adicionando…",invite:"Convidar",inviteSent:"Convite enviado. A pessoa precisa aceitar antes de entrar.",inviteError:"Não foi possível convidar esta pessoa."},
  es:{membersTitle:"Miembros del grupo",closeMembers:"Cerrar miembros",loadingMembers:"Cargando miembros…",noMembers:"No se encontraron miembros.",invitePlaceholder:"Invitar con @usuario",adding:"Añadiendo…",invite:"Invitar",inviteSent:"Invitación enviada. Debe aceptarla antes de unirse.",inviteError:"No se pudo invitar a esta persona."}
});



const EMOJIS = ["😀","😃","😄","😁","😆","😅","🤣","😂","🙂","🙃","😉","😊","😍","🥰","😘","😋","😛","😜","🤪","🤗","🤭","🤔","😐","😏","🙄","😌","😔","😪","😴","😷","🤒","🤢","🥵","🥶","😵","🤯","🥳","😎","🤓","😕","😟","🙁","😮","😳","🥺","😨","😰","😥","😢","😭","😱","😣","😞","😩","😫","😤","😡","🤬","😈","💀","🤡","👻","🤖","🎃","😺","😸","😹","😻","🙀","❤️","🧡","💛","💚","💙","💜","🖤","🤍","🤎","💔","💕","💞","💓","💗","💖","💘","💝","💯","💥","💫","💦","🔥","✨","⭐","🌟","🎉","🎊","🎈","🎁","🏆","⚽","🏀","🎮","🎵","👍","👎","👌","✌️","🤞","🤟","👏","🙌","🙏","💪","🫶","👋","🤝","👀","🌍","🌴","☀️","🌙","🍕","🍔","🍟","🍿","☕","🍰","🍫","🍉","🍓","🚀","✈️","🚗","🏝️"];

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
  async function setPushSubscription(_token: string, enabled: boolean): Promise<void> {
    const nativePlugins = (window as Window & { Capacitor?: { isNativePlatform?: () => boolean; Plugins?: Record<string, { requestPermission?: () => Promise<{granted?: boolean;requested?: boolean}>; getToken?: () => Promise<{token:string}>; deleteToken?: () => Promise<void> }> } }).Capacitor;
    if (nativePlugins?.isNativePlatform?.()) {
      const plugin = nativePlugins.Plugins?.HangOwlerPush;
      if (!plugin?.getToken || !plugin.requestPermission) throw new Error("Native notification support is missing. Please install the latest HangOwler beta APK.");
      if (!enabled) {
        const existing = await plugin.getToken?.();
        await api("/api/push/fcm/unregister", { method: "POST", body: JSON.stringify({ token: existing?.token ?? "" }) });
        await plugin.deleteToken?.();
        return;
      }
      const permission = await plugin.requestPermission();
      if (!permission.granted) throw new Error("Android's notification permission was requested. Allow HangOwler notifications, then switch this setting on again.");
      const { token } = await plugin.getToken();
      if (!token) throw new Error("Android did not return a notification token. Please try again.");
      await api("/api/push/fcm/register", { method: "POST", body: JSON.stringify({ token, platform: "android" }) });
      return;
    }
    if (!("serviceWorker" in navigator) || !("PushManager" in window) || !("Notification" in window)) throw new Error("Push notifications are not supported in this browser.");
    const registration = await navigator.serviceWorker.register("/sw.js", { updateViaCache: "none" });
    await navigator.serviceWorker.ready;
    const activeRegistration = await navigator.serviceWorker.getRegistration("/") ?? registration;
    if (!enabled) {
      const existing = await activeRegistration.pushManager.getSubscription();
      if (existing) {
        const response = await fetch(apiUrl("/api/push/unsubscribe"), { method: "POST", credentials: "include", headers: { "content-type": "application/json" }, body: JSON.stringify({ endpoint: existing.endpoint }) });
        if (!response.ok) throw new Error("Could not turn off notifications on this device. Please try again.");
        await existing.unsubscribe();
      }
      return;
    }
    if (Notification.permission !== "granted" && await Notification.requestPermission() !== "granted") throw new Error("Notification permission was not granted. Allow notifications in your browser or device settings, then try again.");
    const keyResponse = await fetch(apiUrl("/api/push/public-key"), { credentials: "include", cache: "no-store" });
    if (!keyResponse.ok) throw new Error("Background notifications are not configured on this server yet.");
    const { publicKey } = await keyResponse.json() as { publicKey: string };
    let subscription = await activeRegistration.pushManager.getSubscription();
    if (!subscription) subscription = await activeRegistration.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: decodeVapidKey(publicKey).buffer as ArrayBuffer });
    const response = await fetch(apiUrl("/api/push/subscribe"), { method: "POST", credentials: "include", headers: { "content-type": "application/json" }, body: JSON.stringify(subscription.toJSON()) });
    if (!response.ok) throw new Error("Could not register this device for push notifications. Please check your connection and try again.");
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
  const [creatingConversation, setCreatingConversation] = useState(false);
  const [createConversationError, setCreateConversationError] = useState("");
  const [newChatName, setNewChatName] = useState("");
  const [newChatIsGroup, setNewChatIsGroup] = useState(false);
  const [selectedGroupMembers, setSelectedGroupMembers] = useState<string[]>([]);
  const [groupMemberSearch, setGroupMemberSearch] = useState("");
  const [userSearchResults, setUserSearchResults] = useState<Array<{ id: string; username: string; displayName: string }>>([]);
  const [userSearchLoading, setUserSearchLoading] = useState(false);
  const [contactMatches, setContactMatches] = useState<Array<{ id: string; username: string; displayName: string; bio?: string }>>([]);
  const [unmatchedContacts, setUnmatchedContacts] = useState<Array<{ name: string; email?: string }>>([]);
  const [contactImportBusy, setContactImportBusy] = useState(false);
  const [contactImportMessage, setContactImportMessage] = useState("");
  const [channelView, setChannelView] = useState(false);
  const [channels, setChannels] = useState<Array<{id:string;title:string;username:string;description:string;is_public:number;owner_id:string;subscriber_count:number;subscribed:boolean;invited?:boolean;role?:string|null}>>([]);
  const [channelPosts, setChannelPosts] = useState<Array<{id:string;text:string;created_at:string;author_name?:string}>>([]);
  const [activeChannel, setActiveChannel] = useState<string | null>(null);
  const [channelTitle, setChannelTitle] = useState("");
  const [channelUsername, setChannelUsername] = useState("");
  const [channelDescription, setChannelDescription] = useState("");
  const [channelPostDraft, setChannelPostDraft] = useState("");
  const [channelError, setChannelError] = useState("");
  const [channelBusy, setChannelBusy] = useState(false);
  const [channelIsPublic, setChannelIsPublic] = useState(true);
  const [channelInviteUsername, setChannelInviteUsername] = useState("");
  const groupMembersConversationId = useRef<string | null>(null);
  const [groupMembersOpen, setGroupMembersOpen] = useState(false);
  const [groupMembersBusy, setGroupMembersBusy] = useState(false);
  const [groupMembersError, setGroupMembersError] = useState("");
  const [groupMembers, setGroupMembers] = useState<Array<{id:string;displayName:string;username:string;publicUsername?:string}>>([]);
  const [groupInviteUsername, setGroupInviteUsername] = useState("");
  const [groupInviteBusy, setGroupInviteBusy] = useState(false);
  const [groupCanInvite, setGroupCanInvite] = useState(false);
  const [groupInvites, setGroupInvites] = useState<Array<{id:string;conversation_id:string;title:string;inviter_name:string;inviter_username:string}>>([]);
  const [groupInvitesError, setGroupInvitesError] = useState("");

  const [draftText, setDraftText] = useState("");
  const [messageActionError, setMessageActionError] = useState("");
  const [replyTarget, setReplyTarget] = useState<Conversation["messages"][number] | null>(null);
  const [menuOpen, setMenuOpen] = useState(false);
  const [moreMenuOpen, setMoreMenuOpen] = useState(false);
  const [groupChatSettings, setGroupChatSettings] = useState<Record<string, { mediaVisible: boolean; restricted: boolean; favorite: boolean; lists: string[] }>>(() => {
    try { return JSON.parse(window.localStorage.getItem("hangowler_group_chat_settings") || "{}"); }
    catch { return {}; }
  });
  useEffect(() => { window.localStorage.setItem("hangowler_group_chat_settings", JSON.stringify(groupChatSettings)); }, [groupChatSettings]);

  const [emojiOpen, setEmojiOpen] = useState(false);
  const [stickerOpen, setStickerOpen] = useState(false);
  const [attachmentMenuOpen, setAttachmentMenuOpen] = useState(false);
  const [attachedFile, setAttachedFile] = useState<File | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const photoInputRef = useRef<HTMLInputElement | null>(null);
  const cameraInputRef = useRef<HTMLInputElement | null>(null);

  const [contactStatusMsg, setContactStatusMsg] = useState(
    "Tap below to request contact access."
  );
  const [updateStatus, setUpdateStatus] = useState<"" | "checking" | "current" | "available" | "error">("");
  const [settingsView, setSettingsView] = useState<SettingsSubView>("menu");
  const [editingProfile, setEditingProfile] = useState(false);
  const [nameDraft, setNameDraft] = useState(initial.profile.displayName);
  const [bioDraft, setBioDraft] = useState(initial.profile.bio ?? "");
  const [profileBio, setProfileBio] = useState(initial.profile.bio ?? "");
  const [supportMessage, setSupportMessage] = useState("");

  const [userId, setUserId] = useState("");
  // Tracks a verified server identity independently of React render timing while startup data loads.
  const identityLoadedRef = useRef(false);
  const chatSocketRef = useRef<WebSocket | null>(null);
  const typingTimerRef = useRef<number | undefined>(undefined);
  const lastTypingSentRef = useRef(0);
  const [typingActive, setTypingActive] = useState(false);
  const [peerPresence, setPeerPresence] = useState<{ visible: boolean; online?: boolean; lastSeenAt?: string } | null>(null);
  const [lastSeenSetting, setLastSeenSetting] = useState<"everyone" | "nobody">("everyone");
  const [disappearSeconds, setDisappearSeconds] = useState(0);
  const [forwardMessage, setForwardMessage] = useState<Conversation["messages"][number] | null>(null);
  const [blockedUsers, setBlockedUsers] = useState<Array<{ userId: string; displayName: string; username: string | null }>>([]);
  const [chatPrefs, setChatPrefs] = useState<Record<string, { mutedUntil: string | null; archived: boolean }>>({});
  const isMuted = (id: string) => { const until = chatPrefs[id]?.mutedUntil; return Boolean(until && Date.parse(until) > Date.now()); };
  const [authToken, setAuthToken] = useState<string>("cookie-session");
  const [authLoading, setAuthLoading] = useState(true);
  const [dataLoading, setDataLoading] = useState(false);
  const [dataLoadError, setDataLoadError] = useState("");
  const [authMode, setAuthMode] = useState<"login" | "register">("register");
  const [authStage, setAuthStage] = useState<"email" | "details">("email");
  const [authLanguage, setAuthLanguage] = useState<AuthLanguage>(() => resolveAppLanguage(window.localStorage.getItem("hangowler_auth_language")));
  const authText = { ...AUTH_TRANSLATIONS[authLanguage], ...AUTH_EXTRA[authLanguage], ...(AUTH_TRANSLATIONS_ASIAN[authLanguage] ?? {}), ...(AUTH_EXTRA_ASIAN[authLanguage] ?? {}) };
  const appText = { ...APP_TRANSLATIONS[authLanguage], ...(APP_TRANSLATIONS_ASIAN[authLanguage] ?? {}) };
  const channelText = { ...CHANNEL_TRANSLATIONS[authLanguage], ...(CHANNEL_TRANSLATIONS_ASIAN[authLanguage] ?? {}) };
  const groupPanelText = { ...GROUP_PANEL_TRANSLATIONS[authLanguage], ...(GROUP_PANEL_TRANSLATIONS_ASIAN[authLanguage] ?? {}) };
  const updateText = UPDATE_TEXT[authLanguage];
  const contactsText = CONTACTS_TEXT[authLanguage];
  const chatText = CHAT_TEXT[authLanguage];
  const [showAllPeople, setShowAllPeople] = useState(false);
  const knownPeople = conversations.filter(item => !item.isGroup);
  const visiblePeople = showAllPeople ? knownPeople : knownPeople.slice(0, 4);
  const changeLanguage = changeAuthLanguage;
  function changeAuthLanguage(language: AuthLanguage) { setAuthLanguage(language); window.localStorage.setItem("hangowler_auth_language", language); }
  const [signupStep, setSignupStep] = useState<1 | 2>(1);
  const [authUsername, setAuthUsername] = useState("");
  const [authPassword, setAuthPassword] = useState("");
  const [pendingGoogleLinkToken, setPendingGoogleLinkToken] = useState("");
  const [authPasswordVisible, setAuthPasswordVisible] = useState(false);
  const [authDisplayName, setAuthDisplayName] = useState("");
  const [authError, setAuthError] = useState("");
  const [authBusy, setAuthBusy] = useState(false);
  const [usernameRequired, setUsernameRequired] = useState(false);
  const [usernameDraft, setUsernameDraft] = useState("");
  const [usernameSaving, setUsernameSaving] = useState(false);
  const [usernameError, setUsernameError] = useState("");
  const [locationSharing, setLocationSharing] = useState(false);
  const [sharedLocations, setSharedLocations] = useState<Array<{id:string;owner_id:string;display_name:string;latitude:number;longitude:number;accuracy:number|null;expires_at:string}>>([]);
  const [locationStatus, setLocationStatus] = useState("");
  const [locationRequests, setLocationRequests] = useState<Array<{owner_id:string;display_name:string;public_username:string|null}>>([]);

  async function api(path: string, options: RequestInit = {}) {
    const response = await fetch(apiUrl(path), {
      ...options,
      // Always send the authenticated session cookie and bypass stale cached API responses.
      credentials: "include",
      cache: "no-store",
      headers: { "content-type": "application/json", ...(options.headers ?? {}) },
    });
    const data = await response.json().catch(() => ({}));
    if (response.status === 401) {
      window.localStorage.removeItem("hangowler_token");
      setConversations([]);
      setAuthToken("");
      setUserId("");
      setProfile(prev => ({ ...prev, isAuthenticated: false }));
      throw new ApiError("Your sign-in session is missing or has expired. Please sign in again.", 401);
    }
    if (!response.ok) throw new ApiError(data.error || "Request failed. Please try again.", response.status);
    return data;
  }

  async function refreshChannels() {
    const data = await api("/api/channels");
    setChannels(data.channels ?? []);
  }
  async function openChannels() {
    setChannelView(true); setCreatingChat(false); setActiveChannel(null); setChannelError("");
    try { await refreshChannels(); } catch (error) { setChannelError(error instanceof Error ? error.message : "Could not load channels."); }
  }
  async function openChannel(channelId: string) {
    setActiveChannel(channelId); setChannelError("");
    try {
      const data = await api(`/api/channels/${channelId}/posts`);
      setChannelPosts(data.posts ?? []);
    } catch (error) { setChannelError(error instanceof Error ? error.message : "Could not load channel posts."); }
  }
  async function createChannel(e: React.FormEvent) {
    e.preventDefault(); if (channelBusy) return;
    setChannelBusy(true); setChannelError("");
    try {
      await api("/api/channels", { method:"POST", body:JSON.stringify({title:channelTitle,username:channelUsername,description:channelDescription,isPublic:channelIsPublic}) });
      setChannelTitle(""); setChannelUsername(""); setChannelDescription(""); setChannelIsPublic(true);
      await refreshChannels();
    } catch (error) { setChannelError(error instanceof Error ? error.message : "Could not create channel."); }
    finally { setChannelBusy(false); }
  }
  async function toggleChannelSubscription(channel: typeof channels[number]) {
    setChannelBusy(true); setChannelError("");
    try {
      await api(`/api/channels/${channel.id}/subscribe`, { method:channel.subscribed ? "DELETE" : "POST" });
      await refreshChannels();
    } catch (error) { setChannelError(error instanceof Error ? error.message : "Could not update subscription."); }
    finally { setChannelBusy(false); }
  }
  async function publishChannelPost(e: React.FormEvent) {
    e.preventDefault(); if (!activeChannel || !channelPostDraft.trim() || channelBusy) return;
    setChannelBusy(true); setChannelError("");
    try {
      await api(`/api/channels/${activeChannel}/posts`, {method:"POST",body:JSON.stringify({text:channelPostDraft})});
      setChannelPostDraft(""); await openChannel(activeChannel);
    } catch (error) { setChannelError(error instanceof Error ? error.message : "Could not publish post."); }
    finally { setChannelBusy(false); }
  }

  async function refreshGroupInvites() {
    if (!authToken) { setGroupInvites([]); return; }
    try { const data = await api("/api/group-invites"); setGroupInvites(data.invites ?? []); setGroupInvitesError(""); }
    catch (error) { setGroupInvitesError(error instanceof Error ? error.message : "Could not load group invitations."); }
  }

  async function respondToGroupInvite(conversationId: string, decision: "accept" | "decline") {
    try {
      await api("/api/conversations/" + conversationId + "/invites/" + decision, { method: "POST" });
      setGroupInvites(previous => previous.filter(invite => invite.conversation_id !== conversationId));
      if (decision === "accept" && authToken) await loadRemoteConversations(authToken, userId);
    } catch (error) { setGroupInvitesError(error instanceof Error ? error.message : "Could not update this invitation."); }
  }

  function openContactComposer() {
    // Explicitly leave any open chat and reset the picker so the + action always opens a fresh flow.
    setActiveChatId(null);
    setActiveTab("contacts");
    setCreatingChat(true);
    setCreatingConversation(false);
    setCreateConversationError("");
    setNewChatIsGroup(false);
    setNewChatName("");
    setGroupMemberSearch("");
    setSelectedGroupMembers([]);
    setUserSearchResults([]);
  }

  async function handleImportContacts() {
    const picker = navigator as Navigator & {
      contacts?: { select: (properties: string[], options?: { multiple?: boolean }) => Promise<Array<{ name?: string[]; email?: string[]; tel?: string[] }>> };
    };
    if (!picker.contacts?.select) {
      setContactImportMessage("Your browser cannot open the address-book picker. Search HangOwler members by name or @username instead.");
      setCreatingChat(true);
      setNewChatIsGroup(false);
      setNewChatName("");
      return;
    }
    setContactImportBusy(true);
    setContactImportMessage("");
    try {
      const selected = await picker.contacts.select(["name", "email"], { multiple: true });
      const contacts = selected.map(contact => ({ name: contact.name?.[0]?.trim() || "Friend", emails: (contact.email ?? []).map(email => email.trim().toLowerCase()).filter(Boolean) }));
      const emails = [...new Set(contacts.flatMap(contact => contact.emails))];
      const data = emails.length ? await api("/api/contacts/match", { method: "POST", body: JSON.stringify({ emails }) }) : { users: [] };
      const matches = (data.users ?? []) as Array<{ id: string; username: string; displayName: string; bio?: string }>;
      const matchedEmails = new Set(matches.map(person => person.username.toLowerCase()));
      const unmatched = contacts.filter(contact => !contact.emails.some(email => matchedEmails.has(email))).map(contact => ({ name: contact.name, email: contact.emails[0] }));
      setContactMatches(matches);
      setUnmatchedContacts(unmatched);
      setContactImportMessage(matches.length
        ? `Found ${matches.length} HangOwler contact${matches.length === 1 ? "" : "s"}.`
        : "No selected contacts are registered yet. You can invite them below.");
    } catch (error) {
      if (error instanceof DOMException && error.name === "AbortError") return;
      setContactImportMessage(error instanceof Error ? error.message : "Could not read your contacts.");
    } finally {
      setContactImportBusy(false);
    }
  }

  async function handleInviteContact(name: string) {
    const inviteUrl = window.location.origin;
    const message = `Join me on HangOwler so we can chat: ${inviteUrl}`;
    try {
      if (navigator.share) await navigator.share({ title: "Join me on HangOwler", text: message, url: inviteUrl });
      else if (navigator.clipboard?.writeText) { await navigator.clipboard.writeText(message); setContactImportMessage("Invite link copied. Send it to your contact."); }
      else window.prompt(`Copy this invite for ${name}:`, message);
    } catch (error) {
      if (!(error instanceof DOMException && error.name === "AbortError")) setContactImportMessage("Could not open the share sheet. Please copy the invite link manually.");
    }
  }

  async function loadRemoteConversations(_token: string, currentUserId: string) {
    setDataLoading(true);
    setDataLoadError("");
    try {
      const data = await api("/api/conversations");
      if (!Array.isArray(data.conversations)) throw new ApiError("The server returned an invalid conversations response.", 502);

      let messageHistoryFailures = 0;
      const remote = await Promise.all(data.conversations.map(async (item: { id: string; title: string; is_group: number; peer_id?: string | null; last_message?: string }) => {
        if (!item?.id) throw new ApiError("A conversation record is missing its ID.", 502);

        let messages: Conversation["messages"] = [];
        let lastMessage = item.last_message || "No messages yet";
        try {
          const messagesData = await api(`/api/conversations/${item.id}/messages`);
          if (!Array.isArray(messagesData.messages)) throw new ApiError("The server returned invalid messages for a conversation.", 502);
          let clearedAt = "";
          try { clearedAt = (JSON.parse(window.localStorage.getItem("hangowler_cleared_chats") || "{}") as Record<string,string>)[item.id] ?? ""; } catch { /* ignore damaged local cache */ }
          const visibleMessages = messagesData.messages.filter((m: {created_at:string}) => !clearedAt || Date.parse(m.created_at) > Date.parse(clearedAt));
          messages = visibleMessages.map((m: { id: string; text: string; created_at: string; sender_id: string; attachment_name?: string|null; attachment_data_url?: string|null; read_by_count?: number; edited_at?:string|null; deleted_at?:string|null; pinned_at?:string|null; reactions?:string|null; reply_to_message_id?:string|null; reply_to_text?:string|null; reply_to_sender_id?:string|null }) => ({
            id: m.id,
            sender: m.sender_id === currentUserId ? "me" as const : "them" as const,
            text: m.text,
            timestamp: new Date(m.created_at).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }),
            attachmentName: m.attachment_name ?? undefined,
            attachmentDataUrl: m.attachment_data_url ?? undefined,
            readByCount: Number(m.read_by_count ?? 0),
            editedAt: m.edited_at ?? undefined,
            deletedAt: m.deleted_at ?? undefined,
            pinnedAt: m.pinned_at ?? undefined,
            expiresAt: (m as {expires_at?:string|null}).expires_at ?? undefined,
            reactions: typeof m.reactions === "string" ? JSON.parse(m.reactions) : [],
            replyToMessageId: m.reply_to_message_id ?? undefined,
            replyToText: m.reply_to_text ?? undefined,
            replyToSenderId: m.reply_to_sender_id ?? undefined,
          }));
          const latest = visibleMessages[visibleMessages.length - 1];
          lastMessage = latest?.text || latest?.attachment_name || "No messages yet";
        } catch (error) {
          // A single broken message-history request must not hide every conversation.
          // Authentication failures still abort the load so an expired session is not masked.
          if (error instanceof ApiError && error.status === 401) throw error;
          messageHistoryFailures += 1;
        }

        return {
          id: item.id,
          title: item.title,
          isGroup: !!item.is_group,
          peerId: item.peer_id ?? undefined,
          lastMessage,
          messages,
        };
      }));

      setConversations(remote);
      if (messageHistoryFailures > 0) {
        setDataLoadError(`${messageHistoryFailures} conversation(s) loaded, but some message history could not be loaded. Retry to try again.`);
      } else {
        setDataLoadError("");
      }
    } catch (error) {
      const message = error instanceof Error ? error.message : "HangOwler could not load your conversations and messages.";
      setDataLoadError(message);
      throw error;
    } finally {
      setDataLoading(false);
    }
  }

  async function finishFirebaseIdToken(idToken: string, emailVerified: boolean, identityEmail = "") {
    if (!emailVerified) {
      await signOut(firebaseAuth).catch(() => undefined);
      await FirebaseAuthentication.signOut().catch(() => undefined);
      throw new Error("Google has not confirmed this email address. Please verify it with Google and try again.");
    }
    const response = await fetch(apiUrl("/api/auth/firebase"), {
      method: "POST", credentials: "include", headers: { "content-type": "application/json" }, body: JSON.stringify({ idToken })
    });
    const data = await response.json().catch(() => ({}));
    if (!response.ok) {
      if (response.status === 409 && /original HangOwler account/i.test(String(data.error || ""))) {
        setPendingGoogleLinkToken(idToken);
        setAuthUsername(String(identityEmail || firebaseAuth.currentUser?.email || "").trim().toLowerCase());
        setAuthPassword("");
        setAuthMode("login");
        throw new Error("This Google email belongs to an older HangOwler account. Enter that account's original password to safely link Google and keep your existing username and messages.");
      }
      throw new Error(data.error || "Could not finish Firebase sign-in.");
    }
    if (!data?.user?.id) throw new Error("Firebase sign-in returned no HangOwler account.");
    setPendingGoogleLinkToken("");
    identityLoadedRef.current = true;
    window.localStorage.removeItem("hangowler_token");
    setConversations([]);
    setAuthToken("cookie-session"); setUserId(data.user.id);
    setProfile({ displayName: data.user.displayName, username: data.user.username, bio: data.user.bio, profileVisibility: data.user.profileVisibility ?? "public", status: data.user.status ?? "Online", isAuthenticated: true });
    setUsernameRequired(Boolean(data.usernameRequired));
    setUsernameDraft(data.user.username || window.localStorage.getItem("hangowler_pending_username") || "");
    if (!data.usernameRequired) await loadRemoteConversations("cookie-session", data.user.id);
  }

  async function restoreSessionFromFirebase(): Promise<boolean> {
    try {
      if (Capacitor.isNativePlatform()) {
        const current = await FirebaseAuthentication.getCurrentUser();
        if (current.user) {
          const tokenResult = await FirebaseAuthentication.getIdToken({ forceRefresh: true });
          if (tokenResult.token) { await finishFirebaseIdToken(tokenResult.token, Boolean(current.user.emailVerified)); return true; }
        }
      }
      await firebasePersistenceReady;
      await firebaseAuth.authStateReady();
      const user = firebaseAuth.currentUser;
      if (!user) return false;
      await finishFirebaseIdToken(await user.getIdToken(true), user.emailVerified);
      return true;
    } catch { return false; }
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
    const email = (firebaseUser.email || "").trim().toLowerCase();
    const idToken = await firebaseUser.getIdToken(true);
    await finishFirebaseIdToken(idToken, firebaseUser.emailVerified, email);

    // Apply only the handle collected for this exact email-signup flow.
    // A stale pending handle must never be assigned to an existing or Google account.
    const pendingEmail = (window.localStorage.getItem("hangowler_pending_signup_email") || "").trim().toLowerCase();
    const pendingHandle = (window.localStorage.getItem("hangowler_pending_username") || "").trim().replace(/^@/, "");
    const isPasswordAccount = firebaseUser.providerData.some(provider => provider.providerId === "password");
    if (isPasswordAccount && email && email === pendingEmail && /^[A-Za-z0-9_]{3,24}$/.test(pendingHandle)) {
      try {
        const saved = await api("/api/profile/username", { method: "PATCH", body: JSON.stringify({ username: pendingHandle }) });
        setProfile(prev => ({ ...prev, username: saved.user.username }));
        setUsernameRequired(false);
        setUsernameDraft(saved.user.username);
        window.localStorage.removeItem("hangowler_pending_username");
        window.localStorage.removeItem("hangowler_pending_signup_email");
        const session = await api("/api/auth/me");
        if (session?.user?.id) await loadRemoteConversations("cookie-session", session.user.id);
      } catch (error) {
        setUsernameRequired(true);
        setUsernameError(error instanceof Error ? error.message : authText.usernameSaveFailed);
      }
    }
  }

  async function handleSaveUsername(e: React.FormEvent) {
    e.preventDefault();
    const username = usernameDraft.trim().replace(/^@/, "");
    if (!/^[a-zA-Z0-9_]{3,24}$/.test(username)) {
      setUsernameError(authText.usernameInvalid);
      return;
    }
    setUsernameSaving(true);
    setUsernameError("");
    try {
      const data = await api("/api/profile/username", { method: "PATCH", body: JSON.stringify({ username }) });
      setProfile(prev => ({ ...prev, username: data.user.username }));
      setUsernameRequired(false);
      setUsernameDraft(data.user.username);
      window.localStorage.removeItem("hangowler_pending_username");
      await loadRemoteConversations(authToken, userId);
    } catch (error) {
      setUsernameError(error instanceof Error ? error.message : authText.usernameSaveFailed);
    } finally { setUsernameSaving(false); }
  }

  async function handleGoogleSignIn() {
    setAuthBusy(true); setAuthError("");
    try {
      if (Capacitor.isNativePlatform()) {
        // Android uses the native Firebase/Google account picker, not a WebView popup.
        const result = await FirebaseAuthentication.signInWithGoogle({ useCredentialManager: true });
        const user = result.user;
        if (!user) throw new Error("Google sign-in did not return a user. Please try again.");
        const tokenResult = await FirebaseAuthentication.getIdToken();
        if (!tokenResult.token) throw new Error("Google sign-in did not return a secure Firebase token.");
        await finishFirebaseIdToken(tokenResult.token, Boolean(user.emailVerified), user.email || "");
      } else {
        await firebasePersistenceReady;
        const provider = new GoogleAuthProvider();
        provider.setCustomParameters({ prompt: "select_account" });
        const result = await signInWithPopup(firebaseAuth, provider);
        await finishFirebaseSignIn(result.user);
      }
    } catch (error) {
      const code = typeof error === "object" && error !== null && "code" in error ? String((error as {code?: unknown}).code ?? "") : "";
      if (Capacitor.isNativePlatform() && code !== "SIGN_IN_CANCELED" && code !== "auth/popup-closed-by-user") {
        const raw = error instanceof Error ? error.message : "";
        if (/no credentials? available|NoCredential/i.test(raw) || /NoCredential/i.test(code)) setAuthError(GOOGLE_SETUP_TEXT[authLanguage]);
        else setAuthError(raw || "Native Google sign-in failed. Please try again.");
      } else if (code === "SIGN_IN_CANCELED" || code === "auth/popup-closed-by-user") {
        setAuthError("Google sign-in was canceled.");
      } else {
        setAuthError(describeGoogleSignInError(error));
      }
    } finally { setAuthBusy(false); }
  }

  async function handleForgotPassword() {
    const email = authUsername.trim().toLowerCase();
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
      setAuthError(authText.resetEmailRequired);
      return;
    }
    setAuthBusy(true); setAuthError("");
    try {
      await firebasePersistenceReady;
      await sendPasswordResetEmail(firebaseAuth, email);
      setAuthError(authText.resetSent);
    } catch {
      setAuthError(authText.resetFailed);
    } finally { setAuthBusy(false); }
  }

  async function upgradeLegacyEmailAccount(emailInput: string, originalPassword: string) {
    const email = emailInput.trim().toLowerCase();
    // First prove the original HangOwler credentials. This creates a short-lived
    // authenticated session that the Worker requires before linking a verified
    // Firebase identity to an old email-based account.
    const legacyResponse = await fetch(apiUrl("/api/auth/login"), {
      method: "POST", credentials: "include", headers: { "content-type": "application/json" },
      body: JSON.stringify({ username: email, password: originalPassword })
    });
    const legacy = await legacyResponse.json().catch(() => ({}));
    if (!legacyResponse.ok) throw new Error(legacy.error || "Your original email or password could not be confirmed.");

    let firebaseUser: import("firebase/auth").User;
    try {
      firebaseUser = (await signInWithEmailAndPassword(firebaseAuth, email, originalPassword)).user;
    } catch (signInError) {
      const code = (signInError as { code?: string }).code ?? "";
      if (code === "auth/user-not-found") {
        try {
          firebaseUser = (await createUserWithEmailAndPassword(firebaseAuth, email, originalPassword)).user;
          if (legacy.user?.displayName) await (await import("firebase/auth")).updateProfile(firebaseUser, { displayName: legacy.user.displayName });
        } catch (createError) {
          const createCode = (createError as { code?: string }).code ?? "";
          if (createCode !== "auth/email-already-in-use") throw createError;
          await sendPasswordResetEmail(firebaseAuth, email);
          throw new Error("Your original HangOwler login is confirmed. This email already has a Firebase account, so reset its password using the link we sent. Then sign in again to finish upgrading.");
        }
      } else if (code === "auth/invalid-credential" || code === "auth/wrong-password") {
        await sendPasswordResetEmail(firebaseAuth, email);
        throw new Error("Your original HangOwler login is confirmed, but Firebase uses a different password. Reset it using the link we sent, then sign in again with the new password.");
      } else {
        throw signInError;
      }
    }

    if (!firebaseUser.emailVerified) {
      await sendEmailVerification(firebaseUser);
      await signOut(firebaseAuth).catch(() => undefined);
      throw new Error("Your original account is confirmed. We sent a verification link to your existing email. Verify it, then sign in again to finish upgrading.");
    }
    await finishFirebaseIdToken(await firebaseUser.getIdToken(true), true);
  }

  async function handleAuthSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (authMode === "register") {
      const handle = authDisplayName.trim().replace(/^@/, "");
      if (!/^[A-Za-z0-9_]{3,24}$/.test(handle)) {
        setAuthError("Choose a username with 3–24 letters, numbers or underscores.");
        return;
      }
      const email = authUsername.trim().toLowerCase();
      if (!/^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$/.test(email)) { setAuthError(authText.invalidEmail); return; }
      setUsernameDraft(handle);
      window.localStorage.setItem("hangowler_pending_username", handle);
      window.localStorage.setItem("hangowler_pending_signup_email", email);
    }
    setAuthBusy(true); setAuthError("");
    try {
      await firebasePersistenceReady;
      if (pendingGoogleLinkToken) {
        const legacyResponse = await fetch(apiUrl("/api/auth/login"), {
          method: "POST", credentials: "include", headers: { "content-type": "application/json" },
          body: JSON.stringify({ username: authUsername.trim().toLowerCase(), password: authPassword })
        });
        const legacy = await legacyResponse.json().catch(() => ({}));
        if (!legacyResponse.ok) throw new Error(legacy.error || "That original HangOwler email or password is incorrect.");
        await finishFirebaseIdToken(pendingGoogleLinkToken, true);
        return;
      }
      if (authMode === "register") {
        const credential = await createUserWithEmailAndPassword(firebaseAuth, authUsername.trim().toLowerCase(), authPassword);
        await (await import("firebase/auth")).updateProfile(credential.user, { displayName: authDisplayName.trim().replace(/^@/, "") });
        await sendEmailVerification(credential.user);
        await signOut(firebaseAuth);
        setAuthError(authText.verify);
        setAuthMode("login"); setAuthStage("email"); setSignupStep(1); setAuthPassword("");
        return;
      }
      if (!authUsername.trim().includes("@")) {
        // Username sign-in is allowed only through a linked, verified Firebase identity.
        // Never fall back to the legacy password endpoint here: doing so would let an
        // unlinked pre-Firebase account bypass the mandatory email-verification gate.
        const usernameResponse = await fetch(apiUrl("/api/auth/username-login"), {
          method: "POST", credentials: "include", headers: { "content-type": "application/json" },
          body: JSON.stringify({ username: authUsername.trim(), password: authPassword })
        });
        const usernameResult = await usernameResponse.json().catch(() => ({}));
        if (!usernameResponse.ok || typeof usernameResult.idToken !== "string") {
          throw new Error(usernameResult.error || "This account needs email verification first. Sign in with the original email address and password to finish securing your account.");
        }
        await finishFirebaseIdToken(usernameResult.idToken, true);
        return;
      } else {
        // If this is an old email-identifier account, establish its original
        // password session first. The Worker will only link a verified Firebase
        // identity to that exact legacy row when this session is present.
        const legacyProof = await fetch(apiUrl("/api/auth/login"), {
          method: "POST", credentials: "include", headers: { "content-type": "application/json" },
          body: JSON.stringify({ username: authUsername.trim().toLowerCase(), password: authPassword })
        });
        if (!legacyProof.ok && legacyProof.status !== 401) {
          const result = await legacyProof.json().catch(() => ({}));
          throw new Error(result.error || "Could not verify your existing HangOwler account.");
        }
        try {
          const credential = await signInWithEmailAndPassword(firebaseAuth, authUsername.trim().toLowerCase(), authPassword);
          await finishFirebaseSignIn(credential.user);
        } catch (firebaseError) {
          const code = (firebaseError as {code?:string}).code ?? "";
          if (code === "auth/user-not-found" || code === "auth/invalid-credential" || code === "auth/wrong-password" || code === "auth/email-already-in-use") {
            await upgradeLegacyEmailAccount(authUsername, authPassword);
          } else throw firebaseError;
        }
      }
    } catch (error) { setAuthError(describeEmailAuthError(error, "Could not sign in.")); }
    finally { setAuthBusy(false); }
  }

  useEffect(() => {
    let cancelled = false;
    (async () => {
      if (!authToken) { setProfile(prev => ({ ...prev, isAuthenticated: false })); setAuthLoading(false); return; }
      // On Android, check the native Firebase session first. If it exists, restore the
      // server session directly instead of waiting for a predictable cookie 401 round-trip.
      // This keeps the signed-in startup path to one authentication request.
      let nativeSessionChecked = false;
      try {
        if (Capacitor.isNativePlatform()) {
          nativeSessionChecked = true;
          if (await restoreSessionFromFirebase()) return;
        }
        const response = await fetch(apiUrl("/api/auth/me"), { credentials: "include" });
        if (response.status === 401) {
          // A first native Firebase restoration can fail transiently while the plugin
          // or network is starting. Retry it before treating the server 401 as sign-out.
          if (await restoreSessionFromFirebase()) return;
          window.localStorage.removeItem("hangowler_token");
          if (!cancelled) { setConversations([]); setAuthToken(""); setProfile(prev => ({ ...prev, isAuthenticated: false })); }
          return;
        }
        if (!response.ok) throw new Error("Session check failed");
        const data = await response.json();
        if (!data?.user?.id) throw new Error("The account session returned no profile.");
        if (cancelled) return;
        setConversations([]);
        setUserId(data.user.id);
        const displayName = String(data.user.displayName ?? "").trim();
        const username = String(data.user.username ?? "").trim();
        identityLoadedRef.current = Boolean(displayName || username);
        setProfile(prev => ({ ...prev, displayName: displayName || username, username, bio: data.user.bio ?? "", profileVisibility: data.user.profileVisibility ?? "public", status: data.user.status ?? "Online", isAuthenticated: true }));
        setUsernameRequired(Boolean(data.usernameRequired));
        setUsernameDraft(username);
        if (!data.usernameRequired) await loadRemoteConversations(authToken, data.user.id);
      } catch {
        // Retry Firebase-backed session recovery after a transient API/network failure.
        // Never render an empty authenticated profile (the misleading single "H" avatar).
        if (!cancelled && await restoreSessionFromFirebase()) return;
        if (!cancelled) {
          // Do not use the stale profile captured before /api/auth/me completed: a later
          // conversations/messages failure must not erase a successfully loaded identity.
          const hasLoadedIdentity = identityLoadedRef.current || Boolean(profile.displayName.trim() || profile.username.trim());
          setProfile(prev => ({ ...prev, isAuthenticated: hasLoadedIdentity || Boolean(prev.displayName.trim() || prev.username.trim()) }));
          if (!hasLoadedIdentity) {
            setAuthMode("login");
            setAuthError("HangOwler couldn't load your account details. Your account hasn't been deleted. Check your connection and sign in again.");
          }
        }
      } finally { if (!cancelled) setAuthLoading(false); }
    })();
    return () => { cancelled = true; };
  }, []);

  useEffect(() => {
    if (!authToken || !activeChatId) { setSharedLocations([]); return; }
    let cancelled = false;
    const refreshLocations = async () => {
      try {
        const [locations, requests] = await Promise.all([api(`/api/conversations/${activeChatId}/locations`), api(`/api/conversations/${activeChatId}/locations/requests`)]);
        if (!cancelled) { setSharedLocations(locations.locations ?? []); setLocationRequests(requests.requests ?? []); }
      } catch { /* keep last known shares */ }
    };
    void refreshLocations();
    const timer = window.setInterval(refreshLocations, 10000);
    return () => { cancelled = true; window.clearInterval(timer); };
  }, [authToken, activeChatId]);

  async function requestLocationApproval() {
    if (!activeConversation || !authToken) return;
    try { const data = await api(`/api/conversations/${activeConversation.id}/locations/requests`, { method: "POST", body: JSON.stringify({}) }); setLocationStatus(`Approval request sent to ${data.requested} member(s). Share again after they approve.`); }
    catch (error) { setLocationStatus(error instanceof Error ? error.message : "Could not request location approval."); }
  }
  async function shareCurrentLocation() {
    if (!activeConversation || !authToken) return;
    if (!navigator.geolocation) { setLocationStatus("Location is not supported by this browser."); return; }
    try {
      const position = await new Promise<GeolocationPosition>((resolve, reject) => navigator.geolocation.getCurrentPosition(resolve, reject, { enableHighAccuracy: true, timeout: 15000, maximumAge: 10000 }));
      await api(`/api/conversations/${activeConversation.id}/locations`, { method: "POST", body: JSON.stringify({ latitude: position.coords.latitude, longitude: position.coords.longitude, accuracy: position.coords.accuracy, durationMinutes: 60 }) });
      setLocationSharing(true); setLocationStatus("Your location is shared with members who approved. It expires in 1 hour.");
    } catch (error) { setLocationStatus(error instanceof Error ? error.message : "Could not share your location."); }
  }
  async function stopLocationSharing() {
    if (!activeConversation || !authToken) return;
    try { await api(`/api/conversations/${activeConversation.id}/locations`, { method: "DELETE" }); setLocationSharing(false); setLocationStatus("Location sharing stopped."); }
    catch (error) { setLocationStatus(error instanceof Error ? error.message : "Could not stop location sharing."); }
  }
  async function decideLocationRequest(ownerId: string, decision: "approve" | "decline") {
    if (!activeConversation) return;
    try { await api(`/api/conversations/${activeConversation.id}/locations/requests/${ownerId}`, { method: "POST", body: JSON.stringify({ decision }) }); setLocationRequests(prev => prev.filter(item => item.owner_id !== ownerId)); setLocationStatus(decision === "approve" ? "Location request approved." : "Location request declined."); }
    catch (error) { setLocationStatus(error instanceof Error ? error.message : "Could not update location request."); }
  }

  const callController = useMemo(() => new CallController(), []);

  useEffect(() => {
    if (!authToken || !activeChatId) return;
    let stopped = false;
    let fallbackTimer: number | undefined;
    let socket: WebSocket | undefined;
    let markedRead = false;
    setTypingActive(false);
    const refresh = async () => {
      try {
        const data = await api(`/api/conversations/${activeChatId}/messages`);
        if (stopped) return;
        let clearedAt = "";
        try { clearedAt = (JSON.parse(window.localStorage.getItem("hangowler_cleared_chats") || "{}") as Record<string,string>)[activeChatId] ?? ""; } catch { /* ignore damaged local cache */ }
        const visibleMessages = (data.messages ?? []).filter((m: {created_at:string}) => !clearedAt || Date.parse(m.created_at) > Date.parse(clearedAt));
        const messages = visibleMessages.map((m: { id: string; text: string; created_at: string; sender_id: string; attachment_name?: string|null; attachment_data_url?: string|null; read_by_count?: number; edited_at?:string|null; deleted_at?:string|null; pinned_at?:string|null; reactions?:string|null; reply_to_message_id?:string|null; reply_to_text?:string|null; reply_to_sender_id?:string|null }) => ({
          id: m.id, sender: m.sender_id === userId ? "me" as const : "them" as const, text: m.text,
          timestamp: new Date(m.created_at).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }), attachmentName: m.attachment_name ?? undefined, attachmentDataUrl: m.attachment_data_url ?? undefined, readByCount: Number(m.read_by_count ?? 0), editedAt:m.edited_at ?? undefined, deletedAt:m.deleted_at ?? undefined, pinnedAt:m.pinned_at ?? undefined, expiresAt:(m as {expires_at?:string|null}).expires_at ?? undefined, reactions: typeof m.reactions === "string" ? JSON.parse(m.reactions) : [], replyToMessageId:m.reply_to_message_id ?? undefined, replyToText:m.reply_to_text ?? undefined, replyToSenderId:m.reply_to_sender_id ?? undefined
        }));
        setConversations(prev => prev.map(conv => conv.id === activeChatId ? { ...conv, messages, lastMessage: messages[messages.length - 1]?.text || (messages[messages.length - 1]?.attachmentName ? `Attachment: ${messages[messages.length - 1].attachmentName}` : "No messages yet") } : conv));
        if (!markedRead && preferences.readReceipts) { markedRead = true; void api("/api/conversations/" + activeChatId + "/read", { method: "POST" }).catch(() => undefined); }
      } catch { /* keep the last successfully loaded messages visible */ }
    };
    const startFallback = () => {
      if (!stopped && fallbackTimer === undefined) fallbackTimer = window.setInterval(refresh, 4000);
    };
    void refresh();
    try {
      const socketOrigin = API_BASE_URL || window.location.origin;
      const socketUrl = new URL(`/api/conversations/${activeChatId}/live`, socketOrigin);
      socketUrl.protocol = socketUrl.protocol === "https:" ? "wss:" : "ws:";
      socket = new WebSocket(socketUrl.toString(), ["hangowler"]);
      chatSocketRef.current = socket;
      socket.onmessage = event => {
        if (stopped) return;
        try {
          const message = JSON.parse(String(event.data)) as { kind?: string; id?: string; messageId?: string; senderId?: string; text?: string; createdAt?: string; editedAt?: string; deletedAt?: string; pinnedAt?: string; reactions?: Array<{emoji:string;count:number}>; replyToMessageId?:string|null; replyToText?:string|null; replyToSenderId?:string|null; attachmentName?: string|null; attachmentDataUrl?: string|null; conversationId?: string; senderName?: string; signal?: unknown };
          if (message.kind === "typing" && message.senderId && message.senderId !== userId) {
            setTypingActive(true);
            if (typingTimerRef.current) window.clearTimeout(typingTimerRef.current);
            typingTimerRef.current = window.setTimeout(() => setTypingActive(false), 4000);
            return;
          }
          if (message.kind === "disappearing-changed" && typeof (message as { seconds?: number }).seconds === "number") { setDisappearSeconds((message as { seconds: number }).seconds); return; }
          if (message.kind === "call-signal") {
            void callController.onSignal(message as Parameters<CallController["onSignal"]>[0]);
            return;
          }
          if (message.kind === "message-edited" && message.messageId) {
            setConversations(prev => prev.map(conv => conv.id !== activeChatId ? conv : {...conv,messages:conv.messages.map(item => item.id === message.messageId ? {...item,text:message.text ?? item.text,editedAt:message.editedAt} : item)}));
            return;
          }
          if (message.kind === "message-deleted" && message.messageId) {
            setConversations(prev => prev.map(conv => conv.id !== activeChatId ? conv : {...conv,messages:conv.messages.map(item => item.id === message.messageId ? {...item,text:"",attachmentName:undefined,attachmentDataUrl:undefined,deletedAt:message.deletedAt} : item)}));
            return;
          }
          if ((message.kind === "message-pinned" || message.kind === "message-unpinned") && message.messageId) {
            setConversations(prev => prev.map(conv => conv.id !== activeChatId ? conv : {...conv,messages:conv.messages.map(item => item.id === message.messageId ? {...item,pinnedAt:message.kind === "message-pinned" ? message.pinnedAt : undefined} : item)}));
            return;
          }
          if (message.kind === "message-reactions" && message.messageId) {
            setConversations(prev => prev.map(conv => conv.id !== activeChatId ? conv : {...conv,messages:conv.messages.map(item => item.id === message.messageId ? {...item,reactions:message.reactions ?? []} : item)}));
            return;
          }
          if (!message.id || typeof message.text !== "string" || typeof message.createdAt !== "string") return;
          const mapped = { id: message.id, sender: message.senderId === userId ? "me" as const : "them" as const, text: message.text, timestamp: new Date(message.createdAt).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }), attachmentName: message.attachmentName ?? undefined, attachmentDataUrl: message.attachmentDataUrl ?? undefined, readByCount: 0, replyToMessageId:message.replyToMessageId ?? undefined, replyToText:message.replyToText ?? undefined, replyToSenderId:message.replyToSenderId ?? undefined, expiresAt:(message as { expiresAt?: string | null }).expiresAt ?? undefined };
          if (message.senderId !== userId && document.visibilityState === "hidden" && preferences.notificationsEnabled && "Notification" in window && Notification.permission === "granted") {
            navigator.serviceWorker?.ready.then(registration => registration.showNotification("New HangOwler message", {
              body: mapped.text.slice(0, 120), icon: "/icon-192.png", tag: "hangowler-" + message.id,
              data: { url: "/#chat-" + activeChatId }
            })).catch(() => {});
          }
          setConversations(prev => prev.map(conv => conv.id === activeChatId
            ? { ...conv, lastMessage: mapped.text, messages: conv.messages.some(item => item.id === mapped.id) ? conv.messages : [...conv.messages, mapped] }
            : conv));
          if (message.senderId !== userId && preferences.readReceipts) void api("/api/conversations/" + activeChatId + "/read", { method: "POST" }).catch(() => undefined);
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
      if (chatSocketRef.current === socket) chatSocketRef.current = null;
    };
  }, [authToken, activeChatId, userId, preferences.notificationsEnabled, preferences.readReceipts, callController]);

  useEffect(() => {
    if (!authToken || !userId) return;
    void api("/api/blocks").then(data => setBlockedUsers(data.blocks ?? [])).catch(() => undefined);
    void api("/api/conversation-prefs").then(data => {
      const next: Record<string, { mutedUntil: string | null; archived: boolean }> = {};
      for (const pref of data.prefs ?? []) next[pref.conversationId] = { mutedUntil: pref.mutedUntil, archived: pref.archived === true };
      setChatPrefs(next);
    }).catch(() => undefined);
  }, [authToken, userId]);

  useEffect(() => {
    if (!authToken || !userId) return;
    void api("/api/privacy").then(data => setLastSeenSetting(data.lastSeen === "nobody" ? "nobody" : "everyone")).catch(() => undefined);
  }, [authToken, userId]);

  useEffect(() => {
    setPeerPresence(null); setDisappearSeconds(0);
    if (!authToken || !activeChatId) return;
    let stopped = false;
    const load = () => void api(`/api/conversations/${activeChatId}/presence`).then(data => { if (!stopped) setPeerPresence(data); }).catch(() => undefined);
    load();
    void api(`/api/conversations/${activeChatId}/disappearing`).then(data => { if (!stopped) setDisappearSeconds(Number(data.seconds) || 0); }).catch(() => undefined);
    const timer = window.setInterval(load, 30000);
    return () => { stopped = true; window.clearInterval(timer); };
  }, [authToken, activeChatId]);

  // Disappearing messages: drop expired messages from the screen without waiting for a reload.
  useEffect(() => {
    const timer = window.setInterval(() => {
      const cutoff = Date.now();
      setConversations(prev => prev.some(conv => conv.messages.some(item => item.expiresAt && Date.parse(item.expiresAt) <= cutoff))
        ? prev.map(conv => ({ ...conv, messages: conv.messages.filter(item => !item.expiresAt || Date.parse(item.expiresAt) > cutoff) }))
        : prev);
    }, 5000);
    return () => window.clearInterval(timer);
  }, []);

  async function forwardTo(target: Conversation) {
    const source = forwardMessage;
    setForwardMessage(null);
    if (!source) return;
    try {
      await api(`/api/conversations/${target.id}/messages`, { method: "POST", body: JSON.stringify({ text: source.text, ...(source.attachmentName && source.attachmentDataUrl ? { attachmentName: source.attachmentName, attachmentDataUrl: source.attachmentDataUrl } : {}) }) });
      alert(chatText.forwarded);
    } catch (error) { alert(error instanceof Error ? error.message : chatText.actionFailed); }
  }

  function describeLastSeen(iso: string): string {
    const minutes = Math.max(1, Math.round((Date.now() - Date.parse(iso)) / 60000));
    const time = minutes < 60 ? `${minutes} min` : minutes < 1440 ? `${Math.round(minutes / 60)} h` : new Date(iso).toLocaleDateString();
    return chatText.lastSeen.replace("{time}", time);
  }

  async function updateChatPrefs(conversationId: string, change: { mutedUntil?: string | null; archived?: boolean }) {
    try {
      const saved = await api(`/api/conversations/${conversationId}/prefs`, { method: "PUT", body: JSON.stringify(change) });
      setChatPrefs(prev => ({ ...prev, [conversationId]: { mutedUntil: saved.mutedUntil ?? null, archived: saved.archived === true } }));
      return true;
    } catch { alert(chatText.actionFailed); return false; }
  }

  async function setUserBlocked(person: { userId: string; displayName: string; username: string | null }, blocked: boolean) {
    try {
      if (blocked) { await api("/api/blocks", { method: "POST", body: JSON.stringify({ userId: person.userId }) }); setBlockedUsers(prev => prev.some(item => item.userId === person.userId) ? prev : [person, ...prev]); }
      else { await api(`/api/blocks/${person.userId}`, { method: "DELETE" }); setBlockedUsers(prev => prev.filter(item => item.userId !== person.userId)); }
    } catch { alert(chatText.actionFailed); }
  }

  useEffect(() => {
    if (activeTab === "contacts" && authToken) void refreshGroupInvites();
  }, [activeTab, authToken]);

  useEffect(() => {
    saveHangOwlerState({ conversations, preferences, profile });
  }, [conversations, preferences, profile]);

  // In-app back stack. Every forward step (open a chat, leave the Chats tab, open a settings sub-view or the
  // new-chat form) pushes one browser-history entry, so the Android back button / browser back steps back
  // through the app instead of leaving it. Back on the Chats list is the only place that exits the app.
  type NavSnapshot = { tab: TabKey; chat: string | null; settings: SettingsSubView; creating: boolean };
  const navSnapshot: NavSnapshot = { tab: activeTab, chat: activeChatId, settings: settingsView, creating: creatingChat };
  const navStack = useRef<NavSnapshot[]>([]);
  const navLast = useRef<NavSnapshot>(navSnapshot);
  const navApplyingPop = useRef(false);
  const navSwallowPop = useRef(false);
  const sameNav = (x: NavSnapshot, y: NavSnapshot) => x.tab === y.tab && x.chat === y.chat && x.settings === y.settings && x.creating === y.creating;

  useEffect(() => {
    if (!authToken) { navStack.current = []; navLast.current = navSnapshot; return; }
    if (navApplyingPop.current) { navApplyingPop.current = false; navLast.current = navSnapshot; return; }
    if (sameNav(navLast.current, navSnapshot)) return;
    const top = navStack.current[navStack.current.length - 1];
    if (top && sameNav(top, navSnapshot)) {
      // The UI itself went "back" (e.g. a back arrow, or a chat was left/deleted): consume the matching history entry.
      navStack.current.pop();
      navSwallowPop.current = true;
      window.history.back();
    } else if (navLast.current.tab !== navSnapshot.tab && navLast.current.tab !== "chats" && navSnapshot.tab !== "chats" && navLast.current.chat === null && navSnapshot.chat === null && navLast.current.settings === navSnapshot.settings && navLast.current.creating === navSnapshot.creating) {
      // Switching between non-Chats tabs does not add history entries.
    } else {
      navStack.current.push(navLast.current);
      window.history.pushState({ hangowlerNav: navStack.current.length }, "");
    }
    navLast.current = navSnapshot;
  });

  useEffect(() => {
    function handlePopState() {
      if (navSwallowPop.current) { navSwallowPop.current = false; return; }
      setMenuOpen(false);
      setEmojiOpen(false);
      const previous = navStack.current.pop();
      if (!previous) return; // nothing left in the app: let the platform handle back (exits from the Chats list)
      navApplyingPop.current = true;
      setActiveTab(previous.tab);
      setActiveChatId(previous.chat);
      setSettingsView(previous.settings);
      setCreatingChat(previous.creating);
      setAttachedFile(null);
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
      const archived = chatPrefs[conversation.id]?.archived === true;
      const matchesType = filterType === "archived"
        ? archived
        : !archived && (filterType === "all" || (filterType === "group" ? conversation.isGroup : !conversation.isGroup));
      const matchesSearch =
        !query ||
        conversation.title.toLocaleLowerCase().includes(query) ||
        conversation.lastMessage.toLocaleLowerCase().includes(query);
      return matchesType && matchesSearch;
    });
  }, [conversations, filterType, searchTerm, chatPrefs]);

  function openConversation(id: string) {
    setMenuOpen(false);
    setMoreMenuOpen(false);
    setEmojiOpen(false);
    setStickerOpen(false);
    setAttachmentMenuOpen(false);
    setAttachedFile(null);
    setReplyTarget(null);
    setActiveChatId(id);
    if (authToken && preferences.readReceipts) void api("/api/conversations/" + id + "/read", { method: "POST" }).catch(() => undefined);
  }

  function closeConversation() {
    setMenuOpen(false);
    setMoreMenuOpen(false);
    setEmojiOpen(false);
    setStickerOpen(false);
    setAttachmentMenuOpen(false);
    setAttachedFile(null);
    setActiveChatId(null);
    if (window.location.hash.startsWith("#chat-")) {
      window.history.replaceState({}, "", window.location.pathname + window.location.search);
    }
  }

  useEffect(() => {
    const query = (newChatIsGroup ? groupMemberSearch : newChatName).trim().replace(/^@/, "");
    if (!authToken || query.length < 2) {
      setUserSearchResults([]);
      setUserSearchLoading(false);
      return;
    }
    let cancelled = false;
    const timer = window.setTimeout(async () => {
      setUserSearchLoading(true);
      try {
        const response = await fetch(apiUrl(`/api/users/search?q=${encodeURIComponent(query)}`), { headers: { } });
        const data = response.ok ? await response.json() : { users: [] };
        if (!cancelled) setUserSearchResults(data.users ?? []);
      } catch {
        if (!cancelled) setUserSearchResults([]);
      } finally {
        if (!cancelled) setUserSearchLoading(false);
      }
    }, 250);
    return () => { cancelled = true; window.clearTimeout(timer); };
  }, [authToken, creatingChat, newChatIsGroup, newChatName, groupMemberSearch]);

  async function startPrivateChatWith(username: string) {
    if (creatingConversation) return;
    setCreatingConversation(true);
    setCreateConversationError("");
    try {
      const data = await api("/api/conversations", { method: "POST", body: JSON.stringify({ title: username, isGroup: false }) });
      const newConv: Conversation = { ...data.conversation, messages: [] };
      setConversations(prev => [newConv, ...prev.filter(item => item.id !== newConv.id)]);
      setNewChatName(""); setCreatingChat(false);
      openConversation(newConv.id);
    } catch (error) {
      setCreateConversationError(error instanceof Error ? error.message : contactsText.startChatFailed);
    } finally { setCreatingConversation(false); }
  }

  async function handleCreateConversation(e: React.FormEvent) {
    e.preventDefault();
    if (creatingConversation) return;
    const cleaned = newChatName.trim();
    if (!cleaned) {
      setCreateConversationError(newChatIsGroup ? "Enter a name for your group first." : "Enter a username to start a private chat.");
      return;
    }
    if (cleaned.length > 80) {
      setCreateConversationError("Keep the conversation name to 80 characters or fewer.");
      return;
    }
    if (newChatIsGroup && selectedGroupMembers.length + 1 > preferences.maxParticipants) {
      setCreateConversationError("This group would exceed your participant limit. Remove some people or raise the limit in Settings.");
      return;
    }

    setCreatingConversation(true);
    setCreateConversationError("");
    try {
      if (authToken) {
        const data = await api("/api/conversations", { method: "POST", body: JSON.stringify({ title: cleaned, isGroup: newChatIsGroup, maxParticipants: newChatIsGroup ? preferences.maxParticipants : 2 }) });
        const newConv: Conversation = { ...data.conversation, messages: [] };
        if (newChatIsGroup && selectedGroupMembers.length) {
          const inviteResults = await Promise.allSettled(selectedGroupMembers.map(username => api(`/api/conversations/${newConv.id}/members`, { method: "POST", body: JSON.stringify({ userId: username }) })));
          const failedInvites = inviteResults.filter(result => result.status === "rejected").length;
          if (failedInvites) setCreateConversationError(`Group created, but ${failedInvites} invitation(s) could not be sent. You can invite those members from Group options.`);
        }
        setConversations(prev => [newConv, ...prev.filter(item => item.id !== newConv.id)]);
        setNewChatName("");
        setNewChatIsGroup(false);
        setSelectedGroupMembers([]);
        setGroupMemberSearch("");
        setCreatingChat(false);
        openConversation(newConv.id);
        return;
      }
      const newConv: Conversation = {
        id: `conv-${Date.now()}`,
        title: cleaned,
        isGroup: newChatIsGroup,
        lastMessage: "Conversation started",
        messages: [],
      };
      setConversations(prev => [newConv, ...prev]);
      setNewChatName("");
      setNewChatIsGroup(false);
      setCreatingChat(false);
      openConversation(newConv.id);
    } catch (error) {
      setCreateConversationError(error instanceof Error ? error.message : "Could not create the conversation. Please try again.");
    } finally {
      setCreatingConversation(false);
    }
  }

  async function runMessageAction(message: Conversation["messages"][number], action: "edit" | "delete" | "pin" | "react" | "reply" | "forward") {
    if (!activeConversation || !authToken) return;
    const base = "/api/conversations/" + activeConversation.id + "/messages/" + message.id;
    try {
      setMessageActionError("");
      if (action === "reply") { setReplyTarget(message); return; }
      if (action === "forward") { setForwardMessage(message); return; }
      if (action === "edit") {
        const text = window.prompt("Edit message", message.text);
        if (text === null || !text.trim()) return;
        const data = await api(base, { method:"PATCH", body:JSON.stringify({text}) });
        setConversations(prev => prev.map(conv => conv.id !== activeConversation.id ? conv : {...conv,messages:conv.messages.map(item => item.id === message.id ? {...item,text:data.message.text,editedAt:data.message.editedAt} : item)}));
      } else if (action === "delete") {
        if (!window.confirm("Delete this message for everyone?")) return;
        await api(base,{method:"DELETE"});
        setConversations(prev => prev.map(conv => conv.id !== activeConversation.id ? conv : {...conv,messages:conv.messages.map(item => item.id === message.id ? {...item,text:"",attachmentName:undefined,attachmentDataUrl:undefined,deletedAt:new Date().toISOString()} : item)}));
      } else if (action === "pin") {
        const pinned = Boolean(message.pinnedAt);
        await api(base + "/pin",{method:pinned ? "DELETE" : "POST"});
        setConversations(prev => prev.map(conv => conv.id !== activeConversation.id ? conv : {...conv,messages:conv.messages.map(item => item.id === message.id ? {...item,pinnedAt:pinned ? undefined : new Date().toISOString()} : item)}));
      } else {
        const data = await api(base + "/reactions",{method:"POST",body:JSON.stringify({emoji:"👍"})});
        setConversations(prev => prev.map(conv => conv.id !== activeConversation.id ? conv : {...conv,messages:conv.messages.map(item => item.id === message.id ? {...item,reactions:data.reactions} : item)}));
      }
    } catch (error) { setMessageActionError(error instanceof Error ? error.message : "Message action failed."); }
  }
  async function handleSendMessage(e: React.FormEvent) {
    e.preventDefault();
    if (!activeConversation) return;

    const trimmed = draftText.trim();
    if (!trimmed && !attachedFile) return;
    if (attachedFile && attachedFile.size > (authToken ? 1024 * 1024 : 3 * 1024 * 1024)) {
      alert(authToken ? "Photos and videos are currently limited to 1 MB each while cloud media storage is being prepared." : "Please choose a file smaller than 3 MB for now.");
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
        alert(chatText.fileOpenFailed);
        return;
      }
    }

    if (authToken) {
      if (attachedFile && attachedFile.size > 1024 * 1024) { alert(chatText.fileTooBig); return; }
      try {
        const data = await api(`/api/conversations/${activeConversation.id}/messages`, { method: "POST", body: JSON.stringify({ text: trimmed, ...(replyTarget ? { replyToMessageId: replyTarget.id } : {}), ...(attachedFile ? { attachmentName: attachedFile.name, attachmentDataUrl } : {}) }) });
        const message = data.message;
        const mapped = { id: message.id, sender: "me" as const, text: message.text, timestamp: new Date(message.createdAt).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }), attachmentName: message.attachmentName ?? undefined, attachmentDataUrl: message.attachmentDataUrl ?? undefined, replyToMessageId:message.replyToMessageId ?? undefined, replyToText:message.replyToText ?? undefined, replyToSenderId:message.replyToSenderId ?? undefined };
        setConversations(prev => prev.map(conv => conv.id === activeConversation.id ? { ...conv, lastMessage: trimmed || `Attachment: ${attachedFile?.name}`, messages: [...conv.messages, mapped] } : conv));
        setDraftText(""); setReplyTarget(null); setAttachedFile(null); setEmojiOpen(false); setStickerOpen(false); setAttachmentMenuOpen(false); [fileInputRef, photoInputRef, cameraInputRef].forEach(ref => { if (ref.current) ref.current.value = ""; }); return;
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
    setStickerOpen(false);
    setAttachmentMenuOpen(false);
    [fileInputRef, photoInputRef, cameraInputRef].forEach(ref => { if (ref.current) ref.current.value = ""; });
  }


  function updateGroupChatSetting(conversationId: string, key: "mediaVisible" | "restricted" | "favorite", value: boolean) {
    setGroupChatSettings(prev => {
      const current = prev[conversationId] ?? { mediaVisible: true, restricted: false, favorite: false, lists: [] };
      return { ...prev, [conversationId]: { ...current, [key]: value } };
    });
  }

  function addGroupToList(conversationId: string) {
    const name = window.prompt("Enter a list name (for example: Family, Work, Friends):");
    if (!name?.trim()) return;
    setGroupChatSettings(prev => {
      const current = prev[conversationId] ?? { mediaVisible: true, restricted: false, favorite: false, lists: [] };
      return { ...prev, [conversationId]: { ...current, lists: Array.from(new Set([...current.lists, name.trim()])) } };
    });
    alert(chatText.groupAdded);
  }

  function exportConversation(conversation: Conversation) {
    const exportData = { title: conversation.title, exportedAt: new Date().toISOString(), messages: conversation.messages };
    const blob = new Blob([JSON.stringify(exportData, null, 2)], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = `hangowler-${conversation.title.trim().replace(/[^a-z0-9-_]+/gi, "-") || "group-chat"}.json`;
    link.click();
    URL.revokeObjectURL(url);
    setMenuOpen(false);
  }

  async function reportGroup(conversation: Conversation) {
    const reason = window.prompt("Why are you reporting this group?");
    if (!reason?.trim()) return;
    try {
      await api(`/api/conversations/${conversation.id}/report`, { method: "POST", body: JSON.stringify({ reason: reason.trim() }) });
      alert(chatText.reportSent);
    } catch (error) { alert(error instanceof Error ? error.message : "Could not submit this report."); }
    setMenuOpen(false);
  }

  function handleClearMessages(conversationId: string) {
    if (!window.confirm("Clear all messages in this conversation on this device? Other members' copies will not be affected.")) return;
    try {
      const cleared = JSON.parse(window.localStorage.getItem("hangowler_cleared_chats") || "{}") as Record<string,string>;
      cleared[conversationId] = new Date().toISOString();
      window.localStorage.setItem("hangowler_cleared_chats", JSON.stringify(cleared));
    } catch { alert(chatText.clearFailed); return; }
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
    callController.endCall();
    void fetch(apiUrl("/api/auth/logout"), { method: "POST" }).catch(() => undefined);
    void signOut(firebaseAuth).catch(() => {
      // The HangOwler session is cleared even if Firebase cleanup fails.
    });
    window.localStorage.removeItem("hangowler_token");
    window.localStorage.removeItem("hangowler_state_v1");
    window.localStorage.removeItem("hangowler_call_history");
    setCallHistory([]);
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

  // Voice and video calling are enabled in Preview and the beta app.
  const callsEnabled = true;
  const [callState, setCallState] = useState<CallState>(() => callController.getState());
  const [callHistory, setCallHistory] = useState<CallHistoryEntry[]>([]);
  const [callHistoryLoading, setCallHistoryLoading] = useState(false);
  const [callHistoryError, setCallHistoryError] = useState("");
  const [callHistoryFilter, setCallHistoryFilter] = useState<CallHistoryFilter>("all");
  const callStartTimes = useRef<Record<string,number>>({});
  const lastLoggedCall = useRef<string | null>(null);
  const callT = callText(authLanguage);
  useEffect(() => callController.subscribe(setCallState), [callController]);
  useEffect(() => {
    if (!Capacitor.isNativePlatform()) return;
    if (callState.phase === "ringing" && callState.direction === "incoming") {
      void HangOwlerRinger.startIncomingAlert().catch(() => undefined);
    } else {
      void HangOwlerRinger.stopIncomingAlert().catch(() => undefined);
    }
    return () => { void HangOwlerRinger.stopIncomingAlert().catch(() => undefined); };
  }, [callState.phase, callState.direction]);

  useEffect(() => {
    if (!callsEnabled || !profile.isAuthenticated) return;
    callController.startInbox();
    return () => callController.stopInbox();
  }, [callsEnabled, profile.isAuthenticated, callController]);
  useEffect(() => {
    const callId = callState.callId;
    if (!callId) return;
    if (callState.phase === "calling" || callState.phase === "ringing") { callStartTimes.current[callId] ??= Date.now(); return; }
    if (callState.phase !== "ended" || lastLoggedCall.current === callId || !callState.conversationId || !callState.peerId || !callState.direction) return;
    lastLoggedCall.current = callId;
    const endedAt = Date.now();
    const entry: CallHistoryEntry = { callId, conversationId: callState.conversationId, peerId: callState.peerId, peerName: callState.peerName, media: callState.media, direction: callState.direction, startedAt: callStartTimes.current[callId] ?? callState.connectedAt ?? endedAt, endedAt, connectedAt: callState.connectedAt, error: callState.error };
    setCallHistory(previous => [entry, ...previous.filter(item => item.callId !== callId)].slice(0,100));
    setCallHistoryError("");
    void api("/api/calls/history", { method: "POST", body: JSON.stringify(entry) })
      .catch(() => setCallHistoryError(callT["err_signalling-failed"]));
    delete callStartTimes.current[callId];
  }, [callState]);

  // Call history is account data, not browser-local data. Load it after the verified
  // session is restored so it is identical on the web app and native APK.
  useEffect(() => {
    if (!profile.isAuthenticated || !userId) {
      setCallHistory([]);
      setCallHistoryError("");
      setCallHistoryLoading(false);
      return;
    }
    let active = true;
    setCallHistoryLoading(true);
    setCallHistoryError("");
    void api("/api/calls/history")
      .then(data => {
        if (!active) return;
        setCallHistory(Array.isArray(data.calls) ? data.calls.slice(0,100) : []);
      })
      .catch(() => {
        if (!active) return;
        setCallHistoryError(callT["err_signalling-failed"]);
      })
      .finally(() => { if (active) setCallHistoryLoading(false); });
    return () => { active = false; };
  }, [profile.isAuthenticated, userId]);
  useEffect(() => {
    document.documentElement.lang = authLanguage;
    document.documentElement.dir = authLanguage === "ar" ? "rtl" : "ltr";
  }, [authLanguage]);

  if (authLoading) return (
    <div className="hangowler-signed-out auth-startup" role="status" aria-live="polite" aria-label="Opening HangOwler">
      <div className="auth-startup-brand" aria-hidden="true">
        <div className="auth-startup-mark">🦉</div>
        <strong>HangOwler</strong>
        <span>Stay close to your people</span>
      </div>
      <span className="auth-startup-ring" aria-hidden="true" />
    </div>
  );

  if (!profile.isAuthenticated) {
    const identityValid = authMode === "register" ? /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(authUsername.trim()) : authUsername.trim().length >= 3;
    return (
      <div className="hangowler-signed-out auth-figma auth-flow">
        <label className="auth-language auth-language-figma" aria-label="Choose language"><span>◎</span><select value={authLanguage} onChange={e => changeAuthLanguage(e.target.value as AuthLanguage)}>{APP_LANGUAGES.map(language => <option key={language} value={language}>{LANGUAGE_LABELS[language]}</option>)}</select><span>⌄</span></label>
        <header className="auth-flow-brand">
          <div className="auth-flow-owl" aria-hidden="true"><img src="/icon.svg" alt="" /></div>
          <div className="auth-flow-wordmark"><span>Hang</span><strong>Owler</strong></div>
          <p>Hangout · Chat · Connect</p>
        </header>
        {authStage === "email" ? (
          <main className="auth-flow-card">
            <div className="auth-flow-eyebrow">YOUR NIGHT OWL COMMUNITY</div>
            <h1>Welcome to HangOwler</h1>
            <p className="auth-flow-subtitle">Good conversations start here.</p>
            <form className="auth-flow-form" onSubmit={e => { e.preventDefault(); if (!identityValid) { setAuthError(authMode === "register" ? authText.invalidEmail : authText.emailOrUsername); return; } setAuthError(""); setAuthStage("details"); }}>
              <label className="auth-flow-field"><span>{authMode === "register" ? authText.emailLabel : authText.emailOrUsername}</span><input type="text" inputMode={authMode === "register" ? "email" : "text"} autoComplete={authMode === "register" ? "email" : "username"} autoCapitalize="none" spellCheck={false} disabled={authBusy} value={authUsername} onChange={e => { setAuthUsername(e.target.value); setAuthError(""); }} placeholder={authMode === "register" ? "you@example.com" : "Email or username"} required /></label>
              {authError && <p className="auth-error" role="alert">{authError}</p>}
              <button className="auth-flow-primary" type="submit" disabled={authBusy || !identityValid}>{authMode === "register" ? authText.continueEmail : "Continue"} <b aria-hidden="true">→</b></button>
            </form>
            <div className="auth-flow-divider"><span>or</span></div>
            <button className="auth-flow-google" type="button" disabled={authBusy} onClick={handleGoogleSignIn}><span aria-hidden="true">G</span>Continue with Google</button>
            <p className="auth-flow-switch">{authMode === "register" ? "Already have an account?" : "New to HangOwler?"} <button type="button" onClick={() => { setAuthMode(authMode === "register" ? "login" : "register"); setAuthError(""); }}>{authMode === "register" ? "Sign in" : "Create account"}</button></p>
            <p className="auth-flow-legal">By continuing, you agree to our Terms of Service and Privacy Policy.</p>
          </main>
        ) : (
          <main className="auth-flow-card">
            <div className="auth-flow-topline">
              <button type="button" className="auth-flow-back" aria-label="Back" onClick={() => { setAuthStage("email"); setAuthError(""); }}>←</button>
              <div className="auth-flow-progress" aria-label="Step 2 of 2"><i /><i className="active" /></div>
              <span className="auth-flow-step">02 / 02</span>
            </div>
            <div className="auth-flow-owl-small" aria-hidden="true"><img src="/icon.svg" alt="" /></div>
            <h1>{authMode === "register" ? "Create your account" : "Welcome back"}</h1>
            <p className="auth-flow-subtitle">{authMode === "register" ? "Choose your public username and a secure password." : "Sign in to pick up where you left off."}</p>
            {authMode === "login" && <div className="auth-flow-email-badge"><span>✉</span><div><small>Email address</small><strong>{authUsername}</strong></div><button type="button" onClick={() => setAuthStage("email")}>Change</button></div>}
            <form className="auth-flow-form" onSubmit={handleAuthSubmit}>
              {authMode === "register" && <label className="auth-flow-field"><span>Username</span><input type="text" autoComplete="username" autoCapitalize="none" spellCheck={false} maxLength={24} minLength={3} pattern="[A-Za-z0-9_]{3,24}" disabled={authBusy} value={authDisplayName} onChange={e => { setAuthDisplayName(e.target.value); setUsernameDraft(e.target.value); window.localStorage.setItem("hangowler_pending_username", e.target.value); }} placeholder="e.g. night_owl24" required /></label>}
              <label className="auth-flow-field"><span>{authText.passwordLabel}</span><span className="auth-flow-password"><input type={authPasswordVisible ? "text" : "password"} disabled={authBusy} value={authPassword} onChange={e => setAuthPassword(e.target.value)} placeholder={authMode === "register" ? "At least 8 characters" : authText.passwordLabel} minLength={authMode === "register" ? 8 : undefined} autoComplete={authMode === "register" ? "new-password" : "current-password"} required /><button type="button" disabled={authBusy} aria-label={authPasswordVisible ? authText.hidePassword : authText.showPassword} onClick={() => setAuthPasswordVisible(v => !v)}>{authPasswordVisible ? "Hide" : "Show"}</button></span></label>
              {authMode === "register" && <p className="auth-flow-helper">Your email stays private. Your username is how friends find you.</p>}
              {authError && <p className={authError === authText.verify || authError === authText.resetSent ? "auth-error auth-success" : "auth-error"} role="alert">{authError}</p>}
              {authMode === "login" && <button className="auth-forgot-button" type="button" disabled={authBusy} onClick={handleForgotPassword}>{authText.forgotPassword}</button>}
              <button className="auth-flow-primary" type="submit" disabled={authBusy}>{authBusy ? authText.wait : authMode === "register" ? "Create Account" : authText.signIn} <b aria-hidden="true">→</b></button>
            </form>
            <p className="auth-flow-switch">{authMode === "register" ? "Already have an account?" : "New to HangOwler?"} <button type="button" onClick={() => { setAuthMode(authMode === "register" ? "login" : "register"); setAuthPassword(""); setAuthError(""); }}>{authMode === "register" ? "Sign in" : "Create account"}</button></p>
          </main>
        )}
      </div>
    );
  }

  if (profile.isAuthenticated && usernameRequired) {
    return (
      <div className="hangowler-signed-out auth-premium username-required-screen">
        <label className="auth-language auth-language-figma" aria-label="Choose language"><span>◎</span><select value={authLanguage} onChange={e => changeAuthLanguage(e.target.value as AuthLanguage)}>{APP_LANGUAGES.map(language => <option key={language} value={language}>{LANGUAGE_LABELS[language]}</option>)}</select><span>⌄</span></label>
        <div className="auth-orb auth-orb-one" />
        <div className="auth-orb auth-orb-two" />
        <header className="auth-brand"><div className="auth-mascot" aria-hidden="true"><span>🦉</span><i>•••</i></div><h1><span>Hang</span><strong>Owler</strong></h1><p>{authText.usernameStep}</p></header>
        <main className="auth-main username-required-card">
          <h2>{authText.chooseUsername}</h2>
          <p className="auth-intro">{authText.usernameIntro}</p>
          <form className="auth-form-premium" onSubmit={handleSaveUsername}>
            <label className="username-handle-label" htmlFor="required-hangowler-username">{authText.publicUsername}</label>
            <input id="required-hangowler-username" type="text" autoComplete="username" autoCapitalize="none" spellCheck={false} maxLength={24} minLength={3} pattern="[A-Za-z0-9_]{3,24}" value={usernameDraft} onChange={e => setUsernameDraft(e.target.value)} placeholder={authText.usernamePlaceholder} required />
            <small className="username-handle-help">{authText.usernameHelp}</small>
            {usernameError && <p className="auth-error" role="alert" aria-live="assertive">{usernameError}</p>}
            <button className="auth-primary-button" type="submit" disabled={usernameSaving}><span>{usernameSaving ? authText.usernameSaving : authText.createUsername}</span><b>›</b></button>
          </form>
          <button className="auth-back-button" type="button" onClick={handleExplicitSignOut}>{authText.signOut}</button>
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
        {callsEnabled && <CallOverlay controller={callController} state={callState} language={authLanguage} />}
        <header className="chat-room-header">
          <button type="button" onClick={closeConversation}>
            {appText.back}
          </button>
          <h2>{headerLabel}</h2>
          {!typingActive && !activeConversation.isGroup && peerPresence?.visible && <span className="presence-line">{peerPresence.online ? chatText.online : peerPresence.lastSeenAt ? describeLastSeen(peerPresence.lastSeenAt) : ""}</span>}
          {typingActive && <span className="typing-indicator" role="status" aria-live="polite" data-testid="typing-indicator">{activeConversation.isGroup ? chatText.typingGroup : chatText.typing}</span>}

          {!activeConversation.isGroup && activeConversation.peerId && callsEnabled && (
            <div className="chat-call-actions" role="group" aria-label="Call actions">
              <button type="button" className="chat-call-button" aria-label={`Voice call ${headerLabel}`} title={callT.voiceCall} disabled={callState.phase !== "idle"} onClick={() => void callController.startCall(activeConversation.id, activeConversation.peerId!, headerLabel, "audio")}>☎</button>
              <button type="button" className="chat-call-button" aria-label={`Video call ${headerLabel}`} title={callT.videoCall} disabled={callState.phase !== "idle"} onClick={() => void callController.startCall(activeConversation.id, activeConversation.peerId!, headerLabel, "video")}>▣</button>
            </div>
          )}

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
              <div className={`chat-dropdown${moreMenuOpen ? " chat-dropdown-more" : ""}`} role="menu">
                <div className="chat-dropdown-heading">{moreMenuOpen ? "More" : activeConversation.isGroup ? "Group options" : "Conversation options"}</div>
                {moreMenuOpen ? <>
                  <button type="button" role="menuitem" onClick={() => setMoreMenuOpen(false)}>‹ Back</button>
                  {activeConversation.isGroup && <button type="button" role="menuitem" onClick={() => void reportGroup(activeConversation)}>{chatText.reportGroup}</button>}
                  <button type="button" role="menuitem" onClick={() => handleClearMessages(activeConversation.id)}>{chatText.clearChat}</button>
                  <button type="button" role="menuitem" onClick={() => exportConversation(activeConversation)}>{chatText.exportChat}</button>
                  <button type="button" role="menuitem" onClick={() => addGroupToList(activeConversation.id)}>{chatText.addToList}</button>
                  {activeConversation.isGroup && <>
                    <button type="button" role="menuitem" onClick={async () => {
                      groupMembersConversationId.current = activeConversation.id;
                      setGroupMembersOpen(true); setGroupMembersBusy(true); setGroupMembersError("");
                      setMenuOpen(false); setMoreMenuOpen(false);
                      try {
                        const data = await api(`/api/conversations/${groupMembersConversationId.current}/members`);
                        setGroupMembers(data.members ?? []); setGroupCanInvite(data.canInvite === true);
                      } catch (error) { setGroupMembersError(error instanceof Error ? error.message : "Could not load group members."); }
                      finally { setGroupMembersBusy(false); }
                    }}>{appText.viewMembers}</button>
                    <button type="button" role="menuitem" onClick={() => handleDeleteConversation(activeConversation.id)}>{chatText.leaveGroup}</button>
                  </>}
                  <button type="button" role="menuitem" onClick={() => { void requestLocationApproval(); setMenuOpen(false); setMoreMenuOpen(false); }}>{chatText.requestLocation}</button>
                  <button type="button" role="menuitem" onClick={() => { void shareCurrentLocation(); setMenuOpen(false); setMoreMenuOpen(false); }}>{chatText.shareLocationAfter}</button>
                  {sharedLocations.some(location => location.owner_id === userId && Date.parse(location.expires_at) > Date.now()) && <button type="button" role="menuitem" onClick={() => { void stopLocationSharing(); setMenuOpen(false); setMoreMenuOpen(false); }}>{appText.stopSharing}</button>}
                  <button type="button" role="menuitem" onClick={() => { setMenuOpen(false); setMoreMenuOpen(false); }}>{appText.closeMenu}</button>
                </> : <>
                  <button type="button" role="menuitem" onClick={() => { setMenuOpen(false); closeConversation(); setActiveTab("contacts"); setCreatingChat(true); setNewChatIsGroup(true); }}>{appText.newGroup}</button>
                  <button type="button" role="menuitem" onClick={() => { const term = window.prompt(chatText.searchPrompt); if (term?.trim()) { const matches = activeConversation.messages.filter(message => message.text.toLowerCase().includes(term.trim().toLowerCase())); alert(matches.length ? matches.map(message => `${message.timestamp}: ${message.text}`).join("\\n\\n") : chatText.noMatchesFound); } }}>{appText.search}</button>
                  <button type="button" role="menuitem" aria-haspopup="true" aria-expanded={moreMenuOpen} onClick={() => setMoreMenuOpen(true)}>{chatText.more}</button>
                  {!activeConversation.isGroup && activeConversation.peerId && (() => {
                    const peer = { userId: activeConversation.peerId!, displayName: activeConversation.title, username: null as string | null };
                    const blockedNow = blockedUsers.some(item => item.userId === peer.userId);
                    return <button type="button" role="menuitem" onClick={() => { setMenuOpen(false); setMoreMenuOpen(false); if (blockedNow || window.confirm(chatText.blockConfirm)) void setUserBlocked(peer, !blockedNow); }}>{blockedNow ? chatText.unblockUser : chatText.blockUser}</button>;
                  })()}
                  <button type="button" role="menuitem" onClick={() => { const muted = isMuted(activeConversation.id); setMenuOpen(false); setMoreMenuOpen(false); void updateChatPrefs(activeConversation.id, { mutedUntil: muted ? null : new Date(Date.now() + 365 * 86400000).toISOString() }); }}>{isMuted(activeConversation.id) ? chatText.unmuteChat : chatText.muteChat}</button>
                  <button type="button" role="menuitem" onClick={() => { const order = [0, 3600, 86400, 604800]; const next = order[(order.indexOf(disappearSeconds) + 1) % order.length]; setMenuOpen(false); setMoreMenuOpen(false); void api(`/api/conversations/${activeConversation.id}/disappearing`, { method: "PUT", body: JSON.stringify({ seconds: next }) }).then(() => setDisappearSeconds(next)).catch(error => alert(error instanceof Error ? error.message : chatText.actionFailed)); }}>{chatText.disappearing}: {disappearSeconds === 3600 ? chatText.hour1 : disappearSeconds === 86400 ? chatText.day1 : disappearSeconds === 604800 ? chatText.day7 : chatText.off}</button>
                  <button type="button" role="menuitem" onClick={() => { const archived = chatPrefs[activeConversation.id]?.archived === true; setMenuOpen(false); setMoreMenuOpen(false); void updateChatPrefs(activeConversation.id, { archived: !archived }); }}>{chatPrefs[activeConversation.id]?.archived ? chatText.unarchiveChat : chatText.archiveChat}</button>
                  {!activeConversation.isGroup && <button type="button" role="menuitem" onClick={() => handleDeleteConversation(activeConversation.id)}>{authToken ? appText.leaveConversation : appText.deleteConversation}</button>}
                  <button type="button" role="menuitem" onClick={() => { setMenuOpen(false); setMoreMenuOpen(false); }}>{appText.closeMenu}</button>
                </>}
              </div>
            )}
          </div>
        </header>

        {locationRequests.length > 0 && <section className="location-approval-panel" aria-label={chatText.locationRequests}>
          <strong>{chatText.locationRequests}</strong>
          {locationRequests.map(request => <div className="location-approval-row" key={request.owner_id}>
            <span>{chatText.locationWants.replace("{name}", request.display_name).replace("{user}", request.public_username || "user")}</span>
            <button type="button" onClick={() => void decideLocationRequest(request.owner_id, "approve")}>{chatText.approve}</button>
            <button type="button" onClick={() => void decideLocationRequest(request.owner_id, "decline")}>{chatText.decline}</button>
          </div>)}
        </section>}
        {locationStatus && <p className="location-status" role="status">{locationStatus}</p>}
        {sharedLocations.map(location => <p className="shared-location-item" key={location.owner_id}>📍 {location.display_name}: <a href={`https://www.google.com/maps?q=${location.latitude},${location.longitude}`} target="_blank" rel="noreferrer">{appText.viewMap}</a> · expires {new Date(location.expires_at).toLocaleTimeString()}</p>)}
        {messageActionError && <p className="message-action-error" role="status">{messageActionError}</p>}
        <div className="chat-room-messages" role="log" aria-label="Conversation messages" aria-relevant="additions">
          {activeConversation.messages.map((msg) => (
            <article key={msg.id} className={`bubble bubble-${msg.sender}`} aria-label={`${msg.sender === "me" ? "Your message" : "Message"} at ${msg.timestamp}`}>
              {msg.replyToText && <div className="message-reply-preview"><strong>{msg.replyToSenderId === userId ? "You" : "Reply"}</strong><span>{msg.replyToText}</span></div>}
              {msg.pinnedAt && <small className="message-pinned-label">📌 Pinned</small>}
              {msg.deletedAt ? <p className="message-deleted-label">This message was deleted</p> : msg.text && <p>{msg.text}</p>}
              {msg.editedAt && !msg.deletedAt && <small className="message-edited-label">edited</small>}
              {msg.attachmentName && (!activeConversation.isGroup || groupChatSettings[activeConversation.id]?.mediaVisible !== false) && (
                <div className="message-attachment">
                  {msg.attachmentDataUrl?.startsWith("data:image/") ? (
                    <a className="chat-media-link" href={msg.attachmentDataUrl} target="_blank" rel="noreferrer" aria-label="Open photo">
                      <img className="chat-media-image" src={msg.attachmentDataUrl} alt={msg.attachmentName} loading="lazy" />
                    </a>
                  ) : msg.attachmentDataUrl?.startsWith("data:video/") ? (
                    <video className="chat-media-video" src={msg.attachmentDataUrl} controls playsInline preload="metadata" aria-label={msg.attachmentName} />
                  ) : (
                    <><small>📎 {msg.attachmentName}</small>{msg.attachmentDataUrl && <a href={msg.attachmentDataUrl} download={msg.attachmentName}>{appText.openDownload}</a>}</>
                  )}
                </div>
              )}
              <span>{msg.timestamp}</span>{msg.sender === "me" && (msg.readByCount ?? 0) > 0 && <small aria-label={"Seen by " + msg.readByCount + " members"} title={"Seen by " + msg.readByCount}>✓✓</small>}
              {!msg.deletedAt && authToken && <div className="message-actions" role="group" aria-label="Message actions">
                <button type="button" title="Reply to message" aria-label="Reply to message" onClick={() => void runMessageAction(msg,"reply")}>↩ Reply</button>
                <button type="button" title={chatText.forward} aria-label={chatText.forward} onClick={() => void runMessageAction(msg,"forward")}>{chatText.forward}</button>
                <button type="button" title="React with thumbs up" aria-label="React with thumbs up" onClick={() => void runMessageAction(msg,"react")}>👍</button>
                <button type="button" title={msg.pinnedAt ? "Unpin message" : "Pin message"} aria-label={msg.pinnedAt ? "Unpin message" : "Pin message"} onClick={() => void runMessageAction(msg,"pin")}>{msg.pinnedAt ? "Unpin" : "Pin"}</button>
                {msg.sender === "me" && <><button type="button" title="Edit message" aria-label="Edit message" onClick={() => void runMessageAction(msg,"edit")}>Edit</button><button type="button" title="Delete message" aria-label="Delete message" onClick={() => void runMessageAction(msg,"delete")}>Delete</button></>}
              </div>}
              {msg.reactions?.length ? <div className="message-reactions" role="group" aria-label="Message reactions">{msg.reactions.map((reaction:{emoji:string;count:number}) => <span key={reaction.emoji}>{reaction.emoji} {reaction.count}</span>)}</div> : null}
            </article>
          ))}
        </div>

        {attachmentMenuOpen && (
          <section className="attachment-picker" role="dialog" aria-modal="false" aria-label={chatText.attachmentType} id="conversation-attachment-picker">
            <div className="sticker-picker-heading"><strong>{chatText.attachmentType}</strong><button type="button" onClick={() => setAttachmentMenuOpen(false)} aria-label={appText.closeMenu}>✕</button></div>
            <button type="button" onClick={() => { setAttachmentMenuOpen(false); photoInputRef.current?.click(); }}>🖼️ <span>{chatText.photosVideos}</span></button>
            <button type="button" onClick={() => { setAttachmentMenuOpen(false); cameraInputRef.current?.click(); }}>📷 <span>{chatText.takePhoto}</span></button>
            <button type="button" onClick={() => { setAttachmentMenuOpen(false); fileInputRef.current?.click(); }}>📄 <span>{chatText.browseFiles}</span></button>
          </section>
        )}

        {stickerOpen && (
          <section className="sticker-picker" role="dialog" aria-label="Sticker emoji picker" aria-describedby="conversation-sticker-hint" id="conversation-sticker-picker">
            <div className="sticker-picker-heading"><strong>Stickers</strong><button type="button" onClick={() => setStickerOpen(false)} aria-label="Close stickers">✕</button></div>
            <div className="sticker-grid">
              {["🥰","😂","😍","😭","😎","🥳","🤗","😘","❤️","🔥","🎉","🫶","🤩","😴","🙌","💯"].map((sticker, index) => (
                <button key={index} type="button" aria-label={`Insert ${sticker} into message` } onClick={() => { setDraftText((prev) => prev ? `${prev} ${sticker}` : sticker); setStickerOpen(false); }}>
                  <span>{sticker}</span>
                </button>
              ))}
            </div>
            <small id="conversation-sticker-hint">Choose an emoji to add it to your message draft.</small>
          </section>
        )}

        {emojiOpen && (
          <section className="emoji-picker-panel" role="dialog" aria-label="Emoji picker" id="conversation-emoji-picker">
            <div className="sticker-picker-heading"><strong>{appText.emoji}</strong><button type="button" onClick={() => setEmojiOpen(false)} aria-label={appText.closeMenu}>✕</button></div>
            <div className="emoji-bar">
              {EMOJIS.map((emoji) => (
                <button key={emoji} type="button" aria-label={`Insert ${emoji}`} onClick={() => setDraftText((prev) => `${prev}${emoji}`)}>{emoji}</button>
              ))}
            </div>
          </section>
        )}

        {attachedFile && (
          <div className="attachment-bar" role="status" aria-live="polite">
            <span><strong>{attachedFile.name}</strong><small>{attachedFile.type || "File"} · {attachedFile.size < 1024 * 1024 ? `${Math.max(1, Math.round(attachedFile.size / 1024))} KB` : `${(attachedFile.size / (1024 * 1024)).toFixed(1)} MB`}</small></span>
            <button
              type="button"
              onClick={() => {
                setAttachedFile(null);
                [fileInputRef, photoInputRef, cameraInputRef].forEach(ref => { if (ref.current) ref.current.value = ""; });
              }}
            >
              Remove
            </button>
          </div>
        )}

        {replyTarget && <div className="reply-composer-preview"><div><strong>Replying to {replyTarget.sender === "me" ? "yourself" : "message"}</strong><span>{replyTarget.text || replyTarget.attachmentName || "Attachment"}</span></div><button type="button" aria-label="Cancel reply" onClick={() => setReplyTarget(null)}>✕</button></div>}
        {forwardMessage && <div className="forward-sheet" role="dialog" aria-label={chatText.forwardTo} onClick={() => setForwardMessage(null)}>
          <div className="forward-sheet-body" onClick={event => event.stopPropagation()}>
            <h3>{chatText.forwardTo}</h3>
            <ul>{conversations.filter(conv => !chatPrefs[conv.id]?.archived || conv.id === activeConversation.id).map(conv => <li key={conv.id}><button type="button" onClick={() => void forwardTo(conv)}>{conv.title}</button></li>)}</ul>
            <button type="button" className="forward-cancel" onClick={() => setForwardMessage(null)}>{appText.cancel}</button>
          </div>
        </div>}
        {!activeConversation.isGroup && Boolean(activeConversation.peerId) && blockedUsers.some(item => item.userId === activeConversation.peerId) && <p className="blocked-notice" role="status">{chatText.blockedNotice}</p>}
        <form className={`chat-input-bar${!activeConversation.isGroup && blockedUsers.some(item => item.userId === activeConversation.peerId) ? " is-blocked" : ""}`} onSubmit={handleSendMessage}>
          <input ref={fileInputRef} type="file" accept="application/pdf,text/plain,.doc,.docx,.xls,.xlsx,.ppt,.pptx" hidden onChange={(e) => setAttachedFile(e.target.files?.[0] ?? null)} />
          <input ref={photoInputRef} type="file" accept="image/*,video/mp4,video/webm,video/quicktime" hidden onChange={(e) => setAttachedFile(e.target.files?.[0] ?? null)} />
          <input ref={cameraInputRef} type="file" accept="image/*" capture="environment" hidden onChange={(e) => setAttachedFile(e.target.files?.[0] ?? null)} />
          <button type="button" aria-label="Attach" title="Attach" className="composer-icon-button" aria-expanded={attachmentMenuOpen} aria-controls="conversation-attachment-picker" onClick={() => { setEmojiOpen(false); setStickerOpen(false); setAttachmentMenuOpen((prev) => !prev); }}>📎</button>
          <button type="button" aria-label="Stickers" title="Stickers" className="composer-icon-button" aria-expanded={stickerOpen} aria-controls="conversation-sticker-picker" onClick={() => { setEmojiOpen(false); setAttachmentMenuOpen(false); setStickerOpen((prev) => !prev); }}>🩷</button>
          <button type="button" aria-label="Toggle emoji picker" title="Emoji" className="composer-icon-button" aria-expanded={emojiOpen} aria-controls="conversation-emoji-picker" onClick={() => { setStickerOpen(false); setAttachmentMenuOpen(false); setEmojiOpen((prev) => !prev); }}>☺</button>
          <input
            type="text"
            value={draftText}
            onChange={(e) => {
              setDraftText(e.target.value);
              const now = Date.now();
              const open = chatSocketRef.current;
              if (e.target.value && open && open.readyState === WebSocket.OPEN && now - lastTypingSentRef.current > 2500) {
                lastTypingSentRef.current = now;
                try { open.send(JSON.stringify({ kind: "typing" })); } catch { /* typing hints are best effort */ }
              }
            }}
            placeholder={`${appText.sendMessage} ${headerLabel}...`}
          />
          <button type="submit" disabled={!draftText.trim() && !attachedFile}>{appText.send}</button>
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
      {callsEnabled && <CallOverlay controller={callController} state={callState} language={authLanguage} />}
      {activeTab === "chats" && (
        <section className="chats-screen chats-screen-redesign">
          <header className="top-bar chats-top-redesign">
            <div><h1>{appText.chats}</h1><p>{appText.chatsSubtitle}</p></div>
            <button type="button" className="fab-plus" aria-label={appText.newChat} title={appText.newChat} onClick={() => { setCreatingChat(true); setNewChatName(""); setNewChatIsGroup(false); setActiveTab("contacts"); }}><span aria-hidden="true">＋</span></button>
          </header>

          <div className="chat-search chat-search-redesign">
            <span aria-hidden="true">⌕</span>
            <input type="search" value={searchTerm} onChange={e => setSearchTerm(e.target.value)} placeholder={appText.search} aria-label={appText.search} />
          </div>

          {dataLoadError && <div role="alert" className="data-load-alert" style={{margin:"0 0 14px",padding:"12px 14px",borderRadius:14,border:"1px solid var(--border,rgba(255,255,255,.14))",background:"var(--panel,rgba(255,255,255,.05))"}}><p style={{margin:"0 0 8px"}}>{dataLoadError}</p><button type="button" disabled={dataLoading} onClick={()=>{if(authToken&&userId)void loadRemoteConversations(authToken,userId).catch(()=>undefined);}}>{dataLoading?"Loading…":"Retry loading chats"}</button></div>}
          <div className="chats-section-label">{appText.chatsSection}</div>
          <div className="filter-row chat-filter-redesign" role="group" aria-label="Chat filters">
            <button type="button" aria-pressed={filterType === "all"} className={filterType === "all" ? "active" : ""} onClick={() => setFilterType("all")}>{appText.all} <span>{conversations.length}</span></button>
            <button type="button" aria-pressed={filterType === "private"} className={filterType === "private" ? "active" : ""} onClick={() => setFilterType("private")}>{appText.private} <span>{conversations.filter(chat => !chat.isGroup).length}</span></button>
            <button type="button" aria-pressed={filterType === "group"} className={filterType === "group" ? "active" : ""} onClick={() => setFilterType("group")}>{appText.group} <span>{conversations.filter(chat => chat.isGroup && !chatPrefs[chat.id]?.archived).length}</span></button>
            {Object.values(chatPrefs).some(pref => pref.archived) && <button type="button" aria-pressed={filterType === "archived"} className={filterType === "archived" ? "active" : ""} onClick={() => setFilterType("archived")}>{chatText.archivedFilter} <span>{conversations.filter(chat => chatPrefs[chat.id]?.archived).length}</span></button>}
          </div>


          {filteredConversations.length === 0 ? (
            <div className="empty-chats"><strong>{searchTerm.trim() ? appText.noMatches : appText.noConversations}</strong><p>{searchTerm.trim() ? appText.tryAnother : appText.startChat}</p></div>
          ) : (
            <ul className="thread-list thread-list-redesign">
              {filteredConversations.map((conv, index) => {
                const initials = conv.title.trim().split(/\s+/).slice(0, 2).map(part => part[0]?.toUpperCase() ?? "").join("");
                const latest = conv.messages[conv.messages.length - 1];
                return <li key={conv.id}>
                  <button type="button" className="thread-item thread-item-redesign" onClick={() => openConversation(conv.id)}>
                    <span className={`thread-avatar thread-avatar-${index % 5}`}>{initials || "?"}{conv.isGroup && <small>GRP</small>}</span>
                    <span className="thread-copy"><strong>{conv.title}{isMuted(conv.id) ? " 🔕" : ""}</strong><span>{conv.lastMessage || "No messages yet"}</span></span>
                    <span className="thread-meta">{latest?.timestamp ? <time>{latest.timestamp}</time> : null}</span>
                  </button>
                </li>;
              })}
            </ul>
          )}
        </section>
      )}

      {activeTab === "calls" && (
        <section className="calls-screen calls-screen-redesign calls-screen-figma">
          <header className="calls-heading-redesign">
            <div><h1>{appText.calls}</h1><p>{appText.callsSubtitle}</p></div>
            {!callsEnabled && <button type="button" className="calls-new-button" disabled aria-disabled="true" title={appText.callingInfo}>{appText.newCallSoon}</button>}
          </header>
          {callsEnabled ? (
            <>
            <div className="calls-filter-row" role="group" aria-label={appText.calls}>
              <button type="button" className={callHistoryFilter==="all"?"selected":""} aria-pressed={callHistoryFilter==="all"} onClick={()=>setCallHistoryFilter("all")}>{appText.allCalls}</button>
              <button type="button" className={callHistoryFilter==="missed"?"selected":""} aria-pressed={callHistoryFilter==="missed"} onClick={()=>setCallHistoryFilter("missed")}>{appText.missedCalls}</button>
              <button type="button" className={callHistoryFilter==="recent"?"selected":""} aria-pressed={callHistoryFilter==="recent"} onClick={()=>setCallHistoryFilter("recent")}>{appText.recentCalls}</button>
            </div>
            <div className="calls-history-empty">
              <div className="calls-history-section">{callT.startCallTitle}</div>
              <p className="calls-note">{callT.startCallBody}</p>
              {conversations.filter(c => !c.isGroup && c.peerId).length === 0 ? (
                <div className="calls-empty-state"><span className="calls-empty-icon" aria-hidden="true">◔</span><p>{callT.noPrivateChats}</p></div>
              ) : (
                <ul className="calls-people">
                  {conversations.filter(c => !c.isGroup && c.peerId).map(c => (
                    <li key={c.id} className="calls-person calls-person-contact">
                      <span className="calls-person-avatar" aria-hidden="true">{(c.title.trim().charAt(0) || "?").toUpperCase()}</span>
                      <span className="calls-person-name"><strong title={c.title}>{c.title}</strong></span>
                      <span className="calls-person-actions">
                        <button type="button" className="chat-call-button" aria-label={`${callT.voiceCall}: ${c.title}`} disabled={callState.phase !== "idle"} onClick={() => void callController.startCall(c.id, c.peerId!, c.title, "audio")}>✆</button>
                        <button type="button" className="chat-call-button" aria-label={`${callT.videoCall}: ${c.title}`} disabled={callState.phase !== "idle"} onClick={() => void callController.startCall(c.id, c.peerId!, c.title, "video")}>▶</button>
                      </span>
                    </li>
                  ))}
                </ul>
              )}
              <p className="calls-note small">{callT.callsNote}</p>
            </div>
            <section className="calls-history-empty" aria-label={appText.calls}>
              <div className="calls-history-section">{appText.allCalls}</div>
              {callHistoryLoading
                ? <p className="calls-note" role="status">Loading your call history…</p>
                : callHistoryError && callHistory.length === 0
                  ? <p className="calls-note" role="alert">{callHistoryError}</p>
                  : callHistory.filter(item => callHistoryFilter === "all" || (callHistoryFilter === "missed" ? item.direction === "incoming" && item.connectedAt === null : item.connectedAt !== null)).length === 0
                ? <p className="calls-note">{callHistoryError || appText.noCallHistory}</p>
                : <ul className="calls-people">{callHistory.filter(item => callHistoryFilter === "all" || (callHistoryFilter === "missed" ? item.direction === "incoming" && item.connectedAt === null : item.connectedAt !== null)).map(item => (
                  <li key={item.callId} className="calls-person calls-person-history">
                    <span className="calls-person-avatar" aria-hidden="true">{(item.peerName.trim().charAt(0) || "?").toUpperCase()}</span>
                    <span className="calls-person-name calls-history-name">
                      <strong title={item.peerName}>{item.peerName}</strong>
                      <small>{item.media === "video" ? callT.videoCall : callT.voiceCall} · {item.direction === "incoming" ? "↙" : "↗"} · {new Date(item.endedAt).toLocaleString()}</small>
                      <small>{item.connectedAt ? callT.callEnded : appText.missedCalls}</small>
                    </span>
                    <button type="button" className="chat-call-button" aria-label={item.media === "video" ? callT.videoCall : callT.voiceCall} disabled={callState.phase !== "idle" || !item.peerId} onClick={() => void callController.startCall(item.conversationId,item.peerId,item.peerName,item.media)}>{item.media === "video" ? "▶" : "✆"}</button>
                  </li>
                ))}</ul>}
            </section>
            </>
          ) : (<>
            <div className="calls-filter-row" aria-label={appText.allCalls}>
              <span className="selected">{appText.allCalls}</span><span aria-disabled="true">{appText.missedCalls}</span><span aria-disabled="true">{appText.recentCalls}</span>
            </div>
            <div className="calls-history-empty">
              <div className="calls-history-section">{appText.today}</div>
              <div className="calls-empty-state">
                <span className="calls-empty-icon" aria-hidden="true">◔</span>
                <strong>{appText.callingNext}</strong>
                <p>{appText.callingInfo}</p>
              </div>
            </div>
          </>)}
        </section>
      )}

      {activeTab === "contacts" && (
        <section className="contacts-screen">
          {!creatingChat && <header className="top-bar contacts-top">
            <div><h1>{appText.contactsHeading}</h1><p>{appText.contactsSubtitle}</p></div>
            <button type="button" className="contacts-channels-button" onClick={()=>void openChannels()}>{channelText.channels}</button><button type="button" className="fab-plus" aria-label={appText.newChat} title={appText.newChat} aria-expanded={creatingChat} aria-controls="contact-picker" onClick={openContactComposer}><span aria-hidden="true">＋</span></button>
          </header>}
          {!channelView && !creatingChat && (groupInvites.length > 0 || groupInvitesError) && <section className="group-invites-panel" aria-label={channelText.groupInvitations}><h2>{channelText.groupInvitations}</h2>{groupInvitesError && <p role="alert">{groupInvitesError}</p>}{groupInvites.map(invite=><article className="group-invite-row" key={invite.id}><div><strong>{invite.title}</strong><small>{channelText.invitedBy} {invite.inviter_name} (@{invite.inviter_username})</small></div><button type="button" onClick={()=>void respondToGroupInvite(invite.conversation_id,"accept")}>{channelText.accept}</button><button type="button" onClick={()=>void respondToGroupInvite(invite.conversation_id,"decline")}>{channelText.decline}</button></article>)}</section>}
          {channelView ? (
            <div className="channels-hub">
              <div className="contact-picker-heading contact-picker-bar">
                <button type="button" className="contact-picker-back" onClick={() => { setChannelView(false); setActiveChannel(null); }}>‹</button>
                <h2>{activeChannel ? channelText.feed : channelText.channels}</h2>
              </div>
              {channelError && <p className="contact-picker-error" role="alert">{channelError}</p>}
              {activeChannel ? (
                <>
                  <button type="button" className="channel-back-link" onClick={() => setActiveChannel(null)}>← {channelText.allChannels}</button>
                  {channels.find(c => c.id === activeChannel)?.role && !channels.find(c => c.id === activeChannel)?.is_public && <form className="channel-publish-form" onSubmit={async e=>{e.preventDefault();if(!channelInviteUsername.trim()||channelBusy)return;setChannelBusy(true);setChannelError("");try{await api("/api/channels/"+activeChannel+"/invites",{method:"POST",body:JSON.stringify({username:channelInviteUsername.trim()})});setChannelInviteUsername("");setChannelError(channelText.inviteSent);}catch(error){setChannelError(error instanceof Error?error.message:channelText.inviteError);}finally{setChannelBusy(false);}}}><input value={channelInviteUsername} onChange={e=>setChannelInviteUsername(e.target.value)} placeholder={channelText.invitePlaceholder} maxLength={24}/><button type="submit" disabled={channelBusy||!channelInviteUsername.trim()}>{channelText.invite}</button></form>}
                  {channels.find(c => c.id === activeChannel)?.role && <form className="channel-publish-form" onSubmit={publishChannelPost}>
                    <textarea value={channelPostDraft} onChange={e=>setChannelPostDraft(e.target.value)} maxLength={10000} placeholder={channelText.postPlaceholder} />
                    <button type="submit" disabled={channelBusy || !channelPostDraft.trim()}>{channelText.publishPost}</button>
                  </form>}
                  <div className="channel-post-list">
                    {channelPosts.length === 0 ? <p className="contact-picker-hint">{channelText.noPosts}</p> : channelPosts.map(post=><article className="channel-post" key={post.id}><p>{post.text}</p><small>{post.author_name || channelText.admin} · {new Date(post.created_at).toLocaleString()}</small></article>)}
                  </div>
                </>
              ) : (
                <>
                  <form className="channel-create-form" onSubmit={createChannel}>
                    <h3>{channelText.createChannel}</h3>
                    <input required minLength={2} maxLength={60} value={channelTitle} onChange={e=>setChannelTitle(e.target.value)} placeholder={channelText.channelName} />
                    <input required minLength={3} maxLength={24} pattern="[A-Za-z0-9_]+" value={channelUsername} onChange={e=>setChannelUsername(e.target.value.toLowerCase())} placeholder={channelText.channelUsername} />
                    <textarea maxLength={255} value={channelDescription} onChange={e=>setChannelDescription(e.target.value)} placeholder={channelText.channelDescription} />
                    <label style={{display:"flex",alignItems:"center",gap:8}}><input type="checkbox" checked={!channelIsPublic} onChange={e=>setChannelIsPublic(!e.target.checked)} /> {channelText.privateChannel}</label>
                    <button type="submit" disabled={channelBusy || !channelTitle.trim() || !channelUsername.trim()}>{channelText.createChannel}</button>
                  </form>
                  <h3>{channelText.discoverChannels}</h3>
                  <div className="channel-directory-list">
                    {channels.length === 0 ? <p className="contact-picker-hint">{channelText.noPublicChannels}</p> : channels.map(channel=><article className="channel-directory-card" key={channel.id}>
                      <button type="button" className="channel-card-open" onClick={()=>void openChannel(channel.id)}><strong>{channel.title}</strong><small>@{channel.username} · {channel.subscriber_count} subscribers</small><span>{channel.description || channelText.publicChannel}</span></button>
                      <button type="button" className="channel-subscribe-button" disabled={channelBusy || channel.role==="owner" || (!channel.is_public && !channel.invited && !channel.subscribed)} onClick={()=>void toggleChannelSubscription(channel)}>{channel.role==="owner" ? channelText.owner : channel.subscribed ? channelText.leave : channel.invited ? channelText.acceptInvite : channel.is_public ? channelText.subscribe : channelText.inviteOnly}</button>
                    </article>)}
                  </div>
                </>
              )}
            </div>
          ) : creatingChat ? (
            <div className="contact-picker" id="contact-picker">
              <div className="contact-picker-heading contact-picker-bar">
                <button type="button" className="contact-picker-back" aria-label={appText.cancel} disabled={creatingConversation} onClick={() => { setCreatingChat(false); setNewChatName(""); setGroupMemberSearch(""); setSelectedGroupMembers([]); setCreateConversationError(""); }}>‹</button>
                <h2>{contactsText.selectContact}</h2>
              </div>
              <div className="contact-mode-selector" role="group" aria-label="Choose conversation type">
                <button type="button" aria-pressed={!newChatIsGroup} className={!newChatIsGroup ? "active" : ""} onClick={() => { setNewChatIsGroup(false); setGroupMemberSearch(""); setSelectedGroupMembers([]); setCreateConversationError(""); }}>{appText.people}</button>
                <button type="button" aria-pressed={newChatIsGroup} className={newChatIsGroup ? "active" : ""} onClick={() => { setNewChatIsGroup(true); setNewChatName(""); setCreateConversationError(""); }}>{appText.groups}</button>
              </div>
              {(() => {
                const query = (newChatIsGroup ? groupMemberSearch : newChatName).trim();
                const setQuery = (value: string) => { newChatIsGroup ? setGroupMemberSearch(value) : setNewChatName(value); setCreateConversationError(""); };
                const searching = query.replace(/^@/, "").length >= 2;
                const rows = searching
                  ? userSearchResults.map(person => ({ key: person.id, userId: person.id, name: person.displayName, sub: `@${person.username}`, username: person.username, conversationId: conversations.find(item => !item.isGroup && item.peerId === person.id)?.id }))
                  : knownPeople.filter(item => item.peerId).map(item => ({ key: item.id, userId: item.peerId as string, name: item.title, sub: item.lastMessage, username: "", conversationId: item.id }));
                return (
                  <form className="contact-directory" onSubmit={handleCreateConversation}>
                    <label className="contact-directory-search"><span aria-hidden="true">⌕</span><input type="search" value={query} onChange={e => setQuery(e.target.value)} placeholder={appText.searchPeople} /></label>
                    {userSearchLoading && <p className="contact-picker-hint">{appText.searching}</p>}
                    {!searching && rows.length === 0 && <div className="contact-directory-empty"><strong>{contactsText.noChatsYet}</strong><p>{appText.typeTwo}</p></div>}
                    {searching && !userSearchLoading && rows.length === 0 && <div className="contact-directory-empty"><strong>{appText.noPeople}</strong><p>{appText.tryName}</p></div>}
                    <div className="contact-directory-list group-member-results">
                      {rows.map(row => newChatIsGroup
                        ? <label className="group-member-option" key={row.key}>
                            <input type="checkbox" checked={selectedGroupMembers.includes(row.userId)} onChange={e => setSelectedGroupMembers(prev => e.target.checked ? [...prev, row.userId] : prev.filter(id => id !== row.userId))} />
                            <span><strong>{row.name}</strong><small>{row.sub}</small></span>
                          </label>
                        : <button type="button" className="contact-person-row" key={row.key} disabled={creatingConversation} onClick={() => { if (row.conversationId) { setCreatingChat(false); setNewChatName(""); openConversation(row.conversationId); } else void startPrivateChatWith(row.username); }}>
                            <span className="contact-person-avatar">{row.name.trim().slice(0, 2).toUpperCase()}</span>
                            <span className="contact-person-info"><strong>{row.name}</strong><small>{row.sub}</small></span>
                            <span className="contact-person-arrow">›</span>
                          </button>)}
                    </div>
                    {createConversationError && <p className="contact-picker-error" role="alert">{createConversationError}</p>}
                    {newChatIsGroup && <div className="group-create-footer">
                      <p className="contact-picker-hint">{contactsText.membersSelected.replace("{n}", String(selectedGroupMembers.length))} · {selectedGroupMembers.length + 1}/{preferences.maxParticipants} participants</p>
                      <input type="text" maxLength={80} required value={newChatName} onChange={e => { setNewChatName(e.target.value); setCreateConversationError(""); }} placeholder={appText.groupPlaceholder} aria-label={appText.groupName} />
                      <button className="contact-start-button" type="submit" disabled={creatingConversation || !newChatName.trim() || selectedGroupMembers.length + 1 > preferences.maxParticipants}>{creatingConversation ? contactsText.creating : appText.createGroup}</button>
                    </div>}
                  </form>
                );
              })()}
            </div>
          ) : (
            <div className="contacts-directory-home">
              <label className="contact-directory-search contacts-home-search">
                <span aria-hidden="true">⌕</span>
                <input type="search" value={newChatName} onChange={e => setNewChatName(e.target.value)} placeholder={appText.searchPeople} aria-label={appText.searchPeople} />
              </label>
              {contactImportMessage && <p className="contact-picker-hint" role="status">{contactImportMessage}</p>}
              {contactMatches.length > 0 && <div className="contact-directory-list">
                {contactMatches.map(person => <div className="contact-person-row" key={person.id}>
                  <span className="contact-person-avatar">{person.displayName.trim().charAt(0).toUpperCase()}</span>
                  <span className="contact-person-info"><strong>{person.displayName}</strong><small>@{person.username}</small></span>
                  <button type="button" className="contact-person-message" onClick={async () => {
                    try {
                      const data = await api("/api/conversations", { method: "POST", body: JSON.stringify({ title: person.username, isGroup: false }) });
                      const conversation = { ...data.conversation, messages: [] } as Conversation;
                      setConversations(prev => [conversation, ...prev.filter(item => item.id !== conversation.id)]);
                      openConversation(conversation.id);
                    } catch (error) { alert(error instanceof Error ? error.message : contactsText.startChatFailed); }
                  }}>{appText.messageAction}</button>
                </div>)}
              </div>}
              {unmatchedContacts.length > 0 && <div className="contact-directory-list">
                {unmatchedContacts.map((person, index) => <div className="contact-person-row" key={`${person.name}-${person.email ?? index}`}>
                  <span className="contact-person-avatar">{person.name.charAt(0).toUpperCase()}</span>
                  <span className="contact-person-info"><strong>{person.name}</strong><small>{person.email || contactsText.notRegistered}</small></span>
                  <button type="button" className="contact-person-message" onClick={() => void handleInviteContact(person.name)}>{contactsText.invite}</button>
                </div>)}
              </div>}
              <div className="contacts-directory-kicker">{appText.directory}</div>
              <div className="contacts-directory-intro">
                <h2>{appText.who}</h2>
                <button type="button" className="contacts-discover-cta" onClick={openContactComposer}>{appText.findPeople}<span aria-hidden="true">›</span></button>
              </div>
              <button className="contacts-group-cta" type="button" onClick={() => { setCreatingChat(true); setNewChatIsGroup(true); setNewChatName(""); }}>
                <span><strong>{appText.groupCtaTitle}</strong><small>{appText.groupCtaBody}</small></span>
              </button>
              <div className="contacts-people-heading"><h2>{appText.people}</h2>{newChatName.trim().length < 2 && knownPeople.length > 4 ? <button type="button" className="contacts-see-all" onClick={() => setShowAllPeople(value => !value)}>{showAllPeople ? contactsText.showLess : contactsText.seeAll}</button> : <span>{newChatName.trim().length >= 2 ? userSearchResults.length : ""}</span>}</div>
              {userSearchLoading && <p className="contact-picker-hint">{appText.searching}</p>}
              {newChatName.trim().length < 2 && knownPeople.length === 0 && <div className="contact-directory-empty"><strong>{contactsText.noChatsYet}</strong><p>{contactsText.noChatsYetBody}</p></div>}
              {newChatName.trim().length < 2 && knownPeople.length > 0 && <div className="contact-directory-list">
                {visiblePeople.map(person => <div className="contact-person-row" key={person.id}>
                  <span className="contact-person-avatar">{person.title.trim().slice(0, 2).toUpperCase()}</span>
                  <span className="contact-person-info"><strong>{person.title}</strong><small>{person.lastMessage}</small></span>
                  <button type="button" className="contact-person-message" onClick={() => openConversation(person.id)}>{appText.messageAction}</button>
                </div>)}
              </div>}
              {!userSearchLoading && newChatName.trim().length >= 2 && userSearchResults.length === 0 && <div className="contact-directory-empty"><strong>{appText.noPeople}</strong><p>{appText.tryName}</p></div>}
              <div className="contact-directory-list">
                {userSearchResults.map(person => <div className="contact-person-row" key={person.id}>
                  <span className="contact-person-avatar">{person.displayName.trim().charAt(0).toUpperCase()}</span>
                  <span className="contact-person-info"><strong>{person.displayName}</strong><small>@{person.username}</small></span>
                  <button type="button" className="contact-person-message" onClick={() => { setCreatingChat(true); setNewChatIsGroup(false); setNewChatName(person.username); }}>{appText.messageAction}</button>
                </div>)}
              </div>
              <button type="button" className="contacts-import-link" onClick={handleImportContacts} disabled={contactImportBusy}>{contactImportBusy ? contactsText.loading : contactsText.importContacts}</button>
            </div>
          )}
        </section>
      )}

      {activeTab === "settings" && (
        <section className="settings-screen settings-screen-premium" style={{ ["--settings-accent" as string]: preferences.accentColor } as React.CSSProperties}>
          <header className="settings-heading"><div className="settings-heading-icon">⚙</div><div><h1>{appText.settings}</h1><p>{appText.settingsSubtitle}</p></div></header>
          {settingsView==="menu" && <>
          <div className="settings-preferences-label">{appText.preferencesLabel}</div>
          <div className="settings-menu-list"><button type="button" className="settings-menu-row" onClick={()=>setSettingsView("notifications")}><span><strong>{appText.notifications}</strong><small>{appText.notificationInfo}</small></span><b aria-hidden="true">›</b></button><button type="button" className="settings-menu-row" onClick={()=>setSettingsView("sounds")}><span><strong>Sounds</strong><small>In-chat sound and sound preview</small></span><b aria-hidden="true">›</b></button><button type="button" className="settings-menu-row" onClick={()=>setSettingsView("privacy")}><span><strong>{appText.privacy}</strong><small>{appText.privacyInfo}</small></span><b aria-hidden="true">›</b></button><button type="button" className="settings-menu-row" onClick={()=>setSettingsView("appearance")}><span><strong>{appText.appearance}</strong><small>{appText.appearanceInfo}</small></span><b aria-hidden="true">›</b></button><button type="button" className="settings-menu-row" onClick={()=>setSettingsView("language")}><span><strong>{appText.language}</strong><small>{APP_LANGUAGES.length} languages</small></span><b aria-hidden="true">›</b></button><button type="button" className="settings-menu-row" onClick={()=>setSettingsView("support")}><span><strong>{appText.help}</strong><small>{appText.supportInfo}</small></span><b aria-hidden="true">›</b></button><button type="button" className="settings-menu-row" onClick={()=>setSettingsView("advanced")}><span><strong>{appText.advanced}</strong><small>{appText.advancedInfo}</small></span><b aria-hidden="true">›</b></button><button type="button" className="settings-menu-row" onClick={()=>setSettingsView("updates")}><span><strong>App updates</strong><small>Version, update checks and download preferences</small></span><b aria-hidden="true">›</b></button></div><section className="settings-quick-appearance"><h2>{appText.appearance}</h2><p>{appText.appearanceInfo}</p><div className="settings-theme-choice" role="group" aria-label="Theme">{([{value:"dark",label:appText.dark},{value:"light",label:appText.light},{value:"system",label:appText.system}] as const).map(option=><button key={option.value} type="button" aria-pressed={preferences.theme===option.value} className={preferences.theme===option.value?"selected":""} onClick={()=>setPreferences(p=>({...p,theme:option.value}))}>{option.label}</button>)}</div></section>
          </>}
          {settingsView==="updates" && <UpdateCenter onBack={()=>setSettingsView("menu")} />}
          {settingsView!=="menu" && settingsView!=="support" && settingsView!=="updates" && <button type="button" className="settings-back" aria-label={appText.settings} onClick={()=>setSettingsView("menu")}>‹ <span>{appText.settings}</span></button>}
{settingsView==="notifications" && <div className="settings-content notification-center">
              <section className="settings-card notification-hero-card">
                <div className="settings-card-heading"><span className="settings-card-icon">♧</span><div><h2>Make every alert yours</h2><p>Choose how HangOwler reaches you. Android controls sound, vibration and lock-screen behaviour for each category.</p></div></div>
                <div className="notification-permission-row"><div><strong>All HangOwler notifications</strong><small>Messages, calls and activity alerts</small></div><button type="button" className="settings-update-check" onClick={async()=>{try{if(!authToken)throw new Error("Sign in first to enable notifications.");if(!Capacitor.isNativePlatform())throw new Error("Allow notifications in your browser or device settings.");await setPushSubscription(authToken,true);setPreferences(p=>({...p,notificationsEnabled:true}));await HangOwlerRinger.openNotificationSettings();}catch(error){alert(error instanceof Error?error.message:"Could not open notification settings.");}}}>Manage</button></div>
              </section>
              <section className="settings-card"><div className="settings-card-heading"><span className="settings-card-icon">✉</span><div><h2>Messages</h2><p>Separate controls for the conversations that matter</p></div></div>
                {([{id:"hangowler_messages_owl_v2",title:"Private messages",desc:"New one-to-one chat messages"},{id:"hangowler_groups_v1",title:"Group messages",desc:"New messages in your groups"},{id:"hangowler_mentions_v1",title:"Replies & mentions",desc:"Direct replies and @mentions"}] as const).map(item=><div className="notification-category-row" key={item.id}><div><strong>{item.title}</strong><small>{item.desc}</small></div><button type="button" className="settings-inline-button" onClick={async()=>{try{if(!Capacitor.isNativePlatform())throw new Error("Category controls are available in the installed Android app.");await HangOwlerRinger.openNotificationChannelSettings({channelId:item.id});}catch(error){alert(error instanceof Error?error.message:"Could not open category settings.");}}}>Configure</button></div>)}
              </section>
              <section className="settings-card"><div className="settings-card-heading"><span className="settings-card-icon">☎</span><div><h2>Calls</h2><p>Keep incoming calls noticeable</p></div></div>
                <div className="notification-category-row"><div><strong>Incoming audio & video calls</strong><small>Ringtone, vibration and call alerts</small></div><button type="button" className="settings-inline-button" onClick={async()=>{try{if(!Capacitor.isNativePlatform())throw new Error("Call alert controls are available in the installed Android app.");await HangOwlerRinger.openNotificationChannelSettings({channelId:"hangowler_calls_v1"});}catch(error){alert(error instanceof Error?error.message:"Could not open call settings.");}}}>Configure</button></div>
                <div className="notification-category-row"><div><strong>Preview ringtone settings</strong><small>Choose your phone ringtone and vibration pattern</small></div><button type="button" className="settings-inline-button" onClick={async()=>{try{if(!Capacitor.isNativePlatform())throw new Error("Open sound settings on your device.");await HangOwlerRinger.openRingtoneSettings();}catch(error){alert(error instanceof Error?error.message:"Could not open sound settings.");}}}>Open</button></div>
              </section>
              <section className="settings-card"><div className="settings-card-heading"><span className="settings-card-icon">◉</span><div><h2>Other activity</h2><p>Stay informed without mixing everything together</p></div></div>
                {([{id:"hangowler_contacts_v1",title:"New contacts",desc:"When someone joins or connects with you"},{id:"hangowler_invites_v1",title:"Group invitations",desc:"Invitations and group activity"},{id:"hangowler_updates_v1",title:"App updates",desc:"New HangOwler versions and update reminders"}] as const).map(item=><div className="notification-category-row" key={item.id}><div><strong>{item.title}</strong><small>{item.desc}</small></div><button type="button" className="settings-inline-button" onClick={async()=>{try{if(!Capacitor.isNativePlatform())throw new Error("Category controls are available in the installed Android app.");await HangOwlerRinger.openNotificationChannelSettings({channelId:item.id});}catch(error){alert(error instanceof Error?error.message:"Could not open category settings.");}}}>Configure</button></div>)}
              </section>
              <section className="settings-card"><div className="settings-card-heading"><span className="settings-card-icon">♢</span><div><h2>Privacy & smart controls</h2><p>Android provides lock-screen previews, notification grouping, badges and mute controls.</p></div></div>
                <div className="notification-category-row"><div><strong>Lock-screen privacy</strong><small>Hide sensitive content from the lock screen</small></div><button type="button" className="settings-inline-button" onClick={async()=>{try{if(!Capacitor.isNativePlatform())throw new Error("Use your device notification privacy settings.");await HangOwlerRinger.openNotificationSettings();}catch(error){alert(error instanceof Error?error.message:"Could not open privacy settings.");}}}>Manage</button></div>
                <div className="notification-category-row"><div><strong>Grouping, badges & mute</strong><small>Control notification grouping, app icon badges and quiet periods</small></div><button type="button" className="settings-inline-button" onClick={async()=>{try{if(!Capacitor.isNativePlatform())throw new Error("Use your device notification settings.");await HangOwlerRinger.openNotificationSettings();}catch(error){alert(error instanceof Error?error.message:"Could not open notification settings.");}}}>Manage</button></div>
              </section>
              <p className="settings-footnote">Note: Android remembers channel sound choices. If you change a sound, manage it in the channel settings above. HangOwler does not override your phone's Do Not Disturb settings.</p>
            </div>}
{settingsView==="sounds" && <div className="settings-content"><section className="settings-card"><div className="settings-card-heading"><span className="settings-card-icon">♫</span><div><h2>Chat sounds</h2><p>Choose whether HangOwler plays a soft sound while you are using a conversation.</p></div></div><div className="settings-option"><div><strong>In Chat Sound</strong><small>Play a sound when a new message arrives while HangOwler is open.</small></div><label className="settings-switch"><input type="checkbox" checked={preferences.inChatSoundEnabled} onChange={e=>setPreferences(p=>({...p,inChatSoundEnabled:e.target.checked}))}/><span/></label></div><div className="settings-option"><div><strong>Sound Preview</strong><small>Play a short sample so you can hear the in-chat alert.</small></div><button type="button" className="settings-inline-button" onClick={()=>{try{const AudioContextCtor=window.AudioContext||(window as typeof window & {webkitAudioContext?:typeof AudioContext}).webkitAudioContext;if(!AudioContextCtor)throw new Error("Sound preview is not supported on this device.");const context=new AudioContextCtor();const oscillator=context.createOscillator();const gain=context.createGain();oscillator.type="sine";oscillator.frequency.value=660;gain.gain.setValueAtTime(0.0001,context.currentTime);gain.gain.exponentialRampToValueAtTime(0.12,context.currentTime+0.025);gain.gain.exponentialRampToValueAtTime(0.0001,context.currentTime+0.22);oscillator.connect(gain);gain.connect(context.destination);oscillator.start();oscillator.stop(context.currentTime+0.23);oscillator.onended=()=>void context.close();}catch(error){alert(error instanceof Error?error.message:"Could not play the sound preview.");}}}>Preview</button></div><p className="settings-footnote">This controls sounds inside open chats. Background notification sounds remain managed by Android notification settings.</p></section></div>}{settingsView==="privacy" && <div className="settings-content"><section className="settings-card"><div className="settings-card-heading"><span className="settings-card-icon">♢</span><div><h2>{appText.privacy}</h2><p>{appText.privacyInfo}</p></div></div>
              <div className="settings-option"><div><strong>{appText.readReceipts}</strong><small>{appText.saveReceipts}</small></div><label className="settings-switch"><input type="checkbox" checked={preferences.readReceipts} onChange={async e=>{const enabled=e.target.checked;try{if(!authToken)throw new Error("Sign in to change read receipts.");if(activeChatId)await api("/api/conversations/"+activeChatId+"/read",{method:enabled?"POST":"DELETE"});setPreferences(p=>({...p,readReceipts:enabled}));}catch(error){alert(error instanceof Error?error.message:"Could not update read receipts.");}}}/><span/></label></div>
              <label className="settings-option"><div><strong>{appText.visibility}</strong><small>{appText.visibilityHint}</small></div><select aria-label={appText.visibility} value={profile.profileVisibility ?? "public"} onChange={async e=>{const value=e.target.value as "public"|"private";try{const result=await api("/api/auth/me",{method:"PATCH",body:JSON.stringify({displayName:profile.displayName,bio:profile.bio??"",profileVisibility:value})});setProfile(p=>({...p,profileVisibility:result.user.profileVisibility??value}));}catch(error){alert(error instanceof Error?error.message:"Could not update profile visibility.");}}}><option value="public">{appText.publicProfile}</option><option value="private">{appText.privateProfile}</option></select></label></section>
              <section className="settings-card" aria-label={chatText.lastSeenSetting}><div className="settings-card-heading"><span className="settings-card-icon">◔</span><div><h2>{chatText.lastSeenSetting}</h2><p>{chatText.lastSeenInfo}</p></div></div>
                <label className="settings-option"><div><strong>{chatText.lastSeenSetting}</strong></div><select value={lastSeenSetting} onChange={event => { const value = event.target.value === "nobody" ? "nobody" : "everyone"; setLastSeenSetting(value); void api("/api/privacy", { method: "PUT", body: JSON.stringify({ lastSeen: value }) }).catch(() => { setLastSeenSetting(lastSeenSetting); alert(chatText.actionFailed); }); }}><option value="everyone">{chatText.everyone}</option><option value="nobody">{chatText.nobody}</option></select></label>
              </section>
              <section className="settings-card" aria-label={chatText.blockedUsers}><div className="settings-card-heading"><span className="settings-card-icon">⊘</span><div><h2>{chatText.blockedUsers}</h2><p>{chatText.blockedUsersInfo}</p></div></div>
                {blockedUsers.length === 0 ? <p className="settings-footnote">{chatText.noBlocked}</p> : blockedUsers.map(person => <div className="settings-option" key={person.userId}><div><strong>{person.displayName}</strong>{person.username && <small>@{person.username}</small>}</div><button type="button" className="settings-inline-button" onClick={() => void setUserBlocked(person, false)}>{chatText.unblockUser}</button></div>)}
              </section></div>}
{settingsView==="appearance" && <div className="settings-content"><section className="settings-card"><div className="settings-card-heading"><span className="settings-card-icon">◉</span><div><h2>{appText.appearance}</h2><p>{appText.appearanceInfo}</p></div></div>
              <div className="settings-theme-row"><strong>{appText.theme}</strong><div className="settings-theme-choice" role="group" aria-label="Theme">{([{value:"dark",label:appText.dark},{value:"light",label:appText.light},{value:"system",label:appText.system}] as const).map(option=><button key={option.value} type="button" aria-pressed={preferences.theme===option.value} className={preferences.theme===option.value?"selected":""} onClick={()=>setPreferences(p=>({...p,theme:option.value}))}>{option.label}</button>)}</div></div>
              <div className="settings-colour-row"><strong>{appText.accent}</strong><div className="settings-colours" role="group" aria-label="Accent colour">{["#8b5cf6","#3568ff","#08b69a","#a7c900","#ff922e","#e12b88"].map(color=><button key={color} type="button" aria-label={"Use "+color+" accent"} aria-pressed={preferences.accentColor===color} className={preferences.accentColor===color?"selected":""} style={{backgroundColor:color}} onClick={()=>setPreferences(p=>({...p,accentColor:color}))}/>)}</div></div><p className="settings-footnote">{appText.colourSaved}</p></section></div>}
{settingsView==="language" && <div className="settings-content"><section className="settings-card"><div className="settings-card-heading"><span className="settings-card-icon">◎</span><div><h2>{appText.language}</h2><p>{appText.language}</p></div></div><label className="settings-option"><strong>{appText.language}</strong><select aria-label={appText.language} value={authLanguage} onChange={e => changeLanguage(e.target.value as AuthLanguage)}>{APP_LANGUAGES.map(language => <option key={language} value={language}>{LANGUAGE_LABELS[language]}</option>)}</select></label></section></div>}
{settingsView==="advanced" && <div className="settings-content"><section className="settings-card"><div className="settings-card-heading"><span className="settings-card-icon">⟳</span><div><h2>{updateText.settingsTitle}</h2><p>{updateText.settingsBody}</p></div></div>
              <div className="settings-option"><div><strong>{updateText.version}</strong><small>{typeof __BUILD_ID__ === "string" ? __BUILD_ID__ : ""}</small></div><button type="button" className="settings-update-check" disabled={updateStatus === "checking"} onClick={async () => { setUpdateStatus("checking"); try { if (Capacitor.isNativePlatform()) { const available = await checkNativeApkUpdate(); setUpdateStatus(available ? "available" : "current"); } else { setUpdateStatus(await checkForAppUpdate()); } } catch { setUpdateStatus("error"); } }}>{updateStatus === "checking" ? updateText.checking : updateText.check}</button></div>
              {updateStatus && updateStatus !== "checking" && <p className="settings-footnote" role="status">{updateStatus === "current" ? updateText.upToDate : updateStatus === "available" ? updateText.found : updateText.failed}</p>}</section><section className="settings-card"><div className="settings-card-heading"><span className="settings-card-icon">⚒</span><div><h2>{appText.advanced}</h2><p>{appText.advancedInfo}</p></div></div>
              <div className="settings-option"><div><strong>{appText.compact}</strong><small>{appText.compactInfo}</small></div><label className="settings-switch"><input type="checkbox" checked={preferences.compactMode} onChange={e=>setPreferences(p=>({...p,compactMode:e.target.checked}))}/><span/></label></div>
              <button className="settings-action-row" type="button" onClick={()=>{const payload={exportedAt:new Date().toISOString(),conversations,preferences,profile};const file=new Blob([JSON.stringify(payload,null,2)],{type:"application/json"});const url=URL.createObjectURL(file);const link=document.createElement("a");link.href=url;link.download="hangowler-data.json";link.click();URL.revokeObjectURL(url);}}><span><strong>{appText.export}</strong><small>{appText.exportInfo}</small></span><b>Export</b></button>
              <button className="settings-action-row" type="button" onClick={handleExplicitSignOut}><span><strong>{appText.signOut}</strong><small>{appText.signOutInfo}</small></span><b>Sign out</b></button></section><section className="settings-card"><div className="settings-card-heading"><span className="settings-card-icon">▦</span><div><h2>{appText.hangoutPrefs}</h2><p>{appText.hangoutInfo}</p></div></div>
              <label className="settings-option"><div><strong>{appText.hangoutType}</strong><small>{appText.hangoutInfo}</small></div><select value={preferences.defaultHangoutType} onChange={e=>setPreferences(p=>({...p,defaultHangoutType:e.target.value as "group"|"private"}))}><option value="group">{appText.groupHangout}</option><option value="private">{appText.privateChat}</option></select></label>
              <label className="settings-option"><div><strong>{appText.maxParticipants}</strong><small>{appText.participantInfo}</small></div><input type="number" min={2} max={250} value={preferences.maxParticipants} onChange={e=>{const value=Number(e.target.value);if(Number.isInteger(value)&&value>=2&&value<=250)setPreferences(p=>({...p,maxParticipants:value}));}} style={{width:88}}/></label></section></div>}
          {settingsView==="support" && <div className="settings-support-panel"><div className="settings-support-heading"><h2>{appText.help}</h2><button type="button" onClick={()=>setSettingsView("menu")}>Close</button></div><p>{appText.supportInfo}</p><textarea rows={4} value={supportMessage} onChange={e=>setSupportMessage(e.target.value)} placeholder={appText.describeIssue}/><a className="support-email" href={"mailto:support@hangowler.app?subject="+encodeURIComponent("HangOwler support")+"&body="+encodeURIComponent(supportMessage||"Hello HangOwler support, I need help with...")}>{appText.emailSupport}</a></div>}
        </section>
      )}

      {groupMembersOpen && (
        <div role="presentation" onClick={() => setGroupMembersOpen(false)} style={{position:"fixed",inset:0,zIndex:1200,background:"rgba(0,0,0,.72)",display:"grid",placeItems:"center",padding:20}}>
          <section role="dialog" aria-modal="true" aria-labelledby="group-members-title" onClick={e=>e.stopPropagation()} style={{width:"min(100%,440px)",maxHeight:"80vh",overflowY:"auto",background:"var(--panel,#171923)",color:"var(--text,#fff)",border:"1px solid var(--border,rgba(255,255,255,.12))",borderRadius:20,padding:20}}>
            <header style={{display:"flex",justifyContent:"space-between",alignItems:"center",gap:12}}>
              <h2 id="group-members-title">{groupPanelText.membersTitle} ({groupMembers.length})</h2>
              <button type="button" aria-label={groupPanelText.closeMembers} onClick={()=>setGroupMembersOpen(false)}>✕</button>
            </header>
            {groupMembersBusy ? <p role="status">{groupPanelText.loadingMembers}</p> : groupMembersError ? <p role="alert">{groupMembersError}</p> : groupMembers.length ? groupMembers.map(member=><div key={member.id} style={{display:"flex",alignItems:"center",gap:12,padding:"10px 0",borderBottom:"1px solid var(--border,rgba(255,255,255,.1))"}}><span aria-hidden="true" style={{width:38,height:38,borderRadius:"50%",display:"grid",placeItems:"center",background:"var(--accent,#8055e8)"}}>{member.displayName?.charAt(0)?.toUpperCase()||"?"}</span><span><strong>{member.displayName}</strong><br/><small>@{member.publicUsername||member.username}</small></span></div>) : <p>{groupPanelText.noMembers}</p>}
            {groupCanInvite && <form onSubmit={async e=>{e.preventDefault();if(!groupInviteUsername.trim()||groupInviteBusy)return;setGroupInviteBusy(true);setGroupMembersError("");try{await api(`/api/conversations/${groupMembersConversationId.current}/members`,{method:"POST",body:JSON.stringify({username:groupInviteUsername.trim()})});setGroupInviteUsername("");setGroupMembersError(groupPanelText.inviteSent);}catch(error){setGroupMembersError(error instanceof Error?error.message:groupPanelText.inviteError);}finally{setGroupInviteBusy(false);}}} style={{display:"flex",gap:8,marginTop:16}}>
              <input aria-label={groupPanelText.invitePlaceholder} value={groupInviteUsername} onChange={e=>setGroupInviteUsername(e.target.value)} placeholder={groupPanelText.invitePlaceholder} maxLength={24} style={{minWidth:0,flex:1}}/>
              <button type="submit" disabled={groupInviteBusy||!groupInviteUsername.trim()}>{groupInviteBusy?groupPanelText.adding:groupPanelText.invite}</button>
            </form>}
            {groupMembersError && <p role="alert">{groupMembersError}</p>}
          </section>
        </div>
      )}

      {activeTab === "profile" && (
        <section className="profile-screen profile-screen-redesign profile-screen-figma">
          <header className="top-bar profile-top profile-top-redesign">
            <div><h1>{appText.profileHeading}</h1><p>{appText.profileSubtitle}</p></div>
            <button type="button" onClick={() => { setNameDraft(profile.displayName); setBioDraft(profile.bio ?? ""); setEditingProfile(v => !v); }}>{editingProfile ? appText.cancelEditing : appText.editProfile}</button>
          </header>
          <div className="profile-identity-card">
            <div className="profile-identity-avatar" aria-hidden="true">{(profile.displayName.trim() || profile.username.trim()).charAt(0).toUpperCase() || "🦉"}</div>
            <strong>{profile.displayName.trim() || profile.username.trim() || appText.profileHeading}</strong>
            {profile.username.trim() && <span>@{profile.username.trim()}</span>}
            {profile.bio?.trim() && <p>{profile.bio}</p>}
            <div className="profile-presence-picker" role="group" aria-label="Online visibility">
              {([{value:"Online",label:"Online",tone:"online"},{value:"Busy",label:"Busy",tone:"busy"},{value:"Idle",label:"Idle",tone:"idle"}] as const).map(option=><button key={option.value} type="button" className={`profile-presence-pill ${option.tone} ${profile.status===option.value?"selected":""}`} aria-pressed={profile.status===option.value} disabled={!authToken} onClick={async()=>{try{await api("/api/auth/me",{method:"PATCH",body:JSON.stringify({status:option.value})});setProfile(p=>({...p,status:option.value}));}catch(error){alert(error instanceof Error?error.message:"Could not update your online visibility.");}}}><i aria-hidden="true"/>{option.label}</button>)}
            </div>
          </div>
          <div className="profile-stats-card">
            <div><b>{conversations.filter(chat => !chat.isGroup).length}</b><small>{appText.private}</small></div>
            <div><b>{conversations.filter(chat => chat.isGroup).length}</b><small>{appText.group}</small></div>
            <div><b>{conversations.length}</b><small>{appText.chats}</small></div>
          </div>
          {editingProfile ? (
            <form className="profile-form-card profile-form-redesign profile-edit-panel" onSubmit={async (e) => {
              e.preventDefault();
              const cleaned = nameDraft.trim();
              if (!cleaned) return;
              try {
                if (authToken) await api("/api/auth/me", { method: "PATCH", body: JSON.stringify({ displayName: cleaned, bio: bioDraft.trim(), profileVisibility: profile.profileVisibility ?? "public", status: profile.status }) });
                setProfile(prev => ({ ...prev, displayName: cleaned, bio: bioDraft.trim(), profileVisibility: prev.profileVisibility ?? "public", status: prev.status }));
                setEditingProfile(false);
              } catch (error) { alert(error instanceof Error ? error.message : "Profile could not be saved."); }
            }}>
              <label><span>{appText.displayName}</span><input type="text" value={nameDraft} onChange={e => setNameDraft(e.target.value)} maxLength={40} /></label>
              <label><span>{appText.bio}</span><textarea rows={3} value={bioDraft} onChange={e => setBioDraft(e.target.value)} maxLength={160} placeholder={appText.addBio} /></label>
              <button className="contact-start-button" type="submit">{appText.saveProfile}</button>
            </form>
          ) : (
            <>
              <div className="profile-account-heading">{appText.accountLabel}</div>
              <div className="profile-account-menu">
                <button type="button" onClick={() => setEditingProfile(true)}><span><strong>{appText.personalInfo}</strong><small>{appText.personalInfoHint}</small></span><b>›</b></button>
              </div>
            </>
          )}
        </section>
      )}

      <nav className="bottom-nav" aria-label={appText.language}>
        {(
          [
            ["chats", appText.chats],
            ["calls", appText.calls],
            ["contacts", appText.contacts],
            ["settings", appText.settings],
            ["profile", appText.profile],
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
            <span className={`nav-icon nav-icon-${key}`} aria-hidden="true">{({ chats: "◉", calls: "☎\uFE0E", contacts: "◎", settings: "⚙\uFE0E", profile: "♙" } as Record<TabKey, string>)[key]}</span>
            <span className="nav-label">{label}</span>
          </button>
        ))}
      </nav>
    </div>
  );
}
