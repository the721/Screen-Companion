package com.screencompanions.app.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.screencompanions.app.R
import com.screencompanions.app.characters.aviator.AceCartoonRig
import com.screencompanions.app.characters.aviator.AceExpression
import com.screencompanions.app.characters.aviator.AcePose3D
import com.screencompanions.app.characters.aviator.Rig3DMath
import com.screencompanions.app.characters.aviator.ScarfPhysics
import com.screencompanions.app.data.CompanionPreferences
import com.screencompanions.app.data.CompanionSettings
import com.screencompanions.app.engine.CharacterPack
import com.screencompanions.app.engine.CharacterRegistry
import com.screencompanions.app.model.GroundActivityType
import com.screencompanions.app.model.StageCommand
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class InstalledAppItem(
    val label: String,
    val packageName: String
)

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val preferences = CompanionPreferences(applicationContext)

        setContent {
            HangarTheme {
                HangarControlScreen(
                    preferences = preferences,
                    onOpenAccessibilitySettings = ::openAccessibilitySettings,
                    onOpenAppDetailsSettings = ::openAppDetailsSettings,
                    onLaunchCommandOnHome = { cmd, label ->
                        launchHomeAndRunCommand(preferences, cmd, label)
                    }
                )
            }
        }
    }

    private fun openAccessibilitySettings() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(intent) }
    }

    private fun openAppDetailsSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(intent) }
    }

    private fun launchHomeAndRunCommand(
        preferences: CompanionPreferences,
        command: StageCommand,
        label: String
    ) {
        if (CompanionRuntimeBus.manualPaused.value) {
            CompanionRuntimeBus.setManualPaused(false)
            lifecycleScope.launch { preferences.setManualPaused(false) }
        }
        CompanionRuntimeBus.sendCommand(command)
        Toast.makeText(this, "Starting $label on Home Screen...", Toast.LENGTH_SHORT).show()

        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(homeIntent) }
    }
}

@Composable
private fun HangarControlScreen(
    preferences: CompanionPreferences,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppDetailsSettings: () -> Unit,
    onLaunchCommandOnHome: (StageCommand, String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val settings by preferences.settingsFlow.collectAsStateWithLifecycle(initialValue = CompanionSettings())
    val serviceConnected by CompanionRuntimeBus.serviceConnected.collectAsStateWithLifecycle()
    val visibilityState by CompanionRuntimeBus.visibilityState.collectAsStateWithLifecycle()
    val homePackage by CompanionRuntimeBus.detectedHomePackage.collectAsStateWithLifecycle()
    val liveLedges by CompanionRuntimeBus.detectedLedges.collectAsStateWithLifecycle()

    var installedApps by remember { mutableStateOf<List<InstalledAppItem>>(emptyList()) }
    var showQuietAppDialog by remember { mutableStateOf(false) }

    LaunchedEffect(homePackage) {
        installedApps = withContext(Dispatchers.IO) {
            queryLaunchableApps(context.packageManager, context.packageName, homePackage)
        }
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            HangarHeaderBanner()

            LivePreview3DCard(characterScale = settings.characterScale)

            OverlayStatusCard(
                serviceConnected = serviceConnected,
                statusLabel = visibilityState.statusLabel,
                homePackage = homePackage,
                liveLedgeCount = liveLedges.size,
                manualPaused = settings.manualPaused,
                onToggleManualPause = { paused ->
                    CompanionRuntimeBus.setManualPaused(paused)
                    scope.launch { preferences.setManualPaused(paused) }
                },
                onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                onOpenAppDetailsSettings = onOpenAppDetailsSettings
            )

            FlightDeckTriggersCard(
                enabled = serviceConnected && settings.enabledCharacterIds.isNotEmpty(),
                serviceConnected = serviceConnected,
                onTrigger = { cmd, label ->
                    if (cmd is StageCommand.TriggerDogPackAll) {
                        CompanionRuntimeBus.ensureCharacterEnabled("realistic_dog_pack")
                        scope.launch { preferences.toggleCharacterEnabled("realistic_dog_pack", true) }
                    } else if (cmd !is StageCommand.TriggerWave) {
                        CompanionRuntimeBus.ensureCharacterEnabled("ace_aviator")
                        scope.launch { preferences.toggleCharacterEnabled("ace_aviator", true) }
                    }
                    onLaunchCommandOnHome(cmd, label)
                }
            )

            BehaviorTuningCard(
                settings = settings,
                onScaleCommitted = { scope.launch { preferences.setCharacterScale(it) } },
                onEnergyCommitted = { scope.launch { preferences.setActivityEnergy(it) } },
                onIntervalSecondsCommitted = { scope.launch { preferences.setAnimationIntervalSeconds(it) } }
            )

            CastRosterCard(
                packs = CharacterRegistry.availablePacks,
                enabledIds = settings.enabledCharacterIds,
                onToggleCharacter = { id, enabled ->
                    scope.launch { preferences.toggleCharacterEnabled(id, enabled) }
                }
            )

            QuietAppsCard(
                quietPackages = settings.quietPackages,
                installedApps = installedApps,
                onOpenPicker = { showQuietAppDialog = true },
                onRemovePackage = { pkg -> scope.launch { preferences.toggleQuietPackage(pkg, false) } }
            )

            Spacer(modifier = Modifier.height(76.dp))
        }
    }

    if (showQuietAppDialog) {
        QuietAppPickerDialog(
            installedApps = installedApps,
            quietPackages = settings.quietPackages,
            onToggleApp = { pkg, shouldMute -> scope.launch { preferences.toggleQuietPackage(pkg, shouldMute) } },
            onDismiss = { showQuietAppDialog = false }
        )
    }
}

