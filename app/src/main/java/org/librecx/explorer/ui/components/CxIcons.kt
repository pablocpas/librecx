package org.librecx.explorer.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lan
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.librecx.explorer.data.model.FileCategory
import org.librecx.explorer.data.model.LibraryCategory
import org.librecx.explorer.data.model.NetworkProtocol

/**
 * Bespoke multi-tone Material 3 Expressive icon system inspired by CX File Explorer's
 * large, instantly recognizable visual language (58-64dp home icons, crisp two-tone folder
 * and file-type badges with extension pills).
 */
object CxIcons {

    // Rich, distinct two-tone gradient pairs per semantic category
    private val StorageGrad = Color(0xFFFF9F43) to Color(0xFFE06D22)
    private val SdGrad = Color(0xFF26A69A) to Color(0xFF00796B)
    private val DownloadsGrad = Color(0xFF42A5F5) to Color(0xFF1976D2)
    private val AppsGrad = Color(0xFF66BB6A) to Color(0xFF2E7D32)
    private val TrashGrad = Color(0xFFEF5350) to Color(0xFFC62828)
    private val CameraGrad = Color(0xFFFFB74D) to Color(0xFFF57C00)
    private val BookmarkGrad = Color(0xFFAB47BC) to Color(0xFF7B1FA2)

    private val ImagesGrad = Color(0xFF38BDF8) to Color(0xFF0284C7)
    private val AudioGrad = Color(0xFFC084FC) to Color(0xFF7E22CE)
    private val VideosGrad = Color(0xFFFB7185) to Color(0xFFE11D48)
    private val DocsGrad = Color(0xFF2DD4BF) to Color(0xFF0F766E)
    private val NewFilesGrad = Color(0xFFFBBF24) to Color(0xFFD97706)
    private val ApksGrad = Color(0xFF4ADE80) to Color(0xFF15803D)
    private val ArchivesGrad = Color(0xFFF59E0B) to Color(0xFFB45309)

    private val AccessPcGrad = Color(0xFF6366F1) to Color(0xFF4338CA)
    private val SmbGrad = Color(0xFF14B8A6) to Color(0xFF0F766E)
    private val FtpGrad = Color(0xFFFB923C) to Color(0xFFEA580C)
    private val FtpsGrad = Color(0xFFF59E0B) to Color(0xFFB45309)
    private val SftpGrad = Color(0xFF8B5CF6) to Color(0xFF6D28D9)
    private val WebDavGrad = Color(0xFF3B82F6) to Color(0xFF1D4ED8)
    private val CloudGrad = Color(0xFF22C55E) to Color(0xFF15803D)

