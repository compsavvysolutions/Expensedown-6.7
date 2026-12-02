@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.compsavvy.expensedown.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.compsavvy.expensedown.core.TextIngest
import com.compsavvy.expensedown.data.UserPrefs
import com.compsavvy.expensedown.ui.*
import com.compsavvy.expensedown.ui.theme.*
import com.compsavvy.expensedown.voice.*
import kotlinx.coroutines.delay

fun hasMic(ctx: Context): Boolean =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** Big animated microphone with live level rings, status line and the words heard so far. */
@Composable
fun VoicePanel(session: VoiceSession, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val st = session.state
    val listening = st is VState.Listening
    val pulse by rememberInfiniteTransition(label = "vp").animateFloat(
        1f, 1.1f, infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "vpScale"
    )
    val ring by animateFloatAsState(if (listening) 1f + session.level * 0.55f else 1f, tween(120), label = "vpRing")

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(170.dp), contentAlignment = Alignment.Center) {
            if (listening) {
                Box(Modifier.size(150.dp).scale(ring * pulse).clip(CircleShape).background(Mint.copy(alpha = 0.16f)))
                Box(Modifier.size(118.dp).scale(ring).clip(CircleShape).background(Mint.copy(alpha = 0.28f)))
            }
            Box(
                Modifier.size(92.dp).clip(CircleShape)
                    .background(if (listening) Brush.linearGradient(listOf(Mint, Color(0xFF14C98E))) else HeaderBrush)
                    .clickable(onClick = onToggle),
                contentAlignment = Alignment.Center
            ) {
                if (st is VState.Processing) CircularProgressIndicator(color = Color.White, modifier = Modifier.size(36.dp))
                else Icon(if (listening) Icons.Rounded.Stop else Icons.Rounded.Mic, "Microphone", Modifier.size(44.dp), tint = Color.White)
            }
        }
        Text(
            when (st) {
                is VState.Idle -> "Tap the mic and speak"
                is VState.Listening -> "Listening… tap to finish"
                is VState.Processing -> "Understanding…"
                is VState.Done -> "Saved ✓  Tap to add another"
                is VState.Failed -> st.message
            },
            fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, fontSize = 15.sp,
            color = if (st is VState.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
        if (session.partial.isNotBlank()) {
            Spacer(Modifier.height(12.dp))
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("“${session.partial}”", fontSize = 17.sp, textAlign = TextAlign.Center)
                VoiceLanguages.script(session.partial)?.let {
                    Text("Language detected: $it", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

@Composable
fun VoiceScreen(vm: AppViewModel, go: (String) -> Unit) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val pending by vm.pending.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val session = remember { VoiceSession(ctx, scope, false) { o -> vm.showCenter(TextIngest.message(o)) } }
    DisposableEffect(Unit) { onDispose { session.release() } }

    var granted by remember { mutableStateOf(hasMic(ctx)) }
    val lang = s.voiceLang.ifBlank { null }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        if (ok) session.start(lang) else vm.toast("Allow the microphone to use voice entry")
    }
    val dialog = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val heard = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!heard.isNullOrBlank()) session.submit(heard)
    }
    var typed by remember { mutableStateOf("") }
    fun openGoogleWindow() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Say your expense")
        lang?.let { i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
        try { dialog.launch(i) } catch (e: Exception) { vm.toast("Google voice window is not available on this phone") }
    }
    fun toggle() {
        when {
            session.state is VState.Listening -> session.stop()
            session.state is VState.Processing -> {}
            granted -> session.start(lang)
            else -> perm.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Voice entry", "Speak your expense in any language", trailing = {
            IconButton({ go("voicehelp") }) { Icon(Icons.Rounded.HelpOutline, "Voice help", tint = Color.White) }
        })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            AppCard {
                Text("Language", fontWeight = FontWeight.Bold)
                Text(
                    "Auto-detect listens for English and Indian languages. Pick one if recognition keeps choosing the wrong language.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    VoiceLanguages.all.forEach { (tag, label) ->
                        FilterChip(s.voiceLang == tag, { vm.updateSettings { it.copy(voiceLang = tag) } }, { Text(label) })
                    }
                }
            }
            AppCard {
                VoicePanel(session, onToggle = { toggle() })
                Spacer(Modifier.height(10.dp))
                val st = session.state
                OutlinedButton(
                    { openGoogleWindow() }, Modifier.fillMaxWidth().height(46.dp), shape = RoundedCornerShape(14.dp),
                    border = if (st is VState.Failed && st.languageIssue) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else ButtonDefaults.outlinedButtonBorder(true)
                ) {
                    Icon(Icons.Rounded.RecordVoiceOver, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                    Text("Use Google voice window (best for Marathi)", maxLines = 1, fontSize = 13.sp)
                }
            }
            AppCard {
                Text("Or type / paste", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    typed, { typed = it }, Modifier.fillMaxWidth(), minLines = 2,
                    placeholder = { Text("डी मार्ट मध्ये ३०० रुपये खर्च केले") }
                )
                Spacer(Modifier.height(8.dp))
                Button({ session.submit(typed); typed = "" }, Modifier.fillMaxWidth().height(46.dp), enabled = typed.isNotBlank(), shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Add entry")
                }
            }
            if (pending.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Amber.copy(alpha = 0.16f))
                        .clickable { go("review") }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.FactCheck, null, tint = Amber)
                    Spacer(Modifier.width(12.dp))
                    Text("${pending.size} entries waiting for approval", Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    Text("Review ›", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }
            AppCard {
                Text("Try saying", fontWeight = FontWeight.Bold)
                listOf(
                    "“Lunch two hundred fifty rupees”",
                    "“Petrol 500 and auto 60”",
                    "“आज चाय पर बीस रुपये खर्च किए”",
                    "“डी मार्ट मध्ये तीनशे रुपये खर्च केले”",
                    "“पगार पन्नास हजार मिळाले” (income)"
                ).forEach { Text(it, Modifier.padding(top = 6.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

@Composable
fun VoiceHelpScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Voice & lock-screen setup", "Record an expense without unlocking", onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            AppCard {
                Text("How it works", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "“Expence Voice” opens a small voice screen on top of the lock screen. You speak, the entry is saved as " +
                        "waiting for approval, and the screen closes. Nothing from your account is shown while the phone is locked. " +
                        "Open ExpenceDown later and approve the entries in Review.",
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(10.dp))
                Button({ ctx.startActivity(android.content.Intent(ctx, VoiceCaptureActivity::class.java)) }, shape = RoundedCornerShape(14.dp)) {
                    Icon(Icons.Rounded.Mic, null); Spacer(Modifier.width(8.dp)); Text("Try it now")
                }
            }
            Step("1", "Quick Settings tile (fastest)", "Swipe down twice → tap the pencil/Edit icon → drag “Expence Voice” into your tiles. Tap it, even from the lock screen.")
            Step("2", "Voice icon and shortcut", "Find the second app icon “Expence Voice” and add it to your home screen. Long-press the ExpenceDown icon for a “Voice expense” shortcut.")
            Step("3", "Say “Expence” to Google Assistant", "Google Assistant → profile picture → Settings → Routines → New. Starter: “When I say” → Expence. Action: “Open an app” → Expence Voice. On some phones Assistant asks you to unlock first.")
            Step("4", "Microphone permission", "Open the Voice tab once and allow the microphone, so the lock-screen screen can start recording immediately.")
            Step("5", "Marathi / other languages not working?", "Tap “Use Google voice window” on the Voice screen. Also make sure the Google app is installed and updated, and add the language below.")
            Step("6", "More languages", "Phone Settings → Google → Settings for Google apps → Search, Assistant & Voice → Voice → Languages. Add every language you speak for best auto-detection.")
            AppCard {
                Text("Why not an always-listening wake word?", fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Android does not allow ordinary apps to listen to the microphone all day, and doing so would drain the battery " +
                        "and raise privacy warnings. The Assistant routine in step 3 gives the same hands-free result safely.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun Step(no: String, title: String, body: String) {
    AppCard {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                Text(no, color = Color.White, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, fontWeight = FontWeight.Bold)
                Text(body, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** Content of the lock-screen capture activity: listens at once, saves for approval, shows the result, closes. */
@Composable
fun QuickVoiceCard(onClose: () -> Unit, openApp: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val lang = remember { UserPrefs.get(ctx).value.voiceLang.ifBlank { null } }
    val session = remember { VoiceSession(ctx, scope, true) { } }
    var granted by remember { mutableStateOf(hasMic(ctx)) }
    var denied by remember { mutableStateOf(false) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        denied = !ok
    }
    DisposableEffect(Unit) { onDispose { session.release() } }
    LaunchedEffect(granted) {
        if (granted) session.start(lang) else perm.launch(Manifest.permission.RECORD_AUDIO)
    }
    val st = session.state
    LaunchedEffect(st) {
        if (st is VState.Done) {
            delay(3200)
            onClose()
        }
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onClose() },
        contentAlignment = Alignment.Center
    ) {
        if (st is VState.Done) {
            CenterMessageCard(TextIngest.message(st.outcome))
        } else {
            Card(
                Modifier.fillMaxWidth(0.9f).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { },
                shape = RoundedCornerShape(30.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("ExpenceDown • Voice", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                    Spacer(Modifier.height(8.dp))
                    if (denied) {
                        Text("Microphone permission is needed. Open ExpenceDown once and allow the microphone.", textAlign = TextAlign.Center)
                        Spacer(Modifier.height(10.dp))
                        Button(openApp) { Text("Open ExpenceDown") }
                    } else {
                        VoicePanel(session, onToggle = {
                            if (session.state is VState.Listening) session.stop() else if (granted) session.start(lang)
                        })
                        Spacer(Modifier.height(6.dp))
                        Text("Saved for your approval – nothing is shown from your account.", fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                    TextButton(onClose) { Text("Close") }
                }
            }
        }
    }
}