@Composable
private fun HangarHeaderBanner() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.secondary)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(0xFF2B4C7E)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher_foreground),
                contentDescription = "Ace Pilot Emblem",
                modifier = Modifier.size(54.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "COMPANION HANGAR",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White
            )
            Text(
                text = "3D Volumetric Storybook Screen Companions",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFD6E3FF)
            )
        }
    }
}

@Composable
private fun LivePreview3DCard(characterScale: Float) {
    val density = LocalDensity.current.density.coerceAtLeast(1f)
    val rig = remember { AceCartoonRig() }
    val scarf = remember { ScarfPhysics(nodeCount = 7) }
    val pose = remember { AcePose3D() }
    var animTimeSec by remember { mutableFloatStateOf(0f) }
    var lastDt by remember { mutableFloatStateOf(1f / 60f) }

    LaunchedEffect(Unit) {
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 1f / 60f else ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.045f)
                lastNanos = frameNanos
                lastDt = dt
                animTimeSec = (animTimeSec + dt) % 3600f
            }
        }
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live 3D Stage Preview",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Scale ${(characterScale * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF22334D), Color(0xFF3E5676), Color(0xFF5D6C82))
                        )
                    )
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val previewScale = (characterScale * 1.45f * CompanionRuntimeBus.BASE_SIZE_MULTIPLIER).coerceIn(1.3f, 3.0f)
                    val u = density * previewScale
                    val cx = size.width * 0.5f
                    val groundY = size.height * 0.84f

                    val t = animTimeSec
                    val bodyYaw = sin(t * 0.62f) * 124f
                    val headYaw = sin(t * 0.62f) * 112f
                    val blinkPhase = t % 3.8f
                    val blink = if (blinkPhase < 0.14f) sin((blinkPhase / 0.14f) * Math.PI.toFloat()) else 0f
                    val waveWindow = (t % 7.5f) in 1.2f..3.6f && kotlin.math.abs(bodyYaw) < 70f

                    pose.bodyYawDeg = bodyYaw
                    pose.headYawDeg = headYaw
                    pose.headPitchDeg = sin(t * 1.6f) * 5f
                    pose.headRollDeg = sin(t * 1.1f) * 5f
                    pose.torsoLeanDeg = 0f
                    pose.squashY = 1f + sin(t * 2.8f) * 0.015f
                    pose.squashX = 1f / pose.squashY
                    pose.isSeated = false
                    pose.strideFraction = 0f
                    pose.backFootLiftDp = 0f
                    pose.frontFootLiftDp = 0f
                    pose.tailWagDeg = -22f + sin(t * 9f) * 18f
                    pose.earSwingDeg = 8f + sin(t * 2.8f) * 5f
                    pose.blinkAmount = blink
                    pose.expression = if (waveWindow) AceExpression.BIG_GRIN else AceExpression.CHEERFUL
                    pose.wearReadingGlasses = false
                    pose.gogglesOverEyes = false
                    pose.warmLightStrength = 0.25f
                    pose.warmLightDirX = -1f
                    pose.farArm.set(angleDeg = 12f, elbowBendDeg = 14f, lengthDp = 8.4f, visible = true)
                    pose.nearArm.set(
                        angleDeg = if (waveWindow) -132f + sin(t * 10.5f) * 24f else 10f,
                        elbowBendDeg = 18f,
                        lengthDp = if (waveWindow) 10.0f else 8.8f,
                        visible = true
                    )

                    val sinBodyY = sin(Rig3DMath.degToRad(bodyYaw))
                    val cosBodyY = cos(Rig3DMath.degToRad(bodyYaw))
                    scarf.update(
                        dt = lastDt,
                        anchorX = cx - sinBodyY * 2.2f * u,
                        anchorY = groundY - 21.2f * u,
                        trailingDir = if (sinBodyY >= 0f) -1 else 1,
                        density = density,
                        scale = previewScale,
                        windStrengthDpPerSec = 38f,
                        segmentLengthDp = 4.4f,
                        trailingZ = -cosBodyY
                    )

                    drawIntoCanvas { canvas ->
                        val nc = canvas.nativeCanvas
                        rig.materials.drawSoftShadow(nc, cx, groundY + 0.5f * u, 16f * u, 3.6f * u, 1.0f)

                        nc.save()
                        nc.translate(cx, groundY)
                        rig.drawBackAndTorso3D(nc, pose, u)
                        nc.restore()

                        scarf.draw(nc, density = density, scale = previewScale, baseHalfWidthDp = 2.8f)

                        nc.save()
                        nc.translate(cx, groundY)
                        rig.drawCollarHeadAndFrontArm3D(nc, pose, u)
                        nc.restore()
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayStatusCard(
    serviceConnected: Boolean,
    statusLabel: String,
    homePackage: String,
    liveLedgeCount: Int,
    manualPaused: Boolean,
    onToggleManualPause: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppDetailsSettings: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    !serviceConnected -> Color(0xFFE76F51)
                                    manualPaused -> Color(0xFFE9C46A)
                                    else -> Color(0xFF2A9D8F)
                                }
                            )
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (serviceConnected) "Overlay Service Connected" else "Overlay Setup Needed",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (serviceConnected) {
                    Switch(
                        checked = !manualPaused,
                        onCheckedChange = { shouldRun -> onToggleManualPause(!shouldRun) }
                    )
                }
            }

            if (serviceConnected) {
                Text(
                    text = "Stage State: $statusLabel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = buildString {
                        append("Home Launcher: ")
                        append(homePackage.ifEmpty { "Auto-detecting..." })
                        if (liveLedgeCount > 0) append(" • $liveLedgeCount live icon ledges")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "Tap Button 2 first to trigger the prompt, unlock Restricted Settings in App Info, then enable the overlay:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(onClick = onOpenAppDetailsSettings, modifier = Modifier.fillMaxWidth()) {
                    Text("1. Open App Info (⋮ → Allow Restricted Settings)")
                }
                Button(onClick = onOpenAccessibilitySettings, modifier = Modifier.fillMaxWidth()) {
                    Text("2. Enable \"Screen Companions Overlay\"")
                }
            }
        }
    }
}

