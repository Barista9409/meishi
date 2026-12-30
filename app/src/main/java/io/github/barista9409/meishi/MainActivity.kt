package io.github.barista9409.meishi

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material3.NavigationBarItem
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import io.github.barista9409.meishi.ui.DetailScreen
import io.github.barista9409.meishi.ui.EditScreen
import io.github.barista9409.meishi.ui.Filter
import io.github.barista9409.meishi.ui.ImportScreen
import io.github.barista9409.meishi.ui.ListScreen
import io.github.barista9409.meishi.ui.MainViewModel
import io.github.barista9409.meishi.ui.MeishiTheme
import io.github.barista9409.meishi.ui.SettingsScreen
import io.github.barista9409.meishi.update.UpdateInfo
import io.github.barista9409.meishi.update.Updater
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val vm: MainViewModel by viewModels()
    private var locked by mutableStateOf(false)
    private var pendingUpdate by mutableStateOf<UpdateInfo?>(null)
    private var openUpdate by mutableStateOf(false)
    private var openChanges by mutableStateOf(false)
    private var backgroundSince = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        io.github.barista9409.meishi.ui.LabelStyle.load(this)
        io.github.barista9409.meishi.ui.ThemeMode.current = io.github.barista9409.meishi.ui.ThemeMode.of(vm.settings.themeMode)
        applySecurity()
        locked = vm.settings.appLock && savedInstanceState == null
        openUpdate = intent.getBooleanExtra(EXTRA_OPEN_UPDATE, false)
        openChanges = intent.getBooleanExtra(EXTRA_OPEN_CHANGES, false)
        pendingUpdate = Updater(this).pending()
        askNotificationPermission()
        checkUpdateOnStart()

        setContent {
            MeishiTheme {
                if (locked) LockScreen() else AppNav()
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun AppNav() {
        val nav = rememberNavController()
        LaunchedEffect(openUpdate) { if (openUpdate) { nav.navigate("settings"); openUpdate = false } }
        LaunchedEffect(openChanges) { if (openChanges) { nav.navigate("changes"); openChanges = false } }
        NavHost(nav, startDestination = "list") {
            composable("list") {
                // 下のタブ：連絡先・名刺・宛名印刷・設定（設定は番号 2 のまま）
                var homeTab by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
                androidx.compose.material3.Scaffold(
                    contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0),
                    bottomBar = {
                        androidx.compose.material3.NavigationBar {
                            // 連絡先を左（最初に開く）、名刺を右
                            NavigationBarItem(homeTab == 0, onClick = { homeTab = 0 },
                                icon = { Icon(Icons.Default.Contacts, null) }, label = { Text("連絡先") })
                            NavigationBarItem(homeTab == 1, onClick = { homeTab = 1 },
                                icon = { Icon(Icons.Default.Badge, null) }, label = { Text("名刺") })
                            NavigationBarItem(homeTab == 3, onClick = { homeTab = 3 },
                                icon = { Icon(Icons.Default.Mail, null) }, label = { Text("宛名印刷") })
                            NavigationBarItem(homeTab == 2, onClick = { homeTab = 2 },
                                icon = { Icon(Icons.Default.Settings, null) }, label = { Text("設定") })
                        }
                    },
                ) { pad ->
                    androidx.compose.foundation.layout.Box(Modifier.padding(pad).consumeWindowInsets(pad)) {
                        when (homeTab) {
                            3 -> io.github.barista9409.meishi.ui.PrintScreen(vm)
                            1 -> ListScreen(
                                vm, pendingUpdate,
                                onOpen = { nav.navigate("card/$it") },
                                onEdit = { nav.navigate("edit/$it") },
                                onSettings = { homeTab = 2 },
                                onUpdate = { homeTab = 2 },
                            )
                            2 -> SettingsScreen(
                                vm, onBack = { homeTab = 0 }, onImport = { nav.navigate("import") }, onWantedly = { nav.navigate("wantedly") }, onWantedlyDelete = { nav.navigate("wantedly-delete") },
                                onGuide = { nav.navigate(if (it) "guide-ai" else "guide-share") },
                                onSecurityChanged = ::applySecurity, onUpdateFound = { pendingUpdate = it },
                                onChanges = { nav.navigate("changes") }, asTab = true,
                            )
                            else -> io.github.barista9409.meishi.ui.ContactsScreen(
                                onOpen = { nav.navigate("contact/$it") },
                                onOpenCard = { nav.navigate("card-uid/$it") },
                                onSettings = { homeTab = 2 },
                                updateVersion = pendingUpdate?.versionName,
                            )
                        }
                    }
                }
            }
            composable("contact/{id}", listOf(navArgument("id") { type = NavType.LongType })) { e ->
                io.github.barista9409.meishi.ui.ContactDetailScreen(e.arguments!!.getLong("id"), onBack = { nav.popBackStack() }, onOpenCard = { nav.navigate("card-uid/$it") })
            }
            composable("card-uid/{uid}") { e ->
                // 連絡先から名刺へ（uid で探す）
                val uid = e.arguments!!.getString("uid").orEmpty()
                val id by androidx.compose.runtime.produceState<Long?>(null, uid) { value = vm.repo.getByUid(uid)?.id ?: -1L }
                when (val i = id) {
                    null -> {}
                    -1L -> Text("この名刺は見つかりませんでした", Modifier.padding(32.dp))
                    else -> DetailScreen(
                        vm, i,
                        onBack = { nav.popBackStack() },
                        onEdit = { nav.navigate("edit/$it") },
                        onTag = { vm.filter.value = Filter(tag = it); nav.popBackStack("list", false) },
                        onCompany = { vm.filter.value = Filter(company = it); nav.popBackStack("list", false) },
                        onContact = { nav.navigate("contact/$it") },
                    )
                }
            }
            composable("card/{id}", listOf(navArgument("id") { type = NavType.LongType })) { e ->
                DetailScreen(
                    vm, e.arguments!!.getLong("id"),
                    onBack = { nav.popBackStack() },
                    onEdit = { nav.navigate("edit/$it") },
                    onTag = { vm.filter.value = Filter(tag = it); nav.popBackStack("list", false) },
                    onCompany = { vm.filter.value = Filter(company = it); nav.popBackStack("list", false) },
                    onContact = { nav.navigate("contact/$it") },
                )
            }
            composable("edit/{id}", listOf(navArgument("id") { type = NavType.LongType })) { e ->
                EditScreen(vm, e.arguments!!.getLong("id"), onDone = { nav.popBackStack() }, onOpen = { nav.navigate("card/$it") })
            }
            composable("settings") {
                SettingsScreen(
                    vm, onBack = { nav.popBackStack() }, onImport = { nav.navigate("import") }, onWantedly = { nav.navigate("wantedly") }, onWantedlyDelete = { nav.navigate("wantedly-delete") },
                    onGuide = { nav.navigate(if (it) "guide-ai" else "guide-share") },
                    onSecurityChanged = ::applySecurity, onUpdateFound = { pendingUpdate = it },
                    onChanges = { nav.navigate("changes") },
                )
            }
            composable("changes") { io.github.barista9409.meishi.ui.ChangesScreen(onBack = { nav.popBackStack() }) }
            composable("guide-share") { io.github.barista9409.meishi.ui.GuideScreen(ai = false, onBack = { nav.popBackStack() }) }
            composable("guide-ai") { io.github.barista9409.meishi.ui.GuideScreen(ai = true, onBack = { nav.popBackStack() }) }
            composable("import") { ImportScreen(vm, onBack = { nav.popBackStack() }) }
            composable("wantedly") { io.github.barista9409.meishi.ui.WantedlyScreen(vm, onBack = { nav.popBackStack() }) }
            composable("wantedly-delete") { io.github.barista9409.meishi.ui.WantedlyScreen(vm, deleteMode = true, onBack = { nav.popBackStack() }) }
        }
    }

    @androidx.compose.runtime.Composable
    private fun LockScreen() {
        LaunchedEffect(Unit) { authenticate() }
        Surface(Modifier.fillMaxSize()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(Icons.Default.Lock, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(16.dp))
                Text("ロックされています", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(16.dp))
                Button(onClick = ::authenticate) { Text("解除する") }
            }
        }
    }

    private fun authenticate() {
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { locked = false }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Contacts のロック解除")
            .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
            .build()
        runCatching { prompt.authenticate(info) }.onFailure { locked = false }
    }

    fun applySecurity() {
        if (vm.settings.blockScreenshots) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    override fun onStop() {
        super.onStop()
        backgroundSince = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        // 1分以上ほかのアプリにいたら、もう一度ロックする
        if (vm.settings.appLock && backgroundSince > 0 && SystemClock.elapsedRealtime() - backgroundSince > 60_000) locked = true
        // 画面に戻ったら GitHub の変更を受け取る（起動したときは MeishiApp でも呼ぶが、同期中なら重ねない）
        io.github.barista9409.meishi.sync.SyncWorker.runNow(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_UPDATE, false)) openUpdate = true
        if (intent.getBooleanExtra(EXTRA_OPEN_CHANGES, false)) openChanges = true
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && vm.settings.autoUpdateCheck &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            val prefs = getSharedPreferences("settings", MODE_PRIVATE)
            if (!prefs.getBoolean("asked_notification", false)) {
                prefs.edit().putBoolean("asked_notification", true).apply()
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        }
    }

    /** 起動時にも（前回の確認から12時間以上たっていれば）確認する */
    private fun checkUpdateOnStart() {
        val s = vm.settings
        if (!s.autoUpdateCheck || System.currentTimeMillis() - s.lastUpdateCheck < 12 * 3600_000L) return
        lifecycleScope.launch { runCatching { pendingUpdate = Updater(this@MainActivity).check() } }
    }

    companion object { const val EXTRA_OPEN_UPDATE = "open_update"; const val EXTRA_OPEN_CHANGES = "open_changes" }
}
