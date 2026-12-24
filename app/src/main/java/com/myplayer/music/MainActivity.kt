package com.myplayer.music

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.myplayer.music.ui.MainHome
import com.myplayer.music.ui.MusicColors
import com.myplayer.music.ui.MusicDialogs
import com.myplayer.music.ui.MusicTheme
import com.myplayer.music.ui.PairingScreen
import com.myplayer.music.ui.PlayerScreen
import com.myplayer.music.ui.TabletHome
import com.myplayer.music.ui.ToastHost
import com.myplayer.music.ui.UpdateSheet

class MainActivity : ComponentActivity() {
    private val viewModel: MusicViewModel by viewModels()

    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* Playback works either way; the notification simply appears once allowed. */ }

    private val foregroundObserver = LifecycleEventObserver { _: LifecycleOwner, event ->
        if (event == Lifecycle.Event.ON_START) viewModel.onAppForeground()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        lifecycle.addObserver(foregroundObserver)
        if (savedInstanceState == null) {
            viewModel.handleDeepLink(intent?.dataString)
        }
        requestNotificationPermissionIfNeeded()
        setContent {
            MusicTheme {
                val isTablet = LocalConfiguration.current.smallestScreenWidthDp >= 600
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MusicColors.Background),
                ) {
                    when {
                        viewModel.pairing.visible -> PairingScreen(viewModel)
                        isTablet && !viewModel.playerOpen -> TabletHome(viewModel)
                        viewModel.playerOpen -> PlayerScreen(viewModel)
                        else -> MainHome(viewModel)
                    }
                    MusicDialogs(viewModel)
                    UpdateSheet(viewModel)
                    ToastHost(
                        message = viewModel.toastMessage,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .zIndex(30f),
                    )
                }
                BackHandler(enabled = true) {
                    if (!viewModel.handleBack()) {
                        moveTaskToBack(true)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.handleDeepLink(intent.dataString)
    }

    override fun onDestroy() {
        lifecycle.removeObserver(foregroundObserver)
        super.onDestroy()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
