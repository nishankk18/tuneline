package io.github.nishankk18.tuneline.ui.components

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.tv.material3.LocalContentColor
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import io.github.nishankk18.tuneline.ui.theme.Palette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay

/** Standard focusable row/button surface with the app's focus treatment. */
@Composable
fun TvSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(10.dp),
    container: Color = Color.Transparent,
    focusedContainer: Color = Palette.SurfaceFocus,
    focusedScale: Float = 1.0f,
    selected: Boolean = false,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(shape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Palette.SurfaceHigh else container,
            contentColor = Palette.contentOn(if (selected) Palette.SurfaceHigh else container),
            focusedContainerColor = focusedContainer,
            focusedContentColor = if (focusedContainer == Palette.Primary) Palette.OnPrimary else Color.White,
            pressedContainerColor = focusedContainer,
            pressedContentColor = if (focusedContainer == Palette.Primary) Palette.OnPrimary else Color.White,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusedScale),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, Palette.Primary), shape = shape),
        ),
        interactionSource = interactionSource,
        content = content,
    )
}

@Composable
fun TvButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    TvSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.height(44.dp),
        shape = RoundedCornerShape(22.dp),
        container = if (primary) Palette.PrimaryDeep else Palette.SurfaceHigh,
        focusedContainer = if (primary) Palette.Primary else Palette.SurfaceFocus,
        focusedScale = 1.05f,
    ) {
        Row(
            Modifier.fillMaxHeight().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
    }
}

/**
 * Round icon button the height of [TvButton], for secondary actions (favorite, Watch later). Its
 * label shows under it while focused, drawn without widening the button so nothing shifts.
 */
@Composable
fun TvIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
) {
    var focused by remember { mutableStateOf(false) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        TvSurface(
            onClick = onClick,
            modifier = modifier.size(44.dp).onFocusChanged { focused = it.isFocused },
            shape = CircleShape,
            container = Palette.SurfaceHigh,
            focusedContainer = Palette.SurfaceFocus,
            focusedScale = 1.05f,
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(icon, label, Modifier.size(22.dp), tint = if (tint == Color.Unspecified) LocalContentColor.current else tint)
            }
        }
        Text(
            if (focused) label else "",
            style = MaterialTheme.typography.labelMedium,
            color = Palette.TextDim,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(top = 6.dp).width(44.dp).wrapContentWidth(unbounded = true),
        )
    }
}

/**
 * Text input that works with a D-pad, the way TV apps do it: the arrows move onto the box like
 * any other control, and OK starts typing (on-screen keyboard). While typing, Up/Down leave the
 * box and Left/Right move the cursor, leaving at either end. [autoEdit] starts typing right away.
 */
@Composable
fun TvTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    onImeAction: () -> Unit = {},
    autoEdit: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val typing by interaction.collectIsFocusedAsState()
    var boxFocused by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(autoEdit) }
    // Set once the text field really had focus; onFocusChanged also reports the initial "not focused".
    var hadFocus by remember { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // The caller's value wins; the cursor position is kept here (same pattern as BasicTextField's
    // String overload) so Left/Right know when they are at an edge.
    var fieldState by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val field = fieldState.copy(text = value)
    SideEffect {
        if (field.selection != fieldState.selection || field.composition != fieldState.composition) fieldState = field
    }
    LaunchedEffect(editing) {
        if (editing) {
            withFrameNanos { }
            runCatching { fieldFocus.requestFocus() }
        }
    }
    val active = typing || boxFocused
    // The keyboard shrinks the window only after focus lands, so scroll the box back into view
    // once it is up; otherwise mid-screen fields end up hidden behind it.
    val bringIntoView = remember { BringIntoViewRequester() }
    LaunchedEffect(typing) {
        if (typing) {
            delay(350)
            runCatching { bringIntoView.bringIntoView() }
            delay(500)
            runCatching { bringIntoView.bringIntoView() }
        }
    }

    Column(modifier.bringIntoViewRequester(bringIntoView)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
        Spacer(Modifier.height(6.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(if (active) Palette.SurfaceFocus else Palette.SurfaceHigh)
                .border(2.dp, if (active) Palette.Primary else Color.Transparent, RoundedCornerShape(10.dp))
                // The box is what the remote lands on; the text field itself only takes focus while typing.
                .focusProperties { canFocus = !editing }
                .onFocusChanged { boxFocused = it.isFocused }
                .onKeyEvent { e ->
                    val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                    if (ok && e.type == KeyEventType.KeyUp) editing = true
                    ok
                }
                .focusable()
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (value.isEmpty()) Text(placeholder, color = Palette.TextFaint, fontSize = 16.sp, maxLines = 1)
            BasicTextField(
                value = field,
                onValueChange = {
                    fieldState = it
                    if (it.text != value) onValueChange(it.text)
                },
                singleLine = true,
                interactionSource = interaction,
                textStyle = TextStyle(color = Palette.Text, fontSize = 16.sp),
                cursorBrush = SolidColor(Palette.Primary),
                visualTransformation = if (password && !typing) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onAny = {
                    onImeAction()
                    // "Next" walks the form; anything else (Done, Search, Go) closes the keyboard.
                    if (imeAction == ImeAction.Next) focusManager.moveFocus(FocusDirection.Down) else keyboard?.hide()
                }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(fieldFocus)
                    .focusProperties { canFocus = editing }
                    .onFocusChanged {
                        if (it.isFocused) hadFocus = true
                        else if (hadFocus) {
                            hadFocus = false
                            editing = false
                        }
                    }
                    .onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val sel = field.selection
                        when (e.key) {
                            Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Down)
                            Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
                            Key.DirectionLeft -> sel.collapsed && sel.start == 0 && focusManager.moveFocus(FocusDirection.Left)
                            Key.DirectionRight -> sel.collapsed && sel.end == field.text.length && focusManager.moveFocus(FocusDirection.Right)
                            Key.DirectionCenter -> { keyboard?.show(); true }
                            else -> false
                        }
                    },
            )
        }
    }
}

