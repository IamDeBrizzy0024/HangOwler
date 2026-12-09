import type { AppLanguage } from "./language.ts";
import { resolveAppLanguage, withLanguageFallback } from "./language.ts";

export type UpdateStrings = {
  ready: string; readyBody: string; later: string; now: string; updating: string; unavailable: string; noLongerAvailable: string;
  settingsTitle: string; settingsBody: string; check: string; checking: string; upToDate: string; found: string; failed: string;
  nativeTitle: string; version: string; install: string; downloading: string; allowInstall: string; confirmInstall: string; couldNotInstall: string; checkFailed: string;
};

export const UPDATE_TEXT: Record<AppLanguage, UpdateStrings> = {
  en: { ready: "A new HangOwler update is ready", readyBody: "Update now to get the latest improvements.", later: "Later", now: "Update now", updating: "Updating…", unavailable: "Update checks are temporarily unavailable.", noLongerAvailable: "The update is no longer available. Please check again.", settingsTitle: "App updates", settingsBody: "Check for a newer version of HangOwler.", check: "Check for updates", checking: "Checking…", upToDate: "You have the latest version.", found: "An update is ready. Use Update now above.", failed: "Could not check for updates. Try again.", nativeTitle: "A new HangOwler version is available", version: "Version", install: "Install update", downloading: "Downloading and verifying update…", allowInstall: "Allow HangOwler to install unknown apps in Android settings, then tap Install update again.", confirmInstall: "Android will ask you to confirm the installation.", couldNotInstall: "Could not install update.", checkFailed: "Update check failed." },
  sw: { ready: "Toleo jipya la HangOwler liko tayari", readyBody: "Sasisha sasa upate maboresho mapya.", later: "Baadaye", now: "Sasisha sasa", updating: "Inasasisha…", unavailable: "Ukaguzi wa masasisho haupatikani kwa sasa.", noLongerAvailable: "Sasisho halipatikani tena. Tafadhali angalia tena.", settingsTitle: "Masasisho ya programu", settingsBody: "Angalia toleo jipya la HangOwler.", check: "Angalia masasisho", checking: "Inakagua…", upToDate: "Una toleo jipya zaidi.", found: "Sasisho liko tayari. Tumia Sasisha sasa hapo juu.", failed: "Imeshindwa kukagua masasisho. Jaribu tena.", nativeTitle: "Toleo jipya la HangOwler linapatikana", version: "Toleo", install: "Sakinisha sasisho", downloading: "Inapakua na kuthibitisha sasisho…", allowInstall: "Ruhusu HangOwler kusakinisha programu zisizojulikana katika mipangilio ya Android, kisha bonyeza Sakinisha sasisho tena.", confirmInstall: "Android itakuomba uthibitishe usakinishaji.", couldNotInstall: "Imeshindwa kusakinisha sasisho.", checkFailed: "Ukaguzi wa sasisho umeshindwa." },
  fr: { ready: "Une mise à jour de HangOwler est prête", readyBody: "Mettez à jour pour profiter des dernières améliorations.", later: "Plus tard", now: "Mettre à jour", updating: "Mise à jour…", unavailable: "La recherche de mises à jour est temporairement indisponible.", noLongerAvailable: "La mise à jour n'est plus disponible. Veuillez vérifier à nouveau.", settingsTitle: "Mises à jour", settingsBody: "Recherchez une version plus récente de HangOwler.", check: "Rechercher des mises à jour", checking: "Vérification…", upToDate: "Vous avez la dernière version.", found: "Une mise à jour est prête. Utilisez Mettre à jour ci-dessus.", failed: "Impossible de rechercher des mises à jour. Réessayez.", nativeTitle: "Une nouvelle version de HangOwler est disponible", version: "Version", install: "Installer la mise à jour", downloading: "Téléchargement et vérification de la mise à jour…", allowInstall: "Autorisez HangOwler à installer des applications inconnues dans les réglages Android, puis touchez à nouveau Installer la mise à jour.", confirmInstall: "Android vous demandera de confirmer l'installation.", couldNotInstall: "Impossible d'installer la mise à jour.", checkFailed: "La recherche de mise à jour a échoué." },
  ar: { ready: "تحديث جديد لـ HangOwler جاهز", readyBody: "حدّث الآن للحصول على أحدث التحسينات.", later: "لاحقًا", now: "حدّث الآن", updating: "جارٍ التحديث…", unavailable: "فحص التحديثات غير متاح مؤقتًا.", noLongerAvailable: "التحديث لم يعد متاحًا. يرجى الفحص مرة أخرى.", settingsTitle: "تحديثات التطبيق", settingsBody: "ابحث عن إصدار أحدث من HangOwler.", check: "البحث عن تحديثات", checking: "جارٍ الفحص…", upToDate: "لديك أحدث إصدار.", found: "التحديث جاهز. استخدم زر حدّث الآن أعلاه.", failed: "تعذّر البحث عن تحديثات. حاول مرة أخرى.", nativeTitle: "يتوفر إصدار جديد من HangOwler", version: "الإصدار", install: "تثبيت التحديث", downloading: "جارٍ تنزيل التحديث والتحقق منه…", allowInstall: "اسمح لـ HangOwler بتثبيت التطبيقات غير المعروفة من إعدادات أندرويد، ثم اضغط تثبيت التحديث مرة أخرى.", confirmInstall: "سيطلب منك أندرويد تأكيد التثبيت.", couldNotInstall: "تعذّر تثبيت التحديث.", checkFailed: "فشل فحص التحديث." },
  pt: { ready: "Uma atualização do HangOwler está pronta", readyBody: "Atualize agora para receber as melhorias mais recentes.", later: "Depois", now: "Atualizar agora", updating: "Atualizando…", unavailable: "A verificação de atualizações está temporariamente indisponível.", noLongerAvailable: "A atualização não está mais disponível. Verifique novamente.", settingsTitle: "Atualizações do app", settingsBody: "Procure uma versão mais recente do HangOwler.", check: "Verificar atualizações", checking: "Verificando…", upToDate: "Você tem a versão mais recente.", found: "Uma atualização está pronta. Use Atualizar agora acima.", failed: "Não foi possível verificar atualizações. Tente novamente.", nativeTitle: "Uma nova versão do HangOwler está disponível", version: "Versão", install: "Instalar atualização", downloading: "Baixando e verificando a atualização…", allowInstall: "Permita que o HangOwler instale apps desconhecidos nas configurações do Android e toque em Instalar atualização novamente.", confirmInstall: "O Android pedirá que você confirme a instalação.", couldNotInstall: "Não foi possível instalar a atualização.", checkFailed: "A verificação de atualização falhou." },
  es: { ready: "Hay una actualización de HangOwler lista", readyBody: "Actualiza ahora para obtener las últimas mejoras.", later: "Más tarde", now: "Actualizar ahora", updating: "Actualizando…", unavailable: "La búsqueda de actualizaciones no está disponible temporalmente.", noLongerAvailable: "La actualización ya no está disponible. Vuelve a comprobar.", settingsTitle: "Actualizaciones de la app", settingsBody: "Busca una versión más reciente de HangOwler.", check: "Buscar actualizaciones", checking: "Comprobando…", upToDate: "Tienes la versión más reciente.", found: "Hay una actualización lista. Usa Actualizar ahora arriba.", failed: "No se pudo buscar actualizaciones. Inténtalo de nuevo.", nativeTitle: "Hay una nueva versión de HangOwler disponible", version: "Versión", install: "Instalar actualización", downloading: "Descargando y verificando la actualización…", allowInstall: "Permite que HangOwler instale apps desconocidas en los ajustes de Android y toca de nuevo Instalar actualización.", confirmInstall: "Android te pedirá confirmar la instalación.", couldNotInstall: "No se pudo instalar la actualización.", checkFailed: "Falló la búsqueda de actualización." },
  "zh-CN": { ready: "HangOwler 新版本已准备就绪", readyBody: "立即更新，获取最新改进。", later: "稍后", now: "立即更新", updating: "正在更新…", unavailable: "暂时无法检查更新。", noLongerAvailable: "此更新已不可用，请重新检查。", settingsTitle: "应用更新", settingsBody: "检查 HangOwler 是否有新版本。", check: "检查更新", checking: "正在检查…", upToDate: "你已使用最新版本。", found: "更新已准备就绪，请使用上方的“立即更新”。", failed: "无法检查更新，请重试。", nativeTitle: "HangOwler 有新版本可用", version: "版本", install: "安装更新", downloading: "正在下载并验证更新…", allowInstall: "请在 Android 设置中允许 HangOwler 安装未知应用，然后再次点击“安装更新”。", confirmInstall: "Android 将要求你确认安装。", couldNotInstall: "无法安装更新。", checkFailed: "更新检查失败。" },
  "zh-TW": { ready: "HangOwler 新版本已準備就緒", readyBody: "立即更新以取得最新改進。", later: "稍後", now: "立即更新", updating: "正在更新…", unavailable: "目前暫時無法檢查更新。", noLongerAvailable: "此更新已無法使用，請重新檢查。", settingsTitle: "應用程式更新", settingsBody: "檢查 HangOwler 是否有新版本。", check: "檢查更新", checking: "正在檢查…", upToDate: "你使用的已是最新版本。", found: "更新已準備就緒，請使用上方的「立即更新」。", failed: "無法檢查更新，請再試一次。", nativeTitle: "HangOwler 有新版本可用", version: "版本", install: "安裝更新", downloading: "正在下載並驗證更新…", allowInstall: "請在 Android 設定中允許 HangOwler 安裝未知應用程式，然後再次點選「安裝更新」。", confirmInstall: "Android 會要求你確認安裝。", couldNotInstall: "無法安裝更新。", checkFailed: "更新檢查失敗。" },
  ko: { ready: "새 HangOwler 업데이트를 사용할 수 있습니다", readyBody: "지금 업데이트하여 최신 개선 사항을 이용하세요.", later: "나중에", now: "지금 업데이트", updating: "업데이트 중…", unavailable: "현재 업데이트를 확인할 수 없습니다.", noLongerAvailable: "이 업데이트는 더 이상 사용할 수 없습니다. 다시 확인하세요.", settingsTitle: "앱 업데이트", settingsBody: "HangOwler의 새 버전을 확인합니다.", check: "업데이트 확인", checking: "확인 중…", upToDate: "최신 버전을 사용하고 있습니다.", found: "업데이트를 사용할 수 있습니다. 위의 지금 업데이트를 선택하세요.", failed: "업데이트를 확인하지 못했습니다. 다시 시도하세요.", nativeTitle: "새 HangOwler 버전을 사용할 수 있습니다", version: "버전", install: "업데이트 설치", downloading: "업데이트를 다운로드하고 확인하는 중…", allowInstall: "Android 설정에서 HangOwler의 알 수 없는 앱 설치를 허용한 다음 업데이트 설치를 다시 누르세요.", confirmInstall: "Android에서 설치 확인을 요청합니다.", couldNotInstall: "업데이트를 설치하지 못했습니다.", checkFailed: "업데이트 확인에 실패했습니다." },
  ja: { ready: "HangOwler の新しいアップデートを利用できます", readyBody: "今すぐ更新して最新の改善を入手しましょう。", later: "後で", now: "今すぐ更新", updating: "更新中…", unavailable: "現在、アップデートを確認できません。", noLongerAvailable: "このアップデートは利用できなくなりました。もう一度確認してください。", settingsTitle: "アプリの更新", settingsBody: "HangOwler の新しいバージョンを確認します。", check: "アップデートを確認", checking: "確認中…", upToDate: "最新バージョンを使用しています。", found: "アップデートを利用できます。上の「今すぐ更新」を選択してください。", failed: "アップデートを確認できませんでした。もう一度お試しください。", nativeTitle: "HangOwler の新しいバージョンがあります", version: "バージョン", install: "アップデートをインストール", downloading: "アップデートをダウンロードして検証中…", allowInstall: "Android の設定で HangOwler に不明なアプリのインストールを許可してから、もう一度「アップデートをインストール」をタップしてください。", confirmInstall: "Android でインストールの確認が求められます。", couldNotInstall: "アップデートをインストールできませんでした。", checkFailed: "アップデートの確認に失敗しました。" }
};

