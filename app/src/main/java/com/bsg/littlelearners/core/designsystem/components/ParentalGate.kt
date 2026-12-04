package com.bsg.littlelearners.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.bsg.littlelearners.R
import com.bsg.littlelearners.core.designsystem.theme.LocalAppLanguage
import com.bsg.littlelearners.domain.engine.NumberWords
import com.bsg.littlelearners.domain.model.AppLanguage
import kotlin.random.Random

/** A multiplication challenge written in words – easy for adults, hard for pre-readers. */
data class GateChallenge(val a: Int, val b: Int) {
    val answer: Int get() = a * b

    fun question(language: AppLanguage): String = when (language) {
        AppLanguage.EN -> "What is ${NumberWords.toEnglishWords(a)} times ${NumberWords.toEnglishWords(b)}?"
        AppLanguage.UR -> "${NumberWords.toUrduWords(a)} ضرب ${NumberWords.toUrduWords(b)} کتنے ہوتے ہیں؟"
    }

    companion object {
        fun random(random: Random = Random.Default) = GateChallenge(random.nextInt(3, 10), random.nextInt(3, 10))
    }
}

/**
 * Parental gate shown before any parent-only area. The question is in words and the answer is
 * entered on a keypad (numbers ordered 1–9, 0 so a guessing child is unlikely to pass).
 */
@Composable
fun ParentalGateDialog(onDismiss: () -> Unit, onPassed: () -> Unit) {
    val language = LocalAppLanguage.current
    var challenge by remember { mutableStateOf(GateChallenge.random()) }
    var input by remember { mutableStateOf("") }
    var failures by remember { mutableIntStateOf(0) }
    var showError by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = MaterialTheme.shapes.large, modifier = Modifier.padding(24.dp).fillMaxWidth().testTag("parental_gate")) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(36.dp), tint = MaterialTheme.colorScheme.primary)
                ScriptText(stringResource(R.string.gate_title), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                ScriptText(challenge.question(language), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                Text(
                    text = input.ifEmpty { "–" },
                    style = MaterialTheme.typography.displaySmall,
                    modifier = Modifier.testTag("gate_input"),
                )
                if (showError) {
                    ScriptText(stringResource(R.string.gate_wrong), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                // Digits are always laid out left-to-right, even in Urdu.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("⌫", "0", "OK")).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { key ->
                                    FilledTonalButton(
                                        onClick = {
                                            showError = false
                                            when (key) {
                                                "⌫" -> input = input.dropLast(1)
                                                "OK" -> if (input.toIntOrNull() == challenge.answer) {
                                                    onPassed()
                                                } else {
                                                    failures++
                                                    showError = true
                                                    input = ""
                                                    if (failures % 2 == 0) challenge = GateChallenge.random()
                                                }
                                                else -> if (input.length < 3) input += key
                                            }
                                        },
                                        modifier = Modifier.size(width = 76.dp, height = 56.dp).testTag("gate_key_$key"),
                                    ) {
                                        if (key == "⌫") Icon(Icons.AutoMirrored.Rounded.Backspace, contentDescription = "delete")
                                        else Text(key, style = MaterialTheme.typography.titleLarge)
                                    }
                                }
                            }
                        }
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                    ScriptText(stringResource(R.string.action_cancel))
                }
            }
        }
    }
}
