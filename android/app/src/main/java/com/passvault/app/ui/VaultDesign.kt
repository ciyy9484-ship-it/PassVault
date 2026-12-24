package com.passvault.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import com.passvault.app.App
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** PassVault 跨页面共享的 iOS 分组视觉令牌。 */
internal object VaultStyle {
    val edge = 16.dp
    val inset = 14.dp
    val touch = 48.dp
    val card = RoundedCornerShape(19.dp)
    val control = RoundedCornerShape(14.dp)
    val sheet = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val title = 19.sp
    val body = 16.sp
    val callout = 15.sp
    val caption = 13.sp
}

internal data class VaultPalette(
    val background: Color,
    val card: Color,
    val text: Color,
    val muted: Color,
    val soft: Color,
    val accent: Color,
    val onAccent: Color,
    val separator: Color,
    val field: Color,
    val off: Color,
    val danger: Color,
    val success: Color,
    val favorite: Color,
    val dark: Boolean,
)

private fun contrastRatio(first: Color, second: Color): Float {
    val light = maxOf(first.luminance(), second.luminance()) + 0.05f
    val dark = minOf(first.luminance(), second.luminance()) + 0.05f
    return light / dark
}

private fun Color.legibleOn(background: Color): Color {
    if (contrastRatio(this, background) >= 4.5f) return this
    val target = vaultContrastForeground(background)
    for (step in 1..20) {
        val ink = target.copy(alpha = step / 20f).compositeOver(this)
        if (contrastRatio(ink, background) >= 4.5f) return ink
    }
    return target
}

/** 选用实际填充色上的黑白高对比前景，避免主题色深浅变化后图标或文字失去可读性。 */
internal fun vaultContrastForeground(fill: Color): Color {
    return if (contrastRatio(Color.White, fill) >= contrastRatio(Color.Black, fill)) Color.White else Color.Black
}

internal fun vaultLegibleOn(foreground: Color, background: Color): Color {
    return foreground.legibleOn(background)
}

@Composable
internal fun vaultPalette(): VaultPalette {
    val scheme = MiuixTheme.colorScheme
    val primary = scheme.primary
    val dark = scheme.background.luminance() < 0.5f
    return remember(primary, dark) { vaultColors(primary, dark) }
}

internal fun vaultColors(primary: Color, dark: Boolean): VaultPalette {
    val background = if (dark) Color(0xFF101012) else Color(0xFFF5F5F7)
    val card = if (dark) Color(0xFF1C1C1E) else Color.White
    val text = if (dark) Color(0xFFF5F5F7) else Color(0xFF1C1C1E)
    val muted = if (dark) Color(0xFFB4B4BE) else Color(0xFF62626D)
    val soft = primary.copy(alpha = if (dark) 0.23f else 0.13f).compositeOver(card)
    val accent = primary.legibleOn(soft)
    return VaultPalette(
        background = background,
        card = card,
        text = text,
        muted = muted,
        soft = soft,
        accent = accent,
        onAccent = vaultContrastForeground(accent),
        separator = text.copy(alpha = if (dark) 0.18f else 0.12f),
        field = if (dark) Color(0xFF2C2C2E) else Color(0xFFF1F1F5),
        off = if (dark) Color(0xFF626267) else Color(0xFFCECED4),
        danger = if (dark) Color(0xFFFF817C) else Color(0xFFBD2721),
        success = if (dark) Color(0xFF70D79C) else Color(0xFF167847),
        favorite = if (dark) Color(0xFFFFBC46) else Color(0xFF985700),
        dark = dark,
    )
}

