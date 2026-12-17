package app.nightstand.ui

import app.nightstand.i18n.T

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nightstand.core.WidgetKind

/** Add, remove and reorder the widgets of one stack. Used on StandBy and in the settings app. */
@Composable
fun StackEditorList(stack: List<WidgetKind>, onChange: (List<WidgetKind>) -> Unit, modifier: Modifier = Modifier) {
    val others = WidgetKind.entries.filter { it !in stack }
    Column(modifier.verticalScroll(rememberScrollState())) {
        if (stack.isEmpty()) {
            Text(T("This stack is empty. Add a widget below."), color = Dim, fontSize = 15.sp, modifier = Modifier.padding(4.dp))
        }
        stack.forEachIndexed { i, kind ->
            EditorRow(
                label = kind.label,
                included = true,
                onToggle = { onChange(stack - kind) },
                onUp = if (i > 0) ({ onChange(stack.toMutableList().apply { add(i - 1, removeAt(i)) }) }) else null,
                onDown = if (i < stack.lastIndex) ({ onChange(stack.toMutableList().apply { add(i + 1, removeAt(i)) }) }) else null,
            )
        }
        if (others.isNotEmpty()) {
            Text(
                T("More widgets"),
                color = Dim,
                fontSize = 14.sp,
                modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 4.dp),
            )
            others.forEach { kind ->
                EditorRow(kind.label, included = false, onToggle = { onChange(stack + kind) }, onUp = null, onDown = null)
            }
        }
    }
}

@Composable
private fun EditorRow(
    label: String,
    included: Boolean,
    onToggle: () -> Unit,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(CardColorHigh)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(if (included) Color(0xFFFF5A4E) else Color(0xFF34C759))
                .noRippleClickable(onToggle),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.size(width = 12.dp, height = 2.5.dp).background(Color.White))
            if (!included) Box(Modifier.size(width = 2.5.dp, height = 12.dp).background(Color.White))
        }
        Spacer(Modifier.width(12.dp))
        Text(label, color = Color.White, fontSize = 17.sp, modifier = Modifier.weight(1f))
        if (included) {
            ArrowButton(up = true, onClick = onUp)
            ArrowButton(up = false, onClick = onDown)
        }
    }
}

@Composable
private fun ArrowButton(up: Boolean, onClick: (() -> Unit)?) {
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .then(if (onClick != null) Modifier.noRippleClickable(onClick) else Modifier)
            .padding(8.dp),
    ) {
        Glyph(
            GlyphType.CHEVRON_DOWN,
            Modifier.fillMaxSize().rotate(if (up) 180f else 0f),
            if (onClick != null) Color.White else Faint,
        )
    }
}
