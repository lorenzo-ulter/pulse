package org.thoughtcrime.securesms.customtheme

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Fork only: writes a compiled resource table (resources.arsc) with nothing but colors in it. Android can lay such a
 * table over the app's own resources at runtime, see [CustomThemes].
 *
 * The format is described in ResourceTypes.h of the Android platform. All colors have to be of one package and type.
 */
object ColorTable {
  private const val TABLE = 0x0002
  private const val STRING_POOL = 0x0001
  private const val PACKAGE = 0x0200
  private const val TYPE_SPEC = 0x0202
  private const val TYPE = 0x0201

  private const val PACKAGE_HEADER_SIZE = 288
  private const val PACKAGE_NAME_LENGTH = 128
  private const val CONFIG_SIZE = 64
  private const val TYPE_HEADER_SIZE = 20 + CONFIG_SIZE
  private const val NO_ENTRY = -1
  private const val COLOR_ARGB8 = 0x1C
  private const val UTF8 = 0x100

  private const val UI_MODE_NIGHT_YES = 0x20
  private const val CONFIG_UI_MODE = 0x1000

  /** Above every version qualifier the app has colors for, so that these values win from all of those. */
  private const val CONFIG_SDK_VERSION = 30

  /**
   * @param light From resource id to value, while the light theme is on.
   * @param dark From resource id to value, while the dark theme is on.
   * @param nameOf The entry name of a resource id.
   */
  fun create(packageName: String, light: Map<Int, Int>, dark: Map<Int, Int>, nameOf: (Int) -> String): ByteArray {
    val ids = (light.keys + dark.keys).sorted()
    require(ids.isNotEmpty())

    val packageId = ids.first() ushr 24
    val typeId = (ids.first() ushr 16) and 0xFF
    require(ids.all { it ushr 16 == ids.first() ushr 16 })

    val typeNames = stringPool(List(typeId) { index -> if (index == typeId - 1) "color" else "?${index + 1}" })
    val entryNames = stringPool(ids.map(nameOf))
    val keyOf = ids.withIndex().associate { (index, id) -> id to index }
    val entryCount = (ids.last() and 0xFFFF) + 1

    val body = typeNames +
      entryNames +
      typeSpec(typeId, entryCount) +
      type(typeId, entryCount, light, keyOf, isNight = false) +
      type(typeId, entryCount, dark, keyOf, isNight = true)

    val packageChunk = buffer(PACKAGE_HEADER_SIZE) {
      chunkHeader(PACKAGE, PACKAGE_HEADER_SIZE, PACKAGE_HEADER_SIZE + body.size)
      putInt(packageId)
      packageName.take(PACKAGE_NAME_LENGTH - 1).forEach { putChar(it) }
      position(12 + PACKAGE_NAME_LENGTH * 2)
      putInt(PACKAGE_HEADER_SIZE)
      putInt(typeId)
      putInt(PACKAGE_HEADER_SIZE + typeNames.size)
      putInt(ids.size)
      putInt(0)
    } + body

    val globalStrings = stringPool(emptyList())

    return buffer(12) {
      chunkHeader(TABLE, 12, 12 + globalStrings.size + packageChunk.size)
      putInt(1)
    } + globalStrings + packageChunk
  }

  private fun stringPool(strings: List<String>): ByteArray {
    val data = ByteArrayOutputStream()
    val offsets = strings.map { string ->
      val offset = data.size()
      val bytes = string.toByteArray(Charsets.UTF_8)
      // Both lengths fit in a byte, there are no longer names among the color resources.
      require(bytes.size < 0x80)
      data.write(string.length)
      data.write(bytes.size)
      data.write(bytes)
      data.write(0)
      offset
    }
    while (data.size() % 4 != 0) {
      data.write(0)
    }

    val headerSize = 28
    val stringsStart = headerSize + strings.size * 4

    return buffer(stringsStart) {
      chunkHeader(STRING_POOL, headerSize, stringsStart + data.size())
      putInt(strings.size)
      putInt(0)
      putInt(UTF8)
      putInt(if (strings.isEmpty()) 0 else stringsStart)
      putInt(0)
      offsets.forEach { putInt(it) }
    } + data.toByteArray()
  }

  private fun typeSpec(typeId: Int, entryCount: Int): ByteArray {
    val size = 16 + entryCount * 4
    return buffer(size) {
      chunkHeader(TYPE_SPEC, 16, size)
      put(typeId.toByte())
      put(0)
      putShort(0)
      putInt(entryCount)
      repeat(entryCount) { putInt(CONFIG_UI_MODE) }
    }
  }

  private fun type(typeId: Int, entryCount: Int, values: Map<Int, Int>, keyOf: Map<Int, Int>, isNight: Boolean): ByteArray {
    val entrySize = 16
    val entriesStart = TYPE_HEADER_SIZE + entryCount * 4
    val size = entriesStart + values.size * entrySize
    val sorted = values.toSortedMap()

    return buffer(size) {
      chunkHeader(TYPE, TYPE_HEADER_SIZE, size)
      put(typeId.toByte())
      put(0)
      putShort(0)
      putInt(entryCount)
      putInt(entriesStart)

      val config = position()
      putInt(CONFIG_SIZE)
      putShort(config + 24, CONFIG_SDK_VERSION.toShort())
      put(config + 29, (if (isNight) UI_MODE_NIGHT_YES else 0).toByte())
      position(config + CONFIG_SIZE)

      val offsets = IntArray(entryCount) { NO_ENTRY }
      sorted.keys.forEachIndexed { index, id -> offsets[id and 0xFFFF] = index * entrySize }
      offsets.forEach { putInt(it) }

      for ((id, color) in sorted) {
        putShort(8)
        putShort(0)
        putInt(keyOf.getValue(id))
        putShort(8)
        put(0)
        put(COLOR_ARGB8.toByte())
        putInt(color)
      }
    }
  }

  private fun ByteBuffer.chunkHeader(type: Int, headerSize: Int, size: Int) {
    putShort(type.toShort())
    putShort(headerSize.toShort())
    putInt(size)
  }

  private inline fun buffer(size: Int, write: ByteBuffer.() -> Unit): ByteArray {
    return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(write).array()
  }
}
