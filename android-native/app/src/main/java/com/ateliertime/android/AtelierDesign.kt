package com.ateliertime.android

import android.content.Context
import android.content.Intent
import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import com.ateliertime.domain.DesignClock
import com.ateliertime.domain.DesignMode
import com.ateliertime.domain.DesignPalette
import com.ateliertime.domain.DesignPreferences
import kotlin.math.roundToInt
import kotlin.math.cos
import kotlin.math.sin
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Preferences live separately from the signed Class catalog. */
class DesignSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("atelier_design_v1", Context.MODE_PRIVATE)

    fun load(): DesignPreferences {
        val mode = runCatching {
            DesignMode.valueOf(prefs.getString("mode", DesignMode.DAY.name)!!)
        }.getOrDefault(DesignMode.DAY)
        val time = prefs.getInt("night_start_hour", 19)
            .coerceIn(DesignClock.MIN_NIGHT_HOUR, DesignClock.MAX_NIGHT_HOUR)
        return DesignPreferences(mode, time)
    }

    fun save(choice: DesignPreferences) {
        prefs.edit()
            .putString("mode", choice.mode.name)
            .putInt("night_start_hour", choice.nightStartsAtHour.coerceIn(
                DesignClock.MIN_NIGHT_HOUR, DesignClock.MAX_NIGHT_HOUR,
            ))
            .apply()
    }
}

/**
 * Day = Studio Linen; Night = Night Focus. Rounded, high-readability typography
 * is inspired by Flow. Android system sans avoids new downloadable font files
 * and preserves Hebrew glyph coverage; live time digits remain fixed width.
 */
@Composable
fun AtelierDesignTheme(palette: DesignPalette, content: @Composable () -> Unit) {
    val day = palette == DesignPalette.DAY
    val colors = if (day) lightColorScheme(
        primary = Color(0xFF996047),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFEFDCD0),
        onPrimaryContainer = Color(0xFF43291D),
        secondary = Color(0xFF517A6F),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFDCECE4),
        onSecondaryContainer = Color(0xFF243B33),
        tertiary = Color(0xFFA16C32),
        background = Color(0xFFF7F4ED),
        onBackground = Color(0xFF29312D),
        surface = Color(0xFFFFFEF9),
        onSurface = Color(0xFF29312D),
        surfaceVariant = Color(0xFFEAE4DB),
        onSurfaceVariant = Color(0xFF4F5952),
        outline = Color(0xFFB0A79A),
        error = Color(0xFFB23F40),
        errorContainer = Color(0xFFF4D8D6),
        onErrorContainer = Color(0xFF70272B),
    ) else darkColorScheme(
        // Night is blue, not black. All Material3 tonal containers must be
        // specified: elevated cards/dialogs otherwise use nearly-black defaults.
        primary = Color(0xFF4F729C),
        onPrimary = Color.White,
        primaryContainer = Color(0xFF365677),
        onPrimaryContainer = Color.White,
        secondary = Color(0xFF716C99),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFF4D5B81),
        onSecondaryContainer = Color.White,
        tertiary = Color(0xFF78688B),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFF526384),
        onTertiaryContainer = Color.White,
        background = Color(0xFF304D70),
        onBackground = Color.White,
        surface = Color(0xFF3B5A7A),
        onSurface = Color.White,
        surfaceVariant = Color(0xFF4A6A8A),
        onSurfaceVariant = Color.White,
        surfaceDim = Color(0xFF304D70),
        surfaceBright = Color(0xFF526F90),
        surfaceContainerLowest = Color(0xFF304D70),
        surfaceContainerLow = Color(0xFF3B5A7A),
        surfaceContainer = Color(0xFF405F80),
        surfaceContainerHigh = Color(0xFF466587),
        surfaceContainerHighest = Color(0xFF4A6A8A),
        surfaceTint = Color(0xFF4F729C),
        inverseSurface = Color(0xFF405F80),
        inverseOnSurface = Color.White,
        outline = Color(0xFFAFC4DC),
        outlineVariant = Color(0xFF7793B0),
        error = Color(0xFFA34F70),
        onError = Color.White,
        errorContainer = Color(0xFF744B68),
        onErrorContainer = Color.White,
        scrim = Color(0xFF213A59),
    )
    val sans = FontFamily.SansSerif
    val text = Typography(
        displayLarge = TextStyle(fontFamily = sans, fontWeight = FontWeight.Bold,
            fontSize = 58.sp, lineHeight = 66.sp),
        headlineMedium = TextStyle(fontFamily = sans, fontWeight = FontWeight.Bold,
            fontSize = 29.sp, lineHeight = 35.sp),
        headlineSmall = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold,
            fontSize = 23.sp, lineHeight = 29.sp),
        titleLarge = TextStyle(fontFamily = sans, fontWeight = FontWeight.Bold,
            fontSize = 21.sp, lineHeight = 27.sp),
        titleMedium = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp, lineHeight = 23.sp),
        titleSmall = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp, lineHeight = 20.sp),
        bodyLarge = TextStyle(fontFamily = sans, fontSize = 16.sp, lineHeight = 23.sp),
        bodyMedium = TextStyle(fontFamily = sans, fontSize = 14.sp, lineHeight = 21.sp),
        bodySmall = TextStyle(fontFamily = sans, fontSize = 12.sp, lineHeight = 17.sp),
        labelSmall = TextStyle(fontFamily = sans, fontWeight = FontWeight.Medium,
            fontSize = 11.sp, lineHeight = 16.sp),
        labelMedium = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp, lineHeight = 17.sp),
        labelLarge = TextStyle(fontFamily = sans, fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp, lineHeight = 20.sp),
    )
    MaterialTheme(
        colorScheme = colors,
        typography = text,
        shapes = Shapes(
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(17.dp),
            large = RoundedCornerShape(22.dp),
        ),
        content = content,
    )
}