@Composable
private fun FlightDeckTriggersCard(
    enabled: Boolean,
    serviceConnected: Boolean,
    onTrigger: (StageCommand, String) -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Flight Deck — Watch Any Scene on Home Screen",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Every button jumps straight to your Home Screen and starts that 60s+ animation immediately.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = { onTrigger(StageCommand.TriggerRunwayFlight(), "Runway Tow & Cloud Flight") },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("★ Runway Tow, Takeoff & Cloud Cruise")
            }
            Button(
                onClick = { onTrigger(StageCommand.TriggerPlaneStory(), "Cardinal RG Story") },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("★ Build & Fly Cardinal RG Story (6-Act Epic)")
            }

            Button(
                onClick = { onTrigger(StageCommand.TriggerIconVillageStory(), "Icon Treehouse Village") },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("★ Build Icon Treehouse & Rope Bridges (5–10m)")
            }

            Button(
                onClick = { onTrigger(StageCommand.TriggerWinterIceClimb(), "Winter Snow & Ice Wall Climb") },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("★ Winter Snowfall, Tent & Ice Wall Climb")
            }

            Button(
                onClick = { onTrigger(StageCommand.TriggerWildernessMountain(), "Wilderness Hike & Mountain Climb") },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("★ Wilderness Meadow Hike & Mountain Climb")
            }

            Button(
                onClick = { onTrigger(StageCommand.TriggerCrackRepairScaffold(), "Crack Repair Scaffold") },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("★ Crack Repair Hanging Scaffold (Shake Sensitive)")
            }

            val secondaryActionColors = ButtonDefaults.filledTonalButtonColors(
                containerColor = Color(0xFF2B4C7E),
                contentColor = Color.White
            )

            FilledTonalButton(
                onClick = { onTrigger(StageCommand.TriggerDogPackAll(), "Realistic Dog Pack") },
                enabled = serviceConnected,
                colors = secondaryActionColors,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("🐾 Summon Dogs (Max 2 on Screen)")
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onTrigger(StageCommand.TriggerBiplane(), "Cessna Cardinal RG") },
                    enabled = enabled,
                    modifier = Modifier.weight(1f)
                ) { Text("Cardinal RG") }
                Button(
                    onClick = { onTrigger(StageCommand.TriggerConvertible(), "Red Convertible") },
                    enabled = enabled,
                    modifier = Modifier.weight(1f)
                ) { Text("Red Convertible") }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { onTrigger(StageCommand.TriggerActivity(GroundActivityType.CAMPFIRE), "Campfire") },
                    enabled = enabled,
                    colors = secondaryActionColors,
                    modifier = Modifier.weight(1f)
                ) { Text("Campfire") }
                FilledTonalButton(
                    onClick = { onTrigger(StageCommand.TriggerActivity(GroundActivityType.BICYCLE), "Red Bike") },
                    enabled = enabled,
                    colors = secondaryActionColors,
                    modifier = Modifier.weight(1f)
                ) { Text("Ride Bike") }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { onTrigger(StageCommand.TriggerActivity(GroundActivityType.BASKETBALL), "Shoot Hoops") },
                    enabled = enabled,
                    colors = secondaryActionColors,
                    modifier = Modifier.weight(1f)
                ) { Text("Shoot Hoops") }
                FilledTonalButton(
                    onClick = { onTrigger(StageCommand.TriggerActivity(GroundActivityType.READING_LAMP), "Lamp & Book") },
                    enabled = enabled,
                    colors = secondaryActionColors,
                    modifier = Modifier.weight(1f)
                ) { Text("Lamp & Book") }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { onTrigger(StageCommand.TriggerWave(), "Wave") },
                    enabled = enabled,
                    colors = secondaryActionColors,
                    modifier = Modifier.weight(1f)
                ) { Text("Wave") }
                FilledTonalButton(
                    onClick = { onTrigger(StageCommand.TriggerActivity(GroundActivityType.BONK_FALL), "Bonk & Tumble") },
                    enabled = enabled,
                    colors = secondaryActionColors,
                    modifier = Modifier.weight(1f)
                ) { Text("Bonk & Fall") }
            }

            OutlinedButton(
                onClick = { onTrigger(StageCommand.ClimbIconWithLadder(), "Ladder Climb") },
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Climb Shortcut With Wooden Ladder")
            }
        }
    }
}

