package com.focus.tomato

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.focus.tomato.ui.FocusTomatoApp

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as TomatoApp).container
        setContent {
            FocusTomatoApp(container = container)
        }
    }

    override fun onResume() {
        super.onResume()
        // 用户可能刚在系统设置里打开了「精确闹钟」：回到前台时强制重排兜底闹钟，
        // 让它在权限变化后立即升级为精确闹钟。
        (application as TomatoApp).container.timer.refreshPhaseAlarm()
    }
}