package de.wachtl.scan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Icon

/** Kopf: Titel, Unterzeile, optionale Aktion und darunter die Segment-Leiste. */
@Composable
fun Header(
    title: String,
    subtitle: String,
    action: Pair<String, () -> Unit>? = null,
    segments: List<String> = emptyList(),
    selectedSegment: Int = 0,
    onSegment: (Int) -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(W.Ink)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = W.Touch),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(W.Blue),
                contentAlignment = Alignment.Center,
            ) { Icon(WachtlMark, contentDescription = "Wachtl", tint = Color.White, modifier = Modifier.size(18.dp)) }
            Column(Modifier.weight(1f)) {
                Text(title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Black,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, color = W.HeaderSub, fontSize = 12.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (action != null) {
                Text(
                    action.first,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(W.Blue)
                        .clickable { action.second() }
                        .heightIn(min = 40.dp)
                        .padding(horizontal = 14.dp)
                        .wrapContentHeight(Alignment.CenterVertically),
                )
            }
        }
        if (segments.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(W.Seg)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                segments.forEachIndexed { i, name ->
                    val on = i == selectedSegment
                    Text(
                        name,
                        color = if (on) W.Ink else Color(0xFFCDD2D8),
                        fontSize = 13.sp,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (on) Color.White else Color.Transparent)
                            .clickable { onSegment(i) }
                            .heightIn(min = 36.dp)
                            .wrapContentHeight(Alignment.CenterVertically),
                    )
                }
            }
        }
    }
}

/** Untere Navigation mit vier Bereichen. */
@Composable
fun TabBar(tabs: List<Pair<String, ImageVector>>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(W.Card)
            .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 10.dp),
    ) {
        tabs.forEachIndexed { i, (label, icon) ->
            val on = i == selected
            Column(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(i) }
                    .heightIn(min = 52.dp)
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier
                        .size(width = 56.dp, height = 30.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(if (on) W.InfoBg else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = if (on) W.Blue else W.Muted,
                        modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.height(3.dp))
                Text(label, color = if (on) W.Blue else W.Muted, fontSize = 12.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold)
            }
        }
    }
}
