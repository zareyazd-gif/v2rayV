package com.v2ray.ang.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.R
import com.v2ray.ang.automode.SplitTunnelPolicy
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.SettingsChangeManager
import com.v2ray.ang.ui.apppicker.AppPickerActivity

@Composable
fun SplitTunnelSettings(initiallyOpen: Boolean = false, onClosed: () -> Unit = {}) {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(initiallyOpen) }
    var encoded by rememberSaveable { mutableStateOf(MmkvManager.decodeSettingsString(SplitTunnelPolicy.KEY) ?: SplitTunnelPolicy().encode()) }
    var pickerMode by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf(0) }
    val draft = SplitTunnelPolicy.decode(encoded) ?: SplitTunnelPolicy()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val packages = AppPickerActivity.getSelectedPackages(result.data)
                .filter { it != BuildConfig.APPLICATION_ID && SplitTunnelPolicy.validPackage(it) }.toSet()
            val old = SplitTunnelPolicy.decode(encoded) ?: SplitTunnelPolicy()
            encoded = when (pickerMode) {
                "INCLUDE" -> old.copy(included = packages).encode()
                "EXCLUDE" -> old.copy(excluded = packages).encode()
                else -> encoded
            }
            error = 0
        }
    }
    fun close() { open = false; onClosed() }
    TextButton(onClick = {
        encoded = MmkvManager.decodeSettingsString(SplitTunnelPolicy.KEY) ?: SplitTunnelPolicy().encode()
        error = 0
        open = true
    }) { Text(stringResource(R.string.split_tunnel_title)) }
    if (open) {
        AlertDialog(
            onDismissRequest = { close() },
            title = { Text(stringResource(R.string.split_tunnel_title)) },
            text = {
                Column {
                    val options = listOf(
                        SplitTunnelPolicy.Mode.ALL to R.string.split_tunnel_all,
                        SplitTunnelPolicy.Mode.EXCLUDE to R.string.split_tunnel_exclude,
                        SplitTunnelPolicy.Mode.INCLUDE to R.string.split_tunnel_include,
                    )
                    options.forEach { (mode, label) ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = draft.mode == mode, onClick = {
                                encoded = draft.copy(mode = mode).encode()
                                error = 0
                            })
                            TextButton(onClick = { encoded = draft.copy(mode = mode).encode(); error = 0 }) {
                                Text(stringResource(label))
                            }
                        }
                    }
                    if (draft.mode != SplitTunnelPolicy.Mode.ALL) {
                        val title = stringResource(R.string.split_tunnel_choose)
                        TextButton(onClick = {
                            pickerMode = draft.mode.name
                            launcher.launch(AppPickerActivity.createIntent(context, draft.active, title))
                        }) { Text(title) }
                        Text(stringResource(R.string.split_tunnel_selected, draft.active.size))
                        Text(stringResource(R.string.split_tunnel_visibility))
                    }
                    Text(stringResource(R.string.split_tunnel_warning), modifier = Modifier.padding(top = 8.dp))
                    if (SplitTunnelPolicy.decode(encoded) == null) Text(stringResource(R.string.split_tunnel_invalid))
                    if (error != 0) Text(stringResource(error))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val policy = SplitTunnelPolicy.decode(encoded)
                    if (policy == null) {
                        error = R.string.split_tunnel_invalid
                    } else if (policy.mode == SplitTunnelPolicy.Mode.INCLUDE && policy.included.isEmpty()) {
                        error = R.string.split_tunnel_empty
                    } else if (!MmkvManager.encodeSettings(SplitTunnelPolicy.KEY, policy.encode())) {
                        error = R.string.split_tunnel_save_error
                    } else {
                        SettingsChangeManager.makeRestartService()
                        close()
                    }
                }) { Text(stringResource(R.string.split_tunnel_apply)) }
            },
            dismissButton = { TextButton(onClick = { close() }) { Text(stringResource(android.R.string.cancel)) } }
        )
    }
}