/**
 * Compose components do not all inherit onSurface text: Material3 defaults
 * give text/outlined buttons and active labels the primary accent color.
 * Route their Night content through white while keeping Day's defaults.
 */
@Composable
fun atelierNightActive(): Boolean =
    MaterialTheme.colorScheme.background == Color(0xFF304D70)

@Composable
fun atelierFilledColors(): ButtonColors {
    val colors = MaterialTheme.colorScheme
    return if (atelierNightActive()) ButtonDefaults.buttonColors(
        containerColor = colors.primary,
        contentColor = Color.White,
        disabledContainerColor = colors.surfaceVariant,
        disabledContentColor = Color.White.copy(alpha = 0.65f),
    ) else ButtonDefaults.buttonColors()
}

@Composable
fun atelierOutlinedColors(): ButtonColors =
    if (atelierNightActive()) ButtonDefaults.outlinedButtonColors(
        contentColor = Color.White,
        disabledContentColor = Color.White.copy(alpha = 0.65f),
    ) else ButtonDefaults.outlinedButtonColors()

@Composable
fun atelierTextColors(): ButtonColors =
    if (atelierNightActive()) ButtonDefaults.textButtonColors(
        contentColor = Color.White,
        disabledContentColor = Color.White.copy(alpha = 0.65f),
    ) else ButtonDefaults.textButtonColors()

@Composable
fun atelierTonalColors(): ButtonColors {
    val colors = MaterialTheme.colorScheme
    return if (atelierNightActive()) ButtonDefaults.filledTonalButtonColors(
        containerColor = colors.secondaryContainer,
        contentColor = Color.White,
        disabledContentColor = Color.White.copy(alpha = 0.65f),
    ) else ButtonDefaults.filledTonalButtonColors()
}

