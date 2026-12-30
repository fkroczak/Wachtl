package de.wachtl.scan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Macht ein Element antippbar und meldet zurück, ob es gerade gedrückt wird.
 *
 * Jedes Bedienelement färbt sich beim Drücken selbst um. Das ist Absicht: So ist die
 * Rückmeldung sichtbar, unabhängig davon, welches Theme gerade gilt.
 */
@Composable
fun pressable(
    enabled: Boolean = true,
    onClick: () -> Unit,
): Pair<Modifier, State<Boolean>> {
    val interaction = remember { MutableInteractionSource() }
    val pressed = interaction.collectIsPressedAsState()
    val modifier = Modifier.clickable(
        interactionSource = interaction,
        indication = null,
        enabled = enabled,
        onClick = onClick,
    )
    return modifier to pressed
}

/** Weiße Karte mit Innenabstand. Mit [onClick] wird sie antippbar und zeigt das auch. */
@Composable
fun Card(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (onClick == null) {
        Column(
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(W.Radius))
                .background(W.Card)
                .padding(W.Pad),
            content = content,
        )
    } else {
        val (click, pressed) = pressable(onClick = onClick)
        val isPressed by pressed
        Column(
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(W.Radius))
                .background(if (isPressed) W.CardPressed else W.Card)
                .then(click)
                .padding(W.Pad),
            content = content,
        )
    }
}

@Composable
fun SectionTitle(label: String, meta: String? = null, metaColor: Color = W.Muted) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label.uppercase(),
            color = W.Muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
        )
        meta?.let { Text(it, color = metaColor, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
fun Badge(text: String, fg: Color, bg: Color) {
    Text(
        text,
        color = fg,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(7.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    )
}

@Composable
fun IconBox(
    fg: Color,
    bg: Color,
    size: Int = 36,
    text: String? = null,
    content: @Composable () -> Unit = {},
) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size / 3).dp)).background(bg),
        contentAlignment = Alignment.Center,
    ) {
        if (text != null) {
            Text(text, color = fg, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        } else {
            content()
        }
    }
}

/** Zeile einer Liste. Mit [onClick] antippbar, mit sichtbarem Druckzustand. */
@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    leading: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val (click, pressed) = if (onClick != null) pressable(onClick = onClick)
    else Modifier to remember { androidx.compose.runtime.mutableStateOf(false) }
    val isPressed by pressed
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (isPressed) W.CardPressed else Color.Transparent)
            .then(click)
            .heightIn(min = 56.dp)
            .padding(horizontal = W.Pad, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            subtitle?.let {
                Text(it, color = W.Muted, fontSize = 13.sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
            }
        }
        trailing?.invoke()
        if (onClick != null && trailing == null) {
            Text("›", color = W.Muted, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun ListGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(W.Radius)).background(W.Card),
        content = content,
    )
}

@Composable
fun Divider() {
    Box(Modifier.fillMaxWidth().padding(start = W.Pad).height(1.dp).background(W.Line))
}

/** Reihe von Auswahlknöpfen. Der gewählte ist blau, der gedrückte dunkler. */
@Composable
fun ChipRow(items: List<String>, selected: Int = 0, onSelect: (Int) -> Unit = {}) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, label ->
            val on = i == selected
            val (click, pressed) = pressable { onSelect(i) }
            val isPressed by pressed
            val bg = when {
                on && isPressed -> W.BluePressed
                on -> W.Blue
                isPressed -> W.BgPressed
                else -> W.Bg
            }
            Text(
                label,
                color = if (on) Color.White else W.Ink,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bg)
                    .then(click)
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 14.dp)
                    .wrapContentHeight(Alignment.CenterVertically),
            )
        }
    }
}

/** Blaue Hauptaktion. */
@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val (click, pressed) = pressable(enabled = enabled, onClick = onClick)
    val isPressed by pressed
    Text(
        text,
        color = Color.White,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                when {
                    !enabled -> W.BlueDisabled
                    isPressed -> W.BluePressed
                    else -> W.Blue
                }
            )
            .then(click)
            .heightIn(min = 50.dp)
            .padding(horizontal = 12.dp)
            .wrapContentHeight(Alignment.CenterVertically),
        textAlign = TextAlign.Center,
    )
}

/** Zweitrangige Aktion neben der blauen Hauptaktion. */
@Composable
fun SecondaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    val (click, pressed) = pressable(enabled = enabled, onClick = onClick)
    val isPressed by pressed
    Text(
        text,
        color = if (enabled) W.Ink else W.Muted,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isPressed && enabled) W.BgPressed else W.Bg)
            .border(1.dp, W.Line, RoundedCornerShape(12.dp))
            .then(click)
            .heightIn(min = 50.dp)
            .padding(horizontal = 12.dp)
            .wrapContentHeight(Alignment.CenterVertically),
        textAlign = TextAlign.Center,
    )
}

/** Antippbarer Port, öffnet den Browser. */
@Composable
fun PortChip(label: String, clickable: Boolean, onClick: () -> Unit) {
    val (click, pressed) = pressable(enabled = clickable, onClick = onClick)
    val isPressed by pressed
    val fg = if (clickable) W.Blue else W.Muted
    val bg = when {
        !clickable -> Color(0xFFF6F7F9)
        isPressed -> Color(0xFFC9DCFA)
        else -> Color(0xFFEAF1FE)
    }
    val border = if (clickable) Color(0xFFBCD3F7) else Color(0xFFE1E5EA)
    Text(
        label,
        color = fg,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(10.dp))
            .then(if (clickable) click else Modifier)
            .heightIn(min = 40.dp)
            .padding(horizontal = 12.dp)
            .wrapContentHeight(Alignment.CenterVertically),
    )
}

/** Hinweis, wenn ein Bereich noch nichts anzeigen kann. */
@Composable
fun Hint(title: String, text: String) {
    Column(
        Modifier.fillMaxSize().padding(W.Pad * 2),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, color = W.Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(text, color = W.Muted, fontSize = 14.sp, lineHeight = 20.sp,
            textAlign = TextAlign.Center)
    }
}

/** Hinweis, dass ein Screen noch Beispieldaten zeigt. */
@Composable
fun DemoNote(text: String) {
    Row(
        Modifier.fillMaxWidth().background(W.WarnBg).padding(horizontal = W.Pad, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Beispieldaten.", color = W.Warn, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text(text, color = W.Warn, fontSize = 12.sp)
    }
}

/** Kurze Rückmeldung am unteren Rand, dass eine Aktion ausgeführt wurde. */
@Composable
fun ActionNote(text: String, isError: Boolean = false) {
    Text(
        text,
        color = if (isError) W.Bad else Color.White,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isError) W.BadBg else W.Ink)
            .padding(horizontal = W.Pad, vertical = 12.dp),
    )
}
