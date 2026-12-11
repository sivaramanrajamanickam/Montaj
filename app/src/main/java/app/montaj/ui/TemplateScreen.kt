package app.montaj.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import app.montaj.render.CaptionRenderer
import app.montaj.template.Template

@UnstableApi
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplateScreen(vm: MontajViewModel) {
    Scaffold(
        containerColor = Ink,
        topBar = {
            TopAppBar(
                title = { Text("Pick a style") },
                navigationIcon = { IconButton(onClick = { vm.screen = Screen.PICK }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Ink),
            )
        },
        bottomBar = {
            Surface(color = Panel) {
                Button(
                    onClick = { vm.screen = Screen.EDITOR },
                    enabled = vm.template != null && vm.clips.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                    contentPadding = PaddingValues(vertical = 16.dp),
                ) {
                    Icon(Icons.Default.Movie, null); Spacer(Modifier.width(8.dp)); Text("Create my montage")
                }
            }
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("You can change the style, music and transitions any time in the editor.", color = Muted)
            }
            items(vm.templates, key = { it.id }) { t ->
                TemplateCard(t, selected = vm.template?.id == t.id) { vm.template = t }
            }
        }
    }
}

@Composable
fun TemplateCard(t: Template, selected: Boolean, onClick: () -> Unit) {
    val accent = Color(CaptionRenderer.parseColor(t.accentColor))
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Panel)
            .border(2.dp, if (selected) accent else Color.Transparent, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(width = 96.dp, height = 54.dp).clip(RoundedCornerShape(12.dp))
                .background(Brush.linearGradient(listOf(accent, accent.copy(alpha = 0.25f)))),
            contentAlignment = Alignment.Center,
        ) { Text(t.name.take(1), style = MaterialTheme.typography.headlineMedium, color = Color.Black) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(t.name, style = MaterialTheme.typography.titleMedium)
            Text(t.description, color = Muted, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Tag("${formatSeconds(t.photoDurationMs)} per photo")
                Tag(if (t.transitionPool.isEmpty()) t.transition.label else "${t.transitionPool.distinct().size} transitions")
                if (t.pacing.distinct().size > 1) Tag("Dynamic pace")
                if (t.kenBurns) Tag("Zoom")
            }
        }
        if (selected) Icon(Icons.Default.CheckCircle, "Selected", tint = accent)
    }
}

@Composable
fun Tag(text: String) {
    Text(
        text,
        Modifier.background(PanelHigh, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 3.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = Color(0xFFCFCFD8),
    )
}