private fun formatIntervalLabel(totalSec: Int): String {
    if (totalSec < 120) return "$totalSec sec"
    val mins = totalSec / 60
    val remSec = (totalSec % 60) / 30 * 30
    return if (remSec == 0) "$mins min" else "${mins}m ${remSec}s"
}

@Composable
private fun BehaviorTuningCard(
    settings: CompanionSettings,
    onScaleCommitted: (Float) -> Unit,
    onEnergyCommitted: (Float) -> Unit,
    onIntervalSecondsCommitted: (Int) -> Unit
) {
    var scaleDraft by remember(settings.characterScale) { mutableFloatStateOf(settings.characterScale) }
    var energyDraft by remember(settings.activityEnergy) { mutableFloatStateOf(settings.activityEnergy) }
    var intervalSecDraft by remember(settings.animationIntervalSeconds) {
        mutableFloatStateOf(settings.animationIntervalSeconds.toFloat())
    }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Schedule & Size Tuning", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

            Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Animation Frequency")
                    Text(
                        "Every ${formatIntervalLabel(intervalSecDraft.roundToInt())}",
                        fontWeight = FontWeight.Bold
                    )
                }
                Slider(
                    value = intervalSecDraft,
                    onValueChange = { raw ->
                        intervalSecDraft = ((raw / 30f).roundToInt() * 30f).coerceIn(90f, 1800f)
                    },
                    onValueChangeFinished = {
                        onIntervalSecondsCommitted(intervalSecDraft.roundToInt().coerceIn(90, 1800))
                    },
                    valueRange = 90f..1800f
                )
                Text(
                    text = "Range: 90 sec to 30 min • Animations last 1+ min and never repeat back-to-back",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Character & Vehicle Size")
                    Text("${(scaleDraft * 100f).roundToInt()}%", fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = scaleDraft,
                    onValueChange = { scaleDraft = it },
                    onValueChangeFinished = { onScaleCommitted(scaleDraft) },
                    valueRange = 0.75f..2.0f
                )
            }

            Column {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Walk & Movement Speed")
                    Text("${(energyDraft * 100f).roundToInt()}%", fontWeight = FontWeight.Bold)
                }
                Slider(
                    value = energyDraft,
                    onValueChange = { energyDraft = it },
                    onValueChangeFinished = { onEnergyCommitted(energyDraft) },
                    valueRange = 0.5f..2.0f
                )
            }
        }
    }
}

