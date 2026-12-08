package com.qasas

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Fonts.load(this)
        setContent {
            val vm: MainViewModel = viewModel()
            QasasTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    App(vm)
                }
            }
        }
    }
}

@Composable
fun App(vm: MainViewModel) {
    BackHandler(enabled = vm.screen != Screen.Splash && vm.screen != Screen.Home) {
        when (vm.screen) {
            Screen.Record, Screen.Preview -> vm.screen = Screen.New
            Screen.Export -> vm.screen = Screen.Preview
            Screen.Exporting -> vm.cancelExport()
            else -> vm.screen = Screen.Home
        }
    }
    Box(Modifier.fillMaxSize().background(Night)) {
        when (vm.screen) {
            Screen.Splash -> SplashScreen(vm)
            Screen.Home -> HomeScreen(vm)
            Screen.New -> NewScreen(vm)
            Screen.Record -> RecordScreen(vm)
            Screen.Preview -> PreviewScreen(vm)
            Screen.Export -> ExportScreen(vm)
            Screen.Exporting -> ExportingScreen(vm)
            Screen.Done -> DoneScreen(vm)
            Screen.Settings -> SettingsScreen(vm)
        }
    }
}
