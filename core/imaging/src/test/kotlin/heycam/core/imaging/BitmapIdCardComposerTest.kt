package heycam.core.imaging

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import com.google.common.truth.Truth.assertThat
import heycam.core.model.ImageInfo
import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BitmapIdCardComposerTest {
    @get:Rule val temp = TemporaryFolder()

    private val composer = BitmapIdCardComposer(TestDispatchers)

    private fun solidCard(name: String, color: Int, w: Int = 856, h: Int = 540): ImageInfo {
        val file = File(temp.root, name)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        try {
            Codec.write(bmp, ImageFormat.JPEG, 95, file)
        } finally {
            bmp.recycle()
        }
        return ImageInfo(file.absolutePath, w, h, file.length(), "image/jpeg")
    }

    @Test
    fun stackedLayoutPlacesFrontAboveBackOnWhiteA4Sheet() = runTest {
        val front = solidCard("front.jpg", Color.rgb(210, 40, 40))
        val back = solidCard("back.jpg", Color.rgb(30, 80, 210))
        val out = File(temp.root, "stacked.jpg")

        val info = composer.compose(front, back, out, IdCardLayout.STACKED, drawBorder = true)

        assertThat(info.widthPx).isEqualTo(BitmapIdCardComposer.A4_WIDTH_PX)
        assertThat(info.heightPx).isEqualTo(BitmapIdCardComposer.A4_HEIGHT_PX)
        assertThat(info.mime).isEqualTo("image/jpeg")
        assertThat(out.length()).isGreaterThan(0L)

        val sheet = BitmapFactory.decodeFile(info.path)
        // Outer corner is white A4 paper.
        val corner = sheet.getPixel(20, 20)
        assertThat(Color.red(corner)).isGreaterThan(240)
        assertThat(Color.green(corner)).isGreaterThan(240)
        assertThat(Color.blue(corner)).isGreaterThan(240)

        // Upper-middle holds the red front card; lower-middle holds the blue back card.
        val topCenter = sheet.getPixel(sheet.width / 2, sheet.height / 3)
        assertThat(Color.red(topCenter)).isGreaterThan(170)
        assertThat(Color.blue(topCenter)).isLessThan(90)

        val bottomCenter = sheet.getPixel(sheet.width / 2, (sheet.height * 2) / 3)
        assertThat(Color.blue(bottomCenter)).isGreaterThan(170)
        assertThat(Color.red(bottomCenter)).isLessThan(90)

        // No EXIF orientation or GPS metadata leaks into the composed sheet.
        val exif = ExifInterface(out.absolutePath)
        assertThat(exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE)).isNull()
        sheet.recycle()
    }

    @Test
    fun sideBySideLayoutPlacesFrontLeftOfBack() = runTest {
        val front = solidCard("front.jpg", Color.rgb(210, 40, 40))
        val back = solidCard("back.jpg", Color.rgb(30, 80, 210))
        val out = File(temp.root, "side.jpg")

        val info = composer.compose(front, back, out, IdCardLayout.SIDE_BY_SIDE, drawBorder = false)
        val sheet = BitmapFactory.decodeFile(info.path)

        val leftCenter = sheet.getPixel(sheet.width / 4, sheet.height / 2)
        assertThat(Color.red(leftCenter)).isGreaterThan(170)
        assertThat(Color.blue(leftCenter)).isLessThan(90)

        val rightCenter = sheet.getPixel((sheet.width * 3) / 4, sheet.height / 2)
        assertThat(Color.blue(rightCenter)).isGreaterThan(170)
        assertThat(Color.red(rightCenter)).isLessThan(90)
        sheet.recycle()
    }

    @Test(expected = IOException::class)
    fun missingFrontImageThrowsIoException() = runTest {
        val missing = ImageInfo(File(temp.root, "nope.jpg").absolutePath, 100, 100, 0L, "image/jpeg")
        val back = solidCard("back.jpg", Color.BLUE)
        composer.compose(missing, back, File(temp.root, "out.jpg"))
    }
}
