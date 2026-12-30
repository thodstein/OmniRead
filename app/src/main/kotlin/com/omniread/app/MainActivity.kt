package com.omniread.app

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.omniread.app.ui.OmniReadApp

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val openReader = intent?.getBooleanExtra("open_reader", false) == true
        setContent { OmniReadApp(openReader = openReader) }
    }
}
