import type { AuthLanguage } from "./components/HangOwlerApp";

export type ContactsStrings = {
  seeAll: string; showLess: string; importContacts: string; addPeople: string; memberSearch: string; creating: string;
  membersSelected: string; invite: string; notRegistered: string; startChatFailed: string; loading: string;
  noChatsYet: string; noChatsYetBody: string;
};

// {n} is replaced with the number of selected members.
export const CONTACTS_TEXT: Record<AuthLanguage, ContactsStrings> = {
  en: { seeAll: "See all", showLess: "Show less", importContacts: "Find friends from my phone contacts", addPeople: "Add people now (optional)", memberSearch: "Search @username or name...", creating: "Creating…", membersSelected: "{n} member(s) selected. You can also invite people after creating the group.", invite: "Invite", notRegistered: "Not registered yet", startChatFailed: "Could not start the chat.", loading: "Loading…", noChatsYet: "No people yet", noChatsYetBody: "Search for someone by name or @username to start your first conversation." },
  sw: { seeAll: "Ona zote", showLess: "Onyesha kidogo", importContacts: "Tafuta marafiki kutoka kwenye simu yangu", addPeople: "Ongeza watu sasa (si lazima)", memberSearch: "Tafuta @jina la mtumiaji au jina...", creating: "Inaunda…", membersSelected: "Wanachama {n} wamechaguliwa. Unaweza pia kualika watu baada ya kuunda kikundi.", invite: "Alika", notRegistered: "Hajasajiliwa bado", startChatFailed: "Imeshindwa kuanzisha gumzo.", loading: "Inapakia…", noChatsYet: "Hakuna watu bado", noChatsYetBody: "Tafuta mtu kwa jina au @jina la mtumiaji ili kuanza mazungumzo yako ya kwanza." },
  fr: { seeAll: "Tout voir", showLess: "Voir moins", importContacts: "Trouver des amis dans mes contacts", addPeople: "Ajouter des personnes (facultatif)", memberSearch: "Rechercher @pseudo ou nom...", creating: "Création…", membersSelected: "{n} membre(s) sélectionné(s). Vous pourrez aussi inviter des personnes après la création du groupe.", invite: "Inviter", notRegistered: "Pas encore inscrit", startChatFailed: "Impossible de démarrer la discussion.", loading: "Chargement…", noChatsYet: "Aucune personne pour l'instant", noChatsYetBody: "Recherchez quelqu'un par nom ou @pseudo pour démarrer votre première conversation." },
  ar: { seeAll: "عرض الكل", showLess: "عرض أقل", importContacts: "ابحث عن أصدقاء من جهات اتصال هاتفي", addPeople: "أضف أشخاصًا الآن (اختياري)", memberSearch: "ابحث عن @اسم المستخدم أو الاسم...", creating: "جارٍ الإنشاء…", membersSelected: "تم اختيار {n} عضو. يمكنك أيضًا دعوة أشخاص بعد إنشاء المجموعة.", invite: "دعوة", notRegistered: "غير مسجّل بعد", startChatFailed: "تعذّر بدء المحادثة.", loading: "جارٍ التحميل…", noChatsYet: "لا يوجد أشخاص بعد", noChatsYetBody: "ابحث عن شخص بالاسم أو @اسم المستخدم لتبدأ أول محادثة." },
  pt: { seeAll: "Ver todos", showLess: "Ver menos", importContacts: "Encontrar amigos nos contatos do telefone", addPeople: "Adicionar pessoas agora (opcional)", memberSearch: "Buscar @usuário ou nome...", creating: "Criando…", membersSelected: "{n} membro(s) selecionado(s). Você também pode convidar pessoas depois de criar o grupo.", invite: "Convidar", notRegistered: "Ainda não registrado", startChatFailed: "Não foi possível iniciar a conversa.", loading: "Carregando…", noChatsYet: "Ainda não há pessoas", noChatsYetBody: "Procure alguém pelo nome ou @usuário para começar sua primeira conversa." },
  es: { seeAll: "Ver todo", showLess: "Ver menos", importContacts: "Encontrar amigos en los contactos del teléfono", addPeople: "Añadir personas ahora (opcional)", memberSearch: "Buscar @usuario o nombre...", creating: "Creando…", membersSelected: "{n} miembro(s) seleccionado(s). También puedes invitar personas después de crear el grupo.", invite: "Invitar", notRegistered: "Aún no registrado", startChatFailed: "No se pudo iniciar el chat.", loading: "Cargando…", noChatsYet: "Todavía no hay personas", noChatsYetBody: "Busca a alguien por nombre o @usuario para empezar tu primera conversación." }
};

// Shown when Android Credential Manager finds no Google credential (the build's signing SHA-1 is not registered in Firebase).
export const GOOGLE_SETUP_TEXT: Record<AuthLanguage, string> = {
  en: "Google sign-in is not set up for this app build yet. Add a Google account to your phone, or sign in with email and password for now.",
  sw: "Kuingia kwa Google bado hakujawekwa kwa toleo hili la programu. Ongeza akaunti ya Google kwenye simu yako, au ingia kwa barua pepe na nenosiri kwa sasa.",
  fr: "La connexion Google n'est pas encore configurée pour cette version de l'application. Ajoutez un compte Google sur votre téléphone ou connectez-vous avec e-mail et mot de passe.",
  ar: "تسجيل الدخول عبر Google غير مُعدّ لهذا الإصدار بعد. أضف حساب Google إلى هاتفك أو سجّل الدخول بالبريد وكلمة المرور حاليًا.",
  pt: "O login com Google ainda não está configurado para esta versão do app. Adicione uma conta Google ao telefone ou entre com e-mail e senha por enquanto.",
  es: "El inicio de sesión con Google aún no está configurado para esta versión de la app. Añade una cuenta de Google al teléfono o entra con correo y contraseña por ahora."
};
