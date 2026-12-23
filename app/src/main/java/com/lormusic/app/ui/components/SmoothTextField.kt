package com.lormusic.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActionScope
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalCursorBlinkEnabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.lormusic.app.KeyClicks
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val CARET_STEPS = 14

/**
 * Opacity of a caret that fades like the macOS one. It stays solid while typing. The steps keep the field from
 * recomposing on every frame, and without focus nothing runs at all.
 */
@Composable
private fun caretAlpha(focused: Boolean, text: String): Float {
    val alpha = remember { Animatable(1f) }
    LaunchedEffect(focused, text) {
        alpha.snapTo(1f)
        while (focused) {
            delay(420)
            alpha.animateTo(0f, tween(320))
            delay(160)
            alpha.animateTo(1f, tween(260))
        }
    }
    val stepped by remember { derivedStateOf { (alpha.value * CARET_STEPS).roundToInt() / CARET_STEPS.toFloat() } }
    return stepped
}

/** The same callback, but the keys can be heard. */
@Composable
private fun heard(value: String, onValueChange: (String) -> Unit): (String) -> Unit {
    val context = LocalContext.current
    LaunchedEffect(Unit) { KeyClicks.prepare(context) }
    return { KeyClicks.typed(context, value, it); onValueChange(it) }
}

/** Return and its relatives do not change the text, so they click here. Empty actions keep the system's behaviour. */
@Composable
private fun heard(actions: KeyboardActions): KeyboardActions {
    val context = LocalContext.current
    fun click(action: (KeyboardActionScope.() -> Unit)?): (KeyboardActionScope.() -> Unit)? =
        action?.let { { KeyClicks.play(context, KeyClicks.Key.WIDE); it() } }
    return KeyboardActions(click(actions.onDone), click(actions.onGo), click(actions.onNext), click(actions.onPrevious), click(actions.onSearch), click(actions.onSend))
}

/** [BasicTextField] with a fading caret. */
@Composable
fun SmoothTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = TextStyle.Default,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    cursorColor: Color = MaterialTheme.colorScheme.primary,
    decorationBox: @Composable (innerTextField: @Composable () -> Unit) -> Unit = { it() },
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val alpha = caretAlpha(focused, value)
    val typed = rememberTypedLetters(value)
    // The stock caret switches on and off; hold it on and fade the color instead.
    CompositionLocalProvider(LocalCursorBlinkEnabled provides false) {
        BasicTextField(
            value, heard(value, onValueChange), modifier, textStyle = textStyle, keyboardOptions = keyboardOptions,
            keyboardActions = heard(keyboardActions), singleLine = singleLine, maxLines = maxLines,
            interactionSource = interaction, cursorBrush = SolidColor(cursorColor.copy(alpha = cursorColor.alpha * alpha)),
            decorationBox = { field -> decorationBox { Box(Modifier.drawWithContent { typed.draw(this) }, propagateMinConstraints = true) { field() } } },
            onTextLayout = { typed.layout = it },
        )
    }
}

/** Material outlined field with a fading caret. */
@Composable
fun SmoothOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    textStyle: TextStyle = LocalTextStyle.current,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    shape: Shape = OutlinedTextFieldDefaults.shape,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors(),
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val alpha = caretAlpha(focused, value)
    val typed = rememberTypedLetters(value)
    val color = textStyle.color.takeOrElse { if (!enabled) colors.disabledTextColor else if (isError) colors.errorTextColor else if (focused) colors.focusedTextColor else colors.unfocusedTextColor }
    val caret = if (isError) colors.errorCursorColor else colors.cursorColor
    CompositionLocalProvider(LocalCursorBlinkEnabled provides false, LocalTextSelectionColors provides colors.textSelectionColors) {
        // OutlinedTextField does not tell where its letters are, so this is the same field put together from its parts.
        BasicTextField(
            value, heard(value, onValueChange),
            modifier.then(if (label != null) Modifier.semantics(mergeDescendants = true) {}.padding(top = 8.dp) else Modifier)
                .defaultMinSize(OutlinedTextFieldDefaults.MinWidth, OutlinedTextFieldDefaults.MinHeight),
            enabled = enabled, textStyle = textStyle.merge(TextStyle(color = color)), cursorBrush = SolidColor(caret.copy(alpha = caret.alpha * alpha)),
            visualTransformation = visualTransformation, keyboardOptions = keyboardOptions, keyboardActions = heard(keyboardActions),
            interactionSource = interaction, singleLine = singleLine, maxLines = maxLines, minLines = minLines, onTextLayout = { typed.layout = it },
            decorationBox = { field ->
                OutlinedTextFieldDefaults.DecorationBox(
                    value, { Box(Modifier.drawWithContent { typed.draw(this) }, propagateMinConstraints = true) { field() } },
                    enabled, singleLine, visualTransformation, interaction, isError, label, placeholder, leadingIcon, trailingIcon,
                    supportingText = supportingText, colors = colors,
                    container = { OutlinedTextFieldDefaults.Container(enabled, isError, interaction, Modifier, colors, shape) },
                )
            },
        )
    }
}