@Composable
fun atelierChipColors(): SelectableChipColors {
    val colors = MaterialTheme.colorScheme
    return if (atelierNightActive()) FilterChipDefaults.filterChipColors(
        labelColor = Color.White,
        selectedLabelColor = Color.White,
        selectedContainerColor = colors.secondaryContainer,
        iconColor = Color.White,
        selectedLeadingIconColor = Color.White,
        selectedTrailingIconColor = Color.White,
    ) else FilterChipDefaults.filterChipColors()
}

@Composable
fun atelierInputColors(): TextFieldColors =
    if (atelierNightActive()) OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedLabelColor = Color.White,
        unfocusedLabelColor = Color.White,
        disabledLabelColor = Color.White.copy(alpha = 0.6f),
    ) else OutlinedTextFieldDefaults.colors()

/** Preserve error semantics in button containers; Night messages remain white. */
@Composable
fun atelierErrorTextColor(): Color =
    if (atelierNightActive()) Color.White else MaterialTheme.colorScheme.error

/** Single solid tahini tone for both the progress bar and phase background. */
fun tahiniFill(palette: DesignPalette): Color = if (palette == DesignPalette.DAY) {
    Color(0xFFC5A576)
} else {
    Color(0xFFD5BD94)
}

/**
 * Illustrations mirror the exact approved Day and Night palette surfaces:
 * warm sun for Day, moon and stars for Night. No animation or extra assets.
 */
@Composable
private fun PaletteSymbol(
    palette: DesignPalette,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension * 0.21f
        if (palette == DesignPalette.DAY) {
            val gold = Color(0xFFB86B53)
            drawCircle(color = Color(0xFFE3B87B), radius = radius, center = center)
            repeat(8) { ray ->
                val angle = ray * kotlin.math.PI * 2.0 / 8.0
                val dirX = cos(angle).toFloat()
                val dirY = sin(angle).toFloat()
                drawLine(
                    color = gold,
                    start = Offset(center.x + dirX * radius * 1.35f,
                        center.y + dirY * radius * 1.35f),
                    end = Offset(center.x + dirX * radius * 1.8f,
                        center.y + dirY * radius * 1.8f),
                    strokeWidth = size.minDimension * 0.045f,
                    cap = StrokeCap.Round,
                )
            }
        } else {
            // Cresent cutout uses the palette's actual card surface.
            drawCircle(color = Color(0xFFD5BD94),
                center = Offset(center.x - radius * 0.16f, center.y),
                radius = radius * 1.16f)
            drawCircle(color = Color(0xFF3B5A7A),
                center = Offset(center.x + radius * 0.59f, center.y - radius * 0.38f),
                radius = radius * 1.06f)
            drawCircle(color = Color(0xFFF5F8FF), radius = radius * 0.12f,
                center = Offset(center.x + radius * 1.34f, center.y + radius * 0.47f))
            drawCircle(color = Color(0xFFC5B1FF), radius = radius * 0.09f,
                center = Offset(center.x - radius * 1.38f, center.y - radius * 1.12f))
        }
    }
}