@Composable
fun ChannelLogo(url: String?, name: String, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    // Many panels point logos at dead hosts; fall back to initials instead of an empty box.
    var failed by remember(url) { mutableStateOf(false) }
    Box(
        modifier
            .size(width = size * 1.5f, height = size)
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0x14FFFFFF)),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isNullOrBlank() || failed) {
            Text(
                initials(name),
                fontSize = (size.value * 0.32f).sp,
                fontWeight = FontWeight.Bold,
                color = Palette.TextDim,
                maxLines = 1,
            )
        } else {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize().padding(3.dp),
            )
        }
    }
}

/** "UK: BBC One HD" -> "BO", "CineMania Gold 4K" -> "CG". */
fun initials(name: String): String {
    val cleaned = name.substringAfter(':', name).substringAfter('|', name.substringAfter(':', name))
    val words = cleaned.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotBlank() && it.lowercase() !in QUALITY_WORDS }
    return when {
        words.size >= 2 -> "${words[0].first()}${words[1].first()}".uppercase()
        words.size == 1 -> words[0].take(3).uppercase()
        else -> name.take(2).uppercase()
    }
}

private val QUALITY_WORDS = setOf("hd", "fhd", "uhd", "sd", "4k", "8k", "hevc", "tv", "the")

@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier, color: Color = Palette.Accent, height: Dp = 3.dp) {
    Box(modifier.height(height).clip(RoundedCornerShape(height)).background(Color(0x33FFFFFF))) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .clip(RoundedCornerShape(height))
                .background(color),
        )
    }
}

@Composable
fun Pill(text: String, modifier: Modifier = Modifier, color: Color = Palette.SurfaceHigh, textColor: Color = Palette.Text) {
    Box(
        modifier.clip(RoundedCornerShape(6.dp)).background(color).padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = textColor, maxLines = 1)
    }
}

@Composable
fun Dot(color: Color, modifier: Modifier = Modifier, size: Dp = 8.dp) {
    Box(modifier.size(size).clip(CircleShape).background(color))
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = Palette.TextDim,
        modifier = modifier.padding(vertical = 8.dp),
    )
}

@Composable
fun EmptyState(title: String, message: String? = null, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = Palette.Text)
        if (message != null) {
            Spacer(Modifier.height(8.dp))
            Text(message, style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim)
        }
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            action()
        }
    }
}

@Composable
fun MenuRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: ImageVector? = null,
    trailing: String? = null,
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
) {
    TvSurface(onClick = onClick, onLongClick = onLongClick, modifier = modifier.fillMaxWidth(), selected = selected) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, modifier = Modifier.size(22.dp), tint = if (selected) Palette.Primary else Palette.TextDim)
                Spacer(Modifier.width(14.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (trailing != null) {
                Spacer(Modifier.width(12.dp))
                Text(trailing, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim, maxLines = 1)
            }
        }
    }
}

@Composable
fun RowScope.Weight(weight: Float = 1f) = Spacer(Modifier.weight(weight))

/** Dark gradient-free scrim panel used by overlays. */
@Composable
fun Panel(modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(0.dp), content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(16.dp)).background(Palette.Surface.copy(alpha = 0.95f)).padding(padding),
        content = content,
    )
}

// ---- time helpers ----

// Not named `zone`: inside DateTimeFormatter extensions that would resolve to DateTimeFormatter.getZone() (null).
private val localZone: ZoneId get() = ZoneId.systemDefault()

@Composable
fun rememberTimeFormatter(): DateTimeFormatter {
    val ctx = LocalContext.current
    return remember { DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(ctx)) "HH:mm" else "h:mm a") }
}

fun DateTimeFormatter.epoch(sec: Long): String = format(Instant.ofEpochSecond(sec).atZone(localZone))

private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM")
fun dayLabel(sec: Long): String {
    val d = Instant.ofEpochSecond(sec).atZone(localZone).toLocalDate()
    val today = java.time.LocalDate.now(localZone)
    return when (d) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        today.plusDays(1) -> "Tomorrow"
        else -> dayFmt.format(d)
    }
}

fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun nowSec() = System.currentTimeMillis() / 1000

/**
 * Tracks the OK/Enter key: a short press fires on key-up, a long press fires once on the first
 * auto-repeat. A key-up whose key-down was delivered elsewhere (e.g. the press that opened this
 * screen) is ignored, so one press never triggers two screens.
 */
class OkPress {
    private var down = false
    private var long = false

    fun onDown(repeatCount: Int, onLong: () -> Unit) {
        if (repeatCount == 0) {
            down = true
            long = false
        } else if (repeatCount == 1 && down && !long) {
            long = true
            onLong()
        }
    }

    fun onUp(onShort: () -> Unit) {
        val fire = down && !long
        down = false
        long = false
        if (fire) onShort()
    }
}

/** On/off chip: filled with a check when selected. */
@Composable
fun ToggleChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onToggle: () -> Unit) {
    TvSurface(
        onClick = onToggle,
        modifier = modifier.height(40.dp),
        shape = RoundedCornerShape(20.dp),
        container = if (selected) Palette.PrimaryDeep else Palette.SurfaceHigh,
        focusedContainer = if (selected) Palette.Primary else Palette.SurfaceFocus,
        focusedScale = 1.05f,
    ) {
        Row(Modifier.fillMaxHeight().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (selected) {
                Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(label, style = MaterialTheme.typography.titleSmall)
        }
    }
}
