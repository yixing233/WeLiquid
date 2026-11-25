package dev.mindlink.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp

/** FontAwesome Free 6 Solid vector icons rendered with uniform square normalization. */
@Suppress("MagicNumber")
object FontAwesomeIcons {
    private fun faSolid(
        name: String,
        vbWidth: Float,
        pathData: String,
    ): ImageVector {
        val vbHeight = 512f
        val size = maxOf(vbWidth, vbHeight)
        val tx = (size - vbWidth) / 2f
        val ty = (size - vbHeight) / 2f
        val nodes = PathParser().parsePathString(pathData).toNodes()
        return ImageVector.Builder(
            name = "FontAwesome.$name",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = size,
            viewportHeight = size,
        ).apply {
            group(translationX = tx, translationY = ty) {
                addPath(
                    pathData = nodes,
                    pathFillType = PathFillType.EvenOdd,
                    fill = SolidColor(Color.Black),
                )
            }
        }.build()
    }

    val ArrowLeft: ImageVector by lazy {
        faSolid(
            "arrow-left", 448f,
            "M9.4 233.4c-12.5 12.5-12.5 32.8 0 45.3l160 160c12.5 12.5 32.8 12.5 45.3 0s12.5-32.8 0-45.3" +
                "L109.2 288 416 288c17.7 0 32-14.3 32-32s-14.3-32-32-32l-306.7 0L214.6 118.6c12.5-12.5 12.5-32.8 0-45.3" +
                "s-32.8-12.5-45.3 0l-160 160z",
        )
    }

    val ArrowUp: ImageVector by lazy {
        faSolid(
            "arrow-up", 384f,
            "M214.6 41.4c-12.5-12.5-32.8-12.5-45.3 0l-160 160c-12.5 12.5-12.5 32.8 0 45.3s32.8 12.5 45.3 0" +
                "L160 141.2 160 448c0 17.7 14.3 32 32 32s32-14.3 32-32l0-306.7L329.4 246.6c12.5 12.5 32.8 12.5 45.3 0" +
                "s12.5-32.8 0-45.3l-160-160z",
        )
    }

    val ChevronRight: ImageVector by lazy {
        faSolid(
            "chevron-right", 320f,
            "M310.6 233.4c12.5 12.5 12.5 32.8 0 45.3l-192 192c-12.5 12.5-32.8 12.5-45.3 0" +
                "s-12.5-32.8 0-45.3L242.7 256 73.4 86.6c-12.5-12.5-12.5-32.8 0-45.3s32.8-12.5 45.3 0l192 192z",
        )
    }

    val ArrowUpRightFromSquare: ImageVector by lazy {
        faSolid(
            "arrow-up-right-from-square", 512f,
            "M352 0c-12.9 0-24.6 7.8-29.6 19.8s-2.2 25.7 6.9 34.9L370.7 96 201.4 265.4" +
                "c-12.5 12.5-12.5 32.8 0 45.3s32.8 12.5 45.3 0L416 141.3l41.4 41.4c9.2 9.2 22.9 11.9 34.9 6.9" +
                "s19.8-16.6 19.8-29.6l0-128c0-17.7-14.3-32-32-32L352 0zM80 32C35.8 32 0 67.8 0 112L0 432" +
                "c0 44.2 35.8 80 80 80l320 0c44.2 0 80-35.8 80-80l0-112c0-17.7-14.3-32-32-32s-32 14.3-32 32l0 112" +
                "c0 8.8-7.2 16-16 16L80 448c-8.8 0-16-7.2-16-16l0-320c0-8.8 7.2-16 16-16l112 0" +
                "c17.7 0 32-14.3 32-32s-14.3-32-32-32L80 32z",
        )
    }

