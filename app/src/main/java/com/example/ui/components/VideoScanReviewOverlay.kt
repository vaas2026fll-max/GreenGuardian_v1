package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ai.FrameAnalysisResult
import com.example.ui.theme.InvasiveRed
import com.example.ui.theme.InvasiveRedContainer
import com.example.ui.theme.OnInvasiveRedContainer
import com.example.util.GoogleMapsHelper
import com.example.util.SavedFieldVideo
import com.example.util.VideoCaptureConfig
import com.example.util.VideoScanRecord
import java.io.File
import java.util.Locale

@Composable
fun VideoScanReviewOverlay(
    clip: SavedFieldVideo,
    scanRecord: VideoScanRecord,
    onWatchVideo: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val locationStamp = remember(clip.longitude, clip.latitude) {
        VideoCaptureConfig.formatVideoLocation(longitude = clip.longitude, latitude = clip.latitude)
    }
    val recordedStamp = remember(clip.createdAtEpochMs) {
        VideoCaptureConfig.formatVideoTimestamp(clip.createdAtEpochMs)
    }
    val scannedStamp = remember(scanRecord.scannedAtEpochMs) {
        VideoCaptureConfig.formatVideoTimestamp(scanRecord.scannedAtEpochMs)
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {}
            .testTag("video_scan_review_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Video Scan Review",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "${scanRecord.frames.size} stored frames • ${scanRecord.invasiveCount} invasive target(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                FilledTonalIconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("close_scan_review_button")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close review")
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Summary card with location, capture time, scan time, and Watch button
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (scanRecord.invasiveCount > 0) {
                                InvasiveRedContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (scanRecord.invasiveCount > 0) {
                                        "${scanRecord.invasiveCount} Invasive Plant(s) Detected"
                                    } else {
                                        "All Frames Clear — No Invasive Plants"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (scanRecord.invasiveCount > 0) {
                                        OnInvasiveRedContainer
                                    } else {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    },
                                    modifier = Modifier.weight(1f)
                                )

                                FilledTonalButton(
                                    onClick = onWatchVideo,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .height(40.dp)
                                        .testTag("review_watch_video_button")
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Watch Video", style = MaterialTheme.typography.labelMedium)
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.GpsFixed,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = if (scanRecord.invasiveCount > 0) OnInvasiveRedContainer else MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "Location: $locationStamp",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (scanRecord.invasiveCount > 0) OnInvasiveRedContainer else MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Schedule,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = if (scanRecord.invasiveCount > 0) OnInvasiveRedContainer else MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "Recorded: $recordedStamp  •  Scanned: $scannedStamp",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (scanRecord.invasiveCount > 0) OnInvasiveRedContainer else MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }

                            if (clip.latitude != null && clip.longitude != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            GoogleMapsHelper.openLocationInGoogleMaps(
                                                context = context,
                                                latitude = clip.latitude,
                                                longitude = clip.longitude,
                                                label = "Scanned Field Video"
                                            )
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                            .testTag("review_open_google_maps_button")
                                    ) {
                                        Icon(Icons.Filled.Map, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("View in Maps", style = MaterialTheme.typography.labelMedium)
                                    }

                                    FilledTonalButton(
                                        onClick = {
                                            GoogleMapsHelper.openTurnByTurnAssistance(
                                                context = context,
                                                latitude = clip.latitude,
                                                longitude = clip.longitude,
                                                label = "Scanned Field Site"
                                            )
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                            .testTag("review_google_maps_assist_button")
                                    ) {
                                        Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Maps Assist", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "Stored Scan Frames (${scanRecord.frames.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }

                items(scanRecord.frames, key = { "review_frame_${it.frameIndex}_${it.timestampMs}" }) { frame ->
                    ReviewedFrameCard(
                        frame = frame,
                        fallbackLat = clip.latitude,
                        fallbackLng = clip.longitude
                    )
                }

                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun ReviewedFrameCard(
    frame: FrameAnalysisResult,
    fallbackLat: Double? = null,
    fallbackLng: Double? = null
) {
    val context = LocalContext.current
    val thumbFile = remember(frame.localThumbnailPath) {
        if (frame.localThumbnailPath.isBlank()) null
        else File(frame.localThumbnailPath).takeIf { it.exists() }
    }
    val frameLat = frame.latitude ?: fallbackLat
    val frameLng = frame.longitude ?: fallbackLng
    val frameCoordsLabel = remember(frameLat, frameLng) {
        if (frameLat != null && frameLng != null) {
            String.format(Locale.US, "%.5f, %.5f", frameLat, frameLng)
        } else {
            "GPS unavailable"
        }
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("reviewed_frame_card_${frame.frameIndex}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black)
            ) {
                if (thumbFile != null) {
                    AsyncImage(
                        model = thumbFile,
                        contentDescription = "Stored frame ${frame.frameIndex + 1}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Frame number & timestamp pill
                Surface(
                    color = Color(0xBB000000),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = "Frame #${frame.frameIndex + 1} • ${formatFrameTimeMs(frame.timestampMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                // Invasive / Clear status badge
                Surface(
                    color = if (frame.hasInvasivePlant) InvasiveRed else MaterialTheme.colorScheme.primary,
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                ) {
                    Text(
                        text = if (frame.hasInvasivePlant) "INVASIVE (${frame.confidencePercent}%)" else "CLEAR",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                // GPS coordinates badge overlaid directly on each scanned frame
                Surface(
                    color = Color(0xCC060E09),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .testTag("reviewed_frame_coords_${frame.frameIndex}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GpsFixed,
                            contentDescription = "Frame GPS coordinates",
                            tint = if (frameLat != null && frameLng != null) Color(0xFF86EFAC) else Color(0xFFFCD34D),
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = frameCoordsLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (frame.hasInvasivePlant) Icons.Filled.WarningAmber else Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = if (frame.hasInvasivePlant) InvasiveRed else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Text(
                            text = if (frame.hasInvasivePlant) {
                                "${frame.speciesName} • ${frame.severity} Severity"
                            } else if (frame.speciesName.isNotBlank() && frame.speciesName != "None") {
                                "${frame.speciesName} (Non-Invasive)"
                            } else {
                                "No invasive species detected"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (frame.hasInvasivePlant) InvasiveRed else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Location: $frameCoordsLabel",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (frameLat != null && frameLng != null) {
                    IconButton(
                        onClick = {
                            GoogleMapsHelper.openLocationInGoogleMaps(
                                context = context,
                                latitude = frameLat,
                                longitude = frameLng,
                                label = "Frame #${frame.frameIndex + 1} (${frame.speciesName})"
                            )
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("reviewed_frame_maps_button_${frame.frameIndex}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Map,
                            contentDescription = "Open frame location in Google Maps",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (frame.visualNotes.isNotBlank()) {
                Text(
                    text = frame.visualNotes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (frame.hasInvasivePlant && frame.eradicationAdvice.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Removal Guidance: ${frame.eradicationAdvice}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        }
    }
}

private fun formatFrameTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