@Composable
private fun CastRosterCard(
    packs: List<CharacterPack>,
    enabledIds: Set<String>,
    onToggleCharacter: (String, Boolean) -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Cast Roster (${enabledIds.size}/${packs.size} Active)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            packs.forEachIndexed { index, pack ->
                val manifest = pack.manifest
                val isEnabled = manifest.id in enabledIds

                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        if (manifest.id == "ace_aviator") {
                            Image(
                                painter = painterResource(id = R.drawable.ic_launcher_foreground),
                                contentDescription = manifest.displayName,
                                modifier = Modifier.size(46.dp)
                            )
                        } else {
                            Text(
                                text = manifest.displayName.take(2).uppercase(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("${index + 1}. ${manifest.displayName}", fontWeight = FontWeight.Bold)
                        Text(
                            manifest.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isEnabled,
                        onCheckedChange = { onToggleCharacter(manifest.id, it) }
                    )
                }
                if (index < packs.lastIndex) HorizontalDivider()
            }
        }
    }
}

@Composable
private fun QuietAppsCard(
    quietPackages: Set<String>,
    installedApps: List<InstalledAppItem>,
    onOpenPicker: () -> Unit,
    onRemovePackage: (String) -> Unit
) {
    val labelMap = remember(installedApps) { installedApps.associate { it.packageName to it.label } }

    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Quiet App Rules (${quietPackages.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            if (quietPackages.isNotEmpty()) {
                quietPackages.sorted().forEach { pkg ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = labelMap[pkg] ?: pkg,
                            modifier = Modifier.weight(1f),
                            fontWeight = FontWeight.SemiBold
                        )
                        TextButton(onClick = { onRemovePackage(pkg) }) { Text("Remove") }
                    }
                }
            }
            OutlinedButton(onClick = onOpenPicker, modifier = Modifier.fillMaxWidth()) {
                Text("Choose Quiet Apps")
            }
        }
    }
}

@Composable
private fun QuietAppPickerDialog(
    installedApps: List<InstalledAppItem>,
    quietPackages: Set<String>,
    onToggleApp: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    val filteredApps = remember(installedApps, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) installedApps else installedApps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Quiet Apps") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search apps...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyColumn(modifier = Modifier.fillMaxWidth().height(300.dp)) {
                    items(filteredApps, key = { it.packageName }) { app ->
                        val isQuiet = app.packageName in quietPackages
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleApp(app.packageName, !isQuiet) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = isQuiet,
                                onCheckedChange = { onToggleApp(app.packageName, it) }
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.label, fontWeight = FontWeight.Medium)
                                Text(
                                    app.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } }
    )
}

private fun queryLaunchableApps(
    pm: PackageManager,
    selfPackage: String,
    homeLauncherPackage: String
): List<InstalledAppItem> {
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolves = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0L))
    } else {
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(launcherIntent, 0)
    }

    return resolves
        .mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == selfPackage || pkg == homeLauncherPackage) return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
            InstalledAppItem(label = label, packageName = pkg)
        }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}
