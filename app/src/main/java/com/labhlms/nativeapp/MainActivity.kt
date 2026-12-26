package com.labhlms.nativeapp

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val tv = TextView(this).apply {
            text = "Labh LMS Native Ready"
            textSize = 20f
            setPadding(48, 96, 48, 48)
        }
        setContentView(tv)
    }
}
