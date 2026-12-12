package com.hangowler.nativebeta

import android.os.Bundle
import android.media.MediaPlayer
import android.media.MediaRecorder
import java.io.File
import android.app.Activity
import android.view.View
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import android.Manifest
import android.content.pm.PackageManager
import android.provider.OpenableColumns
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.activity.ComponentActivity
import androidx.fragment.app.FragmentActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.res.painterResource
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import org.webrtc.EglBase
import org.webrtc.SurfaceViewRenderer
import org.webrtc.VideoTrack
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback


// Android already renders the adaptive-icon system splash. A second Compose splash caused
// a visible owl-to-app flash, so keep startup in the native splash and render the real loading UI.
private const val SHOW_COMPOSE_STARTUP_SPLASH = false

private const val APP_LOCK_PIN_KEY = "app_lock_pin_hash"
private const val APP_LOCK_SALT_KEY = "app_lock_pin_salt"
private const val APP_LOCK_PASSWORD_KEY = "app_lock_password_hash"
private const val APP_LOCK_PASSWORD_SALT_KEY = "app_lock_password_salt"
private const val APP_LOCK_METHOD_KEY = "app_lock_method"

private fun createAppLockPinHash(pin: String, salt: ByteArray): ByteArray {
    val spec = PBEKeySpec(pin.toCharArray(), salt, 150_000, 256)
    return try {
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    } finally {
        spec.clearPassword()
    }
}

private fun saveAppLockPin(prefs: android.content.SharedPreferences, pin: String) {
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val hash = createAppLockPinHash(pin, salt)
    prefs.edit()
        .putString(APP_LOCK_SALT_KEY, android.util.Base64.encodeToString(salt, android.util.Base64.NO_WRAP))
        .putString(APP_LOCK_PIN_KEY, android.util.Base64.encodeToString(hash, android.util.Base64.NO_WRAP))
        .putString(APP_LOCK_METHOD_KEY, "pin")
        .remove(APP_LOCK_PASSWORD_KEY)
        .remove(APP_LOCK_PASSWORD_SALT_KEY)
        .putInt("app_lock_failed_attempts", 0)
        .putLong("app_lock_blocked_until", 0L)
        .putBoolean("app_lock_enabled", true)
        .apply()
}

private fun verifyAppLockPin(prefs: android.content.SharedPreferences, pin: String): Boolean {
    val saltText = prefs.getString(APP_LOCK_SALT_KEY, null) ?: return false
    val hashText = prefs.getString(APP_LOCK_PIN_KEY, null) ?: return false
    return try {
        val salt = android.util.Base64.decode(saltText, android.util.Base64.NO_WRAP)
        val expected = android.util.Base64.decode(hashText, android.util.Base64.NO_WRAP)
        MessageDigest.isEqual(expected, createAppLockPinHash(pin, salt))
    } catch (_: Exception) { false }
}

private fun saveAppLockPassword(prefs: android.content.SharedPreferences, password: String) {
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val hash = createAppLockPinHash(password, salt)
    prefs.edit()
        .putString(APP_LOCK_PASSWORD_SALT_KEY, android.util.Base64.encodeToString(salt, android.util.Base64.NO_WRAP))
        .putString(APP_LOCK_PASSWORD_KEY, android.util.Base64.encodeToString(hash, android.util.Base64.NO_WRAP))
        .putString(APP_LOCK_METHOD_KEY, "password")
        .remove(APP_LOCK_PIN_KEY)
        .remove(APP_LOCK_SALT_KEY)
        .putInt("app_lock_failed_attempts", 0)
        .putLong("app_lock_blocked_until", 0L)
        .putBoolean("app_lock_enabled", true)
        .apply()
}

private fun verifyAppLockPassword(prefs: android.content.SharedPreferences, password: String): Boolean {
    val saltText = prefs.getString(APP_LOCK_PASSWORD_SALT_KEY, null) ?: return false
    val hashText = prefs.getString(APP_LOCK_PASSWORD_KEY, null) ?: return false
    return try {
        val salt = android.util.Base64.decode(saltText, android.util.Base64.NO_WRAP)
        val expected = android.util.Base64.decode(hashText, android.util.Base64.NO_WRAP)
        MessageDigest.isEqual(expected, createAppLockPinHash(password, salt))
    } catch (_: Exception) { false }
}

private fun vibrateAppLock(context: android.content.Context, strong: Boolean = false) {
    try {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as Vibrator
        }
        if (vibrator.hasVibrator()) {
            val duration = if (strong) 90L else 22L
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(duration, if (strong) 180 else 65))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(duration)
            }
        }
    } catch (_: Exception) { }
}


private val OwlGreen = Color(0xFF299B70)
private data class OwlPalette(
    val primary: Color, val deepPurple: Color, val canvas: Color, val ink: Color,
    val muted: Color, val line: Color, val lilac: Color, val surface: Color,
    val surfaceAlt: Color, val danger: Color
)
private val OwlLightPalette = OwlPalette(
    Color(0xFF6847D8), Color(0xFF39236F), Color(0xFFF7F5FC), Color(0xFF211B32),
    Color(0xFF6D667A), Color(0xFFECE8F4), Color(0xFFF0ECFC), Color.White,
    Color(0xFFF7F4FC), Color(0xFFB94B43)
)
private val OwlDarkPalette = OwlPalette(
    Color(0xFFB9A5FF), Color(0xFF34265D), Color(0xFF111019), Color(0xFFF2EFFA),
    Color(0xFFB2ABBF), Color(0xFF34303F), Color(0xFF2A2438), Color(0xFF1C1926),
    Color(0xFF24202F), Color(0xFFFF8B83)
)
private val LocalOwlPalette = staticCompositionLocalOf { OwlLightPalette }
private enum class AppearanceMode(val key: String) {
    System("System default"), Light("Light mode"), Dark("Dark mode");
    companion object { fun fromKey(key: String) = entries.firstOrNull { it.key == key } ?: System }
}

class MainActivity : FragmentActivity() {
    private val notificationIntentState = mutableStateOf<Intent?>(null)
    private val appLockEnabledState = mutableStateOf(false)
    private val appLockedState = mutableStateOf(false)
    private fun appLockAvailable(): Boolean = true

    // Unlock is handled by HangOwler's own PIN screen, never by the phone's lock screen.
    private fun requestAppUnlock() {
        if (appLockEnabledState.value) appLockedState.value = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(247, 245, 252)
        window.navigationBarColor = android.graphics.Color.rgb(255, 255, 255)
        // Preserve notification deep links on cold start as well as onNewIntent.
        notificationIntentState.value = intent.takeIf {
            it.hasExtra(OrionUpdateCheckWorker.EXTRA_OPEN_UPDATE_CENTER) ||
                it.hasExtra(HangOwlerMessagingService.EXTRA_CALL_ID) ||
                it.hasExtra(HangOwlerMessagingService.EXTRA_CONVERSATION_ID)
        }
        val securityPrefs = getSharedPreferences("hangowler_security_preferences", MODE_PRIVATE)
        appLockEnabledState.value = securityPrefs.getBoolean("app_lock_enabled", false) &&
            (if (securityPrefs.getString(APP_LOCK_METHOD_KEY, "pin") == "password") {
                securityPrefs.contains(APP_LOCK_PASSWORD_KEY) && securityPrefs.contains(APP_LOCK_PASSWORD_SALT_KEY)
            } else {
                securityPrefs.contains(APP_LOCK_PIN_KEY) && securityPrefs.contains(APP_LOCK_SALT_KEY)
            })
        appLockedState.value = appLockEnabledState.value
        OrionUpdateScheduler.schedule(this)
        setContent {
            HangOwlerNativeApp(
                notificationIntentState.value,
                appLockEnabledState.value,
                appLockedState.value,
                appLockAvailable(),
                onAppLockChange = { enabled ->
                    if (!enabled || appLockAvailable()) {
                        if (!enabled) {
                            securityPrefs.edit().putBoolean("app_lock_enabled", false).apply()
                            appLockEnabledState.value = false
                            appLockedState.value = false
                        } else if (if (securityPrefs.getString(APP_LOCK_METHOD_KEY, "pin") == "password") {
                            securityPrefs.contains(APP_LOCK_PASSWORD_KEY) && securityPrefs.contains(APP_LOCK_PASSWORD_SALT_KEY)
                        } else {
                            securityPrefs.contains(APP_LOCK_PIN_KEY) && securityPrefs.contains(APP_LOCK_SALT_KEY)
                        }) {
                            securityPrefs.edit().putBoolean("app_lock_enabled", true).apply()
                            appLockEnabledState.value = true
                            appLockedState.value = true
                        }
                    }
                },
                onUnlockRequest = { requestAppUnlock() },
                onUnlockSuccess = { appLockedState.value = false },
                onLockNow = { appLockedState.value = true }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        if (appLockEnabledState.value && appLockedState.value) requestAppUnlock()
    }

    override fun onStop() {
        if (appLockEnabledState.value) appLockedState.value = true
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Update Compose navigation in place. Recreating the Activity disposes the WebRTC engine.
        notificationIntentState.value = intent
    }
}

private val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.English }
@Volatile private var activeAppLanguage: AppLanguage = AppLanguage.English

internal enum class AppLanguage(val code: String, val nativeName: String) {
    English("en", "English"), Kiswahili("sw", "Kiswahili"), French("fr", "Français"),
    Arabic("ar", "العربية"), Portuguese("pt", "Português"), Spanish("es", "Español"),
    ChineseSimplified("zh-CN", "简体中文（中国大陆）"),
    ChineseTraditionalTaiwan("zh-TW", "繁體中文（台灣）"), Korean("ko", "한국어"), Japanese("ja", "日本語");
    companion object { fun fromCode(code: String) = entries.firstOrNull { it.code == code } ?: English }
}
private fun appTextTPart0(): Map<String, List<String>> = mapOf(
    "Chats" to listOf("Chats","Mazungumzo","Discussions","المحادثات","Conversas","Chats", "聊天", "聊天", "채팅", "チャット"),
    "Audio and video calls are available in private chats only." to listOf("Audio and video calls are available in private chats only.","Simu za sauti na video zinapatikana kwenye mazungumzo binafsi pekee.","Les appels audio et vidéo sont disponibles uniquement dans les discussions privées.","المكالمات الصوتية والمرئية متاحة في المحادثات الخاصة فقط.","As chamadas de áudio e vídeo estão disponíveis apenas em conversas privadas.","Las llamadas de audio y vídeo solo están disponibles en chats privados.","语音和视频通话仅在私人聊天中提供。","語音和視訊通話僅適用於私人聊天。","음성 및 영상 통화는 개인 채팅에서만 사용할 수 있습니다.","音声通話とビデオ通話はプライベートチャットでのみ利用できます。"),
    "Start audio call" to listOf("Start audio call","Anzisha simu ya sauti","Démarrer un appel audio","بدء مكالمة صوتية","Iniciar chamada de áudio","Iniciar llamada de audio","开始语音通话","開始語音通話","음성 통화 시작","音声通話を開始"),
    "Start video call" to listOf("Start video call","Anzisha simu ya video","Démarrer un appel vidéo","بدء مكالمة فيديو","Iniciar chamada de vídeo","Iniciar llamada de vídeo","开始视频通话","開始視訊通話","영상 통화 시작","ビデオ通話を開始"),
    "Sticker emojis" to listOf("Sticker emojis","Vibandiko vya emoji","Autocollants emoji","ملصقات الرموز التعبيرية","Autocolantes de emoji","Pegatinas emoji","表情贴纸","表情貼圖","스티커 이모지","ステッカー絵文字"),
    "Choose one to add it to your message." to listOf("Choose one to add it to your message.","Chagua moja ili kuiongeza kwenye ujumbe wako.","Choisissez-en un pour l’ajouter à votre message.","اختر واحدًا لإضافته إلى رسالتك.","Escolhe um para o adicionar à tua mensagem.","Elige uno para añadirlo a tu mensaje.","选择一个添加到你的消息中。","選擇一個加入你的訊息。","메시지에 추가할 항목을 선택하세요.","メッセージに追加するものを選択してください。"),
    "No Google account is available on this device. Add an account or continue with email." to listOf("No Google account is available on this device. Add an account or continue with email.","Hakuna akaunti ya Google kwenye kifaa hiki. Ongeza akaunti au endelea kwa barua pepe.","Aucun compte Google n’est disponible sur cet appareil. Ajoutez un compte ou continuez par e-mail.","لا يتوفر حساب Google على هذا الجهاز. أضف حسابًا أو تابع باستخدام البريد الإلكتروني.","Não há uma conta Google disponível neste dispositivo. Adiciona uma conta ou continua com e-mail.","No hay ninguna cuenta de Google disponible en este dispositivo. Añade una cuenta o continúa con correo electrónico.","此设备上没有可用的 Google 帐户。请添加帐户或使用电子邮件继续。","此裝置沒有可用的 Google 帳戶。請新增帳戶或使用電子郵件繼續。","이 기기에서 사용할 수 있는 Google 계정이 없습니다. 계정을 추가하거나 이메일로 계속하세요.","この端末では Google アカウントを利用できません。アカウントを追加するか、メールで続行してください。"),
    "Add Google account" to listOf("Add Google account","Ongeza akaunti ya Google","Ajouter un compte Google","إضافة حساب Google","Adicionar conta Google","Añadir cuenta de Google","添加 Google 帐户","新增 Google 帳戶","Google 계정 추가","Google アカウントを追加"),
    "More" to listOf("More","Zaidi","Plus","المزيد","Mais","Más","更多","更多","더보기","その他"),
    "Find people" to listOf("Find people","Tafuta watu","Trouver des personnes","ابحث عن أشخاص","Encontrar pessoas","Encontrar personas","查找联系人","尋找聯絡人","사람 찾기","人を探す"),
    "Clear filters" to listOf("Clear filters","Futa vichujio","Effacer les filtres","مسح عوامل التصفية","Limpar filtros","Borrar filtros","清除筛选条件","清除篩選條件","필터 지우기","フィルターをクリア"),
    "More message actions" to listOf("More message actions","Vitendo zaidi vya ujumbe","Plus d’actions sur le message","المزيد من إجراءات الرسائل","Mais ações da mensagem","Más acciones del mensaje","更多消息操作","更多訊息操作","메시지 추가 작업","その他のメッセージ操作"),
    "Favorite" to listOf("Favorite","Kipendwa","Favori","المفضلة","Favorito","Favorito","收藏","收藏","즐겨찾기","お気に入り"),
    "Search chats" to listOf("Search chats","Tafuta mazungumzo","Rechercher des discussions","البحث في المحادثات","Pesquisar conversas","Buscar chats","搜索聊天","搜尋聊天","채팅 검색","チャットを検索"),
    "Clear" to listOf("Clear","Futa","Effacer","مسح","Limpar","Borrar","清除","清除","지우기","クリア"),
    "All" to listOf("All","Yote","Tout","الكل","Todas","Todos","全部","全部","전체","すべて"),
    "Private" to listOf("Private","Binafsi","Privées","خاصة","Privadas","Privados","私聊","私人","개인","プライベート"),
    "Public" to listOf("Public","Wazi","Public","عام","Público","Público","公开","公開","공개","公開"),
    "Profile visibility" to listOf("Profile visibility","Mwonekano wa wasifu","Visibilité du profil","ظهور الملف الشخصي","Visibilidade do perfil","Visibilidad del perfil","个人资料可见性","個人資料可見度","프로필 공개 범위","プロフィールの公開範囲"),
    "Choose who can discover your profile." to listOf("Choose who can discover your profile.","Chagua watu wanaoweza kugundua wasifu wako.","Choisissez qui peut découvrir votre profil.","اختر من يمكنه العثور على ملفك الشخصي.","Escolha quem pode descobrir o seu perfil.","Elige quién puede encontrar tu perfil.","选择谁可以发现你的个人资料。","選擇誰可以找到你的個人資料。","내 프로필을 찾을 수 있는 사람을 선택하세요.","プロフィールを見つけられる相手を選択してください。"),
    "Groups" to listOf("Groups","Vikundi","Groupes","المجموعات","Grupos","Grupos","群组","群組","그룹","グループ"),
    "No chats match your search" to listOf("No chats match your search","Hakuna mazungumzo yanayolingana na utafutaji wako","Aucune discussion ne correspond à votre recherche","لا توجد محادثات تطابق بحثك","Nenhuma conversa corresponde à tua pesquisa","Ningún chat coincide con tu búsqueda","没有符合搜索条件的聊天","沒有符合搜尋條件的聊天","검색과 일치하는 채팅이 없습니다","検索に一致するチャットはありません"),
    "Try another name or switch the chat filter." to listOf("Try another name or switch the chat filter.","Jaribu jina lingine au badilisha kichujio cha mazungumzo.","Essayez un autre nom ou changez le filtre des discussions.","جرّب اسمًا آخر أو غيّر عامل تصفية المحادثات.","Experimenta outro nome ou muda o filtro de conversas.","Prueba otro nombre o cambia el filtro de chats.","试试其他名称或切换聊天筛选条件。","試試其他名稱或切換聊天篩選條件。","다른 이름을 입력하거나 채팅 필터를 변경하세요.","別の名前を試すか、チャットフィルターを変更してください。"),
    "Calls" to listOf("Calls","Simu","Appels","المكالمات","Chamadas","Llamadas", "通话", "通話", "통화", "通話"),
    "Start audio or video calls here. Incoming calls appear here too." to listOf(
            "Start audio or video calls here. Incoming calls appear here too.",
            "Anzisha simu za sauti au video hapa. Simu zinazoingia zitaonekana hapa pia.",
            "Lancez des appels audio ou vidéo ici. Les appels entrants apparaîtront également ici.",
            "ابدأ مكالمات صوتية أو مرئية من هنا. وستظهر المكالمات الواردة هنا أيضًا.",
            "Inicia chamadas de áudio ou vídeo aqui. As chamadas recebidas também aparecem aqui.",
            "Inicia llamadas de audio o vídeo aquí. Las llamadas entrantes también aparecerán aquí.",
            "在这里发起语音或视频通话。来电也会显示在这里。",
            "在這裡發起語音或視訊通話。來電也會顯示在這裡。",
            "여기에서 음성 또는 영상 통화를 시작하세요. 수신 전화도 여기에 표시됩니다.",
            "ここから音声通話またはビデオ通話を開始できます。着信もここに表示されます。"
        ),
    "Start a call" to listOf("Start a call","Anzisha simu","Démarrer un appel","بدء مكالمة","Iniciar chamada","Iniciar llamada","发起通话","開始通話","통화 시작","通話を開始"),
    "Private chats" to listOf("Private chats","Mazungumzo binafsi","Discussions privées","المحادثات الخاصة","Conversas privadas","Chats privados","私聊","私人聊天","개인 채팅","プライベートチャット"),
    "Loading contacts" to listOf("Loading contacts","Inapakia watu wa kuwasiliana nao","Chargement des contacts","جارٍ تحميل جهات الاتصال","A carregar contactos","Cargando contactos","正在加载联系人","正在載入聯絡人","연락처 불러오는 중","連絡先を読み込み中"),
    "Finding people you can call…" to listOf("Finding people you can call…","Inatafuta watu unaoweza kuwapigia simu…","Recherche des personnes que vous pouvez appeler…","جارٍ البحث عن أشخاص يمكنك الاتصال بهم…","A procurar pessoas a quem podes ligar…","Buscando personas a las que puedes llamar…","正在查找可通话的联系人…","正在尋找可通話的聯絡人…","통화할 수 있는 사람을 찾는 중…","通話できる相手を検索中…"),
    "No people to call yet" to listOf("No people to call yet","Bado hakuna mtu wa kumpigia simu","Aucune personne à appeler pour le moment","لا يوجد أشخاص للاتصال بهم بعد","Ainda não há pessoas para ligar","Todavía no hay personas a las que llamar","暂无可通话联系人","目前沒有可通話的聯絡人","아직 통화할 사람이 없습니다","通話できる相手がまだいません"),
    "Start a private chat with a HangOwler user first. You can then call them here." to listOf(
            "Start a private chat with a HangOwler user first. You can then call them here.",
            "Anza mazungumzo binafsi na mtumiaji wa HangOwler kwanza. Kisha unaweza kumpigia simu hapa.",
            "Commencez d’abord une discussion privée avec un utilisateur HangOwler. Vous pourrez ensuite l’appeler ici.",
            "ابدأ أولًا محادثة خاصة مع مستخدم HangOwler. يمكنك بعد ذلك الاتصال به من هنا.",
            "Começa primeiro uma conversa privada com um utilizador HangOwler. Depois podes ligar-lhe aqui.",
            "Primero inicia un chat privado con un usuario de HangOwler. Después podrás llamarlo aquí.",
            "请先与 HangOwler 用户开始私人聊天，然后即可在这里呼叫对方。",
            "請先與 HangOwler 使用者開始私人聊天，之後即可在這裡呼叫對方。",
            "먼저 HangOwler 사용자와 개인 채팅을 시작하세요. 그런 다음 여기에서 통화할 수 있습니다.",
            "まず HangOwler ユーザーとプライベートチャットを開始してください。その後、ここから通話できます。"
        ),
    "Showing saved on-device call history. Account sync is unavailable." to listOf(
            "Showing saved on-device call history. Account sync is unavailable.",
            "Inaonyesha historia ya simu iliyohifadhiwa kwenye kifaa. Usawazishaji wa akaunti haupatikani.",
            "Historique des appels enregistré sur cet appareil affiché. La synchronisation du compte est indisponible.",
            "يتم عرض سجل المكالمات المحفوظ على هذا الجهاز. مزامنة الحساب غير متاحة.",
            "A mostrar o histórico de chamadas guardado neste dispositivo. A sincronização da conta não está disponível.",
            "Se muestra el historial de llamadas guardado en este dispositivo. La sincronización de la cuenta no está disponible.",
            "正在显示保存在此设备上的通话记录。账户同步暂不可用。",
            "正在顯示儲存在此裝置上的通話記錄。帳戶同步目前無法使用。",
            "이 기기에 저장된 통화 기록을 표시합니다. 계정 동기화를 사용할 수 없습니다.",
            "この端末に保存された通話履歴を表示しています。アカウント同期は利用できません。"
        ),
    "Contacts" to listOf("Contacts","Mawasiliano","Contacts","جهات الاتصال","Contactos","Contactos", "联系人", "聯絡人", "연락처", "連絡先"),
    "Settings" to listOf("Settings","Mipangilio","Paramètres","الإعدادات","Definições","Ajustes", "设置", "設定", "설정", "設定"),
    "Profile" to listOf("Profile","Wasifu","Profil","الملف الشخصي","Perfil","Perfil", "个人资料", "個人資料", "프로필", "プロフィール")
)

private fun appTextTPart1(): Map<String, List<String>> = mapOf(
    "Language" to listOf("Language","Lugha","Langue","اللغة","Idioma","Idioma", "语言", "語言", "언어", "言語"),
    "Choose the language used throughout HangOwler." to listOf("Choose the language used throughout HangOwler.","Chagua lugha itakayotumika kwenye HangOwler.","Choisissez la langue utilisée dans HangOwler.","اختر اللغة المستخدمة في HangOwler.","Escolha o idioma usado no HangOwler.","Elige el idioma que se usará en HangOwler.", "选择 HangOwler 全应用使用的语言。", "選擇 HangOwler 全應用使用的語言。", "HangOwler 전체에서 사용할 언어를 선택하세요.", "HangOwler 전체에서 사용할 언어를 선택하세요."),
    "Privacy" to listOf("Privacy","Faragha","Confidentialité","الخصوصية","Privacidade","Privacidad", "隐私", "隱私", "개인정보 보호", "プライバシー"),
    "Control the activity information other people can see." to listOf("Control the activity information other people can see.","Dhibiti taarifa za shughuli ambazo watu wengine wanaweza kuona.","Contrôlez les informations d’activité visibles par les autres.","تحكم في معلومات النشاط التي يمكن للآخرين رؤيتها.","Controle as informações de atividade que outras pessoas podem ver.","Controla la información de actividad que otras personas pueden ver.", "管理其他人可以看到的活动信息。", "管理其他人可以看到的活動資訊。", "다른 사람에게 표시되는 활동 정보를 관리하세요.", "他の人に表示されるアクティビティ情報を管理します。"),
    "Blocked users" to listOf("Blocked users","Watumiaji waliozuiwa","Utilisateurs bloqués","المستخدمون المحظورون","Utilizadores bloqueados","Usuarios bloqueados", "已屏蔽用户", "已封鎖的使用者", "차단한 사용자", "ブロックしたユーザー"),
    "People you block cannot contact you through HangOwler." to listOf("People you block cannot contact you through HangOwler.","Watu uliowazuia hawawezi kuwasiliana nawe kupitia HangOwler.","Les personnes bloquées ne peuvent pas vous contacter sur HangOwler.","لا يمكن للأشخاص الذين تحظرهم التواصل معك عبر HangOwler.","As pessoas bloqueadas não podem contactar-te pelo HangOwler.","Las personas bloqueadas no pueden contactarte por HangOwler.", "你屏蔽的人无法通过 HangOwler 联系你。", "你封鎖的人無法透過 HangOwler 聯絡你。", "차단한 사용자는 HangOwler에서 회원님에게 연락할 수 없습니다.", "ブロックした相手はHangOwlerであなたに連絡できません。"),
    "Account" to listOf("Account","Akaunti","Compte","الحساب","Conta","Cuenta", "账户", "帳戶", "계정", "アカウント"),
    "Sign out" to listOf("Sign out","Ondoka","Se déconnecter","تسجيل الخروج","Terminar sessão","Cerrar sesión", "退出登录", "登出", "로그아웃", "ログアウト"),
    "Sign out other devices" to listOf("Sign out other devices","Ondoa akaunti kwenye vifaa vingine","Déconnecter les autres appareils","تسجيل الخروج من الأجهزة الأخرى","Terminar sessão noutros dispositivos","Cerrar sesión en otros dispositivos","退出其他设备","登出其他裝置","다른 기기에서 로그아웃","他の端末からログアウト"),
    "Sign out other devices?" to listOf("Sign out other devices?","Uondoke kwenye vifaa vingine?","Déconnecter les autres appareils ?","هل تريد تسجيل الخروج من الأجهزة الأخرى؟","Terminar sessão noutros dispositivos?","¿Cerrar sesión en otros dispositivos?","退出其他设备？","要登出其他裝置嗎？","다른 기기에서 로그아웃할까요?","他の端末からログアウトしますか？"),
    "This will sign out every other device. This device will stay signed in." to listOf("This will sign out every other device. This device will stay signed in.","Hii itaondoa akaunti kwenye vifaa vingine vyote. Kifaa hiki kitaendelea kuwa kimeingia.","Cela déconnectera tous les autres appareils. Cet appareil restera connecté.","سيؤدي ذلك إلى تسجيل الخروج من جميع الأجهزة الأخرى. سيظل هذا الجهاز مسجّلًا للدخول.","Isto terminará a sessão em todos os outros dispositivos. Este dispositivo continuará ligado.","Esto cerrará la sesión en todos los demás dispositivos. Este dispositivo seguirá conectado.","这将退出所有其他设备的登录。此设备将保持登录状态。","這會讓所有其他裝置登出。此裝置仍會保持登入。","다른 모든 기기에서 로그아웃됩니다. 이 기기는 로그인 상태로 유지됩니다.","他のすべての端末からログアウトします。この端末はログインしたままになります。"),
    "Other devices couldn't be signed out." to listOf("Other devices couldn't be signed out.","Imeshindikana kuondoa akaunti kwenye vifaa vingine.","Impossible de déconnecter les autres appareils.","تعذّر تسجيل الخروج من الأجهزة الأخرى.","Não foi possível terminar a sessão nos outros dispositivos.","No se pudo cerrar la sesión en los otros dispositivos.","无法退出其他设备的登录。","無法讓其他裝置登出。","다른 기기에서 로그아웃하지 못했습니다.","他の端末からログアウトできませんでした。"),
    "App lock" to listOf("App lock","Kufunga programu","Verrouillage de l’application","قفل التطبيق","Bloqueio da aplicação","Bloqueo de la aplicación","应用锁","應用程式鎖","앱 잠금","アプリロック"),
    "Require fingerprint, face, or device screen lock when reopening HangOwler." to listOf("Require fingerprint, face, or device screen lock when reopening HangOwler.","Tumia alama ya kidole, uso au kufuli ya kifaa unapofungua tena HangOwler.","Exiger une empreinte, un visage ou le verrouillage de l’appareil à la réouverture de HangOwler.","اطلب بصمة الإصبع أو الوجه أو قفل الجهاز عند إعادة فتح HangOwler.","Exigir impressão digital, rosto ou bloqueio do dispositivo ao reabrir o HangOwler.","Solicitar huella, rostro o bloqueo del dispositivo al volver a abrir HangOwler.","重新打开 HangOwler 时需要指纹、人脸或设备锁屏验证。","重新開啟 HangOwler 時需要指紋、臉部或裝置鎖定驗證。","HangOwler를 다시 열 때 지문, 얼굴 또는 기기 화면 잠금을 요구합니다.","HangOwlerを再び開くときに指紋、顔、または端末の画面ロックを要求します。"),
    "Set up a device screen lock or biometric before enabling app lock." to listOf("Set up a device screen lock or biometric before enabling app lock.","Weka kufuli ya kifaa au bayometriki kabla ya kuwasha kufuli ya programu.","Configurez le verrouillage de l’appareil ou la biométrie avant d’activer le verrouillage de l’application.","قم بإعداد قفل شاشة الجهاز أو القياسات الحيوية قبل تفعيل قفل التطبيق.","Configure um bloqueio de ecrã ou biometria antes de ativar o bloqueio da aplicação.","Configura un bloqueo de pantalla o biometría antes de activar el bloqueo de la aplicación.","启用应用锁前，请先设置设备屏幕锁或生物识别。","啟用應用程式鎖定前，請先設定裝置螢幕鎖定或生物辨識。","앱 잠금을 사용 설정하기 전에 기기 화면 잠금 또는 생체 인증을 설정하세요.","アプリロックを有効にする前に、端末の画面ロックまたは生体認証を設定してください。"),
    "HangOwler is locked" to listOf("HangOwler is locked","HangOwler imefungwa","HangOwler est verrouillé","HangOwler مقفل","O HangOwler está bloqueado","HangOwler está bloqueado","HangOwler 已锁定","HangOwler 已鎖定","HangOwler가 잠겼습니다","HangOwlerはロックされています"),
    "Unlock to access your chats and account." to listOf("Unlock to access your chats and account.","Fungua ili kufikia mazungumzo na akaunti yako.","Déverrouillez pour accéder à vos discussions et à votre compte.","افتح القفل للوصول إلى محادثاتك وحسابك.","Desbloqueie para aceder às suas conversas e conta.","Desbloquea para acceder a tus chats y cuenta.","解锁后即可访问聊天和账户。","解鎖後即可存取聊天和帳戶。","채팅과 계정에 접근하려면 잠금을 해제하세요.","ロックを解除してチャットとアカウントにアクセスしてください。"),
    "Unlock HangOwler" to listOf("Unlock HangOwler","Fungua HangOwler","Déverrouiller HangOwler","فتح قفل HangOwler","Desbloquear o HangOwler","Desbloquear HangOwler","解锁 HangOwler","解鎖 HangOwler","HangOwler 잠금 해제","HangOwlerのロックを解除"),
    "Disable app lock" to listOf("Disable app lock","Zima kufuli ya programu","Désactiver le verrouillage de l’application","تعطيل قفل التطبيق","Desativar bloqueio da aplicação","Desactivar bloqueo de la aplicación","关闭应用锁","關閉應用程式鎖","앱 잠금 사용 중지","アプリロックを無効にする"),
    "Set up a device screen lock or biometric to unlock HangOwler." to listOf("Set up a device screen lock or biometric to unlock HangOwler.","Weka kufuli ya skrini ya kifaa au bayometriki ili kufungua HangOwler.","Configurez un verrouillage d’écran ou la biométrie pour déverrouiller HangOwler.","قم بإعداد قفل شاشة الجهاز أو القياسات الحيوية لفتح HangOwler.","Configure um bloqueio de ecrã ou biometria para desbloquear o HangOwler.","Configura un bloqueo de pantalla o biometría para desbloquear HangOwler.","设置设备屏幕锁或生物识别以解锁 HangOwler。","設定裝置螢幕鎖定或生物辨識以解鎖 HangOwler。","HangOwler 잠금을 해제하려면 기기 화면 잠금 또는 생체 인증을 설정하세요.","HangOwlerのロックを解除するには、端末の画面ロックまたは生体認証を設定してください。"),
    "Your conversations, all in one place" to listOf("Your conversations, all in one place","Mazungumzo yako yote sehemu moja","Toutes vos conversations au même endroit","كل محادثاتك في مكان واحد","Todas as tuas conversas num só lugar","Todas tus conversaciones en un solo lugar", "在一个地方查看所有聊天", "在同一處查看所有對話", "모든 대화를 한곳에서 확인하세요", "すべての会話をひとつの場所で"),
    "Your calls and recent activity" to listOf("Your calls and recent activity","Simu zako na shughuli za hivi karibuni","Vos appels et votre activité récente","مكالماتك ونشاطك الأخير","As tuas chamadas e atividade recente","Tus llamadas y actividad reciente", "你的通话和最近活动", "你的通話與近期活動", "통화 및 최근 활동", "通話と最近のアクティビティ"),
    "Find people and start connecting" to listOf("Find people and start connecting","Tafuta watu na uanze kuwasiliana","Trouvez des personnes et commencez à échanger","اعثر على أشخاص وابدأ التواصل","Encontra pessoas e começa a ligar-te","Encuentra personas y empieza a conectar", "寻找好友并开始联系", "尋找好友並開始聯絡", "사람을 찾아 연결을 시작하세요", "人を見つけてつながりましょう"),
    "Make HangOwler feel like yours" to listOf("Make HangOwler feel like yours","Fanya HangOwler iwe yako","Personnalisez HangOwler à votre goût","اجعل HangOwler يعكس ذوقك","Personaliza o HangOwler ao teu gosto","Haz que HangOwler sea más tuyo", "自定义你的 HangOwler", "打造專屬於你的 HangOwler", "HangOwler를 나만의 공간으로 꾸며보세요", "HangOwlerを自分らしくカスタマイズ"),
    "Your identity on HangOwler" to listOf("Your identity on HangOwler","Utambulisho wako kwenye HangOwler","Votre identité sur HangOwler","هويتك على HangOwler","A tua identidade no HangOwler","Tu identidad en HangOwler", "你在 HangOwler 上的身份", "你在 HangOwler 上的身分", "HangOwler에서의 내 프로필", "HangOwlerでのあなたのプロフィール"),
    "Discover and follow HangOwler channels" to listOf("Discover and follow HangOwler channels","Gundua na ufuatilie chaneli za HangOwler","Découvrez et suivez les chaînes HangOwler","اكتشف قنوات HangOwler وتابعها","Descobre e segue canais do HangOwler","Descubre y sigue canales de HangOwler", "发现并关注 HangOwler 频道", "探索並追蹤 HangOwler 頻道", "HangOwler 채널을 찾아 팔로우하세요", "HangOwlerのチャンネルを見つけてフォロー"),
    "Back to chats" to listOf("Back to chats","Rudi kwenye mazungumzo","Retour aux discussions","العودة إلى المحادثات","Voltar às conversas","Volver a los chats", "返回聊天", "返回聊天", "채팅으로 돌아가기", "チャットに戻る"),
    "New chat" to listOf("New chat","Mazungumzo mapya","Nouvelle discussion","محادثة جديدة","Nova conversa","Nuevo chat","新聊天","新增聊天","새 채팅","新しいチャット"),
    "HangOwler profile avatar" to listOf("HangOwler profile avatar","Picha ya wasifu ya HangOwler","Avatar de profil HangOwler","صورة ملف HangOwler","Avatar do perfil HangOwler","Avatar de perfil de HangOwler","HangOwler 个人头像","HangOwler 個人頭像","HangOwler 프로필 아바타","HangOwlerプロフィール画像"),
    "Channels" to listOf("Channels","Chaneli","Chaînes","القنوات","Canais","Canales", "频道", "頻道", "채널", "チャンネル"),
    "Refresh" to listOf("Refresh","Onyesha upya","Actualiser","تحديث","Atualizar","Actualizar", "刷新", "重新整理", "새로고침", "更新"),
    "Syncing…" to listOf("Syncing…","Inasawazisha…","Synchronisation…","جارٍ المزامنة…","A sincronizar…","Sincronizando…", "正在同步…", "正在同步…", "동기화 중…", "同期中…"),
    "@username" to listOf("@username", "@jina", "@nomutilisateur", "@اسم_المستخدم", "@utilizador", "@usuario", "@用户名", "@使用者名稱", "@사용자이름", "@ユーザー名"),
    "Google sign-in was cancelled. Tap Continue with Google to try again." to listOf(
            "Google sign-in was cancelled. Tap Continue with Google to try again.",
            "Kuingia kwa Google kumeghairiwa. Gusa Endelea na Google ujaribu tena.",
            "La connexion Google a été annulée. Appuyez sur Continuer avec Google pour réessayer.",
            "تم إلغاء تسجيل الدخول عبر Google. اضغط على المتابعة باستخدام Google للمحاولة مرة أخرى.",
            "O início de sessão com Google foi cancelado. Toque em Continuar com Google para tentar novamente.",
            "Se canceló el inicio de sesión con Google. Toca Continuar con Google para intentarlo de nuevo.",
            "Google 登录已取消。点按“使用 Google 继续”重试。",
            "Google 登入已取消。點選「使用 Google 繼續」再試一次。",
            "Google 로그인이 취소되었습니다. Google로 계속하기를 눌러 다시 시도하세요.",
            "Google でのログインはキャンセルされました。「Google で続行」をタップしてもう一度お試しください。"
        )
)

private fun appTextCommonPart0(): Map<String, List<String>> = mapOf(
    "PIN" to listOf("PIN", "PIN", "PIN", "PIN", "PIN", "PIN", "PIN", "PIN", "PIN", "PIN"),
    "Password" to listOf("Password", "Nenosiri", "Mot de passe", "كلمة المرور", "Palavra-passe", "Contraseña", "密码", "密碼", "비밀번호", "パスワード"),
    "Current PIN" to listOf("Current PIN", "PIN ya sasa", "Code PIN actuel", "رمز PIN الحالي", "PIN atual", "PIN actual", "当前 PIN", "目前的 PIN", "현재 PIN", "現在のPIN"),
    "Current password" to listOf("Current password", "Nenosiri la sasa", "Mot de passe actuel", "كلمة المرور الحالية", "Palavra-passe atual", "Contraseña actual", "当前密码", "目前的密碼", "현재 비밀번호", "現在のパスワード"),
    "Incorrect PIN. Try again." to listOf("Incorrect PIN. Try again.", "PIN si sahihi. Jaribu tena.", "Code PIN incorrect. Réessayez.", "رمز PIN غير صحيح. حاول مرة أخرى.", "PIN incorreto. Tente novamente.", "PIN incorrecto. Inténtalo de nuevo.", "PIN 不正确，请重试。", "PIN 不正確，請再試一次。", "PIN이 올바르지 않습니다. 다시 시도하세요.", "PINが違います。もう一度お試しください。"),
    "Incorrect password. Try again." to listOf("Incorrect password. Try again.", "Nenosiri si sahihi. Jaribu tena.", "Mot de passe incorrect. Réessayez.", "كلمة المرور غير صحيحة. حاول مرة أخرى.", "Palavra-passe incorreta. Tente novamente.", "Contraseña incorrecta. Inténtalo de nuevo.", "密码不正确，请重试。", "密碼不正確，請再試一次。", "비밀번호가 올바르지 않습니다. 다시 시도하세요.", "パスワードが違います。もう一度お試しください。"),
    "Enter your private PIN to continue" to listOf("Enter your private PIN to continue", "Weka PIN yako binafsi ili kuendelea", "Saisissez votre code PIN privé pour continuer", "أدخل رمز PIN الخاص للمتابعة", "Introduza o seu PIN privado para continuar", "Introduce tu PIN privado para continuar", "输入私人 PIN 以继续", "輸入私人 PIN 以繼續", "계속하려면 개인 PIN을 입력하세요", "続行するにはプライベートPINを入力してください"),
    "Enter your App Lock password to continue" to listOf("Enter your App Lock password to continue", "Weka nenosiri la kufuli ya programu ili kuendelea", "Saisissez le mot de passe du verrouillage pour continuer", "أدخل كلمة مرور قفل التطبيق للمتابعة", "Introduza a palavra-passe do bloqueio para continuar", "Introduce la contraseña del bloqueo para continuar", "输入应用锁密码以继续", "輸入應用程式鎖密碼以繼續", "계속하려면 앱 잠금 비밀번호를 입력하세요", "続行するにはアプリロックのパスワードを入力してください"),
    "App Lock password" to listOf("App Lock password", "Nenosiri la kufuli ya programu", "Mot de passe du verrouillage", "كلمة مرور قفل التطبيق", "Palavra-passe do bloqueio", "Contraseña del bloqueo", "应用锁密码", "應用程式鎖密碼", "앱 잠금 비밀번호", "アプリロックのパスワード"),
    "Choose how you want to unlock HangOwler. This lock works independently of your phone's screen lock." to listOf("Choose how you want to unlock HangOwler. This lock works independently of your phone's screen lock.", "Chagua jinsi ya kufungua HangOwler. Kufuli hii inafanya kazi bila kutegemea kufuli ya simu yako.", "Choisissez comment déverrouiller HangOwler. Ce verrou fonctionne indépendamment de celui du téléphone.", "اختر طريقة فتح HangOwler. يعمل هذا القفل بشكل مستقل عن قفل شاشة هاتفك.", "Escolha como desbloquear o HangOwler. Este bloqueio funciona independentemente do bloqueio do telemóvel.", "Elige cómo desbloquear HangOwler. Este bloqueo funciona independientemente del bloqueo del teléfono.", "选择解锁 HangOwler 的方式。此应用锁独立于手机屏幕锁。", "選擇解鎖 HangOwler 的方式。此應用程式鎖獨立於手機螢幕鎖。", "HangOwler 잠금 해제 방법을 선택하세요. 이 잠금은 휴대전화 화면 잠금과 별도로 작동합니다.", "HangOwlerのロック解除方法を選択してください。端末の画面ロックとは独立して動作します。"),
    "New 6-digit PIN" to listOf("New 6-digit PIN", "PIN mpya ya tarakimu 6", "Nouveau code PIN à 6 chiffres", "رمز PIN جديد من 6 أرقام", "Novo PIN de 6 dígitos", "Nuevo PIN de 6 dígitos", "新的 6 位 PIN", "新的 6 位數 PIN", "새 6자리 PIN", "新しい6桁のPIN"),
    "Confirm PIN" to listOf("Confirm PIN", "Thibitisha PIN", "Confirmer le PIN", "تأكيد رمز PIN", "Confirmar PIN", "Confirmar PIN", "确认 PIN", "確認 PIN", "PIN 확인", "PINを確認"),
    "Create password (8–64 characters)" to listOf("Create password (8–64 characters)", "Tengeneza nenosiri (herufi 8–64)", "Créer un mot de passe (8 à 64 caractères)", "أنشئ كلمة مرور (8–64 حرفًا)", "Criar palavra-passe (8–64 caracteres)", "Crear contraseña (8–64 caracteres)", "创建密码（8–64 个字符）", "建立密碼（8–64 個字元）", "비밀번호 만들기(8~64자)", "パスワードを作成（8～64文字）"),
    "Confirm password" to listOf("Confirm password", "Thibitisha nenosiri", "Confirmer le mot de passe", "تأكيد كلمة المرور", "Confirmar palavra-passe", "Confirmar contraseña", "确认密码", "確認密碼", "비밀번호 확인", "パスワードを確認"),
    "Your credential is protected with a salted PBKDF2 hash on this device, not stored as readable text." to listOf("Your credential is protected with a salted PBKDF2 hash on this device, not stored as readable text.", "Kitambulisho chako kinalindwa kwa PBKDF2 hash yenye salt kwenye kifaa hiki; hakihifadhiwi kama maandishi yanayosomeka.", "Votre identifiant est protégé sur cet appareil par un hachage PBKDF2 salé, et non stocké en texte lisible.", "تتم حماية بياناتك بتجزئة PBKDF2 مع ملح على هذا الجهاز، ولا تُخزَّن كنص قابل للقراءة.", "A sua credencial é protegida neste dispositivo por um hash PBKDF2 com salt, não sendo guardada em texto legível.", "Tu credencial está protegida en este dispositivo con un hash PBKDF2 con salt; no se guarda como texto legible.", "你的凭据在此设备上通过带盐的 PBKDF2 哈希保护，不会以可读文本存储。", "你的憑證在此裝置上以加鹽 PBKDF2 雜湊保護，不會以可讀文字儲存。", "자격 증명은 이 기기에서 솔트를 적용한 PBKDF2 해시로 보호되며 읽을 수 있는 텍스트로 저장되지 않습니다.", "認証情報はこの端末でソルト付きPBKDF2ハッシュとして保護され、読めるテキストでは保存されません。"),
    "Your current App Lock credential is incorrect." to listOf("Your current App Lock credential is incorrect.", "Kitambulisho cha sasa cha kufuli ya programu si sahihi.", "Votre identifiant actuel de verrouillage est incorrect.", "بيانات قفل التطبيق الحالية غير صحيحة.", "A credencial atual do bloqueio está incorreta.", "La credencial actual del bloqueo es incorrecta.", "当前应用锁凭据不正确。", "目前的應用程式鎖憑證不正確。", "현재 앱 잠금 자격 증명이 올바르지 않습니다.", "現在のアプリロック認証情報が正しくありません。"),
    "Enter all 6 digits." to listOf("Enter all 6 digits.", "Weka tarakimu zote 6.", "Saisissez les 6 chiffres.", "أدخل الأرقام الستة كاملةً.", "Introduza os 6 dígitos.", "Introduce los 6 dígitos.", "请输入全部 6 位数字。", "請輸入全部 6 位數字。", "6자리 숫자를 모두 입력하세요.", "6桁すべてを入力してください。"),
    "The PINs do not match." to listOf("The PINs do not match.", "PIN hazifanani.", "Les codes PIN ne correspondent pas.", "رمزا PIN غير متطابقين.", "Os PIN não correspondem.", "Los PIN no coinciden.", "PIN 不匹配。", "PIN 不相符。", "PIN이 일치하지 않습니다.", "PINが一致しません。"),
    "The passwords do not match." to listOf("The passwords do not match.", "Manenosiri hayafanani.", "Les mots de passe ne correspondent pas.", "كلمتا المرور غير متطابقتين.", "As palavras-passe não correspondem.", "Las contraseñas no coinciden.", "密码不匹配。", "密碼不相符。", "비밀번호가 일치하지 않습니다.", "パスワードが一致しません。"),
    "Save lock" to listOf("Save lock", "Hifadhi kufuli", "Enregistrer le verrouillage", "حفظ القفل", "Guardar bloqueio", "Guardar bloqueo", "保存锁定设置", "儲存鎖定設定", "잠금 저장", "ロックを保存"),
    "Enter your current credential to turn off App Lock." to listOf("Enter your current credential to turn off App Lock.", "Weka kitambulisho chako cha sasa ili kuzima kufuli ya programu.", "Saisissez votre identifiant actuel pour désactiver le verrouillage.", "أدخل بياناتك الحالية لإيقاف قفل التطبيق.", "Introduza a credencial atual para desativar o bloqueio.", "Introduce tu credencial actual para desactivar el bloqueo.", "输入当前凭据以关闭应用锁。", "輸入目前的憑證以關閉應用程式鎖。", "앱 잠금을 끄려면 현재 자격 증명을 입력하세요.", "アプリロックをオフにするには現在の認証情報を入力してください。"),
    "Turn off" to listOf("Turn off", "Zima", "Désactiver", "إيقاف", "Desativar", "Desactivar", "关闭", "關閉", "끄기", "オフにする"),
    "On · HangOwler is protected" to listOf("On · HangOwler is protected", "Imewashwa · HangOwler inalindwa", "Activé · HangOwler est protégé", "مفعّل · HangOwler محمي", "Ativado · HangOwler está protegido", "Activado · HangOwler está protegido", "已开启 · HangOwler 受到保护", "已開啟 · HangOwler 受到保護", "켜짐 · HangOwler 보호 중", "オン · HangOwlerは保護されています"),
    "Off · Set up your app security" to listOf("Off · Set up your app security", "Imezimwa · Sanidi usalama wa programu", "Désactivé · Configurez la sécurité", "متوقف · إعداد أمان التطبيق", "Desativado · Configurar segurança", "Desactivado · Configura la seguridad", "已关闭 · 设置应用安全", "已關閉 · 設定應用程式安全", "꺼짐 · 앱 보안 설정", "オフ · アプリのセキュリティを設定"),
    "Your old HangOwler account is recognized. We sent an email verification link. Verify it, then sign in again to finish upgrading your account." to listOf("Your old HangOwler account is recognized. We sent an email verification link. Verify it, then sign in again to finish upgrading your account.", "Akaunti yako ya zamani ya HangOwler imetambuliwa. Tumekutumia kiungo cha kuthibitisha barua pepe. Thibitisha, kisha ingia tena ili kukamilisha uboreshaji wa akaunti.", "Votre ancien compte HangOwler est reconnu. Nous avons envoyé un lien de vérification. Vérifiez votre adresse e-mail, puis reconnectez-vous pour terminer la mise à niveau.", "تم التعرّف على حسابك القديم في HangOwler. أرسلنا رابط تحقق إلى بريدك الإلكتروني. تحقّق منه ثم سجّل الدخول مجددًا لإكمال ترقية الحساب.", "A sua conta antiga do HangOwler foi reconhecida. Enviámos um link de verificação. Verifique o e-mail e volte a iniciar sessão para concluir a atualização.", "Se ha reconocido tu antigua cuenta de HangOwler. Enviamos un enlace de verificación. Verifica tu correo y vuelve a iniciar sesión para completar la actualización.", "已识别您的旧 HangOwler 账户。我们已发送邮箱验证链接。请验证邮箱后重新登录以完成账户升级。", "已辨識您的舊 HangOwler 帳戶。我們已寄送電子郵件驗證連結。請驗證後重新登入以完成帳戶升級。", "기존 HangOwler 계정이 확인되었습니다. 이메일 인증 링크를 보냈습니다. 이메일을 인증한 다음 다시 로그인하여 계정 업그레이드를 완료하세요.", "以前のHangOwlerアカウントを確認しました。メール認証リンクを送信しました。認証後、再度ログインしてアカウントのアップグレードを完了してください。"),
    "Your account was recognized, but we couldn't send the verification email. Please try again." to listOf("Your account was recognized, but we couldn't send the verification email. Please try again.", "Akaunti yako imetambuliwa, lakini hatukuweza kutuma barua pepe ya uthibitisho. Tafadhali jaribu tena.", "Votre compte a été reconnu, mais nous n’avons pas pu envoyer l’e-mail de vérification. Veuillez réessayer.", "تم التعرّف على حسابك، لكن تعذّر إرسال رسالة التحقق. يُرجى المحاولة مرة أخرى.", "A sua conta foi reconhecida, mas não foi possível enviar o e-mail de verificação. Tente novamente.", "Se reconoció tu cuenta, pero no pudimos enviar el correo de verificación. Inténtalo de nuevo.", "已识别您的账户，但无法发送验证邮件。请重试。", "已辨識您的帳戶，但無法寄送驗證郵件。請再試一次。", "계정이 확인되었지만 인증 이메일을 보내지 못했습니다. 다시 시도해 주세요.", "アカウントを確認しましたが、認証メールを送信できませんでした。もう一度お試しください。"),
    "Your old account is recognized. We sent a password reset link so you can set a Firebase password, then verify your email and sign in again." to listOf("Your old account is recognized. We sent a password reset link so you can set a Firebase password, then verify your email and sign in again.", "Akaunti yako ya zamani imetambuliwa. Tumekutumia kiungo cha kuweka upya nenosiri ili uweke nenosiri la Firebase, kisha uthibitishe barua pepe na uingie tena.", "Votre ancien compte est reconnu. Nous avons envoyé un lien de réinitialisation pour définir un mot de passe Firebase, puis vérifier votre adresse e-mail et vous reconnecter.", "تم التعرّف على حسابك القديم. أرسلنا رابط إعادة تعيين كلمة المرور لتعيين كلمة مرور Firebase، ثم تحقّق من بريدك وسجّل الدخول مجددًا.", "A sua conta antiga foi reconhecida. Enviámos um link para redefinir a palavra-passe e definir uma palavra-passe Firebase; depois, verifique o e-mail e volte a iniciar sessão.", "Se reconoció tu antigua cuenta. Enviamos un enlace para restablecer la contraseña y crear una contraseña de Firebase; después verifica tu correo e inicia sesión de nuevo.", "已识别您的旧账户。我们已发送密码重置链接，请设置 Firebase 密码，然后验证邮箱并重新登录。", "已辨識您的舊帳戶。我們已寄送密碼重設連結，請設定 Firebase 密碼，再驗證電子郵件並重新登入。", "기존 계정이 확인되었습니다. Firebase 비밀번호를 설정할 수 있도록 재설정 링크를 보냈습니다. 이메일을 인증한 후 다시 로그인하세요.", "以前のアカウントを確認しました。Firebaseパスワードを設定するための再設定リンクを送信しました。メールを認証して再度ログインしてください。"),
    "Your old account is recognized, but we couldn't send a password reset email." to listOf("Your old account is recognized, but we couldn't send a password reset email.", "Akaunti yako ya zamani imetambuliwa, lakini hatukuweza kutuma barua pepe ya kuweka upya nenosiri.", "Votre ancien compte est reconnu, mais nous n’avons pas pu envoyer l’e-mail de réinitialisation du mot de passe.", "تم التعرّف على حسابك القديم، لكن تعذّر إرسال رسالة إعادة تعيين كلمة المرور.", "A sua conta antiga foi reconhecida, mas não foi possível enviar o e-mail de reposição da palavra-passe.", "Se reconoció tu antigua cuenta, pero no pudimos enviar el correo para restablecer la contraseña.", "已识别您的旧账户，但无法发送密码重置邮件。", "已辨識您的舊帳戶，但無法寄送密碼重設郵件。", "기존 계정이 확인되었지만 비밀번호 재설정 이메일을 보내지 못했습니다.", "以前のアカウントを確認しましたが、パスワード再設定メールを送信できませんでした。"),
    "Refresh conversations" to listOf("Refresh conversations", "Onyesha upya mazungumzo", "Actualiser les conversations", "تحديث المحادثات", "Atualizar conversas", "Actualizar conversaciones", "刷新对话", "重新整理對話", "대화 새로고침", "会話を更新"),
    "Contacts couldn’t load" to listOf("Contacts couldn’t load", "Anwani hazikuweza kupakiwa", "Impossible de charger les contacts", "تعذّر تحميل جهات الاتصال", "Não foi possível carregar os contactos", "No se pudieron cargar los contactos", "无法加载联系人", "無法載入聯絡人", "연락처를 불러올 수 없습니다", "連絡先を読み込めませんでした"),
    "Speaker" to listOf("Speaker", "Spika", "Haut-parleur", "مكبر الصوت", "Altifalante", "Altavoz", "扬声器", "揚聲器", "스피커", "スピーカー"),
    "Earpiece" to listOf("Earpiece", "Kipokea sauti", "Écouteur", "سماعة الأذن", "Auricular", "Auricular", "听筒", "聽筒", "수화기", "受話口"),
    "Speaker routing isn't available on this device." to listOf("Speaker routing isn't available on this device.", "Uelekezaji wa sauti kwenye spika haupatikani kwenye kifaa hiki.", "Le routage vers le haut-parleur n’est pas disponible sur cet appareil.", "توجيه الصوت إلى مكبر الصوت غير متاح على هذا الجهاز.", "O encaminhamento para o altifalante não está disponível neste dispositivo.", "El enrutamiento al altavoz no está disponible en este dispositivo.", "此设备不支持扬声器音频路由。", "此裝置不支援揚聲器音訊路由。", "이 기기에서는 스피커 오디오 라우팅을 사용할 수 없습니다.", "この端末ではスピーカーへの音声切り替えを利用できません。"),
    "H" to listOf("H", "H", "H", "H", "H", "H", "H", "H", "H", "H"),
    "Device sessions couldn't load." to listOf("Device sessions couldn't load.", "Vifaa vilivyoingia havikuweza kupakiwa.", "Impossible de charger les sessions des appareils.", "تعذّر تحميل جلسات الأجهزة.", "Não foi possível carregar as sessões dos dispositivos.", "No se pudieron cargar las sesiones de los dispositivos.", "无法加载设备登录记录。", "無法載入裝置登入記錄。", "기기 로그인 세션을 불러올 수 없습니다.", "デバイスのログインセッションを読み込めませんでした。")
)

private fun appTextCommonPart1(): Map<String, List<String>> = mapOf(
    "In-chat sound" to listOf("In-chat sound", "Sauti ndani ya mazungumzo", "Son dans la conversation", "صوت داخل المحادثة", "Som no chat", "Sonido en el chat", "聊天内声音", "聊天內音效", "채팅 내 소리", "チャット内サウンド"),
    "Play a sound for incoming chat messages" to listOf("Play a sound for incoming chat messages", "Cheza sauti ujumbe mpya unapoingia", "Jouer un son à la réception d’un message", "تشغيل صوت عند وصول رسائل الدردشة", "Reproduzir som ao receber mensagens", "Reproducir un sonido al recibir mensajes", "收到聊天消息时播放声音", "收到聊天訊息時播放音效", "새 채팅 메시지가 오면 소리 재생", "チャットメッセージ受信時に音を鳴らす"),
    "Only plays while a conversation is open." to listOf("Only plays while a conversation is open.", "Hucheza tu mazungumzo yanapokuwa wazi.", "Le son est joué uniquement lorsqu’une conversation est ouverte.", "يُشغّل فقط أثناء فتح محادثة.", "Só toca quando uma conversa está aberta.", "Solo suena mientras una conversación está abierta.", "仅在打开对话时播放。", "僅在開啟對話時播放。", "대화가 열려 있을 때만 재생됩니다.", "会話を開いている間だけ再生します。"),
    "Sound preview" to listOf("Sound preview", "Sikiliza sauti", "Aperçu du son", "معاينة الصوت", "Pré-visualizar som", "Vista previa del sonido", "声音试听", "音效預覽", "소리 미리 듣기", "サウンドを試聴"),
    "Device" to listOf("Device", "Kifaa", "Appareil", "الجهاز", "Dispositivo", "Dispositivo", "设备", "裝置", "기기", "デバイス"),
    "Review devices signed in to your HangOwler account." to listOf("Review devices signed in to your HangOwler account.", "Kagua vifaa vilivyoingia kwenye akaunti yako ya HangOwler.", "Consultez les appareils connectés à votre compte HangOwler.", "راجع الأجهزة التي سجّلت الدخول إلى حساب HangOwler الخاص بك.", "Veja os dispositivos com sessão iniciada na sua conta HangOwler.", "Revisa los dispositivos con sesión iniciada en tu cuenta de HangOwler.", "查看已登录 HangOwler 账户的设备。", "查看已登入 HangOwler 帳戶的裝置。", "HangOwler 계정에 로그인된 기기를 확인하세요.", "HangOwlerアカウントにログインしているデバイスを確認します。"),
    "Loading devices…" to listOf("Loading devices…", "Inapakia vifaa…", "Chargement des appareils…", "جارٍ تحميل الأجهزة…", "A carregar dispositivos…", "Cargando dispositivos…", "正在加载设备…", "正在載入裝置…", "기기 불러오는 중…", "デバイスを読み込み中…"),
    "No active device sessions were found. Sign in again on this device to register it." to listOf("No active device sessions were found. Sign in again on this device to register it.", "Hakuna vipindi vya vifaa vilivyo hai. Ingia tena kwenye kifaa hiki ili kukisajili.", "Aucune session active trouvée. Reconnectez-vous sur cet appareil pour l’enregistrer.", "لم يتم العثور على جلسات أجهزة نشطة. سجّل الدخول مجددًا على هذا الجهاز لتسجيله.", "Não foram encontradas sessões ativas. Inicie sessão novamente neste dispositivo para o registar.", "No se encontraron sesiones activas. Vuelve a iniciar sesión en este dispositivo para registrarlo.", "未找到有效设备登录记录。请在此设备重新登录以登记。", "找不到有效的裝置登入記錄。請在此裝置重新登入以登記。", "활성 기기 세션이 없습니다. 이 기기를 등록하려면 다시 로그인하세요.", "有効なデバイスセッションがありません。このデバイスを登録するには再度ログインしてください。"),
    "This device" to listOf("This device", "Kifaa hiki", "Cet appareil", "هذا الجهاز", "Este dispositivo", "Este dispositivo", "此设备", "此裝置", "이 기기", "このデバイス"),
    "Couldn't sign out this device." to listOf("Couldn't sign out this device.", "Imeshindikana kutoa kifaa hiki kwenye akaunti.", "Impossible de déconnecter cet appareil.", "تعذّر تسجيل الخروج من هذا الجهاز.", "Não foi possível terminar sessão neste dispositivo.", "No se pudo cerrar la sesión de este dispositivo.", "无法退出此设备。", "無法登出此裝置。", "이 기기에서 로그아웃할 수 없습니다.", "このデバイスからログアウトできませんでした。"),
    "Incoming call" to listOf("Incoming call", "Simu inayoingia", "Appel entrant", "مكالمة واردة", "Chamada recebida", "Llamada entrante", "来电", "來電", "수신 전화", "着信"),
    "Call in progress" to listOf("Call in progress", "Simu inaendelea", "Appel en cours", "المكالمة جارية", "Chamada em curso", "Llamada en curso", "通话进行中", "通話進行中", "통화 중", "通話中"),
    "Remove my reaction" to listOf("Remove my reaction", "Ondoa mwitikio wangu", "Supprimer ma réaction", "إزالة تفاعلي", "Remover a minha reação", "Quitar mi reacción", "删除我的回应", "移除我的表情回應", "내 반응 삭제", "自分のリアクションを削除"),
    "Current setting:" to listOf("Current setting:", "Mpangilio wa sasa:", "Paramètre actuel :", "الإعداد الحالي:", "Definição atual:", "Configuración actual:", "当前设置：", "目前設定：", "현재 설정:", "現在の設定："),
    "Tap to open call controls" to listOf("Tap to open call controls", "Gusa kufungua vidhibiti vya simu", "Touchez pour ouvrir les commandes d’appel", "اضغط لفتح عناصر التحكم بالمكالمة", "Toque para abrir os controlos da chamada", "Toca para abrir los controles de llamada", "点按以打开通话控制", "點選以開啟通話控制", "눌러 통화 제어 열기", "タップして通話コントロールを開く"),
    "Something went wrong. Please try again." to listOf("Something went wrong. Please try again.", "Hitilafu imetokea. Tafadhali jaribu tena.", "Une erreur s’est produite. Veuillez réessayer.", "حدث خطأ ما. يُرجى المحاولة مرة أخرى.", "Ocorreu um erro. Tente novamente.", "Algo salió mal. Inténtalo de nuevo.", "发生错误，请重试。", "發生錯誤，請再試一次。", "문제가 발생했습니다. 다시 시도해 주세요.", "問題が発生しました。もう一度お試しください。"),
    "We couldn't check your email verification status. Please try again." to listOf("We couldn't check your email verification status. Please try again.", "Hatukuweza kuangalia hali ya uthibitishaji wa barua pepe yako. Tafadhali jaribu tena.", "Nous n’avons pas pu vérifier l’état de validation de votre adresse e-mail. Veuillez réessayer.", "تعذّر علينا التحقق من حالة تأكيد بريدك الإلكتروني. يُرجى المحاولة مرة أخرى.", "Não foi possível verificar o estado de confirmação do teu e-mail. Tenta novamente.", "No pudimos comprobar el estado de verificación de tu correo. Inténtalo de nuevo.", "无法检查你的电子邮件验证状态。请重试。", "無法確認你的電子郵件驗證狀態。請再試一次。", "이메일 인증 상태를 확인할 수 없습니다. 다시 시도해 주세요.", "メールアドレスの確認状態を確認できませんでした。もう一度お試しください。"),
    "HangOwler" to listOf("HangOwler", "HangOwler", "HangOwler", "HangOwler", "HangOwler", "HangOwler", "HangOwler", "HangOwler", "HangOwler", "HangOwler"),
    "OPEN" to listOf("OPEN", "FUNGUA", "OUVRIR", "فتح", "ABRIR", "ABRIR", "打开", "開啟", "열기", "開く"),
    "Archived" to listOf("Archived", "Yaliyohifadhiwa", "Archivées", "المؤرشفة", "Arquivadas", "Archivados", "已归档", "已封存", "보관됨", "アーカイブ"),
    "Favorites" to listOf("Favorites", "Vipendwa", "Favoris", "المفضلة", "Favoritos", "Favoritos", "收藏", "收藏", "즐겨찾기", "お気に入り"),
    "Folder" to listOf("Folder", "Folda", "Dossier", "مجلد", "Pasta", "Carpeta", "文件夹", "資料夾", "폴더", "フォルダー"),
    "Chat folder" to listOf("Chat folder", "Folda la mazungumzo", "Dossier de discussion", "مجلد المحادثة", "Pasta de conversa", "Carpeta de chat", "聊天文件夹", "聊天資料夾", "채팅 폴더", "チャットフォルダー"),
    "Folder name" to listOf("Folder name", "Jina la folda", "Nom du dossier", "اسم المجلد", "Nome da pasta", "Nombre de carpeta", "文件夹名称", "資料夾名稱", "폴더 이름", "フォルダー名"),
    "All folders" to listOf("All folders", "Folda zote", "Tous les dossiers", "كل المجلدات", "Todas as pastas", "Todas las carpetas", "所有文件夹", "所有資料夾", "모든 폴더", "すべてのフォルダー"),
    "Remove folder" to listOf("Remove folder", "Ondoa folda", "Supprimer le dossier", "إزالة المجلد", "Remover pasta", "Quitar carpeta", "移除文件夹", "移除資料夾", "폴더 삭제", "フォルダーを削除"),
    "Save" to listOf("Save", "Hifadhi", "Enregistrer", "حفظ", "Guardar", "Guardar", "保存", "儲存", "저장", "保存"),
    "e.g. Work, Family" to listOf("e.g. Work, Family", "mf. Kazi, Familia", "ex. Travail, Famille", "مثلاً العمل، العائلة", "ex. Trabalho, Família", "ej. Trabajo, Familia", "例如：工作、家庭", "例如：工作、家庭", "예: 직장, 가족", "例：仕事、家族"),
    "ARCHIVED" to listOf("ARCHIVED", "YALIYOHIFADHIWA", "ARCHIVÉES", "المؤرشفة", "ARQUIVADAS", "ARCHIVADOS", "已归档", "已封存", "보관됨", "アーカイブ"),
    "Back to chats" to listOf("Back to chats", "Rudi kwenye mazungumzo", "Retour aux discussions", "العودة إلى المحادثات", "Voltar às conversas", "Volver a chats", "返回聊天", "返回聊天", "채팅으로 돌아가기", "チャットに戻る"),
    "Archive" to listOf("Archive", "Hifadhi", "Archiver", "أرشفة", "Arquivar", "Archivar", "归档", "封存", "보관", "アーカイブする"),
    "Unarchive" to listOf("Unarchive", "Ondoa kwenye yaliyohifadhiwa", "Désarchiver", "إلغاء الأرشفة", "Desarquivar", "Desarchivar", "取消归档", "取消封存", "보관 해제", "アーカイブ解除"),
    "No archived chats" to listOf("No archived chats", "Hakuna mazungumzo yaliyohifadhiwa", "Aucune discussion archivée", "لا توجد محادثات مؤرشفة", "Não há conversas arquivadas", "No hay chats archivados", "没有已归档聊天", "沒有已封存聊天", "보관된 채팅이 없습니다", "アーカイブされたチャットはありません"),
    "Archived conversations will appear here." to listOf("Archived conversations will appear here.", "Mazungumzo yaliyohifadhiwa yataonekana hapa.", "Les discussions archivées apparaîtront ici.", "ستظهر المحادثات المؤرشفة هنا.", "As conversas arquivadas aparecerão aqui.", "Los chats archivados aparecerán aquí.", "已归档的聊天会显示在这里。", "已封存的聊天會顯示在這裡。", "보관된 대화가 여기에 표시됩니다.", "アーカイブした会話がここに表示されます。"),
    "RECENT" to listOf("RECENT", "HIVI KARIBUNI", "RÉCENT", "الأخيرة", "RECENTES", "RECIENTES", "最近", "最近", "최근", "最近")
)

private fun appTextCommonPart2(): Map<String, List<String>> = mapOf(
    "GROUP" to listOf("GROUP", "KUNDI", "GROUPE", "مجموعة", "GRUPO", "GRUPO", "群组", "群組", "그룹", "グループ"),
    "participants" to listOf("participants", "washiriki", "participants", "مشاركون", "participantes", "participantes", "位参与者", "位參與者", "명 참여자", "人の参加者"),
    "Stay close. Hang together." to listOf("Stay close. Hang together.", "Kaa karibu. Shikamaneni.", "Restez proches. Restez unis.", "ابقوا قريبين. ابقوا معًا.", "Fiquem perto. Fiquem juntos.", "Manténganse cerca. Manténganse unidos.", "保持亲近，彼此相伴。", "保持親近，彼此相伴。", "가까이 함께하세요.", "近くでつながろう。"),
    "Discover channels" to listOf("Discover channels", "Gundua chaneli", "Découvrir les chaînes", "اكتشف القنوات", "Descobrir canais", "Descubrir canales", "发现频道", "探索頻道", "채널 둘러보기", "チャンネルを探す"),
    "Follow public channels or create your own." to listOf("Follow public channels or create your own.", "Fuata chaneli za umma au unda yako.", "Suivez des chaînes publiques ou créez la vôtre.", "تابع القنوات العامة أو أنشئ قناتك.", "Segue canais públicos ou cria o teu.", "Sigue canales públicos o crea el tuyo.", "关注公开频道，或创建自己的频道。", "追蹤公開頻道，或建立自己的頻道。", "공개 채널을 팔로우하거나 직접 만드세요.", "公開チャンネルをフォローするか、自分のチャンネルを作成しましょう。"),
    "Create" to listOf("Create", "Unda", "Créer", "إنشاء", "Criar", "Crear", "创建", "建立", "만들기", "作成"),
    "Back to channels" to listOf("Back to channels", "Rudi kwenye chaneli", "Retour aux chaînes", "العودة إلى القنوات", "Voltar aos canais", "Volver a los canales", "返回频道", "返回頻道", "채널로 돌아가기", "チャンネルに戻る"),
    "Leave" to listOf("Leave", "Ondoka", "Quitter", "مغادرة", "Sair", "Salir", "退出", "離開", "나가기", "退出"),
    "Invite by username" to listOf("Invite by username", "Alika kwa jina la mtumiaji", "Inviter par nom d’utilisateur", "دعوة باسم المستخدم", "Convidar por nome de utilizador", "Invitar por nombre de usuario", "通过用户名邀请", "透過使用者名稱邀請", "사용자 이름으로 초대", "ユーザー名で招待"),
    "Invite" to listOf("Invite", "Alika", "Inviter", "دعوة", "Convidar", "Invitar", "邀请", "邀請", "초대", "招待"),
    "Write a channel post" to listOf("Write a channel post", "Andika chapisho la chaneli", "Rédiger une publication", "اكتب منشورًا للقناة", "Escrever uma publicação no canal", "Escribir una publicación del canal", "撰写频道帖子", "撰寫頻道貼文", "채널 게시물 작성", "チャンネル投稿を書く"),
    "Recent posts" to listOf("Recent posts", "Machapisho ya hivi karibuni", "Publications récentes", "المنشورات الأخيرة", "Publicações recentes", "Publicaciones recientes", "最近的帖子", "近期貼文", "최근 게시물", "最近の投稿"),
    "Create a channel" to listOf("Create a channel", "Unda chaneli", "Créer une chaîne", "إنشاء قناة", "Criar um canal", "Crear un canal", "创建频道", "建立頻道", "채널 만들기", "チャンネルを作成"),
    "Channel name" to listOf("Channel name", "Jina la chaneli", "Nom de la chaîne", "اسم القناة", "Nome do canal", "Nombre del canal", "频道名称", "頻道名稱", "채널 이름", "チャンネル名"),
    "Channel username" to listOf("Channel username", "Jina la mtumiaji la chaneli", "Nom d’utilisateur de la chaîne", "اسم مستخدم القناة", "Nome de utilizador do canal", "Nombre de usuario del canal", "频道用户名", "頻道使用者名稱", "채널 사용자 이름", "チャンネルのユーザー名"),
    "Description" to listOf("Description", "Maelezo", "Description", "الوصف", "Descrição", "Descripción", "简介", "簡介", "설명", "説明"),
    "Public channel" to listOf("Public channel", "Chaneli ya umma", "Chaîne publique", "قناة عامة", "Canal público", "Canal público", "公开频道", "公開頻道", "공개 채널", "公開チャンネル"),
    "Cancel" to listOf("Cancel", "Ghairi", "Annuler", "إلغاء", "Cancelar", "Cancelar", "取消", "取消", "취소", "キャンセル"),
    "Your call space" to listOf("Your call space", "Eneo lako la simu", "Votre espace d’appels", "مساحة مكالماتك", "O teu espaço de chamadas", "Tu espacio de llamadas", "你的通话空间", "你的通話空間", "통화 공간", "通話スペース"),
    "Video" to listOf("Video", "Video", "Vidéo", "فيديو", "Vídeo", "Vídeo", "视频", "視訊", "영상", "ビデオ"),
    "Answer" to listOf("Answer", "Jibu", "Répondre", "رد", "Atender", "Contestar", "接听", "接聽", "받기", "応答"),
    "Decline" to listOf("Decline", "Kataa", "Refuser", "رفض", "Recusar", "Rechazar", "拒接", "拒接", "거절", "拒否"),
    "Flip" to listOf("Flip", "Geuza", "Retourner", "تبديل", "Inverter", "Girar", "切换", "切換", "전환", "切り替え"),
    "End call" to listOf("End call", "Kata simu", "Terminer l’appel", "إنهاء المكالمة", "Terminar chamada", "Finalizar llamada", "结束通话", "結束通話", "통화 종료", "通話を終了"),
    "Dismiss" to listOf("Dismiss", "Ondoa", "Fermer", "إغلاق", "Dispensar", "Descartar", "关闭", "關閉", "닫기", "閉じる"),
    "No active calls" to listOf("No active calls", "Hakuna simu zinazoendelea", "Aucun appel actif", "لا توجد مكالمات نشطة", "Sem chamadas ativas", "No hay llamadas activas", "没有正在进行的通话", "沒有進行中的通話", "진행 중인 통화 없음", "通話中ではありません"),
    "Call history" to listOf("Call history", "Historia ya simu", "Historique des appels", "سجل المكالمات", "Histórico de chamadas", "Historial de llamadas", "通话记录", "通話紀錄", "통화 기록", "通話履歴"),
    "Email address" to listOf("Email address", "Anwani ya barua pepe", "Adresse e-mail", "عنوان البريد الإلكتروني", "Endereço de e-mail", "Correo electrónico", "电子邮件地址", "電子郵件地址", "이메일 주소", "メールアドレス"),
    "Email or username" to listOf("Email or username", "Barua pepe au jina la mtumiaji", "E-mail ou nom d’utilisateur", "البريد الإلكتروني أو اسم المستخدم", "E-mail ou nome de utilizador", "Correo o nombre de usuario", "邮箱或用户名", "電子郵件或使用者名稱", "이메일 또는 사용자 이름", "メールアドレスまたはユーザー名"),
    "Enter your email address or old username." to listOf("Enter your email address or old username.", "Weka barua pepe au jina lako la zamani.", "Saisissez votre e-mail ou votre ancien nom d’utilisateur.", "أدخل بريدك الإلكتروني أو اسم المستخدم القديم.", "Introduza o e-mail ou o nome de utilizador antigo.", "Introduce tu correo o nombre de usuario anterior.", "请输入电子邮件或旧用户名。", "請輸入電子郵件或舊使用者名稱。", "이메일 또는 이전 사용자 이름을 입력하세요.", "メールアドレスまたは以前のユーザー名を入力してください。"),
    "Password" to listOf("Password", "Nenosiri", "Mot de passe", "كلمة المرور", "Palavra-passe", "Contraseña", "密码", "密碼", "비밀번호", "パスワード"),
    "Forgot password?" to listOf("Forgot password?", "Umesahau nenosiri?", "Mot de passe oublié ?", "هل نسيت كلمة المرور؟", "Esqueceste a palavra-passe?", "¿Olvidaste tu contraseña?", "忘记密码？", "忘記密碼？", "비밀번호를 잊으셨나요?", "パスワードをお忘れですか？"),
    "Continue with Google" to listOf("Continue with Google", "Endelea na Google", "Continuer avec Google", "المتابعة باستخدام Google", "Continuar com o Google", "Continuar con Google", "使用 Google 继续", "使用 Google 繼續", "Google로 계속하기", "Google で続行"),
    "Or use email" to listOf("Or use email", "Au tumia barua pepe", "Ou utiliser l’e-mail", "أو استخدم البريد الإلكتروني", "Ou usar e-mail", "O usa tu correo", "或使用邮箱", "或使用電子郵件", "또는 이메일 사용", "またはメールを使用"),
    "Google sign-in isn’t available on this device. Update Google Play services or add a Google account, then try again." to listOf("Google sign-in isn’t available on this device. Update Google Play services or add a Google account, then try again.", "Kuingia kwa Google hakupatikani kwenye kifaa hiki. Sasisha Huduma za Google Play au ongeza akaunti ya Google, kisha jaribu tena.", "La connexion Google n’est pas disponible sur cet appareil. Mettez à jour les services Google Play ou ajoutez un compte Google, puis réessayez.", "تسجيل الدخول عبر Google غير متاح على هذا الجهاز. حدّث خدمات Google Play أو أضف حساب Google ثم حاول مرة أخرى.", "O início de sessão com o Google não está disponível neste dispositivo. Atualize os serviços do Google Play ou adicione uma conta Google e tente novamente.", "El inicio de sesión con Google no está disponible en este dispositivo. Actualiza los servicios de Google Play o añade una cuenta de Google e inténtalo de nuevo.", "此设备无法使用 Google 登录。请更新 Google Play 服务或添加 Google 账号后重试。", "此裝置無法使用 Google 登入。請更新 Google Play 服務或新增 Google 帳戶後再試。", "이 기기에서는 Google 로그인을 사용할 수 없습니다. Google Play 서비스를 업데이트하거나 Google 계정을 추가한 뒤 다시 시도하세요.", "このデバイスでは Google ログインを利用できません。Google Play 開発者サービスを更新するか Google アカウントを追加して、もう一度お試しください。")
)

private fun appTextCommonPart3(): Map<String, List<String>> = mapOf(
    "Google sign-in could not be completed. Try again." to listOf("Google sign-in could not be completed. Try again.", "Kuingia kwa Google hakukukamilika. Jaribu tena.", "Impossible de terminer la connexion Google. Réessayez.", "تعذّر إكمال تسجيل الدخول عبر Google. حاول مرة أخرى.", "Não foi possível concluir o início de sessão com o Google. Tente novamente.", "No se pudo completar el inicio de sesión con Google. Inténtalo de nuevo.", "无法完成 Google 登录。请重试。", "無法完成 Google 登入。請再試一次。", "Google 로그인을 완료하지 못했습니다. 다시 시도하세요.", "Google ログインを完了できませんでした。もう一度お試しください。"),
    "Try again" to listOf("Try again", "Jaribu tena", "Réessayer", "حاول مرة أخرى", "Tentar novamente", "Intentar de nuevo", "重试", "再試一次", "다시 시도", "もう一度試す"),
    "Show last seen" to listOf("Show last seen", "Onyesha mara ya mwisho kuonekana", "Afficher la dernière connexion", "إظهار آخر ظهور", "Mostrar última vez online", "Mostrar última conexión", "显示最后上线时间", "顯示最後上線時間", "최근 접속 표시", "最終ログインを表示"),
    "Saving…" to listOf("Saving…", "Inahifadhi…", "Enregistrement…", "جارٍ الحفظ…", "A guardar…", "Guardando…", "正在保存…", "正在儲存…", "저장 중…", "保存中…"),
    "Loading blocked users…" to listOf("Loading blocked users…", "Inapakia watumiaji waliozuiwa…", "Chargement des utilisateurs bloqués…", "جارٍ تحميل المستخدمين المحظورين…", "A carregar utilizadores bloqueados…", "Cargando usuarios bloqueados…", "正在加载已屏蔽用户…", "正在載入已封鎖的使用者…", "차단된 사용자 불러오는 중…", "ブロックしたユーザーを読み込み中…"),
    "You haven't blocked anyone." to listOf("You haven't blocked anyone.", "Hujamzuia mtu yeyote.", "Vous n’avez bloqué personne.", "لم تحظر أي شخص.", "Não bloqueaste ninguém.", "No has bloqueado a nadie.", "你还没有屏蔽任何人。", "你尚未封鎖任何人。", "차단한 사용자가 없습니다.", "ブロックしたユーザーはいません。"),
    "Unblock" to listOf("Unblock", "Ondoa zuio", "Débloquer", "إلغاء الحظر", "Desbloquear", "Desbloquear", "取消屏蔽", "解除封鎖", "차단 해제", "ブロック解除"),
    "Updating…" to listOf("Updating…", "Inasasisha…", "Mise à jour…", "جارٍ التحديث…", "A atualizar…", "Actualizando…", "正在更新…", "正在更新…", "업데이트 중…", "更新中…"),
    "Display name" to listOf("Display name", "Jina la kuonyesha", "Nom affiché", "اسم العرض", "Nome de apresentação", "Nombre visible", "显示名称", "顯示名稱", "표시 이름", "表示名"),
    "About you" to listOf("About you", "Kuhusu wewe", "À propos de vous", "نبذة عنك", "Sobre ti", "Sobre ti", "关于你", "關於你", "내 소개", "あなたについて"),
    "Presence" to listOf("Presence", "Hali ya mtandaoni", "Présence", "الحالة", "Presença", "Presencia", "在线状态", "在線狀態", "접속 상태", "オンライン状態"),
    "Back" to listOf("Back", "Rudi", "Retour", "رجوع", "Voltar", "Volver", "返回", "返回", "뒤로", "戻る"),
    "Refresh messages" to listOf("Refresh messages", "Onyesha upya ujumbe", "Actualiser les messages", "تحديث الرسائل", "Atualizar mensagens", "Actualizar mensajes", "刷新消息", "重新整理訊息", "메시지 새로고침", "メッセージを更新"),
    "Mark as read" to listOf("Mark as read", "Weka kuwa imesomwa", "Marquer comme lu", "تحديد كمقروء", "Marcar como lida", "Marcar como leído", "标记为已读", "標記為已讀", "읽음으로 표시", "既読にする"),
    "Clear read status" to listOf("Clear read status", "Ondoa hali ya kusomwa", "Effacer le statut de lecture", "مسح حالة القراءة", "Limpar estado de leitura", "Borrar estado de lectura", "清除已读状态", "清除已讀狀態", "읽음 상태 지우기", "既読状態を解除"),
    "Retry" to listOf("Retry", "Jaribu tena", "Réessayer", "إعادة المحاولة", "Tentar novamente", "Reintentar", "重试", "重試", "다시 시도", "再試行"),
    "Copy text" to listOf("Copy text", "Nakili maandishi", "Copier le texte", "نسخ النص", "Copiar texto", "Copiar texto", "复制文本", "複製文字", "텍스트 복사", "テキストをコピー"),
    "Share message" to listOf("Share message", "Shiriki ujumbe", "Partager le message", "مشاركة الرسالة", "Partilhar mensagem", "Compartir mensaje", "分享消息", "分享訊息", "메시지 공유", "メッセージを共有"),
    "Mute for 8 hours" to listOf("Mute for 8 hours", "Zima arifa kwa saa 8", "Mettre en sourdine pendant 8 heures", "كتم الإشعارات لمدة 8 ساعات", "Silenciar por 8 horas", "Silenciar durante 8 horas", "静音 8 小时", "靜音 8 小時", "8시간 동안 알림 끄기", "8時間ミュート"),
    "Schedule" to listOf("Schedule", "Panga muda", "Programmer", "جدولة", "Agendar", "Programar", "定时发送", "預約傳送", "예약", "送信予約"),
    "Scheduled messages" to listOf("Scheduled messages", "Ujumbe uliopangwa", "Messages programmés", "الرسائل المجدولة", "Mensagens agendadas", "Mensajes programados", "定时消息", "預約訊息", "예약 메시지", "予約メッセージ"),
    "Schedule message" to listOf("Schedule message", "Panga ujumbe", "Programmer le message", "جدولة الرسالة", "Agendar mensagem", "Programar mensaje", "定时发送消息", "預約傳送訊息", "메시지 예약", "メッセージを予約"),
    "Date and time" to listOf("Date and time", "Tarehe na muda", "Date et heure", "التاريخ والوقت", "Data e hora", "Fecha y hora", "日期和时间", "日期和時間", "날짜 및 시간", "日時"),
    "No scheduled messages" to listOf("No scheduled messages", "Hakuna ujumbe uliopangwa", "Aucun message programmé", "لا توجد رسائل مجدولة", "Não há mensagens agendadas", "No hay mensajes programados", "没有定时消息", "沒有預約訊息", "예약된 메시지가 없습니다", "予約されたメッセージはありません"),
    "Cancel scheduled message" to listOf("Cancel scheduled message", "Ghairi ujumbe uliopangwa", "Annuler le message programmé", "إلغاء الرسالة المجدولة", "Cancelar mensagem agendada", "Cancelar mensaje programado", "取消定时消息", "取消預約訊息", "예약 메시지 취소", "予約メッセージをキャンセル"),
    "Message scheduled." to listOf("Message scheduled.", "Ujumbe umepangwa.", "Message programmé.", "تمت جدولة الرسالة.", "Mensagem agendada.", "Mensaje programado.", "消息已安排。", "訊息已預約。", "메시지가 예약되었습니다.", "メッセージを予約しました。"),
    "Choose a local date and time. Scheduled messages are sent when HangOwler's server reaches that time." to listOf("Choose a local date and time. Scheduled messages are sent when HangOwler's server reaches that time.", "Chagua tarehe na muda wa eneo lako. Ujumbe utatumwa seva ya HangOwler itakapofikia muda huo.", "Choisissez une date et une heure locales. Le message sera envoyé lorsque le serveur HangOwler atteindra cette heure.", "اختر التاريخ والوقت المحليين. ستُرسل الرسالة عندما يصل خادم HangOwler إلى ذلك الوقت.", "Escolha uma data e hora locais. A mensagem será enviada quando o servidor HangOwler atingir esse horário.", "Elige una fecha y hora local. El servidor de HangOwler enviará el mensaje cuando llegue ese momento.", "选择本地日期和时间。HangOwler 服务器到达该时间时将发送消息。", "選擇當地日期和時間。HangOwler 伺服器到達該時間時將傳送訊息。", "현지 날짜와 시간을 선택하세요. HangOwler 서버가 해당 시간에 도달하면 메시지가 전송됩니다.", "現地の日付と時刻を選択してください。HangOwler サーバーがその時刻になるとメッセージが送信されます。"),
    "Enter date and time as YYYY-MM-DD HH:MM." to listOf("Enter date and time as YYYY-MM-DD HH:MM.", "Weka tarehe na muda kama YYYY-MM-DD HH:MM.", "Saisissez la date et l'heure au format YYYY-MM-DD HH:MM.", "أدخل التاريخ والوقت بالتنسيق YYYY-MM-DD HH:MM.", "Insira a data e hora como YYYY-MM-DD HH:MM.", "Introduce la fecha y hora como YYYY-MM-DD HH:MM.", "请按 YYYY-MM-DD HH:MM 输入日期和时间。", "請以 YYYY-MM-DD HH:MM 輸入日期和時間。", "날짜와 시간을 YYYY-MM-DD HH:MM 형식으로 입력하세요.", "日付と時刻を YYYY-MM-DD HH:MM 形式で入力してください。"),
    "Choose a time at least one minute from now and within 30 days." to listOf("Choose a time at least one minute from now and within 30 days.", "Chagua muda wa angalau dakika moja kutoka sasa na ndani ya siku 30.", "Choisissez une heure située au moins une minute dans le futur et dans les 30 jours.", "اختر وقتًا بعد دقيقة واحدة على الأقل وخلال 30 يومًا.", "Escolha um horário pelo menos um minuto à frente e dentro de 30 dias.", "Elige una hora al menos un minuto después y dentro de 30 días.", "请选择至少一分钟后且在 30 天内的时间。", "請選擇至少一分鐘後且在 30 天內的時間。", "현재로부터 최소 1분 후, 30일 이내의 시간을 선택하세요.", "現在から1分以上先で、30日以内の時刻を選択してください。"),
    "Scheduling…" to listOf("Scheduling…", "Inapanga…", "Programmation…", "جارٍ الجدولة…", "A agendar…", "Programando…", "正在安排…", "正在預約…", "예약 중…", "予約中…"),
    "Polls and quizzes" to listOf("Polls and quizzes", "Kura na maswali", "Sondages et quiz", "استطلاعات واختبارات", "Enquetes e quizzes", "Encuestas y cuestionarios", "投票和测验", "投票與測驗", "투표 및 퀴즈", "投票とクイズ"),
    "Create poll or quiz" to listOf("Create poll or quiz", "Tengeneza kura au chemsha bongo", "Créer un sondage ou un quiz", "إنشاء استطلاع أو اختبار", "Criar enquete ou quiz", "Crear encuesta o cuestionario", "创建投票或测验", "建立投票或測驗", "투표 또는 퀴즈 만들기", "投票またはクイズを作成"),
    "No polls yet" to listOf("No polls yet", "Bado hakuna kura", "Aucun sondage", "لا توجد استطلاعات بعد", "Ainda não há enquetes", "Aún no hay encuestas", "暂无投票", "尚無投票", "아직 투표가 없습니다", "まだ投票はありません"),
    "Question" to listOf("Question", "Swali", "Question", "السؤال", "Pergunta", "Pregunta", "问题", "問題", "질문", "質問"),
    "Option" to listOf("Option", "Chaguo", "Option", "الخيار", "Opção", "Opción", "选项", "選項", "옵션", "選択肢")
)

private fun appTextCommonPart4(): Map<String, List<String>> = mapOf(
    "Add option" to listOf("Add option", "Ongeza chaguo", "Ajouter une option", "إضافة خيار", "Adicionar opção", "Añadir opción", "添加选项", "新增選項", "옵션 추가", "選択肢を追加"),
    "Remove option" to listOf("Remove option", "Ondoa chaguo", "Supprimer l’option", "إزالة الخيار", "Remover opção", "Quitar opción", "移除选项", "移除選項", "옵션 삭제", "選択肢を削除"),
    "Make this a quiz" to listOf("Make this a quiz", "Fanya hili kuwa chemsha bongo", "Transformer en quiz", "اجعل هذا اختبارًا", "Transformar em quiz", "Convertir en cuestionario", "设为测验", "設為測驗", "퀴즈로 만들기", "クイズにする"),
    "Correct answer" to listOf("Correct answer", "Jibu sahihi", "Bonne réponse", "الإجابة الصحيحة", "Resposta correta", "Respuesta correcta", "正确答案", "正確答案", "정답", "正解"),
    "Set as correct" to listOf("Set as correct", "Weka kuwa sahihi", "Définir comme correcte", "تعيين كإجابة صحيحة", "Definir como correta", "Marcar como correcta", "设为正确答案", "設為正確答案", "정답으로 설정", "正解に設定"),
    "Explanation (optional)" to listOf("Explanation (optional)", "Maelezo (si lazima)", "Explication (facultatif)", "التوضيح (اختياري)", "Explicação (opcional)", "Explicación (opcional)", "说明（可选）", "說明（選填）", "설명(선택)", "説明（任意）"),
    "Tap an option to vote" to listOf("Tap an option to vote", "Gusa chaguo kupiga kura", "Touchez une option pour voter", "اضغط على خيار للتصويت", "Toque numa opção para votar", "Toca una opción para votar", "点击选项投票", "點選選項投票", "옵션을 눌러 투표하세요", "選択肢をタップして投票"),
    "Total votes" to listOf("Total votes", "Jumla ya kura", "Total des votes", "إجمالي الأصوات", "Total de votos", "Total de votos", "总票数", "總票數", "총 투표 수", "総投票数"),
    "POLL" to listOf("POLL", "KURA", "SONDAGE", "استطلاع", "ENQUETE", "ENCUESTA", "投票", "投票", "투표", "投票"),
    "QUIZ" to listOf("QUIZ", "MASWALI", "QUIZ", "اختبار", "QUIZ", "CUESTIONARIO", "测验", "測驗", "퀴즈", "クイズ"),
    "Enter a question." to listOf("Enter a question.", "Weka swali.", "Saisissez une question.", "أدخل سؤالاً.", "Insira uma pergunta.", "Introduce una pregunta.", "请输入问题。", "請輸入問題。", "질문을 입력하세요.", "質問を入力してください。"),
    "Add unique, non-empty options." to listOf("Add unique, non-empty options.", "Ongeza machaguo ya kipekee yasiyo tupu.", "Ajoutez des options uniques et non vides.", "أضف خيارات فريدة وغير فارغة.", "Adicione opções únicas e não vazias.", "Añade opciones únicas y no vacías.", "添加不重复且非空的选项。", "新增不重複且非空的選項。", "중복되지 않고 비어 있지 않은 옵션을 추가하세요.", "重複しない空欄でない選択肢を追加してください。"),
    "Choose the correct quiz answer." to listOf("Choose the correct quiz answer.", "Chagua jibu sahihi la chemsha bongo.", "Choisissez la bonne réponse du quiz.", "اختر إجابة الاختبار الصحيحة.", "Escolha a resposta correta do quiz.", "Elige la respuesta correcta.", "请选择测验的正确答案。", "請選擇測驗的正確答案。", "퀴즈의 정답을 선택하세요.", "クイズの正解を選択してください。"),
    "Forward" to listOf("Forward", "Sambaza", "Transférer", "إعادة توجيه", "Reencaminhar", "Reenviar", "转发", "轉發", "전달", "転送"),
    "Forward message" to listOf("Forward message", "Sambaza ujumbe", "Transférer le message", "إعادة توجيه الرسالة", "Reencaminhar mensagem", "Reenviar mensaje", "转发消息", "轉發訊息", "메시지 전달", "メッセージを転送"),
    "No conversations available." to listOf("No conversations available.", "Hakuna mazungumzo yanayopatikana.", "Aucune conversation disponible.", "لا توجد محادثات متاحة.", "Nenhuma conversa disponível.", "No hay conversaciones disponibles.", "没有可用的对话。", "沒有可用的對話。", "사용 가능한 대화가 없습니다.", "利用できる会話はありません。"),
    "Reply" to listOf("Reply", "Jibu", "Répondre", "رد", "Responder", "Responder", "回复", "回覆", "답장", "返信"),
    "Edited" to listOf("Edited", "Imehaririwa", "Modifié", "تم التعديل", "Editada", "Editado", "已编辑", "已編輯", "수정됨", "編集済み"),
    "Pinned" to listOf("Pinned", "Imebandikwa", "Épinglé", "مثبّت", "Afixada", "Fijado", "已置顶", "已置頂", "고정됨", "固定済み"),
    "Attach file" to listOf("Attach file", "Ambatisha faili", "Joindre un fichier", "إرفاق ملف", "Anexar ficheiro", "Adjuntar archivo", "添加文件", "附加檔案", "파일 첨부", "ファイルを添付"),
    "Record voice message" to listOf("Record voice message", "Rekodi ujumbe wa sauti", "Enregistrer un message vocal", "تسجيل رسالة صوتية", "Gravar mensagem de voz", "Grabar mensaje de voz", "录制语音消息", "錄製語音訊息", "음성 메시지 녹음", "音声メッセージを録音"),
    "Stop recording" to listOf("Stop recording", "Simamisha kurekodi", "Arrêter l’enregistrement", "إيقاف التسجيل", "Parar gravação", "Detener grabación", "停止录音", "停止錄音", "녹음 중지", "録音を停止"),
    "Recording voice message… Tap the microphone to finish." to listOf("Recording voice message… Tap the microphone to finish.", "Inarekodi ujumbe wa sauti… Gusa maikrofoni kumaliza.", "Enregistrement… Touchez le micro pour terminer.", "جارٍ تسجيل الرسالة الصوتية… اضغط على الميكروفون للإنهاء.", "A gravar… Toque no microfone para terminar.", "Grabando… Toca el micrófono para terminar.", "正在录制语音消息… 点击麦克风结束。", "正在錄製語音訊息… 點擊麥克風結束。", "正在錄製語音訊息… 點擊麥克風結束。", "音声メッセージを録音中… マイクをタップして終了。"),
    "Voice message" to listOf("Voice message", "Ujumbe wa sauti", "Message vocal", "رسالة صوتية", "Mensagem de voz", "Mensaje de voz", "语音消息", "語音訊息", "음성 메시지", "音声メッセージ"),
    "Play voice message" to listOf("Play voice message", "Cheza ujumbe wa sauti", "Lire le message vocal", "تشغيل الرسالة الصوتية", "Reproduzir mensagem de voz", "Reproducir mensaje de voz", "播放语音消息", "播放語音訊息", "음성 메시지 재생", "音声メッセージを再生"),
    "Microphone permission was declined. No recording was made." to listOf("Microphone permission was declined. No recording was made.", "Ruhusa ya maikrofoni imekataliwa. Hakuna rekodi iliyofanywa.", "Permission du micro refusée. Aucun enregistrement effectué.", "تم رفض إذن الميكروفون. لم يتم التسجيل.", "A permissão do microfone foi recusada. Nada foi gravado.", "Se rechazó el permiso del micrófono. No se grabó nada.", "麦克风权限被拒绝，未进行录音。", "麥克風權限遭拒，未進行錄音。", "마이크 권한이 거부되어 녹음하지 않았습니다.", "マイクの許可が拒否されたため録音していません。"),
    "Could not start voice recording. Check microphone permission." to listOf("Could not start voice recording. Check microphone permission.", "Imeshindikana kuanza kurekodi. Angalia ruhusa ya maikrofoni.", "Impossible de démarrer l’enregistrement. Vérifiez l’autorisation du micro.", "تعذر بدء التسجيل. تحقق من إذن الميكروفون.", "Não foi possível iniciar a gravação. Verifique a permissão do microfone.", "No se pudo iniciar la grabación. Comprueba el permiso del micrófono.", "无法开始录音，请检查麦克风权限。", "無法開始錄音，請檢查麥克風權限。", "녹음을 시작할 수 없습니다. 마이크 권한을 확인하세요.", "録音を開始できません。マイクの許可を確認してください。"),
    "Voice messages must be shorter than 1 MB. Please record a shorter message." to listOf("Voice messages must be shorter than 1 MB. Please record a shorter message.", "Ujumbe wa sauti lazima uwe chini ya MB 1. Rekodi ujumbe mfupi zaidi.", "Les messages vocaux doivent faire moins de 1 Mo. Enregistrez un message plus court.", "يجب أن يكون حجم الرسالة الصوتية أقل من 1 ميغابايت. سجّل رسالة أقصر.", "As mensagens de voz devem ter menos de 1 MB. Grave uma mensagem mais curta.", "Los mensajes de voz deben ocupar menos de 1 MB. Graba uno más corto.", "语音消息必须小于 1 MB，请录制更短的消息。", "語音訊息必須小於 1 MB，請錄製較短的訊息。", "음성 메시지는 1MB 미만이어야 합니다. 더 짧게 녹음하세요.", "音声メッセージは1 MB未満にしてください。短く録音してください。"),
    "Could not prepare this voice message." to listOf("Could not prepare this voice message.", "Imeshindikana kuandaa ujumbe huu wa sauti.", "Impossible de préparer ce message vocal.", "تعذر تجهيز هذه الرسالة الصوتية.", "Não foi possível preparar esta mensagem de voz.", "No se pudo preparar este mensaje de voz.", "无法准备此语音消息。", "無法準備此語音訊息。", "음성 메시지를 준비할 수 없습니다.", "この音声メッセージを準備できませんでした。"),
    "Could not play this voice message." to listOf("Could not play this voice message.", "Imeshindikana kucheza ujumbe huu wa sauti.", "Impossible de lire ce message vocal.", "تعذر تشغيل هذه الرسالة الصوتية.", "Não foi possível reproduzir esta mensagem de voz.", "No se pudo reproducir este mensaje de voz.", "无法播放此语音消息。", "無法播放此語音訊息。", "이 음성 메시지를 재생할 수 없습니다.", "この音声メッセージを再生できませんでした。"),
    "Write a message…" to listOf("Write a message…", "Andika ujumbe…", "Écrire un message…", "اكتب رسالة…", "Escrever uma mensagem…", "Escribe un mensaje…", "输入消息…", "輸入訊息…", "메시지 입력…", "メッセージを入力…"),
    "Insert emoji" to listOf("Insert emoji", "Weka emoji", "Insérer un emoji", "إدراج رمز تعبيري", "Inserir emoji", "Insertar emoji", "插入表情", "插入表情符號", "이모지 삽입", "絵文字を挿入"),
    "Send message" to listOf("Send message", "Tuma ujumbe", "Envoyer le message", "إرسال الرسالة", "Enviar mensagem", "Enviar mensaje", "发送消息", "傳送訊息", "메시지 보내기", "メッセージを送信"),
    "Close" to listOf("Close", "Funga", "Fermer", "إغلاق", "Fechar", "Cerrar", "关闭", "關閉", "닫기", "閉じる"),
    "Save" to listOf("Save", "Hifadhi", "Enregistrer", "حفظ", "Guardar", "Guardar", "保存", "儲存", "저장", "保存")
)

private fun appTextCommonPart5(): Map<String, List<String>> = mapOf(
    "Find" to listOf("Find", "Tafuta", "Rechercher", "بحث", "Pesquisar", "Buscar", "查找", "搜尋", "찾기", "検索"),
    "Create a group" to listOf("Create a group", "Unda kundi", "Créer un groupe", "إنشاء مجموعة", "Criar um grupo", "Crear un grupo", "创建群组", "建立群組", "그룹 만들기", "グループを作成"),
    "Group name" to listOf("Group name", "Jina la kundi", "Nom du groupe", "اسم المجموعة", "Nome do grupo", "Nombre del grupo", "群组名称", "群組名稱", "그룹 이름", "グループ名"),
    "Message contact" to listOf("Message contact", "Mtumie ujumbe mtu", "Envoyer un message au contact", "مراسلة جهة الاتصال", "Enviar mensagem ao contacto", "Enviar mensaje al contacto", "给联系人发消息", "傳送訊息給聯絡人", "연락처에 메시지 보내기", "連絡先にメッセージを送信"),
    "Block user" to listOf("Block user", "Mzuie mtumiaji", "Bloquer l’utilisateur", "حظر المستخدم", "Bloquear utilizador", "Bloquear usuario", "屏蔽用户", "封鎖使用者", "사용자 차단", "ユーザーをブロック"),
    "Location sharing" to listOf("Location sharing", "Kushiriki eneo", "Partage de position", "مشاركة الموقع", "Partilha de localização", "Compartir ubicación", "位置共享", "位置分享", "위치 공유", "位置情報の共有"),
    "Request permission from this chat" to listOf("Request permission from this chat", "Omba ruhusa kupitia gumzo hili", "Demander l’autorisation dans cette discussion", "اطلب الإذن من هذه المحادثة", "Pedir autorização nesta conversa", "Solicitar permiso desde este chat", "在此聊天中请求权限", "在此聊天室中請求權限", "이 채팅에서 권한 요청", "このチャットで許可をリクエスト"),
    "Requests waiting for your decision" to listOf("Requests waiting for your decision", "Maombi yanayosubiri uamuzi wako", "Demandes en attente de votre décision", "طلبات بانتظار قرارك", "Pedidos à espera da tua decisão", "Solicitudes pendientes de tu decisión", "等待你处理的请求", "等待你決定的請求", "결정을 기다리는 요청", "判断待ちのリクエスト"),
    "No pending requests." to listOf("No pending requests.", "Hakuna maombi yanayosubiri.", "Aucune demande en attente.", "لا توجد طلبات معلقة.", "Não há pedidos pendentes.", "No hay solicitudes pendientes.", "没有待处理的请求。", "沒有待處理的請求。", "대기 중인 요청이 없습니다.", "保留中のリクエストはありません。"),
    "Approve" to listOf("Approve", "Kubali", "Approuver", "موافقة", "Aprovar", "Aprobar", "批准", "核准", "승인", "承認"),
    "Your sharing" to listOf("Your sharing", "Unachoshiriki", "Vos partages", "مشاركاتك", "A tua partilha", "Lo que compartes", "你的共享", "你的分享", "공유 중인 항목", "共有中"),
    "Stop sharing my location" to listOf("Stop sharing my location", "Acha kushiriki eneo langu", "Arrêter de partager ma position", "إيقاف مشاركة موقعي", "Parar de partilhar a minha localização", "Dejar de compartir mi ubicación", "停止共享我的位置", "停止分享我的位置", "내 위치 공유 중지", "現在地の共有を停止"),
    "Locations shared with you" to listOf("Locations shared with you", "Maeneo yaliyoshirikiwa nawe", "Positions partagées avec vous", "المواقع التي تمت مشاركتها معك", "Localizações partilhadas contigo", "Ubicaciones compartidas contigo", "与你共享的位置", "與你分享的位置", "나와 공유된 위치", "あなたと共有された位置"),
    "No active shared locations." to listOf("No active shared locations.", "Hakuna maeneo yanayoshirikiwa kwa sasa.", "Aucune position partagée active.", "لا توجد مواقع مشتركة نشطة.", "Não há localizações partilhadas ativas.", "No hay ubicaciones compartidas activas.", "目前没有共享位置。", "目前沒有共享位置。", "활성 공유 위치가 없습니다.", "共有中の位置情報はありません。"),
    "Choose how long new messages remain in this conversation." to listOf("Choose how long new messages remain in this conversation.", "Chagua muda ambao ujumbe mpya utabaki kwenye mazungumzo haya.", "Choisissez la durée de conservation des nouveaux messages dans cette discussion.", "اختر مدة بقاء الرسائل الجديدة في هذه المحادثة.", "Escolhe durante quanto tempo as novas mensagens ficam nesta conversa.", "Elige cuánto tiempo permanecen los mensajes nuevos en esta conversación.", "选择新消息在此对话中的保留时间。", "選擇新訊息在此對話中的保留時間。", "이 대화에서 새 메시지를 보관할 기간을 선택하세요.", "この会話で新しいメッセージを保持する期間を選択してください。"),
    "Tell us why this group should be reviewed." to listOf("Tell us why this group should be reviewed.", "Tuambie kwa nini kundi hili linapaswa kukaguliwa.", "Expliquez pourquoi ce groupe doit être examiné.", "أخبرنا بسبب ضرورة مراجعة هذه المجموعة.", "Diz-nos porque é que este grupo deve ser analisado.", "Cuéntanos por qué debería revisarse este grupo.", "请说明为什么需要审核此群组。", "請告訴我們為何需要審查此群組。", "이 그룹을 검토해야 하는 이유를 알려주세요.", "このグループを審査する理由を教えてください。"),
    "Submit report" to listOf("Submit report", "Wasilisha ripoti", "Envoyer le signalement", "إرسال البلاغ", "Enviar denúncia", "Enviar denuncia", "提交举报", "提交檢舉", "신고 제출", "報告を送信"),
    "Find someone new" to listOf("Find someone new", "Tafuta mtu mpya", "Trouver quelqu’un", "ابحث عن شخص جديد", "Encontrar alguém novo", "Encontrar a alguien", "寻找新朋友", "尋找新朋友", "새로운 사람 찾기", "新しい人を探す"),
    "Search using their public HangOwler username." to listOf("Search using their public HangOwler username.", "Tafuta kwa kutumia jina lao la umma la HangOwler.", "Recherchez avec leur nom d’utilisateur public HangOwler.", "ابحث باستخدام اسم مستخدم HangOwler العام الخاص بهم.", "Pesquisa pelo nome de utilizador público no HangOwler.", "Busca con su nombre de usuario público de HangOwler.", "使用对方公开的 HangOwler 用户名搜索。", "使用對方公開的 HangOwler 使用者名稱搜尋。", "공개 HangOwler 사용자 이름으로 검색하세요.", "公開 HangOwler ユーザー名で検索してください。"),
    "Choose a group name. You can invite members next. Groups support up to 250 participants." to listOf("Choose a group name. You can invite members next. Groups support up to 250 participants.", "Chagua jina la kundi. Unaweza kuwaalika wanachama baadaye. Makundi yanaruhusu washiriki hadi 250.", "Choisissez un nom de groupe. Vous pourrez ensuite inviter des membres. Les groupes acceptent jusqu’à 250 participants.", "اختر اسمًا للمجموعة. يمكنك دعوة الأعضاء لاحقًا. تدعم المجموعات ما يصل إلى 250 مشاركًا.", "Escolhe um nome para o grupo. Depois podes convidar membros. Os grupos suportam até 250 participantes.", "Elige un nombre para el grupo. Después podrás invitar miembros. Los grupos admiten hasta 250 participantes.", "选择群组名称。接下来可以邀请成员。群组最多支持 250 人。", "選擇群組名稱。接著可以邀請成員。群組最多支援 250 人。", "그룹 이름을 선택하세요. 다음에 멤버를 초대할 수 있습니다. 그룹은 최대 250명까지 지원합니다.", "グループ名を選択してください。次にメンバーを招待できます。グループは最大250人まで参加できます。"),
    "Member username" to listOf("Member username", "Jina la mtumiaji la mwanachama", "Nom d’utilisateur du membre", "اسم مستخدم العضو", "Nome de utilizador do membro", "Nombre de usuario del miembro", "成员用户名", "成員使用者名稱", "멤버 사용자 이름", "メンバーのユーザー名"),
    "Done" to listOf("Done", "Imekamilika", "Terminé", "تم", "Concluído", "Listo", "完成", "完成", "완료", "完了"),
    "Hide password" to listOf("Hide password", "Ficha nenosiri", "Masquer le mot de passe", "إخفاء كلمة المرور", "Ocultar palavra-passe", "Ocultar contraseña", "隐藏密码", "隱藏密碼", "비밀번호 숨기기", "パスワードを隠す"),
    "Show password" to listOf("Show password", "Onyesha nenosiri", "Afficher le mot de passe", "إظهار كلمة المرور", "Mostrar palavra-passe", "Mostrar contraseña", "显示密码", "顯示密碼", "비밀번호 표시", "パスワードを表示"),
    "Enter a valid email address." to listOf("Enter a valid email address.", "Weka anwani sahihi ya barua pepe.", "Saisissez une adresse e-mail valide.", "أدخل عنوان بريد إلكتروني صالحًا.", "Introduz um endereço de e-mail válido.", "Introduce una dirección de correo válida.", "请输入有效的电子邮件地址。", "請輸入有效的電子郵件地址。", "올바른 이메일 주소를 입력하세요.", "有効なメールアドレスを入力してください。"),
    "Password must be at least 6 characters." to listOf("Password must be at least 6 characters.", "Nenosiri lazima liwe na angalau herufi 6.", "Le mot de passe doit contenir au moins 6 caractères.", "يجب أن تتكون كلمة المرور من 6 أحرف على الأقل.", "A palavra-passe deve ter pelo menos 6 caracteres.", "La contraseña debe tener al menos 6 caracteres.", "密码至少需要 6 个字符。", "密碼至少需要 6 個字元。", "비밀번호는 6자 이상이어야 합니다.", "パスワードは6文字以上である必要があります。"),
    "Password must be at least 8 characters." to listOf("Password must be at least 8 characters.", "Nenosiri lazima liwe na angalau herufi 8.", "Le mot de passe doit contenir au moins 8 caractères.", "يجب أن تتكون كلمة المرور من 8 أحرف على الأقل.", "A palavra-passe deve ter pelo menos 8 caracteres.", "La contraseña debe tener al menos 8 caracteres.", "密码至少需要 8 个字符。", "密碼至少需要 8 個字元。", "비밀번호는 8자 이상이어야 합니다.", "パスワードは8文字以上である必要があります。"),
    "Verification email sent. Verify your email, then return here and sign in." to listOf("Verification email sent. Verify your email, then return here and sign in.", "Barua pepe ya uthibitishaji imetumwa. Thibitisha barua pepe yako, kisha urudi hapa uingie.", "E-mail de vérification envoyé. Vérifiez votre adresse, puis revenez vous connecter.", "تم إرسال رسالة التحقق. تحقق من بريدك الإلكتروني، ثم عُد إلى هنا وسجّل الدخول.", "E-mail de verificação enviado. Verifica o teu endereço e volta para iniciar sessão.", "Se envió el correo de verificación. Verifica tu correo y vuelve para iniciar sesión.", "验证邮件已发送。请验证邮箱，然后返回此处登录。", "驗證郵件已寄出。請驗證電子郵件，然後返回此處登入。", "인증 이메일을 보냈습니다. 이메일을 인증한 후 돌아와 로그인하세요.", "確認メールを送信しました。メールを確認してから、ここに戻ってログインしてください。"),
    "Sign-in failed. Check your email and password." to listOf("Sign-in failed. Check your email and password.", "Kuingia kumeshindikana. Angalia barua pepe na nenosiri lako.", "Échec de la connexion. Vérifiez votre e-mail et votre mot de passe.", "فشل تسجيل الدخول. تحقق من بريدك الإلكتروني وكلمة المرور.", "Falha ao iniciar sessão. Verifica o e-mail e a palavra-passe.", "No se pudo iniciar sesión. Comprueba tu correo y contraseña.", "登录失败。请检查邮箱和密码。", "登入失敗。請檢查電子郵件和密碼。", "로그인에 실패했습니다. 이메일과 비밀번호를 확인하세요.", "ログインできませんでした。メールアドレスとパスワードを確認してください。"),
    "Your email is not verified yet. We sent another verification email. Verify it, then sign in again." to listOf("Your email is not verified yet. We sent another verification email. Verify it, then sign in again.", "Barua pepe yako bado haijathibitishwa. Tumetuma barua pepe nyingine ya uthibitishaji. Ithibitishe, kisha ingia tena.", "Votre adresse e-mail n’est pas encore vérifiée. Nous avons renvoyé un e-mail de vérification. Vérifiez-le, puis reconnectez-vous.", "لم يتم التحقق من بريدك الإلكتروني بعد. أرسلنا رسالة تحقق أخرى. تحقق منها ثم سجّل الدخول مجددًا.", "O teu e-mail ainda não foi verificado. Enviámos outro e-mail de verificação. Verifica-o e inicia sessão novamente.", "Tu correo aún no está verificado. Enviamos otro correo de verificación. Verifícalo y vuelve a iniciar sesión.", "你的邮箱尚未验证。我们已重新发送验证邮件。请验证后再次登录。", "你的電子郵件尚未驗證。我們已重新寄送驗證郵件。請驗證後再次登入。", "이메일이 아직 인증되지 않았습니다. 인증 이메일을 다시 보냈습니다. 인증한 후 다시 로그인하세요.", "メールアドレスがまだ確認されていません。確認メールを再送しました。確認後、もう一度ログインしてください。"),
    "Create your HangOwler account" to listOf("Create your HangOwler account", "Fungua akaunti yako ya HangOwler", "Créer votre compte HangOwler", "أنشئ حساب HangOwler الخاص بك", "Cria a tua conta HangOwler", "Crea tu cuenta de HangOwler", "创建你的 HangOwler 账户", "建立你的 HangOwler 帳戶", "HangOwler 계정 만들기", "HangOwlerアカウントを作成"),
    "Welcome back" to listOf("Welcome back", "Karibu tena", "Bon retour", "مرحبًا بعودتك", "Bem-vindo de volta", "Te damos la bienvenida", "欢迎回来", "歡迎回來", "다시 오신 것을 환영합니다", "おかえりなさい"),
    "Publishing…" to listOf("Publishing…", "Inachapisha…", "Publication…", "جارٍ النشر…", "A publicar…", "Publicando…", "正在发布…", "正在發布…", "게시 중…", "公開中…"),
    "Publish post" to listOf("Publish post", "Chapisha", "Publier", "نشر المنشور", "Publicar", "Publicar publicación", "发布帖子", "發布貼文", "게시물 게시", "投稿を公開"),
    "Manage" to listOf("Manage", "Dhibiti", "Gérer", "إدارة", "Gerir", "Administrar", "管理", "管理", "관리", "管理")
)

private fun appTextCommonPart6(): Map<String, List<String>> = mapOf(
    "Accept invite" to listOf("Accept invite", "Kubali mwaliko", "Accepter l’invitation", "قبول الدعوة", "Aceitar convite", "Aceptar invitación", "接受邀请", "接受邀請", "초대 수락", "招待を承諾"),
    "Follow" to listOf("Follow", "Fuata", "Suivre", "متابعة", "Seguir", "Seguir", "关注", "追蹤", "팔로우", "フォロー"),
    "Finish later" to listOf("Finish later", "Maliza baadaye", "Terminer plus tard", "إنهاء لاحقًا", "Terminar mais tarde", "Terminar más tarde", "稍后完成", "稍後完成", "나중에 완료", "後で完了"),
    "Creating…" to listOf("Creating…", "Inaunda…", "Création…", "جارٍ الإنشاء…", "A criar…", "Creando…", "正在创建…", "正在建立…", "만드는 중…", "作成中…"),
    "Create group" to listOf("Create group", "Unda kundi", "Créer un groupe", "إنشاء مجموعة", "Criar grupo", "Crear grupo", "创建群组", "建立群組", "그룹 만들기", "グループを作成"),
    "Inviting…" to listOf("Inviting…", "Inaialika…", "Invitation…", "جارٍ إرسال الدعوة…", "A convidar…", "Invitando…", "正在邀请…", "正在邀請…", "초대 중…", "招待中…"),
    "Open" to listOf("Open", "Fungua", "Ouvrir", "فتح", "Abrir", "Abrir", "打开", "開啟", "열기", "開く"),
    "followers" to listOf("followers", "wafuasi", "abonnés", "متابعون", "seguidores", "seguidores", "位关注者", "位追蹤者", "팔로워", "フォロワー"),
    "Private" to listOf("Private", "Faragha", "Privé", "خاص", "Privado", "Privado", "私密", "私人", "비공개", "非公開"),
    "Anyone can discover and follow" to listOf("Anyone can discover and follow", "Mtu yeyote anaweza kugundua na kufuata", "Tout le monde peut découvrir et suivre", "يمكن للجميع اكتشاف القناة ومتابعتها", "Qualquer pessoa pode descobrir e seguir", "Cualquiera puede descubrir y seguir", "任何人都可以发现并关注", "任何人都可以探索並追蹤", "누구나 검색하고 팔로우할 수 있습니다", "誰でも見つけてフォローできます"),
    "Only invited people can join" to listOf("Only invited people can join", "Watu walioalikwa pekee wanaweza kujiunga", "Seules les personnes invitées peuvent rejoindre", "يمكن للأشخاص المدعوين فقط الانضمام", "Só as pessoas convidadas podem participar", "Solo pueden unirse las personas invitadas", "仅受邀者可以加入", "只有受邀者可以加入", "초대받은 사람만 참여할 수 있습니다", "招待された人だけが参加できます"),
    "Please wait…" to listOf("Please wait…", "Tafadhali subiri…", "Veuillez patienter…", "يرجى الانتظار…", "Aguarda…", "Espera…", "请稍候…", "請稍候…", "잠시 기다려 주세요…", "お待ちください…"),
    "Create account" to listOf("Create account", "Fungua akaunti", "Créer un compte", "إنشاء حساب", "Criar conta", "Crear cuenta", "创建账户", "建立帳戶", "계정 만들기", "アカウントを作成"),
    "Sign in" to listOf("Sign in", "Ingia", "Se connecter", "تسجيل الدخول", "Iniciar sessão", "Iniciar sesión", "登录", "登入", "로그인", "ログイン"),
    "Enter your email address first." to listOf("Enter your email address first.", "Weka anwani yako ya barua pepe kwanza.", "Saisissez d’abord votre adresse e-mail.", "أدخل عنوان بريدك الإلكتروني أولًا.", "Introduz primeiro o teu endereço de e-mail.", "Primero introduce tu correo electrónico.", "请先输入电子邮件地址。", "請先輸入電子郵件地址。", "먼저 이메일 주소를 입력하세요.", "先にメールアドレスを入力してください。"),
    "Password reset email sent. Check your inbox." to listOf("Password reset email sent. Check your inbox.", "Barua pepe ya kuweka upya nenosiri imetumwa. Angalia kisanduku pokezi.", "E-mail de réinitialisation envoyé. Consultez votre boîte de réception.", "تم إرسال رسالة إعادة تعيين كلمة المرور. تحقق من صندوق الوارد.", "Foi enviado um e-mail para redefinir a palavra-passe. Verifica a caixa de entrada.", "Se envió el correo para restablecer la contraseña. Revisa tu bandeja de entrada.", "密码重置邮件已发送。请检查收件箱。", "密碼重設郵件已寄出。請檢查收件匣。", "비밀번호 재설정 이메일을 보냈습니다. 받은 편지함을 확인하세요.", "パスワード再設定メールを送信しました。受信トレイを確認してください。"),
    "Password reset couldn't be requested. Try again." to listOf("Password reset couldn't be requested. Try again.", "Ombi la kuweka upya nenosiri halikuweza kutumwa. Jaribu tena.", "Impossible de demander la réinitialisation du mot de passe. Réessayez.", "تعذر طلب إعادة تعيين كلمة المرور. حاول مرة أخرى.", "Não foi possível pedir a reposição da palavra-passe. Tenta novamente.", "No se pudo solicitar el restablecimiento de la contraseña. Inténtalo de nuevo.", "无法请求重置密码。请重试。", "無法提出重設密碼的要求。請再試一次。", "비밀번호 재설정을 요청할 수 없습니다. 다시 시도하세요.", "パスワードの再設定をリクエストできませんでした。もう一度お試しください。"),
    "Password reset failed. Check your connection and try again." to listOf("Password reset failed. Check your connection and try again.", "Kuweka upya nenosiri kumeshindikana. Angalia muunganisho wako kisha ujaribu tena.", "Échec de la réinitialisation du mot de passe. Vérifiez votre connexion et réessayez.", "فشلت إعادة تعيين كلمة المرور. تحقق من اتصالك وحاول مرة أخرى.", "Falha ao redefinir a palavra-passe. Verifica a ligação e tenta novamente.", "No se pudo restablecer la contraseña. Comprueba la conexión e inténtalo de nuevo.", "密码重置失败。请检查网络连接后重试。", "密碼重設失敗。請檢查網路連線後再試一次。", "비밀번호 재설정에 실패했습니다. 연결을 확인하고 다시 시도하세요.", "パスワードの再設定に失敗しました。接続を確認して、もう一度お試しください。"),
    "Unmute" to listOf("Unmute", "Washa sauti", "Rétablir le son", "إلغاء كتم الصوت", "Ativar som", "Activar sonido", "取消静音", "取消靜音", "음소거 해제", "ミュート解除"),
    "Mute" to listOf("Mute", "Zima sauti", "Couper le son", "كتم الصوت", "Silenciar", "Silenciar", "静音", "靜音", "음소거", "ミュート"),
    "Camera on" to listOf("Camera on", "Washa kamera", "Activer la caméra", "تشغيل الكاميرا", "Ligar câmara", "Encender cámara", "打开摄像头", "開啟相機", "카메라 켜기", "カメラをオン"),
    "Camera off" to listOf("Camera off", "Zima kamera", "Désactiver la caméra", "إيقاف الكاميرا", "Desligar câmara", "Apagar cámara", "关闭摄像头", "關閉相機", "카메라 끄기", "カメラをオフ"),
    "The call could not connect." to listOf("The call could not connect.", "Simu haikuweza kuunganishwa.", "L’appel n’a pas pu être connecté.", "تعذر الاتصال بالمكالمة.", "Não foi possível estabelecer a chamada.", "No se pudo conectar la llamada.", "无法连接通话。", "無法連線通話。", "통화를 연결할 수 없습니다.", "通話を接続できませんでした。"),
    "Call ended" to listOf("Call ended", "Simu imekatika", "Appel terminé", "انتهت المكالمة", "Chamada terminada", "Llamada finalizada", "通话已结束", "通話已結束", "통화 종료", "通話が終了しました"),
    "Already have an account? Sign in" to listOf("Already have an account? Sign in", "Tayari una akaunti? Ingia", "Vous avez déjà un compte ? Connectez-vous", "لديك حساب بالفعل؟ سجّل الدخول", "Já tens uma conta? Inicia sessão", "¿Ya tienes una cuenta? Inicia sesión", "已有账户？登录", "已經有帳戶？登入", "이미 계정이 있으신가요? 로그인", "すでにアカウントをお持ちですか？ログイン"),
    "New to HangOwler? Create account" to listOf("New to HangOwler? Create account", "Mgeni HangOwler? Fungua akaunti", "Nouveau sur HangOwler ? Créez un compte", "جديد على HangOwler؟ أنشئ حسابًا", "Novo no HangOwler? Cria uma conta", "¿Nuevo en HangOwler? Crea una cuenta", "刚加入 HangOwler？创建账户", "初次使用 HangOwler？建立帳戶", "HangOwler가 처음이신가요? 계정 만들기", "HangOwlerは初めてですか？アカウントを作成"),
    "Visible to everyone" to listOf("Visible to everyone", "Inaonekana kwa wote", "Visible par tout le monde", "مرئي للجميع", "Visível para todos", "Visible para todos", "所有人可见", "所有人都能看到", "모두에게 표시", "全員に公開"),
    "Hidden from everyone" to listOf("Hidden from everyone", "Imefichwa kwa wote", "Masqué pour tout le monde", "مخفي عن الجميع", "Oculto para todos", "Oculto para todos", "对所有人隐藏", "對所有人隱藏", "모두에게 숨김", "全員に非公開"),
    "Blocked users couldn't load." to listOf("Blocked users couldn't load.", "Watumiaji waliozuiwa hawakuweza kupakiwa.", "Impossible de charger les utilisateurs bloqués.", "تعذر تحميل المستخدمين المحظورين.", "Não foi possível carregar os utilizadores bloqueados.", "No se pudieron cargar los usuarios bloqueados.", "无法加载已屏蔽用户。", "無法載入已封鎖的使用者。", "차단된 사용자를 불러오지 못했습니다.", "ブロックしたユーザーを読み込めませんでした。"),
    "HangOwler member" to listOf("HangOwler member", "Mwanachama wa HangOwler", "Membre HangOwler", "عضو في HangOwler", "Membro do HangOwler", "Miembro de HangOwler", "HangOwler 成员", "HangOwler 成員", "HangOwler 회원", "HangOwlerメンバー"),
    "Save changes" to listOf("Save changes", "Hifadhi mabadiliko", "Enregistrer les modifications", "حفظ التغييرات", "Guardar alterações", "Guardar cambios", "保存更改", "儲存變更", "변경사항 저장", "変更を保存"),
    "Refreshing…" to listOf("Refreshing…", "Inasasisha…", "Actualisation…", "جارٍ التحديث…", "A atualizar…", "Actualizando…", "正在刷新…", "正在重新整理…", "새로고침 중…", "更新中…"),
    "Refresh profile" to listOf("Refresh profile", "Onyesha upya wasifu", "Actualiser le profil", "تحديث الملف الشخصي", "Atualizar perfil", "Actualizar perfil", "刷新个人资料", "重新整理個人檔案", "프로필 새로고침", "プロフィールを更新"),
    "Continue" to listOf("Continue", "Endelea", "Continuer", "متابعة", "Continuar", "Continuar", "继续", "繼續", "계속", "続行"),
    "Search messages" to listOf("Search messages", "Tafuta ujumbe", "Rechercher des messages", "البحث في الرسائل", "Pesquisar mensagens", "Buscar mensajes", "搜索消息", "搜尋訊息", "메시지 검색", "メッセージを検索")
)

private fun appTextCommonPart7(): Map<String, List<String>> = mapOf(
    "All messages" to listOf("All messages", "Ujumbe wote", "Tous les messages", "كل الرسائل", "Todas as mensagens", "Todos los mensajes", "全部消息", "所有訊息", "모든 메시지", "すべてのメッセージ"),
    "No pinned messages" to listOf("No pinned messages", "Hakuna ujumbe uliobandikwa", "Aucun message épinglé", "لا توجد رسائل مثبتة", "Não há mensagens fixadas", "No hay mensajes fijados", "没有置顶消息", "沒有置頂訊息", "고정된 메시지가 없습니다", "固定されたメッセージはありません"),
    "No messages match your search" to listOf("No messages match your search", "Hakuna ujumbe unaolingana na utafutaji wako", "Aucun message ne correspond à votre recherche", "لا توجد رسائل تطابق بحثك", "Nenhuma mensagem corresponde à tua pesquisa", "Ningún mensaje coincide con tu búsqueda", "没有符合搜索条件的消息", "沒有符合搜尋條件的訊息", "검색과 일치하는 메시지가 없습니다", "検索に一致するメッセージはありません"),
    "Pin message" to listOf("Pin message", "Bandika ujumbe", "Épingler le message", "تثبيت الرسالة", "Fixar mensagem", "Fijar mensaje", "置顶消息", "釘選訊息", "메시지 고정", "メッセージを固定"),
    "Unpin message" to listOf("Unpin message", "Ondoa ujumbe uliobandikwa", "Désépingler le message", "إلغاء تثبيت الرسالة", "Desafixar mensagem", "Desfijar mensaje", "取消置顶消息", "取消釘選訊息", "메시지 고정 해제", "メッセージの固定を解除"),
    "Share my current location" to listOf("Share my current location", "Shiriki eneo langu la sasa", "Partager ma position actuelle", "مشاركة موقعي الحالي", "Partilhar a minha localização atual", "Compartir mi ubicación actual", "分享我的当前位置", "分享我的目前位置", "현재 위치 공유", "現在地を共有"),
    "Members could not load." to listOf("Members could not load.", "Wanachama hawakuweza kupakiwa.", "Impossible de charger les membres.", "تعذر تحميل الأعضاء.", "Não foi possível carregar os membros.", "No se pudieron cargar los miembros.", "无法加载成员。", "無法載入成員。", "멤버를 불러오지 못했습니다.", "メンバーを読み込めませんでした。"),
    "Sign in to find people" to listOf("Sign in to find people", "Ingia ili kutafuta watu", "Connectez-vous pour trouver des personnes", "سجّل الدخول للعثور على أشخاص", "Inicia sessão para encontrar pessoas", "Inicia sesión para encontrar personas", "登录以查找用户", "登入以尋找使用者", "사람을 찾으려면 로그인하세요", "ログインしてユーザーを検索してください"),
    "Your contacts and HangOwler user search will appear after you sign in." to listOf("Your contacts and HangOwler user search will appear after you sign in.", "Mawasiliano yako na utafutaji wa watumiaji wa HangOwler vitaonekana baada ya kuingia.", "Vos contacts et la recherche d’utilisateurs HangOwler apparaîtront après connexion.", "ستظهر جهات اتصالك والبحث عن مستخدمي HangOwler بعد تسجيل الدخول.", "Os teus contactos e a pesquisa de utilizadores HangOwler aparecerão após iniciares sessão.", "Tus contactos y la búsqueda de usuarios de HangOwler aparecerán cuando inicies sesión.", "登录后即可查看联系人并搜索 HangOwler 用户。", "登入後即可查看聯絡人並搜尋 HangOwler 使用者。", "로그인하면 연락처와 HangOwler 사용자 검색이 표시됩니다.", "ログインすると連絡先とHangOwlerユーザー検索が表示されます。"),
    "Find your people" to listOf("Find your people", "Tafuta watu wako", "Trouvez vos contacts", "اعثر على معارفك", "Encontra as tuas pessoas", "Encuentra a tu gente", "寻找联系人", "尋找你的聯絡人", "사람 찾기", "連絡先を探す"),
    "Search by a public HangOwler username. Email addresses are never used as public usernames." to listOf("Search by a public HangOwler username. Email addresses are never used as public usernames.", "Tafuta kwa jina la mtumiaji la HangOwler la umma. Barua pepe hazitumiki kama majina ya umma.", "Recherchez avec un nom d’utilisateur public HangOwler. Les adresses e-mail ne sont jamais des noms publics.", "ابحث باستخدام اسم مستخدم عام على HangOwler. لا تُستخدم عناوين البريد الإلكتروني كأسماء عامة.", "Pesquisa por um nome de utilizador público do HangOwler. Os e-mails nunca são usados como nomes públicos.", "Busca con un nombre de usuario público de HangOwler. Los correos nunca se usan como nombres públicos.", "使用公开的 HangOwler 用户名搜索。电子邮件地址不会用作公开用户名。", "使用公開的 HangOwler 使用者名稱搜尋。電子郵件地址不會作為公開名稱。", "공개 HangOwler 사용자 이름으로 검색하세요. 이메일 주소는 공개 사용자 이름으로 사용되지 않습니다.", "公開HangOwlerユーザー名で検索してください。メールアドレスが公開ユーザー名として使われることはありません。"),
    "Search failed" to listOf("Search failed", "Utafutaji umeshindikana", "Échec de la recherche", "فشل البحث", "A pesquisa falhou", "La búsqueda falló", "搜索失败", "搜尋失敗", "검색 실패", "検索に失敗しました"),
    "No users found" to listOf("No users found", "Hakuna watumiaji waliopatikana", "Aucun utilisateur trouvé", "لم يتم العثور على مستخدمين", "Nenhum utilizador encontrado", "No se encontraron usuarios", "未找到用户", "找不到使用者", "사용자를 찾을 수 없습니다", "ユーザーが見つかりません"),
    "Try another username. Only discoverable HangOwler accounts appear here." to listOf("Try another username. Only discoverable HangOwler accounts appear here.", "Jaribu jina jingine. Akaunti za HangOwler zinazoweza kugunduliwa pekee ndizo huonekana hapa.", "Essayez un autre nom. Seuls les comptes HangOwler visibles apparaissent ici.", "جرّب اسم مستخدم آخر. تظهر هنا فقط حسابات HangOwler القابلة للاكتشاف.", "Tenta outro nome. Só aparecem aqui contas HangOwler que podem ser descobertas.", "Prueba otro nombre. Aquí solo aparecen cuentas de HangOwler visibles.", "试试其他用户名。这里只显示可被发现的 HangOwler 账户。", "請嘗試其他使用者名稱。此處只會顯示可供搜尋的 HangOwler 帳戶。", "다른 사용자 이름을 시도하세요. 검색 가능한 HangOwler 계정만 여기에 표시됩니다.", "別のユーザー名をお試しください。ここには検索可能なHangOwlerアカウントのみ表示されます。"),
    "Try again." to listOf("Try again.", "Jaribu tena.", "Réessayez.", "حاول مرة أخرى.", "Tenta novamente.", "Inténtalo de nuevo.", "请重试。", "請再試一次。", "다시 시도하세요.", "もう一度お試しください。"),
    "Invite group members" to listOf("Invite group members", "Alika wanachama wa kundi", "Inviter des membres au groupe", "دعوة أعضاء المجموعة", "Convidar membros para o grupo", "Invitar miembros al grupo", "邀请群组成员", "邀請群組成員", "그룹 멤버 초대", "グループメンバーを招待"),
    "Account creation failed. Check your details and try again." to listOf("Account creation failed. Check your details and try again.", "Kufungua akaunti kumeshindikana. Angalia taarifa zako kisha ujaribu tena.", "Échec de la création du compte. Vérifiez vos informations et réessayez.", "تعذر إنشاء الحساب. تحقق من بياناتك وحاول مرة أخرى.", "Não foi possível criar a conta. Verifica os teus dados e tenta novamente.", "No se pudo crear la cuenta. Comprueba tus datos e inténtalo de nuevo.", "账户创建失败。请检查填写的信息后重试。", "建立帳戶失敗。請檢查資料後再試一次。", "계정을 만들지 못했습니다. 정보를 확인하고 다시 시도하세요.", "アカウントを作成できませんでした。入力内容を確認して、もう一度お試しください。"),
    "Your account was created, but the verification email couldn't be sent. Try signing in to resend it." to listOf("Your account was created, but the verification email couldn't be sent. Try signing in to resend it.", "Akaunti yako imeundwa, lakini barua pepe ya uthibitishaji haikutumwa. Jaribu kuingia ili kuituma tena.", "Votre compte a été créé, mais l’e-mail de vérification n’a pas pu être envoyé. Connectez-vous pour le renvoyer.", "تم إنشاء حسابك، لكن تعذر إرسال رسالة التحقق. حاول تسجيل الدخول لإعادة إرسالها.", "A tua conta foi criada, mas não foi possível enviar o e-mail de verificação. Inicia sessão para o reenviar.", "Tu cuenta se creó, pero no se pudo enviar el correo de verificación. Inicia sesión para volver a enviarlo.", "账户已创建，但验证邮件发送失败。请尝试登录以重新发送。", "帳戶已建立，但驗證郵件未能寄出。請嘗試登入以重新寄送。", "계정이 생성되었지만 인증 이메일을 보내지 못했습니다. 다시 보내려면 로그인을 시도하세요.", "アカウントは作成されましたが、確認メールを送信できませんでした。再送するにはログインしてください。"),
    "Your email is not verified and another verification email couldn't be sent." to listOf("Your email is not verified and another verification email couldn't be sent.", "Barua pepe yako haijathibitishwa na barua pepe nyingine ya uthibitishaji haikuweza kutumwa.", "Votre adresse e-mail n’est pas vérifiée et un nouvel e-mail de vérification n’a pas pu être envoyé.", "لم يتم التحقق من بريدك الإلكتروني وتعذر إرسال رسالة تحقق أخرى.", "O teu e-mail não foi verificado e não foi possível enviar outro e-mail de verificação.", "Tu correo no está verificado y no se pudo enviar otro correo de verificación.", "你的邮箱尚未验证，且无法再次发送验证邮件。", "你的電子郵件尚未驗證，而且無法再次寄送驗證郵件。", "이메일이 인증되지 않았으며 인증 이메일을 다시 보내지 못했습니다.", "メールアドレスが未確認で、確認メールを再送信できませんでした。"),
    "Something went wrong. Check your connection and try again." to listOf("Something went wrong. Check your connection and try again.", "Hitilafu imetokea. Angalia muunganisho wako kisha ujaribu tena.", "Une erreur s’est produite. Vérifiez votre connexion et réessayez.", "حدث خطأ ما. تحقق من اتصالك وحاول مرة أخرى.", "Ocorreu um erro. Verifica a ligação e tenta novamente.", "Algo salió mal. Comprueba tu conexión e inténtalo de nuevo.", "发生错误。请检查网络连接后重试。", "發生錯誤。請檢查網路連線後再試一次。", "문제가 발생했습니다. 연결을 확인하고 다시 시도하세요.", "問題が発生しました。接続を確認して、もう一度お試しください。"),
    "Appearance" to listOf("Appearance", "Mwonekano", "Apparence", "المظهر", "Aparência", "Apariencia", "外观", "外觀", "화면 모드", "外観"),
    "Choose how HangOwler looks on this device." to listOf("Choose how HangOwler looks on this device.", "Chagua mwonekano wa HangOwler kwenye kifaa hiki.", "Choisissez l’apparence de HangOwler sur cet appareil.", "اختر مظهر HangOwler على هذا الجهاز.", "Escolhe o aspeto do HangOwler neste dispositivo.", "Elige el aspecto de HangOwler en este dispositivo.", "选择 HangOwler 在此设备上的外观。", "選擇 HangOwler 在此裝置上的外觀。", "이 기기에서 HangOwler의 화면 모드를 선택하세요.", "この端末での HangOwler の表示方法を選択します。"),
    "System default" to listOf("System default", "Chaguo-msingi la mfumo", "Par défaut du système", "إعداد النظام الافتراضي", "Predefinição do sistema", "Predeterminado del sistema", "跟随系统", "跟隨系統", "시스템 기본값", "システム設定に従う"),
    "Light mode" to listOf("Light mode", "Hali ya mwanga", "Mode clair", "الوضع الفاتح", "Modo claro", "Modo claro", "浅色模式", "淺色模式", "라이트 모드", "ライトモード"),
    "Dark mode" to listOf("Dark mode", "Hali ya giza", "Mode sombre", "الوضع الداكن", "Modo escuro", "Modo oscuro", "深色模式", "深色模式", "다크 모드", "ダークモード"),
    "System default follows your device appearance setting." to listOf("System default follows your device appearance setting.", "Chaguo-msingi la mfumo hufuata mpangilio wa mwonekano wa kifaa chako.", "Le mode par défaut suit le réglage d’apparence de votre appareil.", "يتبع الإعداد الافتراضي إعداد المظهر في جهازك.", "A predefinição do sistema segue a aparência definida no dispositivo.", "El modo predeterminado sigue el ajuste de apariencia de tu dispositivo.", "跟随系统会使用设备当前的外观设置。", "跟隨系統會使用裝置目前的外觀設定。", "시스템 기본값은 기기의 화면 설정을 따릅니다.", "システム設定に従う場合、端末の外観設定が適用されます。"),
    "Privacy settings couldn't load." to listOf("Privacy settings couldn't load.", "Mipangilio ya faragha haikuweza kupakiwa.", "Impossible de charger les paramètres de confidentialité.", "تعذر تحميل إعدادات الخصوصية.", "Não foi possível carregar as definições de privacidade.", "No se pudo cargar la configuración de privacidad.", "无法加载隐私设置。", "無法載入隱私設定。", "개인정보 설정을 불러오지 못했습니다.", "プライバシー設定を読み込めませんでした。"),
    "Privacy setting saved." to listOf("Privacy setting saved.", "Mpangilio wa faragha umehifadhiwa.", "Paramètre de confidentialité enregistré.", "تم حفظ إعداد الخصوصية.", "Definição de privacidade guardada.", "Se guardó la configuración de privacidad.", "隐私设置已保存。", "隱私設定已儲存。", "개인정보 설정을 저장했습니다.", "プライバシー設定を保存しました。"),
    "Your privacy setting couldn't be saved." to listOf("Your privacy setting couldn't be saved.", "Mpangilio wako wa faragha haukuweza kuhifadhiwa.", "Impossible d’enregistrer votre paramètre de confidentialité.", "تعذر حفظ إعداد الخصوصية.", "Não foi possível guardar a tua definição de privacidade.", "No se pudo guardar tu configuración de privacidad.", "无法保存隐私设置。", "無法儲存隱私設定。", "개인정보 설정을 저장하지 못했습니다.", "プライバシー設定を保存できませんでした。"),
    "Sign out failed. Please try again." to listOf("Sign out failed. Please try again.", "Kuondoka kumeshindikana. Tafadhali jaribu tena.", "Échec de la déconnexion. Veuillez réessayer.", "فشل تسجيل الخروج. يرجى المحاولة مرة أخرى.", "Falha ao terminar sessão. Tenta novamente.", "No se pudo cerrar sesión. Inténtalo de nuevo.", "退出登录失败。请重试。", "登出失敗。請再試一次。", "로그아웃에 실패했습니다. 다시 시도하세요.", "ログアウトできませんでした。もう一度お試しください。"),
    "Profile saved." to listOf("Profile saved.", "Wasifu umehifadhiwa.", "Profil enregistré.", "تم حفظ الملف الشخصي.", "Perfil guardado.", "Perfil guardado.", "个人资料已保存。", "個人檔案已儲存。", "프로필을 저장했습니다.", "プロフィールを保存しました。"),
    "That username couldn't be saved. Try another one." to listOf("That username couldn't be saved. Try another one.", "Jina hilo la mtumiaji halikuweza kuhifadhiwa. Jaribu jingine.", "Impossible d’enregistrer ce nom d’utilisateur. Essayez-en un autre.", "تعذر حفظ اسم المستخدم هذا. جرّب اسمًا آخر.", "Não foi possível guardar esse nome de utilizador. Tenta outro.", "No se pudo guardar ese nombre de usuario. Prueba con otro.", "无法保存该用户名。请尝试其他用户名。", "無法儲存此使用者名稱。請嘗試其他名稱。", "해당 사용자 이름을 저장할 수 없습니다. 다른 이름을 시도하세요.", "そのユーザー名を保存できませんでした。別の名前をお試しください。"),
    "Username setup failed. Check your connection and try again." to listOf("Username setup failed. Check your connection and try again.", "Kuweka jina la mtumiaji kumeshindikana. Angalia muunganisho kisha ujaribu tena.", "Échec de la configuration du nom d’utilisateur. Vérifiez votre connexion et réessayez.", "تعذر إعداد اسم المستخدم. تحقق من اتصالك وحاول مرة أخرى.", "Falha ao definir o nome de utilizador. Verifica a ligação e tenta novamente.", "No se pudo configurar el nombre de usuario. Comprueba la conexión e inténtalo de nuevo.", "用户名设置失败。请检查网络连接后重试。", "使用者名稱設定失敗。請檢查網路連線後再試一次。", "사용자 이름 설정에 실패했습니다. 연결을 확인하고 다시 시도하세요.", "ユーザー名を設定できませんでした。接続を確認して、もう一度お試しください。"),
    "Calling" to listOf("Calling", "Inapiga", "Appel en cours", "جارٍ الاتصال", "A chamar", "Llamando", "正在呼叫", "正在撥打", "전화 거는 중", "発信中"),
    "Connecting" to listOf("Connecting", "Inaunganisha", "Connexion…", "جارٍ الاتصال", "A ligar…", "Conectando…", "正在连接", "正在連線", "연결 중", "接続中")
)

private fun appTextCommonPart8(): Map<String, List<String>> = mapOf(
    "Connected" to listOf("Connected", "Imeunganishwa", "Connecté", "متصل", "Ligado", "Conectado", "已连接", "已連線", "연결됨", "接続済み"),
    "Reconnecting" to listOf("Reconnecting", "Inaunganisha tena", "Reconnexion…", "جارٍ إعادة الاتصال", "A restabelecer ligação…", "Reconectando…", "正在重新连接", "正在重新連線", "다시 연결 중", "再接続中"),
    "Choose your username" to listOf("Choose your username", "Chagua jina lako la mtumiaji", "Choisissez votre nom d’utilisateur", "اختر اسم المستخدم", "Escolhe o teu nome de utilizador", "Elige tu nombre de usuario", "选择你的用户名", "選擇你的使用者名稱", "사용자 이름 선택", "ユーザー名を選択"),
    "Your username is required before you can use HangOwler. Use 3–24 letters, numbers or underscores. Your email stays private." to listOf("Your username is required before you can use HangOwler. Use 3–24 letters, numbers or underscores. Your email stays private.", "Unahitaji jina la mtumiaji kabla ya kutumia HangOwler. Tumia herufi, nambari au alama ya chini 3–24. Barua pepe yako ni ya faragha.", "Un nom d’utilisateur est obligatoire pour utiliser HangOwler. Utilisez 3 à 24 lettres, chiffres ou traits de soulignement. Votre e-mail reste privé.", "اسم المستخدم مطلوب قبل استخدام HangOwler. استخدم من 3 إلى 24 حرفًا أو رقمًا أو شرطة سفلية. بريدك الإلكتروني خاص.", "É obrigatório escolher um nome de utilizador antes de usar o HangOwler. Usa 3 a 24 letras, números ou underscores. O teu e-mail é privado.", "Debes elegir un nombre de usuario para usar HangOwler. Usa entre 3 y 24 letras, números o guiones bajos. Tu correo es privado.", "使用 HangOwler 前必须设置用户名。请使用 3–24 个字母、数字或下划线。你的邮箱是私密的。", "使用 HangOwler 前必須設定使用者名稱。請使用 3–24 個字母、數字或底線。你的電子郵件是私密的。", "HangOwler를 사용하려면 사용자 이름이 필요합니다. 영문자, 숫자 또는 밑줄을 3~24자로 사용하세요. 이메일은 비공개입니다.", "HangOwlerを利用するにはユーザー名が必要です。英字、数字、アンダースコアを3〜24文字で入力してください。メールアドレスは非公開です。"),
    "Could not get a current location. Check that Location is enabled and try again." to listOf("Could not get a current location. Check that Location is enabled and try again.", "Haikuweza kupata eneo la sasa. Hakikisha huduma ya Mahali imewashwa kisha ujaribu tena.", "Impossible d’obtenir votre position actuelle. Vérifiez que la localisation est activée et réessayez.", "تعذر تحديد موقعك الحالي. تحقق من تفعيل الموقع وحاول مرة أخرى.", "Não foi possível obter a localização atual. Confirma se a localização está ativada e tenta novamente.", "No se pudo obtener la ubicación actual. Comprueba que la ubicación esté activada e inténtalo de nuevo.", "无法获取当前位置。请检查是否已开启定位服务，然后重试。", "無法取得目前位置。請確認定位功能已開啟，然後再試一次。", "현재 위치를 가져오지 못했습니다. 위치 서비스가 켜져 있는지 확인하고 다시 시도하세요.", "現在地を取得できませんでした。位置情報が有効か確認して、もう一度お試しください。"),
    "Your location is shared for up to 60 minutes." to listOf("Your location is shared for up to 60 minutes.", "Eneo lako limeshirikiwa kwa hadi dakika 60.", "Votre position est partagée pendant 60 minutes maximum.", "تمت مشاركة موقعك لمدة تصل إلى 60 دقيقة.", "A tua localização é partilhada por até 60 minutos.", "Tu ubicación se comparte durante un máximo de 60 minutos.", "你的位置最多共享 60 分钟。", "你的位置最多分享 60 分鐘。", "현재 위치가 최대 60분 동안 공유됩니다.", "現在地は最大60分間共有されます。"),
    "Location permission was declined. No location was shared." to listOf("Location permission was declined. No location was shared.", "Ruhusa ya eneo imekataliwa. Hakuna eneo lililoshirikiwa.", "L’autorisation de localisation a été refusée. Aucune position n’a été partagée.", "تم رفض إذن الموقع. لم تتم مشاركة أي موقع.", "A permissão de localização foi recusada. Nenhuma localização foi partilhada.", "Se rechazó el permiso de ubicación. No se compartió ninguna ubicación.", "定位权限已被拒绝。未共享任何位置。", "定位權限遭到拒絕。未分享任何位置。", "위치 권한이 거부되었습니다. 위치가 공유되지 않았습니다.", "位置情報の許可が拒否されました。位置情報は共有されていません。"),
    "Request sent. Wait for at least one recipient to approve before sharing." to listOf("Request sent. Wait for at least one recipient to approve before sharing.", "Ombi limetumwa. Subiri angalau mpokeaji mmoja aidhinishe kabla ya kushiriki eneo.", "Demande envoyée. Attendez qu’au moins un destinataire l’approuve avant de partager votre position.", "تم إرسال الطلب. انتظر موافقة مستلم واحد على الأقل قبل مشاركة الموقع.", "Pedido enviado. Aguarda que pelo menos um destinatário aprove antes de partilhares a localização.", "Solicitud enviada. Espera a que al menos un destinatario la apruebe antes de compartir la ubicación.", "请求已发送。请等待至少一位接收者批准后再共享位置。", "已送出請求。請至少等待一位接收者核准後再分享位置。", "요청을 보냈습니다. 위치를 공유하기 전에 수신자 한 명 이상이 승인할 때까지 기다리세요.", "リクエストを送信しました。位置情報を共有する前に、少なくとも1人の受信者が承認するまでお待ちください。"),
    "Request declined." to listOf("Request declined.", "Ombi limekataliwa.", "Demande refusée.", "تم رفض الطلب.", "Pedido recusado.", "Solicitud rechazada.", "请求已拒绝。", "請求已拒絕。", "요청이 거부되었습니다.", "リクエストは拒否されました。"),
    "Approved. Their location will appear here if they choose to share." to listOf("Approved. Their location will appear here if they choose to share.", "Imeidhinishwa. Eneo lao litaonekana hapa wakichagua kulishiriki.", "Approuvé. Sa position apparaîtra ici si cette personne choisit de la partager.", "تمت الموافقة. سيظهر موقعهم هنا إذا اختاروا مشاركته.", "Aprovado. A localização dessa pessoa aparecerá aqui se ela optar por partilhá-la.", "Aprobado. Su ubicación aparecerá aquí si decide compartirla.", "已批准。如果对方选择共享，位置将显示在这里。", "已核准。如果對方選擇分享，位置就會顯示在這裡。", "승인되었습니다. 상대방이 공유하기로 선택하면 위치가 여기에 표시됩니다.", "承認されました。相手が共有を選択すると、ここに位置情報が表示されます。"),
    "Location sharing stopped." to listOf("Location sharing stopped.", "Kushiriki eneo kumesimamishwa.", "Le partage de position a été arrêté.", "تم إيقاف مشاركة الموقع.", "A partilha de localização foi interrompida.", "Se detuvo el uso compartido de la ubicación.", "位置共享已停止。", "位置分享已停止。", "위치 공유가 중지되었습니다.", "位置情報の共有を停止しました。"),
    "Couldn't follow this channel. Check your connection and try again." to listOf("Couldn't follow this channel. Check your connection and try again.", "Imeshindikana kufuata chaneli hii. Angalia muunganisho kisha ujaribu tena.", "Impossible de suivre cette chaîne. Vérifiez votre connexion et réessayez.", "تعذرت متابعة هذه القناة. تحقق من اتصالك وحاول مرة أخرى.", "Não foi possível seguir este canal. Verifica a ligação e tenta novamente.", "No se pudo seguir este canal. Comprueba tu conexión e inténtalo de nuevo.", "无法关注此频道。请检查网络连接后重试。", "無法追蹤此頻道。請檢查網路連線後再試一次。", "이 채널을 팔로우하지 못했습니다. 연결을 확인하고 다시 시도하세요.", "このチャンネルをフォローできませんでした。接続を確認して、もう一度お試しください。"),
    "Couldn't leave this channel. Check your connection and try again." to listOf("Couldn't leave this channel. Check your connection and try again.", "Imeshindikana kuondoka kwenye chaneli hii. Angalia muunganisho kisha ujaribu tena.", "Impossible de quitter cette chaîne. Vérifiez votre connexion et réessayez.", "تعذر مغادرة هذه القناة. تحقق من اتصالك وحاول مرة أخرى.", "Não foi possível sair deste canal. Verifica a ligação e tenta novamente.", "No se pudo salir de este canal. Comprueba tu conexión e inténtalo de nuevo.", "无法退出此频道。请检查网络连接后重试。", "無法離開此頻道。請檢查網路連線後再試一次。", "이 채널에서 나가지 못했습니다. 연결을 확인하고 다시 시도하세요.", "このチャンネルから退出できませんでした。接続を確認して、もう一度お試しください。"),
    "Couldn't send the channel invitation. Try again." to listOf("Couldn't send the channel invitation. Try again.", "Imeshindikana kutuma mwaliko wa chaneli. Jaribu tena.", "Impossible d’envoyer l’invitation à la chaîne. Réessayez.", "تعذر إرسال دعوة القناة. حاول مرة أخرى.", "Não foi possível enviar o convite do canal. Tenta novamente.", "No se pudo enviar la invitación al canal. Inténtalo de nuevo.", "无法发送频道邀请。请重试。", "無法傳送頻道邀請。請再試一次。", "채널 초대를 보내지 못했습니다. 다시 시도하세요.", "チャンネルへの招待を送信できませんでした。もう一度お試しください。"),
    "Post was published, but the feed couldn't refresh." to listOf("Post was published, but the feed couldn't refresh.", "Chapisho limechapishwa, lakini mpasho haukuweza kuonyeshwa upya.", "La publication a été publiée, mais le fil n’a pas pu être actualisé.", "تم نشر المنشور، لكن تعذر تحديث الخلاصة.", "A publicação foi publicada, mas não foi possível atualizar o feed.", "La publicación se publicó, pero no se pudo actualizar el feed.", "帖子已发布，但无法刷新动态。", "貼文已發布，但無法重新整理動態。", "게시물이 게시되었지만 피드를 새로 고치지 못했습니다.", "投稿は公開されましたが、フィードを更新できませんでした。"),
    "Couldn't publish the post. Check your connection and try again." to listOf("Couldn't publish the post. Check your connection and try again.", "Imeshindikana kuchapisha chapisho. Angalia muunganisho kisha ujaribu tena.", "Impossible de publier la publication. Vérifiez votre connexion et réessayez.", "تعذر نشر المنشور. تحقق من اتصالك وحاول مرة أخرى.", "Não foi possível publicar a mensagem. Verifica a ligação e tenta novamente.", "No se pudo publicar la publicación. Comprueba tu conexión e inténtalo de nuevo.", "无法发布帖子。请检查网络连接后重试。", "無法發布貼文。請檢查網路連線後再試一次。", "게시물을 게시하지 못했습니다. 연결을 확인하고 다시 시도하세요.", "投稿を公開できませんでした。接続を確認して、もう一度お試しください。"),
    "This user couldn't be unblocked." to listOf("This user couldn't be unblocked.", "Mtumiaji huyu hakuweza kuondolewa kwenye orodha ya waliozuiwa.", "Impossible de débloquer cet utilisateur.", "تعذر إلغاء حظر هذا المستخدم.", "Não foi possível desbloquear este utilizador.", "No se pudo desbloquear a este usuario.", "无法取消屏蔽此用户。", "無法解除封鎖此使用者。", "이 사용자의 차단을 해제하지 못했습니다.", "このユーザーのブロックを解除できませんでした。"),
    "Couldn't create the group. Check your connection and try again." to listOf("Couldn't create the group. Check your connection and try again.", "Imeshindikana kuunda kikundi. Angalia muunganisho kisha ujaribu tena.", "Impossible de créer le groupe. Vérifiez votre connexion et réessayez.", "تعذر إنشاء المجموعة. تحقق من اتصالك وحاول مرة أخرى.", "Não foi possível criar o grupo. Verifica a ligação e tenta novamente.", "No se pudo crear el grupo. Comprueba tu conexión e inténtalo de nuevo.", "无法创建群组。请检查网络连接后重试。", "無法建立群組。請檢查網路連線後再試一次。", "그룹을 만들지 못했습니다. 연결을 확인하고 다시 시도하세요.", "グループを作成できませんでした。接続を確認して、もう一度お試しください。"),
    "Couldn't invite this member. Try again." to listOf("Couldn't invite this member. Try again.", "Imeshindikana kumwalika mwanachama huyu. Jaribu tena.", "Impossible d’inviter ce membre. Réessayez.", "تعذرت دعوة هذا العضو. حاول مرة أخرى.", "Não foi possível convidar este membro. Tenta novamente.", "No se pudo invitar a este miembro. Inténtalo de nuevo.", "无法邀请此成员。请重试。", "無法邀請此成員。請再試一次。", "이 회원을 초대하지 못했습니다. 다시 시도하세요.", "このメンバーを招待できませんでした。もう一度お試しください。"),
    "Getting things ready" to listOf("Getting things ready", "Tunaandaa kila kitu", "Préparation en cours", "جارٍ تجهيز كل شيء", "A preparar tudo", "Preparando todo", "正在准备", "正在準備", "준비 중", "準備しています"),
    "Connecting securely to your account…" to listOf("Connecting securely to your account…", "Inaunganisha akaunti yako kwa usalama…", "Connexion sécurisée à votre compte…", "جارٍ الاتصال بحسابك بأمان…", "A ligar à tua conta em segurança…", "Conectando de forma segura a tu cuenta…", "正在安全连接到账户…", "正在安全連線至你的帳戶…", "계정에 안전하게 연결하는 중…", "アカウントに安全に接続しています…"),
    "Couldn’t load your account" to listOf("Couldn’t load your account", "Imeshindwa kupakia akaunti yako", "Impossible de charger votre compte", "تعذر تحميل حسابك", "Não foi possível carregar a tua conta", "No se pudo cargar tu cuenta", "无法加载你的账户", "無法載入你的帳戶", "계정을 불러오지 못했습니다", "アカウントを読み込めませんでした"),
    "Check your connection and try again." to listOf("Check your connection and try again.", "Angalia muunganisho wako kisha ujaribu tena.", "Vérifiez votre connexion et réessayez.", "تحقق من اتصالك وحاول مرة أخرى.", "Verifica a ligação e tenta novamente.", "Comprueba tu conexión e inténtalo de nuevo.", "请检查网络连接后重试。", "請檢查網路連線後再試一次。", "연결을 확인하고 다시 시도하세요.", "接続を確認して、もう一度お試しください。"),
    "Account unavailable" to listOf("Account unavailable", "Akaunti haipatikani", "Compte indisponible", "الحساب غير متاح", "Conta indisponível", "Cuenta no disponible", "账户不可用", "帳戶無法使用", "계정을 사용할 수 없습니다", "アカウントを利用できません"),
    "Loading conversations" to listOf("Loading conversations", "Inapakia mazungumzo", "Chargement des conversations", "جارٍ تحميل المحادثات", "A carregar conversas", "Cargando conversaciones", "正在加载聊天", "正在載入聊天", "대화를 불러오는 중", "会話を読み込んでいます"),
    "Your account is connected. Getting your chats…" to listOf("Your account is connected. Getting your chats…", "Akaunti yako imeunganishwa. Inatafuta mazungumzo yako…", "Votre compte est connecté. Récupération des conversations…", "تم الاتصال بحسابك. جارٍ جلب محادثاتك…", "A tua conta está ligada. A obter as conversas…", "Tu cuenta está conectada. Cargando tus chats…", "账户已连接。正在获取聊天…", "帳戶已連線。正在取得聊天…", "계정이 연결되었습니다. 대화를 가져오는 중…", "アカウントに接続しました。チャットを取得しています…"),
    "Chats aren’t ready" to listOf("Chats aren’t ready", "Mazungumzo hayako tayari", "Les discussions ne sont pas prêtes", "المحادثات غير جاهزة", "As conversas ainda não estão prontas", "Los chats aún no están listos", "聊天尚未准备好", "聊天尚未就緒", "대화가 아직 준비되지 않았습니다", "チャットの準備ができていません"),
    "We couldn’t retrieve your conversations." to listOf("We couldn’t retrieve your conversations.", "Hatukuweza kupata mazungumzo yako.", "Nous n’avons pas pu récupérer vos conversations.", "تعذر استرداد محادثاتك.", "Não foi possível obter as tuas conversas.", "No pudimos recuperar tus conversaciones.", "无法获取你的聊天记录。", "無法取得你的聊天內容。", "대화를 가져오지 못했습니다.", "会話を取得できませんでした。"),
    "Chats unavailable" to listOf("Chats unavailable", "Mazungumzo hayapatikani", "Discussions indisponibles", "المحادثات غير متاحة", "Conversas indisponíveis", "Chats no disponibles", "聊天不可用", "聊天無法使用", "대화를 사용할 수 없습니다", "チャットを利用できません"),
    "Channels couldn’t load" to listOf("Channels couldn’t load", "Chaneli hazikuweza kupakiwa", "Impossible de charger les chaînes", "تعذر تحميل القنوات", "Não foi possível carregar os canais", "No se pudieron cargar los canales", "无法加载频道", "無法載入頻道", "채널을 불러오지 못했습니다", "チャンネルを読み込めませんでした"),
    "No channels yet" to listOf("No channels yet", "Bado hakuna chaneli", "Aucune chaîne pour le moment", "لا توجد قنوات بعد", "Ainda não há canais", "Aún no hay canales", "暂无频道", "尚無頻道", "아직 채널이 없습니다", "チャンネルはまだありません"),
    "Create a channel or check back later." to listOf("Create a channel or check back later.", "Unda chaneli au urudi baadaye.", "Créez une chaîne ou revenez plus tard.", "أنشئ قناة أو تحقق مرة أخرى لاحقًا.", "Cria um canal ou volta mais tarde.", "Crea un canal o vuelve más tarde.", "创建频道或稍后再来查看。", "建立頻道或稍後再回來查看。", "채널을 만들거나 나중에 다시 확인하세요.", "チャンネルを作成するか、後でもう一度確認してください。"),
    "Posts couldn’t load" to listOf("Posts couldn’t load", "Machapisho hayakuweza kupakiwa", "Impossible de charger les publications", "تعذر تحميل المنشورات", "Não foi possível carregar as publicações", "No se pudieron cargar las publicaciones", "无法加载帖子", "無法載入貼文", "게시물을 불러오지 못했습니다", "投稿を読み込めませんでした"),
    "No posts yet" to listOf("No posts yet", "Bado hakuna machapisho", "Aucune publication pour le moment", "لا توجد منشورات بعد", "Ainda não há publicações", "Aún no hay publicaciones", "暂无帖子", "尚無貼文", "아직 게시물이 없습니다", "投稿はまだありません"),
    "New channel posts will appear here." to listOf("New channel posts will appear here.", "Machapisho mapya ya chaneli yataonekana hapa.", "Les nouvelles publications de la chaîne apparaîtront ici.", "ستظهر منشورات القناة الجديدة هنا.", "As novas publicações do canal aparecerão aqui.", "Las nuevas publicaciones del canal aparecerán aquí.", "新的频道帖子会显示在这里。", "新的頻道貼文會顯示在這裡。", "새 채널 게시물이 여기에 표시됩니다.", "新しいチャンネル投稿がここに表示されます。")
)

private fun appTextCommonPart9(): Map<String, List<String>> = mapOf(
    "No calls yet" to listOf("No calls yet", "Bado hakuna simu", "Aucun appel pour le moment", "لا توجد مكالمات بعد", "Ainda não há chamadas", "Aún no hay llamadas", "暂无通话", "尚無通話", "아직 통화가 없습니다", "通話履歴はまだありません"),
    "Your call attempts will appear here on this device." to listOf("Your call attempts will appear here on this device.", "Majaribio yako ya kupiga simu yataonekana hapa kwenye kifaa hiki.", "Vos tentatives d’appel apparaîtront ici sur cet appareil.", "ستظهر محاولات الاتصال هنا على هذا الجهاز.", "As tuas tentativas de chamada aparecerão aqui neste dispositivo.", "Tus intentos de llamada aparecerán aquí en este dispositivo.", "你的通话尝试记录会显示在此设备上。", "你的通話嘗試紀錄會顯示在這部裝置上。", "통화 시도 기록이 이 기기에 표시됩니다.", "発信履歴はこの端末に表示されます。"),
    "It’s quiet in here" to listOf("It’s quiet in here", "Hakuna shughuli kwa sasa", "C’est calme ici", "لا توجد محادثات هنا", "Está tudo tranquilo por aqui", "Aquí todo está tranquilo", "这里还很安静", "這裡還很安靜", "아직 조용하네요", "ここにはまだ何もありません"),
    "Your conversations will show up here. Find someone in Contacts to start a chat." to listOf("Your conversations will show up here. Find someone in Contacts to start a chat.", "Mazungumzo yako yataonekana hapa. Tafuta mtu kwenye Mawasiliano ili kuanza gumzo.", "Vos conversations apparaîtront ici. Trouvez quelqu’un dans Contacts pour commencer à discuter.", "ستظهر محادثاتك هنا. ابحث عن شخص في جهات الاتصال لبدء محادثة.", "As tuas conversas aparecerão aqui. Encontra alguém nos Contactos para começar a conversar.", "Tus conversaciones aparecerán aquí. Busca a alguien en Contactos para iniciar un chat.", "你的聊天会显示在这里。前往联系人查找用户并开始聊天。", "你的聊天會顯示在這裡。前往聯絡人尋找對象並開始聊天。", "대화가 여기에 표시됩니다. 연락처에서 사람을 찾아 채팅을 시작하세요.", "会話はここに表示されます。連絡先から相手を探してチャットを始めましょう。"),
    "Loading your profile" to listOf("Loading your profile", "Inapakia wasifu wako", "Chargement de votre profil", "جارٍ تحميل ملفك الشخصي", "A carregar o teu perfil", "Cargando tu perfil", "正在加载个人资料", "正在載入個人資料", "프로필을 불러오는 중", "プロフィールを読み込んでいます"),
    "Fetching your account details…" to listOf("Fetching your account details…", "Inapata taarifa za akaunti yako…", "Récupération des informations de votre compte…", "جارٍ جلب تفاصيل حسابك…", "A obter os dados da tua conta…", "Obteniendo los datos de tu cuenta…", "正在获取账户资料…", "正在取得帳戶資料…", "계정 정보를 가져오는 중…", "アカウント情報を取得しています…"),
    "Profile unavailable" to listOf("Profile unavailable", "Wasifu haupatikani", "Profil indisponible", "الملف الشخصي غير متاح", "Perfil indisponível", "Perfil no disponible", "个人资料不可用", "個人資料無法使用", "프로필을 사용할 수 없습니다", "プロフィールを利用できません"),
    "Sign in to view your profile." to listOf("Sign in to view your profile.", "Ingia ili kuona wasifu wako.", "Connectez-vous pour voir votre profil.", "سجّل الدخول لعرض ملفك الشخصي.", "Inicia sessão para veres o teu perfil.", "Inicia sesión para ver tu perfil.", "登录以查看个人资料。", "登入以查看你的個人資料。", "프로필을 보려면 로그인하세요.", "プロフィールを表示するにはログインしてください。"),
    "Call permission was declined. Allow microphone and camera for video calls in Android settings to call." to listOf("Call permission was declined. Allow microphone and camera for video calls in Android settings to call.", "Ruhusa ya simu imekataliwa. Ruhusu maikrofoni na kamera kwa simu za video kwenye mipangilio ya Android.", "Autorisation d’appel refusée. Autorisez le microphone et la caméra pour les appels vidéo dans les paramètres Android.", "تم رفض إذن الاتصال. اسمح باستخدام الميكروفون والكاميرا لمكالمات الفيديو من إعدادات Android.", "A permissão de chamada foi recusada. Permite o microfone e a câmara para videochamadas nas definições do Android.", "Se rechazó el permiso de llamada. Permite el micrófono y la cámara para videollamadas en los ajustes de Android.", "通话权限已被拒绝。请在 Android 设置中允许麦克风和摄像头，以进行视频通话。", "通話權限遭到拒絕。請在 Android 設定中允許麥克風和相機，以進行視訊通話。", "통화 권한이 거부되었습니다. 영상 통화를 하려면 Android 설정에서 마이크와 카메라를 허용하세요.", "通話の権限が拒否されました。ビデオ通話を行うには、Androidの設定でマイクとカメラを許可してください。"),
    "The other participant couldn't be identified, so calling is unavailable." to listOf("The other participant couldn’t be identified, so calling is unavailable.", "Haikuwezekana kumtambua mshiriki mwingine, kwa hivyo simu haipatikani.", "Impossible d’identifier l’autre participant ; les appels sont indisponibles.", "تعذر تحديد هوية المشارك الآخر، لذا الاتصال غير متاح.", "Não foi possível identificar o outro participante; as chamadas não estão disponíveis.", "No se pudo identificar al otro participante, por lo que las llamadas no están disponibles.", "无法识别另一位参与者，因此无法通话。", "無法識別另一位參與者，因此無法通話。", "다른 참가자를 확인할 수 없어 통화를 사용할 수 없습니다.", "相手の参加者を確認できないため、通話を利用できません。"),
    "This conversation is no longer available. Refresh your chats and try again." to listOf("This conversation is no longer available. Refresh your chats and try again.", "Mazungumzo haya hayapatikani tena. Onyesha upya mazungumzo yako kisha ujaribu tena.", "Cette conversation n’est plus disponible. Actualisez vos discussions et réessayez.", "لم تعد هذه المحادثة متاحة. حدّث محادثاتك وحاول مرة أخرى.", "Esta conversa já não está disponível. Atualiza as conversas e tenta novamente.", "Esta conversación ya no está disponible. Actualiza tus chats e inténtalo de nuevo.", "此聊天已不可用。请刷新聊天列表后重试。", "此聊天已無法使用。請重新整理聊天列表後再試一次。", "이 대화를 더 이상 사용할 수 없습니다. 채팅을 새로고침하고 다시 시도하세요.", "この会話は利用できなくなりました。チャットを更新して、もう一度お試しください。"),
    "Call details couldn't load." to listOf("Call details couldn’t load.", "Maelezo ya simu hayakuweza kupakiwa.", "Impossible de charger les détails de l’appel.", "تعذر تحميل تفاصيل المكالمة.", "Não foi possível carregar os detalhes da chamada.", "No se pudieron cargar los detalles de la llamada.", "无法加载通话详情。", "無法載入通話詳細資料。", "통화 세부정보를 불러오지 못했습니다.", "通話の詳細を読み込めませんでした。"),
    "This file type could not be identified." to listOf("This file type could not be identified.", "Aina ya faili hii haikuweza kutambuliwa.", "Impossible d’identifier ce type de fichier.", "تعذر تحديد نوع هذا الملف.", "Não foi possível identificar este tipo de ficheiro.", "No se pudo identificar este tipo de archivo.", "无法识别此文件类型。", "無法識別此檔案類型。", "파일 형식을 확인할 수 없습니다.", "このファイル形式を識別できませんでした。"),
    "Choose a JPG, PNG, GIF, WebP, MP4, WebM, PDF or text file." to listOf("Choose a JPG, PNG, GIF, WebP, MP4, WebM, PDF or text file.", "Chagua faili la JPG, PNG, GIF, WebP, MP4, WebM, PDF au maandishi.", "Choisissez un fichier JPG, PNG, GIF, WebP, MP4, WebM, PDF ou texte.", "اختر ملف JPG أو PNG أو GIF أو WebP أو MP4 أو WebM أو PDF أو ملفًا نصيًا.", "Escolhe um ficheiro JPG, PNG, GIF, WebP, MP4, WebM, PDF ou de texto.", "Elige un archivo JPG, PNG, GIF, WebP, MP4, WebM, PDF o de texto.", "请选择 JPG、PNG、GIF、WebP、MP4、WebM、PDF 或文本文件。", "請選擇 JPG、PNG、GIF、WebP、MP4、WebM、PDF 或文字檔。", "JPG, PNG, GIF, WebP, MP4, WebM, PDF 또는 텍스트 파일을 선택하세요.", "JPG、PNG、GIF、WebP、MP4、WebM、PDF、またはテキストファイルを選択してください。"),
    "Emoji picker" to listOf("Emoji picker", "Kichagua emoji", "Sélecteur d’émojis", "منتقي الرموز التعبيرية", "Seletor de emojis", "Selector de emojis", "表情选择器", "表情選擇器", "이모지 선택기", "絵文字ピッカー"),
    "Frequently used" to listOf("Frequently used", "Zinazotumika mara nyingi", "Fréquemment utilisés", "المستخدمة مؤخرًا", "Usados frequentemente", "Usados con frecuencia", "常用", "常用", "자주 사용", "よく使う"),
    "Photos and videos" to listOf("Photos and videos", "Picha na video", "Photos et vidéos", "الصور ومقاطع الفيديو", "Fotografias e vídeos", "Fotos y vídeos", "照片和视频", "照片和影片", "사진 및 동영상", "写真と動画"),
    "Add to your message" to listOf("Add to your message", "Ongeza kwenye ujumbe wako", "Ajouter à votre message", "أضف إلى رسالتك", "Adicionar à mensagem", "Añadir a tu mensaje", "添加到消息", "加入訊息", "메시지에 추가", "メッセージに追加"),
    "Choose what you want to share" to listOf("Choose what you want to share", "Chagua unachotaka kushiriki", "Choisissez ce que vous souhaitez partager", "اختر ما تريد مشاركته", "Escolhe o que queres partilhar", "Elige lo que quieres compartir", "选择要分享的内容", "選擇要分享的內容", "공유할 항목을 선택하세요", "共有する内容を選択"),
    "Share images and video clips" to listOf("Share images and video clips", "Shiriki picha na video", "Partagez des images et des vidéos", "شارك الصور ومقاطع الفيديو", "Partilha imagens e vídeos", "Comparte imágenes y vídeos", "分享图片和视频片段", "分享圖片和影片", "이미지와 동영상 공유", "画像や動画を共有"),
    "Choose a document or other file" to listOf("Choose a document or other file", "Chagua hati au faili jingine", "Choisissez un document ou un autre fichier", "اختر مستندًا أو ملفًا آخر", "Escolhe um documento ou outro ficheiro", "Elige un documento u otro archivo", "选择文档或其他文件", "選擇文件或其他檔案", "문서 또는 다른 파일 선택", "ドキュメントまたはその他のファイルを選択"),
    "Files and documents" to listOf("Files and documents", "Faili na nyaraka", "Fichiers et documents", "الملفات والمستندات", "Ficheiros e documentos", "Archivos y documentos", "文件和文档", "檔案與文件", "파일 및 문서", "ファイルとドキュメント"),
    "Attachments must be 1 MB or smaller." to listOf("Attachments must be 1 MB or smaller.", "Viambatisho lazima viwe na ukubwa wa MB 1 au chini.", "Les pièces jointes doivent faire 1 Mo maximum.", "يجب ألا يتجاوز حجم المرفقات 1 ميغابايت.", "Os anexos têm de ter 1 MB ou menos.", "Los archivos adjuntos deben ocupar 1 MB o menos.", "附件大小必须不超过 1 MB。", "附件大小必須為 1 MB 或以下。", "첨부 파일은 1MB 이하여야 합니다.", "添付ファイルは1 MB以下である必要があります。"),
    "Could not open this file." to listOf("Could not open this file.", "Faili hili halikuweza kufunguliwa.", "Impossible d’ouvrir ce fichier.", "تعذر فتح هذا الملف.", "Não foi possível abrir este ficheiro.", "No se pudo abrir este archivo.", "无法打开此文件。", "無法開啟此檔案。", "이 파일을 열 수 없습니다.", "このファイルを開けませんでした。"),
    "Could not attach this file." to listOf("Could not attach this file.", "Faili hili halikuweza kuambatishwa.", "Impossible de joindre ce fichier.", "تعذر إرفاق هذا الملف.", "Não foi possível anexar este ficheiro.", "No se pudo adjuntar este archivo.", "无法附加此文件。", "無法附加此檔案。", "이 파일을 첨부할 수 없습니다.", "このファイルを添付できませんでした。"),
    "Disappearing messages updated:" to listOf("Disappearing messages updated:", "Mipangilio ya ujumbe unaopotea imesasishwa:", "Les messages éphémères ont été mis à jour :", "تم تحديث إعدادات الرسائل المختفية:", "As mensagens temporárias foram atualizadas:", "Se actualizó la configuración de mensajes temporales:", "阅后即焚消息设置已更新：", "自動消失訊息設定已更新：", "사라지는 메시지 설정이 업데이트되었습니다:", "消えるメッセージの設定を更新しました："),
    "Message action failed. Try again." to listOf("Message action failed. Try again.", "Kitendo cha ujumbe kimeshindwa. Jaribu tena.", "L’action sur le message a échoué. Réessayez.", "تعذر تنفيذ الإجراء على الرسالة. حاول مرة أخرى.", "A ação da mensagem falhou. Tenta novamente.", "La acción del mensaje ha fallado. Inténtalo de nuevo.", "消息操作失败。请重试。", "訊息操作失敗。請再試一次。", "메시지 작업에 실패했습니다. 다시 시도하세요.", "メッセージ操作に失敗しました。もう一度お試しください。"),
    "Mark as read failed. Try again." to listOf("Mark as read failed. Try again.", "Imeshindikana kuweka alama kuwa imesomwa. Jaribu tena.", "Impossible de marquer comme lu. Réessayez.", "تعذر تحديد الرسالة كمقروءة. حاول مرة أخرى.", "Não foi possível marcar como lida. Tenta novamente.", "No se pudo marcar como leído. Inténtalo de nuevo.", "标记为已读失败。请重试。", "標示為已讀失敗。請再試一次。", "읽음으로 표시하지 못했습니다. 다시 시도하세요.", "既読にできませんでした。もう一度お試しください。"),
    "Clear read status failed. Try again." to listOf("Clear read status failed. Try again.", "Imeshindikana kuondoa hali ya kusomwa. Jaribu tena.", "Impossible d’effacer l’état de lecture. Réessayez.", "تعذر مسح حالة القراءة. حاول مرة أخرى.", "Não foi possível limpar o estado de leitura. Tenta novamente.", "No se pudo borrar el estado de lectura. Inténtalo de nuevo.", "清除已读状态失败。请重试。", "清除已讀狀態失敗。請再試一次。", "읽음 상태를 지우지 못했습니다. 다시 시도하세요.", "既読状態を解除できませんでした。もう一度お試しください。"),
    "Network request failed. Check your connection and try again." to listOf("Network request failed. Check your connection and try again.", "Ombi la mtandao limeshindwa. Angalia muunganisho wako kisha ujaribu tena.", "La requête réseau a échoué. Vérifiez votre connexion et réessayez.", "فشل طلب الشبكة. تحقق من اتصالك وحاول مرة أخرى.", "O pedido de rede falhou. Verifica a ligação e tenta novamente.", "La solicitud de red falló. Comprueba tu conexión e inténtalo de nuevo.", "网络请求失败。请检查网络连接后重试。", "網路要求失敗。請檢查連線後再試一次。", "네트워크 요청에 실패했습니다. 연결을 확인하고 다시 시도하세요.", "ネットワークリクエストに失敗しました。接続を確認して、もう一度お試しください。"),
    "Your session has expired. Sign in again." to listOf("Your session has expired. Sign in again.", "Kipindi chako cha kuingia kimeisha. Ingia tena.", "Votre session a expiré. Reconnectez-vous.", "انتهت صلاحية جلستك. سجّل الدخول مرة أخرى.", "A tua sessão expirou. Inicia sessão novamente.", "Tu sesión ha caducado. Vuelve a iniciar sesión.", "登录会话已过期。请重新登录。", "登入工作階段已逾期。請重新登入。", "세션이 만료되었습니다. 다시 로그인하세요.", "セッションの有効期限が切れました。もう一度ログインしてください。"),
    "You don’t have permission to do that." to listOf("You don’t have permission to do that.", "Huna ruhusa ya kufanya hivyo.", "Vous n’avez pas l’autorisation d’effectuer cette action.", "ليس لديك إذن لتنفيذ ذلك.", "Não tens permissão para fazer isso.", "No tienes permiso para hacer eso.", "你没有权限执行此操作。", "你沒有權限執行此操作。", "이 작업을 수행할 권한이 없습니다.", "この操作を行う権限がありません。"),
    "This item could not be found. Refresh and try again." to listOf("This item could not be found. Refresh and try again.", "Kipengee hiki hakikupatikana. Onyesha upya kisha ujaribu tena.", "Élément introuvable. Actualisez et réessayez.", "تعذر العثور على هذا العنصر. حدّث الصفحة وحاول مرة أخرى.", "Não foi possível encontrar este item. Atualiza e tenta novamente.", "No se encontró este elemento. Actualiza e inténtalo de nuevo.", "找不到此项目。请刷新后重试。", "找不到此項目。請重新整理後再試一次。", "항목을 찾을 수 없습니다. 새로고침한 후 다시 시도하세요.", "この項目が見つかりません。更新して、もう一度お試しください。"),
    "The service is temporarily unavailable. Try again shortly." to listOf("The service is temporarily unavailable. Try again shortly.", "Huduma haipatikani kwa muda. Jaribu tena baada ya muda mfupi.", "Le service est temporairement indisponible. Réessayez bientôt.", "الخدمة غير متاحة مؤقتًا. حاول مرة أخرى بعد قليل.", "O serviço está temporariamente indisponível. Tenta novamente em breve.", "El servicio no está disponible temporalmente. Inténtalo de nuevo en breve.", "服务暂时不可用。请稍后重试。", "服務暫時無法使用。請稍後再試一次。", "서비스를 일시적으로 사용할 수 없습니다. 잠시 후 다시 시도하세요.", "サービスは一時的に利用できません。しばらくしてからもう一度お試しください。"),
    "The request was rejected. Check your details and try again." to listOf("The request was rejected. Check your details and try again.", "Ombi limekataliwa. Angalia maelezo yako kisha ujaribu tena.", "La demande a été refusée. Vérifiez vos informations et réessayez.", "تم رفض الطلب. تحقق من بياناتك وحاول مرة أخرى.", "O pedido foi rejeitado. Verifica os teus dados e tenta novamente.", "La solicitud fue rechazada. Comprueba tus datos e inténtalo de nuevo.", "请求被拒绝。请检查填写的信息后重试。", "要求遭到拒絕。請檢查資料後再試一次。", "요청이 거부되었습니다. 입력한 정보를 확인하고 다시 시도하세요.", "リクエストが拒否されました。入力内容を確認して、もう一度お試しください。")
)

private fun appTextCommonPart10(): Map<String, List<String>> = mapOf(
    "Group report submitted." to listOf("Group report submitted.", "Ripoti ya kundi imetumwa.", "Le signalement du groupe a été envoyé.", "تم إرسال بلاغ المجموعة.", "A denúncia do grupo foi enviada.", "Se ha enviado el informe del grupo.", "群组举报已提交。", "群組檢舉已送出。", "그룹 신고가 제출되었습니다.", "グループの報告を送信しました。"),
    "Chat created, but its conversation ID was missing." to listOf("Chat created, but its conversation ID was missing.", "Mazungumzo yameundwa, lakini kitambulisho chake hakikupatikana.", "La discussion a été créée, mais son identifiant est introuvable.", "تم إنشاء المحادثة، لكن معرّفها غير موجود.", "A conversa foi criada, mas falta o respetivo identificador.", "Se creó el chat, pero falta su identificador.", "聊天已创建，但缺少会话 ID。", "聊天已建立，但缺少對話 ID。", "채팅이 생성되었지만 대화 ID가 없습니다.", "チャットは作成されましたが、会話IDがありません。"),
    "Group created, but its ID was missing." to listOf("Group created, but its ID was missing.", "Kundi limeundwa, lakini kitambulisho chake hakikupatikana.", "Le groupe a été créé, mais son identifiant est introuvable.", "تم إنشاء المجموعة، لكن معرّفها غير موجود.", "O grupo foi criado, mas falta o respetivo identificador.", "Se creó el grupo, pero falta su identificador.", "群组已创建，但缺少群组 ID。", "群組已建立，但缺少群組 ID。", "그룹이 생성되었지만 그룹 ID가 없습니다.", "グループは作成されましたが、グループIDがありません。"),
    "An account already exists with this email. Sign in instead." to listOf("An account already exists with this email. Sign in instead.", "Tayari kuna akaunti yenye barua pepe hii. Ingia badala yake.", "Un compte existe déjà avec cette adresse e-mail. Connectez-vous plutôt.", "يوجد حساب بالفعل بهذا البريد الإلكتروني. سجّل الدخول بدلًا من ذلك.", "Já existe uma conta com este e-mail. Inicia sessão.", "Ya existe una cuenta con este correo. Inicia sesión.", "此邮箱已注册账户。请直接登录。", "此電子郵件已有帳戶。請改為登入。", "이 이메일로 등록된 계정이 있습니다. 로그인하세요.", "このメールアドレスのアカウントは既に存在します。ログインしてください。"),
    "Choose a stronger password with at least 6 characters." to listOf("Choose a stronger password with at least 6 characters.", "Chagua nenosiri imara lenye angalau herufi 6.", "Choisissez un mot de passe plus robuste d’au moins 6 caractères.", "اختر كلمة مرور أقوى تتكون من 6 أحرف على الأقل.", "Escolhe uma palavra-passe mais forte com pelo menos 6 caracteres.", "Elige una contraseña más segura de al menos 6 caracteres.", "请设置至少包含 6 个字符的更强密码。", "請設定至少包含 6 個字元的更強密碼。", "6자 이상으로 더 강력한 비밀번호를 선택하세요.", "6文字以上のより強いパスワードを設定してください。"),
    "Email or password is incorrect. Check your details and try again." to listOf("Email or password is incorrect. Check your details and try again.", "Barua pepe au nenosiri si sahihi. Angalia taarifa zako kisha ujaribu tena.", "L’adresse e-mail ou le mot de passe est incorrect. Vérifiez vos informations et réessayez.", "البريد الإلكتروني أو كلمة المرور غير صحيحة. تحقق من بياناتك وحاول مرة أخرى.", "O e-mail ou a palavra-passe está incorreto. Verifica os dados e tenta novamente.", "El correo o la contraseña son incorrectos. Comprueba los datos e inténtalo de nuevo.", "邮箱或密码不正确。请检查信息后重试。", "電子郵件或密碼不正確。請檢查資料後再試一次。", "이메일 또는 비밀번호가 올바르지 않습니다. 정보를 확인하고 다시 시도하세요.", "メールアドレスまたはパスワードが正しくありません。入力内容を確認して、もう一度お試しください。"),
    "This account has been disabled. Contact support." to listOf("This account has been disabled. Contact support.", "Akaunti hii imezimwa. Wasiliana na usaidizi.", "Ce compte a été désactivé. Contactez l’assistance.", "تم تعطيل هذا الحساب. تواصل مع الدعم.", "Esta conta foi desativada. Contacta o suporte.", "Esta cuenta se ha inhabilitado. Contacta con soporte.", "此账户已停用。请联系支持团队。", "此帳戶已停用。請聯絡支援團隊。", "이 계정은 비활성화되었습니다. 지원팀에 문의하세요.", "このアカウントは無効になっています。サポートにお問い合わせください。"),
    "Too many attempts. Wait a little and try again." to listOf("Too many attempts. Wait a little and try again.", "Majaribio yamezidi. Subiri kidogo kisha ujaribu tena.", "Trop de tentatives. Patientez un peu et réessayez.", "محاولات كثيرة جدًا. انتظر قليلًا ثم حاول مرة أخرى.", "Demasiadas tentativas. Aguarda um pouco e tenta novamente.", "Demasiados intentos. Espera un poco e inténtalo de nuevo.", "尝试次数过多。请稍等片刻后重试。", "嘗試次數過多。請稍候再試一次。", "시도 횟수가 너무 많습니다. 잠시 기다린 후 다시 시도하세요.", "試行回数が多すぎます。しばらく待ってからもう一度お試しください。"),
    "Email and password sign-in is not enabled for this Firebase project." to listOf("Email and password sign-in is not enabled for this Firebase project.", "Kuingia kwa barua pepe na nenosiri hakujawashwa kwenye mradi huu wa Firebase.", "La connexion par e-mail et mot de passe n’est pas activée pour ce projet Firebase.", "تسجيل الدخول بالبريد الإلكتروني وكلمة المرور غير مفعّل في مشروع Firebase هذا.", "O início de sessão por e-mail e palavra-passe não está ativado neste projeto Firebase.", "El inicio de sesión con correo y contraseña no está habilitado en este proyecto de Firebase.", "此 Firebase 项目尚未启用邮箱和密码登录。", "此 Firebase 專案尚未啟用電子郵件與密碼登入。", "이 Firebase 프로젝트에서는 이메일 및 비밀번호 로그인이 사용 설정되어 있지 않습니다.", "この Firebase プロジェクトではメールアドレスとパスワードによるログインが有効になっていません。"),
    "Username or password is incorrect. Check your details and try again." to listOf("Username or password is incorrect. Check your details and try again.", "Jina la mtumiaji au nenosiri si sahihi. Angalia taarifa zako kisha ujaribu tena.", "Le nom d’utilisateur ou le mot de passe est incorrect. Vérifiez vos informations et réessayez.", "اسم المستخدم أو كلمة المرور غير صحيحة. تحقق من بياناتك وحاول مرة أخرى.", "O nome de utilizador ou a palavra-passe está incorreto. Verifica os dados e tenta novamente.", "El nombre de usuario o la contraseña son incorrectos. Comprueba los datos e inténtalo de nuevo.", "用户名或密码不正确。请检查信息后重试。", "使用者名稱或密碼不正確。請檢查資料後再試一次。", "사용자 이름 또는 비밀번호가 올바르지 않습니다. 정보를 확인하고 다시 시도하세요.", "ユーザー名またはパスワードが正しくありません。入力内容を確認して、もう一度お試しください。"),
    "This channel action couldn’t be completed. Try again." to listOf("This channel action couldn’t be completed. Try again.", "Kitendo hiki cha chaneli hakikuweza kukamilika. Jaribu tena.", "Cette action sur la chaîne n’a pas pu aboutir. Réessayez.", "تعذر إكمال هذا الإجراء في القناة. حاول مرة أخرى.", "Não foi possível concluir esta ação no canal. Tenta novamente.", "No se pudo completar esta acción del canal. Inténtalo de nuevo.", "无法完成此频道操作。请重试。", "無法完成此頻道操作。請再試一次。", "채널 작업을 완료하지 못했습니다. 다시 시도하세요.", "このチャンネル操作を完了できませんでした。もう一度お試しください。"),
    "Location sharing couldn’t be updated. Try again." to listOf("Location sharing couldn’t be updated. Try again.", "Mipangilio ya kushiriki eneo haikuweza kusasishwa. Jaribu tena.", "Le partage de position n’a pas pu être mis à jour. Réessayez.", "تعذر تحديث مشاركة الموقع. حاول مرة أخرى.", "Não foi possível atualizar a partilha de localização. Tenta novamente.", "No se pudo actualizar el uso compartido de la ubicación. Inténtalo de nuevo.", "无法更新位置共享。请重试。", "無法更新位置分享。請再試一次。", "위치 공유를 업데이트하지 못했습니다. 다시 시도하세요.", "位置情報の共有を更新できませんでした。もう一度お試しください。"),
    "Calls are unavailable right now. Try again later." to listOf("Calls are unavailable right now. Try again later.", "Simu hazipatikani kwa sasa. Jaribu tena baadaye.", "Les appels sont indisponibles pour le moment. Réessayez plus tard.", "المكالمات غير متاحة حاليًا. حاول مرة أخرى لاحقًا.", "As chamadas não estão disponíveis neste momento. Tenta novamente mais tarde.", "Las llamadas no están disponibles ahora. Inténtalo más tarde.", "目前无法使用通话功能。请稍后重试。", "目前無法使用通話功能。請稍後再試一次。", "현재 통화를 사용할 수 없습니다. 나중에 다시 시도하세요.", "現在、通話を利用できません。後でもう一度お試しください。"),
    "This action isn’t available right now. Check your details and try again." to listOf("This action isn’t available right now. Check your details and try again.", "Kitendo hiki hakipatikani kwa sasa. Angalia taarifa zako kisha ujaribu tena.", "Cette action n’est pas disponible pour le moment. Vérifiez vos informations et réessayez.", "هذا الإجراء غير متاح حاليًا. تحقق من بياناتك وحاول مرة أخرى.", "Esta ação não está disponível neste momento. Verifica os dados e tenta novamente.", "Esta acción no está disponible ahora. Comprueba los datos e inténtalo de nuevo.", "目前无法执行此操作。请检查信息后重试。", "目前無法執行此操作。請檢查資料後再試一次。", "현재 이 작업을 사용할 수 없습니다. 정보를 확인하고 다시 시도하세요.", "現在この操作は利用できません。入力内容を確認して、もう一度お試しください。"),
    "Download" to listOf("Download", "Pakua", "Télécharger", "تنزيل", "Baixar", "Descargar", "下载", "下載", "다운로드", "ダウンロード"),
    "HangOwler message" to listOf("HangOwler message", "Ujumbe wa HangOwler", "Message HangOwler", "رسالة HangOwler", "Mensagem HangOwler", "Mensaje de HangOwler", "HangOwler 消息", "HangOwler 訊息", "HangOwler 메시지", "HangOwler メッセージ"),
    "Uploading" to listOf("Uploading", "Inapakia", "Envoi en cours", "جارٍ الرفع", "Enviando", "Subiendo", "正在上传", "正在上傳", "업로드 중", "アップロード中"),
    "3–24 letters, numbers or underscores" to listOf("3–24 letters, numbers or underscores", "Herufi, nambari au mistari ya chini 3–24", "3 à 24 lettres, chiffres ou traits de soulignement", "من 3 إلى 24 حرفًا أو رقمًا أو شرطة سفلية", "3 a 24 letras, números ou sublinhados", "De 3 a 24 letras, números o guiones bajos", "3–24 个字母、数字或下划线", "3–24 個字母、數字或底線", "3~24자의 영문자, 숫자 또는 밑줄", "英字・数字・アンダースコアを 3～24 文字"),
    "HangOwler update available" to listOf("HangOwler update available", "Sasisho la HangOwler linapatikana", "Mise à jour HangOwler disponible", "يتوفر تحديث لـ HangOwler", "Atualização do HangOwler disponível", "Actualización de HangOwler disponible", "HangOwler 有可用更新", "HangOwler 有可用更新", "HangOwler 업데이트 사용 가능", "HangOwler のアップデートがあります"),
    "Update now" to listOf("Update now", "Sasisha sasa", "Mettre à jour", "التحديث الآن", "Atualizar agora", "Actualizar ahora", "立即更新", "立即更新", "지금 업데이트", "今すぐ更新"),
    "Later" to listOf("Later", "Baadaye", "Plus tard", "لاحقًا", "Mais tarde", "Más tarde", "稍后", "稍後", "나중에", "後で"),
    "Version %s is ready." to listOf("Version %s is ready.", "Toleo la %s liko tayari.", "La version %s est prête.", "الإصدار %s جاهز.", "A versão %s está pronta.", "La versión %s está lista.", "版本 %s 已就绪。", "版本 %s 已準備就緒。", "버전 %s 설치 준비가 완료되었습니다.", "バージョン %s の準備ができました。"),
    "Version %s is available" to listOf("Version %s is available", "Toleo la %s linapatikana", "La version %s est disponible", "الإصدار %s متاح", "A versão %s está disponível", "La versión %s está disponible", "版本 %s 可用", "版本 %s 可用", "버전 %s 사용 가능", "バージョン %s が利用可能です"),
    "Preparing secure download…" to listOf("Preparing secure download…", "Inaandaa upakuaji salama…", "Préparation du téléchargement sécurisé…", "جارٍ تجهيز التنزيل الآمن…", "A preparar a transferência segura…", "Preparando la descarga segura…", "正在准备安全下载…", "正在準備安全下載…", "안전한 다운로드를 준비하는 중…", "安全なダウンロードを準備中…"),
    "Downloading: %s%" to listOf("Downloading: %s%", "Inapakua: %s%", "Téléchargement : %s%", "جارٍ التنزيل: %s%", "A transferir: %s%", "Descargando: %s%", "正在下载：%s%", "正在下載：%s%", "다운로드 중: %s%", "ダウンロード中: %s%"),
    "Allow HangOwler to install updates, return here, then tap Update now again." to listOf("Allow HangOwler to install updates, return here, then tap Update now again.", "Ruhusu HangOwler kusakinisha masasisho, rudi hapa, kisha gusa Sasisha sasa tena.", "Autorisez HangOwler à installer les mises à jour, revenez ici, puis touchez de nouveau Mettre à jour.", "اسمح لـ HangOwler بتثبيت التحديثات، ثم عد إلى هنا واضغط على «التحديث الآن» مرة أخرى.", "Permita que o HangOwler instale atualizações, volte aqui e toque novamente em Atualizar agora.", "Permite que HangOwler instale actualizaciones, vuelve aquí y toca Actualizar ahora otra vez.", "请允许 HangOwler 安装更新，返回此处后再次点按“立即更新”。", "請允許 HangOwler 安裝更新，返回此處後再次點選「立即更新」。", "HangOwler가 업데이트를 설치하도록 허용한 뒤 이 화면으로 돌아와 ‘지금 업데이트’를 다시 누르세요.", "HangOwler によるアップデートのインストールを許可し、ここに戻って「今すぐ更新」をもう一度タップしてください。"),
    "Allow HangOwler to install updates, then tap Install again." to listOf("Allow HangOwler to install updates, then tap Install again.", "Ruhusu HangOwler kusakinisha masasisho, kisha gusa Sakinisha tena.", "Autorisez HangOwler à installer les mises à jour, puis touchez de nouveau Installer.", "اسمح لـ HangOwler بتثبيت التحديثات ثم اضغط على «تثبيت» مرة أخرى.", "Permita que o HangOwler instale atualizações e toque novamente em Instalar.", "Permite que HangOwler instale actualizaciones y toca Instalar otra vez.", "请允许 HangOwler 安装更新，然后再次点按“安装”。", "請允許 HangOwler 安裝更新，然後再次點選「安裝」。", "HangOwler가 업데이트를 설치하도록 허용한 뒤 ‘설치’를 다시 누르세요.", "HangOwler によるアップデートのインストールを許可してから、「インストール」をもう一度タップしてください。"),
    "Could not download the update." to listOf("Could not download the update.", "Imeshindikana kupakua sasisho.", "Impossible de télécharger la mise à jour.", "تعذّر تنزيل التحديث.", "Não foi possível transferir a atualização.", "No se pudo descargar la actualización.", "无法下载更新。", "無法下載更新。", "업데이트를 다운로드하지 못했습니다.", "アップデートをダウンロードできませんでした。"),
    "Choose a username with 3–24 letters, numbers or underscores." to listOf("Choose a username with 3–24 letters, numbers or underscores.", "Chagua jina la mtumiaji lenye herufi, nambari au mistari ya chini 3–24.", "Choisissez un nom d’utilisateur de 3 à 24 lettres, chiffres ou traits de soulignement.", "اختر اسم مستخدم من 3 إلى 24 حرفًا أو رقمًا أو شرطة سفلية.", "Escolha um nome de utilizador com 3–24 letras, números ou sublinhados.", "Elige un nombre de usuario de 3 a 24 letras, números o guiones bajos.", "请选择 3–24 个字母、数字或下划线组成的用户名。", "請選擇由 3–24 個字母、數字或底線組成的使用者名稱。", "영문자, 숫자 또는 밑줄 3–24자로 된 사용자 이름을 선택하세요.", "3〜24 文字の英数字またはアンダースコアでユーザー名を設定してください。"),
    "Alert sound" to listOf("Alert sound", "Sauti ya arifa", "Son d’alerte", "صوت التنبيه", "Som de alerta", "Sonido de alerta", "提示音", "提示音", "알림음", "通知音"),
    "Owl hoot" to listOf("Owl hoot", "Mlio wa bundi", "Hululement de hibou", "نعيق البومة", "Pio de coruja", "Ulular de búho", "猫头鹰叫声", "貓頭鷹叫聲", "부엉이 소리", "フクロウの鳴き声"),
    "Used for message notifications and incoming-call ringing. Turn off Notification sound to silence both." to listOf("Used for message notifications and incoming-call ringing. Turn off Notification sound to silence both.", "Hutumika kwa arifa za ujumbe na mlio wa simu zinazoingia. Zima Sauti ya arifa ili kunyamazisha vyote viwili.", "Utilisé pour les notifications de messages et la sonnerie des appels entrants. Désactivez le son des notifications pour couper les deux.", "يُستخدم لإشعارات الرسائل ورنين المكالمات الواردة. أوقف صوت الإشعارات لكتم الاثنين.", "Usado nas notificações de mensagens e no toque de chamadas recebidas. Desative o som de notificação para silenciar ambos.", "Se usa para las notificaciones de mensajes y el tono de las llamadas entrantes. Desactiva el sonido de notificación para silenciar ambos.", "用于消息通知和来电铃声。关闭“通知声音”即可同时静音。", "用於訊息通知和來電鈴聲。關閉「通知聲音」即可同時靜音。", "메시지 알림과 수신 전화 벨소리에 사용됩니다. 알림 소리를 끄면 둘 다 무음이 됩니다.", "メッセージ通知と着信音に使われます。「通知音」をオフにすると両方が消音になります。"),
    "New message" to listOf("New message", "Ujumbe mpya", "Nouveau message", "رسالة جديدة", "Nova mensagem", "Mensaje nuevo", "新消息", "新訊息", "새 메시지", "新着メッセージ"),
    "Find friends from your contacts" to listOf("Find friends from your contacts", "Tafuta marafiki kutoka kwenye anwani zako", "Trouver des amis dans vos contacts", "ابحث عن أصدقاء من جهات اتصالك", "Encontrar amigos nos teus contactos", "Buscar amigos en tus contactos", "从通讯录查找好友", "從聯絡人尋找好友", "연락처에서 친구 찾기", "連絡先から友だちを探す"),
    "HangOwler checks the email addresses in your contacts for matching accounts and doesn't store them. You choose whether to allow access." to listOf("HangOwler checks the email addresses in your contacts for matching accounts and doesn't store them. You choose whether to allow access.", "HangOwler hukagua anwani za barua pepe katika anwani zako ili kupata akaunti zinazolingana na haizihifadhi. Wewe unachagua kama utaruhusu ufikiaji.", "HangOwler vérifie les adresses e-mail de vos contacts pour trouver des comptes correspondants et ne les conserve pas. Vous choisissez d’autoriser ou non l’accès.", "يتحقق HangOwler من عناوين البريد الإلكتروني في جهات اتصالك لإيجاد الحسابات المطابقة ولا يخزّنها. وأنت من يقرر السماح بالوصول.", "O HangOwler verifica os endereços de email dos teus contactos para encontrar contas correspondentes e não os guarda. Tu escolhes se permites o acesso.", "HangOwler comprueba las direcciones de correo de tus contactos para encontrar cuentas coincidentes y no las almacena. Tú decides si permites el acceso.", "HangOwler 会检查通讯录中的邮箱地址以查找匹配的账号，且不会存储这些地址。是否允许访问由你决定。", "HangOwler 會檢查聯絡人中的電子郵件地址以尋找相符的帳戶，且不會儲存這些地址。是否允許存取由你決定。", "HangOwler는 연락처의 이메일 주소를 확인해 일치하는 계정을 찾으며 주소를 저장하지 않습니다. 접근 허용 여부는 직접 선택합니다.", "HangOwler は連絡先のメールアドレスを照合して一致するアカウントを探します。アドレスは保存されません。アクセスを許可するかどうかはあなたが選べます。")
)

private fun appTextCommonPart11(): Map<String, List<String>> = mapOf(
    "Contacts permission was declined. Nothing was read or uploaded." to listOf("Contacts permission was declined. Nothing was read or uploaded.", "Ruhusa ya anwani ilikataliwa. Hakuna kilichosomwa wala kupakiwa.", "L’autorisation d’accès aux contacts a été refusée. Rien n’a été lu ni envoyé.", "تم رفض إذن جهات الاتصال. لم تتم قراءة أو رفع أي شيء.", "A permissão de contactos foi recusada. Nada foi lido nem enviado.", "Se rechazó el permiso de contactos. No se leyó ni se envió nada.", "通讯录权限已被拒绝。未读取或上传任何内容。", "聯絡人權限已被拒絕。未讀取或上傳任何內容。", "연락처 권한이 거부되었습니다. 읽거나 업로드한 내용이 없습니다.", "連絡先の権限が拒否されました。何も読み取られず、アップロードもされていません。"),
    "No contacts on HangOwler yet" to listOf("No contacts on HangOwler yet", "Hakuna anwani kwenye HangOwler bado", "Aucun contact sur HangOwler pour l’instant", "لا توجد جهات اتصال على HangOwler بعد", "Ainda não há contactos no HangOwler", "Aún no hay contactos en HangOwler", "通讯录中暂无人使用 HangOwler", "聯絡人中尚無人使用 HangOwler", "아직 HangOwler를 쓰는 연락처가 없습니다", "HangOwler を使っている連絡先はまだありません"),
    "None of your contacts have a discoverable HangOwler account yet. Invite them to join." to listOf("None of your contacts have a discoverable HangOwler account yet. Invite them to join.", "Hakuna mwenye anwani zako ambaye ana akaunti ya HangOwler inayoweza kupatikana bado. Wakaribishe wajiunge.", "Aucun de vos contacts n’a encore de compte HangOwler détectable. Invitez-les à rejoindre.", "لا أحد من جهات اتصالك لديه حساب HangOwler قابل للاكتشاف بعد. ادعهم للانضمام.", "Nenhum dos teus contactos tem ainda uma conta HangOwler detetável. Convida-os a juntar-se.", "Ninguno de tus contactos tiene todavía una cuenta de HangOwler visible. Invítalos a unirse.", "你的联系人中还没有可被发现的 HangOwler 账号。邀请他们加入吧。", "你的聯絡人中還沒有可被探索的 HangOwler 帳戶。邀請他們加入吧。", "연락처 중 검색 가능한 HangOwler 계정이 아직 없습니다. 친구를 초대해 보세요.", "連絡先に見つけられる HangOwler アカウントはまだありません。友だちを招待しましょう。"),
    "Invite friends" to listOf("Invite friends", "Alika marafiki", "Inviter des amis", "دعوة الأصدقاء", "Convidar amigos", "Invitar amigos", "邀请好友", "邀請好友", "친구 초대", "友だちを招待"),
    "Join me on HangOwler! Find me by my username and let's chat." to listOf("Join me on HangOwler! Find me by my username and let's chat.", "Jiunge nami kwenye HangOwler! Nitafute kwa jina langu la mtumiaji tuzungumze.", "Rejoignez-moi sur HangOwler ! Trouvez-moi grâce à mon nom d’utilisateur et discutons.", "انضم إليّ على HangOwler! ابحث عني باسم المستخدم الخاص بي ولنتحدث.", "Junta-te a mim no HangOwler! Encontra-me pelo meu nome de utilizador e vamos conversar.", "¡Únete a mí en HangOwler! Búscame por mi nombre de usuario y charlemos.", "来 HangOwler 找我聊天吧！用我的用户名就能搜到我。", "來 HangOwler 找我聊天吧！用我的使用者名稱就能搜尋到我。", "HangOwler에서 만나요! 제 사용자 이름으로 찾아서 대화해요.", "HangOwler で話そう！私のユーザー名で検索してね。"),
    "Not checked yet" to listOf("Not checked yet", "Bado haijakaguliwa", "Pas encore vérifié", "لم يتم التحقق بعد", "Ainda não verificado", "Aún sin comprobar", "尚未检查", "尚未檢查", "아직 확인하지 않음", "まだ確認していません"),
    "A new NativeBeta update is available. Its integrity and signing identity will be checked before installation." to listOf("A new NativeBeta update is available. Its integrity and signing identity will be checked before installation.", "Kuna sasisho jipya la NativeBeta. Uadilifu na sahihi yake vitathibitishwa kabla ya kusakinisha.", "Une nouvelle mise à jour NativeBeta est disponible. Son intégrité et sa signature seront vérifiées avant l’installation.", "يتوفر تحديث جديد لـ NativeBeta. سيتم التحقق من سلامته وتوقيعه قبل التثبيت.", "Está disponível uma nova atualização do NativeBeta. A integridade e a assinatura serão verificadas antes da instalação.", "Hay una nueva actualización de NativeBeta. Se comprobarán su integridad y firma antes de instalarla.", "有新的 NativeBeta 更新。安装前将验证其完整性和签名。", "有新的 NativeBeta 更新。安裝前會驗證其完整性與簽章。", "새 NativeBeta 업데이트를 사용할 수 있습니다. 설치 전에 무결성과 서명을 확인합니다.", "新しい NativeBeta アップデートがあります。インストール前に整合性と署名を確認します。"),
    "HangOwler is up to date." to listOf("HangOwler is up to date.", "HangOwler imesasishwa hadi toleo jipya.", "HangOwler est à jour.", "HangOwler محدّث إلى أحدث إصدار.", "O HangOwler está atualizado.", "HangOwler está actualizado.", "HangOwler 已是最新版本。", "HangOwler 已是最新版本。", "HangOwler가 최신 버전입니다.", "HangOwler は最新です。"),
    "No nativebeta release has been published yet." to listOf("No nativebeta release has been published yet.", "Hakuna toleo la nativebeta lililochapishwa bado.", "Aucune version nativebeta n’a encore été publiée.", "لم يتم نشر أي إصدار من nativebeta بعد.", "Ainda não foi publicada nenhuma versão nativebeta.", "Aún no se ha publicado ninguna versión de nativebeta.", "尚未发布 nativebeta 版本。", "尚未發布 nativebeta 版本。", "아직 게시된 nativebeta 릴리스가 없습니다.", "nativebeta のリリースはまだ公開されていません。"),
    "Could not check for updates." to listOf("Could not check for updates.", "Imeshindikana kukagua masasisho.", "Impossible de rechercher des mises à jour.", "تعذّر التحقق من التحديثات.", "Não foi possível procurar atualizações.", "No se pudo buscar actualizaciones.", "无法检查更新。", "無法檢查更新。", "업데이트를 확인하지 못했습니다.", "アップデートを確認できませんでした。"),
    "Verified APK downloaded. Android installer opened." to listOf("Verified APK downloaded. Android installer opened.", "APK iliyothibitishwa imepakuliwa. Kisakinishi cha Android kimefunguliwa.", "APK vérifié téléchargé. Le programme d’installation Android est ouvert.", "تم تنزيل APK الموثّق. فُتح مثبّت Android.", "APK verificado transferido. O instalador do Android foi aberto.", "APK verificado descargado. Se abrió el instalador de Android.", "已下载并验证 APK，Android 安装程序已打开。", "已下載並驗證 APK，Android 安裝程式已開啟。", "확인된 APK를 다운로드했습니다. Android 설치 프로그램이 열렸습니다.", "検証済みの APK をダウンロードしました。Android のインストーラーが開きました。"),
    "Could not install the update." to listOf("Could not install the update.", "Imeshindikana kusakinisha sasisho.", "Impossible d’installer la mise à jour.", "تعذّر تثبيت التحديث.", "Não foi possível instalar a atualização.", "No se pudo instalar la actualización.", "无法安装更新。", "無法安裝更新。", "업데이트를 설치하지 못했습니다.", "アップデートをインストールできませんでした。"),
    "Call connection interrupted. Reconnecting…" to listOf("Call connection interrupted. Reconnecting…", "Muunganisho wa simu umekatika. Inaunganisha tena…", "Connexion de l’appel interrompue. Reconnexion…", "انقطع اتصال المكالمة. جارٍ إعادة الاتصال…", "Ligação da chamada interrompida. A restabelecer…", "Conexión de la llamada interrumpida. Reconectando…", "通话连接中断，正在重新连接…", "通話連線中斷，正在重新連線…", "통화 연결이 끊겼습니다. 다시 연결하는 중…", "通話の接続が中断されました。再接続しています…"),
    "Connection interrupted. Trying to reconnect…" to listOf("Connection interrupted. Trying to reconnect…", "Muunganisho umekatika. Inajaribu kuunganisha tena…", "Connexion interrompue. Tentative de reconnexion…", "انقطع الاتصال. جارٍ محاولة إعادة الاتصال…", "Ligação interrompida. A tentar restabelecer…", "Conexión interrumpida. Intentando reconectar…", "连接中断，正在尝试重新连接…", "連線中斷，正在嘗試重新連線…", "연결이 끊겼습니다. 다시 연결을 시도하는 중…", "接続が中断されました。再接続を試みています…"),
    "The call connection could not recover. Please try again." to listOf("The call connection could not recover. Please try again.", "Muunganisho wa simu haukuweza kurejea. Tafadhali jaribu tena.", "La connexion de l’appel n’a pas pu être rétablie. Veuillez réessayer.", "تعذّرت استعادة اتصال المكالمة. يُرجى المحاولة مرة أخرى.", "Não foi possível recuperar a ligação da chamada. Tente novamente.", "No se pudo recuperar la conexión de la llamada. Inténtalo de nuevo.", "无法恢复通话连接，请重试。", "無法恢復通話連線，請再試一次。", "통화 연결을 복구하지 못했습니다. 다시 시도하세요.", "通話の接続を回復できませんでした。もう一度お試しください。"),
    "Call connection failed. Please try again." to listOf("Call connection failed. Please try again.", "Muunganisho wa simu umeshindwa. Tafadhali jaribu tena.", "La connexion de l’appel a échoué. Veuillez réessayer.", "فشل اتصال المكالمة. يُرجى المحاولة مرة أخرى.", "A ligação da chamada falhou. Tente novamente.", "Falló la conexión de la llamada. Inténtalo de nuevo.", "通话连接失败，请重试。", "通話連線失敗，請再試一次。", "통화 연결에 실패했습니다. 다시 시도하세요.", "通話の接続に失敗しました。もう一度お試しください。"),
    "Unable to access call media." to listOf("Unable to access call media.", "Imeshindikana kufikia maikrofoni au kamera ya simu.", "Impossible d’accéder aux médias de l’appel.", "تعذّر الوصول إلى وسائط المكالمة.", "Não foi possível aceder aos suportes da chamada.", "No se pudo acceder a los medios de la llamada.", "无法访问通话媒体。", "無法存取通話媒體。", "통화 미디어에 접근할 수 없습니다.", "通話のメディアにアクセスできません。"),
    "Unable to accept call." to listOf("Unable to accept call.", "Imeshindikana kupokea simu.", "Impossible de répondre à l’appel.", "تعذّر قبول المكالمة.", "Não foi possível atender a chamada.", "No se pudo aceptar la llamada.", "无法接听来电。", "無法接聽來電。", "전화를 받을 수 없습니다.", "通話に応答できません。"),
    "No second camera is available on this device." to listOf("No second camera is available on this device.", "Hakuna kamera ya pili kwenye kifaa hiki.", "Aucune deuxième caméra n’est disponible sur cet appareil.", "لا توجد كاميرا ثانية على هذا الجهاز.", "Não existe uma segunda câmara neste dispositivo.", "Este dispositivo no tiene una segunda cámara.", "此设备没有第二个摄像头。", "此裝置沒有第二個相機。", "이 기기에는 두 번째 카메라가 없습니다.", "このデバイスには 2 つ目のカメラがありません。"),
    "The alternate camera could not be opened." to listOf("The alternate camera could not be opened.", "Kamera nyingine haikuweza kufunguliwa.", "Impossible d’ouvrir l’autre caméra.", "تعذّر فتح الكاميرا الأخرى.", "Não foi possível abrir a outra câmara.", "No se pudo abrir la otra cámara.", "无法打开另一个摄像头。", "無法開啟另一個相機。", "다른 카메라를 열 수 없습니다.", "もう一方のカメラを開けませんでした。"),
    "Camera resources are unavailable." to listOf("Camera resources are unavailable.", "Rasilimali za kamera hazipatikani.", "Les ressources de la caméra sont indisponibles.", "موارد الكاميرا غير متاحة.", "Os recursos da câmara não estão disponíveis.", "Los recursos de la cámara no están disponibles.", "摄像头资源不可用。", "相機資源無法使用。", "카메라 리소스를 사용할 수 없습니다.", "カメラのリソースを利用できません。"),
    "Video source is unavailable." to listOf("Video source is unavailable.", "Chanzo cha video hakipatikani.", "La source vidéo est indisponible.", "مصدر الفيديو غير متاح.", "A origem de vídeo não está disponível.", "La fuente de vídeo no está disponible.", "视频源不可用。", "視訊來源無法使用。", "비디오 소스를 사용할 수 없습니다.", "ビデオソースを利用できません。"),
    "Checking for updates…" to listOf("Checking for updates…", "Inatafuta masasisho…", "Recherche de mises à jour…", "جارٍ البحث عن تحديثات…", "A procurar atualizações…", "Buscando actualizaciones…", "正在检查更新…", "正在檢查更新…", "업데이트 확인 중…", "アップデートを確認しています…"),
    "Verifying the update's signature…" to listOf("Verifying the update's signature…", "Inathibitisha saini ya sasisho…", "Vérification de la signature de la mise à jour…", "جارٍ التحقق من توقيع التحديث…", "A verificar a assinatura da atualização…", "Verificando la firma de la actualización…", "正在验证更新签名…", "正在驗證更新簽章…", "업데이트 서명을 확인하는 중…", "アップデートの署名を検証しています…"),
    "Opening Android's installer…" to listOf("Opening Android's installer…", "Inafungua kisakinishi cha Android…", "Ouverture du programme d’installation d’Android…", "جارٍ فتح مثبّت Android…", "A abrir o instalador do Android…", "Abriendo el instalador de Android…", "正在打开 Android 安装程序…", "正在開啟 Android 安裝程式…", "Android 설치 관리자를 여는 중…", "Android のインストーラーを開いています…"),
    "Automatic update checks" to listOf("Automatic update checks", "Ukaguzi wa masasisho otomatiki", "Recherche automatique de mises à jour", "البحث التلقائي عن التحديثات", "Verificação automática de atualizações", "Búsqueda automática de actualizaciones", "自动检查更新", "自動檢查更新", "자동 업데이트 확인", "アップデートの自動確認"),
    "Look for new versions in the background and notify me." to listOf("Look for new versions in the background and notify me.", "Tafuta matoleo mapya chinichini na uniarifu.", "Rechercher les nouvelles versions en arrière-plan et me prévenir.", "البحث عن إصدارات جديدة في الخلفية وإشعاري بها.", "Procurar novas versões em segundo plano e notificar-me.", "Buscar versiones nuevas en segundo plano y avisarme.", "在后台查找新版本并通知我。", "在背景尋找新版本並通知我。", "백그라운드에서 새 버전을 확인하고 알려 주세요.", "バックグラウンドで新しいバージョンを確認して通知します。"),
    "Reminder snoozed for 24 hours" to listOf("Reminder snoozed for 24 hours", "Kikumbusho kimeahirishwa kwa saa 24", "Rappel reporté de 24 heures", "تم تأجيل التذكير 24 ساعة", "Lembrete adiado por 24 horas", "Recordatorio pospuesto 24 horas", "提醒已推迟 24 小时", "提醒已延後 24 小時", "알림이 24시간 동안 미뤄졌습니다", "リマインダーを24時間スヌーズしました"),
    "No internet connection. Connect and try again." to listOf("No internet connection. Connect and try again.", "Hakuna muunganisho wa intaneti. Unganisha kisha ujaribu tena.", "Pas de connexion Internet. Connectez-vous et réessayez.", "لا يوجد اتصال بالإنترنت. اتصل وحاول مرة أخرى.", "Sem ligação à internet. Ligue-se e tente novamente.", "Sin conexión a internet. Conéctate e inténtalo de nuevo.", "没有网络连接。请连接后重试。", "沒有網路連線。請連線後再試一次。", "인터넷에 연결되어 있지 않습니다. 연결 후 다시 시도하세요.", "インターネットに接続されていません。接続してからもう一度お試しください。"),
    "The update server took too long to respond. Try again." to listOf("The update server took too long to respond. Try again.", "Seva ya masasisho imechukua muda mrefu kujibu. Jaribu tena.", "Le serveur de mises à jour met trop de temps à répondre. Réessayez.", "استغرق خادم التحديثات وقتًا طويلًا في الرد. حاول مرة أخرى.", "O servidor de atualizações demorou demasiado a responder. Tente novamente.", "El servidor de actualizaciones tardó demasiado en responder. Inténtalo de nuevo.", "更新服务器响应超时，请重试。", "更新伺服器回應逾時，請再試一次。", "업데이트 서버의 응답이 너무 오래 걸립니다. 다시 시도하세요.", "アップデートサーバーの応答に時間がかかっています。もう一度お試しください。"),
    "A secure connection to the update server could not be made." to listOf("A secure connection to the update server could not be made.", "Muunganisho salama kwa seva ya masasisho haukuweza kufanywa.", "Impossible d’établir une connexion sécurisée avec le serveur de mises à jour.", "تعذّر إنشاء اتصال آمن بخادم التحديثات.", "Não foi possível estabelecer uma ligação segura ao servidor de atualizações.", "No se pudo establecer una conexión segura con el servidor de actualizaciones.", "无法与更新服务器建立安全连接。", "無法與更新伺服器建立安全連線。", "업데이트 서버와 보안 연결을 만들 수 없습니다.", "アップデートサーバーとの安全な接続を確立できませんでした。"),
    "The download was interrupted. Try again." to listOf("The download was interrupted. Try again.", "Upakuaji umekatizwa. Jaribu tena.", "Le téléchargement a été interrompu. Réessayez.", "انقطع التنزيل. حاول مرة أخرى.", "A transferência foi interrompida. Tente novamente.", "La descarga se interrumpió. Inténtalo de nuevo.", "下载已中断，请重试。", "下載已中斷，請再試一次。", "다운로드가 중단되었습니다. 다시 시도하세요.", "ダウンロードが中断されました。もう一度お試しください。"),
    "Could not update HangOwler." to listOf("Could not update HangOwler.", "Imeshindwa kusasisha HangOwler.", "Impossible de mettre à jour HangOwler.", "تعذّر تحديث HangOwler.", "Não foi possível atualizar o HangOwler.", "No se pudo actualizar HangOwler.", "无法更新 HangOwler。", "無法更新 HangOwler。", "HangOwler를 업데이트할 수 없습니다.", "HangOwler を更新できませんでした。"),
    "The update could not be verified. Your installed app was not changed." to listOf("The update could not be verified. Your installed app was not changed.", "Sasisho halikuweza kuthibitishwa. Programu uliyosakinisha haijabadilishwa.", "La mise à jour n’a pas pu être vérifiée. Votre application installée n’a pas été modifiée.", "تعذّر التحقق من التحديث. لم يتم تغيير التطبيق المثبّت.", "Não foi possível verificar a atualização. A aplicação instalada não foi alterada.", "No se pudo verificar la actualización. Tu aplicación instalada no se modificó.", "无法验证此更新。已安装的应用未被更改。", "無法驗證此更新。已安裝的應用程式未被變更。", "업데이트를 확인할 수 없습니다. 설치된 앱은 변경되지 않았습니다.", "アップデートを検証できませんでした。インストール済みのアプリは変更されていません。"),
    "The update service is unavailable right now. Try again later." to listOf("The update service is unavailable right now. Try again later.", "Huduma ya masasisho haipatikani kwa sasa. Jaribu tena baadaye.", "Le service de mises à jour est indisponible pour le moment. Réessayez plus tard.", "خدمة التحديثات غير متاحة حاليًا. حاول لاحقًا.", "O serviço de atualizações está indisponível neste momento. Tente mais tarde.", "El servicio de actualizaciones no está disponible ahora. Inténtalo más tarde.", "更新服务暂时不可用，请稍后再试。", "更新服務暫時無法使用，請稍後再試。", "업데이트 서비스를 지금 사용할 수 없습니다. 나중에 다시 시도하세요.", "アップデートサービスは現在利用できません。後でもう一度お試しください。")
)

private fun appTextCommonPart12(): Map<String, List<String>> = mapOf(
    "The update file is not available right now. Try again later." to listOf("The update file is not available right now. Try again later.", "Faili ya sasisho haipatikani kwa sasa. Jaribu tena baadaye.", "Le fichier de mise à jour est indisponible pour le moment. Réessayez plus tard.", "ملف التحديث غير متاح حاليًا. حاول لاحقًا.", "O ficheiro de atualização está indisponível neste momento. Tente mais tarde.", "El archivo de actualización no está disponible ahora. Inténtalo más tarde.", "更新文件暂时不可用，请稍后再试。", "更新檔案暫時無法使用，請稍後再試。", "업데이트 파일을 지금 사용할 수 없습니다. 나중에 다시 시도하세요.", "アップデートファイルは現在利用できません。後でもう一度お試しください。"),
    "The Orion release manifest is incomplete or invalid." to listOf("The Orion release manifest is incomplete or invalid.", "Orodha ya toleo la Orion haijakamilika au si sahihi.", "Le manifeste de version Orion est incomplet ou invalide.", "بيان إصدار Orion غير مكتمل أو غير صالح.", "O manifesto de versão do Orion está incompleto ou é inválido.", "El manifiesto de versión de Orion está incompleto o no es válido.", "Orion 发布清单不完整或无效。", "Orion 發布清單不完整或無效。", "Orion 릴리스 매니페스트가 불완전하거나 올바르지 않습니다.", "Orion のリリースマニフェストが不完全または無効です。"),
    "Wi-Fi only is enabled. Connect to Wi-Fi or change the download preference." to listOf("Wi-Fi only is enabled. Connect to Wi-Fi or change the download preference.", "Wi-Fi pekee imewashwa. Unganisha kwenye Wi-Fi au badilisha mapendeleo ya upakuaji.", "Wi-Fi uniquement est activé. Connectez-vous au Wi-Fi ou modifiez la préférence de téléchargement.", "خيار Wi-Fi فقط مفعّل. اتصل بشبكة Wi-Fi أو غيّر تفضيل التنزيل.", "Apenas Wi-Fi está ativado. Ligue-se ao Wi-Fi ou altere a preferência de transferência.", "Solo Wi-Fi está activado. Conéctate a Wi-Fi o cambia la preferencia de descarga.", "已启用仅限 Wi-Fi。请连接 Wi-Fi 或更改下载偏好。", "已啟用僅限 Wi-Fi。請連線 Wi-Fi 或變更下載偏好。", "Wi-Fi 전용이 켜져 있습니다. Wi-Fi에 연결하거나 다운로드 설정을 변경하세요.", "Wi-Fi のみが有効です。Wi-Fi に接続するか、ダウンロード設定を変更してください。"),
    "The downloaded APK failed its SHA-256 integrity check." to listOf("The downloaded APK failed its SHA-256 integrity check.", "APK iliyopakuliwa imeshindwa ukaguzi wa uadilifu wa SHA-256.", "L’APK téléchargé a échoué à la vérification d’intégrité SHA-256.", "فشل APK الذي تم تنزيله في فحص سلامة SHA-256.", "O APK transferido falhou na verificação de integridade SHA-256.", "El APK descargado no superó la comprobación de integridad SHA-256.", "下载的 APK 未通过 SHA-256 完整性校验。", "下載的 APK 未通過 SHA-256 完整性檢查。", "다운로드한 APK가 SHA-256 무결성 검사를 통과하지 못했습니다.", "ダウンロードした APK は SHA-256 の整合性チェックに失敗しました。"),
    "This updater is only for com.hangowler.nativebeta." to listOf("This updater is only for com.hangowler.nativebeta.", "Kisasishaji hiki ni cha com.hangowler.nativebeta pekee.", "Cet outil de mise à jour est réservé à com.hangowler.nativebeta.", "أداة التحديث هذه مخصصة لـ com.hangowler.nativebeta فقط.", "Este atualizador destina-se apenas a com.hangowler.nativebeta.", "Este actualizador es solo para com.hangowler.nativebeta.", "此更新程序仅适用于 com.hangowler.nativebeta。", "此更新程式僅適用於 com.hangowler.nativebeta。", "이 업데이터는 com.hangowler.nativebeta 전용입니다.", "このアップデーターは com.hangowler.nativebeta 専用です。"),
    "The downloaded file is not a valid Android APK." to listOf("The downloaded file is not a valid Android APK.", "Faili iliyopakuliwa si APK halali ya Android.", "Le fichier téléchargé n’est pas un APK Android valide.", "الملف الذي تم تنزيله ليس APK صالحًا لنظام Android.", "O ficheiro transferido não é um APK Android válido.", "El archivo descargado no es un APK de Android válido.", "下载的文件不是有效的 Android APK。", "下載的檔案不是有效的 Android APK。", "다운로드한 파일이 올바른 Android APK가 아닙니다.", "ダウンロードしたファイルは有効な Android APK ではありません。"),
    "The update APK belongs to a different Android app." to listOf("The update APK belongs to a different Android app.", "APK ya sasisho ni ya programu nyingine ya Android.", "L’APK de mise à jour appartient à une autre application Android.", "APK التحديث تابع لتطبيق Android آخر.", "O APK de atualização pertence a outra aplicação Android.", "El APK de actualización pertenece a otra aplicación de Android.", "该更新 APK 属于另一个 Android 应用。", "該更新 APK 屬於另一個 Android 應用程式。", "이 업데이트 APK는 다른 Android 앱의 것입니다.", "このアップデート APK は別の Android アプリのものです。"),
    "The APK version does not match the Orion release manifest." to listOf("The APK version does not match the Orion release manifest.", "Toleo la APK halilingani na orodha ya toleo la Orion.", "La version de l’APK ne correspond pas au manifeste de version Orion.", "إصدار APK لا يطابق بيان إصدار Orion.", "A versão do APK não corresponde ao manifesto de versão do Orion.", "La versión del APK no coincide con el manifiesto de versión de Orion.", "APK 版本与 Orion 发布清单不一致。", "APK 版本與 Orion 發布清單不一致。", "APK 버전이 Orion 릴리스 매니페스트와 일치하지 않습니다.", "APK のバージョンが Orion のリリースマニフェストと一致しません。"),
    "The update is signed with a different certificate. Your installed app was not changed." to listOf("The update is signed with a different certificate. Your installed app was not changed.", "Sasisho limesainiwa kwa cheti tofauti. Programu uliyosakinisha haikubadilishwa.", "La mise à jour est signée avec un autre certificat. Votre application installée n’a pas été modifiée.", "التحديث موقّع بشهادة مختلفة. لم يتم تغيير تطبيقك المثبّت.", "A atualização está assinada com um certificado diferente. A tua aplicação instalada não foi alterada.", "La actualización está firmada con otro certificado. Tu aplicación instalada no se modificó.", "该更新使用了不同的证书签名。已安装的应用未被更改。", "該更新使用了不同的憑證簽署。已安裝的應用程式未被變更。", "업데이트가 다른 인증서로 서명되어 있습니다. 설치된 앱은 변경되지 않았습니다.", "このアップデートは別の証明書で署名されています。インストール済みのアプリは変更されていません。"),
    "Could not write the selected destination." to listOf("Could not write the selected destination.", "Imeshindikana kuandika kwenye eneo lililochaguliwa.", "Impossible d’écrire à l’emplacement sélectionné.", "تعذّرت الكتابة في الوجهة المحددة.", "Não foi possível escrever no destino selecionado.", "No se pudo escribir en el destino seleccionado.", "无法写入所选位置。", "無法寫入所選位置。", "선택한 위치에 쓸 수 없습니다.", "選択した保存先に書き込めませんでした。"),
    "Could not save this attachment." to listOf("Could not save this attachment.", "Imeshindikana kuhifadhi kiambatisho hiki.", "Impossible d’enregistrer cette pièce jointe.", "تعذّر حفظ هذا المرفق.", "Não foi possível guardar este anexo.", "No se pudo guardar este adjunto.", "无法保存此附件。", "無法儲存此附件。", "이 첨부 파일을 저장할 수 없습니다.", "この添付ファイルを保存できませんでした。"),
    "Could not open this attachment. Install a compatible app and try again." to listOf("Could not open this attachment. Install a compatible app and try again.", "Imeshindikana kufungua kiambatisho hiki. Sakinisha programu inayooana kisha ujaribu tena.", "Impossible d’ouvrir cette pièce jointe. Installez une application compatible et réessayez.", "تعذّر فتح هذا المرفق. ثبّت تطبيقًا متوافقًا وحاول مرة أخرى.", "Não foi possível abrir este anexo. Instale uma aplicação compatível e tente novamente.", "No se pudo abrir este adjunto. Instala una aplicación compatible e inténtalo de nuevo.", "无法打开此附件。请安装兼容的应用后重试。", "無法開啟此附件。請安裝相容的應用程式後再試一次。", "이 첨부 파일을 열 수 없습니다. 호환되는 앱을 설치한 후 다시 시도하세요.", "この添付ファイルを開けません。対応するアプリをインストールして、もう一度お試しください。"),
    "Downloaded, but no compatible app could open this file." to listOf("Downloaded, but no compatible app could open this file.", "Imepakuliwa, lakini hakuna programu inayooana iliyoweza kufungua faili hii.", "Téléchargé, mais aucune application compatible n’a pu ouvrir ce fichier.", "تم التنزيل، لكن لا يوجد تطبيق متوافق يمكنه فتح هذا الملف.", "Transferido, mas nenhuma aplicação compatível conseguiu abrir este ficheiro.", "Descargado, pero ninguna aplicación compatible pudo abrir este archivo.", "已下载，但没有兼容的应用可以打开此文件。", "已下載，但沒有相容的應用程式可以開啟此檔案。", "다운로드했지만 이 파일을 열 수 있는 호환 앱이 없습니다.", "ダウンロードしましたが、このファイルを開ける対応アプリがありません。"),
    "File size is unavailable or invalid." to listOf("File size is unavailable or invalid.", "Ukubwa wa faili haupatikani au si sahihi.", "La taille du fichier est indisponible ou invalide.", "حجم الملف غير متاح أو غير صالح.", "O tamanho do ficheiro não está disponível ou é inválido.", "El tamaño del archivo no está disponible o no es válido.", "文件大小不可用或无效。", "檔案大小無法取得或無效。", "파일 크기를 알 수 없거나 올바르지 않습니다.", "ファイルサイズが取得できないか、無効です。"),
    "This file exceeds HangOwler’s current 8 GiB cloud-storage limit." to listOf("This file exceeds HangOwler’s current 8 GiB cloud-storage limit.", "Faili hii inazidi kikomo cha sasa cha hifadhi ya wingu ya HangOwler cha GiB 8.", "Ce fichier dépasse la limite actuelle de 8 Gio du stockage cloud de HangOwler.", "يتجاوز هذا الملف حد التخزين السحابي الحالي في HangOwler وهو 8 جيجابايت.", "Este ficheiro excede o limite atual de 8 GiB do armazenamento na nuvem do HangOwler.", "Este archivo supera el límite actual de 8 GiB del almacenamiento en la nube de HangOwler.", "此文件超过了 HangOwler 当前 8 GiB 的云存储上限。", "此檔案超過了 HangOwler 目前 8 GiB 的雲端儲存上限。", "이 파일은 HangOwler의 현재 클라우드 저장소 한도인 8 GiB를 초과합니다.", "このファイルは HangOwler の現在のクラウドストレージ上限 8 GiB を超えています。"),
    "Cannot open the selected file." to listOf("Cannot open the selected file.", "Imeshindikana kufungua faili iliyochaguliwa.", "Impossible d’ouvrir le fichier sélectionné.", "تعذّر فتح الملف المحدد.", "Não foi possível abrir o ficheiro selecionado.", "No se pudo abrir el archivo seleccionado.", "无法打开所选文件。", "無法開啟所選檔案。", "선택한 파일을 열 수 없습니다.", "選択したファイルを開けません。"),
    "The selected file changed while it was being prepared. Please select it again." to listOf("The selected file changed while it was being prepared. Please select it again.", "Faili iliyochaguliwa ilibadilika wakati ikiandaliwa. Tafadhali ichague tena.", "Le fichier sélectionné a changé pendant sa préparation. Veuillez le sélectionner à nouveau.", "تغيّر الملف المحدد أثناء تجهيزه. يُرجى تحديده مرة أخرى.", "O ficheiro selecionado mudou durante a preparação. Selecione-o novamente.", "El archivo seleccionado cambió mientras se preparaba. Vuelve a seleccionarlo.", "所选文件在准备过程中发生了变化，请重新选择。", "所選檔案在準備過程中發生變化，請重新選擇。", "선택한 파일이 준비 중에 변경되었습니다. 다시 선택하세요.", "選択したファイルが準備中に変更されました。もう一度選択してください。"),
    "The selected file changed or ended during upload." to listOf("The selected file changed or ended during upload.", "Faili iliyochaguliwa ilibadilika au ilikatika wakati wa kupakia.", "Le fichier sélectionné a changé ou s’est terminé pendant l’envoi.", "تغيّر الملف المحدد أو انتهى أثناء الرفع.", "O ficheiro selecionado mudou ou terminou durante o envio.", "El archivo seleccionado cambió o terminó durante la subida.", "所选文件在上传过程中发生变化或已结束。", "所選檔案在上傳過程中發生變化或已結束。", "업로드 중 선택한 파일이 변경되었거나 끝났습니다.", "アップロード中に選択したファイルが変更されたか、終了しました。"),
    "Cloud attachment upload failed." to listOf("Cloud attachment upload failed.", "Upakiaji wa kiambatisho kwenye wingu umeshindwa.", "Échec de l’envoi de la pièce jointe vers le cloud.", "فشل رفع المرفق إلى السحابة.", "Falha no envio do anexo para a nuvem.", "Falló la subida del adjunto a la nube.", "云端附件上传失败。", "雲端附件上傳失敗。", "클라우드 첨부 파일 업로드에 실패했습니다.", "クラウドへの添付ファイルのアップロードに失敗しました。"),
    "Cloud attachment download failed." to listOf("Cloud attachment download failed.", "Upakuaji wa kiambatisho kutoka wingu umeshindwa.", "Échec du téléchargement de la pièce jointe depuis le cloud.", "فشل تنزيل المرفق من السحابة.", "Falha na transferência do anexo da nuvem.", "Falló la descarga del adjunto desde la nube.", "云端附件下载失败。", "雲端附件下載失敗。", "클라우드 첨부 파일 다운로드에 실패했습니다.", "クラウドの添付ファイルのダウンロードに失敗しました。"),
    "Downloaded attachment is incomplete; it can be resumed." to listOf("Downloaded attachment is incomplete; it can be resumed.", "Kiambatisho kilichopakuliwa hakijakamilika; kinaweza kuendelezwa.", "La pièce jointe téléchargée est incomplète ; le téléchargement peut être repris.", "المرفق الذي تم تنزيله غير مكتمل؛ يمكن استئنافه.", "O anexo transferido está incompleto; pode ser retomado.", "El adjunto descargado está incompleto; se puede reanudar.", "已下载的附件不完整，可以继续下载。", "已下載的附件不完整，可以繼續下載。", "다운로드한 첨부 파일이 완전하지 않습니다. 이어서 받을 수 있습니다.", "ダウンロードした添付ファイルは不完全です。再開できます。"),
    "Other participant" to listOf("Other participant", "Mshiriki mwingine", "Autre participant", "المشارك الآخر", "Outro participante", "Otro participante", "对方", "對方", "상대방", "相手"),
    "HangOwler owl" to listOf("HangOwler owl", "Bundi wa HangOwler", "Hibou HangOwler", "بومة HangOwler", "Coruja do HangOwler", "Búho de HangOwler", "HangOwler 猫头鹰", "HangOwler 貓頭鷹", "HangOwler 부엉이", "HangOwler のフクロウ"),
    "Version" to listOf("Version", "Toleo", "Version", "الإصدار", "Versão", "Versión", "版本", "版本", "버전", "バージョン"),
    "Incoming" to listOf("Incoming", "Inayoingia", "Entrant", "واردة", "Recebida", "Entrante", "来电", "來電", "수신", "着信"),
    "Outgoing" to listOf("Outgoing", "Inayotoka", "Sortant", "صادرة", "Realizada", "Saliente", "拨出", "撥出", "발신", "発信"),
    "Missed" to listOf("Missed", "Iliyokosekana", "Manqué", "فائتة", "Perdida", "Perdida", "未接", "未接", "부재중", "不在着信"),
    "Completed" to listOf("Completed", "Imekamilika", "Terminé", "مكتملة", "Concluída", "Completada", "已完成", "已完成", "완료", "完了"),
    "Declined" to listOf("Declined", "Imekataliwa", "Refusé", "مرفوضة", "Recusada", "Rechazada", "已拒绝", "已拒絕", "거절됨", "拒否"),
    "Busy" to listOf("Busy", "Shughuli", "Occupé", "مشغول", "Ocupado", "Ocupado", "忙碌", "忙碌", "통화 중", "通話中"),
    "Failed" to listOf("Failed", "Imeshindwa", "Échec", "فشلت", "Falhou", "Fallida", "失败", "失敗", "실패", "失敗"),
    "YYYY-MM-DD HH:MM" to listOf("YYYY-MM-DD HH:MM", "YYYY-MM-DD HH:MM", "YYYY-MM-DD HH:MM", "YYYY-MM-DD HH:MM", "YYYY-MM-DD HH:MM", "YYYY-MM-DD HH:MM", "YYYY-MM-DD HH:MM", "YYYY-MM-DD HH:MM", "YYYY-MM-DD HH:MM", "YYYY-MM-DD HH:MM"),
    "A call is already in progress." to listOf("A call is already in progress.", "Tayari kuna simu inayoendelea.", "Un appel est déjà en cours.", "هناك مكالمة جارية بالفعل.", "Já existe uma chamada em curso.", "Ya hay una llamada en curso.", "已有通话正在进行。", "已有通話正在進行。", "이미 통화가 진행 중입니다.", "すでに通話中です。"),
    "Audio call" to listOf("Audio call", "Simu ya sauti", "Appel audio", "مكالمة صوتية", "Chamada de áudio", "Llamada de audio", "语音通话", "語音通話", "음성 통화", "音声通話"),
    "Avoid mobile-data charges when downloading APK updates." to listOf("Avoid mobile-data charges when downloading APK updates.", "Epuka gharama za data ya simu unapopakua masasisho ya APK.", "Évitez les frais de données mobiles lors du téléchargement des mises à jour APK.", "تجنب رسوم بيانات الهاتف عند تنزيل تحديثات APK.", "Evita custos de dados móveis ao transferir atualizações APK.", "Evita cargos de datos móviles al descargar actualizaciones APK.", "下载 APK 更新时避免使用移动数据产生费用。", "下載 APK 更新時避免使用行動數據產生費用。", "APK 업데이트를 다운로드할 때 모바일 데이터 요금을 피하세요.", "APK アップデートのダウンロード時にモバイルデータ料金が発生しないようにします。")
)

private fun appTextCommonPart13(): Map<String, List<String>> = mapOf(
    "Call details are not ready yet. Try again in a moment." to listOf("Call details are not ready yet. Try again in a moment.", "Maelezo ya simu bado hayajapatikana. Jaribu tena baada ya muda mfupi.", "Les détails de l’appel ne sont pas encore prêts. Réessayez dans un instant.", "تفاصيل المكالمة غير جاهزة بعد. حاول مرة أخرى بعد قليل.", "Os detalhes da chamada ainda não estão prontos. Tenta novamente daqui a pouco.", "Los detalles de la llamada aún no están listos. Inténtalo de nuevo en un momento.", "通话信息尚未准备好，请稍后重试。", "通話資訊尚未準備好，請稍後再試。", "통화 정보가 아직 준비되지 않았습니다. 잠시 후 다시 시도하세요.", "通話の詳細はまだ準備できていません。少し待ってからもう一度お試しください。"),
    "Call history unavailable" to listOf("Call history unavailable", "Historia ya simu haipatikani", "Historique des appels indisponible", "سجل المكالمات غير متاح", "Histórico de chamadas indisponível", "El historial de llamadas no está disponible", "通话记录不可用", "通話記錄無法使用", "통화 기록을 사용할 수 없습니다", "通話履歴を利用できません"),
    "Check for updates" to listOf("Check for updates", "Angalia masasisho", "Rechercher des mises à jour", "التحقق من وجود تحديثات", "Procurar atualizações", "Buscar actualizaciones", "检查更新", "檢查更新", "업데이트 확인", "アップデートを確認"),
    "Conversation options" to listOf("Conversation options", "Chaguo za mazungumzo", "Options de la conversation", "خيارات المحادثة", "Opções da conversa", "Opciones de conversación", "聊天选项", "聊天選項", "대화 옵션", "会話のオプション"),
    "Coordinates: " to listOf("Coordinates: ", "Viwianishi: ", "Coordonnées : ", "الإحداثيات: ", "Coordenadas: ", "Coordenadas: ", "坐标：", "座標：", "좌표: ", "座標: "),
    "Delete message" to listOf("Delete message", "Futa ujumbe", "Supprimer le message", "حذف الرسالة", "Eliminar mensagem", "Eliminar mensaje", "删除消息", "刪除訊息", "메시지 삭제", "メッセージを削除"),
    "Disappearing messages" to listOf("Disappearing messages", "Ujumbe unaopotea", "Messages éphémères", "الرسائل ذاتية الاختفاء", "Mensagens temporárias", "Mensajes temporales", "阅后即焚消息", "限時訊息", "사라지는 메시지", "消えるメッセージ"),
    "Edit message" to listOf("Edit message", "Hariri ujumbe", "Modifier le message", "تعديل الرسالة", "Editar mensagem", "Editar mensaje", "编辑消息", "編輯訊息", "메시지 수정", "メッセージを編集"),
    "Group members" to listOf("Group members", "Wanachama wa kikundi", "Membres du groupe", "أعضاء المجموعة", "Membros do grupo", "Miembros del grupo", "群组成员", "群組成員", "그룹 멤버", "グループメンバー"),
    "HANGOWLER" to listOf("HANGOWLER", "HANGOWLER", "HANGOWLER", "HANGOWLER", "HANGOWLER", "HANGOWLER", "HANGOWLER", "HANGOWLER", "HANGOWLER", "HANGOWLER"),
    "HANGOWLER USERS" to listOf("HANGOWLER USERS", "WATUMIAJI WA HANGOWLER", "UTILISATEURS HANGOWLER", "مستخدمو HANGOWLER", "UTILIZADORES HANGOWLER", "USUARIOS DE HANGOWLER", "HANGOWLER 用户", "HANGOWLER 使用者", "HANGOWLER 사용자", "HANGOWLER ユーザー"),
    "Online" to listOf("Online", "Mtandaoni", "En ligne", "متصل", "Online", "En línea", "在线", "線上", "온라인", "オンライン"),
    "Offline" to listOf("Offline", "Hayupo mtandaoni", "Hors ligne", "غير متصل", "Offline", "Desconectado", "离线", "離線", "오프라인", "オフライン"),
    "Idle" to listOf("Idle", "Hali ya kusubiri", "Inactif", "خامل", "Inativo", "Inactivo", "空闲", "閒置", "자리 비움", "離席中"),
    "HangOwler conversation" to listOf("HangOwler conversation", "Mazungumzo ya HangOwler", "Conversation HangOwler", "محادثة HangOwler", "Conversa HangOwler", "Conversación de HangOwler", "HangOwler 聊天", "HangOwler 聊天", "HangOwler 대화", "HangOwler の会話"),
    "HangOwler user" to listOf("HangOwler user", "Mtumiaji wa HangOwler", "Utilisateur HangOwler", "مستخدم HangOwler", "Utilizador HangOwler", "Usuario de HangOwler", "HangOwler 用户", "HangOwler 使用者", "HangOwler 사용자", "HangOwler ユーザー"),
    "Install" to listOf("Install", "Sakinisha", "Installer", "تثبيت", "Instalar", "Instalar", "安装", "安裝", "설치", "インストール"),
    "Invite people by their public HangOwler username. You can add more members later, up to 250 participants." to listOf("Invite people by their public HangOwler username. You can add more members later, up to 250 participants.", "Alika watu kwa kutumia jina lao la mtumiaji la HangOwler. Unaweza kuongeza wanachama zaidi baadaye, hadi washiriki 250.", "Invitez des personnes avec leur nom d’utilisateur public HangOwler. Vous pourrez ajouter d’autres membres plus tard, jusqu’à 250 participants.", "ادعُ الأشخاص باستخدام اسم مستخدم HangOwler العام. يمكنك إضافة المزيد لاحقًا، بحد أقصى 250 مشاركًا.", "Convida pessoas pelo nome de utilizador público do HangOwler. Podes adicionar mais membros depois, até 250 participantes.", "Invita a personas con su nombre de usuario público de HangOwler. Puedes añadir más miembros después, hasta 250 participantes.", "使用对方公开的 HangOwler 用户名邀请。之后还可添加成员，最多 250 人。", "使用對方公開的 HangOwler 使用者名稱邀請。之後還可新增成員，最多 250 人。", "공개 HangOwler 사용자 이름으로 초대하세요. 나중에 최대 250명까지 더 추가할 수 있습니다.", "公開 HangOwler ユーザー名で招待します。後から最大 250 人までメンバーを追加できます。"),
    "Invite username" to listOf("Invite username", "Jina la mtumiaji la mwaliko", "Nom d’utilisateur à inviter", "اسم المستخدم للدعوة", "Nome de utilizador para convidar", "Nombre de usuario para invitar", "邀请用户名", "邀請使用者名稱", "초대할 사용자 이름", "招待するユーザー名"),
    "Keep this update reminder preference on this device." to listOf("Keep this update reminder preference on this device.", "Hifadhi mpangilio huu wa vikumbusho vya masasisho kwenye kifaa hiki.", "Conservez ce réglage de rappel de mise à jour sur cet appareil.", "احتفظ بإعداد تذكير التحديث هذا على هذا الجهاز.", "Manter esta preferência de lembrete de atualização neste dispositivo.", "Mantén esta preferencia de recordatorio de actualización en este dispositivo.", "在此设备上保留此更新提醒偏好设置。", "在此裝置上保留此更新提醒偏好設定。", "이 업데이트 알림 설정을 이 기기에 저장합니다.", "この更新リマインダー設定をこの端末に保存します。"),
    "Keep your public profile up to date." to listOf("Keep your public profile up to date.", "Sasisha wasifu wako wa umma.", "Gardez votre profil public à jour.", "حافظ على تحديث ملفك الشخصي العام.", "Mantém o teu perfil público atualizado.", "Mantén actualizado tu perfil público.", "保持公开个人资料为最新状态。", "保持公開個人資料為最新狀態。", "공개 프로필을 최신 상태로 유지하세요.", "公開プロフィールを最新の状態に保ちましょう。"),
    "Loading call history" to listOf("Loading call history", "Inapakia historia ya simu", "Chargement de l’historique des appels", "جارٍ تحميل سجل المكالمات", "A carregar o histórico de chamadas", "Cargando el historial de llamadas", "正在加载通话记录", "正在載入通話記錄", "통화 기록을 불러오는 중", "通話履歴を読み込み中"),
    "Loading privacy settings…" to listOf("Loading privacy settings…", "Inapakia mipangilio ya faragha…", "Chargement des paramètres de confidentialité…", "جارٍ تحميل إعدادات الخصوصية…", "A carregar as definições de privacidade…", "Cargando la configuración de privacidad…", "正在加载隐私设置…", "正在載入隱私設定…", "개인정보 보호 설정을 불러오는 중…", "プライバシー設定を読み込み中…"),
    "Messages couldn't load" to listOf("Messages couldn't load", "Ujumbe haukuweza kupakiwa", "Impossible de charger les messages", "تعذر تحميل الرسائل", "Não foi possível carregar as mensagens", "No se pudieron cargar los mensajes", "无法加载消息", "無法載入訊息", "메시지를 불러오지 못했습니다", "メッセージを読み込めませんでした"),
    "More contact actions" to listOf("More contact actions", "Vitendo zaidi vya mwasiliani", "Autres actions sur le contact", "مزيد من إجراءات جهة الاتصال", "Mais ações do contacto", "Más acciones del contacto", "更多联系人操作", "更多聯絡人操作", "연락처 추가 작업", "連絡先のその他の操作"),
    "Notifications" to listOf("Notifications", "Arifa", "Notifications", "الإشعارات", "Notificações", "Notificaciones", "通知", "通知", "알림", "通知"),
    "Orion-inspired app update experience" to listOf("Orion-inspired app update experience", "Uzoefu wa masasisho ya programu unaotumia Orion", "Expérience de mise à jour de l’application inspirée d’Orion", "تجربة تحديث تطبيق مستوحاة من Orion", "Experiência de atualização da aplicação inspirada no Orion", "Experiencia de actualización de la aplicación inspirada en Orion", "采用 Orion 风格的应用更新体验", "採用 Orion 風格的應用程式更新體驗", "Orion 스타일의 앱 업데이트 환경", "Orion を取り入れたアプリ更新体験"),
    "Reason" to listOf("Reason", "Sababu", "Raison", "السبب", "Motivo", "Motivo", "原因", "原因", "이유", "理由"),
    "Remind me later" to listOf("Remind me later", "Nikumbushe baadaye", "Me le rappeler plus tard", "ذكّرني لاحقًا", "Lembrar-me mais tarde", "Recordármelo más tarde", "稍后提醒我", "稍後提醒我", "나중에 알림", "後で通知する"),
    "Remove" to listOf("Remove", "Ondoa", "Supprimer", "إزالة", "Remover", "Quitar", "移除", "移除", "삭제", "削除"),
    "Replying to" to listOf("Replying to", "Unamjibu", "En réponse à", "ردًا على", "A responder a", "Respondiendo a", "回复", "回覆", "답장 대상", "返信先"),
    "Replying to: " to listOf("Replying to: ", "Unamjibu: ", "En réponse à : ", "ردًا على: ", "A responder a: ", "Respondiendo a: ", "回复：", "回覆：", "답장 대상: ", "返信先: "),
    "Report group" to listOf("Report group", "Ripoti kikundi", "Signaler le groupe", "الإبلاغ عن المجموعة", "Denunciar grupo", "Denunciar grupo", "举报群组", "檢舉群組", "그룹 신고", "グループを報告"),
    "Say hello and start the conversation" to listOf("Say hello and start the conversation", "Salimia na uanze mazungumzo", "Dites bonjour et commencez la conversation", "ألقِ التحية وابدأ المحادثة", "Diz olá e começa a conversa", "Saluda y comienza la conversación", "打个招呼，开始聊天", "打聲招呼，開始聊天", "인사를 건네고 대화를 시작하세요", "挨拶して会話を始めましょう"),
    "Sending invitation…" to listOf("Sending invitation…", "Inatuma mwaliko…", "Envoi de l’invitation…", "جارٍ إرسال الدعوة…", "A enviar o convite…", "Enviando invitación…", "正在发送邀请…", "正在傳送邀請…", "초대 보내는 중…", "招待を送信中…")
)

private fun appTextCommonPart14(): Map<String, List<String>> = mapOf(
    "Sign in securely with your email. Your email is private and is never your public username." to listOf("Sign in securely with your email. Your email is private and is never your public username.", "Ingia kwa usalama ukitumia barua pepe yako. Barua pepe yako ni ya faragha na haitakuwa jina lako la umma.", "Connectez-vous en toute sécurité avec votre adresse e-mail. Elle reste privée et ne devient jamais votre nom d’utilisateur public.", "سجّل الدخول بأمان باستخدام بريدك الإلكتروني. يظل بريدك خاصًا ولا يُستخدم أبدًا كاسم مستخدم عام.", "Inicia sessão com segurança usando o teu e-mail. O teu e-mail é privado e nunca será o teu nome de utilizador público.", "Inicia sesión de forma segura con tu correo. Tu correo es privado y nunca será tu nombre de usuario público.", "使用电子邮件安全登录。邮箱仅供私人使用，绝不会作为公开用户名。", "使用電子郵件安全登入。電子郵件僅供私人使用，絕不會作為公開使用者名稱。", "이메일로 안전하게 로그인하세요. 이메일은 비공개이며 공개 사용자 이름으로 사용되지 않습니다.", "メールアドレスで安全にログインします。メールアドレスは非公開で、公開ユーザー名にはなりません。"),
    "Sign out of this device. Your HangOwler account will not be deleted." to listOf("Sign out of this device. Your HangOwler account will not be deleted.", "Ondoka kwenye kifaa hiki. Akaunti yako ya HangOwler haitafutwa.", "Déconnectez-vous de cet appareil. Votre compte HangOwler ne sera pas supprimé.", "سجّل الخروج من هذا الجهاز. لن يتم حذف حساب HangOwler الخاص بك.", "Termina sessão neste dispositivo. A tua conta HangOwler não será eliminada.", "Cierra sesión en este dispositivo. Tu cuenta de HangOwler no se eliminará.", "退出此设备上的登录。你的 HangOwler 账户不会被删除。", "登出此裝置。你的 HangOwler 帳戶不會被刪除。", "이 기기에서 로그아웃합니다. HangOwler 계정은 삭제되지 않습니다.", "この端末からログアウトします。HangOwler アカウントは削除されません。"),
    "Syncing your calls from your account…" to listOf("Syncing your calls from your account…", "Inasawazisha simu zako kutoka kwenye akaunti yako…", "Synchronisation de vos appels depuis votre compte…", "جارٍ مزامنة مكالماتك من حسابك…", "A sincronizar as tuas chamadas a partir da conta…", "Sincronizando tus llamadas desde tu cuenta…", "正在从你的账户同步通话记录…", "正在從你的帳戶同步通話記錄…", "계정에서 통화 기록을 동기화하는 중…", "アカウントから通話履歴を同期中…"),
    "Telegram X-inspired notification controls. These preferences are stored on this device." to listOf("Telegram X-inspired notification controls. These preferences are stored on this device.", "Vidhibiti vya arifa vilivyochochewa na Telegram X. Mapendeleo haya huhifadhiwa kwenye kifaa hiki.", "Commandes de notification inspirées de Telegram X. Ces préférences sont enregistrées sur cet appareil.", "عناصر تحكم في الإشعارات مستوحاة من Telegram X. تُحفظ هذه التفضيلات على هذا الجهاز.", "Controlos de notificações inspirados no Telegram X. Estas preferências são guardadas neste dispositivo.", "Controles de notificaciones inspirados en Telegram X. Estas preferencias se guardan en este dispositivo.", "受 Telegram X 启发的通知控制选项。这些偏好设置保存在此设备上。", "受 Telegram X 啟發的通知控制選項。這些偏好設定會儲存在此裝置上。", "Telegram X에서 영감을 받은 알림 제어 기능입니다. 이 설정은 이 기기에 저장됩니다.", "Telegram X に着想を得た通知コントロールです。これらの設定はこの端末に保存されます。"),
    "Update Center" to listOf("Update Center", "Kituo cha masasisho", "Centre de mises à jour", "مركز التحديثات", "Centro de atualizações", "Centro de actualizaciones", "更新中心", "更新中心", "업데이트 센터", "アップデートセンター"),
    "Video call" to listOf("Video call", "Simu ya video", "Appel vidéo", "مكالمة فيديو", "Chamada de vídeo", "Videollamada", "视频通话", "視訊通話", "영상 통화", "ビデオ通話"),
    "Voice and video calls are unavailable in group conversations." to listOf("Voice and video calls are unavailable in group conversations.", "Simu za sauti na video hazipatikani kwenye mazungumzo ya kikundi.", "Les appels audio et vidéo ne sont pas disponibles dans les conversations de groupe.", "المكالمات الصوتية والمرئية غير متاحة في المحادثات الجماعية.", "As chamadas de áudio e vídeo não estão disponíveis em conversas de grupo.", "Las llamadas de audio y vídeo no están disponibles en conversaciones grupales.", "群组聊天暂不支持语音和视频通话。", "群組聊天目前不支援語音和視訊通話。", "그룹 대화에서는 음성 및 영상 통화를 사용할 수 없습니다.", "グループチャットでは音声通話とビデオ通話を利用できません。"),
    "Waiting for the other participant’s video…" to listOf("Waiting for the other participant’s video…", "Inasubiri video ya mshiriki mwingine…", "En attente de la vidéo de l’autre participant…", "في انتظار فيديو المشارك الآخر…", "À espera do vídeo do outro participante…", "Esperando el vídeo del otro participante…", "正在等待对方的视频…", "正在等待對方的視訊…", "상대방의 영상을 기다리는 중…", "相手の映像を待っています…"),
    "Wi-Fi only downloads" to listOf("Wi-Fi only downloads", "Vipakuliwa vya Wi-Fi pekee", "Téléchargements en Wi-Fi uniquement", "التنزيل عبر Wi-Fi فقط", "Transferências apenas por Wi-Fi", "Descargas solo por Wi-Fi", "仅通过 Wi-Fi 下载", "僅透過 Wi-Fi 下載", "Wi-Fi로만 다운로드", "Wi-Fi のみでダウンロード"),
    "You can also finish now and invite members later." to listOf("You can also finish now and invite members later.", "Unaweza pia kumaliza sasa na kuwaalika wanachama baadaye.", "Vous pouvez aussi terminer maintenant et inviter des membres plus tard.", "يمكنك أيضًا الانتهاء الآن ودعوة الأعضاء لاحقًا.", "Também podes terminar agora e convidar membros mais tarde.", "También puedes terminar ahora e invitar a miembros más tarde.", "你也可以现在完成，稍后再邀请成员。", "你也可以現在完成，稍後再邀請成員。", "지금 완료하고 나중에 멤버를 초대할 수도 있습니다.", "今すぐ完了して、後からメンバーを招待することもできます。"),
    "Your call history will appear here on every device." to listOf("Your call history will appear here on every device.", "Historia ya simu zako itaonekana hapa kwenye kila kifaa.", "Votre historique d’appels apparaîtra ici sur tous vos appareils.", "سيظهر سجل مكالماتك هنا على جميع أجهزتك.", "O teu histórico de chamadas aparecerá aqui em todos os dispositivos.", "Tu historial de llamadas aparecerá aquí en todos los dispositivos.", "你的通话记录会显示在每台设备的此处。", "你的通話記錄會顯示在每台裝置的此處。", "모든 기기에서 통화 기록을 여기서 볼 수 있습니다.", "通話履歴はすべての端末でここに表示されます。"),
    "Your details" to listOf("Your details", "Taarifa zako", "Vos informations", "تفاصيلك", "Os teus dados", "Tus datos", "你的资料", "你的資料", "내 정보", "あなたの情報"),
    "Your email remains private" to listOf("Your email remains private", "Barua pepe yako inabaki kuwa ya faragha", "Votre adresse e-mail reste privée", "يبقى بريدك الإلكتروني خاصًا", "O teu e-mail continua privado", "Tu correo electrónico sigue siendo privado", "你的电子邮件仍为私密信息", "你的電子郵件仍為私人資訊", "이메일은 계속 비공개로 유지됩니다", "メールアドレスは引き続き非公開です"),
    "Your location is never shared until you request access, a recipient approves, and you choose to share. You can stop sharing at any time." to listOf("Your location is never shared until you request access, a recipient approves, and you choose to share. You can stop sharing at any time.", "Mahali ulipo hashirikishwi hadi uombe ruhusa, mpokeaji aidhinishe, na uchague kushiriki. Unaweza kusitisha kushiriki wakati wowote.", "Votre position n’est jamais partagée avant que vous demandiez l’accès, que le destinataire l’approuve et que vous choisissiez de la partager. Vous pouvez arrêter le partage à tout moment.", "لا تتم مشاركة موقعك مطلقًا حتى تطلب الإذن ويوافق المستلم وتختار أنت المشاركة. يمكنك إيقاف المشاركة في أي وقت.", "A tua localização nunca é partilhada até pedires acesso, o destinatário aprovar e escolheres partilhar. Podes parar a partilha a qualquer momento.", "Tu ubicación nunca se comparte hasta que solicites acceso, el destinatario lo apruebe y tú elijas compartirla. Puedes dejar de compartir en cualquier momento.", "只有在你请求访问、接收者批准且你选择共享后，才会共享你的位置。你可以随时停止共享。", "只有在你要求存取、接收者核准且你選擇分享後，才會分享你的位置。你可以隨時停止分享。", "위치 접근을 요청하고 수신자가 승인한 뒤 사용자가 공유를 선택하기 전까지 위치는 공유되지 않습니다. 언제든 공유를 중지할 수 있습니다.", "アクセスをリクエストし、受信者が承認し、あなたが共有を選択するまで位置情報は共有されません。いつでも共有を停止できます。"),
    "Your username" to listOf("Your username", "Jina lako la mtumiaji", "Votre nom d’utilisateur", "اسم المستخدم الخاص بك", "O teu nome de utilizador", "Tu nombre de usuario", "你的用户名", "你的使用者名稱", "사용자 이름", "ユーザー名"),
    "Call ringtone" to listOf("Call ringtone", "Mlio wa simu", "Sonnerie des appels", "نغمة رنين المكالمات", "Toque de chamada", "Tono de llamada", "来电铃声", "來電鈴聲", "전화 벨소리", "着信音"),
    "For message notifications only" to listOf("For message notifications only", "Kwa arifa za ujumbe pekee", "Pour les notifications de messages uniquement", "لإشعارات الرسائل فقط", "Apenas para notificações de mensagens", "Solo para notificaciones de mensajes", "仅用于消息通知", "僅用於訊息通知", "메시지 알림 전용", "メッセージ通知専用"),
    "Original HangOwler password" to listOf("Original HangOwler password", "Nenosiri la awali la HangOwler", "Mot de passe HangOwler d’origine", "كلمة مرور HangOwler الأصلية", "Palavra-passe original do HangOwler", "Contraseña original de HangOwler", "原 HangOwler 密码", "原始 HangOwler 密碼", "기존 HangOwler 비밀번호", "元のHangOwlerパスワード"),
    "Enter your original HangOwler password below, then tap Sign in again to finish upgrading your account." to listOf("Enter your original HangOwler password below, then tap Sign in again to finish upgrading your account.", "Weka nenosiri lako la awali la HangOwler hapa chini, kisha uguse Ingia tena ili kukamilisha uboreshaji wa akaunti yako.", "Saisissez ci-dessous votre mot de passe HangOwler d’origine, puis appuyez de nouveau sur Se connecter pour terminer la mise à niveau de votre compte.", "أدخل كلمة مرور HangOwler الأصلية أدناه، ثم اضغط على تسجيل الدخول مرة أخرى لإكمال ترقية حسابك.", "Introduza abaixo a sua palavra-passe original do HangOwler e toque novamente em Iniciar sessão para concluir a atualização da conta.", "Introduce abajo tu contraseña original de HangOwler y toca Iniciar sesión otra vez para terminar de actualizar tu cuenta.", "请在下方输入您原来的 HangOwler 密码，然后再次点按登录以完成账户升级。", "請在下方輸入您原本的 HangOwler 密碼，然後再次點選登入以完成帳戶升級。", "아래에 기존 HangOwler 비밀번호를 입력한 다음 다시 로그인을 눌러 계정 업그레이드를 완료하세요.", "以下に元のHangOwlerパスワードを入力し、もう一度ログインをタップしてアカウントのアップグレードを完了してください。")
)

internal fun appText(key: String, language: AppLanguage): String {
    val t = appTextTPart0() + appTextTPart1()
    val additional = when (language) {
        AppLanguage.ChineseSimplified -> mapOf(
            "Check for updates" to "检查更新",
            "Install" to "安装",
            "Wi-Fi only downloads" to "仅通过 Wi-Fi 下载",
            "Avoid mobile-data charges when downloading APK updates." to "下载 APK 更新时避免产生移动数据费用。",
            "Chats" to "聊天", "Calls" to "通话", "Contacts" to "联系人", "Settings" to "设置", "Profile" to "个人资料",
            "Language" to "语言", "Choose the language used throughout HangOwler." to "选择 HangOwler 全应用使用的语言。",
            "Privacy" to "隐私", "Control the activity information other people can see." to "管理其他人可以看到的活动信息。",
            "Blocked users" to "已屏蔽用户", "People you block cannot contact you through HangOwler." to "你屏蔽的人无法通过 HangOwler 联系你。",
            "Account" to "账户", "Sign out" to "退出登录", "Your conversations, all in one place" to "在一个地方查看所有聊天",
            "Your calls and recent activity" to "你的通话和最近活动", "Find people and start connecting" to "寻找好友并开始联系",
            "Make HangOwler feel like yours" to "自定义你的 HangOwler", "Your identity on HangOwler" to "你在 HangOwler 上的身份",
            "Discover and follow HangOwler channels" to "发现并关注 HangOwler 频道", "Back to chats" to "返回聊天",
            "Channels" to "频道", "Refresh" to "刷新", "Syncing…" to "正在同步…",
            "Discover channels" to "发现频道",
            "Follow public channels or create your own." to "关注公开频道或创建自己的频道。",
            "Create" to "创建",
            "Leave" to "退出",
            "Invite by username" to "通过用户名邀请",
            "Write a channel post" to "撰写频道帖子",
            "Recent posts" to "最近帖子",
            "Create a channel" to "创建频道",
            "Channel name" to "频道名称",
            "Channel username" to "频道用户名",
            "Description" to "简介",
            "Public channel" to "公开频道",
            "Cancel" to "取消",
            "Your call space" to "通话空间",
            "Your conversations are where calls begin. Incoming calls appear here while you're using HangOwler." to "通话从聊天开始。使用 HangOwler 时，来电会显示在这里。",
            "Video" to "视频",
            "Waiting for the other participant’s video…" to "正在等待对方的视频…",
            "Answer" to "接听",
            "Decline" to "拒绝",
            "Flip" to "切换摄像头",
            "End call" to "结束通话",
            "Dismiss" to "关闭",
            "No active calls" to "没有正在进行的通话",
            "Call history" to "通话记录",
            "Email address" to "电子邮件地址",
            "Password" to "密码",
            "Forgot password?" to "忘记密码？",
            "Try again" to "重试",
            "Show last seen" to "显示最后上线时间",
            "Saving…" to "正在保存…",
            "Loading privacy settings…" to "正在加载隐私设置…",
            "Loading blocked users…" to "正在加载已屏蔽用户…",
            "You haven't blocked anyone." to "你尚未屏蔽任何人。",
            "Unblock" to "取消屏蔽",
            "Updating…" to "正在更新…",
            "Sign out of this device. Your HangOwler account will not be deleted." to "退出此设备。你的 HangOwler 账户不会被删除。",
            "Please wait…" to "请稍候…",
            "More settings are on the way" to "更多设置即将推出",
            "Your details" to "你的资料",
            "Keep your public profile up to date." to "保持你的公开个人资料为最新状态。",
            "Display name" to "显示名称",
            "About you" to "关于你",
            "Presence" to "在线状态",
            "Your username" to "你的用户名",
            "Voice and video calls are unavailable in group conversations." to "群组聊天暂不支持语音和视频通话。",
            "Refresh messages" to "刷新消息",
            "Mark as read" to "标记为已读",
            "Clear read status" to "清除已读状态",
            "Disappearing messages" to "阅后即焚消息",
            "Group members" to "群组成员",
            "Report group" to "举报群组",
            "Location sharing" to "位置共享",
            "Messages couldn't load" to "无法加载消息",
            "Retry" to "重试",
            "Say hello and start the conversation" to "打个招呼，开始聊天吧",
            "Reply" to "回复",
            "React 👍" to "回应 👍",
            "Edit message" to "编辑消息",
            "Delete message" to "删除消息",
            "Replying to" to "正在回复",
            "Remove" to "移除",
            "Write a message…" to "输入消息…",
            "Request permission from this chat" to "请求此聊天的位置权限",
            "Requests waiting for your decision" to "等待你处理的请求",
            "No pending requests." to "没有待处理的请求。",
            "Approve" to "允许",
            "Your sharing" to "你的位置共享",
            "Stop sharing my location" to "停止共享我的位置",
            "Locations shared with you" to "与你共享的位置",
            "No active shared locations." to "没有正在共享的位置。",
            "Coordinates: " to "坐标：",
            "Close" to "关闭",
            "Choose how long new messages remain in this conversation." to "选择新消息在此聊天中保留的时间。",
            "participants" to "位参与者",
            "Invite username" to "邀请用户名",
            "Sending invitation…" to "正在发送邀请…",
            "Tell us why this group should be reviewed." to "请说明举报此群组的原因。",
            "Reason" to "原因",
            "Submit report" to "提交举报",
            "Save" to "保存",
            "Find someone new" to "寻找新朋友",
            "Search using their public HangOwler username." to "使用对方公开的 HangOwler 用户名搜索。",
            "Find" to "查找",
            "Create a group" to "创建群组",
            "HANGOWLER USERS" to "HANGOWLER 用户",
            "Block user" to "屏蔽用户",
            "Choose a group name. You can invite members next. Groups support up to 250 participants." to "为群组命名。接下来可以邀请成员。群组最多支持 250 人。",
            "Group name" to "群组名称",
            "Invite people by their public HangOwler username. You can add more members later, up to 250 participants." to "通过公开的 HangOwler 用户名邀请成员。之后仍可继续邀请，最多 250 人。",
            "Member username" to "成员用户名",
            "You can also finish now and invite members later." to "你也可以现在完成，稍后再邀请成员。",
            "Done" to "完成",
            "Finish later" to "稍后完成",
            "Incoming video call" to "视频来电",
            "Incoming audio call" to "语音来电",
            "Back to channels" to "返回频道",
            "Back" to "返回",
            "Start audio call" to "开始语音通话",
            "Start video call" to "开始视频通话",
            "Conversation options" to "聊天选项",
            "Attach file" to "添加文件",
            "Insert emoji" to "插入表情",
            "Send message" to "发送消息",
            "Message contact" to "给联系人发消息",
            "More contact actions" to "更多联系人操作",
            "Your email remains private" to "你的电子邮件地址保持私密",
            "RECENT" to "最近",
            "GROUP" to "群组",
            "OPEN" to "打开",
            "HANGOWLER" to "HANGOWLER",
            "participants" to "位成员",
            "3–24 letters, numbers or underscores" to "3–24 个字母、数字或下划线",
            "Call permission was declined. Allow microphone and camera for video calls in Android settings to call." to "通话权限已被拒绝。请在 Android 设置中允许麦克风和摄像头，以进行视频通话。",
            "The other participant couldn't be identified, so calling is unavailable." to "无法识别另一位参与者，因此无法通话。",
            "This conversation is no longer available. Refresh your chats and try again." to "此聊天已不可用。请刷新聊天列表后重试。",
            "Call details couldn't load." to "无法加载通话详情。",
            "This file type could not be identified." to "无法识别此文件类型。",
            "Choose a JPG, PNG, GIF, WebP, MP4, WebM, PDF or text file." to "请选择 JPG、PNG、GIF、WebP、MP4、WebM、PDF 或文本文件。",
            "Attachments must be 1 MB or smaller." to "附件大小必须不超过 1 MB。",
            "Could not open this file." to "无法打开此文件。",
            "Could not attach this file." to "无法附加此文件。",
            "Disappearing messages updated:" to "阅后即焚消息设置已更新：",
            "Message action failed. Try again." to "消息操作失败。请重试。",
            "Mark as read failed. Try again." to "标记为已读失败。请重试。",
            "Clear read status failed. Try again." to "清除已读状态失败。请重试。",
            "Network request failed. Check your connection and try again." to "Ombi la mtandao limeshindwa. Angalia muunganisho wako kisha ujaribu tena.",
            "Your session has expired. Sign in again." to "Kipindi chako cha kuingia kimeisha. Ingia tena.",
            "You don’t have permission to do that." to "Huna ruhusa ya kufanya hivyo.",
            "This item could not be found. Refresh and try again." to "Kipengee hiki hakikupatikana. Onyesha upya kisha ujaribu tena.",
            "The service is temporarily unavailable. Try again shortly." to "Huduma haipatikani kwa muda. Jaribu tena baada ya muda mfupi.",
            "The request was rejected. Check your details and try again." to "Ombi limekataliwa. Angalia maelezo yako kisha ujaribu tena.",
            "Group report submitted." to "群組檢舉已送出。",
            "Chat created, but its conversation ID was missing." to "聊天已建立，但缺少對話 ID。",
            "Group created, but its ID was missing." to "群組已建立，但缺少群組 ID。",
        
        "H" to "H",
        "@" to "@",
        "Loading call history" to "正在加载通话记录",
        "Syncing your calls from your account…" to "正在从你的账户同步通话记录…",
        "Call history unavailable" to "无法获取通话记录",
        "Your call history will appear here on every device." to "你的通话记录会显示在所有设备上。",
        "HangOwler user" to "HangOwler 用户",
        "Sign in securely with your email. Your email is private and is never your public username." to "使用邮箱安全登录。你的邮箱是私密信息，不会作为公开用户名。",
        "Update Center" to "更新中心",
        "Orion-inspired app update experience" to "Orion 风格的应用更新体验",
        "Automatic update checks, APK downloads, installation and update history will appear here when the native update feed is connected." to "连接原生更新源后，你可以在这里自动检查更新、下载 APK、安装更新并查看更新记录。",
        "Native in-app installation is not enabled in this build yet." to "此版本尚未启用应用内原生安装。",
        "Remind me later" to "稍后提醒",
        "Keep this update reminder preference on this device." to "此更新提醒偏好仅保存在此设备上。",
        "Notifications" to "通知",
        "Telegram X-inspired notification controls. These preferences are stored on this device." to "Telegram X 风格的通知控制。这些偏好保存在此设备上。",
        "Owl-hoot sound selection and live push-notification routing still need to be connected." to "猫头鹰鸣叫提示音选择和实时推送通知路由仍待接入。",
        "⌄" to "⌄",
        "✓" to "✓",
        "Sound and owl-hoot alerts, appearance options and in-app updates aren't available in this native build yet. We'll show them here only when they're ready to use." to "此原生版本尚未提供声音与猫头鹰鸣叫提醒、外观选项和应用内更新。功能可用后才会在此显示。",
        "Call details are not ready yet. Try again in a moment." to "通话详情尚未准备好，请稍后重试。",
        "A call is already in progress." to "已有通话正在进行。",
        "HangOwler conversation" to "HangOwler 对话",
        "Audio call" to "语音通话",
        "Video call" to "视频通话",
        "Replying to: " to "正在回复：",
        "Your location is never shared until you request access, a recipient approves, and you choose to share. You can stop sharing at any time." to "只有在你发起请求、接收方批准并选择共享后，才会共享你的位置。你可以随时停止共享。",
        "@username" to "@用户名",
    )
        AppLanguage.ChineseTraditionalTaiwan -> mapOf(
            "Check for updates" to "檢查更新",
            "Install" to "安裝",
            "Wi-Fi only downloads" to "僅透過 Wi-Fi 下載",
            "Avoid mobile-data charges when downloading APK updates." to "下載 APK 更新時避免產生行動數據費用。",
            "Chats" to "聊天", "Calls" to "通話", "Contacts" to "聯絡人", "Settings" to "設定", "Profile" to "個人資料",
            "Language" to "語言", "Choose the language used throughout HangOwler." to "選擇 HangOwler 全應用程式使用的語言。",
            "Privacy" to "隱私", "Control the activity information other people can see." to "管理其他人可以看到的活動資訊。",
            "Blocked users" to "已封鎖的使用者", "People you block cannot contact you through HangOwler." to "你封鎖的人無法透過 HangOwler 聯絡你。",
            "Account" to "帳戶", "Sign out" to "登出", "Your conversations, all in one place" to "在同一處查看所有聊天",
            "Your calls and recent activity" to "你的通話和最近活動", "Find people and start connecting" to "尋找好友並開始聯絡",
            "Make HangOwler feel like yours" to "自訂你的 HangOwler", "Your identity on HangOwler" to "你在 HangOwler 上的身分",
            "Discover and follow HangOwler channels" to "探索並追蹤 HangOwler 頻道", "Back to chats" to "返回聊天",
            "Channels" to "頻道", "Refresh" to "重新整理", "Syncing…" to "正在同步…",
            "Discover channels" to "探索頻道",
            "Follow public channels or create your own." to "追蹤公開頻道或建立自己的頻道。",
            "Create" to "建立",
            "Leave" to "離開",
            "Invite by username" to "透過使用者名稱邀請",
            "Write a channel post" to "撰寫頻道貼文",
            "Recent posts" to "最新貼文",
            "Create a channel" to "建立頻道",
            "Channel name" to "頻道名稱",
            "Channel username" to "頻道使用者名稱",
            "Description" to "簡介",
            "Public channel" to "公開頻道",
            "Cancel" to "取消",
            "Your call space" to "通話空間",
            "Your conversations are where calls begin. Incoming calls appear here while you're using HangOwler." to "通話從聊天開始。使用 HangOwler 時，來電會顯示在這裡。",
            "Video" to "視訊",
            "Waiting for the other participant’s video…" to "正在等待對方的視訊…",
            "Answer" to "接聽",
            "Decline" to "拒絕",
            "Flip" to "切換鏡頭",
            "End call" to "結束通話",
            "Dismiss" to "關閉",
            "No active calls" to "沒有進行中的通話",
            "Call history" to "通話紀錄",
            "Email address" to "電子郵件地址",
            "Password" to "密碼",
            "Forgot password?" to "忘記密碼？",
            "Try again" to "再試一次",
            "Show last seen" to "顯示最後上線時間",
            "Saving…" to "正在儲存…",
            "Loading privacy settings…" to "正在載入隱私設定…",
            "Loading blocked users…" to "正在載入封鎖的使用者…",
            "You haven't blocked anyone." to "你尚未封鎖任何人。",
            "Unblock" to "解除封鎖",
            "Updating…" to "正在更新…",
            "Sign out of this device. Your HangOwler account will not be deleted." to "從此裝置登出。你的 HangOwler 帳戶不會被刪除。",
            "Please wait…" to "請稍候…",
            "More settings are on the way" to "更多設定即將推出",
            "Your details" to "你的資料",
            "Keep your public profile up to date." to "保持你的公開個人資料為最新狀態。",
            "Display name" to "顯示名稱",
            "About you" to "關於你",
            "Presence" to "在線狀態",
            "Your username" to "你的使用者名稱",
            "Voice and video calls are unavailable in group conversations." to "群組聊天目前不支援語音和視訊通話。",
            "Refresh messages" to "重新整理訊息",
            "Mark as read" to "標示為已讀",
            "Clear read status" to "清除已讀狀態",
            "Disappearing messages" to "自動消失訊息",
            "Group members" to "群組成員",
            "Report group" to "檢舉群組",
            "Location sharing" to "位置分享",
            "Messages couldn't load" to "無法載入訊息",
            "Retry" to "重試",
            "Say hello and start the conversation" to "打聲招呼，開始聊天吧",
            "Reply" to "回覆",
            "React 👍" to "回應 👍",
            "Edit message" to "編輯訊息",
            "Delete message" to "刪除訊息",
            "Replying to" to "正在回覆",
            "Remove" to "移除",
            "Write a message…" to "輸入訊息…",
            "Request permission from this chat" to "向此聊天請求位置權限",
            "Requests waiting for your decision" to "等待你處理的請求",
            "No pending requests." to "沒有待處理的請求。",
            "Approve" to "允許",
            "Your sharing" to "你的位置分享",
            "Stop sharing my location" to "停止分享我的位置",
            "Locations shared with you" to "與你分享的位置",
            "No active shared locations." to "沒有正在分享的位置。",
            "Coordinates: " to "座標：",
            "Close" to "關閉",
            "Choose how long new messages remain in this conversation." to "選擇新訊息在此聊天中保留的時間。",
            "Invite username" to "邀請使用者名稱",
            "Sending invitation…" to "正在傳送邀請…",
            "Tell us why this group should be reviewed." to "請說明檢舉此群組的原因。",
            "Reason" to "原因",
            "Submit report" to "提交檢舉",
            "Save" to "儲存",
            "Find someone new" to "尋找新朋友",
            "Search using their public HangOwler username." to "使用對方公開的 HangOwler 使用者名稱搜尋。",
            "Find" to "尋找",
            "Create a group" to "建立群組",
            "HANGOWLER USERS" to "HANGOWLER 使用者",
            "Block user" to "封鎖使用者",
            "Group name" to "群組名稱",
            "Member username" to "成員使用者名稱",
            "Done" to "完成",
            "Finish later" to "稍後完成",
            "Incoming video call" to "視訊來電",
            "Incoming audio call" to "語音來電",
            "Back to channels" to "返回頻道",
            "Back" to "返回",
            "Start audio call" to "開始語音通話",
            "Start video call" to "開始視訊通話",
            "Conversation options" to "聊天選項",
            "Attach file" to "附加檔案",
            "Insert emoji" to "插入表情符號",
            "Send message" to "傳送訊息",
            "Message contact" to "傳送訊息給聯絡人",
            "More contact actions" to "更多聯絡人操作",
            "Your email remains private" to "你的電子郵件地址會保持隱私",
            "RECENT" to "最近",
            "GROUP" to "群組",
            "OPEN" to "開啟",
            "HANGOWLER" to "HANGOWLER",
            "participants" to "位成員",
            "3–24 letters, numbers or underscores" to "3–24 個英文字母、數字或底線",
            "Call permission was declined. Allow microphone and camera for video calls in Android settings to call." to "通話權限遭到拒絕。請在 Android 設定中允許麥克風和相機，以進行視訊通話。",
            "The other participant couldn't be identified, so calling is unavailable." to "無法識別另一位參與者，因此無法通話。",
            "This conversation is no longer available. Refresh your chats and try again." to "此聊天已無法使用。請重新整理聊天列表後再試一次。",
            "Call details couldn't load." to "無法載入通話詳細資料。",
            "This file type could not be identified." to "無法識別此檔案類型。",
            "Choose a JPG, PNG, GIF, WebP, MP4, WebM, PDF or text file." to "請選擇 JPG、PNG、GIF、WebP、MP4、WebM、PDF 或文字檔。",
            "Attachments must be 1 MB or smaller." to "附件大小必須為 1 MB 或以下。",
            "Could not open this file." to "無法開啟此檔案。",
            "Could not attach this file." to "無法附加此檔案。",
            "Disappearing messages updated:" to "自動消失訊息設定已更新：",
            "Message action failed. Try again." to "訊息操作失敗。請再試一次。",
            "Mark as read failed. Try again." to "標示為已讀失敗。請再試一次。",
            "Clear read status failed. Try again." to "清除已讀狀態失敗。請再試一次。",
            "Network request failed. Check your connection and try again." to "La requête réseau a échoué. Vérifiez votre connexion et réessayez.",
            "Your session has expired. Sign in again." to "Votre session a expiré. Reconnectez-vous.",
            "You don’t have permission to do that." to "Vous n’avez pas l’autorisation d’effectuer cette action.",
            "This item could not be found. Refresh and try again." to "Élément introuvable. Actualisez et réessayez.",
            "The service is temporarily unavailable. Try again shortly." to "Le service est temporairement indisponible. Réessayez bientôt.",
            "The request was rejected. Check your details and try again." to "La demande a été refusée. Vérifiez vos informations et réessayez.",
            "Group report submitted." to "그룹 신고가 제출되었습니다.",
            "Chat created, but its conversation ID was missing." to "채팅이 생성되었지만 대화 ID가 없습니다.",
            "Group created, but its ID was missing." to "그룹이 생성되었지만 그룹 ID가 없습니다.",
        
        "H" to "H",
        "@" to "@",
        "Loading call history" to "正在載入通話記錄",
        "Syncing your calls from your account…" to "正在從你的帳戶同步通話記錄…",
        "Call history unavailable" to "無法取得通話記錄",
        "Your call history will appear here on every device." to "你的通話記錄會顯示在所有裝置上。",
        "HangOwler user" to "HangOwler 使用者",
        "Sign in securely with your email. Your email is private and is never your public username." to "使用電子郵件安全登入。你的電子郵件是私人資訊，不會作為公開使用者名稱。",
        "Update Center" to "更新中心",
        "Orion-inspired app update experience" to "Orion 風格的應用程式更新體驗",
        "Automatic update checks, APK downloads, installation and update history will appear here when the native update feed is connected." to "連接原生更新來源後，你可以在這裡自動檢查更新、下載 APK、安裝更新並查看更新記錄。",
        "Native in-app installation is not enabled in this build yet." to "此版本尚未啟用應用程式內原生安裝。",
        "Remind me later" to "稍後提醒",
        "Keep this update reminder preference on this device." to "此更新提醒偏好僅儲存在此裝置上。",
        "Notifications" to "通知",
        "Telegram X-inspired notification controls. These preferences are stored on this device." to "Telegram X 風格的通知控制。這些偏好會儲存在此裝置上。",
        "Owl-hoot sound selection and live push-notification routing still need to be connected." to "貓頭鷹鳴叫提示音選擇與即時推播通知路由仍待連接。",
        "⌄" to "⌄",
        "✓" to "✓",
        "Sound and owl-hoot alerts, appearance options and in-app updates aren't available in this native build yet. We'll show them here only when they're ready to use." to "此原生版本尚未提供聲音與貓頭鷹鳴叫提醒、外觀選項及應用程式內更新。功能就緒後才會在此顯示。",
        "Call details are not ready yet. Try again in a moment." to "通話詳細資料尚未準備好，請稍後再試。",
        "A call is already in progress." to "目前已有通話正在進行。",
        "HangOwler conversation" to "HangOwler 對話",
        "Audio call" to "語音通話",
        "Video call" to "視訊通話",
        "Replying to: " to "正在回覆：",
        "Your location is never shared until you request access, a recipient approves, and you choose to share. You can stop sharing at any time." to "只有在你提出要求、接收者核准並選擇分享後，才會分享你的位置。你可以隨時停止分享。",
        "@username" to "@使用者名稱",
        "Invite people by their public HangOwler username. You can add more members later, up to 250 participants." to "透過公開的 HangOwler 使用者名稱邀請成員。之後仍可繼續新增，最多 250 人。",
        "You can also finish now and invite members later." to "你也可以先完成建立，稍後再邀請成員。",
    )
        AppLanguage.Korean -> mapOf(
            "Check for updates" to "업데이트 확인",
            "Install" to "설치",
            "Wi-Fi only downloads" to "Wi-Fi로만 다운로드",
            "Avoid mobile-data charges when downloading APK updates." to "APK 업데이트 다운로드 시 모바일 데이터 요금이 발생하지 않도록 합니다.",
            "Chats" to "채팅", "Calls" to "통화", "Contacts" to "연락처", "Settings" to "설정", "Profile" to "프로필",
            "Language" to "언어", "Choose the language used throughout HangOwler." to "HangOwler 전체에서 사용할 언어를 선택하세요.",
            "Privacy" to "개인정보 보호", "Control the activity information other people can see." to "다른 사람에게 표시되는 활동 정보를 관리하세요.",
            "Blocked users" to "차단된 사용자", "People you block cannot contact you through HangOwler." to "차단한 사용자는 HangOwler에서 연락할 수 없습니다.",
            "Account" to "계정", "Sign out" to "로그아웃", "Your conversations, all in one place" to "모든 대화를 한곳에서",
            "Your calls and recent activity" to "통화 및 최근 활동", "Find people and start connecting" to "사람을 찾아 대화를 시작하세요",
            "Make HangOwler feel like yours" to "나만의 HangOwler로 꾸며보세요", "Your identity on HangOwler" to "HangOwler에서의 내 프로필",
            "Discover and follow HangOwler channels" to "HangOwler 채널을 찾아 팔로우하세요", "Back to chats" to "채팅으로 돌아가기",
            "Channels" to "채널", "Refresh" to "새로고침", "Syncing…" to "동기화 중…",
            "Discover channels" to "채널 탐색",
            "Follow public channels or create your own." to "공개 채널을 팔로우하거나 나만의 채널을 만드세요.",
            "Create" to "만들기",
            "Leave" to "나가기",
            "Invite by username" to "사용자 이름으로 초대",
            "Write a channel post" to "채널 게시물 작성",
            "Recent posts" to "최근 게시물",
            "Create a channel" to "채널 만들기",
            "Channel name" to "채널 이름",
            "Channel username" to "채널 사용자 이름",
            "Description" to "설명",
            "Public channel" to "공개 채널",
            "Cancel" to "취소",
            "Your call space" to "통화 공간",
            "Your conversations are where calls begin. Incoming calls appear here while you're using HangOwler." to "통화는 대화에서 시작됩니다. HangOwler 사용 중 수신 전화가 여기에 표시됩니다.",
            "Video" to "영상",
            "Waiting for the other participant’s video…" to "상대방의 영상을 기다리는 중…",
            "Answer" to "응답",
            "Decline" to "거절",
            "Flip" to "카메라 전환",
            "End call" to "통화 종료",
            "Dismiss" to "닫기",
            "No active calls" to "진행 중인 통화 없음",
            "Call history" to "통화 기록",
            "Email address" to "이메일 주소",
            "Password" to "비밀번호",
            "Forgot password?" to "비밀번호를 잊으셨나요?",
            "Try again" to "다시 시도",
            "Show last seen" to "최근 접속 시간 표시",
            "Saving…" to "저장 중…",
            "Loading privacy settings…" to "개인정보 설정 불러오는 중…",
            "Loading blocked users…" to "차단된 사용자 불러오는 중…",
            "You haven't blocked anyone." to "차단한 사용자가 없습니다.",
            "Unblock" to "차단 해제",
            "Updating…" to "업데이트 중…",
            "Sign out of this device. Your HangOwler account will not be deleted." to "이 기기에서 로그아웃합니다. HangOwler 계정은 삭제되지 않습니다.",
            "Please wait…" to "잠시 기다려 주세요…",
            "More settings are on the way" to "추가 설정 준비 중",
            "Your details" to "내 정보",
            "Keep your public profile up to date." to "공개 프로필을 최신 상태로 유지하세요.",
            "Display name" to "표시 이름",
            "About you" to "소개",
            "Presence" to "상태",
            "Your username" to "사용자 이름",
            "Voice and video calls are unavailable in group conversations." to "그룹 대화에서는 음성 및 영상 통화를 사용할 수 없습니다.",
            "Refresh messages" to "메시지 새로고침",
            "Mark as read" to "읽음으로 표시",
            "Clear read status" to "읽음 상태 지우기",
            "Disappearing messages" to "사라지는 메시지",
            "Group members" to "그룹 멤버",
            "Report group" to "그룹 신고",
            "Location sharing" to "위치 공유",
            "Messages couldn't load" to "메시지를 불러오지 못했습니다",
            "Retry" to "다시 시도",
            "Say hello and start the conversation" to "인사를 건네고 대화를 시작하세요",
            "Reply" to "답장",
            "React 👍" to "반응 👍",
            "Edit message" to "메시지 수정",
            "Delete message" to "메시지 삭제",
            "Replying to" to "답장 대상",
            "Remove" to "삭제",
            "Write a message…" to "메시지 입력…",
            "Request permission from this chat" to "이 대화에서 위치 권한 요청",
            "Requests waiting for your decision" to "승인을 기다리는 요청",
            "No pending requests." to "대기 중인 요청이 없습니다.",
            "Approve" to "승인",
            "Your sharing" to "내 위치 공유",
            "Stop sharing my location" to "내 위치 공유 중지",
            "Locations shared with you" to "나와 공유된 위치",
            "No active shared locations." to "공유 중인 위치가 없습니다.",
            "Coordinates: " to "좌표: ",
            "Close" to "닫기",
            "Choose how long new messages remain in this conversation." to "새 메시지가 이 대화에 남아 있을 기간을 선택하세요.",
            "Invite username" to "사용자 이름 초대",
            "Sending invitation…" to "초대 전송 중…",
            "Tell us why this group should be reviewed." to "이 그룹을 검토해야 하는 이유를 알려주세요.",
            "Reason" to "이유",
            "Submit report" to "신고 제출",
            "Save" to "저장",
            "Find someone new" to "새로운 사람 찾기",
            "Search using their public HangOwler username." to "공개 HangOwler 사용자 이름으로 검색하세요.",
            "Find" to "찾기",
            "Create a group" to "그룹 만들기",
            "HANGOWLER USERS" to "HANGOWLER 사용자",
            "Block user" to "사용자 차단",
            "Group name" to "그룹 이름",
            "Member username" to "멤버 사용자 이름",
            "Done" to "완료",
            "Finish later" to "나중에 완료",
            "Incoming video call" to "영상 전화 수신",
            "Incoming audio call" to "음성 전화 수신",
            "Back to channels" to "채널로 돌아가기",
            "Back" to "뒤로",
            "Start audio call" to "음성 통화 시작",
            "Start video call" to "영상 통화 시작",
            "Conversation options" to "대화 옵션",
            "Attach file" to "파일 첨부",
            "Insert emoji" to "이모지 삽입",
            "Send message" to "메시지 보내기",
            "Message contact" to "연락처에 메시지 보내기",
            "More contact actions" to "연락처 추가 작업",
            "Your email remains private" to "이메일 주소는 비공개로 유지됩니다",
            "RECENT" to "최근",
            "GROUP" to "그룹",
            "OPEN" to "열기",
            "HANGOWLER" to "HANGOWLER",
            "participants" to "명 참여자",
            "3–24 letters, numbers or underscores" to "영문자, 숫자 또는 밑줄 3~24자",
            "Call permission was declined. Allow microphone and camera for video calls in Android settings to call." to "통화 권한이 거부되었습니다. 영상 통화를 하려면 Android 설정에서 마이크와 카메라를 허용하세요.",
            "The other participant couldn't be identified, so calling is unavailable." to "다른 참가자를 확인할 수 없어 통화를 사용할 수 없습니다.",
            "This conversation is no longer available. Refresh your chats and try again." to "이 대화를 더 이상 사용할 수 없습니다. 채팅을 새로고침하고 다시 시도하세요.",
            "Call details couldn't load." to "통화 세부정보를 불러오지 못했습니다.",
            "This file type could not be identified." to "파일 형식을 확인할 수 없습니다.",
            "Choose a JPG, PNG, GIF, WebP, MP4, WebM, PDF or text file." to "JPG, PNG, GIF, WebP, MP4, WebM, PDF 또는 텍스트 파일을 선택하세요.",
            "Attachments must be 1 MB or smaller." to "첨부 파일은 1MB 이하여야 합니다.",
            "Could not open this file." to "이 파일을 열 수 없습니다.",
            "Could not attach this file." to "이 파일을 첨부할 수 없습니다.",
            "Disappearing messages updated:" to "사라지는 메시지 설정이 업데이트되었습니다:",
            "Message action failed. Try again." to "메시지 작업에 실패했습니다. 다시 시도하세요.",
            "Mark as read failed. Try again." to "읽음으로 표시하지 못했습니다. 다시 시도하세요.",
            "Clear read status failed. Try again." to "읽음 상태를 지우지 못했습니다. 다시 시도하세요.",
            "Network request failed. Check your connection and try again." to "فشل طلب الشبكة. تحقق من اتصالك وحاول مرة أخرى.",
            "Your session has expired. Sign in again." to "انتهت صلاحية جلستك. سجّل الدخول مرة أخرى.",
            "You don’t have permission to do that." to "ليس لديك إذن لتنفيذ ذلك.",
            "This item could not be found. Refresh and try again." to "تعذر العثور على هذا العنصر. حدّث الصفحة وحاول مرة أخرى.",
            "The service is temporarily unavailable. Try again shortly." to "الخدمة غير متاحة مؤقتًا. حاول مرة أخرى بعد قليل.",
            "The request was rejected. Check your details and try again." to "تم رفض الطلب. تحقق من بياناتك وحاول مرة أخرى.",
            "Group report submitted." to "グループの報告を送信しました。",
            "Chat created, but its conversation ID was missing." to "チャットは作成されましたが、会話IDがありません。",
            "Group created, but its ID was missing." to "グループは作成されましたが、グループIDがありません。",
        
        "H" to "H",
        "@" to "@",
        "Loading call history" to "통화 기록 불러오는 중",
        "Syncing your calls from your account…" to "계정에서 통화 기록 동기화 중…",
        "Call history unavailable" to "통화 기록을 사용할 수 없습니다",
        "Your call history will appear here on every device." to "통화 기록이 모든 기기에 표시됩니다.",
        "HangOwler user" to "HangOwler 사용자",
        "Sign in securely with your email. Your email is private and is never your public username." to "이메일로 안전하게 로그인하세요. 이메일은 비공개이며 공개 사용자 이름으로 사용되지 않습니다.",
        "Update Center" to "업데이트 센터",
        "Orion-inspired app update experience" to "Orion 스타일 앱 업데이트 환경",
        "Automatic update checks, APK downloads, installation and update history will appear here when the native update feed is connected." to "네이티브 업데이트 피드가 연결되면 자동 업데이트 확인, APK 다운로드 및 설치, 업데이트 기록이 여기에 표시됩니다.",
        "Native in-app installation is not enabled in this build yet." to "이 빌드에서는 아직 앱 내 네이티브 설치를 사용할 수 없습니다.",
        "Remind me later" to "나중에 알림",
        "Keep this update reminder preference on this device." to "업데이트 알림 설정은 이 기기에 저장됩니다.",
        "Notifications" to "알림",
        "Telegram X-inspired notification controls. These preferences are stored on this device." to "Telegram X 스타일 알림 설정입니다. 이 설정은 이 기기에 저장됩니다.",
        "Owl-hoot sound selection and live push-notification routing still need to be connected." to "부엉이 울음 알림음 선택과 실시간 푸시 알림 연결은 아직 필요합니다.",
        "⌄" to "⌄",
        "✓" to "✓",
        "Sound and owl-hoot alerts, appearance options and in-app updates aren't available in this native build yet. We'll show them here only when they're ready to use." to "이 네이티브 빌드에서는 아직 소리 및 부엉이 울음 알림, 화면 설정, 앱 내 업데이트를 사용할 수 없습니다. 준비되면 여기에 표시됩니다.",
        "Call details are not ready yet. Try again in a moment." to "통화 정보가 아직 준비되지 않았습니다. 잠시 후 다시 시도하세요.",
        "A call is already in progress." to "이미 통화가 진행 중입니다.",
        "HangOwler conversation" to "HangOwler 대화",
        "Audio call" to "음성 통화",
        "Video call" to "영상 통화",
        "Replying to: " to "답장 대상: ",
        "Your location is never shared until you request access, a recipient approves, and you choose to share. You can stop sharing at any time." to "접근을 요청하고 수신자가 승인한 뒤 직접 공유를 선택해야 위치가 공유됩니다. 언제든 공유를 중지할 수 있습니다.",
        "@username" to "@사용자 이름",
        "Invite people by their public HangOwler username. You can add more members later, up to 250 participants." to "공개 HangOwler 사용자 이름으로 초대하세요. 나중에 최대 250명까지 추가할 수 있습니다.",
        "You can also finish now and invite members later." to "지금 완료하고 나중에 멤버를 초대해도 됩니다.",
    )
        AppLanguage.Japanese -> mapOf(
            "Check for updates" to "アップデートを確認",
            "Install" to "インストール",
            "Wi-Fi only downloads" to "Wi-Fi 接続時のみダウンロード",
            "Avoid mobile-data charges when downloading APK updates." to "APK の更新時にモバイルデータ通信料が発生しないようにします。",
            "Chats" to "チャット", "Calls" to "通話", "Contacts" to "連絡先", "Settings" to "設定", "Profile" to "プロフィール",
            "Language" to "言語", "Choose the language used throughout HangOwler." to "HangOwler 全体で使用する言語を選択してください。",
            "Privacy" to "プライバシー", "Control the activity information other people can see." to "他のユーザーに表示するアクティビティ情報を管理します。",
            "Blocked users" to "ブロックしたユーザー", "People you block cannot contact you through HangOwler." to "ブロックしたユーザーは HangOwler で連絡できません。",
            "Account" to "アカウント", "Sign out" to "ログアウト", "Your conversations, all in one place" to "すべての会話を一か所で確認",
            "Your calls and recent activity" to "通話と最近のアクティビティ", "Find people and start connecting" to "ユーザーを探してつながりましょう",
            "Make HangOwler feel like yours" to "HangOwler を自分好みに", "Your identity on HangOwler" to "HangOwler のプロフィール",
            "Discover and follow HangOwler channels" to "HangOwler のチャンネルを見つけてフォロー", "Back to chats" to "チャットに戻る",
            "Channels" to "チャンネル", "Refresh" to "更新", "Syncing…" to "同期中…",
            "Discover channels" to "チャンネルを探す",
            "Follow public channels or create your own." to "公開チャンネルをフォローするか、自分のチャンネルを作成できます。",
            "Create" to "作成",
            "Leave" to "退出",
            "Invite by username" to "ユーザー名で招待",
            "Write a channel post" to "チャンネル投稿を書く",
            "Recent posts" to "最近の投稿",
            "Create a channel" to "チャンネルを作成",
            "Channel name" to "チャンネル名",
            "Channel username" to "チャンネルのユーザー名",
            "Description" to "説明",
            "Public channel" to "公開チャンネル",
            "Cancel" to "キャンセル",
            "Your call space" to "通話スペース",
            "Your conversations are where calls begin. Incoming calls appear here while you're using HangOwler." to "通話はチャットから始まります。HangOwler の使用中に着信がここに表示されます。",
            "Video" to "ビデオ",
            "Waiting for the other participant’s video…" to "相手のビデオを待っています…",
            "Answer" to "応答",
            "Decline" to "拒否",
            "Flip" to "カメラ切替",
            "End call" to "通話を終了",
            "Dismiss" to "閉じる",
            "No active calls" to "通話はありません",
            "Call history" to "通話履歴",
            "Email address" to "メールアドレス",
            "Password" to "パスワード",
            "Forgot password?" to "パスワードをお忘れですか？",
            "Try again" to "再試行",
            "Show last seen" to "最終オンライン時刻を表示",
            "Saving…" to "保存中…",
            "Loading privacy settings…" to "プライバシー設定を読み込み中…",
            "Loading blocked users…" to "ブロックしたユーザーを読み込み中…",
            "You haven't blocked anyone." to "ブロックしたユーザーはいません。",
            "Unblock" to "ブロック解除",
            "Updating…" to "更新中…",
            "Sign out of this device. Your HangOwler account will not be deleted." to "この端末からログアウトします。HangOwler アカウントは削除されません。",
            "Please wait…" to "お待ちください…",
            "More settings are on the way" to "その他の設定は準備中です",
            "Your details" to "あなたの情報",
            "Keep your public profile up to date." to "公開プロフィールを最新の状態に保ちましょう。",
            "Display name" to "表示名",
            "About you" to "自己紹介",
            "Presence" to "オンライン状態",
            "Your username" to "ユーザー名",
            "Voice and video calls are unavailable in group conversations." to "グループチャットでは音声通話とビデオ通話を利用できません。",
            "Refresh messages" to "メッセージを更新",
            "Mark as read" to "既読にする",
            "Clear read status" to "既読状態を解除",
            "Disappearing messages" to "消えるメッセージ",
            "Group members" to "グループメンバー",
            "Report group" to "グループを報告",
            "Location sharing" to "位置情報の共有",
            "Messages couldn't load" to "メッセージを読み込めませんでした",
            "Retry" to "再試行",
            "Say hello and start the conversation" to "挨拶して会話を始めましょう",
            "Reply" to "返信",
            "React 👍" to "リアクション 👍",
            "Edit message" to "メッセージを編集",
            "Delete message" to "メッセージを削除",
            "Replying to" to "返信先",
            "Remove" to "削除",
            "Write a message…" to "メッセージを入力…",
            "Request permission from this chat" to "このチャットで位置情報の許可をリクエスト",
            "Requests waiting for your decision" to "確認待ちのリクエスト",
            "No pending requests." to "保留中のリクエストはありません。",
            "Approve" to "許可",
            "Your sharing" to "自分の共有",
            "Stop sharing my location" to "位置情報の共有を停止",
            "Locations shared with you" to "共有された位置情報",
            "No active shared locations." to "共有中の位置情報はありません。",
            "Coordinates: " to "座標: ",
            "Close" to "閉じる",
            "Choose how long new messages remain in this conversation." to "新しいメッセージをこの会話に残す期間を選択してください。",
            "Invite username" to "ユーザー名で招待",
            "Sending invitation…" to "招待を送信中…",
            "Tell us why this group should be reviewed." to "このグループを審査する理由を入力してください。",
            "Reason" to "理由",
            "Submit report" to "報告を送信",
            "Save" to "保存",
            "Find someone new" to "新しい人を探す",
            "Search using their public HangOwler username." to "公開 HangOwler ユーザー名で検索します。",
            "Find" to "検索",
            "Create a group" to "グループを作成",
            "HANGOWLER USERS" to "HANGOWLER ユーザー",
            "Block user" to "ユーザーをブロック",
            "Group name" to "グループ名",
            "Member username" to "メンバーのユーザー名",
            "Done" to "完了",
            "Finish later" to "後で完了",
            "Incoming video call" to "ビデオ通話の着信",
            "Incoming audio call" to "音声通話の着信",
            "Back to channels" to "チャンネルに戻る",
            "Back" to "戻る",
            "Start audio call" to "音声通話を開始",
            "Start video call" to "ビデオ通話を開始",
            "Conversation options" to "チャットのオプション",
            "Attach file" to "ファイルを添付",
            "Insert emoji" to "絵文字を挿入",
            "Send message" to "メッセージを送信",
            "Message contact" to "連絡先にメッセージを送信",
            "More contact actions" to "連絡先のその他の操作",
            "Your email remains private" to "メールアドレスは非公開です",
            "RECENT" to "最近",
            "GROUP" to "グループ",
            "OPEN" to "開く",
            "HANGOWLER" to "HANGOWLER",
            "participants" to "人の参加者",
            "3–24 letters, numbers or underscores" to "英字・数字・アンダースコアで3～24文字",
            "Call permission was declined. Allow microphone and camera for video calls in Android settings to call." to "通話の権限が拒否されました。ビデオ通話を行うには、Androidの設定でマイクとカメラを許可してください。",
            "The other participant couldn't be identified, so calling is unavailable." to "相手の参加者を確認できないため、通話を利用できません。",
            "This conversation is no longer available. Refresh your chats and try again." to "この会話は利用できなくなりました。チャットを更新して、もう一度お試しください。",
            "Call details couldn't load." to "通話の詳細を読み込めませんでした。",
            "This file type could not be identified." to "このファイル形式を識別できませんでした。",
            "Choose a JPG, PNG, GIF, WebP, MP4, WebM, PDF or text file." to "JPG、PNG、GIF、WebP、MP4、WebM、PDF、またはテキストファイルを選択してください。",
            "Attachments must be 1 MB or smaller." to "添付ファイルは1 MB以下である必要があります。",
            "Could not open this file." to "このファイルを開けませんでした。",
            "Could not attach this file." to "このファイルを添付できませんでした。",
        
        "H" to "H",
        "@" to "@",
        "Loading call history" to "通話履歴を読み込み中",
        "Syncing your calls from your account…" to "アカウントから通話履歴を同期中…",
        "Call history unavailable" to "通話履歴を利用できません",
        "Your call history will appear here on every device." to "通話履歴はすべての端末に表示されます。",
        "HangOwler user" to "HangOwler ユーザー",
        "Sign in securely with your email. Your email is private and is never your public username." to "メールアドレスで安全にログインしてください。メールアドレスは非公開で、公開ユーザー名には使用されません。",
        "Update Center" to "アップデートセンター",
        "Orion-inspired app update experience" to "Orion をイメージしたアプリ更新画面",
        "Automatic update checks, APK downloads, installation and update history will appear here when the native update feed is connected." to "ネイティブ更新フィードを接続すると、自動更新確認、APK のダウンロードとインストール、更新履歴がここに表示されます。",
        "Native in-app installation is not enabled in this build yet." to "このビルドではアプリ内ネイティブインストールはまだ有効になっていません。",
        "Remind me later" to "後で通知",
        "Keep this update reminder preference on this device." to "この更新通知の設定はこの端末に保存されます。",
        "Notifications" to "通知",
        "Telegram X-inspired notification controls. These preferences are stored on this device." to "Telegram X を参考にした通知設定です。設定はこの端末に保存されます。",
        "Owl-hoot sound selection and live push-notification routing still need to be connected." to "フクロウの鳴き声通知音の選択とリアルタイムのプッシュ通知連携は、まだ接続が必要です。",
        "⌄" to "⌄",
        "✓" to "✓",
        "Sound and owl-hoot alerts, appearance options and in-app updates aren't available in this native build yet. We'll show them here only when they're ready to use." to "このネイティブビルドでは、サウンドとフクロウの鳴き声通知、外観設定、アプリ内更新はまだ利用できません。準備ができ次第ここに表示します。",
        "Call details are not ready yet. Try again in a moment." to "通話の詳細はまだ準備できていません。少し待ってから再試行してください。",
        "A call is already in progress." to "すでに通話中です。",
        "HangOwler conversation" to "HangOwler の会話",
        "Audio call" to "音声通話",
        "Video call" to "ビデオ通話",
        "Replying to: " to "返信先：",
        "Your location is never shared until you request access, a recipient approves, and you choose to share. You can stop sharing at any time." to "アクセスをリクエストし、相手が承認したうえで自分で共有を選択するまで、位置情報は共有されません。いつでも共有を停止できます。",
        "@username" to "@ユーザー名",
        "Invite people by their public HangOwler username. You can add more members later, up to 250 participants." to "公開 HangOwler ユーザー名で招待してください。後から最大 250 人までメンバーを追加できます。",
        "You can also finish now and invite members later." to "今すぐ完了して、後からメンバーを招待することもできます。",
    )
        else -> emptyMap()
    }
    val common = mapOf(
        "PIN" to listOf("PIN", "PIN", "PIN", "PIN", "PIN", "PIN", "PIN", "PIN", "PIN", "PIN"),
        "Password" to listOf("Password", "Nenosiri", "Mot de passe", "كلمة المرور", "Palavra-passe", "Contraseña", "密码", "密碼", "비밀번호", "パスワード"),
        "Current PIN" to listOf("Current PIN", "PIN ya sasa", "Code PIN actuel", "رمز PIN الحالي", "PIN atual", "PIN actual", "当前 PIN", "目前的 PIN", "현재 PIN", "現在のPIN"),
        "Current password" to listOf("Current password", "Nenosiri la sasa", "Mot de passe actuel", "كلمة المرور الحالية", "Palavra-passe atual", "Contraseña actual", "当前密码", "目前的密碼", "현재 비밀번호", "現在のパスワード"),
        "Incorrect PIN. Try again." to listOf("Incorrect PIN. Try again.", "PIN si sahihi. Jaribu tena.", "Code PIN incorrect. Réessayez.", "رمز PIN غير صحيح. حاول مرة أخرى.", "PIN incorreto. Tente novamente.", "PIN incorrecto. Inténtalo de nuevo.", "PIN 不正确，请重试。", "PIN 不正確，請再試一次。", "PIN이 올바르지 않습니다. 다시 시도하세요.", "PINが違います。もう一度お試しください。"),
        "Incorrect password. Try again." to listOf("Incorrect password. Try again.", "Nenosiri si sahihi. Jaribu tena.", "Mot de passe incorrect. Réessayez.", "كلمة المرور غير صحيحة. حاول مرة أخرى.", "Palavra-passe incorreta. Tente novamente.", "Contraseña incorrecta. Inténtalo de nuevo.", "密码不正确，请重试。", "密碼不正確，請再試一次。", "비밀번호가 올바르지 않습니다. 다시 시도하세요.", "パスワードが違います。もう一度お試しください。"),
        "Enter your private PIN to continue" to listOf("Enter your private PIN to continue", "Weka PIN yako binafsi ili kuendelea", "Saisissez votre code PIN privé pour continuer", "أدخل رمز PIN الخاص للمتابعة", "Introduza o seu PIN privado para continuar", "Introduce tu PIN privado para continuar", "输入私人 PIN 以继续", "輸入私人 PIN 以繼續", "계속하려면 개인 PIN을 입력하세요", "続行するにはプライベートPINを入力してください"),
        "Enter your App Lock password to continue" to listOf("Enter your App Lock password to continue", "Weka nenosiri la kufuli ya programu ili kuendelea", "Saisissez le mot de passe du verrouillage pour continuer", "أدخل كلمة مرور قفل التطبيق للمتابعة", "Introduza a palavra-passe do bloqueio para continuar", "Introduce la contraseña del bloqueo para continuar", "输入应用锁密码以继续", "輸入應用程式鎖密碼以繼續", "계속하려면 앱 잠금 비밀번호를 입력하세요", "続行するにはアプリロックのパスワードを入力してください"),
        "App Lock password" to listOf("App Lock password", "Nenosiri la kufuli ya programu", "Mot de passe du verrouillage", "كلمة مرور قفل التطبيق", "Palavra-passe do bloqueio", "Contraseña del bloqueo", "应用锁密码", "應用程式鎖密碼", "앱 잠금 비밀번호", "アプリロックのパスワード"),
        "Choose how you want to unlock HangOwler. This lock works independently of your phone's screen lock." to listOf("Choose how you want to unlock HangOwler. This lock works independently of your phone's screen lock.", "Chagua jinsi ya kufungua HangOwler. Kufuli hii inafanya kazi bila kutegemea kufuli ya simu yako.", "Choisissez comment déverrouiller HangOwler. Ce verrou fonctionne indépendamment de celui du téléphone.", "اختر طريقة فتح HangOwler. يعمل هذا القفل بشكل مستقل عن قفل شاشة هاتفك.", "Escolha como desbloquear o HangOwler. Este bloqueio funciona independentemente do bloqueio do telemóvel.", "Elige cómo desbloquear HangOwler. Este bloqueo funciona independientemente del bloqueo del teléfono.", "选择解锁 HangOwler 的方式。此应用锁独立于手机屏幕锁。", "選擇解鎖 HangOwler 的方式。此應用程式鎖獨立於手機螢幕鎖。", "HangOwler 잠금 해제 방법을 선택하세요. 이 잠금은 휴대전화 화면 잠금과 별도로 작동합니다.", "HangOwlerのロック解除方法を選択してください。端末の画面ロックとは独立して動作します。"),
        "New 6-digit PIN" to listOf("New 6-digit PIN", "PIN mpya ya tarakimu 6", "Nouveau code PIN à 6 chiffres", "رمز PIN جديد من 6 أرقام", "Novo PIN de 6 dígitos", "Nuevo PIN de 6 dígitos", "新的 6 位 PIN", "新的 6 位數 PIN", "새 6자리 PIN", "新しい6桁のPIN"),
        "Confirm PIN" to listOf("Confirm PIN", "Thibitisha PIN", "Confirmer le PIN", "تأكيد رمز PIN", "Confirmar PIN", "Confirmar PIN", "确认 PIN", "確認 PIN", "PIN 확인", "PINを確認"),
        "Create password (8–64 characters)" to listOf("Create password (8–64 characters)", "Tengeneza nenosiri (herufi 8–64)", "Créer un mot de passe (8 à 64 caractères)", "أنشئ كلمة مرور (8–64 حرفًا)", "Criar palavra-passe (8–64 caracteres)", "Crear contraseña (8–64 caracteres)", "创建密码（8–64 个字符）", "建立密碼（8–64 個字元）", "비밀번호 만들기(8~64자)", "パスワードを作成（8～64文字）"),
        "Confirm password" to listOf("Confirm password", "Thibitisha nenosiri", "Confirmer le mot de passe", "تأكيد كلمة المرور", "Confirmar palavra-passe", "Confirmar contraseña", "确认密码", "確認密碼", "비밀번호 확인", "パスワードを確認"),
        "Your credential is protected with a salted PBKDF2 hash on this device, not stored as readable text." to listOf("Your credential is protected with a salted PBKDF2 hash on this device, not stored as readable text.", "Kitambulisho chako kinalindwa kwa PBKDF2 hash yenye salt kwenye kifaa hiki; hakihifadhiwi kama maandishi yanayosomeka.", "Votre identifiant est protégé sur cet appareil par un hachage PBKDF2 salé, et non stocké en texte lisible.", "تتم حماية بياناتك بتجزئة PBKDF2 مع ملح على هذا الجهاز، ولا تُخزَّن كنص قابل للقراءة.", "A sua credencial é protegida neste dispositivo por um hash PBKDF2 com salt, não sendo guardada em texto legível.", "Tu credencial está protegida en este dispositivo con un hash PBKDF2 con salt; no se guarda como texto legible.", "你的凭据在此设备上通过带盐的 PBKDF2 哈希保护，不会以可读文本存储。", "你的憑證在此裝置上以加鹽 PBKDF2 雜湊保護，不會以可讀文字儲存。", "자격 증명은 이 기기에서 솔트를 적용한 PBKDF2 해시로 보호되며 읽을 수 있는 텍스트로 저장되지 않습니다.", "認証情報はこの端末でソルト付きPBKDF2ハッシュとして保護され、読めるテキストでは保存されません。"),
        "Your current App Lock credential is incorrect." to listOf("Your current App Lock credential is incorrect.", "Kitambulisho cha sasa cha kufuli ya programu si sahihi.", "Votre identifiant actuel de verrouillage est incorrect.", "بيانات قفل التطبيق الحالية غير صحيحة.", "A credencial atual do bloqueio está incorreta.", "La credencial actual del bloqueo es incorrecta.", "当前应用锁凭据不正确。", "目前的應用程式鎖憑證不正確。", "현재 앱 잠금 자격 증명이 올바르지 않습니다.", "現在のアプリロック認証情報が正しくありません。"),
        "Enter all 6 digits." to listOf("Enter all 6 digits.", "Weka tarakimu zote 6.", "Saisissez les 6 chiffres.", "أدخل الأرقام الستة كاملةً.", "Introduza os 6 dígitos.", "Introduce los 6 dígitos.", "请输入全部 6 位数字。", "請輸入全部 6 位數字。", "6자리 숫자를 모두 입력하세요.", "6桁すべてを入力してください。"),
        "The PINs do not match." to listOf("The PINs do not match.", "PIN hazifanani.", "Les codes PIN ne correspondent pas.", "رمزا PIN غير متطابقين.", "Os PIN não correspondem.", "Los PIN no coinciden.", "PIN 不匹配。", "PIN 不相符。", "PIN이 일치하지 않습니다.", "PINが一致しません。"),
        "The passwords do not match." to listOf("The passwords do not match.", "Manenosiri hayafanani.", "Les mots de passe ne correspondent pas.", "كلمتا المرور غير متطابقتين.", "As palavras-passe não correspondem.", "Las contraseñas no coinciden.", "密码不匹配。", "密碼不相符。", "비밀번호가 일치하지 않습니다.", "パスワードが一致しません。"),
        "Save lock" to listOf("Save lock", "Hifadhi kufuli", "Enregistrer le verrouillage", "حفظ القفل", "Guardar bloqueio", "Guardar bloqueo", "保存锁定设置", "儲存鎖定設定", "잠금 저장", "ロックを保存"),
        "Enter your current credential to turn off App Lock." to listOf("Enter your current credential to turn off App Lock.", "Weka kitambulisho chako cha sasa ili kuzima kufuli ya programu.", "Saisissez votre identifiant actuel pour désactiver le verrouillage.", "أدخل بياناتك الحالية لإيقاف قفل التطبيق.", "Introduza a credencial atual para desativar o bloqueio.", "Introduce tu credencial actual para desactivar el bloqueo.", "输入当前凭据以关闭应用锁。", "輸入目前的憑證以關閉應用程式鎖。", "앱 잠금을 끄려면 현재 자격 증명을 입력하세요.", "アプリロックをオフにするには現在の認証情報を入力してください。"),
        "Turn off" to listOf("Turn off", "Zima", "Désactiver", "إيقاف", "Desativar", "Desactivar", "关闭", "關閉", "끄기", "オフにする"),
        "On · HangOwler is protected" to listOf("On · HangOwler is protected", "Imewashwa · HangOwler inalindwa", "Activé · HangOwler est protégé", "مفعّل · HangOwler محمي", "Ativado · HangOwler está protegido", "Activado · HangOwler está protegido", "已开启 · HangOwler 受到保护", "已開啟 · HangOwler 受到保護", "켜짐 · HangOwler 보호 중", "オン · HangOwlerは保護されています"),
        "Off · Set up your app security" to listOf("Off · Set up your app security", "Imezimwa · Sanidi usalama wa programu", "Désactivé · Configurez la sécurité", "متوقف · إعداد أمان التطبيق", "Desativado · Configurar segurança", "Desactivado · Configura la seguridad", "已关闭 · 设置应用安全", "已關閉 · 設定應用程式安全", "꺼짐 · 앱 보안 설정", "オフ · アプリのセキュリティを設定"),
        "Your old HangOwler account is recognized. We sent an email verification link. Verify it, then sign in again to finish upgrading your account." to listOf("Your old HangOwler account is recognized. We sent an email verification link. Verify it, then sign in again to finish upgrading your account.", "Akaunti yako ya zamani ya HangOwler imetambuliwa. Tumekutumia kiungo cha kuthibitisha barua pepe. Thibitisha, kisha ingia tena ili kukamilisha uboreshaji wa akaunti.", "Votre ancien compte HangOwler est reconnu. Nous avons envoyé un lien de vérification. Vérifiez votre adresse e-mail, puis reconnectez-vous pour terminer la mise à niveau.", "تم التعرّف على حسابك القديم في HangOwler. أرسلنا رابط تحقق إلى بريدك الإلكتروني. تحقّق منه ثم سجّل الدخول مجددًا لإكمال ترقية الحساب.", "A sua conta antiga do HangOwler foi reconhecida. Enviámos um link de verificação. Verifique o e-mail e volte a iniciar sessão para concluir a atualização.", "Se ha reconocido tu antigua cuenta de HangOwler. Enviamos un enlace de verificación. Verifica tu correo y vuelve a iniciar sesión para completar la actualización.", "已识别您的旧 HangOwler 账户。我们已发送邮箱验证链接。请验证邮箱后重新登录以完成账户升级。", "已辨識您的舊 HangOwler 帳戶。我們已寄送電子郵件驗證連結。請驗證後重新登入以完成帳戶升級。", "기존 HangOwler 계정이 확인되었습니다. 이메일 인증 링크를 보냈습니다. 이메일을 인증한 다음 다시 로그인하여 계정 업그레이드를 완료하세요.", "以前のHangOwlerアカウントを確認しました。メール認証リンクを送信しました。認証後、再度ログインしてアカウントのアップグレードを完了してください。"),
        "Your account was recognized, but we couldn't send the verification email. Please try again." to listOf("Your account was recognized, but we couldn't send the verification email. Please try again.", "Akaunti yako imetambuliwa, lakini hatukuweza kutuma barua pepe ya uthibitisho. Tafadhali jaribu tena.", "Votre compte a été reconnu, mais nous n’avons pas pu envoyer l’e-mail de vérification. Veuillez réessayer.", "تم التعرّف على حسابك، لكن تعذّر إرسال رسالة التحقق. يُرجى المحاولة مرة أخرى.", "A sua conta foi reconhecida, mas não foi possível enviar o e-mail de verificação. Tente novamente.", "Se reconoció tu cuenta, pero no pudimos enviar el correo de verificación. Inténtalo de nuevo.", "已识别您的账户，但无法发送验证邮件。请重试。", "已辨識您的帳戶，但無法寄送驗證郵件。請再試一次。", "계정이 확인되었지만 인증 이메일을 보내지 못했습니다. 다시 시도해 주세요.", "アカウントを確認しましたが、認証メールを送信できませんでした。もう一度お試しください。"),
        "Your old account is recognized. We sent a password reset link so you can set a Firebase password, then verify your email and sign in again." to listOf("Your old account is recognized. We sent a password reset link so you can set a Firebase password, then verify your email and sign in again.", "Akaunti yako ya zamani imetambuliwa. Tumekutumia kiungo cha kuweka upya nenosiri ili uweke nenosiri la Firebase, kisha uthibitishe barua pepe na uingie tena.", "Votre ancien compte est reconnu. Nous avons envoyé un lien de réinitialisation pour définir un mot de passe Firebase, puis vérifier votre adresse e-mail et vous reconnecter.", "تم التعرّف على حسابك القديم. أرسلنا رابط إعادة تعيين كلمة المرور لتعيين كلمة مرور Firebase، ثم تحقّق من بريدك وسجّل الدخول مجددًا.", "A sua conta antiga foi reconhecida. Enviámos um link para redefinir a palavra-passe e definir uma palavra-passe Firebase; depois, verifique o e-mail e volte a iniciar sessão.", "Se reconoció tu antigua cuenta. Enviamos un enlace para restablecer la contraseña y crear una contraseña de Firebase; después verifica tu correo e inicia sesión de nuevo.", "已识别您的旧账户。我们已发送密码重置链接，请设置 Firebase 密码，然后验证邮箱并重新登录。", "已辨識您的舊帳戶。我們已寄送密碼重設連結，請設定 Firebase 密碼，再驗證電子郵件並重新登入。", "기존 계정이 확인되었습니다. Firebase 비밀번호를 설정할 수 있도록 재설정 링크를 보냈습니다. 이메일을 인증한 후 다시 로그인하세요.", "以前のアカウントを確認しました。Firebaseパスワードを設定するための再設定リンクを送信しました。メールを認証して再度ログインしてください。"),
        "Your old account is recognized, but we couldn't send a password reset email." to listOf("Your old account is recognized, but we couldn't send a password reset email.", "Akaunti yako ya zamani imetambuliwa, lakini hatukuweza kutuma barua pepe ya kuweka upya nenosiri.", "Votre ancien compte est reconnu, mais nous n’avons pas pu envoyer l’e-mail de réinitialisation du mot de passe.", "تم التعرّف على حسابك القديم، لكن تعذّر إرسال رسالة إعادة تعيين كلمة المرور.", "A sua conta antiga foi reconhecida, mas não foi possível enviar o e-mail de reposição da palavra-passe.", "Se reconoció tu antigua cuenta, pero no pudimos enviar el correo para restablecer la contraseña.", "已识别您的旧账户，但无法发送密码重置邮件。", "已辨識您的舊帳戶，但無法寄送密碼重設郵件。", "기존 계정이 확인되었지만 비밀번호 재설정 이메일을 보내지 못했습니다.", "以前のアカウントを確認しましたが、パスワード再設定メールを送信できませんでした。"),
        "Refresh conversations" to listOf("Refresh conversations", "Onyesha upya mazungumzo", "Actualiser les conversations", "تحديث المحادثات", "Atualizar conversas", "Actualizar conversaciones", "刷新对话", "重新整理對話", "대화 새로고침", "会話を更新"),
        "Contacts couldn’t load" to listOf("Contacts couldn’t load", "Anwani hazikuweza kupakiwa", "Impossible de charger les contacts", "تعذّر تحميل جهات الاتصال", "Não foi possível carregar os contactos", "No se pudieron cargar los contactos", "无法加载联系人", "無法載入聯絡人", "연락처를 불러올 수 없습니다", "連絡先を読み込めませんでした"),
        "Speaker" to listOf("Speaker", "Spika", "Haut-parleur", "مكبر الصوت", "Altifalante", "Altavoz", "扬声器", "揚聲器", "스피커", "スピーカー"),
        "Earpiece" to listOf("Earpiece", "Kipokea sauti", "Écouteur", "سماعة الأذن", "Auricular", "Auricular", "听筒", "聽筒", "수화기", "受話口"),
        "Speaker routing isn't available on this device." to listOf("Speaker routing isn't available on this device.", "Uelekezaji wa sauti kwenye spika haupatikani kwenye kifaa hiki.", "Le routage vers le haut-parleur n’est pas disponible sur cet appareil.", "توجيه الصوت إلى مكبر الصوت غير متاح على هذا الجهاز.", "O encaminhamento para o altifalante não está disponível neste dispositivo.", "El enrutamiento al altavoz no está disponible en este dispositivo.", "此设备不支持扬声器音频路由。", "此裝置不支援揚聲器音訊路由。", "이 기기에서는 스피커 오디오 라우팅을 사용할 수 없습니다.", "この端末ではスピーカーへの音声切り替えを利用できません。"),
        "H" to listOf("H", "H", "H", "H", "H", "H", "H", "H", "H", "H"),
        "Device sessions couldn't load." to listOf("Device sessions couldn't load.", "Vifaa vilivyoingia havikuweza kupakiwa.", "Impossible de charger les sessions des appareils.", "تعذّر تحميل جلسات الأجهزة.", "Não foi possível carregar as sessões dos dispositivos.", "No se pudieron cargar las sesiones de los dispositivos.", "无法加载设备登录记录。", "無法載入裝置登入記錄。", "기기 로그인 세션을 불러올 수 없습니다.", "デバイスのログインセッションを読み込めませんでした。"),
        "In-chat sound" to listOf("In-chat sound", "Sauti ndani ya mazungumzo", "Son dans la conversation", "صوت داخل المحادثة", "Som no chat", "Sonido en el chat", "聊天内声音", "聊天內音效", "채팅 내 소리", "チャット内サウンド"),
        "Play a sound for incoming chat messages" to listOf("Play a sound for incoming chat messages", "Cheza sauti ujumbe mpya unapoingia", "Jouer un son à la réception d’un message", "تشغيل صوت عند وصول رسائل الدردشة", "Reproduzir som ao receber mensagens", "Reproducir un sonido al recibir mensajes", "收到聊天消息时播放声音", "收到聊天訊息時播放音效", "새 채팅 메시지가 오면 소리 재생", "チャットメッセージ受信時に音を鳴らす"),
        "Only plays while a conversation is open." to listOf("Only plays while a conversation is open.", "Hucheza tu mazungumzo yanapokuwa wazi.", "Le son est joué uniquement lorsqu’une conversation est ouverte.", "يُشغّل فقط أثناء فتح محادثة.", "Só toca quando uma conversa está aberta.", "Solo suena mientras una conversación está abierta.", "仅在打开对话时播放。", "僅在開啟對話時播放。", "대화가 열려 있을 때만 재생됩니다.", "会話を開いている間だけ再生します。"),
        "Sound preview" to listOf("Sound preview", "Sikiliza sauti", "Aperçu du son", "معاينة الصوت", "Pré-visualizar som", "Vista previa del sonido", "声音试听", "音效預覽", "소리 미리 듣기", "サウンドを試聴"),
        "Device" to listOf("Device", "Kifaa", "Appareil", "الجهاز", "Dispositivo", "Dispositivo", "设备", "裝置", "기기", "デバイス"),
        "Review devices signed in to your HangOwler account." to listOf("Review devices signed in to your HangOwler account.", "Kagua vifaa vilivyoingia kwenye akaunti yako ya HangOwler.", "Consultez les appareils connectés à votre compte HangOwler.", "راجع الأجهزة التي سجّلت الدخول إلى حساب HangOwler الخاص بك.", "Veja os dispositivos com sessão iniciada na sua conta HangOwler.", "Revisa los dispositivos con sesión iniciada en tu cuenta de HangOwler.", "查看已登录 HangOwler 账户的设备。", "查看已登入 HangOwler 帳戶的裝置。", "HangOwler 계정에 로그인된 기기를 확인하세요.", "HangOwlerアカウントにログインしているデバイスを確認します。"),
        "Loading devices…" to listOf("Loading devices…", "Inapakia vifaa…", "Chargement des appareils…", "جارٍ تحميل الأجهزة…", "A carregar dispositivos…", "Cargando dispositivos…", "正在加载设备…", "正在載入裝置…", "기기 불러오는 중…", "デバイスを読み込み中…"),
        "No active device sessions were found. Sign in again on this device to register it." to listOf("No active device sessions were found. Sign in again on this device to register it.", "Hakuna vipindi vya vifaa vilivyo hai. Ingia tena kwenye kifaa hiki ili kukisajili.", "Aucune session active trouvée. Reconnectez-vous sur cet appareil pour l’enregistrer.", "لم يتم العثور على جلسات أجهزة نشطة. سجّل الدخول مجددًا على هذا الجهاز لتسجيله.", "Não foram encontradas sessões ativas. Inicie sessão novamente neste dispositivo para o registar.", "No se encontraron sesiones activas. Vuelve a iniciar sesión en este dispositivo para registrarlo.", "未找到有效设备登录记录。请在此设备重新登录以登记。", "找不到有效的裝置登入記錄。請在此裝置重新登入以登記。", "활성 기기 세션이 없습니다. 이 기기를 등록하려면 다시 로그인하세요.", "有効なデバイスセッションがありません。このデバイスを登録するには再度ログインしてください。"),
        "This device" to listOf("This device", "Kifaa hiki", "Cet appareil", "هذا الجهاز", "Este dispositivo", "Este dispositivo", "此设备", "此裝置", "이 기기", "このデバイス"),
        "Couldn't sign out this device." to listOf("Couldn't sign out this device.", "Imeshindikana kutoa kifaa hiki kwenye akaunti.", "Impossible de déconnecter cet appareil.", "تعذّر تسجيل الخروج من هذا الجهاز.", "Não foi possível terminar sessão neste dispositivo.", "No se pudo cerrar la sesión de este dispositivo.", "无法退出此设备。", "無法登出此裝置。", "이 기기에서 로그아웃할 수 없습니다.", "このデバイスからログアウトできませんでした。"),
        "Incoming call" to listOf("Incoming call", "Simu inayoingia", "Appel entrant", "مكالمة واردة", "Chamada recebida", "Llamada entrante", "来电", "來電", "수신 전화", "着信"),
        "Call in progress" to listOf("Call in progress", "Simu inaendelea", "Appel en cours", "المكالمة جارية", "Chamada em curso", "Llamada en curso", "通话进行中", "通話進行中", "통화 중", "通話中"),
        "Remove my reaction" to listOf("Remove my reaction", "Ondoa mwitikio wangu", "Supprimer ma réaction", "إزالة تفاعلي", "Remover a minha reação", "Quitar mi reacción", "删除我的回应", "移除我的表情回應", "내 반응 삭제", "自分のリアクションを削除"),
        "Current setting:" to listOf("Current setting:", "Mpangilio wa sasa:", "Paramètre actuel :", "الإعداد الحالي:", "Definição atual:", "Configuración actual:", "当前设置：", "目前設定：", "현재 설정:", "現在の設定："),
        "Tap to open call controls" to listOf("Tap to open call controls", "Gusa kufungua vidhibiti vya simu", "Touchez pour ouvrir les commandes d’appel", "اضغط لفتح عناصر التحكم بالمكالمة", "Toque para abrir os controlos da chamada", "Toca para abrir los controles de llamada", "点按以打开通话控制", "點選以開啟通話控制", "눌러 통화 제어 열기", "タップして通話コントロールを開く"),
        "Something went wrong. Please try again." to listOf("Something went wrong. Please try again.", "Hitilafu imetokea. Tafadhali jaribu tena.", "Une erreur s’est produite. Veuillez réessayer.", "حدث خطأ ما. يُرجى المحاولة مرة أخرى.", "Ocorreu um erro. Tente novamente.", "Algo salió mal. Inténtalo de nuevo.", "发生错误，请重试。", "發生錯誤，請再試一次。", "문제가 발생했습니다. 다시 시도해 주세요.", "問題が発生しました。もう一度お試しください。"),
        "We couldn't check your email verification status. Please try again." to listOf("We couldn't check your email verification status. Please try again.", "Hatukuweza kuangalia hali ya uthibitishaji wa barua pepe yako. Tafadhali jaribu tena.", "Nous n’avons pas pu vérifier l’état de validation de votre adresse e-mail. Veuillez réessayer.", "تعذّر علينا التحقق من حالة تأكيد بريدك الإلكتروني. يُرجى المحاولة مرة أخرى.", "Não foi possível verificar o estado de confirmação do teu e-mail. Tenta novamente.", "No pudimos comprobar el estado de verificación de tu correo. Inténtalo de nuevo.", "无法检查你的电子邮件验证状态。请重试。", "無法確認你的電子郵件驗證狀態。請再試一次。", "이메일 인증 상태를 확인할 수 없습니다. 다시 시도해 주세요.", "メールアドレスの確認状態を確認できませんでした。もう一度お試しください。"),
        "HangOwler" to listOf("HangOwler", "HangOwler", "HangOwler", "HangOwler", "HangOwler", "HangOwler", "HangOwler", "HangOwler", "HangOwler", "HangOwler"),
        "OPEN" to listOf("OPEN", "FUNGUA", "OUVRIR", "فتح", "ABRIR", "ABRIR", "打开", "開啟", "열기", "開く"),
        "Archived" to listOf("Archived", "Yaliyohifadhiwa", "Archivées", "المؤرشفة", "Arquivadas", "Archivados", "已归档", "已封存", "보관됨", "アーカイブ"),
        "Favorites" to listOf("Favorites", "Vipendwa", "Favoris", "المفضلة", "Favoritos", "Favoritos", "收藏", "收藏", "즐겨찾기", "お気に入り"),
        "Folder" to listOf("Folder", "Folda", "Dossier", "مجلد", "Pasta", "Carpeta", "文件夹", "資料夾", "폴더", "フォルダー"),
        "Chat folder" to listOf("Chat folder", "Folda la mazungumzo", "Dossier de discussion", "مجلد المحادثة", "Pasta de conversa", "Carpeta de chat", "聊天文件夹", "聊天資料夾", "채팅 폴더", "チャットフォルダー"),
        "Folder name" to listOf("Folder name", "Jina la folda", "Nom du dossier", "اسم المجلد", "Nome da pasta", "Nombre de carpeta", "文件夹名称", "資料夾名稱", "폴더 이름", "フォルダー名"),
        "All folders" to listOf("All folders", "Folda zote", "Tous les dossiers", "كل المجلدات", "Todas as pastas", "Todas las carpetas", "所有文件夹", "所有資料夾", "모든 폴더", "すべてのフォルダー"),
        "Remove folder" to listOf("Remove folder", "Ondoa folda", "Supprimer le dossier", "إزالة المجلد", "Remover pasta", "Quitar carpeta", "移除文件夹", "移除資料夾", "폴더 삭제", "フォルダーを削除"),
        "Save" to listOf("Save", "Hifadhi", "Enregistrer", "حفظ", "Guardar", "Guardar", "保存", "儲存", "저장", "保存"),
        "e.g. Work, Family" to listOf("e.g. Work, Family", "mf. Kazi, Familia", "ex. Travail, Famille", "مثلاً العمل، العائلة", "ex. Trabalho, Família", "ej. Trabajo, Familia", "例如：工作、家庭", "例如：工作、家庭", "예: 직장, 가족", "例：仕事、家族"),

        "ARCHIVED" to listOf("ARCHIVED", "YALIYOHIFADHIWA", "ARCHIVÉES", "المؤرشفة", "ARQUIVADAS", "ARCHIVADOS", "已归档", "已封存", "보관됨", "アーカイブ"),
        "Back to chats" to listOf("Back to chats", "Rudi kwenye mazungumzo", "Retour aux discussions", "العودة إلى المحادثات", "Voltar às conversas", "Volver a chats", "返回聊天", "返回聊天", "채팅으로 돌아가기", "チャットに戻る"),
        "Archive" to listOf("Archive"),
)

private val appTextTranslations: Map<String, List<String>> by lazy {
    appTextTPart0() + appTextTPart1() +
        appTextCommonPart0() + appTextCommonPart1() + appTextCommonPart2() +
        appTextCommonPart3() + appTextCommonPart4() + appTextCommonPart5() +
        appTextCommonPart6() + appTextCommonPart7() + appTextCommonPart8() +
        appTextCommonPart9() + appTextCommonPart10() + appTextCommonPart11() +
        appTextCommonPart12() + appTextCommonPart13() + appTextCommonPart14()
}

private fun appText(key: String, language: AppLanguage = activeAppLanguage): String {
    val translations = appTextTranslations[key] ?: return key
    return translations.getOrNull(language.ordinal) ?: translations.firstOrNull() ?: key
}


private fun localizedServerError(message: String?, language: AppLanguage): String {
    val normalized = message.orEmpty().trim().lowercase()
    val key = when {
        normalized.contains("email_exists") || normalized.contains("already exists with this email") || normalized.contains("already uses this email") || normalized.contains("email already in use") -> "An account already exists with this email. Sign in instead."
        normalized.contains("firebase sign-in could not be verified") -> "Firebase could not verify this sign-in. Check that the app is registered in the correct Firebase project and try again."
        normalized.contains("email address is not verified") || normalized.contains("email_not_verified") -> "Your email address is not verified. Open the verification link in your inbox, then sign in again."
        normalized.contains("sign-in provider is not supported") || normalized.contains("operation_not_allowed") -> "This sign-in method is not enabled for HangOwler. Enable Email/Password and Google in Firebase Authentication."
        normalized.contains("older hangowler account") -> "This email belongs to an older HangOwler account. Sign in with its original username and password, then contact support to link it."
        normalized.contains("invalid_email") || normalized.contains("badly formatted") -> "Enter a valid email address."
        normalized.contains("weak_password") || normalized.contains("password should be at least") -> "Choose a stronger password with at least 6 characters."
        normalized.contains("incorrect username or password") -> "Username or password is incorrect. Check your details and try again."
        normalized.contains("email_not_found") || normalized.contains("invalid_password") || normalized.contains("invalid_login_credentials") || normalized.contains("wrong-password") || normalized.contains("invalid credential") || normalized.contains("incorrect password") -> "Email or password is incorrect. Check your details and try again."
        normalized.contains("user_disabled") || normalized.contains("account has been disabled") -> "This account has been disabled. Contact support."
        normalized.contains("too_many_attempts") || normalized.contains("too many attempts") || normalized.contains("too many requests") || normalized.contains("quota exceeded") -> "Too many attempts. Wait a little and try again."
        normalized.contains("not found") || normalized.contains("does not exist") -> "This item could not be found. Refresh and try again."
        normalized.contains("network") || normalized.contains("timeout") || normalized.contains("unable to resolve host") || normalized.contains("connection") -> "Network request failed. Check your connection and try again."
        normalized.contains("call") || normalized.contains("websocket") || normalized.contains("signal") -> "Calls are unavailable right now. Try again later."
        normalized.contains("location") || normalized.contains("recipient has approved") -> "Location sharing couldn’t be updated. Try again."
        normalized.contains("channel") -> "This channel action couldn’t be completed. Try again."
        normalized.contains("attachment") || normalized.contains("file type") -> "Could not attach this file."
        normalized.contains("message") || normalized.contains("reaction") -> "Message action failed. Try again."
        normalized.contains("permission") || normalized.contains("forbidden") || normalized.contains("unauthorized") || normalized.startsWith("only ") -> "You don’t have permission to do that."
        normalized.contains("conversation") || normalized.contains("group") || normalized.contains("chat") || normalized.contains("cannot") || normalized.contains("can't") || normalized.contains("not allowed") -> "This action isn’t available right now. Check your details and try again."
        else -> "The request was rejected. Check your details and try again."
    }
    return appText(key, language)
}

private fun localizedExceptionError(error: Throwable?, language: AppLanguage): String {
    val message = error?.message?.trim().orEmpty()
    if (message.isNotEmpty() && error is IllegalArgumentException) return message
    val normalized = message.lowercase()
    return when {
        error is java.net.UnknownHostException || error is java.net.SocketTimeoutException || error is java.io.IOException || normalized.contains("network") || normalized.contains("timed out") || normalized.contains("unable to resolve host") || normalized.contains("connection reset") -> appText(appText("Network request failed. Check your connection and try again.", activeAppLanguage), language)
        error is SecurityException || normalized.contains("permission denied") -> appText(appText("You don’t have permission to do that.", activeAppLanguage), language)
        normalized.contains("firebase") || normalized.contains("email_exists") || normalized.contains("invalid_email") || normalized.contains("weak_password") || normalized.contains("invalid_login_credentials") || normalized.contains("too_many_attempts") -> localizedServerError(message, language)
        else -> appText(appText("Something went wrong. Please try again.", activeAppLanguage), language)
    }
}

private fun localizedAuthFailure(stage: String, result: ApiResult?, language: AppLanguage): String {
    if (result == null) return "$stage: no response was returned."
    val detail = result.errorMessage.trim().take(240)
    val status = if (result.status > 0) "HTTP ${result.status}" else "network/transport failure"
    return "$stage rejected ($status): ${detail.ifBlank { "No error detail was returned by the server." }}"
}

private fun localizedApiError(result: ApiResult?, language: AppLanguage): String {
    if (result == null) return appText(appText("The service is temporarily unavailable. Try again shortly.", activeAppLanguage), language)
    return when (result.status) {
        0 -> appText(appText("Network request failed. Check your connection and try again.", activeAppLanguage), language)
        401 -> localizedServerError(result.errorMessage, language)
        403 -> localizedServerError(result.errorMessage, language)
        404 -> appText(appText("This item could not be found. Refresh and try again.", activeAppLanguage), language)
        408 -> appText(appText("Network request failed. Check your connection and try again.", activeAppLanguage), language)
        429 -> appText(appText("Too many attempts. Wait a little and try again.", activeAppLanguage), language)
        in 500..599 -> appText(appText("The service is temporarily unavailable. Try again shortly.", activeAppLanguage), language)
        else -> localizedServerError(result.errorMessage, language)
    }
}
private enum class Destination(val label: String) {
    Chats("Chats"), Calls("Calls"), Contacts("Contacts"), Settings("Settings"), Profile("Profile")
}

@Composable
private fun HangOwlerNativeApp(
    notificationIntent: Intent? = null,
    appLockEnabled: Boolean = false,
    appLocked: Boolean = false,
    appLockAvailable: Boolean = false,
    onAppLockChange: (Boolean) -> Unit = {},
    onUnlockRequest: () -> Unit = {},
    onUnlockSuccess: () -> Unit = {},
    onLockNow: () -> Unit = {}
) {
    val appContext = LocalContext.current
    val launchIntent = notificationIntent ?: (appContext as? Activity)?.intent
    var selected by remember {
        mutableStateOf(if (launchIntent?.hasExtra(HangOwlerMessagingService.EXTRA_CALL_ID) == true) Destination.Calls else Destination.Chats)
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val preferences = remember(appContext) { appContext.getSharedPreferences("hangowler_preferences", android.content.Context.MODE_PRIVATE) }
    var appLanguage by remember { mutableStateOf(AppLanguage.fromCode(preferences.getString("app_language", "en") ?: "en")) }
    var appearanceMode by remember { mutableStateOf(AppearanceMode.fromKey(preferences.getString("appearance_mode", "System default") ?: "System default")) }
    val darkTheme = when (appearanceMode) {
        AppearanceMode.System -> isSystemInDarkTheme()
        AppearanceMode.Light -> false
        AppearanceMode.Dark -> true
    }
    val palette = if (darkTheme) OwlDarkPalette else OwlLightPalette
    var openedConversation by remember {
        mutableStateOf(
            if (launchIntent?.hasExtra(HangOwlerMessagingService.EXTRA_CALL_ID) == true) null
            else launchIntent?.getStringExtra(HangOwlerMessagingService.EXTRA_CONVERSATION_ID)
                ?.takeIf { it.isNotBlank() }?.let { it to "Conversation" }
        )
    }
    LaunchedEffect(notificationIntent) {
        val updatedIntent = notificationIntent ?: return@LaunchedEffect
        if (updatedIntent.getBooleanExtra(OrionUpdateCheckWorker.EXTRA_OPEN_UPDATE_CENTER, false)) {
            selected = Destination.Settings
            openedConversation = null
        } else if (updatedIntent.hasExtra(HangOwlerMessagingService.EXTRA_CALL_ID)) {
            selected = Destination.Calls
            openedConversation = null
        } else {
            val conversationId = updatedIntent.getStringExtra(HangOwlerMessagingService.EXTRA_CONVERSATION_ID).orEmpty()
            if (conversationId.isNotBlank()) {
                selected = Destination.Chats
                openedConversation = conversationId to "Conversation"
            }
        }
    }
    var channelsOpen by remember { mutableStateOf(false) }
    BackHandler(enabled = openedConversation != null || channelsOpen) {
        when {
            openedConversation != null -> openedConversation = null
            else -> channelsOpen = false
        }
    }
    val api = remember(appContext) { HangOwlerApi(appContext) }
    var account by remember { mutableStateOf<ApiResult?>(null) }
    var chats by remember { mutableStateOf<ApiResult?>(null) }
    var loading by remember { mutableStateOf(true) }
    var initialStartup by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val orionPrefs = remember(appContext) {
        appContext.getSharedPreferences("hangowler_notification_preferences", android.content.Context.MODE_PRIVATE)
    }
    var orionRelease by remember { mutableStateOf<OrionRelease?>(null) }
    var showOrionPrompt by remember { mutableStateOf(false) }
    var orionDownloadBusy by remember { mutableStateOf(false) }
    var orionDownloadProgress by remember { mutableStateOf(0) }
    var orionUpdateError by remember { mutableStateOf<String?>(null) }
    // Read this preference when a download starts so Settings changes apply immediately.
    val callEngine = remember(appContext) { NativeCallEngine(appContext, api, scope) }
    val callState by callEngine.state.collectAsState()
    val hasActiveCall = callState.phase in listOf(
        NativeCallPhase.INCOMING, NativeCallPhase.CALLING, NativeCallPhase.CONNECTING,
        NativeCallPhase.CONNECTED, NativeCallPhase.RECONNECTING
    )
    val sessionReady = account?.isSuccess == true && account?.usernameRequired != true
    LaunchedEffect(sessionReady) {
        if (sessionReady) {
            // FCM initializes from the matching com.hangowler.beta Firebase app config.
            // Keep authentication usable even if token registration is temporarily unavailable.
            if (FirebaseApp.getApps(appContext).isNotEmpty()) {
                FirebaseMessaging.getInstance().token
                    .addOnSuccessListener { token ->
                        if (token.isNotBlank()) {
                            HangOwlerNotifications.rememberFcmToken(appContext, token)
                            scope.launch { api.registerFcmToken(token) }
                        }
                    }
                    .addOnFailureListener { error ->
                        android.util.Log.w("HangOwlerPush", "FCM token unavailable; check native Firebase configuration.", error)
                    }
            }
            callEngine.startInbox()
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else callEngine.stopInbox()
    }
    LaunchedEffect(callState.phase) {
        if (callState.phase == NativeCallPhase.INCOMING) {
            // Incoming calls always surface in the Calls destination, never inside a chat screen.
            selected = Destination.Calls
            openedConversation = null
            channelsOpen = false
        }
    }
    DisposableEffect(callEngine) { onDispose { callEngine.destroy() } }

    var refreshGeneration by remember { mutableIntStateOf(0) }
    val refresh: () -> Unit = {
        val generation = refreshGeneration + 1
        refreshGeneration = generation
        scope.launch {
            loading = true
            loadError = null
            try {
                val refreshedAccount = api.currentUser()
                if (generation != refreshGeneration) return@launch
                account = refreshedAccount
                if (refreshedAccount.isSuccess && !refreshedAccount.usernameRequired) {
                    val refreshedChats = api.conversations()
                    if (generation != refreshGeneration) return@launch
                    chats = refreshedChats
                    if (!refreshedChats.isSuccess) loadError = localizedApiError(refreshedChats, activeAppLanguage)
                } else {
                    chats = null
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (generation == refreshGeneration) loadError = localizedExceptionError(error, appLanguage)
                    ?: appText("Check your connection and try again.", activeAppLanguage)
            } finally {
                if (generation == refreshGeneration) loading = false
            }
        }
    }

    val refreshChats: () -> Unit = {
        scope.launch {
            try {
                val latest = api.conversations()
                if (latest.isSuccess) chats = latest
                else loadError = localizedApiError(latest, activeAppLanguage)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                loadError = localizedExceptionError(failure, activeAppLanguage)
                    ?: appText("Check your connection and try again.", activeAppLanguage)
            }
        }
    }

    LaunchedEffect(sessionReady, lifecycleOwner) {
        if (sessionReady) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    val heartbeat = api.heartbeatPresence()
                    if (heartbeat.isUnauthorized) refresh()
                    kotlinx.coroutines.delay(45_000L)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        // Register the periodic Orion check as well as the immediate launch check.
        OrionUpdateScheduler.schedule(appContext)
        refresh()
    }
    // The initial account load already covers a notification-selected destination. Avoid
    // firing a second concurrent refresh when that destination is selected during startup.
    LaunchedEffect(selected) {
        if (selected != Destination.Chats && !loading) refresh()
    }
    LaunchedEffect(loading) { if (!loading) initialStartup = false }
    LaunchedEffect(initialStartup) {
        if (!initialStartup) {
            OrionPrefs.migrateLegacy(appContext)
            try {
                when (val result = OrionUpdateEngine.check(appContext)) {
                    is OrionCheck.Available -> {
                        orionRelease = result.release
                        showOrionPrompt = OrionPrefs.autoCheck(appContext) && OrionPrefs.shouldNotify(appContext, result.release)
                    }
                    OrionCheck.Current, OrionCheck.NotPublished -> {
                        orionRelease = null
                        showOrionPrompt = false
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                android.util.Log.w("HangOwlerOrion", "Foreground update check failed.", failure)
            }
        }
    }

    SideEffect {
        activeAppLanguage = appLanguage
        (appContext as? Activity)?.window?.let { window ->
            window.statusBarColor = palette.canvas.toArgb()
            window.navigationBarColor = palette.surface.toArgb()
            window.decorView.systemUiVisibility = if (darkTheme) 0 else
                View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
    }
    MaterialTheme(
        colorScheme = if (darkTheme) darkColorScheme(
            primary = palette.primary, onPrimary = Color(0xFF211638), secondary = palette.deepPurple,
            background = palette.canvas, surface = palette.surface, onSurface = palette.ink,
            outline = palette.line, error = palette.danger
        ) else lightColorScheme(
            primary = palette.primary, onPrimary = Color.White, secondary = palette.deepPurple,
            background = palette.canvas, surface = palette.surface, onSurface = palette.ink,
            outline = palette.line, error = palette.danger
        ),
        shapes = Shapes(
            extraSmall = RoundedCornerShape(10.dp),
            small = RoundedCornerShape(14.dp),
            medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(26.dp),
            extraLarge = RoundedCornerShape(32.dp)
        )
    ) {
        CompositionLocalProvider(
            LocalOwlPalette provides palette,
            LocalAppLanguage provides appLanguage,
            LocalLayoutDirection provides if (appLanguage == AppLanguage.Arabic) LayoutDirection.Rtl else LayoutDirection.Ltr
        ) {
        if (SHOW_COMPOSE_STARTUP_SPLASH && initialStartup && loading) {
            HangOwlerStartupSplash()
        } else {
        Scaffold(
            containerColor = LocalOwlPalette.current.canvas,
            // Authentication and account-setup screens must not expose the app's
            // primary navigation. Show it only after a valid account is ready.
            bottomBar = {
                if (account?.let { it.isSuccess && !it.usernameRequired } == true) {
                    NavigationBar(
                            modifier = Modifier.fillMaxWidth().height(68.dp),
                            containerColor = LocalOwlPalette.current.surface,
                            tonalElevation = 0.dp,
                            // Keep Android gesture/navigation-bar insets so the pill never overlaps system controls.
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
                                val isSelected = selected == destination
                                val iconScale by animateFloatAsState(
                                    targetValue = if (isSelected) 1.08f else 1f,
                                    animationSpec = tween(durationMillis = 190),
                                    label = "nav-icon"
                                )
                                NavigationBarItem(
                                    selected = isSelected,
                                    onClick = { if (!isSelected) selected = destination },
                                    icon = {
                                        Box(Modifier.graphicsLayer(scaleX = iconScale, scaleY = iconScale)) {
                                            Icon(icon, contentDescription = appText(destination.label, appLanguage))
                                        }
                                    },
                                    label = { Text(appText(destination.label, appLanguage), fontSize = 10.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                                    alwaysShowLabel = true,
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = LocalOwlPalette.current.primary,
                                        selectedTextColor = LocalOwlPalette.current.primary,
                                        unselectedIconColor = LocalOwlPalette.current.muted,
                                        unselectedTextColor = LocalOwlPalette.current.muted,
                                        indicatorColor = LocalOwlPalette.current.lilac
                                    )
                                )
                            }
                    }
                }
            },
        ) { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding)
            ) {
                if (hasActiveCall) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .clickable { selected = Destination.Calls },
                        color = LocalOwlPalette.current.deepPurple,
                        shape = RoundedCornerShape(18.dp),
                        shadowElevation = 2.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                if (callState.video) Icons.Filled.VideoCall else Icons.Filled.Call,
                                contentDescription = null,
                                tint = Color.White
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    if (callState.phase == NativeCallPhase.INCOMING) appText(appText("Incoming call", activeAppLanguage), appLanguage)
                                    else appText(appText("Call in progress", activeAppLanguage), appLanguage),
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    callState.peerName.ifBlank { appText(appText("Tap to open call controls", activeAppLanguage), appLanguage) },
                                    color = Color.White.copy(alpha = 0.78f),
                                    fontSize = 11.sp
                                )
                            }
                            Text(appText("OPEN", activeAppLanguage), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                        }
                    }
                }
                AnimatedContent(
                    targetState = selected,
                    transitionSpec = {
                    (slideInHorizontally(initialOffsetX = { it / 12 }) + fadeIn()) togetherWith
                        (slideOutHorizontally(targetOffsetX = { -it / 12 }) + fadeOut())
                },
                    label = "hangowler-page-transition",
                    modifier = Modifier.weight(1f)
                ) { page ->
                    NativePage(
                        destination = page,
                        account = account,
                        chats = chats,
                        loading = loading,
                        loadError = loadError,
                        refresh = refresh,
                        openedConversation = openedConversation,
                        openConversation = { id, title ->
                            // Starting a chat from Contacts must enter the Chats destination first.
                            selected = Destination.Chats
                            channelsOpen = false
                            openedConversation = id to title
                        },
                        closeConversation = { openedConversation = null; refreshChats() },
                        channelsOpen = channelsOpen,
                        openChannels = { channelsOpen = true },
                        closeChannels = { channelsOpen = false },
                        onNewChat = { selected = Destination.Contacts; channelsOpen = false; openedConversation = null },
                        api = api,
                        callEngine = callEngine,
                        appLanguage = appLanguage,
                        onLanguageChange = { next ->
                            appLanguage = next
                            appContext.getSharedPreferences("hangowler_preferences", android.content.Context.MODE_PRIVATE).edit().putString("app_language", next.code).apply()
                        },
                        appearanceMode = appearanceMode,
                        onAppearanceChange = { next ->
                            appearanceMode = next
                            preferences.edit().putString("appearance_mode", next.key).apply()
                        },
                        appLockEnabled = appLockEnabled,
                        appLockAvailable = appLockAvailable,
                        onAppLockChange = onAppLockChange,
                        onLockNow = onLockNow
                    )
                }
                if (showOrionPrompt && orionRelease != null) {
                    val release = orionRelease!!
                    AlertDialog(
                        onDismissRequest = { if (!orionDownloadBusy) showOrionPrompt = false },
                        title = { Text(appText("HangOwler update available", activeAppLanguage)) },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(appText("Version %s is ready.", activeAppLanguage).replace("%s", release.versionName))
                                if (release.releaseNotes.isNotBlank()) Text(release.releaseNotes)
                                if (orionDownloadBusy) {
                                    LinearProgressIndicator(
                                        progress = orionDownloadProgress / 100f,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Text(if (orionDownloadProgress == 0) appText("Preparing secure download…", activeAppLanguage) else appText("Downloading: %s%", activeAppLanguage).replace("%s", orionDownloadProgress.toString()))
                                }
                                orionUpdateError?.let { Text(appText(it, activeAppLanguage), color = MaterialTheme.colorScheme.error) }
                            }
                        },
                        confirmButton = {
                            Button(
                                enabled = !orionDownloadBusy,
                                onClick = {
                                    if (!OrionUpdateEngine.canInstallPackages(appContext)) {
                                        OrionUpdateEngine.requestInstallPermission(appContext)
                                        orionUpdateError = appText("Allow HangOwler to install updates, return here, then tap Update now again.", activeAppLanguage)
                                    } else {
                                        scope.launch {
                                            orionDownloadBusy = true
                                            orionDownloadProgress = 0
                                            orionUpdateError = null
                                            try {
                                                OrionUpdateEngine.downloadAndInstall(
                                                    appContext, release,
                                                    orionPrefs.getBoolean("update_wifi_only", true)
                                                ) { value ->
                                                    scope.launch { orionDownloadProgress = value }
                                                }
                                                showOrionPrompt = false
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (failure: Exception) {
                                                orionUpdateError = failure.message ?: appText("Could not download the update.", activeAppLanguage)
                                            } finally {
                                                orionDownloadBusy = false
                                            }
                                        }
                                    }
                                }
                            ) { Text(appText(if (orionUpdateError != null && OrionUpdateEngine.canInstallPackages(appContext)) "Retry" else "Update now", activeAppLanguage)) }
                        },
                        dismissButton = {
                            TextButton(
                                enabled = !orionDownloadBusy,
                                onClick = {
                                    OrionPrefs.snooze(appContext, release)
                                    showOrionPrompt = false
                                }
                            ) { Text(appText("Later", activeAppLanguage)) }
                        }
                    )
                }
            }
        }
        }
        }
    }
    if (appLocked) {
        var enteredPin by remember { mutableStateOf("") }
        var enteredPassword by remember { mutableStateOf("") }
        var passwordVisible by remember { mutableStateOf(false) }
        var pinError by remember { mutableStateOf(false) }
        var lockoutRemaining by remember { mutableIntStateOf(0) }
        val lockContext = LocalContext.current
        val haptics = LocalHapticFeedback.current
        val securityPrefs = remember(lockContext) {
            lockContext.getSharedPreferences("hangowler_security_preferences", android.content.Context.MODE_PRIVATE)
        }
        val pinShake by animateFloatAsState(
            targetValue = if (pinError) 1f else 0f,
            animationSpec = tween(durationMillis = 220),
            label = "pin-error-shake"
        )
        LaunchedEffect(pinError) {
            if (pinError) {
                delay(450L)
                pinError = false
            }
        }
        LaunchedEffect(appLocked) {
            while (appLocked) {
                val until = securityPrefs.getLong("app_lock_blocked_until", 0L)
                lockoutRemaining = (((until - System.currentTimeMillis()).coerceAtLeast(0L) + 999L) / 1000L).toInt()
                if (lockoutRemaining == 0) break
                delay(500L)
            }
        }
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = false, dismissOnClickOutside = false)
        ) {
            Surface(Modifier.fillMaxSize(), color = LocalOwlPalette.current.canvas) {
                Column(
                    Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 36.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Image(painterResource(R.drawable.ic_launcher_art), contentDescription = "HangOwler", modifier = Modifier.size(82.dp))
                    Spacer(Modifier.height(22.dp))
                    Text(appText("HangOwler is locked", activeAppLanguage), color = LocalOwlPalette.current.ink, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    val passwordMode = securityPrefs.getString(APP_LOCK_METHOD_KEY, "pin") == "password"
                    Text(
                        appText(if (passwordMode) "Enter your App Lock password to continue" else "Enter your private PIN to continue", activeAppLanguage),
                        color = LocalOwlPalette.current.muted,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(26.dp))
                    if (!passwordMode) {
                        Row(
                            modifier = Modifier.graphicsLayer {
                                translationX = (kotlin.math.sin((pinShake * 18.8496f).toDouble()).toFloat() * (1f - pinShake) * 14f)
                            },
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            repeat(6) { index ->
                                Box(Modifier.size(13.dp).clip(CircleShape).background(if (pinError) LocalOwlPalette.current.danger else if (index < enteredPin.length) LocalOwlPalette.current.primary else LocalOwlPalette.current.line))
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    } else {
                        OutlinedTextField(
                            value = enteredPassword,
                            onValueChange = { enteredPassword = it.take(64); pinError = false },
                            modifier = Modifier.fillMaxWidth().graphicsLayer {
                                translationX = (kotlin.math.sin((pinShake * 18.8496f).toDouble()).toFloat() * (1f - pinShake) * 14f)
                            },
                            label = { Text(appText("App Lock password", activeAppLanguage)) },
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = if (passwordVisible) "Hide password" else "Show password")
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true,
                            isError = pinError
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    if (lockoutRemaining > 0) {
                        Text("Too many attempts. Try again in ${lockoutRemaining}s.", color = LocalOwlPalette.current.danger, fontSize = 12.sp)
                    } else if (pinError) {
                        Text(appText(if (passwordMode) "Incorrect password. Try again." else "Incorrect PIN. Try again.", activeAppLanguage), color = LocalOwlPalette.current.danger, fontSize = 12.sp)
                    }
                    if (passwordMode) {
                        Spacer(Modifier.height(18.dp))
                        Button(
                            onClick = {
                                if (lockoutRemaining == 0 && enteredPassword.isNotEmpty()) {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (verifyAppLockPassword(securityPrefs, enteredPassword)) {
                                        securityPrefs.edit().putInt("app_lock_failed_attempts", 0).putLong("app_lock_blocked_until", 0L).apply()
                                        vibrateAppLock(lockContext)
                                        enteredPassword = ""
                                        onUnlockSuccess()
                                    } else {
                                        val attempts = securityPrefs.getInt("app_lock_failed_attempts", 0) + 1
                                        val lockDuration = when {
                                            attempts >= 10 -> 5 * 60_000L
                                            attempts >= 5 -> 30_000L
                                            else -> 0L
                                        }
                                        securityPrefs.edit()
                                            .putInt("app_lock_failed_attempts", attempts)
                                            .putLong("app_lock_blocked_until", if (lockDuration > 0L) System.currentTimeMillis() + lockDuration else 0L)
                                            .apply()
                                        lockoutRemaining = (lockDuration / 1000L).toInt()
                                        pinError = true
                                        vibrateAppLock(lockContext, strong = true)
                                        enteredPassword = ""
                                    }
                                }
                            },
                            enabled = lockoutRemaining == 0 && enteredPassword.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(appText("Unlock HangOwler", activeAppLanguage)) }
                    } else {
                        Spacer(Modifier.height(24.dp))
                        val keypad = listOf("1","2","3","4","5","6","7","8","9","","0","⌫")
                        keypad.chunked(3).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                                row.forEach { digit ->
                                    Box(Modifier.weight(1f).height(66.dp).padding(5.dp), contentAlignment = Alignment.Center) {
                                        if (digit.isNotEmpty()) {
                                            Surface(
                                                modifier = Modifier.fillMaxSize().clip(CircleShape).clickable(enabled = lockoutRemaining == 0) {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    vibrateAppLock(lockContext)
                                                    pinError = false
                                                    if (digit == "⌫") enteredPin = enteredPin.dropLast(1)
                                                    else if (enteredPin.length < 6) {
                                                        enteredPin += digit
                                                        if (enteredPin.length == 6) {
                                                            if (verifyAppLockPin(securityPrefs, enteredPin)) {
                                                                securityPrefs.edit().putInt("app_lock_failed_attempts", 0).putLong("app_lock_blocked_until", 0L).apply()
                                                                vibrateAppLock(lockContext)
                                                                enteredPin = ""
                                                                onUnlockSuccess()
                                                            } else {
                                                                val attempts = securityPrefs.getInt("app_lock_failed_attempts", 0) + 1
                                                                val lockDuration = when {
                                                                    attempts >= 10 -> 5 * 60_000L
                                                                    attempts >= 5 -> 30_000L
                                                                    else -> 0L
                                                                }
                                                                securityPrefs.edit()
                                                                    .putInt("app_lock_failed_attempts", attempts)
                                                                    .putLong("app_lock_blocked_until", if (lockDuration > 0L) System.currentTimeMillis() + lockDuration else 0L)
                                                                    .apply()
                                                                lockoutRemaining = (lockDuration / 1000L).toInt()
                                                                pinError = true
                                                                vibrateAppLock(lockContext, strong = true)
                                                                enteredPin = ""
                                                            }
                                                        }
                                                    }
                                                },
                                                color = LocalOwlPalette.current.surface,
                                                shape = CircleShape
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(digit, color = LocalOwlPalette.current.ink, fontSize = 23.sp, fontWeight = FontWeight.Medium)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        appText(if (passwordMode) "Your App Lock password is protected on this device." else "Your PIN is separate from your phone's lock screen.", activeAppLanguage),
                        color = LocalOwlPalette.current.muted,
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun HangOwlerStartupSplash() {
    val transition = rememberInfiniteTransition(label = "hangowler-startup")
    val pulse by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "owl-pulse"
    )
    val palette = LocalOwlPalette.current
    Column(
        modifier = Modifier.fillMaxSize().background(palette.canvas),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_launcher_art),
            contentDescription = appText("HangOwler owl", activeAppLanguage),
            modifier = Modifier.size(116.dp).graphicsLayer(scaleX = pulse, scaleY = pulse),
            contentScale = ContentScale.Fit
        )
        Spacer(Modifier.height(22.dp))
        Text(
            appText("HangOwler", LocalAppLanguage.current),
            color = palette.ink,
            fontSize = 29.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.2.sp
        )
        Spacer(Modifier.height(28.dp))
        CircularProgressIndicator(
            modifier = Modifier.size(24.dp),
            color = palette.primary,
            strokeWidth = 2.5.dp
        )
    }
}

@Composable
private fun NativePage(
    destination: Destination,
    account: ApiResult?,
    chats: ApiResult?,
    loading: Boolean,
    loadError: String?,
    refresh: () -> Unit,
    openedConversation: Pair<String, String>?,
    openConversation: (String, String) -> Unit,
    closeConversation: () -> Unit,
    channelsOpen: Boolean,
    openChannels: () -> Unit,
    closeChannels: () -> Unit,
    onNewChat: () -> Unit,
    api: HangOwlerApi,
    callEngine: NativeCallEngine,
    appLanguage: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    appearanceMode: AppearanceMode,
    onAppearanceChange: (AppearanceMode) -> Unit,
    appLockEnabled: Boolean,
    appLockAvailable: Boolean,
    onAppLockChange: (Boolean) -> Unit,
    onLockNow: () -> Unit
) {
    if (account?.isUnauthorized == true) {
        NativeAuthPanel(api, refresh)
        return
    }
    if (account != null && !account.isSuccess) {
        ErrorPanel(appText("Account unavailable", activeAppLanguage),
            localizedApiError(account, activeAppLanguage), refresh)
        return
    }
    if (account?.isSuccess == true && account.usernameRequired) {
        UsernameSetupPanel(api, refresh)
        return
    }
    // Keep every destination behind the same account/session gate. This prevents
    // Contacts, Calls, Profile and Settings from rendering half-authenticated states.
    if (account == null) {
        if (loading) LoadingPanel(appText("Getting things ready", activeAppLanguage), appText("Connecting securely to your account…", activeAppLanguage))
        else ErrorPanel(appText("Couldn’t load your account", activeAppLanguage), loadError ?: appText("Check your connection and try again.", activeAppLanguage), refresh)
        return
    }
    if (account.isUnauthorized) {
        NativeAuthPanel(api, refresh)
        return
    }
    if (!account.isSuccess) {
        ErrorPanel(appText("Account unavailable", activeAppLanguage), localizedApiError(account, activeAppLanguage), refresh)
        return
    }
    if (destination == Destination.Chats && openedConversation != null) {
        ConversationDetail(openedConversation.first, openedConversation.second, account?.json?.optJSONObject("user")?.optString("id").orEmpty(), api, callEngine, closeConversation)
        return
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(LocalOwlPalette.current.canvas)
            .animateContentSize()
    ) {
        val pageTitle = if (destination == Destination.Chats && channelsOpen) "Channels" else destination.label
        // Minimal native app bar: title first, one overflow action, no oversized header card.
        var headerMenuExpanded by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                appText(pageTitle, appLanguage),
                color = LocalOwlPalette.current.ink,
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            if (destination == Destination.Chats) {
                Box {
                    IconButton(onClick = { headerMenuExpanded = true }, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Filled.MoreVert, contentDescription = appText("More", appLanguage), tint = LocalOwlPalette.current.ink)
                    }
                    DropdownMenu(
                        expanded = headerMenuExpanded,
                        onDismissRequest = { headerMenuExpanded = false },
                        shape = RoundedCornerShape(18.dp),
                        containerColor = LocalOwlPalette.current.surface
                    ) {
                        if (channelsOpen) {
                            DropdownMenuItem(
                                text = { Text(appText("Back to chats", appLanguage)) },
                                onClick = { headerMenuExpanded = false; closeChannels() }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text(appText("New chat", appLanguage)) },
                                leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
                                onClick = { headerMenuExpanded = false; onNewChat() }
                            )
                            DropdownMenuItem(
                                text = { Text(appText("Channels", appLanguage)) },
                                onClick = { headerMenuExpanded = false; openChannels() }
                            )
                            DropdownMenuItem(
                                text = { Text(appText("Refresh", appLanguage)) },
                                leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                                enabled = !loading,
                                onClick = { headerMenuExpanded = false; refresh() }
                            )
                        }
                    }
                }
            }
        }

        when (destination) {
            Destination.Chats -> {
                if (channelsOpen) {
                    ChannelsPanel(api, closeChannels)
                    return@Column
                }
                when {
                    account == null && loading -> LoadingPanel(appText("Getting things ready", activeAppLanguage), appText("Connecting securely to your account…", activeAppLanguage))
                    account == null -> ErrorPanel(appText("Couldn’t load your account", activeAppLanguage), loadError ?: appText("Check your connection and try again.", activeAppLanguage), refresh)
                    account.isUnauthorized -> NativeAuthPanel(api, refresh)
                    !account.isSuccess -> ErrorPanel(appText("Account unavailable", activeAppLanguage), localizedApiError(account, activeAppLanguage), refresh)
                    account.usernameRequired -> UsernameSetupPanel(api, refresh)
                    chats == null && loading -> LoadingPanel(appText("Loading conversations", activeAppLanguage), appText("Your account is connected. Getting your chats…", activeAppLanguage))
                    chats == null -> ErrorPanel(appText("Chats aren’t ready", activeAppLanguage), loadError ?: appText("We couldn’t retrieve your conversations.", activeAppLanguage), refresh)
                    !chats.isSuccess -> ErrorPanel(appText("Chats unavailable", activeAppLanguage), localizedApiError(chats, activeAppLanguage), refresh)
                    else -> ConversationList(chats, api, openConversation, onNewChat)
                }
            }
            Destination.Calls -> when {
                account == null && loading -> LoadingPanel(appText("Loading conversations", activeAppLanguage), appText("Your account is connected. Getting your chats…", activeAppLanguage))
                account == null -> ErrorPanel(appText("Couldn’t load your account", activeAppLanguage), loadError ?: appText("Check your connection and try again.", activeAppLanguage), refresh)
                account.isUnauthorized -> NativeAuthPanel(api, refresh)
                !account.isSuccess -> ErrorPanel(appText("Account unavailable", activeAppLanguage), localizedApiError(account, activeAppLanguage), refresh)
                account.usernameRequired -> UsernameSetupPanel(api, refresh)
                else -> CallsPanel(callEngine, appLanguage, api)
            }
            Destination.Contacts -> ContactsPanel(api, account?.isSuccess == true && account.usernameRequired != true, openConversation)
            Destination.Settings -> SettingsPanel(
                api, refresh, appLanguage, onLanguageChange, appearanceMode, onAppearanceChange,
                appLockEnabled, appLockAvailable, onAppLockChange, onLockNow
            )
            Destination.Profile -> ProfilePanel(account, refresh, loading, api)
        }
    }
}


@Composable
private fun ChannelsPanel(api: HangOwlerApi, onBack: () -> Unit) {
    var channelsResult by remember { mutableStateOf<ApiResult?>(null) }
    var selectedChannel by remember { mutableStateOf<JSONObject?>(null) }
    var postsResult by remember { mutableStateOf<ApiResult?>(null) }
    var postDraft by remember { mutableStateOf("") }
    var inviteUsername by remember { mutableStateOf("") }
    var actionError by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var showCreate by remember { mutableStateOf(false) }
    var newTitle by remember { mutableStateOf("") }
    var newUsername by remember { mutableStateOf("") }
    var newDescription by remember { mutableStateOf("") }
    var newChannelPublic by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    val reloadChannels: () -> Unit = {
        scope.launch {
            actionError = null
            try {
                channelsResult = api.channels()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                actionError = localizedExceptionError(failure, activeAppLanguage)
                    ?: appText("Check your connection and try again.", activeAppLanguage)
            }
        }
    }
    LaunchedEffect(Unit) { reloadChannels() }

    if (selectedChannel == null) {
        Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(appText("Discover channels", activeAppLanguage), color = LocalOwlPalette.current.ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Text(appText("Follow public channels or create your own.", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                }
                FilledTonalButton(onClick = { showCreate = true }, shape = CircleShape) { Text(appText("Create", activeAppLanguage)) }
            }
            when {
                channelsResult == null && actionError != null -> ErrorPanel(
                    appText("Channels couldn’t load", activeAppLanguage), actionError!!, reloadChannels
                )
                channelsResult == null -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = LocalOwlPalette.current.primary)
                }
                channelsResult?.isSuccess != true -> ErrorPanel(appText("Channels couldn’t load", activeAppLanguage), localizedApiError(channelsResult, activeAppLanguage) ?: appText("Try again.", activeAppLanguage), reloadChannels)
                else -> {
                    val array = channelsResult?.json?.optJSONArray("channels")
                    if (array == null || array.length() == 0) {
                        EmptyPanel(appText("No channels yet", activeAppLanguage), appText("Create a channel or check back later.", activeAppLanguage))
                    } else {
                        val rows = remember(channelsResult?.raw) { (0 until array.length()).mapNotNull { array.optJSONObject(it) } }
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(bottom = 18.dp)) {
                            items(rows, key = { it.optString("id") }) { channel ->
                                val id = channel.optString("id")
                                val title = channel.optString("title").ifBlank { "Channel" }
                                val username = channel.optString("username")
                                val subscribed = channel.optBoolean("subscribed")
                                val invited = channel.optBoolean("invited")
                                val isPublic = channel.optInt("is_public", 1) == 1
                                val role = channel.optString("role")
                                Surface(modifier = Modifier.animateItem(), color = LocalOwlPalette.current.surface, shape = RoundedCornerShape(20.dp), border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line)) {
                                    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(LocalOwlPalette.current.lilac), contentAlignment = Alignment.Center) {
                                            Text(title.take(1).uppercase(), color = LocalOwlPalette.current.primary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                        }
                                        Spacer(Modifier.width(10.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(title, color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                                            Text(appText("@", activeAppLanguage) + username + " · " + channel.optInt("subscriber_count") + " followers" + if (isPublic) "" else " · Private", color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                                        }
                                        if (subscribed) {
                                            TextButton(onClick = {
                                                selectedChannel = channel
                                                postsResult = null
                                                actionError = null
                                                scope.launch {
                                                    try {
                                                        postsResult = api.channelPosts(id)
                                                    } catch (cancelled: CancellationException) {
                                                        throw cancelled
                                                    } catch (failure: Exception) {
                                                        actionError = localizedExceptionError(failure, activeAppLanguage)
                                                            ?: appText("Check your connection and try again.", activeAppLanguage)
                                                    }
                                                }
                                            }) { Text(if (role == "owner" || role == "admin") appText("Manage", activeAppLanguage) else appText("Open", activeAppLanguage), color = LocalOwlPalette.current.primary) }
                                        } else {
                                            TextButton(enabled = !busy, onClick = {
                                                scope.launch {
                                                    busy = true
                                                     try {
                                                         val followed = api.subscribeChannel(id)
                                                         if (followed.isSuccess) reloadChannels() else actionError = localizedApiError(followed, activeAppLanguage)
                                                     } catch (failure: Exception) {
                                                         actionError = localizedExceptionError(failure, activeAppLanguage)
                                                     } finally { busy = false }
                                                }
                                            }) { Text(if (invited) appText("Accept invite", activeAppLanguage) else appText("Follow", activeAppLanguage), color = LocalOwlPalette.current.primary) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            actionError?.let { Text(it, color = LocalOwlPalette.current.danger, fontSize = 12.sp) }
        }
    } else {
        val channel = selectedChannel!!
        val channelId = channel.optString("id")
        val role = channel.optString("role")
        val canPublish = role == "owner" || role == "admin"
        Column(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { selectedChannel = null; postsResult = null; reloadChannels() }) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = appText("Back to channels", activeAppLanguage), tint = LocalOwlPalette.current.ink)
                }
                Column(Modifier.weight(1f)) {
                    Text(channel.optString("title"), color = LocalOwlPalette.current.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(appText("@", activeAppLanguage) + channel.optString("username"), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                }
                if (role != "owner") {
                    TextButton(enabled = !busy, onClick = {
                        scope.launch {
                            busy = true
                             try {
                                 val left = api.unsubscribeChannel(channelId)
                                 if (left.isSuccess) { selectedChannel = null; reloadChannels() } else actionError = localizedApiError(left, activeAppLanguage)
                             } catch (failure: Exception) {
                                 actionError = localizedExceptionError(failure, activeAppLanguage)
                             } finally { busy = false }
                        }
                    }) { Text(appText("Leave", activeAppLanguage), color = LocalOwlPalette.current.primary) }
                }
            }
            Text(channel.optString("description"), color = LocalOwlPalette.current.muted, fontSize = 12.sp)
            if (canPublish) {
                OutlinedTextField(
                    value = inviteUsername,
                    onValueChange = { inviteUsername = it.trim().removePrefix("@") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(appText("Invite by username", activeAppLanguage)) },
                    shape = RoundedCornerShape(15.dp),
                    trailingIcon = {
                        TextButton(enabled = inviteUsername.matches(Regex("^[A-Za-z0-9_]{3,24}$")) && !busy, onClick = {
                            scope.launch {
                                busy = true
                                 try {
                                     val invited = api.inviteToChannel(channelId, inviteUsername.trim())
                                     if (invited.isSuccess) inviteUsername = "" else actionError = localizedApiError(invited, activeAppLanguage)
                                 } catch (failure: Exception) {
                                     actionError = localizedExceptionError(failure, activeAppLanguage)
                                 } finally { busy = false }
                            }
                        }) { Text(appText("Invite", activeAppLanguage), color = LocalOwlPalette.current.primary) }
                    }
                )
                OutlinedTextField(
                    value = postDraft,
                    onValueChange = { postDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 4,
                    label = { Text(appText("Write a channel post", activeAppLanguage)) },
                    shape = RoundedCornerShape(15.dp)
                )
                Button(enabled = postDraft.isNotBlank() && !busy, onClick = {
                    scope.launch {
                        busy = true
                         try {
                             val posted = api.createChannelPost(channelId, postDraft.trim())
                             if (posted.isSuccess) {
                                 postDraft = ""
                                 postsResult = api.channelPosts(channelId)
                                 if (postsResult?.isSuccess != true) actionError = localizedApiError(postsResult, activeAppLanguage) ?: appText("Post was published, but the feed couldn't refresh.", activeAppLanguage)
                             } else actionError = localizedApiError(posted, activeAppLanguage)
                         } catch (failure: Exception) {
                             actionError = localizedExceptionError(failure, activeAppLanguage)
                         } finally { busy = false }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) appText("Publishing…", activeAppLanguage) else appText("Publish post", activeAppLanguage)) }
            }
            Text(appText("Recent posts", activeAppLanguage), color = LocalOwlPalette.current.ink, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            when {
                postsResult == null && actionError != null -> ErrorPanel(
                    appText("Posts couldn’t load", activeAppLanguage), actionError!!, {
                        actionError = null
                        scope.launch {
                            try {
                                postsResult = api.channelPosts(channelId)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                actionError = localizedExceptionError(failure, activeAppLanguage)
                                    ?: appText("Check your connection and try again.", activeAppLanguage)
                            }
                        }
                    }
                )
                postsResult == null -> CircularProgressIndicator(color = LocalOwlPalette.current.primary, modifier = Modifier.size(22.dp))
                postsResult?.isSuccess != true -> ErrorPanel(appText("Posts couldn’t load", activeAppLanguage), actionError ?: localizedApiError(postsResult, activeAppLanguage) ?: appText("Try again.", activeAppLanguage), {
                    actionError = null
                    scope.launch {
                        try {
                            postsResult = api.channelPosts(channelId)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            actionError = localizedExceptionError(failure, activeAppLanguage)
                                ?: appText("Check your connection and try again.", activeAppLanguage)
                        }
                    }
                })
                else -> {
                    val array = postsResult?.json?.optJSONArray("posts")
                    if (array == null || array.length() == 0) {
                        EmptyPanel(appText("No posts yet", activeAppLanguage), appText("New channel posts will appear here.", activeAppLanguage))
                    } else {
                        val posts = remember(postsResult?.raw) { (0 until array.length()).mapNotNull { array.optJSONObject(it) } }
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 18.dp)) {
                            items(posts, key = { it.optString("id") }) { post ->
                                Surface(modifier = Modifier.animateItem(), color = LocalOwlPalette.current.surface, shape = RoundedCornerShape(18.dp), border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line)) {
                                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                        Text(post.optString("author_name"), color = LocalOwlPalette.current.primary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        Text(post.optString("text"), color = LocalOwlPalette.current.ink, fontSize = 14.sp, lineHeight = 20.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            actionError?.let { Text(it, color = LocalOwlPalette.current.danger, fontSize = 12.sp) }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { if (!busy) showCreate = false },
            title = { Text(appText("Create a channel", activeAppLanguage)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(newTitle, { newTitle = it }, label = { Text(appText("Channel name", activeAppLanguage)) }, singleLine = true)
                    OutlinedTextField(newUsername, { newUsername = it.trim().removePrefix("@") }, label = { Text(appText("Channel username", activeAppLanguage)) }, singleLine = true, leadingIcon = { Text(appText("@", activeAppLanguage)) })
                    OutlinedTextField(newDescription, { newDescription = it }, label = { Text(appText("Description", activeAppLanguage)) }, minLines = 2, maxLines = 3)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(appText("Public channel", activeAppLanguage), color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold)
                            Text(if (newChannelPublic) appText("Anyone can discover and follow", activeAppLanguage) else appText("Only invited people can join", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                        }
                        Switch(checked = newChannelPublic, onCheckedChange = { newChannelPublic = it })
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = newTitle.trim().length in 2..60 && newUsername.matches(Regex("^[A-Za-z0-9_]{3,24}$")) && !busy, onClick = {
                    scope.launch {
                        busy = true
                        actionError = null
                        try {
                            val created = api.createChannel(newTitle.trim(), newUsername, newDescription.trim(), newChannelPublic)
                            if (created.isSuccess) {
                                showCreate = false
                                newTitle = ""; newUsername = ""; newDescription = ""; newChannelPublic = true
                                reloadChannels()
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
                }) { Text(if (busy) appText("Creating…", activeAppLanguage) else appText("Create", activeAppLanguage), color = LocalOwlPalette.current.primary) }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text(appText("Cancel", activeAppLanguage)) } }
        )
    }
}


@Composable
private fun CallsPanel(engine: NativeCallEngine, appLanguage: AppLanguage, api: HangOwlerApi) {
    val state by engine.state.collectAsState()
    val accountHistoryVersion by engine.accountHistoryVersion.collectAsState()
    val remoteVideoTrack by engine.remoteVideoTrack.collectAsState()
    val localHistory by engine.history.collectAsState()
    var accountHistory by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    val displayedHistory = remember(accountHistory, localHistory) {
        val remoteKeys = accountHistory.map { record ->
            listOf(record.optString("media"), record.optString("direction"), record.optLong("endedAt").toString()).joinToString("|")
        }.toSet()
        val localRows = localHistory.map { record ->
            val media = if (record.media.equals("video", ignoreCase = true)) "video" else "audio"
            val outcome = record.outcome.lowercase()
            JSONObject()
                .put("peerName", record.peerName)
                .put("media", media)
                .put("direction", record.direction)
                .put("connectedAt", if (outcome == "completed") record.endedAt else 0L)
                .put("endedAt", record.endedAt)
                .put("error", when (outcome) {
                    "no answer" -> "no-answer"
                    "declined" -> "rejected"
                    "busy" -> "busy"
                    "completed" -> JSONObject.NULL
                    else -> "connection-failed"
                })
        }.filterNot { record ->
            listOf(record.optString("media"), record.optString("direction"), record.optLong("endedAt").toString()).joinToString("|") in remoteKeys
        }
        (accountHistory + localRows).sortedByDescending { it.optLong("endedAt") }
    }
    var historyLoading by remember { mutableStateOf(true) }
    var historyError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val refreshHistory: () -> Unit = {
        scope.launch {
            historyLoading = true
            historyError = null
            try {
                val result = api.callHistory()
                if (result.isSuccess) {
                    val rows = result.json?.optJSONArray("calls")
                    accountHistory = if (rows == null) emptyList() else
                        (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }
                    historyError = null
                } else {
                    historyError = localizedApiError(result, appLanguage)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                historyError = localizedExceptionError(failure, appLanguage)
                    ?: appText("Check your connection and try again.", appLanguage)
            } finally {
                historyLoading = false
            }
        }
    }
    LaunchedEffect(Unit) { refreshHistory() }
    LaunchedEffect(accountHistoryVersion) {
        if (accountHistoryVersion > 0) refreshHistory()
    }
    var callCandidates by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var candidatesLoading by remember { mutableStateOf(true) }
    var candidatesError by remember { mutableStateOf<String?>(null) }
    var selectedCallTarget by remember { mutableStateOf<JSONObject?>(null) }
    var requestedCallVideo by remember { mutableStateOf(false) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val audio = grants[Manifest.permission.RECORD_AUDIO] == true
        val camera = !state.video || grants[Manifest.permission.CAMERA] == true
        if (audio && camera) {
            engine.accept()
        } else {
            // Do not leave a call ringing indefinitely after Android denies the media permission.
            engine.reject()
            candidatesError = appText("Call permission was declined. Allow microphone and camera for video calls in Android settings to call.", activeAppLanguage)
        }
    }
    val outgoingPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val audio = grants[Manifest.permission.RECORD_AUDIO] == true
        val camera = !requestedCallVideo || grants[Manifest.permission.CAMERA] == true
        val target = selectedCallTarget
        if (audio && camera && target != null) {
            engine.startCall(
                target.optString("id"),
                target.optString("peer_id"),
                target.optString("title").ifBlank { appText("HangOwler user", activeAppLanguage) },
                requestedCallVideo
            )
        } else if (!audio || !camera) {
            candidatesError = appText("Call permission was declined. Allow microphone and camera for video calls in Android settings to call.", activeAppLanguage)
        }
        selectedCallTarget = null
    }
    val reloadCallCandidates: () -> Unit = {
        scope.launch {
            candidatesLoading = true
            candidatesError = null
            try {
                val result = api.conversations()
                if (result.isSuccess) {
                    val rows = result.json?.optJSONArray("conversations")
                    callCandidates = if (rows == null) emptyList() else
                        (0 until rows.length()).mapNotNull { rows.optJSONObject(it) }
                            .filter { !it.optBoolean("is_group", false) && it.optString("peer_id").isNotBlank() }
                } else {
                    candidatesError = localizedApiError(result, appLanguage)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                candidatesError = localizedExceptionError(failure, appLanguage)
                    ?: appText("Check your connection and try again.", appLanguage)
            } finally {
                candidatesLoading = false
            }
        }
    }
    LaunchedEffect(Unit) { reloadCallCandidates() }
    val startOutgoingCall: (JSONObject, Boolean) -> Unit = { target, video ->
        if (state.phase !in listOf(NativeCallPhase.IDLE, NativeCallPhase.ENDED, NativeCallPhase.FAILED)) {
            candidatesError = appText("A call is already in progress.", activeAppLanguage)
        } else {
            candidatesError = null
            selectedCallTarget = target
            requestedCallVideo = video
            engine.prepareOutgoing(video)
            val required = if (video) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                else arrayOf(Manifest.permission.RECORD_AUDIO)
            outgoingPermissions.launch(required)
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.phase in listOf(
            NativeCallPhase.INCOMING, NativeCallPhase.CALLING, NativeCallPhase.CONNECTING,
            NativeCallPhase.CONNECTED, NativeCallPhase.RECONNECTING
        )) {
        Surface(color = LocalOwlPalette.current.deepPurple, shape = RoundedCornerShape(26.dp), shadowElevation = 3.dp) {
            Column(Modifier.fillMaxWidth().padding(17.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(LocalOwlPalette.current.lilac), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Call, contentDescription = null, tint = LocalOwlPalette.current.primary)
                }
                Text(appText("Your call space", activeAppLanguage), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                if (state.video && state.phase in listOf(
                    NativeCallPhase.CALLING, NativeCallPhase.CONNECTING,
                    NativeCallPhase.CONNECTED, NativeCallPhase.RECONNECTING
                )) {
                    Text(appText("Video", activeAppLanguage), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    if (remoteVideoTrack != null) {
                        CallVideoTile(remoteVideoTrack, engine.eglContext, appText("Other participant", activeAppLanguage), mirror = false)
                    } else {
                        Surface(
                            modifier = Modifier.fillMaxWidth().height(150.dp),
                            color = Color.White.copy(alpha = 0.10f),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(appText("Waiting for the other participant’s video…", activeAppLanguage), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                            }
                        }
                    }
                    if (engine.localVideoTrack != null) {
                        CallVideoTile(engine.localVideoTrack, engine.eglContext, "You", mirror = true)
                    }
                }
                when (state.phase) {
                    NativeCallPhase.INCOMING -> {
                        Text(appText(if (state.video) "Incoming video call" else "Incoming audio call", activeAppLanguage), color = Color.White, fontWeight = FontWeight.Bold)
                        Text(state.peerName, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = {
                                val required = mutableListOf(Manifest.permission.RECORD_AUDIO)
                                if (state.video) required.add(Manifest.permission.CAMERA)
                                permissions.launch(required.toTypedArray())
                            }, modifier = Modifier.weight(1f)) { Text(appText("Answer", activeAppLanguage)) }
                            OutlinedButton(onClick = engine::reject, modifier = Modifier.weight(1f)) { Text(appText("Decline", activeAppLanguage)) }
                        }
                    }
                    NativeCallPhase.CALLING, NativeCallPhase.CONNECTING, NativeCallPhase.CONNECTED, NativeCallPhase.RECONNECTING -> {
                        Text(state.peerName.ifBlank { appText("Call in progress", activeAppLanguage) }, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text(appText(when (state.phase) { NativeCallPhase.CALLING -> "Calling"; NativeCallPhase.CONNECTING -> "Connecting"; NativeCallPhase.CONNECTED -> "Connected"; NativeCallPhase.RECONNECTING -> "Reconnecting"; else -> "Call in progress" }, activeAppLanguage), color = Color.White.copy(alpha = 0.8f))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = engine::toggleMute,
                                    modifier = Modifier.weight(1f),
                                    shape = CircleShape
                                ) {
                                    Text(if (state.muted) appText("Unmute", activeAppLanguage) else appText("Mute", activeAppLanguage))
                                }
                                OutlinedButton(
                                    onClick = engine::toggleSpeaker,
                                    modifier = Modifier.weight(1f),
                                    shape = CircleShape
                                ) {
                                    Text(appText(if (state.speakerOn) "Earpiece" else "Speaker", activeAppLanguage))
                                }
                            }
                            if (state.video) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = engine::toggleCamera,
                                        modifier = Modifier.weight(1f),
                                        shape = CircleShape
                                    ) {
                                        Text(if (state.cameraOff) appText("Camera on", activeAppLanguage) else appText("Camera off", activeAppLanguage))
                                    }
                                    OutlinedButton(
                                        onClick = engine::switchCamera,
                                        modifier = Modifier.weight(1f),
                                        shape = CircleShape
                                    ) {
                                        Text(appText("Flip", activeAppLanguage))
                                    }
                                }
                            }
                        }
                        Button(onClick = engine::endCall, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFCE454B))) { Text(appText("End call", activeAppLanguage)) }
                    }
                    NativeCallPhase.FAILED -> {
                        Text(state.error?.let { appText(it, activeAppLanguage) } ?: appText("The call could not connect.", activeAppLanguage), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = engine::endCall) { Text(appText("Dismiss", activeAppLanguage)) }
                    }
                    NativeCallPhase.ENDED -> Text(state.error?.let { appText(it, activeAppLanguage) } ?: appText("Call ended", activeAppLanguage), color = LocalOwlPalette.current.muted)
                    else -> Text(appText("No active calls", activeAppLanguage), color = Color.White, fontWeight = FontWeight.SemiBold)
                }
                state.error?.takeIf { state.phase != NativeCallPhase.FAILED }?.let { Text(appText(it, activeAppLanguage), color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
            }
        }
        }
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(appText("Start a call", activeAppLanguage),
                    color = LocalOwlPalette.current.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f))
                Text(appText("Private chats", activeAppLanguage),
                    color = LocalOwlPalette.current.muted, fontSize = 11.sp)
            }
            when {
                candidatesLoading -> LoadingPanel(appText("Loading contacts", activeAppLanguage),
                    appText("Finding people you can call…", activeAppLanguage))
                candidatesError != null -> ErrorPanel(
                    appText("Contacts couldn’t load", activeAppLanguage),
                    candidatesError!!,
                    reloadCallCandidates
                )
                callCandidates.isEmpty() -> EmptyPanel(appText("No people to call yet", activeAppLanguage),
                    appText("Start a private chat with a HangOwler user first. You can then call them here.", activeAppLanguage))
                else -> callCandidates.forEach { target ->
                    Column(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(38.dp).clip(CircleShape).background(LocalOwlPalette.current.lilac),
                                contentAlignment = Alignment.Center) {
                                Text(target.optString("title").trim().take(1).uppercase().ifBlank { "🦉" },
                                    color = LocalOwlPalette.current.primary, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(target.optString("title").ifBlank { appText("HangOwler user", activeAppLanguage) },
                                color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f), maxLines = 1)
                            val canStartCall = state.phase in listOf(NativeCallPhase.IDLE, NativeCallPhase.ENDED, NativeCallPhase.FAILED)
                            IconButton(
                                enabled = canStartCall,
                                onClick = { startOutgoingCall(target, false) },
                                modifier = Modifier.size(48.dp).clip(CircleShape)
                                    .background(if (canStartCall) LocalOwlPalette.current.lilac else LocalOwlPalette.current.canvas)
                            ) {
                                Icon(Icons.Filled.Call, contentDescription = appText("Audio call", activeAppLanguage),
                                    tint = if (canStartCall) LocalOwlPalette.current.primary else LocalOwlPalette.current.muted)
                            }
                            IconButton(
                                enabled = canStartCall,
                                onClick = { startOutgoingCall(target, true) },
                                modifier = Modifier.size(48.dp).clip(CircleShape)
                                    .background(if (canStartCall) LocalOwlPalette.current.lilac else LocalOwlPalette.current.canvas)
                            ) {
                                Icon(Icons.Filled.VideoCall, contentDescription = appText("Video call", activeAppLanguage),
                                    tint = if (canStartCall) LocalOwlPalette.current.primary else LocalOwlPalette.current.muted)
                            }
                        }
                        Divider(color = LocalOwlPalette.current.line.copy(alpha = 0.75f), thickness = 0.7.dp)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(appText("Call history", activeAppLanguage), color = LocalOwlPalette.current.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = refreshHistory, enabled = !historyLoading) { Text(appText("Refresh", activeAppLanguage)) }
        }
        when {
            historyLoading && displayedHistory.isEmpty() -> LoadingPanel(appText("Loading call history", activeAppLanguage), appText("Syncing your calls from your account…", activeAppLanguage))
            historyError != null && displayedHistory.isEmpty() -> ErrorPanel(appText("Call history unavailable", activeAppLanguage), historyError!!, refreshHistory)
            displayedHistory.isEmpty() -> EmptyPanel(appText("No calls yet", activeAppLanguage), appText("Your call history will appear here on every device.", activeAppLanguage))
            else -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (historyError != null) {
                    Text(appText("Showing saved on-device call history. Account sync is unavailable.", activeAppLanguage),
                        color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                }
                displayedHistory.forEach { record ->
                    val peerName = record.optString("peerName").ifBlank { appText("HangOwler user", activeAppLanguage) }
                    val media = record.optString("media")
                    val direction = record.optString("direction")
                    val connectedAt = record.optLong("connectedAt", 0L)
                    val outcomeKey = when (record.optString("error")) {
                        "no-answer" -> "Missed"
                        "rejected" -> "Declined"
                        "busy" -> "Busy"
                        "connection-failed" -> "Failed"
                        else -> if (connectedAt > 0L) "Completed" else "Missed"
                    }
                    val directionLabel = appText(if (direction == "incoming") "Incoming" else "Outgoing", activeAppLanguage)
                    val outcome = appText(outcomeKey, activeAppLanguage)
                    val mediaLabel = appText(if (media == "video") "Video call" else "Audio call", activeAppLanguage)
                    val endedAt = record.optLong("endedAt")
                    Column(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier.size(40.dp).clip(CircleShape).background(LocalOwlPalette.current.lilac),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(if (media == "video") Icons.Filled.VideoCall else Icons.Filled.Call,
                                    contentDescription = null, tint = LocalOwlPalette.current.primary)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(peerName, color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold)
                                Text(directionLabel + " · " + mediaLabel + " · " + outcome,
                                    color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                            }
                            Text(java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT, java.util.Locale.forLanguageTag(appLanguage.code))
                                .format(java.util.Date(endedAt)), color = LocalOwlPalette.current.muted, fontSize = 10.sp)
                        }
                        Divider(color = LocalOwlPalette.current.line.copy(alpha = 0.75f), thickness = 0.7.dp)
                    }
                }
            }
        }
    }
}

private suspend fun fetchCurrentLocation(context: android.content.Context): Location? =
    suspendCancellableCoroutine { continuation ->
        val manager = context.getSystemService(android.content.Context.LOCATION_SERVICE) as LocationManager
        val provider = when {
            manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> null
        }
        if (provider == null) {
            continuation.resume(null)
            return@suspendCancellableCoroutine
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val cancellation = CancellationSignal()
            continuation.invokeOnCancellation { cancellation.cancel() }
            manager.getCurrentLocation(provider, cancellation, context.mainExecutor) { location ->
                if (continuation.isActive) continuation.resume(location)
            }
        } else {
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    manager.removeUpdates(this)
                    if (continuation.isActive) continuation.resume(location)
                }
                @Deprecated("Deprecated in Android API")
                override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                override fun onProviderEnabled(provider: String) {}
                override fun onProviderDisabled(provider: String) {
                    manager.removeUpdates(this)
                    if (continuation.isActive) continuation.resume(null)
                }
            }
            continuation.invokeOnCancellation { manager.removeUpdates(listener) }
            try {
                @Suppress("DEPRECATION")
                manager.requestSingleUpdate(provider, listener, Looper.getMainLooper())
            } catch (_: SecurityException) {
                if (continuation.isActive) continuation.resume(null)
            }
        }
    }


@Composable
private fun CallVideoTile(track: VideoTrack?, eglContext: EglBase.Context?, label: String, mirror: Boolean) {
    if (eglContext == null || track == null) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = Color.White.copy(alpha = 0.82f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        AndroidView(
            factory = { context ->
                SurfaceViewRenderer(context).apply {
                    init(eglContext, null)
                    setEnableHardwareScaler(true)
                    setMirror(mirror)
                }
            },
            update = { renderer ->
                val previous = renderer.tag as? VideoTrack
                if (previous !== track) {
                    previous?.removeSink(renderer)
                    track.addSink(renderer)
                    renderer.tag = track
                }
            },
            modifier = Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(18.dp)),
            onRelease = { renderer ->
                (renderer.tag as? VideoTrack)?.removeSink(renderer)
                renderer.release()
            }
        )
    }
}


// Web (type 3) OAuth client of the HangOwler Firebase project; public identifier, required by Credential Manager.
private const val GOOGLE_WEB_CLIENT_ID = "184282400124-bb59r6de26sbgj7l02569aeegdc7lku5.apps.googleusercontent.com"

private fun findHostActivity(context: android.content.Context): Activity? {
    var current: android.content.Context? = context
    while (current != null) {
        if (current is Activity) return current
        current = (current as? android.content.ContextWrapper)?.baseContext
    }
    return null
}

@Composable
private fun NativeAuthPanel(api: HangOwlerApi, refresh: () -> Unit) {
    var createAccount by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var originalPassword by remember { mutableStateOf("") }
    var needsOriginalPassword by remember { mutableStateOf(false) }
    var passwordVisible by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var googleAccountMissing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val authContext = LocalContext.current
    // Resolve the foreground Activity at tap time. A remembered Activity can become stale
    // after configuration changes or activity recreation, causing Credential Manager's sheet
    // to fail to launch even though the button appears responsive.
    val authPreferences = remember(authContext) {
        authContext.getSharedPreferences("hangowler_auth_preferences", android.content.Context.MODE_PRIVATE)
    }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            Box(
                Modifier.size(46.dp).clip(RoundedCornerShape(15.dp))
                    .background(LocalOwlPalette.current.deepPurple),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_art),
                    contentDescription = appText("HangOwler owl", activeAppLanguage),
                    modifier = Modifier.fillMaxSize().padding(3.dp),
                    contentScale = ContentScale.Fit
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(appText("HangOwler", activeAppLanguage), color = LocalOwlPalette.current.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(
                    appText("Your conversations, all in one place", activeAppLanguage),
                    color = LocalOwlPalette.current.muted, fontSize = 12.sp
                )
            }
        }
        Surface(
            color = LocalOwlPalette.current.surface,
            shape = RoundedCornerShape(24.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line),
            shadowElevation = 2.dp
        ) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = LocalOwlPalette.current.surfaceAlt,
                    shape = RoundedCornerShape(50.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line)
                ) {
                    Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(false, true).forEach { signupMode ->
                            val selectedMode = createAccount == signupMode
                            Box(
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(50.dp))
                                    .background(if (selectedMode) LocalOwlPalette.current.primary else Color.Transparent)
                                    .clickable(enabled = !busy) {
                                        createAccount = signupMode
                                        error = null
                                        message = null
                                        googleAccountMissing = false
                                    }
                                    .padding(horizontal = 8.dp, vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    appText(if (signupMode) "Create account" else "Sign in", activeAppLanguage),
                                    color = if (selectedMode) Color.White else LocalOwlPalette.current.muted,
                                    fontSize = 13.sp,
                                    fontWeight = if (selectedMode) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    }
                }
                Text(if (createAccount) appText("Create your HangOwler account", activeAppLanguage) else appText("Welcome back", activeAppLanguage),
                    color = LocalOwlPalette.current.ink, fontSize = 23.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold)
                Text(appText(if (createAccount) "Your username is required before you can use HangOwler. Use 3–24 letters, numbers or underscores. Your email stays private." else "Sign in securely with your email. Your email is private and is never your public username.", activeAppLanguage),
                    color = LocalOwlPalette.current.muted, fontSize = 13.sp)
                OutlinedButton(
                    onClick = {
                        if (busy) return@OutlinedButton
                        scope.launch {
                            busy = true; error = null; message = null; googleAccountMissing = false
                            try {
                                val activity = findHostActivity(authContext)
                                    ?: throw IllegalStateException("HangOwler could not open Google sign-in because the Android activity is unavailable. Close and reopen the app, then try again.")
                                // Show all Google accounts, including accounts that have never
                                // signed into HangOwler. The dedicated button-only option could
                                // return no credential on devices with no previously authorized account.
                                val googleOption = com.google.android.libraries.identity.googleid.GetGoogleIdOption.Builder()
                                    .setServerClientId(GOOGLE_WEB_CLIENT_ID)
                                    .setFilterByAuthorizedAccounts(false)
                                    .setAutoSelectEnabled(false)
                                    .build()
                                val googleRequest = androidx.credentials.GetCredentialRequest.Builder()
                                    .addCredentialOption(googleOption)
                                    .build()
                                val credentialManager = androidx.credentials.CredentialManager.create(activity)
                                // Credential Manager's account-picker flow can return NoCredentialException
                                // even when the device has Google accounts. Use Google's explicit
                                // Sign in with Google button flow as the documented fallback before
                                // telling the user to add an account in Android Settings.
                                val googleResult = try {
                                    credentialManager.getCredential(activity, googleRequest)
                                } catch (noPickerCredential: androidx.credentials.exceptions.NoCredentialException) {
                                    val buttonOption = com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption.Builder(
                                        GOOGLE_WEB_CLIENT_ID
                                    ).build()
                                    val buttonRequest = androidx.credentials.GetCredentialRequest.Builder()
                                        .addCredentialOption(buttonOption)
                                        .build()
                                    credentialManager.getCredential(activity, buttonRequest)
                                }
                                val googleCredential = googleResult.credential
                                if (googleCredential is androidx.credentials.CustomCredential &&
                                    googleCredential.type == com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                                    val googleIdToken = com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.createFrom(googleCredential.data).idToken
                                    val signedIn = api.firebaseSignInWithGoogle(googleIdToken)
                                    val firebaseToken = signedIn.json?.optString("idToken").orEmpty()
                                    val firebaseRefreshToken = signedIn.json?.optString("refreshToken").orEmpty()
                                    if (!signedIn.isSuccess || firebaseToken.isBlank()) {
                                        error = localizedAuthFailure("Google token exchange", signedIn, activeAppLanguage)
                                    } else {
                                        api.rememberFirebaseRefreshToken(firebaseRefreshToken)
                                        val linked = api.signInWithFirebaseIdToken(firebaseToken)
                                        if (!linked.isSuccess) {
                                            error = localizedAuthFailure("HangOwler account link", linked, activeAppLanguage)
                                        } else if (linked.usernameRequired) {
                                            if (createAccount && username.matches(Regex("^[A-Za-z0-9_]{3,24}$"))) {
                                                val usernameSaved = api.setUsername(username.trim())
                                                if (!usernameSaved.isSuccess) {
                                                    error = localizedAuthFailure("Saving HangOwler username", usernameSaved, activeAppLanguage)
                                                }
                                            }
                                            // If no username was supplied or saving failed, refresh opens
                                            // UsernameSetupPanel so the person can finish without repeating Google sign-in.
                                            refresh()
                                        } else refresh()
                                    }
                                } else {
                                    error = appText("Google sign-in could not be completed. Try again.", activeAppLanguage)
                                }
                            } catch (cancelled: androidx.credentials.exceptions.GetCredentialCancellationException) {
                                error = appText("Google sign-in was cancelled. Tap Continue with Google to try again.", activeAppLanguage)
                            } catch (none: androidx.credentials.exceptions.NoCredentialException) {
                                googleAccountMissing = true
                                error = appText("No Google account is available on this device. Add an account or continue with email.", activeAppLanguage)
                            } catch (failure: Exception) {
                                error = localizedExceptionError(failure, activeAppLanguage) + " (Google Credential Manager)"
                            } finally { busy = false }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp), enabled = !busy,
                    border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalOwlPalette.current.primary)
                ) { Text("G", fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 8.dp)); Text(
                    appText(appText(if (busy) "Opening Google…" else "Continue with Google", activeAppLanguage), activeAppLanguage),
                    fontWeight = FontWeight.SemiBold
                ) }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(Modifier.weight(1f), color = LocalOwlPalette.current.line)
                    Text(appText("Or use email", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                    HorizontalDivider(Modifier.weight(1f), color = LocalOwlPalette.current.line)
                }
                if (createAccount) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it.trim().removePrefix("@").take(24); error = null },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(appText("Your username", activeAppLanguage)) },
                        leadingIcon = { Text("@", color = LocalOwlPalette.current.primary, fontWeight = FontWeight.Bold) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp)
                    )
                }
                OutlinedTextField(
                    value = email, onValueChange = { email = it; error = null },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(), label = { Text(appText(if (createAccount) "Email address" else "Email or username", activeAppLanguage)) },
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = if (createAccount) KeyboardType.Email else KeyboardType.Text),
                    singleLine = true
                )
                OutlinedTextField(
                    value = password, onValueChange = { password = it; error = null },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(), label = { Text(appText("Password", activeAppLanguage)) },
                    shape = RoundedCornerShape(14.dp),
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }, enabled = !busy) {
                            Icon(
                                if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = if (passwordVisible) appText("Hide password", activeAppLanguage) else appText("Show password", activeAppLanguage),
                                tint = LocalOwlPalette.current.muted
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                if (needsOriginalPassword && !createAccount) {
                    OutlinedTextField(
                        value = originalPassword, onValueChange = { originalPassword = it; error = null },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(), label = { Text(appText("Original HangOwler password", activeAppLanguage)) },
                        shape = RoundedCornerShape(14.dp),
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                    )
                }
                if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                if (googleAccountMissing) {
                    TextButton(onClick = {
                        try {
                            authContext.startActivity(Intent(android.provider.Settings.ACTION_ADD_ACCOUNT).putExtra(android.provider.Settings.EXTRA_ACCOUNT_TYPES, arrayOf("com.google")))
                        } catch (_: Exception) {
                            authContext.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
                        }
                    }, enabled = !busy, modifier = Modifier.align(Alignment.Start)) {
                        Text(appText("Add Google account", activeAppLanguage), color = LocalOwlPalette.current.primary)
                    }
                }
                if (message != null) Text(message!!, color = OwlGreen, fontSize = 13.sp)
                Button(
                    onClick = {
                        if (createAccount && !username.matches(Regex("^[A-Za-z0-9_]{3,24}$"))) {
                            error = appText("Choose a username with 3–24 letters, numbers or underscores.", activeAppLanguage)
                        } else if (email.trim().isBlank() || (createAccount && !android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches())) {
                            error = if (createAccount) appText("Enter a valid email address.", activeAppLanguage)
                                else appText("Enter your email address or old username.", activeAppLanguage)
                        } else if (password.length < if (createAccount) 8 else 6) {
                            error = appText(appText(if (createAccount) "Password must be at least 8 characters." else "Password must be at least 6 characters.", activeAppLanguage), activeAppLanguage)
                        } else {
                            scope.launch {
                                busy = true; error = null; message = null
                                try {
                                    if (createAccount) {
                                        val created = api.firebaseSignUp(email.trim(), password)
                                        val token = created.json?.optString("idToken").orEmpty()
                                        if (!created.isSuccess || token.isBlank()) {
                                            error = localizedAuthFailure("Firebase account creation", created, activeAppLanguage).ifBlank { appText("Account creation failed. Check your details and try again.", activeAppLanguage) }
                                        } else {
                                            // Keep the chosen public username on this device until the
                                            // verified Firebase identity is linked to the HangOwler account.
                                            authPreferences.edit()
                                                .putString("pending_signup_username", username.trim())
                                                .putString("pending_signup_email", email.trim())
                                                .apply()
                                            val sent = api.sendVerificationEmail(token)
                                            if (sent.isSuccess) message = appText("Verification email sent. Verify your email, then return here and sign in.", activeAppLanguage)
                                            else error = localizedApiError(sent, activeAppLanguage).ifBlank { appText("Your account was created, but the verification email couldn't be sent. Try signing in to resend it.", activeAppLanguage) }
                                            createAccount = false
                                        }
                                    } else {
                                        val identifier = email.trim()
                                        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(identifier).matches()) {
                                            val legacy = api.legacySignIn(identifier, password)
                                            if (legacy.isSuccess) refresh()
                                            else error = localizedAuthFailure("Legacy username sign-in", legacy, activeAppLanguage)
                                        } else {
                                            // Prove ownership of a pre-Firebase email account first. The Worker
                                            // stores the legacy session cookie only after the original password matches.
                                            // A legacy email session alone must NEVER open the app: Firebase email
                                            // verification and identity linking are mandatory before activation.
                                            val legacyProof = api.legacySignIn(identifier, if (needsOriginalPassword && originalPassword.isNotBlank()) originalPassword else password)
                                            if (!legacyProof.isSuccess && legacyProof.status != 401) {
                                                error = localizedAuthFailure("Legacy email account verification", legacyProof, activeAppLanguage)
                                            } else {
                                                val signed = api.firebaseSignIn(identifier, password)
                                                val token = signed.json?.optString("idToken").orEmpty()
                                                if (!signed.isSuccess || token.isBlank()) {
                                                    val firebaseError = signed.raw.uppercase()
                                                    if (legacyProof.isSuccess && firebaseError.contains("EMAIL_NOT_FOUND")) {
                                                        // Upgrade the existing account using the same password, but keep
                                                        // access blocked until the owner verifies the Firebase email.
                                                        val created = api.firebaseSignUp(identifier, password)
                                                        val createdToken = created.json?.optString("idToken").orEmpty()
                                                        if (created.isSuccess && createdToken.isNotBlank()) {
                                                            val sent = api.sendVerificationEmail(createdToken)
                                                            if (sent.isSuccess) {
                                                                message = appText("Your old HangOwler account is recognized. We sent an email verification link. Verify it, then sign in again to finish upgrading your account.", activeAppLanguage)
                                                            } else {
                                                                error = localizedApiError(sent, activeAppLanguage).ifBlank {
                                                                    appText("Your account was recognized, but we couldn't send the verification email. Please try again.", activeAppLanguage)
                                                                }
                                                            }
                                                        } else {
                                                            error = localizedAuthFailure("Upgrading legacy email account", created, activeAppLanguage)
                                                        }
                                                    } else if (legacyProof.isSuccess &&
                                                        (firebaseError.contains("INVALID_PASSWORD") ||
                                                         firebaseError.contains("INVALID_LOGIN_CREDENTIALS") ||
                                                         firebaseError.contains("INVALID_CREDENTIAL"))) {
                                                        val reset = api.sendPasswordResetEmail(identifier)
                                                        if (reset.isSuccess) {
                                                            message = appText("Your old account is recognized. We sent a password reset link so you can set a Firebase password, then verify your email and sign in again.", activeAppLanguage)
                                                        } else {
                                                            error = localizedApiError(reset, activeAppLanguage).ifBlank {
                                                                appText("Your old account is recognized, but we couldn't send a password reset email.", activeAppLanguage)
                                                            }
                                                        }
                                                    } else {
                                                        error = localizedAuthFailure("Firebase email/password sign-in", signed, activeAppLanguage).ifBlank {
                                                            appText("Sign-in failed. Check your email and password.", activeAppLanguage)
                                                        }
                                                    }
                                                } else {
                                                val accountInfo = api.firebaseAccountInfo(token)
                                                val firebaseUser = accountInfo.json?.optJSONArray("users")?.optJSONObject(0)
                                                if (!accountInfo.isSuccess || firebaseUser == null) {
                                                    error = localizedAuthFailure("Firebase account lookup", accountInfo, activeAppLanguage).ifBlank {
                                                        appText("We couldn't check your email verification status. Please try again.", activeAppLanguage)
                                                    }
                                                } else if (!firebaseUser.optBoolean("emailVerified", false)) {
                                                    val sent = api.sendVerificationEmail(token)
                                                    if (sent.isSuccess) message = appText("Your email is not verified yet. We sent another verification email. Verify it, then sign in again.", activeAppLanguage)
                                                    else error = localizedApiError(sent, activeAppLanguage).ifBlank { appText("Your email is not verified and another verification email couldn't be sent.", activeAppLanguage) }
                                                } else {
                                                    api.rememberFirebaseRefreshToken(signed.json?.optString("refreshToken").orEmpty())
                                                    val linked = api.signInWithFirebaseIdToken(token)
                                                    if (linked.isSuccess) {
                                                        val pendingUsername = authPreferences.getString("pending_signup_username", null)
                                                        val pendingEmail = authPreferences.getString("pending_signup_email", null)
                                                        val signedInEmail = firebaseUser.optString("email")
                                                        // A username chosen during signup belongs only to that exact
                                                        // Firebase email. Never apply a stale choice to another account.
                                                        val pendingSignupMatches = !pendingEmail.isNullOrBlank() &&
                                                            pendingEmail.equals(signedInEmail, ignoreCase = true)
                                                        if (linked.usernameRequired && !pendingUsername.isNullOrBlank() && pendingSignupMatches) {
                                                            val usernameSaved = api.setUsername(pendingUsername)
                                                            if (usernameSaved.isSuccess) {
                                                                authPreferences.edit()
                                                                    .remove("pending_signup_username")
                                                                    .remove("pending_signup_email")
                                                                    .apply()
                                                            } else {
                                                                error = localizedAuthFailure("Saving HangOwler username", usernameSaved, activeAppLanguage)
                                                            }
                                                        } else if (!linked.usernameRequired && pendingSignupMatches) {
                                                            authPreferences.edit()
                                                                .remove("pending_signup_username")
                                                                .remove("pending_signup_email")
                                                                .apply()
                                                        }
                                                        // Always refresh after linking. The account-level gate routes
                                                        // usernameRequired accounts to UsernameSetupPanel, not the app.
                                                        needsOriginalPassword = false
                                                        originalPassword = ""
                                                        refresh()
                                                    } else if (linked.status == 409 && linked.raw.contains("original HangOwler account", ignoreCase = true)) {
                                                        // The Firebase password was changed, so the old HangOwler password no longer
                                                        // matches. Ask for the ORIGINAL password once, prove ownership, then link.
                                                        needsOriginalPassword = true
                                                        error = appText("Enter your original HangOwler password below, then tap Sign in again to finish upgrading your account.", activeAppLanguage)
                                                    } else error = localizedAuthFailure("HangOwler account link", linked, activeAppLanguage)
                                                }
                                            }
                                        }
                                    }
                                    }
                                } catch (failure: Exception) {
                                    error = localizedExceptionError(failure, activeAppLanguage)
                                } finally { busy = false }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(), enabled = !busy
                ) {
                    Text(if (busy) appText("Please wait…", activeAppLanguage) else if (createAccount) appText("Create account", activeAppLanguage) else appText("Sign in", activeAppLanguage))
                }
                if (!createAccount) {
                    TextButton(
                        onClick = {
                            if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()) {
                                error = appText("Enter your email address first.", activeAppLanguage)
                            } else {
                                scope.launch {
                                    busy = true; error = null; message = null
                                    try {
                                        val sent = api.sendPasswordResetEmail(email.trim())
                                        if (sent.isSuccess) message = appText("Password reset email sent. Check your inbox.", activeAppLanguage)
                                        else error = localizedApiError(sent, activeAppLanguage).ifBlank { appText("Password reset couldn't be requested. Try again.", activeAppLanguage) }
                                    } catch (failure: Exception) {
                                        error = localizedExceptionError(failure, activeAppLanguage)
                                    } finally { busy = false }
                                }
                            }
                        },
                        enabled = !busy,
                        modifier = Modifier.align(Alignment.End)
                    ) { Text(appText("Forgot password?", activeAppLanguage), color = LocalOwlPalette.current.primary) }
                }

            }
        }
    }
}


@Composable
private fun SettingsPanel(
    api: HangOwlerApi,
    onSignedOut: () -> Unit,
    appLanguage: AppLanguage,
    onLanguageChange: (AppLanguage) -> Unit,
    appearanceMode: AppearanceMode,
    onAppearanceChange: (AppearanceMode) -> Unit,
    appLockEnabled: Boolean,
    appLockAvailable: Boolean,
    onAppLockChange: (Boolean) -> Unit,
    onLockNow: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var languageMenuOpen by remember { mutableStateOf(false) }
    var lastSeenVisible by remember { mutableStateOf(true) }
    var privacyLoading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var blocksResult by remember { mutableStateOf<ApiResult?>(null) }
    var blockLoading by remember { mutableStateOf(true) }
    var blockError by remember { mutableStateOf<String?>(null) }
    var deviceSessionsResult by remember { mutableStateOf<ApiResult?>(null) }
    var deviceSessionsLoading by remember { mutableStateOf(true) }
    var deviceSessionsError by remember { mutableStateOf<String?>(null) }
    var deviceActionBusy by remember { mutableStateOf(false) }
    var revokeOtherSessionsDialog by remember { mutableStateOf(false) }
    var showAppLockSettings by remember { mutableStateOf(false) }
    var appLockPin by remember { mutableStateOf("") }
    var appLockPinConfirm by remember { mutableStateOf("") }
    var appLockPassword by remember { mutableStateOf("") }
    var appLockPasswordConfirm by remember { mutableStateOf("") }
    var appLockCurrentCredential by remember { mutableStateOf("") }
    var appLockPasswordVisible by remember { mutableStateOf(false) }
    var appLockMethod by remember { mutableStateOf("pin") }
    var appLockSetupError by remember { mutableStateOf<String?>(null) }
    val settingsContext = LocalContext.current
    val notificationPrefs = remember(settingsContext) { HangOwlerNotifications.prefs(settingsContext) }
    var messageAlerts by remember(notificationPrefs) { mutableStateOf(notificationPrefs.getBoolean("messages", true)) }
    var groupAlerts by remember(notificationPrefs) { mutableStateOf(notificationPrefs.getBoolean("groups", true)) }
    var callAlerts by remember(notificationPrefs) { mutableStateOf(notificationPrefs.getBoolean("calls", true)) }
    var notificationPreviews by remember(notificationPrefs) { mutableStateOf(notificationPrefs.getBoolean("previews", true)) }
    var notificationVibration by remember(notificationPrefs) { mutableStateOf(notificationPrefs.getBoolean("vibration", true)) }
    var notificationSound by remember(notificationPrefs) { mutableStateOf(notificationPrefs.getBoolean("sound", true)) }
    var soundChoice by remember(notificationPrefs) { mutableStateOf(notificationPrefs.getString("sound_choice", HangOwlerNotifications.SOUND_OWL) ?: HangOwlerNotifications.SOUND_OWL) }
    var callSoundChoice by remember(notificationPrefs) { mutableStateOf(notificationPrefs.getString("call_sound_choice", null) ?: HangOwlerNotifications.callSoundMode(settingsContext)) }
    var inChatSoundEnabled by remember(notificationPrefs) { mutableStateOf(HangOwlerNotifications.inChatSoundEnabled(settingsContext)) }
    var updateWifiOnly by remember(notificationPrefs) { mutableStateOf(notificationPrefs.getBoolean("update_wifi_only", true)) }
    var autoCheckUpdates by remember(settingsContext) { mutableStateOf(OrionPrefs.autoCheck(settingsContext)) }
    var installedVersion by remember(settingsContext) { mutableStateOf(OrionUpdateEngine.installedVersion(settingsContext).second) }
    var updateState by remember { mutableStateOf("Check whether a new HangOwler version is available.") }
    var updateRelease by remember { mutableStateOf<OrionRelease?>(null) }
    var updateChecking by remember { mutableStateOf(false) }
    var updateBusy by remember { mutableStateOf(false) }
    var updatePhase by remember { mutableStateOf("download") }
    var updateProgress by remember { mutableIntStateOf(0) }
    var updateError by remember { mutableStateOf<String?>(null) }
    var updateRetryable by remember { mutableStateOf(false) }
    var updateSnoozed by remember { mutableStateOf(false) }
    val runUpdateCheck: suspend () -> Unit = {
        updateChecking = true
        updateError = null
        try {
            installedVersion = OrionUpdateEngine.installedVersion(settingsContext).second
            when (val result = OrionUpdateEngine.check(settingsContext)) {
                is OrionCheck.Available -> {
                    updateRelease = result.release
                    updateState = "Version ${result.release.versionName} is ready to install."
                    updateSnoozed = !OrionPrefs.shouldNotify(settingsContext, result.release)
                }
                OrionCheck.Current -> {
                    updateRelease = null
                    updateState = "HangOwler is up to date."
                    updateSnoozed = false
                }
                OrionCheck.NotPublished -> {
                    updateRelease = null
                    updateState = "No new NativeBeta update is published yet."
                    updateSnoozed = false
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            updateError = OrionPolicy.friendlyMessage(failure)
            updateRetryable = OrionPolicy.isRetryable(failure)
            updateState = "Couldn't check for updates."
        } finally {
            updateChecking = false
        }
    }
    val runUpdateInstall: suspend (OrionRelease) -> Unit = { release ->
        updateBusy = true
        updateError = null
        updateProgress = 0
        updatePhase = "download"
        try {
            OrionUpdateEngine.downloadAndInstall(
                settingsContext,
                release,
                updateWifiOnly,
                onPhase = { phase -> updatePhase = phase },
                onProgress = { progress -> updateProgress = progress }
            )
            updateState = "Verified update ready. Android installer opened."
            updateRetryable = false
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            updateError = OrionPolicy.friendlyMessage(failure)
            updateRetryable = OrionPolicy.isRetryable(failure)
            updateState = "Update wasn't installed. Your current app is unchanged."
        } finally {
            updateBusy = false
        }
    }
    val securityPrefs = remember(settingsContext) {
        settingsContext.getSharedPreferences("hangowler_security_preferences", android.content.Context.MODE_PRIVATE)
    }
    val loadPrivacy: () -> Unit = {
        scope.launch {
            privacyLoading = true
            error = null
            try {
                val result = api.privacySettings()
                if (result.isSuccess) {
                    lastSeenVisible = result.json?.optString("lastSeen", "everyone") != "nobody"
                } else {
                    error = localizedApiError(result, activeAppLanguage).ifBlank { appText("Privacy settings couldn't load.", activeAppLanguage) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                error = localizedExceptionError(failure, activeAppLanguage) ?: appText("Check your connection and try again.", activeAppLanguage)
            } finally {
                privacyLoading = false
            }
        }
    }
    val loadBlockedUsers: () -> Unit = {
        scope.launch {
            blockLoading = true
            blockError = null
            try {
                blocksResult = api.blockedUsers()
                if (blocksResult?.isSuccess != true) {
                    blockError = localizedApiError(blocksResult!!, activeAppLanguage).ifBlank { appText("Blocked users couldn't load.", activeAppLanguage) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                blockError = localizedExceptionError(failure, activeAppLanguage) ?: appText("Check your connection and try again.", activeAppLanguage)
            } finally {
                blockLoading = false
            }
        }
    }
    val loadDeviceSessions: () -> Unit = {
        scope.launch {
            deviceSessionsLoading = true
            deviceSessionsError = null
            try {
                deviceSessionsResult = api.deviceSessions()
                if (deviceSessionsResult?.isSuccess != true) {
                    deviceSessionsError = localizedApiError(deviceSessionsResult!!, activeAppLanguage).ifBlank { appText("Device sessions couldn't load.", activeAppLanguage) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                deviceSessionsError = localizedExceptionError(failure, activeAppLanguage) ?: appText("Check your connection and try again.", activeAppLanguage)
            } finally {
                deviceSessionsLoading = false
            }
        }
    }
    LaunchedEffect(Unit) {
        loadPrivacy()
        loadBlockedUsers()
        loadDeviceSessions()
    }
    if (showAppLockSettings) {
        AlertDialog(
            onDismissRequest = { showAppLockSettings = false; appLockSetupError = null },
            title = { Text(appText("App lock", activeAppLanguage)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(appText("Choose how you want to unlock HangOwler. This lock works independently of your phone's screen lock.", activeAppLanguage), fontSize = 13.sp)
                    if (appLockEnabled) {
                        val existingMethod = securityPrefs.getString(APP_LOCK_METHOD_KEY, "pin") ?: "pin"
                        OutlinedTextField(
                            value = appLockCurrentCredential,
                            onValueChange = {
                                appLockCurrentCredential = if (existingMethod == "pin") it.filter(Char::isDigit).take(6) else it.take(64)
                                appLockSetupError = null
                            },
                            label = { Text(appText(if (existingMethod == "pin") "Current PIN" else "Current password", activeAppLanguage)) },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = if (existingMethod == "pin") KeyboardType.NumberPassword else KeyboardType.Password),
                            singleLine = true
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = appLockMethod == "pin", onClick = { appLockMethod = "pin"; appLockSetupError = null }, label = { Text(appText("PIN", activeAppLanguage)) })
                        FilterChip(selected = appLockMethod == "password", onClick = { appLockMethod = "password"; appLockSetupError = null }, label = { Text(appText("Password", activeAppLanguage)) })
                    }
                    if (appLockMethod == "pin") {
                        OutlinedTextField(
                            value = appLockPin,
                            onValueChange = { appLockPin = it.filter(Char::isDigit).take(6); appLockSetupError = null },
                            label = { Text(appText("New 6-digit PIN", activeAppLanguage)) },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = appLockPinConfirm,
                            onValueChange = { appLockPinConfirm = it.filter(Char::isDigit).take(6); appLockSetupError = null },
                            label = { Text(appText("Confirm PIN", activeAppLanguage)) },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true
                        )
                    } else {
                        OutlinedTextField(
                            value = appLockPassword,
                            onValueChange = { appLockPassword = it.take(64); appLockSetupError = null },
                            label = { Text(appText("Create password (8–64 characters)", activeAppLanguage)) },
                            visualTransformation = if (appLockPasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { appLockPasswordVisible = !appLockPasswordVisible }) {
                                    Icon(if (appLockPasswordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility, contentDescription = if (appLockPasswordVisible) "Hide password" else "Show password")
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = appLockPasswordConfirm,
                            onValueChange = { appLockPasswordConfirm = it.take(64); appLockSetupError = null },
                            label = { Text(appText("Confirm password", activeAppLanguage)) },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            singleLine = true
                        )
                    }
                    if (appLockSetupError != null) Text(appLockSetupError!!, color = LocalOwlPalette.current.danger, fontSize = 12.sp)
                    Text(appText("Your credential is protected with a salted PBKDF2 hash on this device, not stored as readable text.", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val existingMethod = securityPrefs.getString(APP_LOCK_METHOD_KEY, "pin") ?: "pin"
                    val currentCredentialValid = !appLockEnabled || if (existingMethod == "password") {
                        verifyAppLockPassword(securityPrefs, appLockCurrentCredential)
                    } else {
                        verifyAppLockPin(securityPrefs, appLockCurrentCredential)
                    }
                    when {
                        appLockEnabled && !currentCredentialValid -> appLockSetupError = appText("Your current App Lock credential is incorrect.", activeAppLanguage)
                        appLockMethod == "pin" && appLockPin.length != 6 -> appLockSetupError = appText("Enter all 6 digits.", activeAppLanguage)
                        appLockMethod == "pin" && appLockPin != appLockPinConfirm -> appLockSetupError = appText("The PINs do not match.", activeAppLanguage)
                        appLockMethod == "password" && appLockPassword.length < 8 -> appLockSetupError = appText("Password must be at least 8 characters.", activeAppLanguage)
                        appLockMethod == "password" && appLockPassword != appLockPasswordConfirm -> appLockSetupError = appText("The passwords do not match.", activeAppLanguage)
                        else -> {
                            if (appLockMethod == "pin") saveAppLockPin(securityPrefs, appLockPin)
                            else saveAppLockPassword(securityPrefs, appLockPassword)
                            appLockPin = ""; appLockPinConfirm = ""
                            appLockPassword = ""; appLockPasswordConfirm = ""; appLockCurrentCredential = ""
                            appLockSetupError = null
                            onAppLockChange(true)
                            showAppLockSettings = false
                        }
                    }
                }) { Text(appText("Save lock", activeAppLanguage)) }
            },
            dismissButton = {
                Row {
                    if (appLockEnabled) TextButton(onClick = {
                        val existingMethod = securityPrefs.getString(APP_LOCK_METHOD_KEY, "pin") ?: "pin"
                        val valid = if (existingMethod == "password") verifyAppLockPassword(securityPrefs, appLockCurrentCredential) else verifyAppLockPin(securityPrefs, appLockCurrentCredential)
                        if (!valid) {
                            appLockSetupError = appText("Enter your current credential to turn off App Lock.", activeAppLanguage)
                        } else {
                            securityPrefs.edit()
                                .remove(APP_LOCK_PIN_KEY).remove(APP_LOCK_SALT_KEY)
                                .remove(APP_LOCK_PASSWORD_KEY).remove(APP_LOCK_PASSWORD_SALT_KEY)
                                .remove(APP_LOCK_METHOD_KEY)
                                .putBoolean("app_lock_enabled", false).apply()
                            onAppLockChange(false)
                            appLockPin = ""; appLockPinConfirm = ""
                            appLockPassword = ""; appLockPasswordConfirm = ""; appLockCurrentCredential = ""
                            showAppLockSettings = false
                        }
                    }) { Text(appText("Turn off", activeAppLanguage), color = LocalOwlPalette.current.danger) }
                    TextButton(onClick = {
                        showAppLockSettings = false
                        appLockPin = ""; appLockPinConfirm = ""
                        appLockPassword = ""; appLockPasswordConfirm = ""; appLockCurrentCredential = ""
                    }) { Text(appText("Cancel", activeAppLanguage)) }
                }
            }
        )
    }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(color = Color.Transparent, shape = RoundedCornerShape(0.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(appText(appText("Notifications", activeAppLanguage), appLanguage), color = LocalOwlPalette.current.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                @Composable fun NotificationToggle(title: String, detail: String, checked: Boolean, key: String, onChange: (Boolean) -> Unit) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(appText(title, appLanguage), color = LocalOwlPalette.current.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(appText(detail, appLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                        }
                        Switch(checked = checked, onCheckedChange = { next -> onChange(next); notificationPrefs.edit().putBoolean(key, next).apply() })
                    }
                }
                NotificationToggle("Message alerts", "Private chat notifications", messageAlerts, "messages") { messageAlerts = it }
                NotificationToggle("Group alerts", "Group conversation notifications", groupAlerts, "groups") { groupAlerts = it }
                NotificationToggle("Call alerts", "Incoming audio and video call alerts", callAlerts, "calls") { callAlerts = it }
                Divider(color = LocalOwlPalette.current.line)
                NotificationToggle("Message previews", "Show message text in notifications", notificationPreviews, "previews") { notificationPreviews = it }
                NotificationToggle("Vibration", "Vibrate for supported alerts", notificationVibration, "vibration") { notificationVibration = it }
                NotificationToggle("Notification sound", "For message notifications only", notificationSound, "sound") { notificationSound = it }
                Text(appText("Alert sound", activeAppLanguage), color = LocalOwlPalette.current.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(HangOwlerNotifications.SOUND_OWL to "Owl hoot", HangOwlerNotifications.SOUND_SYSTEM to "System default").forEach { (value, label) ->
                        FilterChip(
                            selected = soundChoice == value,
                            enabled = notificationSound,
                            onClick = {
                                soundChoice = value
                                notificationPrefs.edit().putString("sound_choice", value).apply()
                            },
                            label = { Text(appText(label, activeAppLanguage), maxLines = 1, fontSize = 12.sp) },
                            modifier = Modifier.weight(1f),
                            shape = CircleShape
                        )
                    }
                }
                Text(appText("For message notifications only", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                Divider(color = LocalOwlPalette.current.line)
                Text(appText("Call ringtone", activeAppLanguage), color = LocalOwlPalette.current.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        HangOwlerNotifications.SOUND_OWL to "Owl hoot",
                        HangOwlerNotifications.SOUND_SYSTEM to "System default",
                        HangOwlerNotifications.SOUND_MUTE to "Mute"
                    ).forEach { (value, label) ->
                        FilterChip(
                            selected = callSoundChoice == value,
                            enabled = callAlerts,
                            onClick = {
                                callSoundChoice = value
                                notificationPrefs.edit().putString("call_sound_choice", callSoundChoice).apply()
                            },
                            label = { Text(appText(label, activeAppLanguage), maxLines = 1, fontSize = 12.sp) },
                            modifier = Modifier.weight(1f),
                            shape = CircleShape
                        )
                    }
                }
            }
        }
        Surface(color = Color.Transparent, shape = RoundedCornerShape(0.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(appText("In-chat sound", activeAppLanguage), color = LocalOwlPalette.current.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(appText("Play a sound for incoming chat messages", activeAppLanguage), color = LocalOwlPalette.current.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(appText("Only plays while a conversation is open.", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                    }
                    Switch(checked = inChatSoundEnabled, onCheckedChange = { enabled ->
                        inChatSoundEnabled = enabled
                        notificationPrefs.edit().putBoolean("in_chat_sound", enabled).apply()
                    })
                }
                OutlinedButton(onClick = { HangOwlerNotifications.playSoundPreview(settingsContext, soundChoice) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(appText("Sound preview", activeAppLanguage))
                }
            }
        }
        Surface(color = Color.Transparent, shape = RoundedCornerShape(0.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(appText(appText("Appearance", activeAppLanguage), appLanguage), color = LocalOwlPalette.current.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppearanceMode.entries.forEach { mode ->
                        FilterChip(
                            selected = appearanceMode == mode,
                            onClick = { onAppearanceChange(mode) },
                            label = { Text(appText(mode.key, activeAppLanguage), maxLines = 1, fontSize = 11.sp) },
                            modifier = Modifier.weight(1f),
                            shape = CircleShape
                        )
                    }
                }
                Text(appText(appText("System default follows your device appearance setting.", activeAppLanguage), appLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
            }
        }
        Surface(color = Color.Transparent, shape = RoundedCornerShape(0.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(appText(appText("Language", activeAppLanguage), appLanguage), color = LocalOwlPalette.current.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Box {
                    OutlinedButton(onClick = { languageMenuOpen = true }, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                        Text(appLanguage.nativeName, modifier = Modifier.weight(1f))
                        Text(appText("⌄", activeAppLanguage), color = LocalOwlPalette.current.primary)
                    }
                    DropdownMenu(expanded = languageMenuOpen, onDismissRequest = { languageMenuOpen = false }, shape = RoundedCornerShape(20.dp), containerColor = LocalOwlPalette.current.surface) {
                        AppLanguage.entries.forEach { option ->
                            DropdownMenuItem(text = { Text(option.nativeName) }, onClick = { onLanguageChange(option); languageMenuOpen = false }, trailingIcon = { if (option == appLanguage) Text(appText("✓", activeAppLanguage), color = LocalOwlPalette.current.primary) })
                        }
                    }
                }
            }
        }
        Surface(color = Color.Transparent, shape = RoundedCornerShape(0.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(appText(appText("Privacy", activeAppLanguage), appLanguage), color = LocalOwlPalette.current.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(appText(appText("Control the activity information other people can see.", activeAppLanguage), appLanguage), color = LocalOwlPalette.current.muted, fontSize = 13.sp)
                when {
                    privacyLoading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = LocalOwlPalette.current.primary, strokeWidth = 2.dp)
                        Text(appText("Loading privacy settings…", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                    }
                    error != null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(error.orEmpty(), color = LocalOwlPalette.current.danger, fontSize = 12.sp)
                        TextButton(onClick = loadPrivacy) { Text(appText("Try again", activeAppLanguage), color = LocalOwlPalette.current.primary) }
                    }
                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(appText("Show last seen", activeAppLanguage), color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold)
                            Text(if (lastSeenVisible) appText("Visible to everyone", activeAppLanguage) else appText("Hidden from everyone", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                        }
                        Switch(checked = lastSeenVisible, enabled = !busy, onCheckedChange = { next ->
                            scope.launch {
                                busy = true
                                error = null
                                info = null
                                val saved = api.setLastSeenVisibility(next)
                                if (saved.isSuccess) {
                                    lastSeenVisible = next
                                    info = appText("Privacy setting saved.", activeAppLanguage)
                                } else {
                                    error = localizedApiError(saved, activeAppLanguage).ifBlank { appText("Your privacy setting couldn't be saved.", activeAppLanguage) }
                                }
                                busy = false
                            }
                        })
                    }
                }
                if (busy) Text(appText("Saving…", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                info?.let { Text(it, color = OwlGreen, fontSize = 12.sp) }
                if (error != null && !privacyLoading) Text(error.orEmpty(), color = LocalOwlPalette.current.danger, fontSize = 12.sp)
            }
        }
        Surface(color = Color.Transparent, shape = RoundedCornerShape(0.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(appText(appText("Blocked users", activeAppLanguage), appLanguage), color = LocalOwlPalette.current.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                val blocked = blocksResult?.json?.optJSONArray("blocks")
                when {
                    blockLoading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = LocalOwlPalette.current.primary, strokeWidth = 2.dp)
                        Text(appText("Loading blocked users…", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                    }
                    blocksResult?.isSuccess != true -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(blockError ?: appText("Blocked users couldn't load.", activeAppLanguage), color = LocalOwlPalette.current.danger, fontSize = 12.sp)
                        TextButton(onClick = loadBlockedUsers) { Text(appText("Try again", activeAppLanguage), color = LocalOwlPalette.current.primary) }
                    }
                    blocked == null || blocked.length() == 0 -> Text(appText("You haven't blocked anyone.", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 13.sp)
                    else -> {
                        for (index in 0 until blocked.length()) {
                            val person = blocked.optJSONObject(index) ?: continue
                            val personId = person.optString("userId")
                            val personName = person.optString("displayName").ifBlank { person.optString("username", "HangOwler user") }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(personName, color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                    person.optString("username").takeIf { it.isNotBlank() }?.let {
                                        Text("@$it", color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                                    }
                                }
                                TextButton(
                                    enabled = !busy && personId.isNotBlank(),
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            blockError = null
                                            try {
                                                val removed = api.unblockUser(personId)
                                                if (removed.isSuccess) loadBlockedUsers()
                                                else blockError = localizedApiError(removed, activeAppLanguage).ifBlank { appText("This user couldn't be unblocked.", activeAppLanguage) }
                                            } catch (cancelled: CancellationException) {
                                                throw cancelled
                                            } catch (failure: Exception) {
                                                blockError = localizedExceptionError(failure, activeAppLanguage)
                                                    ?: appText("Check your connection and try again.", activeAppLanguage)
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    }
                                ) { Text(appText("Unblock", activeAppLanguage), color = LocalOwlPalette.current.primary) }
                            }
                        }
                    }
                }
                if (busy) Text(appText("Updating…", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                blockError?.let { Text(it, color = LocalOwlPalette.current.danger, fontSize = 12.sp) }
            }
        }
        Surface(color = Color.Transparent, shape = RoundedCornerShape(0.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(appText("Device", activeAppLanguage), color = LocalOwlPalette.current.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        appText("Review devices signed in to your HangOwler account.", activeAppLanguage),
                        modifier = Modifier.weight(1f),
                        color = LocalOwlPalette.current.muted,
                        fontSize = 12.sp
                    )
                    TextButton(
                        enabled = !deviceSessionsLoading && !deviceActionBusy,
                        onClick = loadDeviceSessions
                    ) { Text(appText("Refresh", activeAppLanguage), color = LocalOwlPalette.current.primary, fontSize = 12.sp) }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth().clickable { showAppLockSettings = true },
                    color = LocalOwlPalette.current.surfaceAlt,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = LocalOwlPalette.current.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(appText("App lock", activeAppLanguage), color = LocalOwlPalette.current.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(if (appLockEnabled) appText("On · HangOwler is protected", activeAppLanguage) else appText("Off · Set up your app security", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = LocalOwlPalette.current.muted)
                    }
                }
                Divider(color = LocalOwlPalette.current.line)
                val sessions = deviceSessionsResult?.json?.optJSONArray("sessions")
                val currentSessionId = deviceSessionsResult?.json?.optString("currentSessionId").orEmpty()
                val otherSessionCount = if (sessions == null) 0 else (0 until sessions.length()).count { sessions.optJSONObject(it)?.optString("id") != currentSessionId }
                if (otherSessionCount > 0) {
                    TextButton(enabled = !deviceActionBusy, onClick = { revokeOtherSessionsDialog = true }) {
                        Text(appText("Sign out other devices", activeAppLanguage), color = LocalOwlPalette.current.danger, fontSize = 12.sp)
                    }
                }
                when {
                    deviceSessionsLoading -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = LocalOwlPalette.current.primary, strokeWidth = 2.dp)
                        Text(appText("Loading devices…", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                    }
                    deviceSessionsResult?.isSuccess != true -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(deviceSessionsError ?: appText("Device sessions couldn't load.", activeAppLanguage), color = LocalOwlPalette.current.danger, fontSize = 12.sp)
                        TextButton(onClick = loadDeviceSessions) { Text(appText("Try again", activeAppLanguage), color = LocalOwlPalette.current.primary) }
                    }
                    sessions == null || sessions.length() == 0 -> Text(appText("No active device sessions were found. Sign in again on this device to register it.", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                    else -> {
                        for (index in 0 until sessions.length()) {
                            val session = sessions.optJSONObject(index) ?: continue
                            val sessionId = session.optString("id")
                            val isCurrent = sessionId == currentSessionId
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(session.optString("deviceName", "Unknown device"), color = LocalOwlPalette.current.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                        if (isCurrent) Surface(color = LocalOwlPalette.current.lilac, shape = CircleShape) {
                                            Text(appText("This device", activeAppLanguage), modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp), color = LocalOwlPalette.current.deepPurple, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Text(appText(session.optString("platform", "Device"), activeAppLanguage) + " · " + session.optString("lastSeenAt").replace("T", " ").take(16), color = LocalOwlPalette.current.muted, fontSize = 10.sp)
                                }
                                if (!isCurrent) TextButton(enabled = !deviceActionBusy, onClick = {
                                    scope.launch {
                                        deviceActionBusy = true
                                        deviceSessionsError = null
                                        try {
                                            val revoked = api.revokeDeviceSession(sessionId)
                                            if (revoked.isSuccess) loadDeviceSessions()
                                            else deviceSessionsError = localizedApiError(revoked, activeAppLanguage).ifBlank { appText("Couldn't sign out this device.", activeAppLanguage) }
                                        } catch (cancelled: CancellationException) {
                                            throw cancelled
                                        } catch (failure: Exception) {
                                            deviceSessionsError = localizedExceptionError(failure, activeAppLanguage) ?: appText("Check your connection and try again.", activeAppLanguage)
                                        } finally {
                                            deviceActionBusy = false
                                        }
                                    }
                                }) { Text(appText("Sign out", activeAppLanguage), color = LocalOwlPalette.current.danger, fontSize = 11.sp) }
                            }
                            if (index < sessions.length() - 1) Divider(color = LocalOwlPalette.current.line)
                        }
                    }
                }
                deviceSessionsError?.takeIf { deviceSessionsResult?.isSuccess == true }?.let { Text(it, color = LocalOwlPalette.current.danger, fontSize = 11.sp) }
            }
        }
        Surface(color = Color.Transparent, shape = RoundedCornerShape(0.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(appText(appText("Account", activeAppLanguage), appLanguage), color = LocalOwlPalette.current.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(appText("Sign out of this device. Your HangOwler account will not be deleted.", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 13.sp)
                OutlinedButton(onClick = {
                    scope.launch {
                        busy = true
                        error = null
                        try {
                            val signedOut = api.logout()
                            if (signedOut.isSuccess) onSignedOut()
                            else error = localizedApiError(signedOut, activeAppLanguage).ifBlank { appText("Sign out failed. Please try again.", activeAppLanguage) }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = localizedExceptionError(failure, activeAppLanguage)
                                ?: appText("Check your connection and try again.", activeAppLanguage)
                        } finally {
                            busy = false
                        }
                    }
                }, enabled = !busy, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) {
                    Text(if (busy) appText(appText("Please wait…", activeAppLanguage), appLanguage) else appText(appText("Sign out", activeAppLanguage), appLanguage), color = LocalOwlPalette.current.primary)
                }
                error?.takeIf { !privacyLoading }?.let { Text(it, color = LocalOwlPalette.current.danger, fontSize = 12.sp) }
            }
        }
        Divider(color = LocalOwlPalette.current.line.copy(alpha = 0.75f), thickness = 0.7.dp)
        Surface(color = Color.Transparent, shape = RoundedCornerShape(0.dp)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(appText(appText("Update Center", activeAppLanguage), appLanguage), color = LocalOwlPalette.current.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            }
                    Surface(color = LocalOwlPalette.current.lilac, shape = CircleShape) {
                        Text("${appText("Version", activeAppLanguage)} $installedVersion", modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = LocalOwlPalette.current.deepPurple, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(appText(updateState, activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                updateRelease?.let { release ->
                    Text(appText("Version %s is available", activeAppLanguage).replace("%s", release.versionName), color = LocalOwlPalette.current.primary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    if (release.releaseNotes.isNotBlank()) Text(release.releaseNotes, color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                }
                if (updateChecking) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(appText("Checking for updates…", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                } else if (updateBusy) {
                    if (updatePhase == "download" && updateProgress > 0) {
                        LinearProgressIndicator(progress = updateProgress / 100f, modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    Text(
                        when {
                            updatePhase == "verify" -> appText("Verifying the update's signature…", activeAppLanguage)
                            updatePhase == "install" -> appText("Opening Android's installer…", activeAppLanguage)
                            updateProgress == 0 -> appText("Preparing secure download…", activeAppLanguage)
                            else -> appText("Downloading: %s%", activeAppLanguage).replace("%s", updateProgress.toString())
                        },
                        color = LocalOwlPalette.current.muted, fontSize = 11.sp
                    )
                }
                updateError?.let { Text(appText(it, activeAppLanguage), color = LocalOwlPalette.current.danger, fontSize = 12.sp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        enabled = !updateBusy && !updateChecking,
                        onClick = { scope.launch { runUpdateCheck() } },
                        modifier = Modifier.weight(1f)
                    ) { Text(appText(if (updateError != null && updateRelease == null) "Retry" else "Check for updates", activeAppLanguage)) }
                    if (updateRelease != null) {
                        Button(
                            enabled = !updateBusy && !updateChecking,
                            onClick = {
                                val release = updateRelease ?: return@Button
                                if (!OrionUpdateEngine.canInstallPackages(settingsContext)) {
                                    OrionUpdateEngine.requestInstallPermission(settingsContext)
                                    updateState = appText("Allow HangOwler to install updates, then tap Install again.", activeAppLanguage)
                                } else {
                                    scope.launch { runUpdateInstall(release) }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text(appText(if (updateError != null && updateRetryable) "Retry" else "Install", activeAppLanguage)) }
                    }
                }
                if (updateRelease != null && !updateBusy && !updateChecking) {
                    TextButton(onClick = {
                        updateRelease?.let { OrionPrefs.snooze(settingsContext, it) }
                        updateSnoozed = true
                    }) {
                        Text(appText(if (updateSnoozed) "Reminder snoozed for 24 hours" else "Remind me later", activeAppLanguage))
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(appText("Wi-Fi only downloads", activeAppLanguage), color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(appText("Avoid mobile-data charges when downloading APK updates.", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                    }
                    Switch(checked = updateWifiOnly, onCheckedChange = {
                        updateWifiOnly = it
                        notificationPrefs.edit().putBoolean("update_wifi_only", it).apply()
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(appText("Automatic update checks", activeAppLanguage), color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text(appText("Look for new versions in the background and notify me.", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                    }
                    Switch(checked = autoCheckUpdates, onCheckedChange = {
                        autoCheckUpdates = it
                        OrionPrefs.setAutoCheck(settingsContext, it)
                    })
                }
            }
        }

    }
}

@Composable
private fun ConversationList(result: ApiResult?, api: HangOwlerApi, openConversation: (String, String) -> Unit, onNewChat: () -> Unit) {
    val list = result?.json?.optJSONArray("conversations")
    val scope = rememberCoroutineScope()
    var preferences by remember { mutableStateOf<Map<String, JSONObject>>(emptyMap()) }
    var preferenceError by remember { mutableStateOf<String?>(null) }
    var preferenceReload by remember { mutableIntStateOf(0) }
    var showArchived by remember { mutableStateOf(false) }
    var favoritesOnly by remember { mutableStateOf(false) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var folderDialogConversation by remember { mutableStateOf<String?>(null) }
    var folderDraft by remember { mutableStateOf("") }
    LaunchedEffect(api, preferenceReload) {
        try {
            val loaded = api.conversationPreferences()
            if (loaded.isSuccess) {
                val prefs = loaded.json?.optJSONArray("prefs")
                preferences = if (prefs == null) emptyMap() else (0 until prefs.length()).mapNotNull { index ->
                    prefs.optJSONObject(index)?.let { it.optString("conversationId") to it }
                }.toMap()
            } else preferenceError = localizedApiError(loaded, activeAppLanguage)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            preferenceError = localizedExceptionError(failure, activeAppLanguage)
                ?: appText("Check your connection and try again.", activeAppLanguage)
        }
    }
    val conversations = remember(result?.raw) {
        if (list == null) emptyList() else (0 until list.length()).mapNotNull { index -> list.optJSONObject(index) }
    }
    val folders = remember(preferences) { preferences.values.mapNotNull { it.optString("folderName").takeUnless { name -> name.isBlank() || name == "null" } }.distinct().sorted() }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    val visible = remember(conversations, query, filter, preferences, showArchived, favoritesOnly, selectedFolder) {
        conversations.filter { item ->
            val id = item.optString("id")
            val pref = preferences[id]
            val isGroup = item.optBoolean("is_group", false)
            val isArchived = pref?.optBoolean("archived") == true
            val matchesType = when (filter) {
                "Private" -> !isGroup
                "Groups" -> isGroup
                else -> true
            }
            val matchesFolder = selectedFolder == null || pref?.optString("folderName") == selectedFolder
            val searchable = listOf(item.optString("title"), item.optString("last_message"), item.optString("username")).joinToString(" ").lowercase()
            matchesType && (isArchived == showArchived) && (!favoritesOnly || pref?.optBoolean("isFavorite") == true) &&
                matchesFolder && (query.isBlank() || searchable.contains(query.trim().lowercase()))
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        preferenceError?.let { message ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(message, color = LocalOwlPalette.current.danger, fontSize = 12.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { preferenceReload++ }) {
                    Text(appText("Retry", activeAppLanguage), color = LocalOwlPalette.current.primary, fontSize = 12.sp)
                }
            }
        }
        OutlinedTextField(
            value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = appText("Search chats", activeAppLanguage), tint = LocalOwlPalette.current.muted) },
            placeholder = { Text(appText("Search chats", activeAppLanguage), fontSize = 13.sp) },
            trailingIcon = { if (query.isNotBlank()) TextButton(onClick = { query = "" }) { Text(appText("Clear", activeAppLanguage), fontSize = 11.sp) } },
            shape = RoundedCornerShape(18.dp)
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            (if (showArchived) listOf("Archived") else listOf("All", "Private", "Groups", "Favorites")).forEach { option ->
                FilterChip(selected = if (option == "Favorites") favoritesOnly else filter == option,
                    onClick = { if (option == "Favorites") favoritesOnly = !favoritesOnly else { filter = option; if (option != "Archived") favoritesOnly = false } },
                    label = { Text(appText(option, activeAppLanguage), fontSize = 12.sp) }, shape = CircleShape)
            }
        }
        if (!showArchived && folders.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = selectedFolder == null, onClick = { selectedFolder = null }, label = { Text(appText("All folders", activeAppLanguage), fontSize = 11.sp) }, shape = CircleShape)
                folders.forEach { folder ->
                    FilterChip(selected = selectedFolder == folder, onClick = { selectedFolder = if (selectedFolder == folder) null else folder },
                        label = { Text(folder, fontSize = 11.sp) }, shape = CircleShape)
                }
            }
        }
        if (conversations.isNotEmpty()) {
            // Always visible (even when every chat is archived or the archive is empty) so a
            // chat that was archived can always be reached and unarchived.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(appText(if (showArchived) "ARCHIVED" else if (favoritesOnly) "FAVORITES" else selectedFolder ?: "RECENT", activeAppLanguage),
                    color = LocalOwlPalette.current.muted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp,
                    modifier = Modifier.weight(1f).padding(start = 4.dp, bottom = 3.dp))
                TextButton(onClick = { showArchived = !showArchived; filter = "All"; favoritesOnly = false; selectedFolder = null }) {
                    Text(appText(if (showArchived) "Back to chats" else "Archived", activeAppLanguage), color = LocalOwlPalette.current.primary, fontSize = 11.sp)
                }
            }
        }
        when {
            conversations.isEmpty() -> Column(
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                EmptyPanel(
                    appText("It’s quiet in here", activeAppLanguage),
                    appText("Your conversations will show up here. Find someone in Contacts to start a chat.", activeAppLanguage)
                )
                Spacer(Modifier.height(14.dp))
                FilledTonalButton(onClick = onNewChat, shape = CircleShape) {
                    Icon(Icons.Filled.PersonAdd, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(appText("Find people", activeAppLanguage), fontWeight = FontWeight.SemiBold)
                }
            }
            visible.isEmpty() -> Column(
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                EmptyPanel(
                    appText(if (showArchived) "No archived chats" else "No chats match your search", activeAppLanguage),
                    appText(if (showArchived) "Archived conversations will appear here." else "Try another name or switch the chat filter.", activeAppLanguage)
                )
                if (!showArchived) {
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = {
                        query = ""
                        filter = "All"
                        favoritesOnly = false
                        selectedFolder = null
                    }) { Text(appText("Clear filters", activeAppLanguage), color = LocalOwlPalette.current.primary) }
                }
            }
            else -> LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(top = 2.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
                items(visible, key = { it.optString("id") }) { item ->
                    val id = item.optString("id")
                    val pref = preferences[id]
                    val archived = pref?.optBoolean("archived") == true
                    val favorite = pref?.optBoolean("isFavorite") == true
                    val folder = pref?.optString("folderName")?.takeUnless { it.isBlank() || it == "null" }
                    ConversationRow(item, openConversation, archived, favorite, folder,
                        onArchive = {
                            scope.launch {
                                preferenceError = null
                                try {
                                    val saved = api.updateConversationPreferences(id, archived = !archived)
                                    if (saved.isSuccess) preferences = preferences + (id to ((preferences[id] ?: JSONObject()).put("conversationId", id).put("archived", !archived)))
                                    else preferenceError = localizedApiError(saved, activeAppLanguage)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (failure: Exception) {
                                    preferenceError = localizedExceptionError(failure, activeAppLanguage)
                                        ?: appText("Check your connection and try again.", activeAppLanguage)
                                }
                            }
                        },
                        onFavorite = {
                            scope.launch {
                                preferenceError = null
                                try {
                                    val saved = api.updateConversationPreferences(id, isFavorite = !favorite)
                                    if (saved.isSuccess) preferences = preferences + (id to ((preferences[id] ?: JSONObject()).put("conversationId", id).put("isFavorite", !favorite)))
                                    else preferenceError = localizedApiError(saved, activeAppLanguage)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (failure: Exception) {
                                    preferenceError = localizedExceptionError(failure, activeAppLanguage)
                                        ?: appText("Check your connection and try again.", activeAppLanguage)
                                }
                            }
                        },
                        onFolder = { folderDialogConversation = id; folderDraft = folder.orEmpty() },
                        modifier = Modifier.animateItem()
                    )
                }
            }
        }
    }
    if (folderDialogConversation != null) {
        val id = folderDialogConversation!!
        AlertDialog(
            onDismissRequest = { folderDialogConversation = null },
            title = { Text(appText("Chat folder", activeAppLanguage)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = folderDraft, onValueChange = { folderDraft = it.take(32) }, singleLine = true,
                        label = { Text(appText("Folder name", activeAppLanguage)) },
                        placeholder = { Text(appText("e.g. Work, Family", activeAppLanguage)) })
                    if (preferences[id]?.optString("folderName")?.let { it.isNotBlank() && it != "null" } == true) {
                        TextButton(onClick = { folderDraft = "" }) { Text(appText("Remove folder", activeAppLanguage)) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        preferenceError = null
                        val name = folderDraft.trim()
                        try {
                            val saved = api.updateConversationPreferences(id, folderName = name.ifBlank { null }, clearFolder = name.isBlank())
                            if (saved.isSuccess) {
                                val updated = (preferences[id] ?: JSONObject()).put("conversationId", id)
                                if (name.isBlank()) updated.put("folderName", JSONObject.NULL) else updated.put("folderName", name)
                                preferences = preferences + (id to updated)
                                folderDialogConversation = null
                            } else preferenceError = localizedApiError(saved, activeAppLanguage)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            preferenceError = localizedExceptionError(failure, activeAppLanguage)
                                ?: appText("Check your connection and try again.", activeAppLanguage)
                        }
                    }
                }) { Text(appText("Save", activeAppLanguage)) }
            },
            dismissButton = { TextButton(onClick = { folderDialogConversation = null }) { Text(appText("Cancel", activeAppLanguage)) } }
        )
    }
}

@Composable
private fun ConversationRow(
    item: JSONObject,
    openConversation: (String, String) -> Unit,
    archived: Boolean,
    favorite: Boolean,
    folder: String?,
    onArchive: () -> Unit,
    onFavorite: () -> Unit,
    onFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    val title = item.optString("title").ifBlank { "Conversation" }
    val preview = item.optString("last_message").ifBlank { "No messages yet" }
    val isGroup = item.optBoolean("is_group", false)
    val unreadCount = item.optInt("unread_count", 0).coerceAtLeast(0)
    val updatedLabel = remember(item.optString("updated_at"), activeAppLanguage) {
        runCatching {
            val instant = java.time.Instant.parse(item.optString("updated_at"))
            val localDate = instant.atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            val locale = java.util.Locale.forLanguageTag(activeAppLanguage.code)
            if (localDate == java.time.LocalDate.now()) {
                java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT, locale).format(java.util.Date.from(instant))
            } else {
                java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT, locale).format(java.util.Date.from(instant))
            }
        }.getOrDefault("")
    }
    var actionsExpanded by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().clickable { openConversation(item.optString("id"), title) }.padding(horizontal = 4.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(16.dp)).background(LocalOwlPalette.current.lilac), contentAlignment = Alignment.Center) {
                Text(title.take(1).uppercase(), color = LocalOwlPalette.current.primary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, color = LocalOwlPalette.current.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.weight(1f))
                    if (favorite) Text("★", color = LocalOwlPalette.current.primary, fontSize = 12.sp)
                    if (isGroup) Text(appText("GROUP", activeAppLanguage), color = LocalOwlPalette.current.primary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    if (!folder.isNullOrBlank()) Text(folder, color = LocalOwlPalette.current.muted, fontSize = 9.sp, maxLines = 1)
                    if (updatedLabel.isNotBlank()) Text(updatedLabel, color = LocalOwlPalette.current.muted, fontSize = 10.sp)
                    if (unreadCount > 0) {
                        Surface(color = LocalOwlPalette.current.primary, shape = CircleShape) {
                            Text(if (unreadCount > 99) "99+" else unreadCount.toString(),
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Text(preview, color = LocalOwlPalette.current.muted, fontSize = 11.sp, maxLines = 1)
            }
            Box {
                IconButton(onClick = { actionsExpanded = true }, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.MoreVert, contentDescription = appText("More", activeAppLanguage), tint = LocalOwlPalette.current.muted)
                }
                DropdownMenu(expanded = actionsExpanded, onDismissRequest = { actionsExpanded = false }) {
                    DropdownMenuItem(text = { Text(appText("Favorite", activeAppLanguage)) }, onClick = { actionsExpanded = false; onFavorite() })
                    DropdownMenuItem(text = { Text(appText("Folder", activeAppLanguage)) }, onClick = { actionsExpanded = false; onFolder() })
                    DropdownMenuItem(text = { Text(appText(if (archived) "Unarchive" else "Archive", activeAppLanguage)) }, onClick = { actionsExpanded = false; onArchive() })
                }
            }
        }
        Divider(color = LocalOwlPalette.current.line.copy(alpha = 0.75f), thickness = 0.7.dp)
    }
}

@Composable
private fun ProfilePanel(account: ApiResult?, refresh: () -> Unit, loading: Boolean, api: HangOwlerApi) {
    // Profile is a first-class entry point, so handle the same authentication and username
    // gates as Chats and Calls instead of showing a generic "H" error state.
    if (account?.isUnauthorized == true) {
        NativeAuthPanel(api, refresh)
        return
    }
    if (account?.usernameRequired == true) {
        UsernameSetupPanel(api, refresh)
        return
    }
    if (account != null && !account.isSuccess) {
        ErrorPanel(appText("Profile unavailable", activeAppLanguage), localizedApiError(account, activeAppLanguage), refresh)
        return
    }
    val user = account?.json?.optJSONObject("user")
    if (user == null) {
        if (account == null && loading) LoadingPanel(appText("Loading your profile", activeAppLanguage), appText("Fetching your account details…", activeAppLanguage))
        else ErrorPanel(appText("Profile unavailable", activeAppLanguage), appText("Something went wrong. Please try again.", activeAppLanguage), refresh)
        return
    }
    var displayName by remember(user.toString()) { mutableStateOf(user.optString("displayName").ifBlank { user.optString("username").ifBlank { appText("HangOwler member", activeAppLanguage) } }) }
    var bio by remember(user.toString()) { mutableStateOf(user.optString("bio")) }
    var status by remember(user.toString()) { mutableStateOf(user.optString("status", "Online").ifBlank { "Online" }) }
    var profileVisibility by remember(user.toString()) {
        mutableStateOf(user.optString("profileVisibility", "public").ifBlank { "public" })
    }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val statuses = listOf("Online", "Busy", "Idle")
    val statusColor = when (status.lowercase()) {
        "busy" -> Color(0xFFD94F52)
        "idle" -> Color(0xFF92909B)
        else -> OwlGreen
    }

    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(LocalOwlPalette.current.lilac),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_art),
                    contentDescription = appText("HangOwler profile avatar", activeAppLanguage),
                    modifier = Modifier.fillMaxSize().padding(5.dp),
                    contentScale = ContentScale.Fit
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    displayName.ifBlank { appText("HangOwler member", activeAppLanguage) },
                    color = LocalOwlPalette.current.ink,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text("@${user.optString("username", "username-pending")}", color = LocalOwlPalette.current.muted, fontSize = 13.sp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
                    Text(appText("Your email remains private", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                }
            }
        }
        Surface(color = LocalOwlPalette.current.surface, shape = RoundedCornerShape(24.dp), border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(appText("Your details", activeAppLanguage), color = LocalOwlPalette.current.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                OutlinedTextField(value = displayName, onValueChange = { displayName = it.take(40); notice = null; error = null },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(appText("Display name", activeAppLanguage)) },
                    supportingText = { Text("${displayName.length}/40", color = LocalOwlPalette.current.muted) },
                    shape = RoundedCornerShape(14.dp))
                OutlinedTextField(value = bio, onValueChange = { bio = it.take(160); notice = null; error = null },
                    modifier = Modifier.fillMaxWidth(), label = { Text(appText("About you", activeAppLanguage)) }, minLines = 2, maxLines = 4,
                    supportingText = { Text("${bio.length}/160", color = LocalOwlPalette.current.muted) },
                    shape = RoundedCornerShape(14.dp))
                Text(appText("Profile visibility", activeAppLanguage), color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("public", "private").forEach { visibility ->
                        FilterChip(
                            selected = profileVisibility == visibility,
                            onClick = { profileVisibility = visibility; notice = null; error = null },
                            label = { Text(appText(if (visibility == "public") "Public" else "Private", activeAppLanguage), fontSize = 12.sp) },
                            modifier = Modifier.weight(1f),
                            shape = CircleShape
                        )
                    }
                }
                Text(appText("Presence", activeAppLanguage), color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                    statuses.forEach { option ->
                        val selected = status.equals(option, ignoreCase = true)
                        val color = when (option) {
                            "Busy" -> Color(0xFFD94F52)
                            "Idle" -> Color(0xFF92909B)
                            else -> OwlGreen
                        }
                        Surface(
                            onClick = { status = option; notice = null; error = null },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).animateContentSize(),
                            color = if (selected) color.copy(alpha = 0.12f) else LocalOwlPalette.current.canvas,
                            shape = CircleShape,
                            border = androidx.compose.foundation.BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) color else LocalOwlPalette.current.line)
                        ) {
                            Row(Modifier.padding(horizontal = 6.dp, vertical = 12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(color))
                                Spacer(Modifier.width(5.dp))
                                Text(appText(option, activeAppLanguage), color = if (selected) color else LocalOwlPalette.current.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                Button(onClick = {
                    scope.launch {
                        saving = true; error = null; notice = null
                        try {
                            val saved = api.updateProfile(displayName.trim(), bio.trim(), profileVisibility, status)
                            if (saved.isSuccess) {
                                notice = appText("Profile saved.", activeAppLanguage)
                                refresh()
                            } else error = localizedApiError(saved, activeAppLanguage)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            error = localizedExceptionError(failure, activeAppLanguage)
                                ?: appText("Check your connection and try again.", activeAppLanguage)
                        } finally {
                            saving = false
                        }
                    }
                }, enabled = !saving && displayName.trim().isNotEmpty() && displayName.trim().length <= 40,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = CircleShape) {
                    Text(if (saving) appText("Saving…", activeAppLanguage) else appText("Save changes", activeAppLanguage), fontWeight = FontWeight.SemiBold)
                }
                error?.let { Text(it, color = LocalOwlPalette.current.danger, fontSize = 12.sp) }
                notice?.let { Text(it, color = OwlGreen, fontSize = 12.sp) }
            }
        }
        TextButton(onClick = refresh, enabled = !loading, modifier = Modifier.align(Alignment.End)) {
            Text(if (loading) appText("Refreshing…", activeAppLanguage) else appText("Refresh profile", activeAppLanguage), color = LocalOwlPalette.current.primary)
        }
    }
}

@Composable
private fun UsernameSetupPanel(api: HangOwlerApi, refresh: () -> Unit) {
    var username by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(color = LocalOwlPalette.current.deepPurple, shape = RoundedCornerShape(26.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    Modifier.size(52.dp).clip(RoundedCornerShape(18.dp)).background(Color.White.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("@", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.ExtraBold)
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(appText("Choose your username", activeAppLanguage), color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Surface(
            color = LocalOwlPalette.current.surface,
            shape = RoundedCornerShape(26.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line)
        ) {
            Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Text(
                    appText("Your username is required before you can use HangOwler. Use 3–24 letters, numbers or underscores. Your email stays private.",
                        activeAppLanguage),
                    color = LocalOwlPalette.current.muted, fontSize = 13.sp, lineHeight = 19.sp
                )
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it.trim().removePrefix("@").take(24); error = null },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(appText("Your username", activeAppLanguage)) },
                    leadingIcon = { Text("@", color = LocalOwlPalette.current.primary, fontWeight = FontWeight.Bold) },
                    supportingText = {
                        Text(
                            appText("3–24 letters, numbers or underscores", activeAppLanguage),
                            color = LocalOwlPalette.current.muted
                        )
                    },
                    shape = RoundedCornerShape(17.dp)
                )
                error?.let { Text(it, color = LocalOwlPalette.current.danger, fontSize = 12.sp) }
                Button(
                    onClick = {
                        scope.launch {
                            saving = true
                            error = null
                            try {
                                val result = api.setUsername(username.trim())
                                if (result.isSuccess) refresh()
                                else error = localizedApiError(result, activeAppLanguage).ifBlank {
                                    appText("That username couldn't be saved. Try another one.", activeAppLanguage)
                                }
                            } catch (failure: Exception) {
                                error = localizedExceptionError(failure, activeAppLanguage)
                                    ?: appText("Username setup failed. Check your connection and try again.", activeAppLanguage)
                            } finally { saving = false }
                        }
                    },
                    enabled = !saving && username.matches(Regex("^[A-Za-z0-9_]{3,24}$")),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Text(if (saving) appText("Saving…", activeAppLanguage) else appText("Continue", activeAppLanguage))
                }
            }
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
            Text(appText("Try again", activeAppLanguage), color = LocalOwlPalette.current.primary)
        }
    }
}

@Composable
private fun StatePanel(title: String, body: String, loading: Boolean = false, error: Boolean = false) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
        color = LocalOwlPalette.current.surface,
        shape = RoundedCornerShape(24.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line)
    ) {
        Column(Modifier.fillMaxWidth().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(58.dp).clip(RoundedCornerShape(19.dp))
                    .background(if (error) LocalOwlPalette.current.danger.copy(alpha = 0.10f) else LocalOwlPalette.current.lilac),
                contentAlignment = Alignment.Center
            ) {
                when {
                    loading -> CircularProgressIndicator(
                        modifier = Modifier.size(25.dp),
                        strokeWidth = 2.5.dp,
                        color = LocalOwlPalette.current.primary
                    )
                    error -> {
                        val errorColor = LocalOwlPalette.current.danger
                        Canvas(Modifier.size(28.dp)) {
                            val centerX = size.width / 2f
                            drawLine(
                                color = errorColor,
                                start = Offset(centerX, size.height * 0.20f),
                                end = Offset(centerX, size.height * 0.62f),
                                strokeWidth = 3.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            drawCircle(
                                color = errorColor,
                                radius = 2.dp.toPx(),
                                center = Offset(centerX, size.height * 0.82f)
                            )
                        }
                    }
                    else -> Image(
                        painter = painterResource(id = R.drawable.ic_launcher_art),
                        contentDescription = appText("HangOwler owl", activeAppLanguage),
                        modifier = Modifier.fillMaxSize().padding(4.dp),
                        contentScale = ContentScale.Fit
                    )
                }
            }
            Spacer(Modifier.height(15.dp))
            Text(
                title,
                color = LocalOwlPalette.current.ink,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Spacer(Modifier.height(7.dp))
            Text(
                body,
                color = LocalOwlPalette.current.muted,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}


@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ConversationDetail(
    conversationId: String,
    title: String,
    currentUserId: String,
    api: HangOwlerApi,
    callEngine: NativeCallEngine,
    onBack: () -> Unit
) {
    var isGroup by remember(conversationId) { mutableStateOf(false) }
    var peerPresence by remember(conversationId) { mutableStateOf<ApiResult?>(null) }
    var groupMembersResult by remember { mutableStateOf<ApiResult?>(null) }
    var showGroupMembers by remember { mutableStateOf(false) }
    var groupInviteUsername by remember { mutableStateOf("") }
    var invitingGroupMember by remember { mutableStateOf(false) }
    var showGroupReport by remember { mutableStateOf(false) }
    var groupReportReason by remember { mutableStateOf("") }
    var result by remember(conversationId) { mutableStateOf<ApiResult?>(null) }
    var messageSearch by remember(conversationId) { mutableStateOf("") }
    var showPinnedOnly by remember(conversationId) { mutableStateOf(false) }
    val context = LocalContext.current
    val draftPreferences = remember(context) {
        context.getSharedPreferences("hangowler_message_drafts", android.content.Context.MODE_PRIVATE)
    }
    var draft by remember(conversationId) {
        mutableStateOf(draftPreferences.getString(conversationId, "").orEmpty())
    }
    var sending by remember { mutableStateOf(false) }
    var sendError by remember { mutableStateOf<String?>(null) }
    var attachmentName by remember(conversationId) {
        mutableStateOf(draftPreferences.getString("attachment_upload_name_$conversationId", null))
    }
    var attachmentDataUrl by remember { mutableStateOf<String?>(null) }
    var attachmentUri by remember(conversationId) {
        mutableStateOf(draftPreferences.getString("attachment_upload_uri_$conversationId", null)?.let { Uri.parse(it) })
    }
    var attachmentProgress by remember { mutableFloatStateOf(0f) }
    var pendingAttachmentSave by remember { mutableStateOf<Pair<String, String>?>(null) }
    var recordingVoice by remember { mutableStateOf(false) }
    var voiceRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var voiceRecordingFile by remember { mutableStateOf<File?>(null) }
    var playingVoiceId by remember { mutableStateOf<String?>(null) }
    var voicePlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var replyToMessageId by remember { mutableStateOf<String?>(null) }
    var replyToText by remember { mutableStateOf<String?>(null) }
    var selectedMessage by remember { mutableStateOf<JSONObject?>(null) }
    var showForwardDialog by remember { mutableStateOf(false) }
    var showScheduleDialog by remember { mutableStateOf(false) }
    var scheduleAtDraft by remember { mutableStateOf(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(System.currentTimeMillis() + 5 * 60 * 1000))) }
    var schedulingMessage by remember { mutableStateOf(false) }
    var scheduleError by remember { mutableStateOf<String?>(null) }
    var showScheduledList by remember { mutableStateOf(false) }
    var scheduledRows by remember { mutableStateOf<org.json.JSONArray?>(null) }
    var showPollDialog by remember { mutableStateOf(false) }
    var showCreatePollDialog by remember { mutableStateOf(false) }
    var pollRows by remember { mutableStateOf<org.json.JSONArray?>(null) }
    var pollQuestion by remember { mutableStateOf("") }
    var pollOptions by remember { mutableStateOf(listOf("", "")) }
    var pollIsQuiz by remember { mutableStateOf(false) }
    var pollCorrectIndex by remember { mutableIntStateOf(0) }
    var pollExplanation by remember { mutableStateOf("") }
    var pollBusy by remember { mutableStateOf(false) }
    var pollError by remember { mutableStateOf<String?>(null) }
    var forwardTargets by remember { mutableStateOf<org.json.JSONArray?>(null) }
    var forwardingMessage by remember { mutableStateOf(false) }
    var forwardError by remember { mutableStateOf<String?>(null) }
    var messageMenuExpanded by remember { mutableStateOf(false) }
    var editingMessageId by remember { mutableStateOf<String?>(null) }
    var editText by remember { mutableStateOf("") }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDisappearingDialog by remember { mutableStateOf(false) }
    var disappearingSeconds by remember(conversationId) { mutableIntStateOf(-1) }
    var showLocationDialog by remember { mutableStateOf(false) }
    var locationRequests by remember { mutableStateOf<org.json.JSONArray?>(null) }
    var sharedLocations by remember { mutableStateOf<org.json.JSONArray?>(null) }
    var locationMessage by remember { mutableStateOf<String?>(null) }
    var locationBusy by remember { mutableStateOf(false) }
    var conversationMenuExpanded by remember { mutableStateOf(false) }
    var conversationMenuSection by remember { mutableStateOf(false) }
    var emojiMenuExpanded by remember { mutableStateOf(false) }
    var stickerMenuExpanded by remember { mutableStateOf(false) }
    var composerMenuExpanded by remember { mutableStateOf(false) }
    var attachmentMenuExpanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val chatCallState by callEngine.state.collectAsState()
    var pendingChatCallVideo by remember { mutableStateOf(false) }
    var pendingChatCallTarget by remember { mutableStateOf<JSONObject?>(null) }
    val chatCallPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val audioGranted = grants[Manifest.permission.RECORD_AUDIO] == true
        val cameraGranted = !pendingChatCallVideo || grants[Manifest.permission.CAMERA] == true
        val target = pendingChatCallTarget
        if (audioGranted && cameraGranted && target != null) {
            callEngine.startCall(conversationId, target.optString("peer_id"), title, pendingChatCallVideo)
        } else if (!audioGranted || !cameraGranted) {
            sendError = appText("Call permission was declined. Allow microphone and camera for video calls in Android settings to call.", activeAppLanguage)
        }
        pendingChatCallTarget = null
    }
    val startChatCall: (Boolean) -> Unit = { video ->
        if (chatCallState.phase !in listOf(NativeCallPhase.IDLE, NativeCallPhase.ENDED, NativeCallPhase.FAILED)) {
            sendError = appText("A call is already in progress.", activeAppLanguage)
        } else {
            scope.launch {
                val conversations = api.conversations()
                val rows = conversations.json?.optJSONArray("conversations")
                val target = if (conversations.isSuccess) (0 until (rows?.length() ?: 0))
                    .mapNotNull { rows?.optJSONObject(it) }
                    .firstOrNull { it.optString("id") == conversationId && it.optBoolean("is_group", false).not() } else null
                if (target == null || target.optString("peer_id").isBlank()) {
                    sendError = if (conversations.isSuccess) appText("Audio and video calls are available in private chats only.", activeAppLanguage)
                        else localizedApiError(conversations, activeAppLanguage)
                } else {
                    pendingChatCallVideo = video
                    pendingChatCallTarget = target
                    callEngine.prepareOutgoing(video)
                    val permissions = if (video) arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                        else arrayOf(Manifest.permission.RECORD_AUDIO)
                    chatCallPermissions.launch(permissions)
                }
            }
        }
    }
    val launchConversationAction: (suspend () -> Unit) -> Unit = { action ->
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                sendError = localizedExceptionError(failure, activeAppLanguage)
                    ?: appText("Check your connection and try again.", activeAppLanguage)
            }
        }
    }
    var myLocationExpiresAt by remember(conversationId) {
        mutableLongStateOf(
            context.getSharedPreferences("hangowler_location_shares", android.content.Context.MODE_PRIVATE)
                .getLong(conversationId, 0L)
        )
    }
    val refreshLocations: () -> Unit = {
        scope.launch {
            if (myLocationExpiresAt in 1 until System.currentTimeMillis()) {
                myLocationExpiresAt = 0L
                context.getSharedPreferences("hangowler_location_shares", android.content.Context.MODE_PRIVATE)
                    .edit().remove(conversationId).apply()
            }
            locationBusy = true
            locationMessage = null
            try {
                val pending = api.pendingLocationRequests(conversationId)
                val shared = api.sharedLocations(conversationId)
                if (pending.isSuccess) locationRequests = pending.json?.optJSONArray("requests") ?: org.json.JSONArray()
                if (shared.isSuccess) sharedLocations = shared.json?.optJSONArray("locations") ?: org.json.JSONArray()
                if (!pending.isSuccess) locationMessage = localizedApiError(pending, activeAppLanguage)
                else if (!shared.isSuccess) locationMessage = localizedApiError(shared, activeAppLanguage)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                locationMessage = localizedExceptionError(failure, activeAppLanguage)
                    ?: appText("Check your connection and try again.", activeAppLanguage)
            } finally {
                locationBusy = false
            }
        }
    }
    val locationPermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val allowed = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (allowed) {
            scope.launch {
                locationBusy = true
                val current = runCatching {
                    kotlinx.coroutines.withTimeoutOrNull(20_000L) { fetchCurrentLocation(context) }
                }.getOrNull()
                if (current == null) {
                    locationMessage = appText("Could not get a current location. Check that Location is enabled and try again.", activeAppLanguage)
                } else {
                    val sent = api.publishLocation(conversationId, current.latitude, current.longitude, current.accuracy.toDouble(), 60)
                    if (sent.isSuccess) {
                        myLocationExpiresAt = System.currentTimeMillis() + 60L * 60L * 1000L
                        context.getSharedPreferences("hangowler_location_shares", android.content.Context.MODE_PRIVATE)
                            .edit().putLong(conversationId, myLocationExpiresAt).apply()
                    }
                    locationMessage = if (sent.isSuccess) appText("Your location is shared for up to 60 minutes.", activeAppLanguage) else localizedApiError(sent, activeAppLanguage)
                    refreshLocations()
                }
                locationBusy = false
            }
        } else locationMessage = appText("Location permission was declined. No location was shared.", activeAppLanguage)
    }
    val startVoiceRecording: () -> Unit = {
        try {
            val file = File(context.cacheDir, "hangowler-voice-" + System.currentTimeMillis() + ".m4a")
            @Suppress("DEPRECATION")
            val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioEncodingBitRate(64000)
            recorder.setAudioSamplingRate(44100)
            recorder.setOutputFile(file.absolutePath)
            recorder.prepare()
            recorder.start()
            voiceRecorder = recorder
            voiceRecordingFile = file
            recordingVoice = true
            sendError = null
        } catch (cause: Exception) {
            runCatching { voiceRecorder?.reset(); voiceRecorder?.release() }
            voiceRecorder = null
            recordingVoice = false
            sendError = appText("Could not start voice recording. Check microphone permission.", activeAppLanguage)
        }
    }
    val voicePermissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startVoiceRecording()
        else sendError = appText("Microphone permission was declined. No recording was made.", activeAppLanguage)
    }
    val stopVoiceRecording: () -> Unit = {
        val recorder = voiceRecorder
        val file = voiceRecordingFile
        voiceRecorder = null
        recordingVoice = false
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        if (file != null && file.exists()) {
            scope.launch {
                try {
                    val bytes = withContext(Dispatchers.IO) { file.readBytes() }
                    if (bytes.isEmpty() || bytes.size > 1_000_000) {
                        sendError = appText("Voice messages must be shorter than 1 MB. Please record a shorter message.", activeAppLanguage)
                    } else {
                        attachmentName = "Voice message.m4a"
                        attachmentDataUrl = "data:audio/mp4;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
                        draft = ""
                        draftPreferences.edit().remove(conversationId).apply()
                    }
                } catch (cause: Exception) {
                    sendError = appText("Could not prepare this voice message.", activeAppLanguage)
                } finally {
                    file.delete()
                }
            }
        }
    }
    DisposableEffect(conversationId) {
        onDispose {
            runCatching { voiceRecorder?.stop() }
            runCatching { voiceRecorder?.release() }
            runCatching { voicePlayer?.stop() }
            runCatching { voicePlayer?.release() }
            voiceRecordingFile?.delete()
        }
    }
    val attachmentSaveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val pending = pendingAttachmentSave
        pendingAttachmentSave = null
        if (uri != null && pending != null) {
            scope.launch {
                try {
                    val bytes = Base64.decode(pending.second.substringAfter(",", ""), Base64.DEFAULT)
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { output -> output.write(bytes) }
                            ?: throw IllegalStateException("Could not write the selected destination.")
                    }
                } catch (cause: Exception) {
                    sendError = "Could not save this attachment."
                }
            }
        }
    }
    val attachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    sendError = null
                    // WorkManager may run after this screen/process is gone; require the
                    // document provider's persisted read grant instead of silently ignoring failure.
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    val displayName = context.contentResolver.query(
                        uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
                    )?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
                    attachmentName = displayName?.substringAfterLast('/')?.take(180)?.ifBlank { "attachment" } ?: "attachment"
                    attachmentUri = uri
                    draftPreferences.edit()
                        .putString("attachment_upload_uri_$conversationId", uri.toString())
                        .putString("attachment_upload_name_$conversationId", attachmentName)
                        .apply()
                    attachmentDataUrl = null
                    attachmentProgress = 0f
                } catch (error: Exception) {
                    sendError = localizedExceptionError(error, activeAppLanguage)
                }
            }
        }
    }
    // Group membership is needed for group-only conversation actions. Outgoing calls
    // are initiated exclusively from the Calls destination, never from chat detail.
    LaunchedEffect(conversationId) {
        isGroup = false
        runCatching {
            val conversationsResult = api.conversations()
            if (conversationsResult.isSuccess) {
                val list = conversationsResult.json?.optJSONArray("conversations")
                val current = (0 until (list?.length() ?: 0))
                    .mapNotNull { list?.optJSONObject(it) }
                    .firstOrNull { it.optString("id") == conversationId }
                isGroup = current?.optBoolean("is_group", false) == true
            }
        }.onFailure {
            android.util.Log.w("HangOwlerChat", "Unable to determine conversation type.", it)
        }
    }

    LaunchedEffect(conversationId, isGroup) {
        if (isGroup) {
            peerPresence = null
        } else {
            while (true) {
                try {
                    peerPresence = api.conversationPresence(conversationId)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    peerPresence = ApiResult(0, localizedExceptionError(failure, activeAppLanguage)
                        ?: appText("Check your connection and try again.", activeAppLanguage), null)
                }
                kotlinx.coroutines.delay(45_000L)
            }
        }
    }

    val refreshMessages: suspend () -> Unit = {
        try {
            val latest = api.conversationMessages(conversationId)
            if (latest.isSuccess) {
                val changed = result?.raw != latest.raw
                result = latest
                if (changed) api.markConversationRead(conversationId)
            } else if (result == null) {
                result = latest
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (result == null) {
                result = ApiResult(0, localizedExceptionError(failure, activeAppLanguage)
                    ?: appText("Check your connection and try again.", activeAppLanguage), null)
            }
        }
    }
    val loadMessages: () -> Unit = {
        scope.launch { refreshMessages() }
    }
    // Subscribe to the authenticated Durable Object room for immediate incoming messages.
    // Polling remains as a low-frequency fallback if Android suspends or drops the socket.
    DisposableEffect(conversationId, api) {
        val socket = api.connectConversationLive(
            conversationId = conversationId,
            onMessage = { scope.launch { refreshMessages() } },
            onDisconnected = { failure ->
                if (failure != null) android.util.Log.w("HangOwlerChat", "Conversation live connection interrupted.", failure)
            }
        )
        onDispose { socket?.close(1000, "Conversation screen closed") }
    }
    LaunchedEffect(conversationId) {
        while (true) {
            refreshMessages()
            kotlinx.coroutines.delay(15_000L)
        }
    }

    Column(Modifier.fillMaxSize().background(LocalOwlPalette.current.canvas)) {
        Surface(color = LocalOwlPalette.current.surface, shadowElevation = 1.dp) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = appText("Back", activeAppLanguage), tint = LocalOwlPalette.current.ink)
                }
                Box(Modifier.size(38.dp).clip(CircleShape).background(LocalOwlPalette.current.lilac), contentAlignment = Alignment.Center) {
                    Text(title.take(1).uppercase(), color = LocalOwlPalette.current.primary, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1)
                    val presenceData = peerPresence?.json
                    val presenceVisible = peerPresence?.isSuccess == true && presenceData?.optBoolean("visible", false) == true
                    val presenceOnline = presenceVisible && presenceData?.optBoolean("online", false) == true
                    val peerStatus = presenceData?.optString("status").orEmpty()
                    val presenceLabel = when {
                        !presenceVisible -> "HangOwler conversation"
                        !presenceOnline -> "Offline"
                        peerStatus == "Busy" || peerStatus == "Idle" -> peerStatus
                        else -> "Online"
                    }
                    val presenceColor = when {
                        !presenceVisible || !presenceOnline || peerStatus == "Idle" -> LocalOwlPalette.current.muted
                        peerStatus == "Busy" -> LocalOwlPalette.current.danger
                        else -> OwlGreen
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (presenceVisible) Box(Modifier.size(6.dp).clip(CircleShape).background(presenceColor))
                        Text(appText(presenceLabel, activeAppLanguage), color = presenceColor, fontSize = 11.sp)
                    }
                }
                val canStartChatCall = !isGroup && chatCallState.phase in listOf(NativeCallPhase.IDLE, NativeCallPhase.ENDED, NativeCallPhase.FAILED)
                IconButton(
                    onClick = { startChatCall(false) },
                    enabled = canStartChatCall,
                    modifier = Modifier.size(40.dp).clip(CircleShape)
                        .background(if (canStartChatCall) LocalOwlPalette.current.lilac else LocalOwlPalette.current.canvas)
                ) {
                    Icon(Icons.Filled.Call, contentDescription = appText("Start audio call", activeAppLanguage),
                        tint = if (canStartChatCall) LocalOwlPalette.current.primary else LocalOwlPalette.current.muted)
                }
                IconButton(
                    onClick = { startChatCall(true) },
                    enabled = canStartChatCall,
                    modifier = Modifier.size(40.dp).clip(CircleShape)
                        .background(if (canStartChatCall) LocalOwlPalette.current.lilac else LocalOwlPalette.current.canvas)
                ) {
                    Icon(Icons.Filled.VideoCall, contentDescription = appText("Start video call", activeAppLanguage),
                        tint = if (canStartChatCall) LocalOwlPalette.current.primary else LocalOwlPalette.current.muted)
                }
                Box {
                    IconButton(onClick = { conversationMenuSection = false; conversationMenuExpanded = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = appText("Conversation options", activeAppLanguage), tint = LocalOwlPalette.current.ink)
                    }
                    DropdownMenu(
                        expanded = conversationMenuExpanded,
                        onDismissRequest = { conversationMenuExpanded = false; conversationMenuSection = false },
                        shape = RoundedCornerShape(20.dp),
                        containerColor = LocalOwlPalette.current.surface
                    ) {
                        if (!conversationMenuSection) {
                            DropdownMenuItem(
                                text = { Text(appText("More", activeAppLanguage), fontWeight = FontWeight.SemiBold) },
                                onClick = { conversationMenuSection = true }
                            )
                            DropdownMenuItem(
                                text = { Text(appText("Back", activeAppLanguage)) },
                                onClick = { conversationMenuExpanded = false; conversationMenuSection = false; onBack() }
                            )
                        } else {
                            DropdownMenuItem(
                                text = { Text(appText("Back", activeAppLanguage)) },
                                onClick = { conversationMenuSection = false }
                            )
                        DropdownMenuItem(
                            text = { Text(appText("Refresh messages", activeAppLanguage)) },
                            onClick = {
                                conversationMenuExpanded = false
                                loadMessages()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(appText("Mark as read", activeAppLanguage)) },
                            onClick = {
                                conversationMenuExpanded = false
                                launchConversationAction {
                                    val marked = api.markConversationRead(conversationId)
                                    if (!marked.isSuccess) sendError = localizedApiError(marked, activeAppLanguage).ifBlank { appText("Mark as read failed. Try again.", activeAppLanguage) }
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(appText("Clear read status", activeAppLanguage)) },
                            onClick = {
                                conversationMenuExpanded = false
                                launchConversationAction {
                                    val cleared = api.clearConversationRead(conversationId)
                                    if (!cleared.isSuccess) sendError = localizedApiError(cleared, activeAppLanguage).ifBlank { appText("Clear read status failed. Try again.", activeAppLanguage) }
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(appText("Mute for 8 hours", activeAppLanguage)) },
                            onClick = {
                                conversationMenuExpanded = false
                                launchConversationAction {
                                    val until = java.time.Instant.now().plusSeconds(8 * 60 * 60L).toString()
                                    val changed = api.updateConversationPreferences(conversationId, mutedUntil = until)
                                    if (!changed.isSuccess) sendError = localizedApiError(changed, activeAppLanguage)
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(appText("Polls and quizzes", activeAppLanguage)) },
                            onClick = {
                                conversationMenuExpanded = false
                                launchConversationAction {
                                    val loaded = api.conversationPolls(conversationId)
                                    if (loaded.isSuccess) {
                                        pollRows = loaded.json?.optJSONArray("polls") ?: org.json.JSONArray()
                                        showPollDialog = true
                                    } else sendError = localizedApiError(loaded, activeAppLanguage)
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(appText("Scheduled messages", activeAppLanguage)) },
                            onClick = {
                                conversationMenuExpanded = false
                                launchConversationAction {
                                    val pending = api.scheduledMessages(conversationId)
                                    if (pending.isSuccess) {
                                        scheduledRows = pending.json?.optJSONArray("scheduledMessages") ?: org.json.JSONArray()
                                        showScheduledList = true
                                    } else sendError = localizedApiError(pending, activeAppLanguage)
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(appText("Disappearing messages", activeAppLanguage)) },
                            onClick = {
                                conversationMenuExpanded = false
                                launchConversationAction {
                                    val current = api.disappearingMessages(conversationId)
                                    if (current.isSuccess) {
                                        disappearingSeconds = current.json?.optInt("seconds", 0) ?: 0
                                        showDisappearingDialog = true
                                    } else {
                                        sendError = localizedApiError(current, activeAppLanguage)
                                    }
                                }
                            }
                        )
                        if (isGroup) {
                            DropdownMenuItem(
                                text = { Text(appText("Group members", activeAppLanguage)) },
                                onClick = {
                                    conversationMenuExpanded = false
                                    launchConversationAction {
                                        groupMembersResult = api.groupMembers(conversationId)
                                        showGroupMembers = true
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(appText("Report group", activeAppLanguage), color = MaterialTheme.colorScheme.error) },
                                onClick = {
                                    conversationMenuExpanded = false
                                    groupReportReason = ""
                                    showGroupReport = true
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(appText("Location sharing", activeAppLanguage)) },
                            onClick = {
                                conversationMenuExpanded = false
                                showLocationDialog = true
                                locationMessage = null
                                refreshLocations()
                            }
                        )
                        }
                    }
                }
            }
        }

        val messages = result?.json?.optJSONArray("messages")
        val messageRows = remember(result?.raw) {
            if (messages == null) emptyList() else (0 until messages.length()).mapNotNull { messages.optJSONObject(it) }
        }
        val visibleMessages = remember(messageRows, messageSearch, showPinnedOnly) {
            messageRows.filter { message ->
                val text = message.optString("text").ifBlank { message.optString("attachment_name", "Attachment") }
                (!showPinnedOnly || message.optString("pinned_at").isNotBlank()) &&
                    (messageSearch.isBlank() || text.contains(messageSearch.trim(), ignoreCase = true))
            }
        }
        val messageListState = remember(conversationId) { androidx.compose.foundation.lazy.LazyListState() }
        var previousMessageCount by remember(conversationId) { mutableIntStateOf(0) }
        LaunchedEffect(conversationId, messageRows.size, visibleMessages.size) {
            val layout = messageListState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
            val wasAtBottom = lastVisible < 0 || lastVisible >= layout.totalItemsCount - 2
            if (previousMessageCount == 0 || (messageRows.size > previousMessageCount && wasAtBottom)) {
                if (visibleMessages.isNotEmpty()) {
                    messageListState.animateScrollToItem(visibleMessages.lastIndex)
                }
            }
            previousMessageCount = messageRows.size
        }
        when {
            result == null -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = LocalOwlPalette.current.primary)
            }
            result?.isSuccess != true -> Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Text(appText("Messages couldn't load", activeAppLanguage), color = LocalOwlPalette.current.ink, fontWeight = FontWeight.Bold)
                Text(localizedApiError(result, activeAppLanguage) ?: appText("Try again", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 13.sp)
                TextButton(onClick = loadMessages) { Text(appText("Retry", activeAppLanguage), color = LocalOwlPalette.current.primary) }
            }
            messages == null || messages.length() == 0 -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(appText("Say hello and start the conversation", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 13.sp)
            }
            else -> {
                Column(Modifier.weight(1f).fillMaxWidth()) {
                    OutlinedTextField(
                        value = messageSearch,
                        onValueChange = { messageSearch = it },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = appText("Search messages", activeAppLanguage), tint = LocalOwlPalette.current.muted) },
                        placeholder = { Text(appText("Search messages", activeAppLanguage), fontSize = 12.sp) },
                        shape = RoundedCornerShape(16.dp)
                    )
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !showPinnedOnly,
                            onClick = { showPinnedOnly = false },
                            label = { Text(appText("All messages", activeAppLanguage), fontSize = 11.sp) },
                            shape = CircleShape
                        )
                        FilterChip(
                            selected = showPinnedOnly,
                            onClick = { showPinnedOnly = true },
                            label = { Text(appText("Pinned", activeAppLanguage), fontSize = 11.sp) },
                            shape = CircleShape
                        )
                    }
                    if (visibleMessages.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                appText(if (showPinnedOnly) "No pinned messages" else "No messages match your search", activeAppLanguage),
                                color = LocalOwlPalette.current.muted,
                                fontSize = 13.sp
                            )
                        }
                    } else LazyColumn(
                        state = messageListState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                    items(visibleMessages, key = { it.optString("id") }) { message ->
                        val bubbleText = message.optString("text").ifBlank { message.optString("attachment_name", "Attachment") }
                        val mine = currentUserId.isNotBlank() && message.optString("sender_id") == currentUserId
                        Row(Modifier.fillMaxWidth().animateItem(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                            Box {
                                Surface(
                                    color = if (mine) LocalOwlPalette.current.lilac else LocalOwlPalette.current.surface,
                                    shape = RoundedCornerShape(18.dp),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line),
                                    modifier = Modifier.widthIn(max = 300.dp).combinedClickable(
                                        onClick = { },
                                        onLongClick = {
                                            selectedMessage = message
                                            messageMenuExpanded = true
                                        }
                                    )
                                ) {
                                    Column(Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
                                        if (message.optString("reply_to_text").isNotBlank()) {
                                            Text(appText("Replying to: ", activeAppLanguage) + message.optString("reply_to_text").take(90),
                                                color = LocalOwlPalette.current.primary, fontSize = 10.sp, maxLines = 1)
                                        }
                                        val audioData = message.optString("attachment_data_url")
                                        if (audioData.startsWith("data:audio/")) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                IconButton(onClick = {
                                                    val messageId = message.optString("id")
                                                    if (playingVoiceId == messageId) {
                                                        runCatching { voicePlayer?.stop(); voicePlayer?.release() }
                                                        voicePlayer = null
                                                        playingVoiceId = null
                                                    } else {
                                                        scope.launch {
                                                            try {
                                                                runCatching { voicePlayer?.stop(); voicePlayer?.release() }
                                                                val encoded = audioData.substringAfter(",", "")
                                                                val bytes = Base64.decode(encoded, Base64.DEFAULT)
                                                                val audioFile = withContext(Dispatchers.IO) {
                                                                    File(context.cacheDir, "hangowler-play-" + messageId + ".m4a").apply { writeBytes(bytes) }
                                                                }
                                                                voicePlayer = MediaPlayer().apply {
                                                                    setDataSource(audioFile.absolutePath)
                                                                    setOnCompletionListener {
                                                                        playingVoiceId = null
                                                                        runCatching { release() }
                                                                        voicePlayer = null
                                                                        audioFile.delete()
                                                                    }
                                                                    prepare()
                                                                    start()
                                                                }
                                                                playingVoiceId = messageId
                                                            } catch (cause: Exception) {
                                                                playingVoiceId = null
                                                                sendError = appText("Could not play this voice message.", activeAppLanguage)
                                                            }
                                                        }
                                                    }
                                                }) {
                                                    Icon(if (playingVoiceId == message.optString("id")) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                                        contentDescription = appText("Play voice message", activeAppLanguage),
                                                        tint = LocalOwlPalette.current.primary)
                                                }
                                                Column {
                                                    Text(appText("Voice message", activeAppLanguage), color = LocalOwlPalette.current.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                    Text(message.optString("attachment_name"), color = LocalOwlPalette.current.muted, fontSize = 10.sp)
                                                }
                                            }
                                        } else if (audioData.startsWith("data:image/")) {
                                            val previewBitmap = remember(audioData) {
                                                runCatching {
                                                    val bytes = Base64.decode(audioData.substringAfter(",", ""), Base64.DEFAULT)
                                                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                                                }.getOrNull()
                                            }
                                            if (previewBitmap != null) {
                                                Image(bitmap = previewBitmap, contentDescription = message.optString("attachment_name"),
                                                    modifier = Modifier.fillMaxWidth().heightIn(max = 220.dp).clip(RoundedCornerShape(12.dp)),
                                                    contentScale = ContentScale.Fit)
                                                Text(message.optString("attachment_name"), color = LocalOwlPalette.current.muted, fontSize = 10.sp)
                                            } else {
                                                Text(message.optString("attachment_name").ifBlank { "Attachment" }, color = LocalOwlPalette.current.ink, fontSize = 13.sp)
                                            }
                                        } else if (audioData.isNotBlank()) {
                                            val attachmentMime = audioData.substringAfter("data:", "").substringBefore(";")
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Icon(Icons.Filled.AttachFile, contentDescription = null, tint = LocalOwlPalette.current.primary)
                                                Column(Modifier.weight(1f)) {
                                                    Text(message.optString("attachment_name").ifBlank { "Attachment" }, color = LocalOwlPalette.current.ink, fontSize = 12.sp, maxLines = 2)
                                                    Text(attachmentMime, color = LocalOwlPalette.current.muted, fontSize = 9.sp)
                                                }
                                                TextButton(onClick = {
                                                    scope.launch {
                                                        try {
                                                            val bytes = Base64.decode(audioData.substringAfter(",", ""), Base64.DEFAULT)
                                                            val safeName = message.optString("attachment_name").substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_").take(100).ifBlank { "attachment" }
                                                            val file = withContext(Dispatchers.IO) {
                                                                File(context.cacheDir, "shared-" + message.optString("id") + "-" + safeName).apply { writeBytes(bytes) }
                                                            }
                                                            val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                                                            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, attachmentMime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                            context.startActivity(Intent.createChooser(intent, "Open attachment"))
                                                        } catch (cause: Exception) {
                                                            sendError = "Could not open this attachment. Install a compatible app and try again."
                                                        }
                                                    }
                                                }) { Text(appText("Open", activeAppLanguage), color = LocalOwlPalette.current.primary, fontSize = 11.sp) }
                                                TextButton(onClick = {
                                                    val suggestedName = message.optString("attachment_name").substringAfterLast("/").take(100).ifBlank { "attachment" }
                                                    pendingAttachmentSave = suggestedName to audioData
                                                    attachmentSaveLauncher.launch(suggestedName)
                                                }) { Text(appText("Save", activeAppLanguage), color = LocalOwlPalette.current.primary, fontSize = 11.sp) }
                                            }
                                        } else if (message.optString("attachment_id").isNotBlank()) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Icon(Icons.Filled.AttachFile, contentDescription = null, tint = LocalOwlPalette.current.primary)
                                                Column(Modifier.weight(1f)) {
                                                    Text(message.optString("attachment_name").ifBlank { "Attachment" }, color = LocalOwlPalette.current.ink, fontSize = 12.sp, maxLines = 2)
                                                    val cloudMime = message.optString("attachment_mime_type").ifBlank { "File" }
                                                    val cloudSize = message.optLong("attachment_size", 0L)
                                                    Text(if (cloudSize > 0L) "$cloudMime · ${android.text.format.Formatter.formatShortFileSize(context, cloudSize)}" else cloudMime,
                                                        color = LocalOwlPalette.current.muted, fontSize = 9.sp)
                                                }
                                                TextButton(onClick = {
                                                    scope.launch {
                                                        val downloaded = api.downloadCloudAttachment(message.optString("attachment_id"))
                                                        if (downloaded.isSuccess) {
                                                            try {
                                                                val file = File(downloaded.json?.optString("path").orEmpty())
                                                                val uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)
                                                                val mime = downloaded.json?.optString("mimeType").orEmpty().ifBlank { "application/octet-stream" }
                                                                val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                                context.startActivity(Intent.createChooser(intent, "Open attachment"))
                                                            } catch (cause: Exception) {
                                                                sendError = "Downloaded, but no compatible app could open this file."
                                                            }
                                                        } else sendError = localizedApiError(downloaded, activeAppLanguage)
                                                    }
                                                }) { Text(appText("Download", activeAppLanguage), color = LocalOwlPalette.current.primary, fontSize = 11.sp) }
                                            }
                                        } else {
                                            Text(bubbleText, color = LocalOwlPalette.current.ink, fontSize = 14.sp, lineHeight = 20.sp)
                                        }
                                        if (message.optString("edited_at").isNotBlank()) {
                                            Text(appText("Edited", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 9.sp, modifier = Modifier.align(Alignment.End))
                                        }
                                        if (message.optString("pinned_at").isNotBlank()) {
                                            Text(appText("Pinned", activeAppLanguage), color = LocalOwlPalette.current.primary, fontSize = 9.sp, modifier = Modifier.align(Alignment.End))
                                        }
                                        val messageTime = remember(message.optString("created_at"), activeAppLanguage) {
                                            runCatching {
                                                val instant = java.time.Instant.parse(message.optString("created_at"))
                                                java.text.DateFormat.getTimeInstance(
                                                    java.text.DateFormat.SHORT,
                                                    java.util.Locale.forLanguageTag(activeAppLanguage.code)
                                                ).format(java.util.Date.from(instant))
                                            }.getOrDefault("")
                                        }
                                        if (messageTime.isNotBlank() || mine) {
                                            val readByCount = message.optInt("read_by_count", 0).coerceAtLeast(0)
                                            Row(
                                                modifier = Modifier.align(Alignment.End),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                if (messageTime.isNotBlank()) {
                                                    Text(messageTime, color = LocalOwlPalette.current.muted, fontSize = 9.sp)
                                                }
                                                if (mine) {
                                                    Text(
                                                        when {
                                                            isGroup && readByCount > 0 -> "✓✓ $readByCount"
                                                            readByCount > 0 -> "✓✓"
                                                            else -> "✓"
                                                        },
                                                        color = if (readByCount > 0) LocalOwlPalette.current.primary else LocalOwlPalette.current.muted,
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                val reactionRows = remember(message.optString("reactions")) {
                                    runCatching { org.json.JSONArray(message.optString("reactions")) }.getOrNull()
                                }
                                if (reactionRows != null && reactionRows.length() > 0) {
                                    Row(
                                        modifier = Modifier.padding(start = 6.dp, top = 3.dp).widthIn(max = 300.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        for (reactionIndex in 0 until reactionRows.length()) {
                                            val reaction = reactionRows.optJSONObject(reactionIndex) ?: continue
                                            val emoji = reaction.optString("emoji")
                                            val count = reaction.optInt("count")
                                            if (emoji.isNotBlank() && count > 0) {
                                                Surface(
                                                    color = LocalOwlPalette.current.surfaceAlt,
                                                    shape = RoundedCornerShape(50),
                                                    border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line),
                                                    modifier = Modifier.clickable {
                                                        scope.launch {
                                                            val changed = api.reactToMessage(conversationId, message.optString("id"), emoji)
                                                            if (changed.isSuccess) loadMessages()
                                                            else sendError = localizedApiError(changed, activeAppLanguage)
                                                        }
                                                    }
                                                ) {
                                                    Text("$emoji $count", modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp), fontSize = 11.sp, color = LocalOwlPalette.current.ink)
                                                }
                                            }
                                        }
                                    }
                                }
                                DropdownMenu(
                                    expanded = messageMenuExpanded && selectedMessage?.optString("id") == message.optString("id"),
                                    onDismissRequest = { messageMenuExpanded = false; selectedMessage = null },
                                    shape = RoundedCornerShape(20.dp),
                                    containerColor = LocalOwlPalette.current.surface
                                ) {
                                    DropdownMenuItem(
                                        text = { Text(appText("Copy text", activeAppLanguage)) },
                                        onClick = {
                                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText(appText("HangOwler message", activeAppLanguage), bubbleText))
                                            messageMenuExpanded = false
                                            selectedMessage = null
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(appText("Forward", activeAppLanguage)) },
                                        onClick = {
                                            messageMenuExpanded = false
                                            forwardError = null
                                            scope.launch {
                                                val targets = api.conversations()
                                                if (targets.isSuccess) {
                                                    forwardTargets = targets.json?.optJSONArray("conversations") ?: org.json.JSONArray()
                                                    showForwardDialog = true
                                                } else {
                                                    sendError = localizedApiError(targets, activeAppLanguage)
                                                }
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(appText("Share message", activeAppLanguage)) },
                                        onClick = {
                                            val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(android.content.Intent.EXTRA_TEXT, bubbleText)
                                            }
                                            context.startActivity(android.content.Intent.createChooser(shareIntent, appText("Share message", activeAppLanguage)))
                                            messageMenuExpanded = false
                                            selectedMessage = null
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(appText("Reply", activeAppLanguage)) },
                                        onClick = {
                                            replyToMessageId = message.optString("id")
                                            replyToText = bubbleText.take(100)
                                            messageMenuExpanded = false
                                            selectedMessage = null
                                        }
                                    )
                                    listOf("👍", "❤️", "😂", "😮", "😢", "🙏", "🔥", "🎉").forEach { emoji ->
                                        DropdownMenuItem(
                                            text = { Text(emoji) },
                                            onClick = {
                                                messageMenuExpanded = false
                                                scope.launch {
                                                    val changed = api.reactToMessage(conversationId, message.optString("id"), emoji)
                                                    if (changed.isSuccess) loadMessages()
                                                    else sendError = localizedApiError(changed, activeAppLanguage).ifBlank { appText("Message action failed. Try again.", activeAppLanguage) }
                                                }
                                                selectedMessage = null
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(appText("Remove my reaction", activeAppLanguage)) },
                                        onClick = {
                                            messageMenuExpanded = false
                                            scope.launch {
                                                val changed = api.removeMessageReaction(conversationId, message.optString("id"))
                                                if (changed.isSuccess) loadMessages()
                                                else sendError = localizedApiError(changed, activeAppLanguage)
                                                    .ifBlank { appText("Message action failed. Try again.", activeAppLanguage) }
                                            }
                                            selectedMessage = null
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (message.optString("pinned_at").isBlank()) appText("Pin message", activeAppLanguage) else appText("Unpin message", activeAppLanguage)) },
                                        onClick = {
                                            messageMenuExpanded = false
                                            scope.launch {
                                                val changed = api.pinMessage(conversationId, message.optString("id"), message.optString("pinned_at").isBlank())
                                                if (changed.isSuccess) loadMessages() else sendError = localizedApiError(changed, activeAppLanguage)
                                            }
                                            selectedMessage = null
                                        }
                                    )
                                    if (mine) {
                                        DropdownMenuItem(
                                            text = { Text(appText("Edit message", activeAppLanguage)) },
                                            onClick = {
                                                editText = message.optString("text")
                                                editingMessageId = message.optString("id")
                                                showEditDialog = true
                                                messageMenuExpanded = false
                                                selectedMessage = null
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text(appText("Delete message", activeAppLanguage), color = MaterialTheme.colorScheme.error) },
                                            onClick = {
                                                messageMenuExpanded = false
                                                scope.launch {
                                                    val changed = api.deleteMessage(conversationId, message.optString("id"))
                                                    if (changed.isSuccess) loadMessages() else sendError = localizedApiError(changed, activeAppLanguage)
                                                }
                                                selectedMessage = null
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }
                }
            }
        }

        if (sendError != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(appText(sendError!!, activeAppLanguage), color = LocalOwlPalette.current.danger, fontSize = 11.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { sendError = null }) {
                    Text(appText("Dismiss", activeAppLanguage), color = LocalOwlPalette.current.primary, fontSize = 11.sp)
                }
            }
        }
        Surface(color = LocalOwlPalette.current.surface, tonalElevation = 2.dp) {
            Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 10.dp, vertical = 8.dp)) {
                if (replyToMessageId != null) {
                    Row(Modifier.fillMaxWidth().padding(start = 6.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(appText("Replying to", activeAppLanguage), color = LocalOwlPalette.current.primary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Text(replyToText.orEmpty(), color = LocalOwlPalette.current.muted, fontSize = 11.sp, maxLines = 1)
                        }
                        TextButton(onClick = { replyToMessageId = null; replyToText = null }) {
                            Text(appText("Cancel", activeAppLanguage), color = LocalOwlPalette.current.primary, fontSize = 11.sp)
                        }
                    }
                }
                if (recordingVoice) {
                    Row(Modifier.fillMaxWidth().padding(start = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(LocalOwlPalette.current.danger))
                        Spacer(Modifier.width(8.dp))
                        Text(appText("Recording voice message… Tap the microphone to finish.", activeAppLanguage),
                            color = LocalOwlPalette.current.danger, fontSize = 11.sp)
                    }
                }
                if (attachmentName != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.AttachFile, contentDescription = null, tint = LocalOwlPalette.current.primary)
                        Text(attachmentName!!, color = LocalOwlPalette.current.ink, fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            attachmentName = null
                            attachmentDataUrl = null
                            attachmentUri = null
                            attachmentProgress = 0f
                            draftPreferences.edit()
                                .remove("attachment_upload_id_$conversationId")
                                .remove("attachment_upload_uri_$conversationId")
                                .remove("attachment_upload_name_$conversationId")
                                .apply()
                        }) {
                            Text(appText("Remove", activeAppLanguage), color = LocalOwlPalette.current.primary, fontSize = 11.sp)
                        }
                    }
                    if (sending && attachmentUri != null) {
                        Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
                            Text("${appText("Uploading", activeAppLanguage)} ${(attachmentProgress * 100).toInt()}%", color = LocalOwlPalette.current.muted, fontSize = 10.sp)
                            Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)).background(LocalOwlPalette.current.line)) {
                                Box(Modifier.fillMaxWidth(attachmentProgress.coerceIn(0f, 1f)).fillMaxHeight().background(LocalOwlPalette.current.primary))
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        IconButton(onClick = { attachmentMenuExpanded = true }, enabled = !sending) {
                            Icon(Icons.Filled.AttachFile, contentDescription = appText("Attach file", activeAppLanguage), tint = LocalOwlPalette.current.primary)
                        }
                    }
                    if (attachmentMenuExpanded) {
                        ModalBottomSheet(
                            onDismissRequest = { attachmentMenuExpanded = false },
                            containerColor = LocalOwlPalette.current.surface,
                            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                            dragHandle = { BottomSheetDefaults.DragHandle(color = LocalOwlPalette.current.muted) }
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(appText("Add to your message", activeAppLanguage), color = LocalOwlPalette.current.ink,
                                    fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                Text(appText("Choose what you want to share", activeAppLanguage),
                                    color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                                Surface(
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        attachmentMenuExpanded = false
                                        attachmentPicker.launch(arrayOf("image/*", "video/*"))
                                    },
                                    shape = RoundedCornerShape(20.dp), color = LocalOwlPalette.current.surfaceAlt,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line)
                                ) {
                                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp))
                                            .background(LocalOwlPalette.current.lilac), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Filled.Photo, contentDescription = null, tint = LocalOwlPalette.current.primary)
                                        }
                                        Spacer(Modifier.width(13.dp))
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(appText("Photos and videos", activeAppLanguage), color = LocalOwlPalette.current.ink,
                                                fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                            Text(appText("Share images and video clips", activeAppLanguage),
                                                color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                                        }
                                        Icon(Icons.Filled.ArrowBack, contentDescription = null,
                                            modifier = Modifier.graphicsLayer { rotationZ = 180f }, tint = LocalOwlPalette.current.muted)
                                    }
                                }
                                Surface(
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        attachmentMenuExpanded = false
                                        attachmentPicker.launch(arrayOf("*/*"))
                                    },
                                    shape = RoundedCornerShape(20.dp), color = LocalOwlPalette.current.surfaceAlt,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line)
                                ) {
                                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp))
                                            .background(LocalOwlPalette.current.lilac), contentAlignment = Alignment.Center) {
                                            Icon(Icons.Filled.AttachFile, contentDescription = null, tint = LocalOwlPalette.current.primary)
                                        }
                                        Spacer(Modifier.width(13.dp))
                                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(appText("Files and documents", activeAppLanguage), color = LocalOwlPalette.current.ink,
                                                fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                            Text(appText("Choose a document or other file", activeAppLanguage),
                                                color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                                        }
                                        Icon(Icons.Filled.ArrowBack, contentDescription = null,
                                            modifier = Modifier.graphicsLayer { rotationZ = 180f }, tint = LocalOwlPalette.current.muted)
                                    }
                                }
                            }
                        }
                    }
                    IconButton(onClick = {
                        if (recordingVoice) stopVoiceRecording()
                        else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startVoiceRecording()
                        else voicePermissions.launch(Manifest.permission.RECORD_AUDIO)
                    }, enabled = !sending && attachmentDataUrl == null && attachmentUri == null) {
                        Icon(Icons.Filled.Mic, contentDescription = appText(if (recordingVoice) "Stop recording" else "Record voice message", activeAppLanguage),
                            tint = if (recordingVoice) LocalOwlPalette.current.danger else LocalOwlPalette.current.primary)
                    }
                    OutlinedTextField(
                        value = draft,
                        onValueChange = {
                            draft = it
                            draftPreferences.edit().putString(conversationId, it).apply()
                            sendError = null
                        },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(appText("Write a message…", activeAppLanguage), fontSize = 13.sp) },
                        shape = RoundedCornerShape(22.dp),
                        maxLines = 4,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = LocalOwlPalette.current.primary,
                            unfocusedBorderColor = LocalOwlPalette.current.line
                        )
                    )
                    Box {
                        IconButton(onClick = { composerMenuExpanded = true }, enabled = !sending) {
                            Icon(Icons.Filled.MoreVert, contentDescription = appText("More message actions", activeAppLanguage), tint = LocalOwlPalette.current.primary)
                        }
                        DropdownMenu(
                            expanded = composerMenuExpanded,
                            onDismissRequest = { composerMenuExpanded = false },
                            shape = RoundedCornerShape(20.dp),
                            containerColor = LocalOwlPalette.current.surface
                        ) {
                            DropdownMenuItem(
                                text = { Text(appText("Schedule message", activeAppLanguage)) },
                                enabled = draft.isNotBlank() && attachmentDataUrl == null && attachmentUri == null && !sending,
                                onClick = {
                                    composerMenuExpanded = false
                                    scheduleError = null
                                    scheduleAtDraft = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US)
                                        .format(java.util.Date(System.currentTimeMillis() + 5 * 60 * 1000))
                                    showScheduleDialog = true
                                }
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { emojiMenuExpanded = true }) {
                            Icon(Icons.Filled.EmojiEmotions, contentDescription = appText("Insert emoji", activeAppLanguage), tint = LocalOwlPalette.current.primary)
                        }
                        if (emojiMenuExpanded) {
                            AlertDialog(
                                onDismissRequest = { emojiMenuExpanded = false },
                                title = { Text(appText("Emoji picker", activeAppLanguage), color = LocalOwlPalette.current.ink) },
                                text = {
                                    Column(
                                        Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(appText("Frequently used", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        listOf(
                                            "😀","😃","😄","😁","😆","😅",
                                            "😂","🤣","🥹","😊","😍","🥰",
                                            "😘","😎","🤔","😭","😢","😡",
                                            "👍","👎","👏","🙌","🙏","🤝",
                                            "❤️","🧡","💛","💚","💙","💜",
                                            "🔥","🎉","✨","💯","👋","🤗",
                                            "🍕","☕","⚽","🎮","🎵","🌍"
                                        ).chunked(6).forEach { group ->
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                group.forEach { emoji ->
                                                    Surface(
                                                        modifier = Modifier.weight(1f).padding(2.dp).size(42.dp)
                                                            .clip(RoundedCornerShape(12.dp))
                                                            .clickable {
                                                                draft += emoji
                                                                draftPreferences.edit().putString(conversationId, draft).apply()
                                                                sendError = null
                                                                emojiMenuExpanded = false
                                                            },
                                                        color = LocalOwlPalette.current.surfaceAlt,
                                                        shape = RoundedCornerShape(12.dp)
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) { Text(emoji, fontSize = 23.sp) }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = { emojiMenuExpanded = false }) {
                                        Text(appText("Close", activeAppLanguage))
                                    }
                                },
                                shape = RoundedCornerShape(26.dp),
                                containerColor = LocalOwlPalette.current.surface
                            )
                        }
                    }
                    Box {
                        IconButton(onClick = { stickerMenuExpanded = true }, enabled = !sending) {
                            Text(String(Character.toChars(0x1FAB7)), fontSize = 21.sp)
                        }
                        if (stickerMenuExpanded) {
                            ModalBottomSheet(
                                onDismissRequest = { stickerMenuExpanded = false },
                                containerColor = LocalOwlPalette.current.surface,
                                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                                dragHandle = { BottomSheetDefaults.DragHandle(color = LocalOwlPalette.current.muted) }
                            ) {
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(appText("Sticker emojis", activeAppLanguage), color = LocalOwlPalette.current.ink,
                                        fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                    Text(appText("Choose one to add it to your message.", activeAppLanguage),
                                        color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                                    listOf("🥰","😂","😍","😭","😎","🥳","🤗","😘","❤️","🔥","🎉","🫶","🤩","😴","🙌","💯")
                                        .chunked(4).forEach { group ->
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                                                group.forEach { sticker ->
                                                    Surface(
                                                        modifier = Modifier.weight(1f).size(62.dp)
                                                            .clip(RoundedCornerShape(18.dp))
                                                            .clickable {
                                                                draft = if (draft.isBlank()) sticker else draft + " " + sticker
                                                                draftPreferences.edit().putString(conversationId, draft).apply()
                                                                sendError = null
                                                                stickerMenuExpanded = false
                                                            },
                                                        color = LocalOwlPalette.current.surfaceAlt,
                                                        shape = RoundedCornerShape(18.dp),
                                                        border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line)
                                                    ) {
                                                        Box(contentAlignment = Alignment.Center) { Text(sticker, fontSize = 29.sp) }
                                                    }
                                                }
                                                repeat(4 - group.size) { Spacer(Modifier.weight(1f)) }
                                            }
                                        }
                                }
                            }
                        }
                    }
                    IconButton(
                        enabled = (draft.isNotBlank() || attachmentDataUrl != null || attachmentUri != null) && !sending,
                        onClick = {
                            val message = draft.trim()
                            scope.launch {
                                sending = true
                                sendError = null
                                try {
                                    val selectedUri = attachmentUri
                                    val sent = if (selectedUri != null) {
                                        CloudAttachmentUpload.enqueueAndAwait(
                                            context = context,
                                            conversationId = conversationId,
                                            uri = selectedUri,
                                            messageText = message
                                        ) { uploaded, total ->
                                            attachmentProgress = if (total > 0) uploaded.toFloat() / total.toFloat() else 0f
                                        }
                                    } else {
                                        api.sendMessage(conversationId, message, attachmentName, attachmentDataUrl, replyToMessageId)
                                    }
                                    if (sent.isSuccess) {
                                        draft = ""
                                        draftPreferences.edit().remove(conversationId).apply()
                                        attachmentName = null
                                        attachmentDataUrl = null
                                        attachmentUri = null
                                        draftPreferences.edit()
                                            .remove("attachment_upload_id_$conversationId")
                                            .remove("attachment_upload_uri_$conversationId")
                                            .remove("attachment_upload_name_$conversationId")
                                            .apply()
                                        attachmentProgress = 0f
                                        replyToMessageId = null
                                        replyToText = null
                                        loadMessages()
                                    } else {
                                        if (sent.status == 404 || sent.status == 409) {
                                            // Expired or mismatched sessions cannot be resumed; let the next
                                            // send attempt create a fresh upload session.
                                            draftPreferences.edit()
                                                .remove("attachment_upload_id_$conversationId")
                                                .remove("attachment_upload_uri_$conversationId")
                                                .remove("attachment_upload_name_$conversationId")
                                                .apply()
                                        }
                                        sendError = localizedApiError(sent, activeAppLanguage).ifBlank { appText("Message action failed. Try again.", activeAppLanguage) }
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (failure: Exception) {
                                    sendError = localizedExceptionError(failure, activeAppLanguage)
                                        ?: appText("Check your connection and try again.", activeAppLanguage)
                                } finally {
                                    sending = false
                                }
                            }
                        },
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(
                            if ((draft.isNotBlank() || attachmentDataUrl != null || attachmentUri != null) && !sending) LocalOwlPalette.current.primary else LocalOwlPalette.current.lilac
                        )
                    ) {
                        if (sending) CircularProgressIndicator(Modifier.size(18.dp), color = LocalOwlPalette.current.primary, strokeWidth = 2.dp)
                        else Icon(
                            Icons.Filled.Send,
                            contentDescription = appText("Send message", activeAppLanguage),
                            tint = if (draft.isNotBlank() || attachmentDataUrl != null || attachmentUri != null) Color.White else LocalOwlPalette.current.muted
                        )
                    }
                }
            }
        }
    }
    if (showLocationDialog) {
        AlertDialog(
            onDismissRequest = { if (!locationBusy) showLocationDialog = false },
            title = { Text(appText("Location sharing", activeAppLanguage)) },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(appText("Your location is never shared until you request access, a recipient approves, and you choose to share. You can stop sharing at any time.", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 12.sp, lineHeight = 18.sp)
                    OutlinedButton(
                        onClick = {
                            locationBusy = true
                            scope.launch {
                                val requested = api.requestLocationConsent(conversationId)
                                locationMessage = if (requested.isSuccess) appText("Request sent. Wait for at least one recipient to approve before sharing.", activeAppLanguage) else localizedApiError(requested, activeAppLanguage)
                                refreshLocations()
                            }
                        },
                        enabled = !locationBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(appText("Request permission from this chat", activeAppLanguage), color = LocalOwlPalette.current.primary) }
                    Text(appText("Requests waiting for your decision", activeAppLanguage), color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    val requests = locationRequests
                    if (requests == null || requests.length() == 0) {
                        Text(appText("No pending requests.", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                    } else {
                        for (index in 0 until requests.length()) {
                            val request = requests.optJSONObject(index) ?: continue
                            val ownerId = request.optString("owner_id")
                            val ownerName = request.optString("display_name").ifBlank { request.optString("public_username", "HangOwler user") }
                            Surface(color = LocalOwlPalette.current.canvas, shape = RoundedCornerShape(14.dp)) {
                                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(ownerName + " wants to share their location.", color = LocalOwlPalette.current.ink, fontSize = 12.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                scope.launch {
                                                    val decided = api.decideLocationRequest(conversationId, ownerId, false)
                                                    locationMessage = if (decided.isSuccess) appText("Request declined.", activeAppLanguage) else localizedApiError(decided, activeAppLanguage)
                                                    refreshLocations()
                                                }
                                            },
                                            enabled = !locationBusy,
                                            modifier = Modifier.weight(1f)
                                        ) { Text(appText("Decline", activeAppLanguage), color = LocalOwlPalette.current.muted) }
                                        Button(
                                            onClick = {
                                                scope.launch {
                                                    val decided = api.decideLocationRequest(conversationId, ownerId, true)
                                                    locationMessage = if (decided.isSuccess) appText("Approved. Their location will appear here if they choose to share.", activeAppLanguage) else localizedApiError(decided, activeAppLanguage)
                                                    refreshLocations()
                                                }
                                            },
                                            enabled = !locationBusy,
                                            modifier = Modifier.weight(1f)
                                        ) { Text(appText("Approve", activeAppLanguage)) }
                                    }
                                }
                            }
                        }
                    }
                    Text(appText("Your sharing", activeAppLanguage), color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Button(
                        onClick = {
                            locationPermissions.launch(arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            ))
                        },
                        enabled = !locationBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (locationBusy) appText("Please wait…", activeAppLanguage) else appText("Share my current location", activeAppLanguage)) }
                    if (myLocationExpiresAt > System.currentTimeMillis()) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    locationBusy = true
                                    val stopped = api.stopLocationSharing(conversationId)
                                    if (stopped.isSuccess) {
                                        myLocationExpiresAt = 0L
                                        context.getSharedPreferences("hangowler_location_shares", android.content.Context.MODE_PRIVATE)
                                            .edit().remove(conversationId).apply()
                                    }
                                    locationMessage = if (stopped.isSuccess) appText("Location sharing stopped.", activeAppLanguage) else localizedApiError(stopped, activeAppLanguage)
                                    refreshLocations()
                                }
                            },
                            enabled = !locationBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(appText("Stop sharing my location", activeAppLanguage), color = LocalOwlPalette.current.primary) }
                    }
                    Text(appText("Locations shared with you", activeAppLanguage), color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    val locations = sharedLocations
                    if (locations == null || locations.length() == 0) {
                        Text(appText("No active shared locations.", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                    } else {
                        for (index in 0 until locations.length()) {
                            val shared = locations.optJSONObject(index) ?: continue
                            val name = shared.optString("display_name").ifBlank { shared.optString("public_username", "HangOwler user") }
                            Text(name + " is sharing a location with you.", color = LocalOwlPalette.current.ink, fontSize = 12.sp)
                            Text(appText("Coordinates: ", activeAppLanguage) + shared.optDouble("latitude") + ", " + shared.optDouble("longitude"), color = LocalOwlPalette.current.muted, fontSize = 10.sp)
                        }
                    }
                    locationMessage?.let { status -> Text(status, color = if (status in listOf(appText("Your location is shared for up to 60 minutes.", activeAppLanguage), appText("Approved. Their location will appear here if they choose to share.", activeAppLanguage), appText("Location sharing stopped.", activeAppLanguage))) OwlGreen else LocalOwlPalette.current.danger, fontSize = 11.sp) }
                }
            },
            confirmButton = {
                TextButton(onClick = { refreshLocations() }, enabled = !locationBusy) { Text(appText("Refresh", activeAppLanguage)) }
            },
            dismissButton = {
                TextButton(onClick = { showLocationDialog = false }, enabled = !locationBusy) { Text(appText("Close", activeAppLanguage)) }
            }
        )
    }
    if (showDisappearingDialog) {
        AlertDialog(
            onDismissRequest = { showDisappearingDialog = false },
            title = { Text(appText("Disappearing messages", activeAppLanguage)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(appText("Choose how long new messages remain in this conversation.", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 13.sp)
                    val expiryOptions = listOf(0 to "Off", 3600 to "1 hour", 86400 to "1 day", 604800 to "7 days")
                    Text(
                        appText("Current setting:", activeAppLanguage) + " " +
                            appText(expiryOptions.firstOrNull { it.first == disappearingSeconds }?.second ?: "Loading…", activeAppLanguage),
                        color = LocalOwlPalette.current.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    expiryOptions.forEach { (seconds, label) ->
                        OutlinedButton(
                            onClick = {
                                showDisappearingDialog = false
                                scope.launch {
                                    val changed = api.setDisappearingMessages(conversationId, seconds)
                                    if (!changed.isSuccess) sendError = localizedApiError(changed, activeAppLanguage).ifBlank { appText("Message action failed. Try again.", activeAppLanguage) }
                                    else {
                                        disappearingSeconds = seconds
                                        sendError = appText("Disappearing messages updated:", activeAppLanguage) + " " + appText(label, activeAppLanguage)
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = CircleShape
                        ) { Text(label, color = LocalOwlPalette.current.primary) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDisappearingDialog = false }) { Text(appText("Close", activeAppLanguage)) }
            }
        )
    }
    if (showGroupMembers) {
        val members = groupMembersResult?.json?.optJSONArray("members")
        val canInvite = groupMembersResult?.json?.optBoolean("canInvite") == true
        AlertDialog(
            onDismissRequest = { showGroupMembers = false },
            title = { Text(appText("Group members", activeAppLanguage)) },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when {
                        groupMembersResult == null -> CircularProgressIndicator(color = LocalOwlPalette.current.primary)
                        groupMembersResult?.isSuccess != true -> Text(localizedApiError(groupMembersResult, activeAppLanguage) ?: appText("Members could not load.", activeAppLanguage), color = LocalOwlPalette.current.danger, fontSize = 12.sp)
                        else -> {
                            Text("${members?.length() ?: 0} / 250 " + appText("participants", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                            for (index in 0 until (members?.length() ?: 0)) {
                                val member = members?.optJSONObject(index) ?: continue
                                val name = member.optString("displayName").ifBlank { member.optString("username", "HangOwler user") }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(34.dp).clip(CircleShape).background(LocalOwlPalette.current.lilac), contentAlignment = Alignment.Center) {
                                        Text(name.take(1).uppercase(), color = LocalOwlPalette.current.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                    Spacer(Modifier.width(9.dp))
                                    Column {
                                        Text(name, color = LocalOwlPalette.current.ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        Text("@${member.optString("username")}", color = LocalOwlPalette.current.muted, fontSize = 10.sp)
                                    }
                                }
                            }
                            if (canInvite) {
                                Divider(color = LocalOwlPalette.current.line)
                                OutlinedTextField(
                                    value = groupInviteUsername,
                                    onValueChange = { groupInviteUsername = it.trim().removePrefix("@").take(24) },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text(appText("Invite username", activeAppLanguage)) },
                                    supportingText = { Text("${groupInviteUsername.length}/24 · " + appText("3–24 letters, numbers or underscores", activeAppLanguage)) },
                                    leadingIcon = { Text(appText("@", activeAppLanguage), color = LocalOwlPalette.current.primary) },
                                    enabled = !invitingGroupMember
                                )
                                if (invitingGroupMember) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        CircularProgressIndicator(Modifier.size(16.dp), color = LocalOwlPalette.current.primary, strokeWidth = 2.dp)
                                        Text(appText("Sending invitation…", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (canInvite) {
                    TextButton(
                        enabled = !invitingGroupMember && groupInviteUsername.matches(Regex("^[A-Za-z0-9_]{3,24}$")),
                        onClick = {
                            scope.launch {
                                invitingGroupMember = true
                                try {
                                    val invited = api.inviteToGroup(conversationId, groupInviteUsername.trim())
                                    if (invited.isSuccess) {
                                        groupInviteUsername = ""
                                        groupMembersResult = api.groupMembers(conversationId)
                                        if (!groupMembersResult!!.isSuccess) sendError = localizedApiError(groupMembersResult, activeAppLanguage)
                                    } else sendError = localizedApiError(invited, activeAppLanguage)
                                } finally {
                                    invitingGroupMember = false
                                }
                            }
                        }
                    ) { Text(appText("Invite", activeAppLanguage), color = LocalOwlPalette.current.primary) }
                }
            },
            dismissButton = { TextButton(onClick = { showGroupMembers = false }) { Text(appText("Close", activeAppLanguage), color = LocalOwlPalette.current.muted) } }
        )
    }
    if (showGroupReport) {
        AlertDialog(
            onDismissRequest = { showGroupReport = false },
            title = { Text(appText("Report group", activeAppLanguage)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(appText("Tell us why this group should be reviewed.", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                    OutlinedTextField(
                        value = groupReportReason,
                        onValueChange = { groupReportReason = it.take(1000) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        maxLines = 5,
                        label = { Text(appText("Reason", activeAppLanguage)) }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = groupReportReason.trim().length in 5..1000,
                    onClick = {
                        scope.launch {
                            val reported = api.reportGroup(conversationId, groupReportReason.trim())
                            if (reported.isSuccess) {
                                showGroupReport = false
                                sendError = appText("Group report submitted.", activeAppLanguage)
                            } else sendError = localizedApiError(reported, activeAppLanguage)
                        }
                    }
                ) { Text(appText("Submit report", activeAppLanguage), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showGroupReport = false }) { Text(appText("Cancel", activeAppLanguage), color = LocalOwlPalette.current.muted) } }
        )
    }
    if (showScheduledList) {
        val rows = scheduledRows
        AlertDialog(
            onDismissRequest = { showScheduledList = false },
            title = { Text(appText("Scheduled messages", activeAppLanguage)) },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (rows == null || rows.length() == 0) {
                        Text(appText("No scheduled messages", activeAppLanguage), color = LocalOwlPalette.current.muted)
                    } else {
                        for (index in 0 until rows.length()) {
                            val item = rows.optJSONObject(index) ?: continue
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(LocalOwlPalette.current.surfaceAlt).padding(10.dp)) {
                                Text(item.optString("text"), color = LocalOwlPalette.current.ink, fontSize = 13.sp)
                                Text(item.optString("sendAt"), color = LocalOwlPalette.current.muted, fontSize = 10.sp)
                                TextButton(onClick = {
                                    scope.launch {
                                        val cancelled = api.cancelScheduledMessage(item.optString("id"))
                                        if (cancelled.isSuccess) {
                                            val refreshed = api.scheduledMessages(conversationId)
                                            scheduledRows = refreshed.json?.optJSONArray("scheduledMessages") ?: org.json.JSONArray()
                                        } else sendError = localizedApiError(cancelled, activeAppLanguage)
                                    }
                                }) { Text(appText("Cancel scheduled message", activeAppLanguage), color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showScheduledList = false }) { Text(appText("Close", activeAppLanguage)) } }
        )
    }
    if (showScheduleDialog) {
        AlertDialog(
            onDismissRequest = { if (!schedulingMessage) showScheduleDialog = false },
            title = { Text(appText("Schedule message", activeAppLanguage)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(appText("Choose a local date and time. Scheduled messages are sent when HangOwler's server reaches that time.", activeAppLanguage),
                        color = LocalOwlPalette.current.muted, fontSize = 12.sp)
                    OutlinedTextField(value = scheduleAtDraft, onValueChange = { scheduleAtDraft = it },
                        label = { Text(appText("Date and time", activeAppLanguage)) },
                        placeholder = { Text(appText("YYYY-MM-DD HH:MM", activeAppLanguage)) }, singleLine = true)
                    if (!scheduleError.isNullOrBlank()) Text(scheduleError!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(enabled = !schedulingMessage && draft.isNotBlank(), onClick = {
                    val parsed = try {
                        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).apply { isLenient = false }.parse(scheduleAtDraft.trim())
                    } catch (_: Exception) { null }
                    if (parsed == null) {
                        scheduleError = appText("Enter date and time as YYYY-MM-DD HH:MM.", activeAppLanguage)
                    } else if (parsed.time < System.currentTimeMillis() + 60_000L || parsed.time > System.currentTimeMillis() + 30L * 24 * 60 * 60 * 1000) {
                        scheduleError = appText("Choose a time at least one minute from now and within 30 days.", activeAppLanguage)
                    } else {
                        schedulingMessage = true
                        scope.launch {
                            val iso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", java.util.Locale.US).format(parsed)
                            val scheduled = api.scheduleMessage(conversationId, draft.trim(), iso)
                            schedulingMessage = false
                            if (scheduled.isSuccess) {
                                draft = ""
                                draftPreferences.edit().remove(conversationId).apply()
                                showScheduleDialog = false
                                sendError = appText("Message scheduled.", activeAppLanguage)
                            } else scheduleError = localizedApiError(scheduled, activeAppLanguage)
                        }
                    }
                }) { Text(if (schedulingMessage) appText("Scheduling…", activeAppLanguage) else appText("Schedule", activeAppLanguage)) }
            },
            dismissButton = { TextButton(onClick = { showScheduleDialog = false }) { Text(appText("Cancel", activeAppLanguage)) } }
        )
    }
    if (showPollDialog) {
        val rows = pollRows
        AlertDialog(
            onDismissRequest = { showPollDialog = false },
            title = { Text(appText("Polls and quizzes", activeAppLanguage)) },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = {
                        pollQuestion = ""; pollOptions = listOf("", ""); pollIsQuiz = false
                        pollCorrectIndex = 0; pollExplanation = ""; pollError = null
                        showPollDialog = false; showCreatePollDialog = true
                    }) { Text(appText("Create poll or quiz", activeAppLanguage), color = LocalOwlPalette.current.primary) }
                    if (rows == null || rows.length() == 0) {
                        Text(appText("No polls yet", activeAppLanguage), color = LocalOwlPalette.current.muted)
                    } else {
                        for (index in 0 until rows.length()) {
                            val poll = rows.optJSONObject(index) ?: continue
                            val options = poll.optJSONArray("options") ?: org.json.JSONArray()
                            val myVote = poll.optString("myVote").takeIf { it.isNotBlank() && it != "null" }
                            val total = poll.optInt("totalVotes")
                            val isQuiz = poll.optBoolean("isQuiz")
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(LocalOwlPalette.current.surfaceAlt).padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(poll.optString("question"), color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp, modifier = Modifier.weight(1f))
                                    Text(appText(if (isQuiz) "QUIZ" else "POLL", activeAppLanguage), color = LocalOwlPalette.current.primary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                }
                                for (optionIndex in 0 until options.length()) {
                                    val option = options.optJSONObject(optionIndex) ?: continue
                                    val optionId = option.optString("id")
                                    val votes = option.optInt("votes")
                                    val percent = if (total > 0) votes * 100 / total else 0
                                    val selected = myVote == optionId
                                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) LocalOwlPalette.current.lilac else LocalOwlPalette.current.surface)
                                        .clickable(enabled = myVote == null) {
                                            scope.launch {
                                                val voted = api.votePoll(poll.optString("id"), optionId)
                                                if (voted.isSuccess) {
                                                    val refreshed = api.conversationPolls(conversationId)
                                                    if (refreshed.isSuccess) pollRows = refreshed.json?.optJSONArray("polls") ?: org.json.JSONArray()
                                                } else pollError = localizedApiError(voted, activeAppLanguage)
                                            }
                                        }.padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(if (selected) "●" else "○", color = LocalOwlPalette.current.primary, fontSize = 13.sp)
                                        Spacer(Modifier.width(8.dp))
                                        Text(option.optString("text"), color = LocalOwlPalette.current.ink, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                        if (myVote != null) Text(percent.toString() + "% (" + votes + ")", color = LocalOwlPalette.current.muted, fontSize = 10.sp)
                                    }
                                    if (isQuiz && myVote != null && optionId == poll.optString("correctOptionId")) {
                                        Text(appText("Correct answer", activeAppLanguage), color = LocalOwlPalette.current.primary, fontSize = 10.sp)
                                    }
                                }
                                Text(appText(if (myVote == null) "Tap an option to vote" else "Total votes", activeAppLanguage) +
                                    if (myVote == null) "" else ": " + total, color = LocalOwlPalette.current.muted, fontSize = 10.sp)
                                if (isQuiz && myVote != null && poll.optString("explanation").isNotBlank() && poll.optString("explanation") != "null") {
                                    Text(poll.optString("explanation"), color = LocalOwlPalette.current.muted, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                    if (!pollError.isNullOrBlank()) Text(pollError!!, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                }
            },
            confirmButton = { TextButton(onClick = { showPollDialog = false }) { Text(appText("Close", activeAppLanguage)) } }
        )
    }
    if (showCreatePollDialog) {
        AlertDialog(
            onDismissRequest = { if (!pollBusy) showCreatePollDialog = false },
            title = { Text(appText("Create poll or quiz", activeAppLanguage)) },
            text = {
                Column(Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = pollQuestion, onValueChange = { pollQuestion = it.take(300) },
                        label = { Text(appText("Question", activeAppLanguage)) }, modifier = Modifier.fillMaxWidth())
                    pollOptions.forEachIndexed { optionIndex, value ->
                        OutlinedTextField(value = value, onValueChange = { changed ->
                            pollOptions = pollOptions.toMutableList().also { it[optionIndex] = changed.take(120) }
                        }, label = { Text(appText("Option", activeAppLanguage) + " " + (optionIndex + 1)) },
                            singleLine = true, modifier = Modifier.fillMaxWidth())
                        if (pollIsQuiz) TextButton(onClick = { pollCorrectIndex = optionIndex }) {
                            Text(if (pollCorrectIndex == optionIndex) "● " + appText("Correct answer", activeAppLanguage) else "○ " + appText("Set as correct", activeAppLanguage),
                                color = LocalOwlPalette.current.primary, fontSize = 10.sp)
                        }
                    }
                    Row {
                        TextButton(enabled = pollOptions.size < 10, onClick = { pollOptions = pollOptions + "" }) { Text(appText("Add option", activeAppLanguage)) }
                        TextButton(enabled = pollOptions.size > 2, onClick = {
                            pollOptions = pollOptions.dropLast(1)
                            if (pollCorrectIndex >= pollOptions.size) pollCorrectIndex = pollOptions.lastIndex
                        }) { Text(appText("Remove option", activeAppLanguage)) }
                    }
                    FilterChip(selected = pollIsQuiz, onClick = { pollIsQuiz = !pollIsQuiz },
                        label = { Text(appText("Make this a quiz", activeAppLanguage)) }, shape = CircleShape)
                    if (pollIsQuiz) OutlinedTextField(value = pollExplanation, onValueChange = { pollExplanation = it.take(500) },
                        label = { Text(appText("Explanation (optional)", activeAppLanguage)) }, modifier = Modifier.fillMaxWidth())
                    if (!pollError.isNullOrBlank()) Text(pollError!!, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                }
            },
            confirmButton = {
                TextButton(enabled = !pollBusy, onClick = {
                    val cleaned = pollOptions.map { it.trim() }
                    when {
                        pollQuestion.isBlank() -> pollError = appText("Enter a question.", activeAppLanguage)
                        cleaned.any { it.isBlank() } || cleaned.distinctBy { it.lowercase() }.size != cleaned.size -> pollError = appText("Add unique, non-empty options.", activeAppLanguage)
                        pollIsQuiz && pollCorrectIndex !in cleaned.indices -> pollError = appText("Choose the correct quiz answer.", activeAppLanguage)
                        else -> {
                            pollBusy = true; pollError = null
                            scope.launch {
                                val created = api.createPoll(conversationId, pollQuestion.trim(), cleaned, pollIsQuiz, pollCorrectIndex, pollExplanation.trim())
                                pollBusy = false
                                if (created.isSuccess) {
                                    val refreshed = api.conversationPolls(conversationId)
                                    if (refreshed.isSuccess) pollRows = refreshed.json?.optJSONArray("polls") ?: org.json.JSONArray()
                                    showCreatePollDialog = false; showPollDialog = true
                                } else pollError = localizedApiError(created, activeAppLanguage)
                            }
                        }
                    }
                }) { Text(if (pollBusy) appText("Creating…", activeAppLanguage) else appText("Create", activeAppLanguage)) }
            },
            dismissButton = { TextButton(enabled = !pollBusy, onClick = { showCreatePollDialog = false }) { Text(appText("Cancel", activeAppLanguage)) } }
        )
    }
    if (showForwardDialog) {
        val targets = forwardTargets
        AlertDialog(
            onDismissRequest = { if (!forwardingMessage) showForwardDialog = false },
            title = { Text(appText("Forward message", activeAppLanguage)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (!forwardError.isNullOrBlank()) Text(forwardError!!, color = MaterialTheme.colorScheme.error)
                    if (targets == null || targets.length() == 0) {
                        Text(appText("No conversations available.", activeAppLanguage))
                    } else {
                        for (index in 0 until targets.length()) {
                            val target = targets.optJSONObject(index) ?: continue
                            val targetId = target.optString("id")
                            if (targetId.isBlank() || targetId == conversationId) continue
                            val targetTitle = target.optString("title").ifBlank { appText("HangOwler conversation", activeAppLanguage) }
                            TextButton(
                                enabled = !forwardingMessage,
                                onClick = {
                                    val sourceMessage = selectedMessage
                                    if (sourceMessage != null) {
                                        forwardingMessage = true
                                        scope.launch {
                                            val forwarded = api.forwardMessage(conversationId, sourceMessage.optString("id"), targetId)
                                            forwardingMessage = false
                                            if (forwarded.isSuccess) {
                                                showForwardDialog = false
                                                selectedMessage = null
                                                loadMessages()
                                            } else {
                                                forwardError = localizedApiError(forwarded, activeAppLanguage)
                                            }
                                        }
                                    }
                                }
                            ) {
                                Text(targetTitle, color = LocalOwlPalette.current.ink)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showForwardDialog = false; selectedMessage = null }) {
                    Text(appText("Close", activeAppLanguage))
                }
            }
        )
    }

    if (showEditDialog && editingMessageId != null) {
        AlertDialog(
            onDismissRequest = { showEditDialog = false; editingMessageId = null },
            title = { Text(appText("Edit message", activeAppLanguage)) },
            text = {
                OutlinedTextField(
                    value = editText,
                    onValueChange = { editText = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5
                )
            },
            confirmButton = {
                TextButton(
                    enabled = editText.isNotBlank(),
                    onClick = {
                        val id = editingMessageId!!
                        scope.launch {
                            val changed = api.editMessage(conversationId, id, editText.trim())
                            if (changed.isSuccess) {
                                showEditDialog = false
                                editingMessageId = null
                                loadMessages()
                            } else sendError = localizedApiError(changed, activeAppLanguage)
                        }
                    }
                ) { Text(appText("Save", activeAppLanguage)) }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false; editingMessageId = null }) { Text(appText("Cancel", activeAppLanguage)) }
            }
        )
    }
}


/** Reads the email addresses from the device address book (caller must hold READ_CONTACTS). */
private fun readDeviceEmails(context: android.content.Context): List<String> {
    val found = LinkedHashSet<String>()
    runCatching {
        val address = android.provider.ContactsContract.CommonDataKinds.Email.ADDRESS
        context.contentResolver.query(
            android.provider.ContactsContract.CommonDataKinds.Email.CONTENT_URI, arrayOf(address), null, null, null
        )?.use { cursor ->
            val column = cursor.getColumnIndex(address)
            while (column >= 0 && cursor.moveToNext() && found.size < 500) {
                cursor.getString(column)?.trim()?.lowercase()?.takeIf { it.contains("@") }?.let(found::add)
            }
        }
    }
    return found.toList()
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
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
            result = null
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
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                if (generation == requestGeneration) actionError = localizedExceptionError(failure, activeAppLanguage)
                    ?: appText("Check your connection and try again.", activeAppLanguage)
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
        contactsMode = true
        result = null
        actionError = null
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
        try {
            contactsContext.startActivity(android.content.Intent.createChooser(send, appText("Invite friends", activeAppLanguage)))
        } catch (failure: Exception) {
            actionError = localizedExceptionError(failure, activeAppLanguage)
                ?: appText("Check your connection and try again.", activeAppLanguage)
        }
    }

    val search: () -> Unit = {
        val searchTerm = query.trim()
        if (searchTerm.length >= 2) {
            val generation = ++requestGeneration
            scope.launch {
                searching = true
                result = null
                actionError = null
                contactsMode = false
                try {
                    val response = api.searchUsers(searchTerm)
                    if (generation == requestGeneration) result = response
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    if (generation == requestGeneration) actionError = localizedExceptionError(failure, activeAppLanguage)
                        ?: appText("Check your connection and try again.", activeAppLanguage)
                } finally {
                    if (generation == requestGeneration) searching = false
                }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
        // The Contacts app bar is the only page heading; search is the first control.

        // One clean search control: full-width, easy to reach, and no separate oversized card.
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
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            enabled = signedIn && !searching,
            shape = RoundedCornerShape(22.dp),
            placeholder = { Text(appText("@username", activeAppLanguage), fontSize = 14.sp) },
            leadingIcon = {
                Icon(Icons.Filled.Search, contentDescription = null, tint = LocalOwlPalette.current.muted)
            },
            trailingIcon = {
                FilledIconButton(
                    onClick = search,
                    enabled = signedIn && query.trim().length >= 2 && !searching,
                    modifier = Modifier.size(42.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = LocalOwlPalette.current.primary,
                        contentColor = Color.White
                    )
                ) {
                    if (searching) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    else Icon(Icons.Filled.Search, contentDescription = appText("Find", activeAppLanguage))
                }
            },
            supportingText = {
                if (!signedIn) Text(appText("Sign in to find people", activeAppLanguage), color = LocalOwlPalette.current.muted)
            }
        )

        // A single pill switch keeps the two discovery sources obvious.
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = LocalOwlPalette.current.surfaceAlt,
            shape = RoundedCornerShape(50.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, LocalOwlPalette.current.line)
        ) {
            Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(false, true).forEach { phoneContacts ->
                    val selectedMode = contactsMode == phoneContacts
                    Row(
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(50.dp))
                            .background(if (selectedMode) LocalOwlPalette.current.primary else Color.Transparent)
                            .clickable(enabled = signedIn && !searching) {
                                if (phoneContacts) findFromContacts() else {
                                    requestGeneration += 1
                                    contactsMode = false
                                    result = null
                                    actionError = null
                                }
                            }.padding(horizontal = 10.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            appText(if (phoneContacts) "Phone contacts" else "HangOwler users", activeAppLanguage),
                            color = if (selectedMode) Color.White else LocalOwlPalette.current.muted,
                            fontSize = 12.sp,
                            fontWeight = if (selectedMode) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Privacy information stays visible but no longer competes with search and discovery.
        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(LocalOwlPalette.current.surfaceAlt)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(Icons.Filled.Contacts, contentDescription = null, tint = LocalOwlPalette.current.primary, modifier = Modifier.size(18.dp))
            Text(
                appText("HangOwler checks the email addresses in your contacts for matching accounts and doesn't store them. You choose whether to allow access.", activeAppLanguage),
                color = LocalOwlPalette.current.muted,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = inviteFriends, contentPadding = PaddingValues(horizontal = 5.dp, vertical = 4.dp)) {
                Text(appText("Invite friends", activeAppLanguage), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        when {
            !signedIn -> {
                EmptyPanel(appText("Sign in to find people", activeAppLanguage), appText("Your contacts and HangOwler user search will appear after you sign in.", activeAppLanguage))
            }
            searching && result == null -> {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = LocalOwlPalette.current.primary)
                        Text(appText("Loading contacts", activeAppLanguage), color = LocalOwlPalette.current.muted, fontSize = 13.sp)
                    }
                }
            }
            result == null -> {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    EmptyPanel(
                        appText("Find your people", activeAppLanguage),
                        appText("Search by a public HangOwler username. Email addresses are never used as public usernames.", activeAppLanguage)
                    )
                }
            }
            result?.isSuccess != true -> {
                ErrorPanel(
                    appText("Search failed", activeAppLanguage),
                    localizedApiError(result, activeAppLanguage) ?: appText("Try again.", activeAppLanguage),
                    if (contactsMode) syncContacts else search
                )
            }
            else -> {
                val array = result?.json?.optJSONArray("users") ?: result?.json?.optJSONArray("results")
                if (array == null || array.length() == 0) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        if (contactsMode) EmptyPanel(
                            appText("No contacts on HangOwler yet", activeAppLanguage),
                            appText("None of your contacts have a discoverable HangOwler account yet. Invite them to join.", activeAppLanguage)
                        ) else EmptyPanel(
                            appText("No users found", activeAppLanguage),
                            appText("Try another username. Only discoverable HangOwler accounts appear here.", activeAppLanguage)
                        )
                    }
                } else {
                    val users = remember(result?.raw) { (0 until array.length()).mapNotNull { array.optJSONObject(it) } }
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(top = 2.dp, bottom = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            Text(
                                appText("HANGOWLER USERS", activeAppLanguage),
                                color = LocalOwlPalette.current.muted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp,
                                modifier = Modifier.padding(start = 4.dp, bottom = 3.dp)
                            )
                        }
                        items(users, key = { it.optString("id") }) { user ->
                            val username = user.optString("username")
                            val displayName = user.optString("displayName").ifBlank { username.ifBlank { "HangOwler user" } }
                            val userId = user.optString("id")
                            var userMenuExpanded by remember(userId) { mutableStateOf(false) }
                            Column(Modifier.fillMaxWidth().animateItem()) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        Modifier.size(46.dp).clip(CircleShape).background(LocalOwlPalette.current.lilac),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(displayName.take(1).uppercase(), color = LocalOwlPalette.current.primary, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                                    }
                                    Spacer(Modifier.width(11.dp))
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(displayName, color = LocalOwlPalette.current.ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
                                        Text("@$username", color = LocalOwlPalette.current.muted, fontSize = 12.sp, maxLines = 1)
                                    }
                                    FilledTonalIconButton(
                                        enabled = !busy && username.isNotBlank(),
                                        onClick = {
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
                                        },
                                        modifier = Modifier.size(42.dp),
                                        shape = CircleShape
                                    ) {
                                        Icon(Icons.Filled.Chat, contentDescription = appText("Message contact", activeAppLanguage) + " $displayName", tint = LocalOwlPalette.current.primary)
                                    }
                                    Box {
                                        IconButton(onClick = { userMenuExpanded = true }, enabled = !busy) {
                                            Icon(Icons.Filled.MoreVert, contentDescription = appText("More contact actions", activeAppLanguage) + " $displayName", tint = LocalOwlPalette.current.muted)
                                        }
                                        DropdownMenu(
                                            expanded = userMenuExpanded,
                                            onDismissRequest = { userMenuExpanded = false },
                                            shape = RoundedCornerShape(18.dp),
                                            containerColor = LocalOwlPalette.current.surface
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text(appText("Block user", activeAppLanguage), color = MaterialTheme.colorScheme.error) },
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
                                Divider(color = LocalOwlPalette.current.line.copy(alpha = 0.75f), thickness = 0.7.dp)
                            }
                        }
                    }
                }
            }
        }
        actionError?.let {
            Text(it, color = LocalOwlPalette.current.danger, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(vertical = 5.dp))
        }
        }
        FloatingActionButton(
            onClick = { creatingGroup = true; createdGroupId = null; inviteUsername = ""; groupTitle = ""; actionError = null },
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
            containerColor = LocalOwlPalette.current.primary,
            contentColor = Color.White,
            shape = CircleShape
        ) {
            Icon(Icons.Filled.Add, contentDescription = appText("Create group", activeAppLanguage))
        }
    }

    if (creatingGroup) {
        ModalBottomSheet(
            onDismissRequest = { if (!busy) creatingGroup = false },
            containerColor = LocalOwlPalette.current.surface,
            shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
            dragHandle = { BottomSheetDefaults.DragHandle(color = LocalOwlPalette.current.muted) }
        ) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(LocalOwlPalette.current.lilac),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.GroupAdd, contentDescription = null, tint = LocalOwlPalette.current.primary, modifier = Modifier.size(24.dp))
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            appText(if (createdGroupId == null) "Create a group" else "Invite group members", activeAppLanguage),
                            color = LocalOwlPalette.current.ink, fontSize = 19.sp, fontWeight = FontWeight.Bold
                        )
                        Text(
                            appText(if (createdGroupId == null) "Choose a group name. You can invite members next. Groups support up to 250 participants." else "Invite people by their public HangOwler username. You can add more members later, up to 250 participants.", activeAppLanguage),
                            color = LocalOwlPalette.current.muted, fontSize = 12.sp, lineHeight = 17.sp
                        )
                    }
                }

                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(50.dp)).background(LocalOwlPalette.current.surfaceAlt).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("Create a group", "Invite group members").forEachIndexed { index, label ->
                        val active = if (createdGroupId == null) index == 0 else index == 1
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(50.dp))
                                .background(if (active) LocalOwlPalette.current.primary else Color.Transparent)
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                appText(label, activeAppLanguage),
                                color = if (active) Color.White else LocalOwlPalette.current.muted,
                                fontSize = 11.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (createdGroupId == null) {
                    OutlinedTextField(
                        value = groupTitle,
                        onValueChange = { groupTitle = it.take(60); actionError = null },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(appText("Group name", activeAppLanguage)) },
                        supportingText = { Text("${groupTitle.length}/60", color = LocalOwlPalette.current.muted) },
                        shape = RoundedCornerShape(20.dp)
                    )
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                busy = true
                                actionError = null
                                try {
                                    val created = api.createConversation(groupTitle.trim(), true)
                                    if (created.isSuccess) {
                                        val conversation = created.json?.optJSONObject("conversation")
                                        val id = conversation?.optString("id").orEmpty()
                                        if (id.isNotBlank()) createdGroupId = id
                                        else actionError = appText("Group created, but its ID was missing.", activeAppLanguage)
                                    } else actionError = localizedApiError(created, activeAppLanguage)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (failure: Exception) {
                                    actionError = localizedExceptionError(failure, activeAppLanguage)
                                } finally { busy = false }
                            }
                        },
                        enabled = groupTitle.trim().isNotEmpty() && !busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                        shape = RoundedCornerShape(50.dp)
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = LocalOwlPalette.current.primary, strokeWidth = 2.dp)
                        else Icon(Icons.Filled.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (busy) appText("Creating…", activeAppLanguage) else appText("Create group", activeAppLanguage), fontWeight = FontWeight.SemiBold)
                    }
                } else {
                    OutlinedTextField(
                        value = inviteUsername,
                        onValueChange = { inviteUsername = it.trim().removePrefix("@").take(24); actionError = null },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = { Text(appText("Member username", activeAppLanguage)) },
                        leadingIcon = { Text("@", color = LocalOwlPalette.current.primary, fontWeight = FontWeight.Bold) },
                        shape = RoundedCornerShape(20.dp)
                    )
                    Text(
                        appText("You can also finish now and invite members later.", activeAppLanguage),
                        color = LocalOwlPalette.current.muted, fontSize = 12.sp
                    )
                    FilledTonalButton(
                        onClick = {
                            scope.launch {
                                busy = true
                                actionError = null
                                try {
                                    val invited = api.inviteToGroup(createdGroupId!!, inviteUsername.trim())
                                    if (invited.isSuccess) inviteUsername = ""
                                    else actionError = localizedApiError(invited, activeAppLanguage)
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (failure: Exception) {
                                    actionError = localizedExceptionError(failure, activeAppLanguage)
                                } finally { busy = false }
                            }
                        },
                        enabled = inviteUsername.matches(Regex("^[A-Za-z0-9_]{3,24}$")) && !busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                        shape = RoundedCornerShape(50.dp)
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = LocalOwlPalette.current.primary, strokeWidth = 2.dp)
                        else Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(if (busy) appText("Inviting…", activeAppLanguage) else appText("Invite", activeAppLanguage), fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            val id = createdGroupId!!
                            creatingGroup = false
                            openConversation(id, groupTitle.trim())
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(appText("Done", activeAppLanguage), color = LocalOwlPalette.current.primary, fontWeight = FontWeight.SemiBold) }
                }

                actionError?.let {
                    Text(it, color = LocalOwlPalette.current.danger, fontSize = 12.sp, lineHeight = 17.sp)
                }

                TextButton(
                    enabled = !busy,
                    onClick = {
                        if (createdGroupId != null) {
                            val id = createdGroupId!!
                            creatingGroup = false
                            openConversation(id, groupTitle.trim())
                        } else creatingGroup = false
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        appText(if (createdGroupId == null) "Cancel" else "Finish later", activeAppLanguage),
                        color = LocalOwlPalette.current.muted
                    )
                }
            }
        }
    }
}