/** 不依赖 emoji 字体的公共线稿图标。 */
internal enum class VaultIcon(val path: String) {
    Key("M9 11A6.5 6.5 0 1 1 13 15L11 17H8V20H5V21H2.5V17.5ZM16 7.5H16.5"),
    Note("M14 2.5H7Q4.5 2.5 4.5 5V19Q4.5 21.5 7 21.5H17Q19.5 21.5 19.5 19V8L14 2.5V8H19M8.5 12H15.5M8.5 16H13"),
    Gear("M10 2H14L14.7 4.5L17 5.8L19.5 5.2L21.5 8.7L19.7 10.6V13.4L21.5 15.3L19.5 18.8L17 18.2L14.7 19.5L14 22H10L9.3 19.5L7 18.2L4.5 18.8L2.5 15.3L4.3 13.4V10.6L2.5 8.7L4.5 5.2L7 5.8L9.3 4.5ZM15.5 12A3.5 3.5 0 1 1 8.5 12A3.5 3.5 0 1 1 15.5 12Z"),
    Add("M4.5 12H19.5M12 4.5V19.5"),
    Sync("M4 9A8.5 8.5 0 0 1 20 9M20 4V9H15M20 15A8.5 8.5 0 0 1 4 15M4 20V15H9"),
    Search("M17.5 10.5A7 7 0 1 1 3.5 10.5A7 7 0 1 1 17.5 10.5ZM16 16L21 21"),
    Clear("M6 6L18 18M6 18L18 6"),
    Star("M12 2.3L15 8.6L22 9.6L17 14.5L18.2 21.3L12 18L5.8 21.3L7 14.5L2 9.6L9 8.6Z"),
    Link("M10 13.8A4.5 4.5 0 0 1 10 7.5L13.5 4A4.5 4.5 0 0 1 20 10.4L18 12.4M14 10.2A4.5 4.5 0 0 1 14 16.5L10.5 20A4.5 4.5 0 0 1 4 13.6L6 11.6"),
    Dice("M8 3H16Q21 3 21 8V16Q21 21 16 21H8Q3 21 3 16V8Q3 3 8 3ZM8 16H8.4M12 12H12.4M16 8H16.4"),
    Shield("M12 2L20 5.5V10Q20 18 12 22Q4 18 4 10V5.5ZM8.5 11.5L11 14L15.5 9.5"),
    Sort("M4 6H20M4 12H15M4 18H10"),
    Filter("M3 5H21L14 13V19L10 21V13Z"),
    More("M5 12H5.4M12 12H12.4M19 12H19.4"),
    Back("M15 4L7 12L15 20"),
    Next("M9 5L16 12L9 19"),
    Down("M5 9L12 16L19 9"),
    Check("M4 12L10 18L20 6"),
    Lock("M5 10H19Q21 10 21 12V19Q21 21 19 21H5Q3 21 3 19V12Q3 10 5 10ZM7 10V7A5 5 0 0 1 17 7V10M12 14V17"),
    Card("M5 4H19Q22 4 22 7V17Q22 20 19 20H5Q2 20 2 17V7Q2 4 5 4ZM2 9H22M6 15H10"),
    Bank("M2 9L12 3L22 9ZM5 12V17M12 12V17M19 12V17M3 21H21"),
    Id("M5 5H19Q22 5 22 8V16Q22 19 19 19H5Q2 19 2 16V8Q2 5 5 5ZM6 15Q8.5 12 11 15M10 10A1.5 1.5 0 1 1 7 10A1.5 1.5 0 1 1 10 10ZM14 10H18M14 14H17"),
    Screen("M3 4H21V17H3ZM12 17V21M8 21H16"),
    Server("M3 3H21V10H3ZM3 14H21V21H3ZM7 6.5H8M7 17.5H8"),
    Globe("M22 12A10 10 0 1 1 2 12A10 10 0 1 1 22 12ZM2 12H22M12 2Q4 12 12 22Q20 12 12 2Z"),
    Box("M3 7L12 2L21 7V17L12 22L3 17ZM3 7L12 12L21 7M12 12V22M7.5 4.5L16.5 9.5"),
    Cloud("M7 19A5 5 0 0 1 6 9A7 7 0 0 1 19.5 11A4 4 0 0 1 18 19Z"),
    Palette("M12 2A10 10 0 1 0 12 22Q16 22 14 18Q12 15 17 15Q22 15 22 11Q22 3 12 2ZM6 12H6.5M9 7H9.5M14 6H14.5M18 10H18.5"),
    Trash("M3 6H21M9 6V3H15V6M5 6L6 21H18L19 6M10 10V17M14 10V17"),
    Info("M22 12A10 10 0 1 1 2 12A10 10 0 1 1 22 12ZM12 11V17M12 7V7.5"),
    Export("M4 12V20H20V12M12 15V2M7 7L12 2L17 7"),
    Import("M4 14V20H20V14M12 2V15M7 10L12 15L17 10"),
    Clock("M22 12A10 10 0 1 1 2 12A10 10 0 1 1 22 12ZM12 6V12L16 15"),
    Edit("M4 15L16 3L21 8L9 20L3 21ZM13 6L18 11"),
    Copy("M8 8H21V21H8ZM4 16H3V3H16V4"),
    Eye("M2 12Q12 -3 22 12Q12 27 2 12ZM15 12A3 3 0 1 1 9 12A3 3 0 1 1 15 12Z"),
    Scan("M3 9V3H9M15 3H21V9M21 15V21H15M9 21H3V15M3 12H21"),
    Flash("M13 2L4 14H11L10 22L20 10H13Z"),
    Attach("M20 11L11 20A5.7 5.7 0 0 1 3 12L12 3A4 4 0 0 1 18 9L9 18A2.1 2.1 0 0 1 6 15L15 6"),
    Photo("M3 3H21V21H3ZM3 17L9 11L15 17L18 14L21 17M17 8A1 1 0 1 1 15 8A1 1 0 1 1 17 8Z"),
}

