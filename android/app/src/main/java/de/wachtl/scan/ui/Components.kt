package de.wachtl.scan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Weiße Karte – der Grundbaustein aller Screens. */
@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(W.Radius))
            .background(W.Card)
            .padding(14.dp),
        content = content,
    )
}

/** Überschrift einer Gruppe, optional mit Zusatz rechts. */
@Composable
fun SectionTitle(label: String, meta: String? = null, metaColor: Color = W.Muted) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label.uppercase(),
            color = W.Muted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.7.sp,
            modifier = Modifier.weight(1f),
        )
        if (meta != null) Text(meta, color = metaColor, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

/** Farbiges Etikett für einen Zustand. */
@Composable
fun Badge(text: String, fg: Color, bg: Color) {
    Text(
        text.uppercase(),
        color = fg,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.4.sp,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Quadratisches Symbolfeld links in einer Zeile. */
@Composable
fun IconBox(fg: Color, bg: Color, size: Int = 36, text: String? = null, content: @Composable () -> Unit = {}) {
    Box(
        Modifier
            .size(size.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        if (text != null) Text(text, color = fg, fontSize = 13.sp, fontWeight = FontWeight.Black) else content()
    }
}

/** Eine Zeile in einer Listen-Gruppe. */
@Composable
fun ListRow(
    title: String,
    subtitle: String? = null,
    leading: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 60.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, color = W.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, color = W.Muted, fontSize = 13.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing?.invoke()
    }
}

/** Mehrere Zeilen als eine weiße Gruppe mit Trennlinien. */
@Composable
fun ListGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(W.Radius))
            .background(W.Card),
        content = content,
    )
}

@Composable
fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFEEF0F3)))
}

/** Filterleiste, waagerecht scrollbar. */
@Composable
fun ChipRow(items: List<String>, selected: Int = 0, onSelect: (Int) -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEachIndexed { i, label ->
            val on = i == selected
            Text(
                label,
                color = if (on) Color.White else Color(0xFF3F444A),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (on) W.Blue else W.Card)
                    .then(if (on) Modifier else Modifier.border(1.dp, Color(0xFFE1E5EA), RoundedCornerShape(999.dp)))
                    .clickable { onSelect(i) }
                    .heightIn(min = 36.dp)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

/** Blaue Hauptaktion. */
@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text,
        color = Color.White,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) W.Blue else Color(0xFF9DB9E6))
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 50.dp)
            .wrapContentHeight(Alignment.CenterVertically),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

/** Zweitrangige Aktion neben der blauen Hauptaktion. */
@Composable
fun SecondaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        text,
        color = if (enabled) W.Ink else W.Muted,
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(W.Bg)
            .border(1.dp, W.Line, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 50.dp)
            .wrapContentHeight(Alignment.CenterVertically),
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    )
}

/** Antippbarer Port, öffnet den Browser. */
@Composable
fun PortChip(label: String, clickable: Boolean, onClick: () -> Unit) {
    val fg = if (clickable) W.Blue else W.Muted
    val bg = if (clickable) Color(0xFFEAF1FE) else Color(0xFFF6F7F9)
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
            .then(if (clickable) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 40.dp)
            .padding(horizontal = 12.dp)
            .wrapContentHeight(Alignment.CenterVertically),
    )
}

/** Hinweis, dass ein Screen noch Beispieldaten zeigt. */
@Composable
fun DemoNote(text: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Beispieldaten.", color = W.Ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text(text, color = W.Muted, fontSize = 12.sp)
    }
}
