package com.nexus.localai.gguf

import java.io.EOFException
import java.io.InputStream

/** Kein gültiges GGUF (falsche Magic-Bytes, unplausible Werte, kaputte Struktur). */
class GgufFormatException(message: String) : Exception(message)

/** Die Datei endet mitten im Header oder die Tensordaten sind kürzer als angegeben. */
class GgufTruncatedException(message: String) : Exception(message)

/**
 * Aus dem GGUF-Header gelesene Metadaten. Es werden nur Header und Tensor-Infos gelesen, nie Gewichte.
 * Fehlende Werte sind null – sie werden nie geraten.
 */
data class GgufInfo(
    val version: Int,
    val tensorCount: Long,
    val metadataCount: Long,
    val architecture: String?,
    val name: String?,
    val sizeLabel: String?,
    val fileType: Int?,
    val contextLength: Long?,
    val blockCount: Long?,
    val embeddingLength: Long?,
    val headCount: Long?,
    val headCountKv: Long?,
    val hasChatTemplate: Boolean,
    /** Dateiposition, ab der die Tensordaten beginnen. */
    val dataStartOffset: Long,
    /** Aus den Tensor-Infos berechnetes Mindest-Dateiende; null, wenn ein Tensortyp unbekannt ist. */
    val expectedMinFileSize: Long?
) {
    val quantization: String? get() = fileType?.let { GgufTypes.fileTypeName(it) }
}

object GgufTypes {
    private val FILE_TYPES = mapOf(
        0 to "F32", 1 to "F16", 2 to "Q4_0", 3 to "Q4_1", 7 to "Q8_0", 8 to "Q5_0", 9 to "Q5_1",
        10 to "Q2_K", 11 to "Q3_K_S", 12 to "Q3_K_M", 13 to "Q3_K_L", 14 to "Q4_K_S", 15 to "Q4_K_M",
        16 to "Q5_K_S", 17 to "Q5_K_M", 18 to "Q6_K", 32 to "BF16"
    )

    fun fileTypeName(code: Int): String? = FILE_TYPES[code]

    /** (Elemente pro Block, Bytes pro Block) je ggml-Tensortyp; nur Typen, die sicher bekannt sind. */
    private val BLOCKS = mapOf(
        0 to (1L to 4L), 1 to (1L to 2L), 2 to (32L to 18L), 3 to (32L to 20L), 6 to (32L to 22L), 7 to (32L to 24L),
        8 to (32L to 34L), 10 to (256L to 84L), 11 to (256L to 110L), 12 to (256L to 144L), 13 to (256L to 176L),
        14 to (256L to 210L), 15 to (256L to 292L), 24 to (1L to 1L), 25 to (1L to 2L), 26 to (1L to 4L),
        27 to (1L to 8L), 28 to (1L to 8L), 30 to (1L to 2L)
    )

    /** Bytes eines Tensors oder null, wenn der Typ nicht sicher bekannt ist. */
    fun tensorBytes(type: Int, elements: Long): Long? {
        val (perBlock, bytes) = BLOCKS[type] ?: return null
        if (elements < 0 || elements % perBlock != 0L) return null
        return elements / perBlock * bytes
    }
}

/** Liest GGUF-Header (v2/v3, little endian) aus einem Stream. Begrenzt alle Größen, damit kaputte Dateien nichts sprengen. */
object GgufReader {

    private const val MAGIC = 0x46554747L // "GGUF"
    private const val MAX_KV = 200_000L
    private const val MAX_TENSORS = 1_000_000L
    private const val MAX_DIMS = 8
    private const val MAX_KEY_LEN = 1L shl 16
    private const val MAX_READ_STRING = 1L shl 20
    private const val DEFAULT_ALIGNMENT = 32L

