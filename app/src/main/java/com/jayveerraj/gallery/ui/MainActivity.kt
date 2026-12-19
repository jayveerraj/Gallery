package com.jayveerraj.gallery.ui

import android.content.ContentResolver
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels

class MainActivity : ComponentActivity() {
    private val viewModel: GalleryViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) openFrom(intent)
        setContent {
            GalleryTheme {
                GalleryApp(viewModel, onFinish = ::finish)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openFrom(intent)
    }

    /** A photo or video another app asked to open. Only content:// links are accepted, never file paths. */
    private fun openFrom(intent: Intent) {
        if (intent.action != Intent.ACTION_VIEW && intent.action != ACTION_REVIEW) return
        val uri = intent.data?.takeIf { it.scheme == ContentResolver.SCHEME_CONTENT } ?: return
        viewModel.openExternal(uri, intent.type)
    }

    private companion object {
        /** Sent by camera apps for their "last photo" preview. */
        const val ACTION_REVIEW = "com.android.camera.action.REVIEW"
    }
}
