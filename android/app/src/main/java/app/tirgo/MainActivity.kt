package app.tirgo

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.tirgo.engine.Engine
import app.tirgo.engine.Phase
import app.tirgo.engine.Settings as AppSettings
import app.tirgo.service.DownloadService
import app.tirgo.service.ListenService
import app.tirgo.ui.Actions
import app.tirgo.ui.TirgoScreen
import app.tirgo.ui.TirgoTheme
import app.tirgo.update.Step
import app.tirgo.update.Updater

private const val PROJECT_URL = "https://github.com/thewh1teagle/tirgo"

class MainActivity : ComponentActivity() {
    private var mic by mutableStateOf(false)
    private var onScreen by mutableStateOf(false)
    private var refused by mutableStateOf(false)
    private val ask = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        mic = micAllowed()
        refused = !mic
    }

    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private fun micAllowed() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    private fun askMic() = ask.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS))

    private fun open(url: String) = startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    override fun attachBaseContext(c: Context) = super.attachBaseContext(c.inAppLanguage())

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val engine = Engine.get(this)
        val updater = Updater.get(this)
        if (savedInstanceState == null) engine.autoListen = true
        fun listen(on: Boolean) {
            engine.autoListen = on
            engine.setListening(on)
            if (on && engine.state.value.listening) ListenService.start(this)
        }
        val actions = Actions(
            download = {
                engine.download()
                DownloadService.start(this)
                if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                    askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            },
            allowMic = {
                // Android stops showing its dialog after two refusals: then only the settings page helps
                if (shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) askMic()
                else startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            },
            listen = ::listen, press = engine::press, release = engine::release,
            setPair = engine::setPair, goBack = engine::goBack, setVoice = engine::setVoice, setLiveHear = engine::setLiveHear, setLiveTalk = engine::setLiveTalk, downloadMb = engine::downloadMb,
            setQuality = engine::setQuality,
            setAppLanguage = { AppSettings(this).ui = it; recreate() },
            setUpdates = { on ->
                if (!on || updater.state.value.allowed) updater.turn(on) else {
                    updater.want()
                    startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", packageName, null)))
                }
            },
            update = { if (updater.state.value.step == Step.Ready) updater.install() else updater.look(anyNetwork = true) },
            openProject = { open(PROJECT_URL) }, openCredits = { open("$PROJECT_URL/blob/main/docs/CREDITS.md") },
        )
        setContent {
            val state by engine.state.collectAsState()
            val updates by updater.state.collectAsState()
            LaunchedEffect(state.phase, state.pair, mic, onScreen, updates.on == null) {
                // Android lets the microphone service start only from a visible screen
                if (onScreen && updates.on != null && (state.phase == Phase.Ready || state.phase == Phase.Loading)) {
                    if (!mic) { if (!refused) askMic() } else if (state.phase == Phase.Ready && engine.autoListen) listen(true)
                }
            }
            TirgoTheme { TirgoScreen(state, updates, micDenied = refused && !mic, actions) }
        }
    }

    override fun onResume() {
        super.onResume()
        mic = micAllowed()
        onScreen = true
        DownloadService.clearResult(this)
    }

    override fun onPause() {
        onScreen = false
        super.onPause()
    }

    override fun onStart() {
        super.onStart()
        Updater.get(this).shown()
    }

    override fun onStop() {
        super.onStop()
        Updater.get(this).hidden()
        Engine.get(this).release()
    }
}
