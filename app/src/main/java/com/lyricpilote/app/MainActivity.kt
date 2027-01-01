package com.lyricpilote.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.media.audiofx.AudioEffect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lyricpilote.app.data.Track
import com.lyricpilote.app.playback.PlaybackService
import com.lyricpilote.app.ui.App
import com.lyricpilote.app.ui.AppTheme
import com.lyricpilote.app.ui.Host

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()
    private val audio = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Après deux refus, Android n'affiche plus la demande : on ouvre la page où l'accorder.
        if (!granted && !ActivityCompat.shouldShowRequestPermissionRationale(this, audio))
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
    }
    private val notify = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private val folder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(vm::folderChosen) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val ui by vm.ui.collectAsStateWithLifecycle()
            val position = vm.position.collectAsStateWithLifecycle()
            // Demandé au premier usage utile : sans cet accord, l'écoute marche mais ne se voit pas hors de l'appli.
            LaunchedEffect(ui.listening != null) { if (ui.listening != null && Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS) }
            AppTheme(ui, vm) { App(ui, position, vm, host) }
        }
    }

    override fun onResume() {
        super.onResume()
        vm.resumed()
        if (ContextCompat.checkSelfPermission(this, audio) == PackageManager.PERMISSION_GRANTED) vm.refresh() else vm.permissionMissing()
    }

    private val panel = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {}
    private val host = Host({ ask.launch(audio) }, { folder.launch(musicFolder) }, ::openEqualizer, ::share)

    /** L'égaliseur du téléphone, réglé sur notre lecteur ; à défaut, les réglages du son. */
    private fun openEqualizer() {
        try {
            panel.launch(Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
                .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, PlaybackService.audioSession)
                .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, packageName)
                .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC))
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
        }
    }

    private fun share(track: Track) = startActivity(Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType("audio/*").putExtra(Intent.EXTRA_STREAM, track.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))

    private val musicFolder = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Music")
}