@Composable
private fun PaletteChoiceCard(
    palette: DesignPalette,
    chosen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val day = palette == DesignPalette.DAY
    val surface = if (day) Color(0xFFFFFEF9) else Color(0xFF3B5A7A)
    val text = if (day) Color(0xFF29312D) else Color.White
    val borderColor = if (chosen) {
        if (day) Color(0xFFB86B53) else Color(0xFFD5BD94)
    } else if (day) Color(0xFFDCD4C8) else Color(0xFF607B9C)
    Card(
        modifier = modifier
            .testTag(if (day) "design_palette_day" else "design_palette_night")
            .selectable(selected = chosen, role = Role.RadioButton, onClick = onClick)
            .semantics {
                contentDescription = if (day) "Day, Studio Linen palette"
                    else "Night, Night Blue palette"
            },
        colors = CardDefaults.cardColors(containerColor = surface),
        border = BorderStroke(if (chosen) 2.dp else 1.dp, borderColor),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            PaletteSymbol(palette, Modifier.size(72.dp))
            Text(if (day) "Day" else "Night",
                color = text, style = MaterialTheme.typography.titleMedium)
            Text(if (day) "Studio Linen" else "Night Blue",
                color = text.copy(alpha = 0.87f),
                style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf(
                    if (day) Color(0xFFF7F4ED) else Color(0xFF304D70),
                    surface,
                    if (day) Color(0xFFB86B53) else Color(0xFF4F729C),
                    if (day) Color(0xFFC5A576) else Color(0xFFD5BD94),
                ).forEach { shade ->
                    Box(
                        modifier = Modifier.size(15.dp)
                            .background(shade, RoundedCornerShape(5.dp)),
                    )
                }
            }
            Text(if (chosen) "Selected" else "Select",
                color = text,
                style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun DesignSettingsPanel(
    settings: DesignPreferences,
    currentPalette: DesignPalette,
    currentClockMillis: Long,
    onPreviewHourChange: (Int?) -> Unit,
    onChange: (DesignPreferences) -> Unit,
) {
    // Dragging edits a *draft* time. Commit when the thumb is released:
    // the whole app palette should not abruptly flip under a user's finger.
    var draftNightStart by remember(settings.mode) {
        mutableIntStateOf(settings.nightStartsAtHour)
    }
    val deviceClock = remember(currentClockMillis / 60_000L) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(currentClockMillis))
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Design settings", style = MaterialTheme.typography.headlineSmall)
        Text("Choose a palette or let the time of day switch automatically.",
            style = MaterialTheme.typography.bodyMedium)

        // Explicit visual selections — no slider or clock control in the
        // Day and Night choices.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PaletteChoiceCard(
                palette = DesignPalette.DAY,
                chosen = settings.mode == DesignMode.DAY,
                onClick = { onChange(settings.copy(mode = DesignMode.DAY)) },
                modifier = Modifier.weight(1f),
            )
            PaletteChoiceCard(
                palette = DesignPalette.NIGHT,
                chosen = settings.mode == DesignMode.NIGHT,
                onClick = { onChange(settings.copy(mode = DesignMode.NIGHT)) },
                modifier = Modifier.weight(1f),
            )
        }
        AtelierFilterChip(
            modifier = Modifier.fillMaxWidth(),
            colors = atelierChipColors(),
            selected = settings.mode == DesignMode.AUTO,
            onClick = { onChange(settings.copy(mode = DesignMode.AUTO)) },
            label = { Text("Auto · Switch Day / Night by time") },
        )
        if (settings.mode == DesignMode.AUTO) {
            ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("Night begins at %02d:00".format(draftNightStart),
                        style = MaterialTheme.typography.titleLarge)
                    Text("Slide left for Day and right for Night. The chosen start hour applies when released; Day returns at 06:00.",
                        style = MaterialTheme.typography.bodySmall)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        PaletteSymbol(DesignPalette.DAY, Modifier.size(35.dp))
                        Slider(
                            modifier = Modifier.weight(1f)
                                .testTag("design_auto_night_start_slider")
                                .semantics {
                                    contentDescription = "Night begins at $draftNightStart:00"
                                },
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = if (currentPalette == DesignPalette.DAY)
                                    Color(0xFFC5A576) else Color(0xFFD8CFBF),
                                inactiveTrackColor = Color(0xFF4F729C),
                                activeTickColor = Color(0xFF29312D),
                                inactiveTickColor = Color.White,
                            ),
                            value = draftNightStart.toFloat(),
                            onValueChange = {
                                draftNightStart = it.roundToInt().coerceIn(
                                    DesignClock.MIN_NIGHT_HOUR,
                                    DesignClock.MAX_NIGHT_HOUR,
                                )
                                onPreviewHourChange(draftNightStart)
                            },
                            onValueChangeFinished = {
                                if (draftNightStart != settings.nightStartsAtHour) {
                                    onChange(settings.copy(
                                        nightStartsAtHour = draftNightStart,
                                    ))
                                }
                                onPreviewHourChange(null)
                            },
                            valueRange = DesignClock.MIN_NIGHT_HOUR.toFloat()..
                                DesignClock.MAX_NIGHT_HOUR.toFloat(),
                            steps = DesignClock.MAX_NIGHT_HOUR -
                                DesignClock.MIN_NIGHT_HOUR - 1,
                        )
                        PaletteSymbol(DesignPalette.NIGHT, Modifier.size(35.dp))
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Day · 12:00", style = MaterialTheme.typography.bodySmall)
                        Text("Night · 23:00", style = MaterialTheme.typography.bodySmall)
                    }
                    Text("Currently showing: " +
                        (if (currentPalette == DesignPalette.DAY) "Day" else "Night"),
                        style = MaterialTheme.typography.titleMedium)
                    Text("Auto follows the clock outside Design. Local time: $deviceClock.",
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Text(
            "Session background fills; Break background drains. The tahini " +
                "progress bars show elapsed time. Timer digits remain still.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
fun AtelierAboutPanel() {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Show the actual installed package versionName verbatim (e.g. D-104).
    // Stable checkpoint number and Android numeric versionCode are separate.
    val version = androidx.compose.runtime.remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0)
                .versionName.orEmpty()
        }.getOrDefault("").trim().ifEmpty { "—" }
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("About", modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleLarge)
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Single English LTR identity line, even when the device is
                // configured for Hebrew RTL. The name shrinks if necessary;
                // version and copyright never disappear off-screen.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        // Identical title size for ALL three header values.
                        // Use one shared responsive size, not individual autosizing.
                        val identitySize = if (maxWidth < 300.dp) 13.sp else 15.sp
                        val identityStyle = MaterialTheme.typography.titleMedium.copy(
                            fontSize = identitySize,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            Text(
                                "Atlier Time",
                                modifier = Modifier.weight(1f),
                                style = identityStyle,
                                maxLines = 1,
                                softWrap = false,
                            )
                            Text("Version $version",
                                style = identityStyle,
                                maxLines = 1, softWrap = false)
                            Text("© 2026",
                                style = identityStyle,
                                maxLines = 1, softWrap = false)
                        }
                    }
                }
                Text(
                    "Developed by Avi Yosfan with OpenAI",
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 10.sp,
                        maxFontSize = 14.sp,
                        stepSize = 0.5.sp,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
                HorizontalDivider()
                // D-131: user-approved Vitruvian clock artwork to the LEFT of
                // the unchanged About description, within this existing card.
                // LTR explicitly retains left-image/right-copy in RTL locales.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val artSize = if (maxWidth < 270.dp) 76.dp else 96.dp
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        ) {
                            Image(
                                bitmap = rememberTransparentVitruvianArtwork(),
                                contentDescription = "Atelier Time Vitruvian clock artwork",
                                modifier = Modifier.size(artSize)
                                    .clip(RoundedCornerShape(18.dp))
                                    .testTag("about_description_vitruvian_icon"),
                                contentScale = ContentScale.Fit,
                            )
                            Text(
                                "Atlier Time is a live studio timer that reflects the progress " +
                                    "of an ongoing class—its work sessions, breaks and remaining " +
                                    "time—and makes day-to-day class management easier. " +
                                    "Timed sound cues help keep the class on track.",
                                modifier = Modifier.weight(1f)
                                    .testTag("about_description_text"),
                                textAlign = TextAlign.Start,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
        // Release-preparation links: separate footer cards, NEVER fabricated URLs.
        // The two destination URLs are set to the public privacy policy
        // and the publisher-supplied Instagram profile. Never use fake URLs.
        AtelierAboutExternalLinkCard(
            title = "Privacy Policy",
            description = "Read how Atelier Time handles local app data.",
            url = ATELIER_PRIVACY_POLICY_URL,
            pendingLabel = "Privacy policy link pending publication",
            actionLabel = "Open privacy policy",
            cardTag = "about_privacy_policy_card",
            linkTag = "about_privacy_policy_link",
        )
        AtelierAboutExternalLinkCard(
            title = "Instagram",
            description = "Visit the developer's Instagram profile.",
            url = ATELIER_INSTAGRAM_URL,
            pendingLabel = "Instagram profile link pending confirmation",
            actionLabel = "Open Instagram",
            cardTag = "about_instagram_card",
            linkTag = "about_instagram_link",
            avatarResourceId = R.drawable.instagram_profile_avatar,
        )
        AtelierAboutWhatsAppShareCard()
    }
}

