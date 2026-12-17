package dev.anilbeesetti.nextplayer.settings.screens.appearance

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import dev.anilbeesetti.nextplayer.core.ui.identity.AppIdentity

@Composable
internal fun AppIdentityDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(AppIdentity.icon(context)) }
    var nameIndex by remember { mutableStateOf(AppIdentity.nameIndex(context)) }
    val original = remember { context.applicationInfo.loadUnbadgedIcon(context.packageManager).toBitmap(192, 192).asImageBitmap() }
    val shape = RoundedCornerShape(16.dp)
    val accent = MaterialTheme.colorScheme.primary

    @Composable
    fun Tile(id: String, content: @Composable () -> Unit) {
        Box(
            Modifier
                .size(64.dp)
                .then(if (selected == id) Modifier.border(3.dp, accent, shape) else Modifier)
                .padding(5.dp)
                .clip(shape)
                .clickable {
                    selected = id
                    AppIdentity.apply(context, id, nameIndex)
                },
        ) { content() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("App icon & name") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val tiles = listOf<AppIdentity.Choice?>(null) + AppIdentity.choices
                tiles.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        row.forEach { choice ->
                            if (choice == null) {
                                Tile("original") { Image(original, "Original", Modifier.size(54.dp)) }
                            } else {
                                Tile(choice.id) {
                                    // Adaptive layers are 108dp with a 72dp visible area.
                                    Image(painterResource(choice.background), null, Modifier.size(54.dp))
                                    Image(painterResource(choice.foreground), choice.id, Modifier.size(54.dp).scale(1.5f))
                                }
                            }
                        }
                    }
                }
                AppIdentity.names.forEachIndexed { index, label ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                nameIndex = index
                                AppIdentity.apply(context, selected, index)
                            },
                    ) {
                        RadioButton(selected = nameIndex == index, onClick = null)
                        Text(label, Modifier.padding(12.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
