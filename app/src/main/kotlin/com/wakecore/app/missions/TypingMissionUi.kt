package com.wakecore.app.missions

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.TextToolbar
import androidx.compose.ui.platform.TextToolbarStatus
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import com.wakecore.app.domain.model.MissionConfig

@Composable
fun TypingMissionUi(
    config: MissionConfig,
    onMissionCompleted: (MissionCompletionStats) -> Unit,
    modifier: Modifier = Modifier,
) {
    val target = config.targetCount
    var completed by remember(config) { mutableIntStateOf(0) }
    var prompt by remember(config) { mutableStateOf(generateTypingPrompt(config.difficulty, config.customPhrase)) }
    var input by remember(config) { mutableStateOf("") }
    var rejected by remember(config) { mutableStateOf(false) }
    val strict = typingCaseSensitive(prompt, config.customPhrase)
    val haptic = LocalHapticFeedback.current
    val palette = MaterialTheme.colorScheme
    val parentToolbar = LocalTextToolbar.current
    val toolbar = remember(parentToolbar) { TypingTextToolbar(parentToolbar) }

    MissionContent(modifier) {
        MissionProgress(completed, target)
        Text(
            buildAnnotatedString {
                prompt.forEachIndexed { index, character ->
                    val typed = input.getOrNull(index)
                    val color = when {
                        typed == null -> palette.onSurfaceVariant.copy(alpha = 0.7f)
                        typed.equals(character, ignoreCase = !strict) -> palette.primary
                        else -> palette.error
                    }
                    withStyle(SpanStyle(color = color)) { append(character) }
                }
            },
            style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
        )
        CompositionLocalProvider(LocalTextToolbar provides toolbar) {
            OutlinedTextField(
                value = input,
                onValueChange = { proposed ->
                    if (completed < target) {
                        if (!isTypingEditAllowed(input, proposed)) {
                            rejected = true
                            haptic.performHapticFeedback(HapticFeedbackType.Reject)
                        } else {
                            rejected = false
                            input = proposed.take(prompt.length + 2)
                            if (normalizeTypingCompare(input, prompt, strict)) {
                                completed++
                                input = ""
                                haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                if (completed == target) onMissionCompleted(MissionCompletionStats())
                                else prompt = generateTypingPrompt(config.difficulty, config.customPhrase)
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = completed < target,
                label = { Text("Введите текст с экрана") },
                supportingText = if (rejected) ({ Text("Наберите текст вручную") }) else null,
                isError = rejected || input.length > prompt.length,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = if (strict) KeyboardType.Ascii else KeyboardType.Text,
                ),
                singleLine = true,
            )
        }
    }
}

private class TypingTextToolbar(private val delegate: TextToolbar) : TextToolbar {
    override val status: TextToolbarStatus get() = delegate.status

    override fun showMenu(
        rect: Rect,
        onCopyRequested: (() -> Unit)?,
        onPasteRequested: (() -> Unit)?,
        onCutRequested: (() -> Unit)?,
        onSelectAllRequested: (() -> Unit)?,
    ) {
        delegate.showMenu(rect, null, null, null, onSelectAllRequested)
    }

    override fun hide() = delegate.hide()
}

