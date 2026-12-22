package com.osler.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.osler.app.data.Achievements
import com.osler.app.data.OslerDb
import com.osler.app.ui.components.HairlineCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AchievementsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val unlocked by produceState<Set<String>>(initialValue = emptySet()) {
        value = withContext(Dispatchers.IO) { runCatching { OslerDb(context).unlockedAchievements() }.getOrDefault(emptySet()) }
    }
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        BackBar("Achievements", onBack)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HairlineCard {
                val count = Achievements.all.count { it.id in unlocked }
                Text("$count / ${Achievements.all.size} unlocked", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
                Text(
                    "Local-only milestones. Locked achievements are shown explicitly.",
                    Modifier.padding(top = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
            Achievements.all.forEach { def ->
                val isUnlocked = def.id in unlocked
                HairlineCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(def.title, style = MaterialTheme.typography.titleSmall, color = if (isUnlocked) cs.onSurface else cs.onSurfaceVariant)
                        Text(if (isUnlocked) "Unlocked" else "Locked", style = MaterialTheme.typography.labelMedium, color = if (isUnlocked) cs.primary else cs.onSurfaceVariant)
                    }
                    Text(
                        def.description,
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
