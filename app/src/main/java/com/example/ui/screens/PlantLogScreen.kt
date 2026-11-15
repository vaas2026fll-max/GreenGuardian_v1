package com.example.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.model.CoordSource
import com.example.data.model.DetectionStatus
import com.example.data.model.InvasiveDetection
import com.example.ui.theme.InvasiveRedContainer
import com.example.ui.viewmodel.DataUiState
import com.example.util.ExportFormat
import com.example.util.GeoUtils
import com.example.util.PlantReportExporter
import com.example.util.TimeUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

private enum class PlantLogFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active Weeds"),
    CONFIRMED("Confirmed"),
    ERADICATED("Eradicated"),
    DISMISSED("Not Invasive")
}

@Composable
fun PlantLogScreen(
    detectionsState: DataUiState<List<InvasiveDetection>>,
    onNavigateToDetection: (String) -> Unit,
    onDeleteDetection: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val detections = (detectionsState as? DataUiState.Success)?.data.orEmpty()

    var recipientEmail by rememberSaveable { mutableStateOf("") }
    var activeOnlyExport by rememberSaveable { mutableStateOf(false) }
    var selectedFormat by rememberSaveable { mutableStateOf(ExportFormat.CSV) }
    var isExporting by remember { mutableStateOf(false) }
    var lastExportedName by remember { mutableStateOf<String?>(null) }
    var activeFilter by remember { mutableStateOf(PlantLogFilter.ALL) }
    var liveCstTime by remember { mutableStateOf(TimeUtils.formatCstClock()) }

    LaunchedEffect(Unit) {
        while (true) {
            liveCstTime = TimeUtils.formatCstClock()
            delay(1000L)
        }
    }

    val filteredDetections = remember(detections, activeFilter) {
        when (activeFilter) {
            PlantLogFilter.ALL -> detections
            PlantLogFilter.ACTIVE -> detections.filter {
                it.status == DetectionStatus.PENDING_REVIEW || it.status == DetectionStatus.CONFIRMED_INVASIVE
            }
            PlantLogFilter.CONFIRMED -> detections.filter { it.status == DetectionStatus.CONFIRMED_INVASIVE }
            PlantLogFilter.ERADICATED -> detections.filter { it.status == DetectionStatus.ERADICATED }
            PlantLogFilter.DISMISSED -> detections.filter { it.status == DetectionStatus.FALSE_POSITIVE }
        }
    }

    val exportDetections = remember(detections, activeOnlyExport) {
        if (activeOnlyExport) {
            detections.filter {
                it.status == DetectionStatus.PENDING_REVIEW || it.status == DetectionStatus.CONFIRMED_INVASIVE
            }
        } else {
            detections
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Invasive Plants",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = liveCstTime,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                    Text(
                        text = "Detected invasive plants, exact GPS coordinates, and CSV/PDF export for email sharing.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Email / Gmail Report Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Export Coordinates & Send Email",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        OutlinedTextField(
                            value = recipientEmail,
                            onValueChange = { recipientEmail = it },
                            label = { Text("Recipient Email (e.g. name@gmail.com)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("report_recipient_email_input")
                        )

                        Text(
                            text = "File Format",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = selectedFormat == ExportFormat.CSV,
                                onClick = { selectedFormat = ExportFormat.CSV },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Description,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(ExportFormat.CSV.label) },
                                modifier = Modifier.testTag("export_format_csv_chip")
                            )
                            FilterChip(
                                selected = selectedFormat == ExportFormat.PDF,
                                onClick = { selectedFormat = ExportFormat.PDF },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.PictureAsPdf,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(ExportFormat.PDF.label) },
                                modifier = Modifier.testTag("export_format_pdf_chip")
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !activeOnlyExport,
                                onClick = { activeOnlyExport = false },
                                label = { Text("All (${detections.size})") }
                            )
                            FilterChip(
                                selected = activeOnlyExport,
                                onClick = { activeOnlyExport = true },
                                label = {
                                    val activeCount = detections.count {
                                        it.status == DetectionStatus.PENDING_REVIEW ||
                                            it.status == DetectionStatus.CONFIRMED_INVASIVE
                                    }
                                    Text("Active Only ($activeCount)")
                                }
                            )
                        }

                        Button(
                            onClick = {
                                if (!isExporting && exportDetections.isNotEmpty()) {
                                    isExporting = true
                                    scope.launch {
                                        try {
                                            val exportedFile = PlantReportExporter.exportToFile(
                                                context = context,
                                                detections = exportDetections,
                                                format = selectedFormat
                                            )
                                            lastExportedName = exportedFile.name
                                            val summaryBody = buildPlantReportText(exportDetections)
                                            PlantReportExporter.triggerEmailShareIntent(
                                                context = context,
                                                file = exportedFile,
                                                format = selectedFormat,
                                                recipient = recipientEmail.trim(),
                                                detectionsCount = exportDetections.size,
                                                summaryBody = summaryBody
                                            )
                                        } catch (e: Exception) {
                                            Toast.makeText(
                                                context,
                                                e.localizedMessage ?: "Failed to generate ${selectedFormat.extension.uppercase()} file.",
                                                Toast.LENGTH_LONG
                                            ).show()
                                        } finally {
                                            isExporting = false
                                        }
                                    }
                                }
                            },
                            enabled = exportDetections.isNotEmpty() && !isExporting,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("send_email_report_button")
                        ) {
                            if (isExporting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Generating ${selectedFormat.extension.uppercase()}...")
                            } else {
                                Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Export ${selectedFormat.extension.uppercase()} & Email (${exportDetections.size})")
                            }
                        }

                        if (lastExportedName != null) {
                            Text(
                                text = "Prepared file: $lastExportedName",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val reportBody = buildPlantReportText(exportDetections)
                                    sendEmailReport(
                                        context = context,
                                        recipient = recipientEmail.trim(),
                                        subject = "GreenGuardian Invasive Plants Report (${TimeUtils.formatCstDateTime(System.currentTimeMillis())})",
                                        body = reportBody
                                    )
                                },
                                enabled = exportDetections.isNotEmpty(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("share_plant_report_button")
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Text Email")
                            }

                            OutlinedButton(
                                onClick = {
                                    val reportBody = buildPlantReportText(exportDetections)
                                    clipboard.setText(AnnotatedString(reportBody))
                                    Toast.makeText(
                                        context,
                                        "Copied ${exportDetections.size} plant coordinates to clipboard.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                enabled = exportDetections.isNotEmpty(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("copy_plant_report_button")
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Copy List")
                            }
                        }
                    }
                }
            }

            // Filter Chips
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Detected Plants & Coordinates (${filteredDetections.size})",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (detections.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(PlantLogFilter.entries) { filter ->
                                FilterChip(
                                    selected = activeFilter == filter,
                                    onClick = { activeFilter = filter },
                                    label = { Text(filter.label) }
                                )
                            }
                        }
                    }
                }
            }

            if (filteredDetections.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.GpsFixed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                text = "No Invasive Plants Listed",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Record or scan rover footage in the Scan tab to populate this coordinate log.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(filteredDetections, key = { it.id }) { detection ->
                    PlantLogEntryCard(
                        detection = detection,
                        onCopyCoords = {
                            clipboard.setText(
                                AnnotatedString(GeoUtils.formatCoords(detection.latitude, detection.longitude))
                            )
                            Toast.makeText(context, "Coordinates copied.", Toast.LENGTH_SHORT).show()
                        },
                        onNavigate = { onNavigateToDetection(detection.id) },
                        onDelete = { onDeleteDetection(detection.id) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun PlantLogEntryCard(
    detection: InvasiveDetection,
    onCopyCoords: () -> Unit,
    onNavigate: () -> Unit,
    onDelete: () -> Unit
) {
    val thumbFile = remember(detection.localThumbnailPath) {
        if (detection.localThumbnailPath.isBlank()) null
        else File(detection.localThumbnailPath).takeIf { it.exists() }
    }
    val statusBadge = when (detection.status) {
        DetectionStatus.CONFIRMED_INVASIVE -> "CONFIRMED INVASIVE" to InvasiveRedContainer
        DetectionStatus.ERADICATED -> "ERADICATED" to MaterialTheme.colorScheme.primaryContainer
        DetectionStatus.FALSE_POSITIVE -> "NOT INVASIVE" to MaterialTheme.colorScheme.surfaceVariant
        else -> "NEEDS REVIEW" to MaterialTheme.colorScheme.tertiaryContainer
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("plant_log_card_${detection.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (thumbFile != null) {
                    AsyncImage(
                        model = thumbFile,
                        contentDescription = detection.speciesName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = statusBadge.second,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = statusBadge.first,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                            Icon(
                                imageVector = Icons.Filled.DeleteOutline,
                                contentDescription = "Delete plant record",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Text(
                        text = "${detection.speciesName} (${detection.confidencePercent}% • ${detection.severity})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "GPS: ${GeoUtils.formatCoords(detection.latitude, detection.longitude)} • ${
                            when (detection.coordSource) {
                                CoordSource.CORNER_OCR -> "Corner OCR"
                                CoordSource.ROUTE_INTERPOLATED -> "GPS Telemetry"
                                else -> "Manual Pin"
                            }
                        }",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Detected: ${TimeUtils.formatCstTimestamp(detection.createdAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onCopyCoords,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy GPS")
                }
                Button(
                    onClick = onNavigate,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Filled.Navigation, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Find on Map")
                }
            }
        }
    }
}

fun buildPlantReportText(detections: List<InvasiveDetection>): String {
    val generatedCst = TimeUtils.formatCstDateTime(System.currentTimeMillis())
    return buildString {
        appendLine("GreenGuardian Invasive Plant Field Report")
        appendLine("Generated: $generatedCst")
        appendLine("Total Listed Targets: ${detections.size}")
        appendLine("----------------------------------------")
        detections.forEachIndexed { index, det ->
            val statusLabel = when (det.status) {
                DetectionStatus.CONFIRMED_INVASIVE -> "Confirmed Invasive"
                DetectionStatus.ERADICATED -> "Eradicated"
                DetectionStatus.FALSE_POSITIVE -> "Not Invasive"
                else -> "Needs Field Review"
            }
            val coords = GeoUtils.formatCoords(det.latitude, det.longitude)
            appendLine("${index + 1}. ${det.speciesName} [$statusLabel]")
            appendLine("   Confidence: ${det.confidencePercent}% | Severity: ${det.severity}")
            appendLine("   Coordinates: $coords")
            appendLine("   Google Maps: https://maps.google.com/?q=${det.latitude},${det.longitude}")
            appendLine("   Detected: ${TimeUtils.formatCstTimestamp(det.createdAt)}")
            if (det.routeName.isNotBlank()) {
                appendLine("   Rover Route: ${det.routeName}")
            }
            if (det.eradicationAdvice.isNotBlank()) {
                appendLine("   Removal Advice: ${det.eradicationAdvice}")
            }
            appendLine()
        }
    }.trim()
}

private fun sendEmailReport(
    context: Context,
    recipient: String,
    subject: String,
    body: String
) {
    val mailtoIntent = Intent(Intent.ACTION_SENDTO).apply {
        data = Uri.parse("mailto:")
        if (recipient.isNotBlank()) {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
        }
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, body)
    }
    try {
        context.startActivity(Intent.createChooser(mailtoIntent, "Send plant report via Email / Gmail"))
    } catch (_: ActivityNotFoundException) {
        shareReportGeneric(context, subject, body, recipient)
    } catch (_: Exception) {
        shareReportGeneric(context, subject, body, recipient)
    }
}

private fun shareReportGeneric(
    context: Context,
    subject: String,
    body: String,
    recipient: String = ""
) {
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        if (recipient.isNotBlank()) {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
        }
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, body)
    }
    try {
        context.startActivity(Intent.createChooser(shareIntent, "Share Invasive Plant Report"))
    } catch (_: Exception) {
        Toast.makeText(
            context,
            "No email or sharing app found. Use 'Copy List' to copy the report.",
            Toast.LENGTH_LONG
        ).show()
    }
}