    @Composable
    fun ExpressiveTileBadge(
        icon: ImageVector,
        gradientColors: Pair<Color, Color>,
        size: Dp = 62.dp,
        miniPill: String? = null
    ) {
        Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
            // Soft expressive squircle with subtle two-tone gradient
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(gradientColors.first, gradientColors.second)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                // Subtle glass highlight in upper-left for tactile Material 3 Expressive depth
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.16f),
                        radius = this.size.width * 0.48f,
                        center = Offset(this.size.width * 0.22f, this.size.height * 0.16f)
                    )
                }
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.50f)
                )
            }
            if (!miniPill.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xFF1A1A1A).copy(alpha = 0.78f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 2.dp, y = 2.dp)
                ) {
                    Text(
                        text = miniPill,
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 10.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
        }
    }

    @Composable
    fun MainStorageIcon(usageFraction: Float, size: Dp = 62.dp) {
        Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Brush.linearGradient(listOf(StorageGrad.first, StorageGrad.second))),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.16f),
                        radius = this.size.width * 0.45f,
                        center = Offset(this.size.width * 0.22f, this.size.height * 0.16f)
                    )
                    // Subtle integrated storage fill bar at bottom of icon
                    val barW = this.size.width * 0.64f
                    val barH = 4.dp.toPx()
                    val left = (this.size.width - barW) / 2f
                    val top = this.size.height - 10.dp.toPx()
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.28f),
                        topLeft = Offset(left, top),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barH / 2f)
                    )
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(left, top),
                        size = Size(barW * usageFraction.coerceIn(0.08f, 1f), barH),
                        cornerRadius = CornerRadius(barH / 2f)
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.PhoneAndroid,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .size(size * 0.46f)
                        .offset(y = (-3).dp)
                )
            }
        }
    }

    @Composable
    fun SdCardIcon(size: Dp = 62.dp) = ExpressiveTileBadge(Icons.Rounded.SdStorage, SdGrad, size, miniPill = "SD")

    @Composable
    fun DownloadsIcon(size: Dp = 62.dp) = ExpressiveTileBadge(Icons.Rounded.Download, DownloadsGrad, size)

    @Composable
    fun AppsIcon(size: Dp = 62.dp) = ExpressiveTileBadge(Icons.Rounded.Apps, AppsGrad, size)

    @Composable
    fun RecycleBinIcon(size: Dp = 62.dp) = ExpressiveTileBadge(Icons.Rounded.DeleteOutline, TrashGrad, size)

    @Composable
    fun CameraFolderIcon(size: Dp = 62.dp) = ExpressiveTileBadge(Icons.Rounded.PhotoCamera, CameraGrad, size)

    @Composable
    fun BookmarkFolderIcon(size: Dp = 62.dp) = CustomFolderGlyph(
        size = size,
        backColor = BookmarkGrad.second,
        frontTop = BookmarkGrad.first,
        frontBottom = BookmarkGrad.second
    )

    @Composable
    fun AccessPcIcon(size: Dp = 62.dp) = ExpressiveTileBadge(Icons.Rounded.WifiTethering, AccessPcGrad, size, miniPill = "FTP")

    @Composable
    fun AddLocationIcon(size: Dp = 62.dp) {
        val primary = MaterialTheme.colorScheme.primary
        val container = MaterialTheme.colorScheme.primaryContainer
        Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRoundRect(
                    color = container.copy(alpha = 0.65f),
                    cornerRadius = CornerRadius(20.dp.toPx())
                )
                drawRoundRect(
                    color = primary.copy(alpha = 0.5f),
                    cornerRadius = CornerRadius(20.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = primary,
                modifier = Modifier.size(size * 0.5f)
            )
        }
    }

    @Composable
    fun LibraryCategoryIcon(category: LibraryCategory, size: Dp = 62.dp) {
        when (category) {
            LibraryCategory.IMAGES -> ExpressiveTileBadge(Icons.Rounded.Image, ImagesGrad, size)
            LibraryCategory.AUDIO -> ExpressiveTileBadge(Icons.Rounded.MusicNote, AudioGrad, size)
            LibraryCategory.VIDEOS -> ExpressiveTileBadge(Icons.Rounded.PlayArrow, VideosGrad, size)
            LibraryCategory.DOCUMENTS -> ExpressiveTileBadge(Icons.Rounded.Description, DocsGrad, size)
            LibraryCategory.NEW_FILES -> ExpressiveTileBadge(Icons.Rounded.NewReleases, NewFilesGrad, size)
            LibraryCategory.APKS -> ExpressiveTileBadge(Icons.Rounded.Android, ApksGrad, size, miniPill = "APK")
            LibraryCategory.ARCHIVES -> ExpressiveTileBadge(Icons.Rounded.FolderZip, ArchivesGrad, size, miniPill = "ZIP")
        }
    }

    @Composable
    fun NetworkProtocolIcon(protocol: NetworkProtocol, size: Dp = 62.dp) {
        when (protocol) {
            NetworkProtocol.SMB -> ExpressiveTileBadge(Icons.Rounded.Lan, SmbGrad, size, miniPill = "SMB")
            NetworkProtocol.FTP -> ExpressiveTileBadge(Icons.Rounded.Dns, FtpGrad, size, miniPill = "FTP")
            NetworkProtocol.FTPS -> ExpressiveTileBadge(Icons.Rounded.Lock, FtpsGrad, size, miniPill = "FTPS")
            NetworkProtocol.SFTP -> ExpressiveTileBadge(Icons.Rounded.Lock, SftpGrad, size, miniPill = "SFTP")
            NetworkProtocol.WEBDAV -> ExpressiveTileBadge(Icons.Rounded.Cloud, WebDavGrad, size, miniPill = "DAV")
            NetworkProtocol.SAF_CLOUD -> ExpressiveTileBadge(Icons.Rounded.Cloud, CloudGrad, size, miniPill = "SAF")
        }
    }

    /**
     * Iconic warm two-tone tabbed folder glyph using `drawWithCache` (zero Path/Brush allocations per frame).
     */
    @Composable
    fun CustomFolderGlyph(
        size: Dp = 44.dp,
        backColor: Color = Color(0xFFD97706),
        frontTop: Color = Color(0xFFFFB74D),
        frontBottom: Color = Color(0xFFF59E0B)
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .drawWithCache {
                    val w = this.size.width
                    val h = this.size.height
                    val padX = w * 0.06f
                    val padY = h * 0.12f

                    val backPath = Path().apply {
                        moveTo(padX + w * 0.08f, padY)
                        lineTo(w * 0.42f, padY)
                        lineTo(w * 0.50f, padY + h * 0.11f)
                        lineTo(w - padX - w * 0.08f, padY + h * 0.11f)
                        quadraticTo(w - padX, padY + h * 0.11f, w - padX, padY + h * 0.21f)
                        lineTo(w - padX, h - padY)
                        lineTo(padX, h - padY)
                        lineTo(padX, padY + h * 0.08f)
                        quadraticTo(padX, padY, padX + w * 0.08f, padY)
                        close()
                    }
                    val flapTop = padY + h * 0.18f
                    val flapH = h - padY - flapTop
                    val flapBrush = Brush.verticalGradient(listOf(frontTop, frontBottom))
                    val flapCorner = CornerRadius(w * 0.12f)
                    val highlightColor = Color.White.copy(alpha = 0.28f)

                    onDrawBehind {
                        drawPath(backPath, color = backColor)
                        drawRoundRect(
                            brush = flapBrush,
                            topLeft = Offset(padX, flapTop),
                            size = Size(w - padX * 2f, flapH),
                            cornerRadius = flapCorner
                        )
                        drawRoundRect(
                            color = highlightColor,
                            topLeft = Offset(padX + w * 0.06f, flapTop + h * 0.04f),
                            size = Size(w - padX * 2f - w * 0.12f, h * 0.035f),
                            cornerRadius = CornerRadius(h * 0.02f)
                        )
                    }
                }
        )
    }

    /**
     * Crisp Material 3 folded-page file icon using `drawWithCache` (zero Path/Brush allocations per frame).
     */
    @Composable
    fun CustomFileGlyph(
        fileName: String,
        category: FileCategory,
        size: Dp = 44.dp
    ) {
        if (category == FileCategory.FOLDER) {
            CustomFolderGlyph(size = size)
            return
        }
        val ext = fileName.substringAfterLast('.', "").uppercase().take(4)
        val (topColor, bottomColor) = when (category) {
            FileCategory.IMAGE -> ImagesGrad
            FileCategory.VIDEO -> VideosGrad
            FileCategory.AUDIO -> AudioGrad
            FileCategory.DOCUMENT -> DocsGrad
            FileCategory.ARCHIVE -> ArchivesGrad
            FileCategory.APK -> ApksGrad
            FileCategory.CODE -> AccessPcGrad
            else -> Color(0xFF78909C) to Color(0xFF546E7A)
        }

        Box(
            modifier = Modifier
                .size(size)
                .drawWithCache {
                    val w = this.size.width
                    val h = this.size.height
                    val l = w * 0.14f
                    val r = w * 0.86f
                    val t = h * 0.08f
                    val b = h * 0.92f
                    val fold = w * 0.22f

                    val page = Path().apply {
                        moveTo(l + w * 0.08f, t)
                        lineTo(r - fold, t)
                        lineTo(r, t + fold)
                        lineTo(r, b - h * 0.08f)
                        quadraticTo(r, b, r - w * 0.08f, b)
                        lineTo(l + w * 0.08f, b)
                        quadraticTo(l, b, l, b - h * 0.08f)
                        lineTo(l, t + h * 0.08f)
                        quadraticTo(l, t, l + w * 0.08f, t)
                        close()
                    }
                    val corner = Path().apply {
                        moveTo(r - fold, t)
                        lineTo(r - fold, t + fold)
                        lineTo(r, t + fold)
                        close()
                    }
                    val pageBrush = Brush.linearGradient(listOf(topColor, bottomColor))
                    val cornerColor = Color.White.copy(alpha = 0.35f)

                    onDrawBehind {
                        drawPath(page, brush = pageBrush)
                        drawPath(corner, color = cornerColor)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (ext.isNotEmpty() && size >= 36.dp) {
                Text(
                    text = ext,
                    color = Color.White,
                    fontSize = if (ext.length >= 4) 8.sp else 9.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    modifier = Modifier.offset(y = 4.dp)
                )
            } else {
                val glyph = when (category) {
                    FileCategory.IMAGE -> Icons.Rounded.Image
                    FileCategory.VIDEO -> Icons.Rounded.PlayArrow
                    FileCategory.AUDIO -> Icons.Rounded.AudioFile
                    FileCategory.DOCUMENT -> Icons.Rounded.Description
                    FileCategory.ARCHIVE -> Icons.Rounded.FolderZip
                    FileCategory.APK -> Icons.Rounded.Android
                    FileCategory.CODE -> Icons.Rounded.Code
                    else -> Icons.Rounded.Description
                }
                Icon(
                    imageVector = glyph,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.42f).offset(y = 3.dp)
                )
            }
        }
    }
}