export function currentUpdateText(): UpdateStrings {
  let language: string | null = null;
  try { language = localStorage.getItem("hangowler_auth_language"); } catch { /* storage unavailable */ }
  return UPDATE_TEXT[resolveAppLanguage(language)];
}

export type UpdateCenterStrings = {
  readingVersion: string; unavailableVersion: string; webBuild: string;
  newerVersionAvailable: string; appUpToDate: string; keepAppCurrent: string;
  upToDateStatus: string; updateAvailableStatus: string; installedVersion: string; latestVersion: string;
  idleStatus: string; preferencesTitle: string; preferencesBody: string;
  automaticChecks: string; automaticChecksHint: string; downloadUsing: string;
  wifiOnlyPreference: string; wifiMobilePreference: string; wifiOnly: string; wifiMobile: string;
  reminders: string; remindersHint: string; networkFootnote: string;
  releaseHistory: string; releaseHistoryBody: string; installedVersionLabel: string;
};

export const UPDATE_CENTER_TEXT = withLanguageFallback<UpdateCenterStrings>({
  en: {
    readingVersion: "Reading…", unavailableVersion: "Unavailable", webBuild: "Web build",
    newerVersionAvailable: "A newer version is available", appUpToDate: "Your app is up to date",
    keepAppCurrent: "Keep your HangOwler app current", upToDateStatus: "Up to date",
    updateAvailableStatus: "Update available", installedVersion: "Installed version",
    latestVersion: "Latest version", idleStatus: "Check for updates to see whether a new release is available.",
    preferencesTitle: "Update preferences", preferencesBody: "Choose how HangOwler checks for updates",
    automaticChecks: "Automatic update checks", automaticChecksHint: "Check when the Update Center opens",
    downloadUsing: "Download using", wifiOnlyPreference: "Wi-Fi only preference",
    wifiMobilePreference: "Wi-Fi or mobile data preference", wifiOnly: "Wi-Fi only",
    wifiMobile: "Wi-Fi + Mobile", reminders: "Update reminders",
    remindersHint: "Show available update reminders",
    networkFootnote: "Wi-Fi-only mode blocks APK downloads unless Android confirms an active Wi-Fi connection. Mobile data is used only when you choose Wi-Fi + Mobile.",
    releaseHistory: "Release history", releaseHistoryBody: "Release notes appear here when published with an update.",
    installedVersionLabel: "Installed version",
  },

  "zh-CN": {
    readingVersion:"正在读取…", unavailableVersion:"不可用", webBuild:"网页版本",
    newerVersionAvailable:"有新版本可用", appUpToDate:"应用已是最新版本", keepAppCurrent:"保持 HangOwler 为最新版本",
    upToDateStatus:"已是最新版本", updateAvailableStatus:"有可用更新", installedVersion:"已安装版本",
    latestVersion:"最新版本", idleStatus:"检查更新，查看是否有新版本。",
    preferencesTitle:"更新偏好设置", preferencesBody:"选择 HangOwler 检查更新的方式",
    automaticChecks:"自动检查更新", automaticChecksHint:"打开更新中心时检查",
    downloadUsing:"下载方式", wifiOnlyPreference:"仅 Wi-Fi 偏好", wifiMobilePreference:"Wi-Fi 或移动数据偏好",
    wifiOnly:"仅 Wi-Fi", wifiMobile:"Wi-Fi + 移动数据", reminders:"更新提醒",
    remindersHint:"显示可用更新提醒",
    networkFootnote:"仅 Wi-Fi 模式会在 Android 确认已连接 Wi-Fi 时下载 APK。只有选择 Wi-Fi + 移动数据时才会使用移动数据。",
    releaseHistory:"版本更新记录", releaseHistoryBody:"发布更新时，版本说明会显示在这里。",
    installedVersionLabel: "Toleo lililosakinishwa",
  },
  sw: {
    readingVersion: "Inasoma…", unavailableVersion: "Haipatikani", webBuild: "Toleo la wavuti",
    newerVersionAvailable: "Toleo jipya linapatikana", appUpToDate: "Programu yako imesasishwa",
    keepAppCurrent: "Endelea kutumia HangOwler iliyosasishwa", upToDateStatus: "Imesasishwa",
    updateAvailableStatus: "Sasisho linapatikana", installedVersion: "Toleo lililosakinishwa",
    latestVersion: "Toleo la hivi karibuni", idleStatus: "Angalia masasisho ili kuona kama toleo jipya linapatikana.",
    preferencesTitle: "Mapendeleo ya masasisho", preferencesBody: "Chagua jinsi HangOwler inavyokagua masasisho",
    automaticChecks: "Ukaguzi wa masasisho kiotomatiki", automaticChecksHint: "Kagua unapofungua Kituo cha Masasisho",
    downloadUsing: "Pakua kwa kutumia", wifiOnlyPreference: "Upendeleo wa Wi-Fi pekee",
    wifiMobilePreference: "Upendeleo wa Wi-Fi au data ya simu", wifiOnly: "Wi-Fi pekee",
    wifiMobile: "Wi-Fi + Data ya simu", reminders: "Vikumbusho vya masasisho",
    remindersHint: "Onyesha vikumbusho vya masasisho yanayopatikana",
    networkFootnote: "Hali ya Wi-Fi pekee huzuia upakuaji wa APK isipokuwa Android ithibitishe muunganisho wa Wi-Fi. Data ya simu hutumika tu ukichagua Wi-Fi + Data ya simu.",
    releaseHistory: "Historia ya matoleo", releaseHistoryBody: "Maelezo ya toleo yataonekana hapa yanapochapishwa pamoja na sasisho.",
    installedVersionLabel: "Toleo lililosakinishwa"
  },
  fr: {
    readingVersion: "Lecture…", unavailableVersion: "Indisponible", webBuild: "Version web",
    newerVersionAvailable: "Une nouvelle version est disponible", appUpToDate: "Votre application est à jour",
    keepAppCurrent: "Gardez HangOwler à jour", upToDateStatus: "À jour",
    updateAvailableStatus: "Mise à jour disponible", installedVersion: "Version installée",
    latestVersion: "Dernière version", idleStatus: "Recherchez les mises à jour pour savoir si une nouvelle version est disponible.",
    preferencesTitle: "Préférences de mise à jour", preferencesBody: "Choisissez comment HangOwler recherche les mises à jour",
    automaticChecks: "Recherche automatique des mises à jour", automaticChecksHint: "Vérifier à l’ouverture du centre de mise à jour",
    downloadUsing: "Télécharger via", wifiOnlyPreference: "Préférence Wi-Fi uniquement",
    wifiMobilePreference: "Préférence Wi-Fi ou données mobiles", wifiOnly: "Wi-Fi uniquement",
    wifiMobile: "Wi-Fi + données mobiles", reminders: "Rappels de mise à jour",
    remindersHint: "Afficher les rappels de mises à jour disponibles",
    networkFootnote: "Le mode Wi-Fi uniquement bloque le téléchargement de l’APK sauf si Android confirme une connexion Wi-Fi active. Les données mobiles sont utilisées uniquement si vous choisissez Wi-Fi + données mobiles.",
    releaseHistory: "Historique des versions", releaseHistoryBody: "Les notes de version apparaîtront ici lorsqu’elles seront publiées avec une mise à jour.",
    installedVersionLabel: "Version installée"
  },
  ar: {
    readingVersion: "جارٍ القراءة…", unavailableVersion: "غير متاح", webBuild: "إصدار الويب",
    newerVersionAvailable: "يتوفر إصدار أحدث", appUpToDate: "تطبيقك محدّث",
    keepAppCurrent: "حافظ على تحديث HangOwler", upToDateStatus: "محدّث",
    updateAvailableStatus: "يتوفر تحديث", installedVersion: "الإصدار المثبّت",
    latestVersion: "أحدث إصدار", idleStatus: "تحقّق من وجود تحديثات لمعرفة ما إذا كان هناك إصدار جديد.",
    preferencesTitle: "تفضيلات التحديث", preferencesBody: "اختر كيفية تحقّق HangOwler من التحديثات",
    automaticChecks: "التحقّق التلقائي من التحديثات", automaticChecksHint: "تحقّق عند فتح مركز التحديث",
    downloadUsing: "التنزيل باستخدام", wifiOnlyPreference: "تفضيل Wi-Fi فقط",
    wifiMobilePreference: "تفضيل Wi-Fi أو بيانات الهاتف", wifiOnly: "Wi-Fi فقط",
    wifiMobile: "Wi-Fi + بيانات الهاتف", reminders: "تذكيرات التحديث",
    remindersHint: "إظهار تذكيرات التحديثات المتاحة",
    networkFootnote: "يمنع وضع Wi-Fi فقط تنزيل APK ما لم يؤكد Android وجود اتصال Wi-Fi نشط. تُستخدم بيانات الهاتف فقط عند اختيار Wi-Fi + بيانات الهاتف.",
    releaseHistory: "سجل الإصدارات", releaseHistoryBody: "ستظهر ملاحظات الإصدار هنا عند نشرها مع تحديث.",
    installedVersionLabel: "الإصدار المثبّت"
  },
  pt: {
    readingVersion: "A ler…", unavailableVersion: "Indisponível", webBuild: "Versão web",
    newerVersionAvailable: "Está disponível uma versão mais recente", appUpToDate: "A aplicação está atualizada",
    keepAppCurrent: "Mantenha o HangOwler atualizado", upToDateStatus: "Atualizado",
    updateAvailableStatus: "Atualização disponível", installedVersion: "Versão instalada",
    latestVersion: "Versão mais recente", idleStatus: "Procure atualizações para saber se existe uma nova versão.",
    preferencesTitle: "Preferências de atualização", preferencesBody: "Escolha como o HangOwler procura atualizações",
    automaticChecks: "Verificações automáticas", automaticChecksHint: "Verificar ao abrir o Centro de Atualizações",
    downloadUsing: "Transferir através de", wifiOnlyPreference: "Preferência apenas Wi-Fi",
    wifiMobilePreference: "Preferência Wi-Fi ou dados móveis", wifiOnly: "Apenas Wi-Fi",
    wifiMobile: "Wi-Fi + dados móveis", reminders: "Lembretes de atualização",
    remindersHint: "Mostrar lembretes de atualizações disponíveis",
    networkFootnote: "O modo apenas Wi-Fi bloqueia a transferência do APK, a menos que o Android confirme uma ligação Wi-Fi ativa. Os dados móveis só são usados quando escolhe Wi-Fi + dados móveis.",
    releaseHistory: "Histórico de versões", releaseHistoryBody: "As notas da versão aparecerão aqui quando forem publicadas com uma atualização.",
    installedVersionLabel: "Versão instalada"
  },
  es: {
    readingVersion: "Leyendo…", unavailableVersion: "No disponible", webBuild: "Versión web",
    newerVersionAvailable: "Hay una versión más reciente", appUpToDate: "Tu aplicación está actualizada",
    keepAppCurrent: "Mantén HangOwler actualizado", upToDateStatus: "Actualizado",
    updateAvailableStatus: "Actualización disponible", installedVersion: "Versión instalada",
    latestVersion: "Última versión", idleStatus: "Busca actualizaciones para comprobar si hay una nueva versión.",
    preferencesTitle: "Preferencias de actualización", preferencesBody: "Elige cómo HangOwler busca actualizaciones",
    automaticChecks: "Comprobaciones automáticas", automaticChecksHint: "Comprobar al abrir el Centro de actualizaciones",
    downloadUsing: "Descargar mediante", wifiOnlyPreference: "Preferencia de solo Wi-Fi",
    wifiMobilePreference: "Preferencia de Wi-Fi o datos móviles", wifiOnly: "Solo Wi-Fi",
    wifiMobile: "Wi-Fi + datos móviles", reminders: "Recordatorios de actualización",
    remindersHint: "Mostrar recordatorios de actualizaciones disponibles",
    networkFootnote: "El modo de solo Wi-Fi bloquea la descarga del APK salvo que Android confirme una conexión Wi-Fi activa. Los datos móviles solo se usan si eliges Wi-Fi + datos móviles.",
    releaseHistory: "Historial de versiones", releaseHistoryBody: "Las notas de la versión aparecerán aquí cuando se publiquen con una actualización.",
    installedVersionLabel: "Versión instalada"
  },
  "zh-TW": {
    readingVersion:"正在讀取…", unavailableVersion:"無法使用", webBuild:"網頁版本",
    newerVersionAvailable:"有新版本可用", appUpToDate:"應用程式已是最新版本", keepAppCurrent:"讓 HangOwler 保持在最新版本",
    upToDateStatus:"已是最新版本", updateAvailableStatus:"有可用更新", installedVersion:"已安裝版本",
    latestVersion:"最新版本", idleStatus:"檢查更新，確認是否有新版本。",
    preferencesTitle:"更新偏好設定", preferencesBody:"選擇 HangOwler 檢查更新的方式",
    automaticChecks:"自動檢查更新", automaticChecksHint:"開啟更新中心時檢查",
    downloadUsing:"下載方式", wifiOnlyPreference:"僅 Wi-Fi 偏好", wifiMobilePreference:"Wi-Fi 或行動數據偏好",
    wifiOnly:"僅 Wi-Fi", wifiMobile:"Wi-Fi + 行動數據", reminders:"更新提醒",
    remindersHint:"顯示可用更新提醒",
    networkFootnote:"僅 Wi-Fi 模式會在 Android 確認已連線 Wi-Fi 時下載 APK。只有選擇 Wi-Fi + 行動數據時才會使用行動數據。",
    releaseHistory:"版本更新記錄", releaseHistoryBody:"發布更新時，版本說明會顯示在這裡。",
    installedVersionLabel:"已安裝版本"
  },
  ko: {
    readingVersion:"읽는 중…", unavailableVersion:"사용할 수 없음", webBuild:"웹 빌드",
    newerVersionAvailable:"새 버전을 사용할 수 있습니다", appUpToDate:"앱이 최신 버전입니다", keepAppCurrent:"HangOwler를 최신 상태로 유지하세요",
    upToDateStatus:"최신 상태", updateAvailableStatus:"업데이트 사용 가능", installedVersion:"설치된 버전",
    latestVersion:"최신 버전", idleStatus:"업데이트를 확인하여 새 버전이 있는지 알아보세요.",
    preferencesTitle:"업데이트 환경설정", preferencesBody:"HangOwler의 업데이트 확인 방식을 선택하세요",
    automaticChecks:"자동 업데이트 확인", automaticChecksHint:"업데이트 센터를 열 때 확인",
    downloadUsing:"다운로드 네트워크", wifiOnlyPreference:"Wi-Fi 전용 설정", wifiMobilePreference:"Wi-Fi 또는 모바일 데이터 설정",
    wifiOnly:"Wi-Fi만", wifiMobile:"Wi-Fi + 모바일 데이터", reminders:"업데이트 알림",
    remindersHint:"사용 가능한 업데이트 알림 표시",
    networkFootnote:"Wi-Fi 전용 모드에서는 Android가 Wi-Fi 연결을 확인한 경우에만 APK를 다운로드합니다. Wi-Fi + 모바일 데이터를 선택한 경우에만 모바일 데이터를 사용합니다.",
    releaseHistory:"업데이트 기록", releaseHistoryBody:"업데이트가 게시되면 여기에 출시 정보가 표시됩니다.",
    installedVersionLabel:"설치된 버전"
  },
  ja: {
    readingVersion:"読み込み中…", unavailableVersion:"利用できません", webBuild:"ウェブ版",
    newerVersionAvailable:"新しいバージョンがあります", appUpToDate:"アプリは最新です", keepAppCurrent:"HangOwler を最新の状態に保ちましょう",
    upToDateStatus:"最新です", updateAvailableStatus:"アップデートがあります", installedVersion:"インストール済みバージョン",
    latestVersion:"最新バージョン", idleStatus:"アップデートを確認して、新しいバージョンがあるか確認してください。",
    preferencesTitle:"アップデート設定", preferencesBody:"HangOwler の更新確認方法を選択します",
    automaticChecks:"自動アップデート確認", automaticChecksHint:"アップデートセンターを開いたときに確認",
    downloadUsing:"ダウンロード方法", wifiOnlyPreference:"Wi-Fi のみ", wifiMobilePreference:"Wi-Fi またはモバイルデータ",
    wifiOnly:"Wi-Fi のみ", wifiMobile:"Wi-Fi + モバイルデータ", reminders:"アップデート通知",
    remindersHint:"利用可能なアップデートを通知",
    networkFootnote:"Wi-Fi のみモードでは、Android が Wi-Fi 接続を確認した場合に APK をダウンロードします。モバイルデータは Wi-Fi + モバイルデータを選択した場合のみ使用します。",
    releaseHistory:"リリース履歴", releaseHistoryBody:"アップデート公開時にリリースノートがここに表示されます。",
    installedVersionLabel:"インストール済みバージョン"
  },
});

export function currentUpdateCenterText(): UpdateCenterStrings {
  let language: string | null = null;
  try { language = localStorage.getItem("hangowler_auth_language"); } catch { /* storage unavailable */ }
  return UPDATE_CENTER_TEXT[resolveAppLanguage(language)];
}
