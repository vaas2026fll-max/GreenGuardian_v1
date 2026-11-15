package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.FieldRoute
import com.example.telemetry.RoverTelemetryState
import com.example.ui.theme.InvasiveRed
import com.example.ui.viewmodel.ActiveRouteMissionState
import com.example.ui.viewmodel.MissionExecutionStatus
import com.example.util.TimeUtils

@Composable
fun RoverMissionControlPanel(
    activeMission: ActiveRouteMissionState?,
    roverTelemetry: RoverTelemetryState,
    draftPointCount: Int,
    selectedOrFirstRoute: FieldRoute?,
    onStartMission: () -> Unit,
    onPauseMission: () -> Unit,
    onEmergencyStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val missionStatus = activeMission?.status
    val isRunning = missionStatus == MissionExecutionStatus.RUNNING
    val isPaused = missionStatus == MissionExecutionStatus.PAUSED
    val isEmergencyStopped = missionStatus == MissionExecutionStatus.EMERGENCY_STOPPED
    val isCompleted = missionStatus == MissionExecutionStatus.COMPLETED

    val statusBadgeColor by animateColorAsState(
        targetValue = when {
            isEmergencyStopped -> InvasiveRed
            isRunning -> MaterialTheme.colorScheme.primary
            isPaused -> MaterialTheme.colorScheme.tertiary
            isCompleted -> Color(0xFF065F46)
            else -> MaterialTheme.colorScheme.surfaceVariant
        },
        label = "mission_status_badge_bg"
    )
    val statusBadgeTextColor by animateColorAsState(
        targetValue = when {
            isEmergencyStopped -> Color.White
            isRunning -> MaterialTheme.colorScheme.onPrimary
            isPaused -> MaterialTheme.colorScheme.onTertiary
            isCompleted -> Color.White
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "mission_status_badge_fg"
    )

    val statusLabel = when {
        isEmergencyStopped -> "E-STOP ENGAGED"
        isRunning -> "MISSION ACTIVE"
        isPaused -> "MISSION PAUSED"
        isCompleted -> "MISSION COMPLETE"
        else -> "ROVER READY"
    }

    val targetSummary = when {
        activeMission != null -> {
            "${activeMission.routeName} • WP ${activeMission.currentWaypointIndex + 1}/${activeMission.waypoints.size}"
        }
        draftPointCount >= 2 -> "Drawn path ready ($draftPointCount pts)"
        selectedOrFirstRoute != null -> "${selectedOrFirstRoute.name} (${selectedOrFirstRoute.waypoints.size} pts)"
        else -> "Draw or select a field route"
    }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.98f),
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("rover_mission_control_panel")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header: Mission State + Target Route + Last Command Time
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = statusBadgeColor
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(statusBadgeTextColor)
                            )
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = statusBadgeTextColor,
                                maxLines = 1
                            )
                        }
                    }

                    Text(
                        text = targetSummary,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val cmdMeta = roverTelemetry.lastCommandEpochMs?.let { ts ->
                    val label = roverTelemetry.lastCommandLabel ?: "Cmd"
                    "$label • ${TimeUtils.formatCstShortTime(ts)}"
                } ?: if (roverTelemetry.isConnected) {
                    "${roverTelemetry.source.shortLabel} Linked"
                } else {
                    "Field Link"
                }
                Text(
                    text = cmdMeta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }

            // Primary Controls Row: Start Mission + Pause
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onStartMission,
                    enabled = !isRunning,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(1.15f)
                        .height(48.dp)
                        .semantics { contentDescription = "Start Mission" }
                        .testTag("control_start_mission_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Start Mission",
                        maxLines = 1,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                FilledTonalButton(
                    onClick = onPauseMission,
                    enabled = isRunning || roverTelemetry.isConnected,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (isPaused) {
                            MaterialTheme.colorScheme.tertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        contentColor = if (isPaused) {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        }
                    ),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier
                        .weight(0.85f)
                        .height(48.dp)
                        .semantics { contentDescription = "Pause" }
                        .testTag("control_pause_mission_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Pause,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Pause",
                        maxLines = 1,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Dedicated Full-Width Safety Bar: Emergency Stop
            Button(
                onClick = onEmergencyStop,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = InvasiveRed,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .semantics { contentDescription = "Emergency Stop" }
                    .testTag("control_emergency_stop_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.StopCircle,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Emergency Stop",
                    maxLines = 1,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}
