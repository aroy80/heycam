package heycam.core.imaging

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import heycam.core.common.DispatcherProvider
import heycam.core.model.ImageInfo
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.withContext

/**
 * Composes front and back ID card scans onto one white A4 portrait sheet (200 DPI: 1654 × 2339 px)
 * using ISO/IEC 7810 ID-1 card proportions (85.6 × 53.98 mm). Never writes EXIF/GPS metadata.
 */
@Singleton
internal class BitmapIdCardComposer @Inject constructor(
    private val dispatchers: DispatcherProvider,
) : IdCardComposer {

    override suspend fun compose(
        front: ImageInfo,
        back: ImageInfo,
        out: File,
        layout: IdCardLayout,
        drawBorder: Boolean,
    ): ImageInfo = withContext(dispatchers.default) {
        val frontFile = File(front.path)
        val backFile = File(back.path)
        if (!frontFile.isFile) throw IOException("front ID card image is missing")
        if (!backFile.isFile) throw IOException("back ID card image is missing")

        val sheet = Bitmap.createBitmap(A4_WIDTH_PX, A4_HEIGHT_PX, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(sheet)
            canvas.drawColor(Color.WHITE)

            val (frontSlot, backSlot) = slotsFor(layout)
            val maxSlotEdge = maxOf(frontSlot.width(), frontSlot.height()).roundToInt()

            drawCardInto(canvas, frontFile, frontSlot, maxSlotEdge, drawBorder)
            drawCardInto(canvas, backFile, backSlot, maxSlotEdge, drawBorder)

            Codec.write(sheet, ImageFormat.JPEG, OUTPUT_QUALITY, out)
            ImageInfo(out.absolutePath, sheet.width, sheet.height, out.length(), ImageFormat.JPEG.mime)
        } finally {
            sheet.recycle()
        }
    }

    private fun drawCardInto(
        canvas: Canvas,
        file: File,
        slot: RectF,
        maxEdgePx: Int,
        drawBorder: Boolean,
    ) {
        val decoded = Codec.decode(file) { size -> Codec.fitScale(size, maxEdgePx) }
        try {
            val scale = min(slot.width() / decoded.width, slot.height() / decoded.height)
            val drawW = decoded.width * scale
            val drawH = decoded.height * scale
            val left = slot.left + (slot.width() - drawW) / 2f
            val top = slot.top + (slot.height() - drawH) / 2f
            val dst = RectF(left, top, left + drawW, top + drawH)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(decoded, Rect(0, 0, decoded.width, decoded.height), dst, paint)
            if (drawBorder) {
                val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = BORDER_COLOR
                    strokeWidth = BORDER_PX
                }
                canvas.drawRect(dst, border)
            }
        } finally {
            decoded.recycle()
        }
    }

    private fun slotsFor(layout: IdCardLayout): Pair<RectF, RectF> = when (layout) {
        IdCardLayout.STACKED -> {
            val cardW = A4_WIDTH_PX * 0.72f
            val cardH = cardW * ID1_ASPECT_H_OVER_W
            val left = (A4_WIDTH_PX - cardW) / 2f
            val gap = A4_HEIGHT_PX * 0.06f
            val top = (A4_HEIGHT_PX - (cardH * 2f + gap)) / 2f
            RectF(left, top, left + cardW, top + cardH) to
                RectF(left, top + cardH + gap, left + cardW, top + cardH * 2f + gap)
        }
        IdCardLayout.SIDE_BY_SIDE -> {
            val gap = A4_WIDTH_PX * 0.04f
            val margin = A4_WIDTH_PX * 0.06f
            val cardW = (A4_WIDTH_PX - margin * 2f - gap) / 2f
            val cardH = cardW * ID1_ASPECT_H_OVER_W
            val top = (A4_HEIGHT_PX - cardH) / 2f
            RectF(margin, top, margin + cardW, top + cardH) to
                RectF(margin + cardW + gap, top, margin + cardW * 2f + gap, top + cardH)
        }
    }

    companion object {
        const val A4_WIDTH_PX = 1654
        const val A4_HEIGHT_PX = 2339
        private const val ID1_ASPECT_H_OVER_W = 53.98f / 85.60f
        private const val OUTPUT_QUALITY = 92
        private const val BORDER_COLOR = 0xFFCBD5E1.toInt()
        private const val BORDER_PX = 3f
    }
}