@Composable
internal fun VaultGlyph(icon: VaultIcon, tint: Color, modifier: Modifier = Modifier.size(22.dp), filled: Boolean = false) {
    val path = remember(icon) { PathParser().parsePathString(icon.path).toPath() }
    Canvas(modifier) {
        scale(size.minDimension / 24f, pivot = Offset.Zero) {
            drawPath(path, tint, style = if (filled) Fill else Stroke(1.85f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
internal fun VaultAction(icon: VaultIcon, label: String, enabled: Boolean = true,
    selected: Boolean = false, tint: Color = vaultPalette().accent, onClick: () -> Unit) {
    val c = vaultPalette()
    Box(Modifier.size(VaultStyle.touch).clip(CircleShape).clickable(enabled, role = Role.Button, onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        VaultGlyph(icon, if (!enabled) c.muted else if (selected) c.favorite else tint, Modifier.size(22.dp), filled = selected)
    }
}

@Composable
internal fun VaultBadge(icon: VaultIcon, tint: Color = vaultPalette().accent, size: Dp = 36.dp) {
    val c = vaultPalette()
    val bg = tint.copy(alpha = if (c.dark) 0.26f else 0.12f).compositeOver(c.card)
    Box(Modifier.size(size).background(bg, CircleShape), contentAlignment = Alignment.Center) {
        VaultGlyph(icon, tint.legibleOn(bg), Modifier.size(size * 0.54f))
    }
}

@Composable
internal fun VaultSection(text: String) {
    val c = vaultPalette()
    Text(text, fontSize = VaultStyle.caption, fontWeight = FontWeight.Medium, color = c.muted,
        modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 18.dp, bottom = 7.dp))
}

@Composable
internal fun VaultCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier.fillMaxWidth().clip(VaultStyle.card).background(vaultPalette().card)
            .then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)),
        content = content,
    )
}

@Composable
internal fun VaultDialog(show: Boolean, title: String, onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit) {
    if (!show) return
    val c = vaultPalette()
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            securePolicy = SecureFlagPolicy.Inherit,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(Modifier.matchParentSize().clickable(
                interactionSource = remember { MutableInteractionSource() }, indication = null,
                onClickLabel = "关闭", onClick = onDismissRequest,
            ))
            Column(
                Modifier.safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)
                    .widthIn(max = 430.dp).fillMaxWidth().heightIn(max = 680.dp)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent(PointerEventPass.Initial)
                                App.markActivity()
                            }
                        }
                    }
                    .clip(RoundedCornerShape(23.dp)).background(c.card),
            ) {
                Row(Modifier.fillMaxWidth().padding(start = VaultStyle.edge, end = 8.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontSize = VaultStyle.title, fontWeight = FontWeight.SemiBold,
                        color = c.text, modifier = Modifier.weight(1f))
                    VaultAction(VaultIcon.Clear, "关闭", onClick = onDismissRequest)
                }
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState())
                        .padding(horizontal = VaultStyle.edge, vertical = 4.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
internal fun VaultArrow(
    title: String,
    summary: String,
    icon: VaultIcon = VaultIcon.Clock,
    tint: Color = vaultPalette().accent,
    destructive: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val c = vaultPalette()
    val rowText = if (!enabled) c.muted else if (destructive) c.danger else c.text
    val rowMuted = if (enabled) c.muted else c.muted.copy(alpha = 0.65f)
    Row(
        Modifier.fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (!enabled) disabled() }
            .heightIn(min = 62.dp)
            .padding(horizontal = VaultStyle.inset, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        VaultBadge(icon, if (!enabled) c.muted else if (destructive) c.danger else tint, size = 34.dp)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = VaultStyle.body, fontWeight = FontWeight.Medium, color = rowText)
            if (summary.isNotBlank()) Text(summary, fontSize = VaultStyle.caption, color = rowMuted, modifier = Modifier.padding(top = 2.dp))
        }
        VaultGlyph(VaultIcon.Next, rowMuted, Modifier.size(17.dp))
    }
}