private const val ATELIER_PRIVACY_POLICY_URL = "https://aviy99.github.io/Atelier-Time/privacy-policy.html"
private const val ATELIER_INSTAGRAM_URL = "https://www.instagram.com/aviyosfan/"
// The Google Play package name is fixed; the details link points to the app's
// listing, currently accessible only to eligible testers until public rollout.
private const val ATELIER_GOOGLE_PLAY_URL =
    "https://play.google.com/store/apps/details?id=com.ateliertime.android"

/**
 * Both links now lead to real external HTTPS destinations. The policy is
 * hosted as static HTML through the user-enabled GitHub Pages website.
 * Verify live opening on device before Play Console submission.
 */
/** Offline, bundled Instagram avatar only. No network fetch or refresh. */
@Composable
private fun AtelierAboutExternalLinkCard(
    title: String,
    description: String,
    url: String,
    pendingLabel: String,
    actionLabel: String,
    cardTag: String,
    linkTag: String,
    avatarResourceId: Int? = null,
) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val verifiedScheme = url.startsWith("https://")
    // Night: primary blue is low contrast against the blue footer card.
    // Day retains the existing brown primary accent.
    val linkColors = ButtonDefaults.textButtonColors(
        contentColor = if (MaterialTheme.colorScheme.onSurface.luminance() > 0.5f)
            MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.primary,
    )
    OutlinedCard(modifier = Modifier.fillMaxWidth().testTag(cardTag)) {
        if (avatarResourceId == null) {
            // Keep the Privacy Policy card unchanged.
            Column(
                modifier = Modifier.fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(
                    if (verifiedScheme) description else pendingLabel,
                    style = MaterialTheme.typography.bodySmall,
                )
                AtelierTextButton(
                    modifier = Modifier.testTag(linkTag),
                    colors = linkColors,
                    enabled = verifiedScheme,
                    onClick = { if (verifiedScheme) uriHandler.openUri(url) },
                ) {
                    Text(actionLabel)
                }
            }
        } else {
            // Fixed left-text/right-photo layout, even when the device is RTL.
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(
                    modifier = Modifier.fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (verifiedScheme) description else pendingLabel,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        AtelierTextButton(
                            modifier = Modifier.testTag(linkTag),
                            colors = linkColors,
                            enabled = verifiedScheme,
                            onClick = { if (verifiedScheme) uriHandler.openUri(url) },
                        ) {
                            Text(actionLabel)
                        }
                    }
                    Image(
                        painter = painterResource(id = avatarResourceId),
                        contentDescription = "Instagram profile image",
                        modifier = Modifier.size(64.dp).clip(CircleShape)
                            .testTag("about_instagram_avatar"),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
        }
    }
}

