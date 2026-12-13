package com.tanukee.flakesight

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.icu.text.DateFormat
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import com.tanukee.flakesight.core.ShareCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale

/**
 * The Share button of the resort and webcam screens: the link, or an image of
 * the webcam with the resort's name and conditions (decision D23), offered once
 * a picture is on screen. Port of `ShareMenu`.
 */
@Composable
internal fun ShareMenu(linkURL: String, linkTitle: String, card: ShareCard?, image: Bitmap?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isShowingMenu by remember { mutableStateOf(false) }
    val text = card?.let { shareCardText(it, LocalConfiguration.current.locales[0]) }
    Box {
        IconButton(onClick = { isShowingMenu = true }) {
            Icon(painterResource(R.drawable.ic_share), contentDescription = stringResource(R.string.share))
        }
        DropdownMenu(expanded = isShowingMenu, onDismissRequest = { isShowingMenu = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.share_link)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_link), null) },
                onClick = {
                    isShowingMenu = false
                    shareLink(context, linkURL, linkTitle)
                },
            )
            if (text != null && image != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.share_image)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_photo), null) },
                    onClick = {
                        isShowingMenu = false
                        scope.launch { shareImage(context, text, image) }
                    },
                )
            }
        }
    }
}

/** Every line of the shared image, written from [ShareCard]'s values. Port of `ShareCard`'s wording. */
internal data class ShareCardText(
    val resortName: String,
    val webcamName: String,
    /** "Taken on 28 Nov at 10:40", or "Time unknown". */
    val captureLine: String,
    /** "Snow depth: Summit 105 · Base 60 cm". */
    val depthLine: String?,
    /** "Off-piste, Météo-France avalanche bulletin of 21 Nov". */
    val depthSourceLine: String?,
    /** "Snow expected: 17 cm at the summit by Wed 3 Dec". */
    val forecastLine: String?,
    /** "Open-Meteo forecast of 28 Nov". */
    val forecastSourceLine: String?,
    /** "© Les Saisies · via Webcam HD". */
    val creditLine: String,
    val fileName: String,
) {
    /** Every line in reading order, for the image's description where the receiving app keeps one. */
    val description: String
        get() = listOfNotNull(resortName, webcamName, captureLine, depthLine, forecastLine, creditLine, ShareCard.APP_NAME)
            .joinToString(". ")
}

@Composable
internal fun shareCardText(card: ShareCard, locale: Locale): ShareCardText {
    val captured = card.capturedAt
    val captureLine = if (captured != null) {
        val zone = android.icu.util.TimeZone.getTimeZone(captured.zone.id)
        val instant = Date.from(captured.toInstant())
        val day = DateFormat.getInstanceForSkeleton(if (card.captureShowsYear) "dMMMy" else "dMMM", locale)
            .apply { timeZone = zone }.format(instant)
        val time = DateFormat.getTimeInstance(DateFormat.SHORT, locale).apply { timeZone = zone }.format(instant)
        stringResource(R.string.taken_on_at, day, time)
    } else {
        stringResource(R.string.time_unknown)
    }
    val depth = card.snowDepth
    val summary = card.snowSummary
    val forecastLine = summary?.let {
        val amount = centimetres(it.centimetres, locale)
        val day = dayLabel(it.lastDay, "EEEdMMM", locale)
        if (it.isSummit) stringResource(R.string.snow_expected_at_summit_by, amount, day)
        else stringResource(R.string.snow_expected_by, amount, day)
    }
    return ShareCardText(
        resortName = card.resortName,
        webcamName = card.webcamName,
        captureLine = captureLine,
        depthLine = depth?.let { stringResource(R.string.snow_depth_line, compactSnowDepth(it, locale)) },
        depthSourceLine = depth?.let { stringResource(R.string.bulletin_source, dayLabel(it.observedOn, "dMMM", locale)) },
        forecastLine = forecastLine,
        forecastSourceLine = card.forecastFetchedOn?.takeIf { forecastLine != null }
            ?.let { stringResource(R.string.open_meteo_forecast_of, dayLabel(it, "dMMM", locale)) },
        creditLine = card.owner?.let { stringResource(R.string.owner_via_provider, it, card.providerName) }
            ?: stringResource(R.string.via_provider, card.providerName),
        fileName = card.fileName,
    )
}

/** A calendar day in the locale's words, "15 Jan" or "Sun 17 Jan", whatever the device's time zone. */
private fun dayLabel(day: LocalDate, skeleton: String, locale: Locale): String =
    DateFormat.getInstanceForSkeleton(skeleton, locale)
        .apply { timeZone = android.icu.util.TimeZone.GMT_ZONE }
        .format(Date.from(day.atStartOfDay().toInstant(ZoneOffset.UTC)))

private fun shareLink(context: Context, url: String, title: String) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, url)
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TITLE, title)
    }
    context.startActivity(Intent.createChooser(send, null))
}

/** Draws the image, writes it to the cache and hands it to the share sheet. */
private suspend fun shareImage(context: Context, text: ShareCardText, image: Bitmap) {
    val file = withContext(Dispatchers.Default) {
        val bitmap = ShareCardImage.draw(text, image)
        // Only the last shared image is kept.
        val folder = File(context.cacheDir, "shared").apply {
            mkdirs()
            listFiles()?.forEach { it.delete() }
        }
        File(folder, text.fileName).also { file ->
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            bitmap.recycle()
        }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/jpeg"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TITLE, text.description)
        clipData = ClipData.newUri(context.contentResolver, text.description, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null))
}

