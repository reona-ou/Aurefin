package dev.aurefin.core.image

/**
 * Platform seam for decoding encoded image bytes (WebP / JPEG / PNG) into ARGB pixels.
 *
 * - Desktop (`desktopMain`): Skia `Image.makeFromEncoded` + `Bitmap.readPixels`
 *   (WebP-capable without extra codecs).
 * - Android (`androidMain`): `BitmapFactory.decodeByteArray` + scaled `Bitmap.getPixels`.
 *
 * Returns tightly packed `0xAARRGGBB` pixels downscaled so that
 * `width <= maxWidth` and `height <= maxHeight`, or `null` when the bytes cannot be decoded.
 */
expect fun decodeImageArgbPixels(encodedBytes: ByteArray, maxWidth: Int, maxHeight: Int): IntArray?
