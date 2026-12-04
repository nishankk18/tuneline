package io.github.nishankk18.tuneline.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import io.github.nishankk18.tuneline.ui.theme.Palette
import kotlinx.coroutines.launch

/**
 * In-window modal: scrim, focus trapped inside, BACK dismisses.
 * Kept in the Compose tree (not a platform Dialog) so D-pad focus never escapes to the screen below.
 */
@Composable
fun OverlayDialog(
    onDismiss: () -> Unit,
    width: Dp = 520.dp,
    alignment: Alignment = Alignment.Center,
    content: @Composable () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    Box(Modifier.fillMaxSize().background(Palette.ScrimLight), contentAlignment = alignment) {
        Box(
            Modifier
                .padding(32.dp)
                .width(width)
                .clip(RoundedCornerShape(18.dp))
                .background(Palette.Surface)
                .border(1.dp, Palette.Divider, RoundedCornerShape(18.dp))
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup()
                .padding(20.dp),
        ) {
            content()
        }
    }
}

data class DialogOption(
    val label: String,
    val subtitle: String? = null,
    val icon: ImageVector? = null,
    val selected: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
fun OptionsDialog(title: String, options: List<DialogOption>, onDismiss: () -> Unit, subtitle: String? = null) {
    val first = remember { FocusRequester() }
    OverlayDialog(onDismiss) {
        Column {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (subtitle != null) {
                Spacer(Modifier.height(4.dp))
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            }
            Spacer(Modifier.height(12.dp))
            val focusIndex = options.indexOfFirst { it.selected }.coerceAtLeast(0)
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                itemsIndexed(options) { i, o ->
                    MenuRow(
                        title = o.label,
                        subtitle = o.subtitle,
                        icon = o.icon ?: if (o.selected) Icons.Default.Check else null,
                        selected = o.selected,
                        onClick = o.onClick,
                        modifier = if (i == focusIndex) Modifier.focusRequester(first) else Modifier,
                    )
                }
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}

@Composable
fun ConfirmDialog(title: String, message: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val focus = remember { FocusRequester() }
    OverlayDialog(onDismiss) {
        Column {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim)
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton("Cancel", onDismiss, Modifier.focusRequester(focus))
                TvButton(confirm, onConfirm, primary = true)
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/** One text box with Save / Clear / Cancel, e.g. for an API key. */
@Composable
fun TextInputDialog(
    title: String,
    message: String?,
    label: String,
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    OverlayDialog(onDismiss, width = 680.dp) {
        Column {
            Text(title, style = MaterialTheme.typography.titleLarge)
            message?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            }
            Spacer(Modifier.height(16.dp))
            TvTextField(text, { text = it }, label, imeAction = ImeAction.Done, modifier = Modifier.fillMaxWidth().focusRequester(focus))
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TvButton("Save", { onSave(text.trim()) }, primary = true)
                if (initial.isNotEmpty()) TvButton("Clear", { onSave("") })
                TvButton("Cancel", onDismiss)
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/**
 * PIN entry with an on-screen keypad (Google TV remotes have no number keys) that also
 * accepts number keys. [onSubmit] returns true when the PIN is accepted.
 */
@Composable
fun PinDialog(
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    length: Int = 4,
    onSubmit: suspend (String) -> Boolean,
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val firstKey = remember { FocusRequester() }

    fun submit(value: String) {
        scope.launch {
            if (onSubmit(value)) return@launch
            error = "Wrong PIN"
            pin = ""
        }
    }

    fun type(d: Char) {
        if (pin.length >= length) return
        error = null
        pin += d
        if (pin.length == length) submit(pin)
    }

    OverlayDialog(onDismiss, width = 380.dp) {
        Column(
            Modifier.onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val digit = when (e.key) {
                    Key.Zero, Key.NumPad0 -> '0'; Key.One, Key.NumPad1 -> '1'; Key.Two, Key.NumPad2 -> '2'
                    Key.Three, Key.NumPad3 -> '3'; Key.Four, Key.NumPad4 -> '4'; Key.Five, Key.NumPad5 -> '5'
                    Key.Six, Key.NumPad6 -> '6'; Key.Seven, Key.NumPad7 -> '7'; Key.Eight, Key.NumPad8 -> '8'
                    Key.Nine, Key.NumPad9 -> '9'; else -> null
                }
                if (digit != null) { type(digit); true } else false
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (subtitle != null) {
                Spacer(Modifier.height(4.dp))
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(length) { i ->
                    Box(
                        Modifier.size(18.dp).clip(CircleShape)
                            .background(if (i < pin.length) Palette.Primary else Palette.SurfaceFocus),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(error ?: " ", color = Palette.Live, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            val rows = listOf("123", "456", "789", "<0>")
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { c ->
                        val mod = Modifier.size(width = 76.dp, height = 52.dp).let { if (c == '1') it.focusRequester(firstKey) else it }
                        when (c) {
                            '<' -> KeypadKey(mod, onClick = { pin = pin.dropLast(1); error = null }) {
                                Icon(Icons.AutoMirrored.Filled.Backspace, "Delete", Modifier.size(22.dp))
                            }
                            '>' -> KeypadKey(mod, onClick = { if (pin.length == length) submit(pin) }) {
                                Icon(Icons.Default.Check, "OK", Modifier.size(22.dp))
                            }
                            else -> KeypadKey(mod, onClick = { type(c) }) { Text(c.toString(), fontSize = 22.sp) }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
    }
    LaunchedEffect(Unit) { runCatching { firstKey.requestFocus() } }
}

@Composable
private fun KeypadKey(modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    TvSurface(onClick = onClick, modifier = modifier, container = Palette.SurfaceHigh, focusedContainer = Palette.Primary) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
    }
}

/** Small transient message shown at the bottom of the screen. */
@Composable
fun Toast(text: String?, modifier: Modifier = Modifier) {
    if (text == null) return
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Palette.SurfaceHigh.copy(alpha = 0.95f))
            .border(1.dp, Palette.Divider, RoundedCornerShape(12.dp))
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Palette.Text)
    }
}

@Composable
fun FullWidthDivider() = Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Divider))