/**
 * D-132: make only the pale OUTER matte transparent, retaining every pixel
 * of the user's approved Vitruvian clock drawing, parchment and numerals.
 * Flood-fill near-white neutral pixels reachable from the bitmap edges;
 * do NOT globally key out pale colors inside the illustration.
 */
@Composable
private fun rememberTransparentVitruvianArtwork(): androidx.compose.ui.graphics.ImageBitmap {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(context) {
        val source = BitmapFactory.decodeResource(
            context.resources, R.drawable.atelier_vitruvian_clock,
        )
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        // Outer matte is almost white and low-chroma; parchment is golden.
        fun isMatte(pixel: Int): Boolean {
            val r = android.graphics.Color.red(pixel)
            val g = android.graphics.Color.green(pixel)
            val b = android.graphics.Color.blue(pixel)
            return minOf(r, g, b) >= 228 && maxOf(r, g, b) - minOf(r, g, b) <= 30
        }
        val external = BooleanArray(pixels.size)
        val queue = IntArray(pixels.size)
        var next = 0
        var length = 0
        fun visit(index: Int) {
            if (!external[index] && isMatte(pixels[index])) {
                external[index] = true
                queue[length++] = index
            }
        }
        for (x in 0 until w) {
            visit(x)
            visit((h - 1) * w + x)
        }
        for (y in 0 until h) {
            visit(y * w)
            visit(y * w + w - 1)
        }
        while (next < length) {
            val i = queue[next++]
            val x = i % w
            val y = i / w
            if (x > 0) visit(i - 1)
            if (x + 1 < w) visit(i + 1)
            if (y > 0) visit(i - w)
            if (y + 1 < h) visit(i + w)
        }
        // Remove only background pixels; keep foreground color and detail.
        for (i in pixels.indices) {
            if (external[i]) pixels[i] = android.graphics.Color.TRANSPARENT
        }
        val result = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        result.setPixels(pixels, 0, w, 0, 0, w, h)
        result.asImageBitmap()
    }
}