    /**
     * @param fileSize tatsächliche Dateigröße (für die Vollständigkeitsprüfung); null = nicht prüfen.
     * @throws GgufFormatException kein gültiges GGUF
     * @throws GgufTruncatedException Datei zu kurz
     */
    fun read(stream: InputStream, fileSize: Long?): GgufInfo {
        val r = LeReader(stream)
        val magic = try { r.u32() } catch (e: EOFException) { throw GgufTruncatedException("Datei ist kürzer als ein GGUF-Header.") }
        if (magic != MAGIC) throw GgufFormatException("Keine GGUF-Datei (Kennung stimmt nicht).")

        try {
            val version = r.u32().toInt()
            if (version !in 2..3) throw GgufFormatException("GGUF-Version $version wird nicht unterstützt.")
            val tensorCount = r.u64()
            val kvCount = r.u64()
            if (tensorCount < 0 || tensorCount > MAX_TENSORS) throw GgufFormatException("Unplausible Tensoranzahl ($tensorCount).")
            if (kvCount < 0 || kvCount > MAX_KV) throw GgufFormatException("Unplausible Metadatenanzahl ($kvCount).")

            var arch: String? = null
            var name: String? = null
            var sizeLabel: String? = null
            var fileType: Int? = null
            var alignment = DEFAULT_ALIGNMENT
            var hasTemplate = false
            val ints = HashMap<String, Long>()

            repeat(kvCount.toInt()) {
                val key = r.string(MAX_KEY_LEN) ?: throw GgufFormatException("Unplausibler Metadaten-Schlüssel.")
                val type = r.u32().toInt()
                when (key) {
                    "general.architecture" -> arch = r.valueString(type)
                    "general.name" -> name = r.valueString(type)
                    "general.size_label" -> sizeLabel = r.valueString(type)
                    "general.file_type" -> fileType = r.valueInt(type)?.toInt()
                    "general.alignment" -> r.valueInt(type)?.takeIf { it in 1..65536 }?.let { alignment = it }
                    "tokenizer.chat_template" -> { r.skipValue(type); hasTemplate = true }
                    else -> if (WANTED_SUFFIXES.any { key.endsWith(it) }) {
                        val v = r.valueInt(type)
                        if (v != null) ints[key] = v
                    } else {
                        r.skipValue(type)
                    }
                }
            }

            var maxEnd: Long? = 0L
            repeat(tensorCount.toInt()) {
                r.string(MAX_KEY_LEN) ?: throw GgufFormatException("Unplausibler Tensorname.")
                val nDims = r.u32().toInt()
                if (nDims !in 0..MAX_DIMS) throw GgufFormatException("Unplausible Tensordimension ($nDims).")
                var elements = 1L
                repeat(nDims) {
                    val d = r.u64()
                    if (d < 0) throw GgufFormatException("Unplausible Tensorgröße.")
                    elements = if (elements != 0L && d > Long.MAX_VALUE / elements) -1L else elements * d
                }
                val type = r.u32().toInt()
                val offset = r.u64()
                val bytes = if (elements < 0) null else GgufTypes.tensorBytes(type, elements)
                val end = if (bytes != null) offset + bytes else null
                maxEnd = if (maxEnd == null || end == null) null else maxOf(maxEnd!!, end)
            }

            val dataStart = (r.position + alignment - 1) / alignment * alignment
            val expected = maxEnd?.let { dataStart + it }
            if (fileSize != null) {
                if (fileSize < dataStart) throw GgufTruncatedException("Datei endet vor den Tensordaten.")
                if (expected != null && fileSize < expected) {
                    throw GgufTruncatedException("Datei ist unvollständig: $fileSize von mindestens $expected Bytes.")
                }
            }

            val a = arch
            fun num(suffix: String): Long? = a?.let { ints["$it.$suffix"] }
            return GgufInfo(
                version = version, tensorCount = tensorCount, metadataCount = kvCount,
                architecture = a, name = name, sizeLabel = sizeLabel, fileType = fileType,
                contextLength = num("context_length"), blockCount = num("block_count"),
                embeddingLength = num("embedding_length"), headCount = num("attention.head_count"),
                headCountKv = num("attention.head_count_kv"), hasChatTemplate = hasTemplate,
                dataStartOffset = dataStart, expectedMinFileSize = expected
            )
        } catch (e: EOFException) {
            throw GgufTruncatedException("Datei endet mitten im GGUF-Header.")
        }
    }

    private val WANTED_SUFFIXES = listOf(
        ".context_length", ".block_count", ".embedding_length", ".attention.head_count", ".attention.head_count_kv"
    )

