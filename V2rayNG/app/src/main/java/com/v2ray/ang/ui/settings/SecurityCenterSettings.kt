package com.v2ray.ang.ui.settings

import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.v2ray.ang.R

@Composable
fun SecurityCenterSettings(initiallyOpen: Boolean = false, onClosed: () -> Unit = {}) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(initiallyOpen) }
    fun close() {
        open = false
        onClosed()
    }
    if (!initiallyOpen) TextButton(onClick = { open = true }) { Text(stringResource(R.string.security_center_title)) }
    if (open) {
        AlertDialog(
            onDismissRequest = { close() },
            title = { Text(stringResource(R.string.security_center_title)) },
            text = { Text(stringResource(R.string.security_center_body)) },
            confirmButton = {
                TextButton(onClick = {
                    try {
                        context.startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
                    } catch (_: Exception) {
                        Toast.makeText(context, R.string.security_center_unavailable, Toast.LENGTH_LONG).show()
                    }
                    close()
                }) { Text(stringResource(R.string.security_center_system)) }
            },
            dismissButton = {
                TextButton(onClick = { close() }) { Text(stringResource(android.R.string.cancel)) }
            }
        )
    }
}
