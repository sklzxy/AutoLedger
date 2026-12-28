package com.autoledger.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.PowerManager
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.core.view.WindowCompat

class MainActivity : ComponentActivity() {

    private val vm: AppViewModel by viewModels()
    private lateinit var displayManager: DisplayManager
    private var displayListener: DisplayManager.DisplayListener? = null
    private val powerSaveReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            updatePreferredRefreshRate()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 只让背景延伸到系统栏；可交互内容的安全边距由 AppRoot 统一处理。
        WindowCompat.setDecorFitsSystemWindows(window, false)
        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (displayId == window.decorView.display?.displayId) updatePreferredRefreshRate()
            }
        }
        displayManager.registerDisplayListener(displayListener, null)
        registerReceiver(powerSaveReceiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        setContent {
            AutoLedgerTheme {
                AppRoot(vm)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updatePreferredRefreshRate()
        // 从系统设置页回来时，刷新权限状态和当月数据
        vm.refreshPerms()
        vm.refresh()
    }

    override fun onPause() {
        vm.flushAppearance()
        super.onPause()
    }

    override fun onDestroy() {
        displayListener?.let(displayManager::unregisterDisplayListener)
        displayListener = null
        unregisterReceiver(powerSaveReceiver)
        super.onDestroy()
    }

    /** 仅对当前窗口提出偏好；严格匹配当前物理分辨率，不触碰系统全局设置。 */
    private fun updatePreferredRefreshRate() {
        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        val display = window.decorView.display ?: windowManager.defaultDisplay
        val attrs = window.attributes
        val preferredModeId = if (powerManager.isPowerSaveMode) {
            0
        } else {
            val currentMode = display.mode
            display.supportedModes
                .asSequence()
                .filter { it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight }
                .maxByOrNull { it.refreshRate }
                ?.modeId ?: 0
        }
        if (attrs.preferredDisplayModeId != preferredModeId) {
            attrs.preferredDisplayModeId = preferredModeId
            window.attributes = attrs
        }
    }
}
