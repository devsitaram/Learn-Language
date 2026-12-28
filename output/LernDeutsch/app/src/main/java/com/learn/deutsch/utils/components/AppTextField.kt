package com.learn.deutsch.utils.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.learn.deutsch.R
import com.learn.deutsch.utils.core.Language

/**
 * The app's text field: Material 3's outlined field, but compact. Tighter inner padding makes it
 * about 44 dp tall instead of 56 (48 dp with a mic or "×" icon, Android's minimum touch size),
 * with rounded 12 dp corners. Same colors, focus outline, placeholder, label and icons.
 */
@Suppress("DEPRECATION") // value-based BasicTextField, same family as the rest of the app's fields
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: @Composable (() -> Unit)? = null,
    label: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = OutlinedTextFieldDefaults.colors()
    // Typing keeps its cursor; text set from outside (speech as it is recognized, a chip, ×) puts the
    // cursor at the end, so a field that scrolls (maxLines) follows the newest words.
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val shown = if (field.text == value) field else TextFieldValue(value, TextRange(value.length))
    BasicTextField(
        value = shown,
        onValueChange = {
            field = it
            if (it.text != value) onValueChange(it.text)
        },
        modifier = modifier.heightIn(min = 48.dp),
        textStyle = LocalTextStyle.current.merge(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        singleLine = singleLine,
        maxLines = maxLines,
        interactionSource = interactionSource,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        decorationBox = { innerTextField ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = value,
                innerTextField = innerTextField,
                enabled = true,
                singleLine = singleLine,
                visualTransformation = VisualTransformation.None,
                interactionSource = interactionSource,
                placeholder = placeholder,
                label = label,
                leadingIcon = leadingIcon,
                trailingIcon = trailingIcon,
                colors = colors,
                // Vertical 12 dp = (48 dp min height - 24 dp line) / 2: one line is exactly centred.
                // Multi-line fields are laid out from the top padding (not centred), so a smaller
                // padding would leave the line high with a gap below it.
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                container = {
                    OutlinedTextFieldDefaults.Container(
                        enabled = true,
                        isError = false,
                        interactionSource = interactionSource,
                        colors = colors,
                        shape = RoundedCornerShape(8.dp),
                    )
                },
            )
        },
    )
}

/**
 * The app's search box: search icon, "×" to clear, and the keyboard's Search key. While
 * [loading], a small spinner replaces the "×".
 */
@Composable
fun AppSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    onSearch: () -> Unit = {},
    onClear: () -> Unit = { onValueChange("") },
) = AppTextField(
    value = value,
    onValueChange = onValueChange,
    modifier = modifier,
    placeholder = { Text(placeholder) },
    leadingIcon = { Icon(Icons.Default.Search, null) },
    trailingIcon = if (loading && value.isNotEmpty()) {
        { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
    } else clearTextIcon(value, onClear = onClear),
    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
    keyboardActions = KeyboardActions(onSearch = { onSearch() }),
    singleLine = true,
)

/**
 * A text field with the mic inside: tap to speak in [micLanguage], tap the red stop to finish;
 * "×" clears.
 */
@Composable
fun AppMicTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    listening: Boolean,
    micLanguage: Language,
    onMic: () -> Unit,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
) = AppTextField(
    value = value,
    onValueChange = onValueChange,
    modifier = modifier,
    placeholder = { Text(placeholder) },
    leadingIcon = {
        IconButton(onClick = onMic) {
            if (listening) Icon(Icons.Default.Stop, stringResource(R.string.cd_stop_listening), tint = MaterialTheme.colorScheme.error)
            else Icon(Icons.Default.Mic, stringResource(R.string.cd_mic, stringResource(micLanguage.nameRes)))
        }
    },
    trailingIcon = clearTextIcon(value) { onValueChange("") },
    singleLine = singleLine,
    maxLines = maxLines,
)