/**
 * The image Share sends (decision D23): the webcam's picture across the top
 * with the resort's name over it, then the capture time, the snow figures and
 * the credit on a dark band. Always 1080 × 1350 pixels, the 4:5 portrait social
 * apps keep whole. Port of `ShareCardView`.
 */
internal object ShareCardImage {
    const val WIDTH = 1080
    const val HEIGHT = 1350
    private const val MARGIN = 56f
    private val band = Color.rgb(18, 23, 31)
    private val secondary = Color.argb(179, 255, 255, 255)

    /** The picture takes the room the snow figures leave. */
    fun imageHeight(text: ShareCardText): Int = if (text.depthLine == null && text.forecastLine == null) 1060 else 860

    fun draw(text: ShareCardText, image: Bitmap): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(band)
        val pictureHeight = imageHeight(text).toFloat()
        drawPicture(canvas, image, pictureHeight)

        // Fades into the band so the name reads on any sky.
        val fade = Paint().apply {
            shader = LinearGradient(
                0f, 0f, 0f, pictureHeight,
                intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, (band and 0x00FFFFFF) or (191 shl 24), band),
                floatArrayOf(0f, 0.55f, 0.88f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), pictureHeight, fade)

        val width = WIDTH - 2 * MARGIN
        val name = paint(84f, 700).apply { setShadowLayer(8f, 0f, 0f, Color.argb(89, 0, 0, 0)) }
        drawLine(canvas, text.resortName, pictureHeight - 8f - name.descent(), width, name)

        var y = pictureHeight + 20f
        y = drawBelow(canvas, text.webcamName, y, width, paint(36f, 600), 0.7f)
        y = drawBelow(canvas, text.captureLine, y + 6f, width, paint(32f, 400, secondary), 0.7f)

        // The figures sit in the middle of the room between the capture line and the credit.
        val figures = listOfNotNull(
            text.depthLine?.let { it to text.depthSourceLine },
            text.forecastLine?.let { it to text.forecastSourceLine },
        )
        val creditBaseline = HEIGHT - 48f
        if (figures.isNotEmpty()) {
            val line = paint(40f, 600)
            val source = paint(24f, 400, secondary)
            val heights = figures.map { (_, src) -> lineHeight(line) + if (src != null) 4f + lineHeight(source) else 0f }
            val total = heights.sum() + 22f * (figures.size - 1)
            val creditTop = creditBaseline + paint(30f, 600).ascent()
            var top = y + ((creditTop - y) - total) / 2
            for ((figure, src) in figures) {
                top = drawBelow(canvas, figure, top, width, paint(40f, 600), 0.6f)
                if (src != null) top = drawBelow(canvas, src, top + 4f, width, paint(24f, 400, secondary), 0.6f)
                top += 22f
            }
        }

        val app = paint(30f, 600)
        val appWidth = app.measureText(ShareCard.APP_NAME)
        canvas.drawText(ShareCard.APP_NAME, WIDTH - MARGIN - appWidth, creditBaseline, app)
        drawLine(canvas, text.creditLine, creditBaseline, width - appWidth - 24f, paint(24f, 400, secondary), 0.6f)
        return bitmap
    }

    /** The picture, filling its area and cropped around its centre. */
    private fun drawPicture(canvas: Canvas, image: Bitmap, height: Float) {
        val target = RectF(0f, 0f, WIDTH.toFloat(), height)
        val scale = maxOf(target.width() / image.width, target.height() / image.height)
        val cropWidth = (target.width() / scale).toInt().coerceAtMost(image.width)
        val cropHeight = (target.height() / scale).toInt().coerceAtMost(image.height)
        val left = (image.width - cropWidth) / 2
        val top = (image.height - cropHeight) / 2
        canvas.drawBitmap(image, Rect(left, top, left + cropWidth, top + cropHeight), target, Paint(Paint.FILTER_BITMAP_FLAG))
    }

    private fun paint(size: Float, weight: Int, color: Int = Color.WHITE) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = Typeface.create(Typeface.DEFAULT, weight, false)
    }

    private fun lineHeight(paint: Paint) = paint.descent() - paint.ascent()

    /** Draws a line whose top is at [top], and returns where the next line starts. */
    private fun drawBelow(canvas: Canvas, text: String, top: Float, width: Float, paint: TextPaint, minimumScale: Float): Float {
        val fitted = fit(text, width, paint, minimumScale)
        canvas.drawText(fitted, MARGIN, top - paint.ascent(), paint)
        return top + lineHeight(paint)
    }

    /** One line at [baseline], shrunk down to [minimumScale] of its size, then cut with an ellipsis. */
    private fun drawLine(canvas: Canvas, text: String, baseline: Float, width: Float, paint: TextPaint, minimumScale: Float = 0.6f) {
        canvas.drawText(fit(text, width, paint, minimumScale), MARGIN, baseline, paint)
    }

    private fun fit(text: String, width: Float, paint: TextPaint, minimumScale: Float): String {
        val measured = paint.measureText(text)
        if (measured > width) paint.textSize *= maxOf(minimumScale, width / measured)
        return TextUtils.ellipsize(text, paint, width, TextUtils.TruncateAt.END).toString()
    }
}
