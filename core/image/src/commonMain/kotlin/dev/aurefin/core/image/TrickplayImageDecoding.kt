package dev.aurefin.core.image

import androidx.compose.ui.graphics.ImageBitmap

/**
 * Platform seam for decoding an encoded image (JPEG / WebP / PNG) directly into a Compose
 * [ImageBitmap] for zero-copy sprite-sheet cropping in `Canvas.drawImage`.
 *
 * - Desktop (`desktopMain`): Skia `Image.makeFromEncoded(...).toComposeImageBitmap()`.
 * - Android (`androidMain`): `BitmapFactory.decodeByteArray(...).asImageBitmap()`.
 */
expect fun decodeEncodedImageBitmap(encodedBytes: ByteArray): ImageBitmap?