    val RotateRight: ImageVector by lazy {
        faSolid(
            "rotate-right", 512f,
            "M463.5 224l8.5 0c13.3 0 24-10.7 24-24l0-128c0-9.7-5.8-18.5-14.8-22.2s-19.3-1.7-26.2 5.2" +
                "L413.4 96.6c-87.6-86.5-228.7-86.2-315.8 1c-87.5 87.5-87.5 229.3 0 316.8s229.3 87.5 316.8 0" +
                "c12.5-12.5 12.5-32.8 0-45.3s-32.8-12.5-45.3 0c-62.5 62.5-163.8 62.5-226.3 0s-62.5-163.8 0-226.3" +
                "c62.2-62.2 162.7-62.5 225.3-1L327 183c-6.9 6.9-8.9 17.2-5.2 26.2s12.5 14.8 22.2 14.8l119.5 0z",
        )
    }

    val Sliders: ImageVector by lazy {
        faSolid(
            "sliders", 512f,
            "M0 416c0 17.7 14.3 32 32 32l54.7 0c12.3 28.3 40.5 48 73.3 48s61-19.7 73.3-48L480 448" +
                "c17.7 0 32-14.3 32-32s-14.3-32-32-32l-246.7 0c-12.3-28.3-40.5-48-73.3-48s-61 19.7-73.3 48L32 384" +
                "c-17.7 0-32 14.3-32 32zm128 0a32 32 0 1 1 64 0 32 32 0 1 1 -64 0zM320 256a32 32 0 1 1 64 0 " +
                "32 32 0 1 1 -64 0zm32-80c-32.8 0-61 19.7-73.3 48L32 224c-17.7 0-32 14.3-32 32s14.3 32 32 32" +
                "l246.7 0c12.3 28.3 40.5 48 73.3 48s61-19.7 73.3-48l54.7 0c17.7 0 32-14.3 32-32s-14.3-32-32-32" +
                "l-54.7 0c-12.3-28.3-40.5-48-73.3-48zM192 128a32 32 0 1 1 0-64 32 32 0 1 1 0 64zm73.3-64" +
                "C253 35.7 224.8 16 192 16s-61 19.7-73.3 48L32 64C14.3 64 0 78.3 0 96s14.3 32 32 32l86.7 0" +
                "c12.3 28.3 40.5 48 73.3 48s61-19.7 73.3-48L480 128c17.7 0 32-14.3 32-32s-14.3-32-32-32l-214.7 0z",
        )
    }

    val CircleCheck: ImageVector by lazy {
        faSolid(
            "circle-check", 512f,
            "M256 512A256 256 0 1 0 256 0a256 256 0 1 0 0 512zM369 209L241 337c-9.4 9.4-24.6 9.4-33.9 0" +
                "l-64-64c-9.4-9.4-9.4-24.6 0-33.9s24.6-9.4 33.9 0l47 47L335 175c9.4-9.4 24.6-9.4 33.9 0" +
                "s9.4 24.6 0 33.9z",
        )
    }

    val TriangleExclamation: ImageVector by lazy {
        faSolid(
            "triangle-exclamation", 512f,
            "M256 32c14.2 0 27.3 7.5 34.5 19.8l216 368c7.3 12.4 7.3 27.7 .2 40.1S486.3 480 472 480L40 480" +
                "c-14.3 0-27.6-7.7-34.7-20.1s-7-27.8 .2-40.1l216-368C228.7 39.5 241.8 32 256 32zm0 128" +
                "c-13.3 0-24 10.7-24 24l0 112c0 13.3 10.7 24 24 24s24-10.7 24-24l0-112c0-13.3-10.7-24-24-24z" +
                "m32 224a32 32 0 1 0 -64 0 32 32 0 1 0 64 0z",
        )
    }