    private class LeReader(private val s: InputStream) {
        var position = 0L
            private set
        private val buf = ByteArray(8)

        private fun fill(n: Int) {
            var off = 0
            while (off < n) {
                val c = s.read(buf, off, n - off)
                if (c < 0) throw EOFException()
                off += c
            }
            position += n
        }

        fun u8(): Int { fill(1); return buf[0].toInt() and 0xFF }
        fun u16(): Int { fill(2); return (buf[0].toInt() and 0xFF) or ((buf[1].toInt() and 0xFF) shl 8) }
        fun u32(): Long {
            fill(4)
            return (buf[0].toLong() and 0xFF) or ((buf[1].toLong() and 0xFF) shl 8) or
                ((buf[2].toLong() and 0xFF) shl 16) or ((buf[3].toLong() and 0xFF) shl 24)
        }
        fun u64(): Long {
            fill(8)
            var v = 0L
            for (i in 7 downTo 0) v = (v shl 8) or (buf[i].toLong() and 0xFF)
            return v
        }

        fun skip(n: Long) {
            if (n < 0) throw GgufFormatException("Unplausible Länge.")
            var left = n
            while (left > 0) {
                val sk = s.skip(left)
                if (sk > 0) { left -= sk; continue }
                if (s.read() < 0) throw EOFException()
                left -= 1
            }
            position += n
        }

        /** Liest einen String; null, wenn er länger als [max] ist (dann wird er übersprungen). */
        fun string(max: Long): String? {
            val len = u64()
            if (len < 0) throw GgufFormatException("Unplausible Stringlänge.")
            if (len > max) { skip(len); return null }
            val bytes = ByteArray(len.toInt())
            var off = 0
            while (off < bytes.size) {
                val c = s.read(bytes, off, bytes.size - off)
                if (c < 0) throw EOFException()
                off += c
            }
            position += len
            return String(bytes, Charsets.UTF_8)
        }

        fun valueString(type: Int): String? {
            if (type != T_STRING) { skipValue(type); return null }
            return string(MAX_READ_STRING)
        }

        fun valueInt(type: Int): Long? = when (type) {
            T_U8, T_I8 -> u8().toLong().let { if (type == T_I8) it.toByte().toLong() else it }
            T_U16 -> u16().toLong()
            T_I16 -> u16().toShort().toLong()
            T_U32 -> u32()
            T_I32 -> u32().toInt().toLong()
            T_U64, T_I64 -> u64()
            else -> { skipValue(type); null } // Arrays/Strings/Floats: nicht als Zahl lesbar
        }

        fun skipValue(type: Int) {
            when (type) {
                T_U8, T_I8, T_BOOL -> skip(1)
                T_U16, T_I16 -> skip(2)
                T_U32, T_I32, T_F32 -> skip(4)
                T_U64, T_I64, T_F64 -> skip(8)
                T_STRING -> { val len = u64(); skip(len) }
                T_ARRAY -> {
                    val elemType = u32().toInt()
                    val count = u64()
                    if (count < 0) throw GgufFormatException("Unplausible Arraygröße.")
                    val fixed = fixedSize(elemType)
                    if (fixed != null) {
                        if (count > Long.MAX_VALUE / fixed) throw GgufFormatException("Unplausible Arraygröße.")
                        skip(count * fixed)
                    } else {
                        var i = 0L
                        while (i < count) { skipValue(elemType); i++ }
                    }
                }
                else -> throw GgufFormatException("Unbekannter Metadatentyp $type.")
            }
        }

        private fun fixedSize(type: Int): Long? = when (type) {
            T_U8, T_I8, T_BOOL -> 1L
            T_U16, T_I16 -> 2L
            T_U32, T_I32, T_F32 -> 4L
            T_U64, T_I64, T_F64 -> 8L
            else -> null
        }
    }

    private const val T_U8 = 0
    private const val T_I8 = 1
    private const val T_U16 = 2
    private const val T_I16 = 3
    private const val T_U32 = 4
    private const val T_I32 = 5
    private const val T_F32 = 6
    private const val T_BOOL = 7
    private const val T_STRING = 8
    private const val T_ARRAY = 9
    private const val T_U64 = 10
    private const val T_I64 = 11
    private const val T_F64 = 12
}