@Composable
internal fun VaultDivider() {
    Box(Modifier.fillMaxWidth().padding(start = 59.dp).heightIn(min = 0.5.dp).background(vaultPalette().separator))
}

@Composable
internal fun VaultSwitch(
    title: String,
    summary: String = "",
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val c = vaultPalette()
    val rowText = if (enabled) c.text else c.muted
    val rowMuted = if (enabled) c.muted else c.muted.copy(alpha = 0.65f)
    val track = if (checked) c.accent.copy(alpha = if (enabled) 1f else 0.55f) else c.off
    Row(
        Modifier.fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .heightIn(min = 62.dp)
            .padding(horizontal = VaultStyle.inset, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = VaultStyle.body, fontWeight = FontWeight.Medium, color = rowText)
            if (summary.isNotBlank()) Text(summary, fontSize = VaultStyle.caption, color = rowMuted, modifier = Modifier.padding(top = 2.dp))
        }
        Box(Modifier.size(48.dp, 29.dp).background(track, CircleShape).padding(2.dp)) {
            Box(Modifier.align(if (checked) Alignment.CenterEnd else Alignment.CenterStart).size(25.dp)
                .background(if (checked) c.onAccent else Color.White, CircleShape))
        }
    }
}

@Composable
internal fun VaultDropdown(title: String, summary: String, items: List<String>, selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit, enabled: Boolean = true) {
    var expanded by remember { mutableStateOf(false) }
    VaultArrow(
        title = title,
        summary = "${summary} · ${items.getOrNull(selectedIndex).orEmpty()}",
        enabled = enabled,
        onClick = { expanded = true },
    )
    VaultDialog(show = expanded, title = title, onDismissRequest = { expanded = false }) {
        items.forEachIndexed { index, item ->
            Row(
                Modifier.fillMaxWidth().selectable(index == selectedIndex, enabled = enabled, role = Role.RadioButton) {
                    expanded = false
                    onSelectedIndexChange(index)
                }.heightIn(min = VaultStyle.touch).padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(item, color = if (index == selectedIndex) vaultPalette().accent else vaultPalette().text,
                    fontSize = VaultStyle.callout, modifier = Modifier.weight(1f))
                if (index == selectedIndex) VaultGlyph(VaultIcon.Check, vaultPalette().accent, Modifier.size(18.dp))
            }
        }
    }
}