    val BookOpen: ImageVector by lazy {
        faSolid(
            "book-open", 576f,
            "M249.6 471.5c10.8 3.8 22.4-4.1 22.4-15.5l0-377.4c0-4.2-1.6-8.4-5-11" +
                "C247.4 52 202.4 32 144.4 32C93.5 32 46.3 45.3 18.1 56.1C6.8 60.5 0 71.7 0 83.8L0 454.1" +
                "c0 11.9 12.8 20.2 24.1 16.5C55.6 460.1 105.5 448 144.4 448c33.9 0 79 14 105.2 23.5zm76.8 0" +
                "C352.6 462 397.7 448 431.6 448c38.9 0 88.8 12.1 120.3 22.6c11.3 3.7 24.1-4.6 24.1-16.5l0-370.3" +
                "c0-12.1-6.8-23.3-18.1-27.7C529.7 45.3 482.5 32 431.6 32c-58 0-103 20-122.6 35.6" +
                "c-3.4 2.6-5 6.8-5 11L304 456c0 11.4 11.6 19.3 22.4 15.5z",
        )
    }

    val CodeBranch: ImageVector by lazy {
        faSolid(
            "code-branch", 448f,
            "M80 104a24 24 0 1 0 0-48 24 24 0 1 0 0 48zm80-24c0 32.8-19.7 61-48 73.3l0 87.8" +
                "c18.8-10.9 40.7-17.1 64-17.1l96 0c35.3 0 64-28.7 64-64l0-6.7C307.7 141 288 112.8 288 80" +
                "c0-44.2 35.8-80 80-80s80 35.8 80 80c0 32.8-19.7 61-48 73.3l0 6.7c0 70.7-57.3 128-128 128l-96 0" +
                "c-35.3 0-64 28.7-64 64l0 6.7c28.3 12.3 48 40.5 48 73.3c0 44.2-35.8 80-80 80s-80-35.8-80-80" +
                "c0-32.8 19.7-61 48-73.3l0-6.7 0-198.7C19.7 141 0 112.8 0 80C0 35.8 35.8 0 80 0s80 35.8 80 80z" +
                "m208 24a24 24 0 1 0 0-48 24 24 0 1 0 0 48zM80 408a24 24 0 1 0 0 48 24 24 0 1 0 0-48z",
        )
    }

    val ScaleBalanced: ImageVector by lazy {
        faSolid(
            "scale-balanced", 640f,
            "M384 32l128 0c17.7 0 32 14.3 32 32s-14.3 32-32 32L398.4 96c-5.2 25.8-22.9 47.1-46.4 57.3" +
                "L352 448l160 0c17.7 0 32 14.3 32 32s-14.3 32-32 32l-192 0-192 0c-17.7 0-32-14.3-32-32" +
                "s14.3-32 32-32l160 0 0-294.7c-23.5-10.3-41.2-31.6-46.4-57.3L128 96c-17.7 0-32-14.3-32-32" +
                "s14.3-32 32-32l128 0c14.6-19.4 37.8-32 64-32s49.4 12.6 64 32z" +
                "M224 288L128 96L32 288l28 0L128 152l68 136 28 0z" +
                "M16 288c0 44.2 50.1 80 112 80s112-35.8 112-80L16 288z" +
                "M608 288L512 96L416 288l28 0L512 152l68 136 28 0z" +
                "M400 288c0 44.2 50.1 80 112 80s112-35.8 112-80L400 288z",
        )
    }

    val Xmark: ImageVector by lazy {
        faSolid(
            "xmark", 384f,
            "M342.6 150.6c12.5-12.5 12.5-32.8 0-45.3s-32.8-12.5-45.3 0L192 210.7 86.6 105.4" +
                "c-12.5-12.5-32.8-12.5-45.3 0s-12.5 32.8 0 45.3L146.7 256 41.4 361.4c-12.5 12.5-12.5 32.8 0 45.3" +
                "s32.8 12.5 45.3 0L192 301.3 297.4 406.6c12.5 12.5 32.8 12.5 45.3 0s12.5-32.8 0-45.3" +
                "L237.3 256 342.6 150.6z",
        )
    }
}
