package com.hanzhi.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.hanzhi.R
import com.hanzhi.ai.AppCheckActiveMode
import com.hanzhi.ai.clearSideloadDebugToken
import com.hanzhi.ai.isValidAppCheckDebugTokenUuid
import com.hanzhi.ai.readAppCheckSideloadInfo
import com.hanzhi.ai.restartAppForAppCheckChange
import com.hanzhi.ai.saveSideloadDebugToken
import com.hanzhi.ui.components.AppIcons
import kotlinx.coroutines.delay
import java.util.UUID

@Composable
internal fun AppCheckSettingsCard(
    testState: AppCheckTestState,
    onTestConnection: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val info = remember(context) { readAppCheckSideloadInfo(context) }
    var tokenDraft by remember(info.savedDeviceToken) { mutableStateOf(info.savedDeviceToken) }
    var showValidationError by remember { mutableStateOf(false) }
    var copiedFeedback by remember { mutableStateOf(false) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(2000L)
            copiedFeedback = false
        }
    }

    val (modeLabelRes, modeContainerColor, modeContentColor) = when (info.activeMode) {
        AppCheckActiveMode.SIDELOAD_DEBUG_TOKEN -> Triple(
            R.string.settings_appcheck_mode_sideload,
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
        AppCheckActiveMode.RECAPTCHA_ENTERPRISE -> Triple(
            R.string.settings_appcheck_mode_recaptcha,
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer
        )
        AppCheckActiveMode.DEBUG_PREVIEW -> Triple(
            R.string.settings_appcheck_mode_debug,
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        AppCheckActiveMode.UNCONFIGURED -> Triple(
            R.string.settings_appcheck_mode_unconfigured,
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("settings_appcheck_card")
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.settings_appcheck_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = modeContainerColor,
                    modifier = Modifier.testTag("settings_appcheck_mode_badge")
                ) {
                    Text(
                        text = stringResource(modeLabelRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = modeContentColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = if (info.isDebugBuild) {
                    stringResource(R.string.settings_appcheck_debug_note)
                } else {
                    stringResource(R.string.settings_appcheck_instructions)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (!info.isDebugBuild && info.hasCiBuildToken && info.savedDeviceToken.isBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.settings_appcheck_ci_active),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            if (!info.isDebugBuild) {
                val trimmedDraft = tokenDraft.trim()
                val isValidDraft = trimmedDraft.isNotEmpty() && isValidAppCheckDebugTokenUuid(trimmedDraft)

                OutlinedTextField(
                    value = tokenDraft,
                    onValueChange = {
                        tokenDraft = it
                        showValidationError = false
                    },
                    label = { Text(stringResource(R.string.settings_appcheck_token_label)) },
                    placeholder = { Text(stringResource(R.string.settings_appcheck_token_placeholder)) },
                    singleLine = true,
                    isError = showValidationError,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    supportingText = {
                        when {
                            showValidationError -> Text(
                                text = stringResource(R.string.settings_appcheck_invalid_uuid),
                                color = MaterialTheme.colorScheme.error
                            )
                            isValidDraft -> Text(
                                text = stringResource(R.string.settings_appcheck_valid_uuid),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_appcheck_token_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            tokenDraft = UUID.randomUUID().toString()
                            showValidationError = false
                            copiedFeedback = false
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_appcheck_generate_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.RestartAlt,
                            contentDescription = stringResource(R.string.cd_generate_debug_token),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.settings_appcheck_generate), maxLines = 1)
                    }

                    OutlinedButton(
                        onClick = {
                            val clean = tokenDraft.trim()
                            if (clean.isNotEmpty()) {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(
                                    ClipData.newPlainText("App Check Debug Token", clean)
                                )
                                copiedFeedback = true
                            }
                        },
                        enabled = trimmedDraft.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_appcheck_copy_button")
                    ) {
                        Icon(
                            imageVector = if (copiedFeedback) Icons.Filled.Check else AppIcons.ContentCopy,
                            contentDescription = stringResource(R.string.cd_copy_debug_token),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(
                                if (copiedFeedback) R.string.settings_appcheck_copied
                                else R.string.settings_appcheck_copy
                            ),
                            maxLines = 1
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (saveSideloadDebugToken(context, tokenDraft)) {
                                restartAppForAppCheckChange(context)
                            } else {
                                showValidationError = true
                            }
                        },
                        enabled = trimmedDraft.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("settings_appcheck_save_button")
                    ) {
                        Text(stringResource(R.string.settings_appcheck_save_restart), maxLines = 1)
                    }

                    if (info.savedDeviceToken.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                clearSideloadDebugToken(context)
                                restartAppForAppCheckChange(context)
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_appcheck_clear_button")
                        ) {
                            Text(stringResource(R.string.settings_appcheck_clear_restart), maxLines = 1)
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            OutlinedButton(
                onClick = onTestConnection,
                enabled = testState !is AppCheckTestState.Testing,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("settings_appcheck_test_button")
            ) {
                if (testState is AppCheckTestState.Testing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_appcheck_testing), maxLines = 1)
                } else {
                    Icon(
                        imageVector = AppIcons.AutoAwesome,
                        contentDescription = stringResource(R.string.cd_test_appcheck),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_appcheck_test_connection), maxLines = 1)
                }
            }

            when (testState) {
                AppCheckTestState.Success -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_appcheck_test_result")
                    ) {
                        Text(
                            text = stringResource(R.string.settings_appcheck_test_success),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                is AppCheckTestState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_appcheck_test_result")
                    ) {
                        Text(
                            text = testState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                AppCheckTestState.Idle, AppCheckTestState.Testing -> Unit
            }
        }
    }
}
