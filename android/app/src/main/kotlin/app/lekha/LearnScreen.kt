package app.lekha

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.lekha.core.projects.BriefKind
import java.time.format.DateTimeFormatter

private val DAY = DateTimeFormatter.ofPattern("EEE d MMM")

/**
 * Learn: what your own meetings left you with this week. Every line here is counted or quoted
 * from your notes, nothing is made up. Coaching on how you speak is not here: it needs the
 * transcript to say who spoke, which it does not yet.
 */
@Composable
fun LearnScreen(model: ProjectsViewModel, minutesByMeeting: Map<String, Long>, onOpenMeeting: (String) -> Unit) {
    LaunchedEffect(minutesByMeeting) { model.reload(minutesByMeeting) }
    val state = model.learn
    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                stringResource(R.string.tab_learn),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
        state.focus?.let { focus ->
            item { FocusCard(focus, model.learnDoneToday, onDone = model::markLearnDone, onOpen = onOpenMeeting) }
        }
        item {
            Text(stringResource(R.string.from_your_meetings), style = MaterialTheme.typography.titleMedium)
        }
        if (state.items.isEmpty()) {
            item {
                EmptyState(stringResource(R.string.nothing_to_learn), stringResource(R.string.nothing_to_learn_hint))
            }
        } else {
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, LekhaColors.Border)
                ) {
                    Column {
                        state.items.forEachIndexed { index, entry ->
                            if (index > 0) HorizontalDivider(color = LekhaColors.Border)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenMeeting(entry.meetingId) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                KindPill(if (entry.isQuestion) BriefKind.RAISE else BriefKind.DECIDED)
                                Text(
                                    entry.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    stringResource(R.string.from_date, entry.date.format(DAY)),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = LekhaColors.TextFaint
                                )
                            }
                        }
                    }
                }
            }
        }
        item { Text(stringResource(R.string.this_week), style = MaterialTheme.typography.titleMedium) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(stringResource(R.string.stat_meetings), state.meetings.toString(), Modifier.weight(1f))
                Stat(stringResource(R.string.stat_minutes), state.minutes.toString(), Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(stringResource(R.string.stat_done), state.todosDone.toString(), Modifier.weight(1f))
                Stat(stringResource(R.string.stat_marked), state.marked.toString(), Modifier.weight(1f))
            }
        }
    }
}

/** An open question from this week to think through today. It is only a prompt; ticking it stores one day. */
@Composable
private fun FocusCard(focus: WeekItem, done: Boolean, onDone: (Boolean) -> Unit, onOpen: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF312E81), Color(0xFF4C1D95), Color(0xFF2E1065))))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            stringResource(R.string.focus_eyebrow),
            style = MaterialTheme.typography.labelMedium,
            color = Color(0xFFC7D2FE),
            fontWeight = FontWeight.Bold
        )
        Text(focus.text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            stringResource(R.string.focus_body, focus.date.format(DAY)),
            style = MaterialTheme.typography.bodyMedium,
            color = Color(0xFFE0E7FF)
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(
                onClick = { onDone(!done) },
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (done) Color(0xFF4ADE80) else Color(0xFFF4F4F6),
                    contentColor = if (done) Color(0xFF052E16) else Color(0xFF1E1B4B)
                )
            ) {
                Text(stringResource(if (done) R.string.focus_done else R.string.focus_start))
            }
            Button(
                onClick = { onOpen(focus.meetingId) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0x33FFFFFF), contentColor = Color.White)
            ) {
                Text(stringResource(R.string.open_meeting))
            }
        }
    }
}