private fun shareAtelierTimeOnWhatsApp(context: Context) {
    // D162: share Atelier Time's Google Play listing, never the developer's
    // unrelated Instagram profile. Before Production public availability,
    // only eligible testers may access the Play listing.
    // WhatsApp wa.me/?text= opens a draft for a recipient chosen by the user.
    // No network call is made by Atelier Time itself and nothing is sent
    // until the user chooses a recipient and confirms in WhatsApp.
    val text = "Atelier Time — an art studio timer for artists\n" +
        "Google Play:\n$ATELIER_GOOGLE_PLAY_URL"
    val link = android.net.Uri.parse(
        "https://wa.me/?text=" + android.net.Uri.encode(text),
    )
    for (packageName in listOf("com.whatsapp", "com.whatsapp.w4b")) {
        val openWhatsApp = Intent(Intent.ACTION_VIEW, link).apply {
            setPackage(packageName)
        }
        try {
            context.startActivity(openWhatsApp)
            return
        } catch (_: ActivityNotFoundException) {
            // This variant of WhatsApp is unavailable; try another.
        } catch (_: SecurityException) {
            // Target declined the request; use the system share sheet.
        }
    }
    // If direct WhatsApp linking is unavailable, always offer a visible
    // Android Sharesheet, with WhatsApp among the choices if installed.
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    try {
        context.startActivity(Intent.createChooser(send, "Share Atelier Time"))
    } catch (_: ActivityNotFoundException) {
        android.widget.Toast.makeText(
            context, "No sharing app available", android.widget.Toast.LENGTH_SHORT,
        ).show()
    } catch (_: SecurityException) {
        android.widget.Toast.makeText(
            context, "Sharing is unavailable", android.widget.Toast.LENGTH_SHORT,
        ).show()
    }
}

@Composable
private fun AtelierAboutWhatsAppShareCard() {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Make the entire share card tappable, not just the icon, so the action
    // remains discoverable even above the Android navigation bar.
    OutlinedCard(
        onClick = { shareAtelierTimeOnWhatsApp(context) },
        modifier = Modifier.fillMaxWidth().testTag("about_share_card"),
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Share with a friend", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Send Atelier Time to a friend via WhatsApp.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        "Share the Google Play link (tester access may be required).",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                IconButton(
                    onClick = { shareAtelierTimeOnWhatsApp(context) },
                    modifier = Modifier.size(56.dp).testTag("about_whatsapp_share"),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_whatsapp_share),
                        contentDescription = "Share Atelier Time via WhatsApp",
                        tint = Color(0xFF25D366),
                        modifier = Modifier.size(40.dp),
                    )
                }
            }
        }
    }
}
