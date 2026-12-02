package com.compsavvy.expensedown.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.compsavvy.expensedown.core.CenterMessage
import com.compsavvy.expensedown.ui.theme.Amber
import com.compsavvy.expensedown.ui.theme.IncomeGreen
import kotlinx.coroutines.delay

@Composable
fun CenterMessageCard(m: CenterMessage, modifier: Modifier = Modifier) {
    val pop = remember { Animatable(0.6f) }
    LaunchedEffect(m) {
        pop.snapTo(0.6f)
        pop.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 250f))
    }
    Card(
        modifier.fillMaxWidth(0.86f),
        shape = RoundedCornerShape(30.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 12.dp)
    ) {
        Column(Modifier.padding(24.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(72.dp).scale(pop.value).clip(CircleShape)
                    .background((if (m.ok) IncomeGreen else Amber).copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) { Text(if (m.ok) "✅" else "⚠️", fontSize = 36.sp) }
            Spacer(Modifier.height(14.dp))
            Text(m.title, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, textAlign = TextAlign.Center)
            m.lines.forEach { Text(it, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp)) }
            if (m.footer.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(m.footer, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
}

/** Dim overlay with a message in the middle of the screen. Disappears by itself after a few seconds or on tap. */
@Composable
fun CenterMessageHost(msg: CenterMessage?, onDismiss: () -> Unit) {
    var last by remember { mutableStateOf<CenterMessage?>(null) }
    LaunchedEffect(msg) {
        if (msg != null) {
            last = msg
            delay(3400)
            onDismiss()
        }
    }
    val shown = msg ?: last
    AnimatedVisibility(msg != null, enter = fadeIn() + scaleIn(initialScale = 0.85f), exit = fadeOut() + scaleOut(targetScale = 0.9f)) {
        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() },
            contentAlignment = Alignment.Center
        ) { if (shown != null) CenterMessageCard(shown) }
    }
}