@Composable
internal fun VaultSearch(value: String, hint: String, onChange: (String) -> Unit) {
    val c = vaultPalette()
    BasicTextField(value, onChange, modifier = Modifier.padding(horizontal = VaultStyle.edge, vertical = 4.dp).fillMaxWidth()
        .clip(VaultStyle.control).background(c.card), textStyle = TextStyle(fontSize = VaultStyle.callout, color = c.text),
        singleLine = true, cursorBrush = SolidColor(c.accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions.Default, decorationBox = { input ->
            Row(Modifier.heightIn(min = VaultStyle.touch).padding(start = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                VaultGlyph(VaultIcon.Search, c.muted, Modifier.size(20.dp))
                Box(Modifier.weight(1f).padding(horizontal = 9.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(hint, color = c.muted, fontSize = VaultStyle.callout, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    input()
                }
                if (value.isNotEmpty()) VaultAction(VaultIcon.Clear, "清空搜索") { onChange("") }
            }
        })
}

@Composable
internal fun VaultTextField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier, label: String = "",
    useLabelAsPlaceholder: Boolean = false, singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailingIcon: (@Composable (() -> Unit))? = null, textStyle: TextStyle = TextStyle(fontSize = VaultStyle.body),
) {
    val c = vaultPalette()
    top.yukonga.miuix.kmp.basic.TextField(value, onValueChange, modifier = modifier.fillMaxWidth().clip(VaultStyle.control).background(c.field),
        label = label, useLabelAsPlaceholder = useLabelAsPlaceholder, singleLine = singleLine,
        visualTransformation = visualTransformation, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        trailingIcon = trailingIcon, textStyle = TextStyle(color = c.text).merge(textStyle))
}

@Composable
internal fun VaultTextField(
    value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, modifier: Modifier = Modifier, label: String = "",
    useLabelAsPlaceholder: Boolean = false, singleLine: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default, keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailingIcon: (@Composable (() -> Unit))? = null, textStyle: TextStyle = TextStyle(fontSize = VaultStyle.body),
) {
    val c = vaultPalette()
    top.yukonga.miuix.kmp.basic.TextField(value, onValueChange, modifier = modifier.fillMaxWidth().clip(VaultStyle.control).background(c.field),
        label = label, useLabelAsPlaceholder = useLabelAsPlaceholder, singleLine = singleLine,
        visualTransformation = visualTransformation, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        trailingIcon = trailingIcon, textStyle = TextStyle(color = c.text).merge(textStyle))
}

@Composable
internal fun VaultButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val c = vaultPalette()
    Box(
        modifier.heightIn(min = VaultStyle.touch)
            .clip(VaultStyle.control)
            .background(if (enabled) c.soft else c.field)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (enabled) c.accent else c.muted,
            fontSize = VaultStyle.callout,
            fontWeight = FontWeight.Medium,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun VaultHeader(
    title: String,
    largeTitle: String = "",
    navigationIcon: @Composable (() -> Unit)? = null,
    actions: @Composable (() -> Unit)? = null,
) {
    val c = vaultPalette()
    Column(Modifier.fillMaxWidth().background(c.background).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            navigationIcon?.invoke()
            Text(
                title,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                fontSize = VaultStyle.title,
                fontWeight = FontWeight.SemiBold,
                color = c.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            actions?.invoke()
        }
        if (largeTitle.isNotBlank()) {
            Text(
                largeTitle,
                modifier = Modifier.padding(horizontal = VaultStyle.edge, vertical = 6.dp),
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = c.text,
            )
        }
    }
}
