package com.vibesync.shared.backup

import com.vibesync.android.navigation.currentAndroidUiText

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import java.util.Arrays
import java.util.zip.DataFormatException
import java.util.zip.Inflater
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

internal data class DecodedColorNoteFile(
    val records: List<JSONObject>,
    val majorVersion: Int,
    val minorVersion: Int
)

/**
 * Decoder for ColorNote's documented NOTE/UTF-16BE backup container.
 *
 * Supported file layouts: format 7.1, 7.2 and 8.1 (AES-CBC, uncompressed),
 * and 9.1 (AES-CBC followed by a zlib stream). The file extension is only a
 * hint: both .backup and older .doc files must carry the NOTE header.
 *
 * Only note records from section 2 are parsed. Account, settings and unknown
 * sections are skipped as opaque bytes and are never retained or displayed.
 */
internal object ColorNoteBackupDecoder {
    private val MAGIC = byteArrayOf(0, 0x4e, 0, 0x4f, 0, 0x54, 0, 0x45)
    private const val HEADER_BYTES = 28
    private const val MAX_CIPHER_BYTES = 128 * 1024 * 1024
    private const val MAX_PLAINTEXT_BYTES = 256 * 1024 * 1024
    private const val MAX_SECTIONS = 64
    private const val MAX_RECORDS_PER_SECTION = 500_000
    private const val MAX_RECORD_BYTES = 8 * 1024 * 1024
    private const val FIXED_SALT = "ColorNote Fixed Salt"

    @Throws(ColorNoteImportException::class)
    fun decode(bytes: ByteArray, password: CharArray): DecodedColorNoteFile {
        var effectivePassword = charArrayOf()
        var passwordBytes = byteArrayOf()
        var salt = byteArrayOf()
        var hashInput = byteArrayOf()
        var key = byteArrayOf()
        var ciphertext = byteArrayOf()
        var decrypted = byteArrayOf()
        var plaintext = byteArrayOf()
        try {
            if (bytes.size < HEADER_BYTES || !bytes.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) {
                throw ColorNoteImportException(
                    "This is not a ColorNote device backup. A .doc file from Microsoft Word is not supported."
                )
            }

            val header = ByteBuffer.wrap(bytes, 0, HEADER_BYTES).order(ByteOrder.BIG_ENDIAN)
            val magic = ByteArray(MAGIC.size).also(header::get)
            if (!magic.contentEquals(MAGIC)) throw ColorNoteImportException(currentAndroidUiText("backup.colornoteInvalidHeader"))
            val major = header.int
            val minor = header.int
            header.long // backup creation timestamp (UTC milliseconds)
            header.int  // active-note count is informational only

            val supported = setOf(7 to 1, 7 to 2, 8 to 1, 9 to 1)
            if ((major to minor) !in supported) {
                throw ColorNoteImportException(
                    "ColorNote backup format " + major + "." + minor +
                        " is not supported. Supported layouts are 7.1, 7.2, 8.1 and 9.1."
                )
            }

            val cipherLength = bytes.size - HEADER_BYTES
            if (cipherLength <= 0 || cipherLength % 16 != 0 || cipherLength > MAX_CIPHER_BYTES) {
                throw ColorNoteImportException(currentAndroidUiText("backup.colornoteTruncatedSize"))
            }
            ciphertext = bytes.copyOfRange(HEADER_BYTES, bytes.size)

            // ColorNote uses the low byte of each UTF-16 code unit. An unset
            // master password is represented by "0000".
            effectivePassword = if (password.isEmpty()) "0000".toCharArray() else password
            passwordBytes = ByteArray(effectivePassword.size) { index ->
                (effectivePassword[index].code and 0xff).toByte()
            }
            salt = FIXED_SALT.encodeToByteArray()
            hashInput = passwordBytes + salt
            key = MessageDigest.getInstance("MD5").digest(hashInput)

            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key, "AES"),
                IvParameterSpec(ByteArray(16))
            )
            decrypted = try {
                cipher.doFinal(ciphertext)
            } catch (failure: BadPaddingException) {
                throw ColorNoteImportException(currentAndroidUiText("backup.colornoteIncorrectPasswordDamaged"), failure)
            }

            plaintext = if (major == 9) inflateZlib(decrypted) else decrypted
            val records = parseSections(plaintext)
            if (records.isEmpty()) {
                throw ColorNoteImportException(currentAndroidUiText("backup.colornoteNoSupportedRecords"))
            }
            return DecodedColorNoteFile(records, major, minor)
        } catch (failure: ColorNoteImportException) {
            throw failure
        } catch (failure: Exception) {
            throw ColorNoteImportException(currentAndroidUiText("backup.colornoteInvalidDamagedUnsupported"), failure)
        } finally {
            Arrays.fill(password, '\u0000')
            if (effectivePassword !== password) effectivePassword.fill('\u0000')
            passwordBytes.fill(0)
            salt.fill(0)
            hashInput.fill(0)
            key.fill(0)
            ciphertext.fill(0)
            if (plaintext !== decrypted) plaintext.fill(0)
            decrypted.fill(0)
        }
    }

    private class SensitiveOutputStream : ByteArrayOutputStream() {
        fun wipe() {
            buf.fill(0)
            reset()
        }
    }

    private fun inflateZlib(compressed: ByteArray): ByteArray {
        val inflater = Inflater(false)
        val output = SensitiveOutputStream()
        val chunk = ByteArray(32 * 1024)
        try {
            inflater.setInput(compressed)
            while (!inflater.finished()) {
                val count = try {
                    inflater.inflate(chunk)
                } catch (failure: DataFormatException) {
                    throw ColorNoteImportException(currentAndroidUiText("backup.colornoteCompressionCorrupt"), failure)
                }
                if (count > 0) {
                    if (output.size().toLong() + count > MAX_PLAINTEXT_BYTES) {
                        throw ColorNoteImportException(currentAndroidUiText("backup.colornoteExpandedTooLarge"))
                    }
                    output.write(chunk, 0, count)
                } else if (inflater.needsDictionary() || inflater.needsInput()) {
                    throw ColorNoteImportException(currentAndroidUiText("backup.colornoteChecksumInvalid"))
                } else {
                    throw ColorNoteImportException(currentAndroidUiText("backup.colornoteDecompressFailed"))
                }
            }
            if (inflater.remaining != 0) {
                throw ColorNoteImportException(currentAndroidUiText("backup.colornoteTrailingData"))
            }
            return output.toByteArray()
        } finally {
            chunk.fill(0)
            inflater.end()
            output.wipe()
        }
    }

    private fun parseSections(plaintext: ByteArray): List<JSONObject> {
        val input = ByteBuffer.wrap(plaintext).order(ByteOrder.BIG_ENDIAN)
        val records = mutableListOf<JSONObject>()
        var sectionCount = 0
        while (input.hasRemaining()) {
            if (input.remaining() < 8 || sectionCount++ >= MAX_SECTIONS) {
                throw ColorNoteImportException(currentAndroidUiText("backup.colornoteSectionTableInvalid"))
            }
            val sectionKind = input.int
            val recordCount = input.int
            if (recordCount < 0 || recordCount > MAX_RECORDS_PER_SECTION) {
                throw ColorNoteImportException(currentAndroidUiText("backup.colornoteSectionRecordCountInvalid"))
            }
            repeat(recordCount) {
                if (input.remaining() < 4) throw ColorNoteImportException(currentAndroidUiText("backup.colornoteRecordLengthTruncated"))
                val recordLength = input.int
                if (recordLength < 2 || recordLength > MAX_RECORD_BYTES || recordLength > input.remaining()) {
                    throw ColorNoteImportException(currentAndroidUiText("backup.colornoteRecordTruncatedTooLarge"))
                }
                if (sectionKind == 2) {
                    val recordBytes = ByteArray(recordLength)
                    input.get(recordBytes)
                    val recordText = try {
                        Charsets.UTF_8.newDecoder()
                            .onMalformedInput(CodingErrorAction.REPORT)
                            .onUnmappableCharacter(CodingErrorAction.REPORT)
                            .decode(ByteBuffer.wrap(recordBytes)).toString()
                    } catch (failure: Exception) {
                        recordBytes.fill(0)
                        throw ColorNoteImportException(currentAndroidUiText("backup.colornoteNoteRecordInvalidUtf8"), failure)
                    }
                    recordBytes.fill(0)
                    if (!recordText.startsWith("{")) {
                        throw ColorNoteImportException(currentAndroidUiText("backup.colornoteNoteRecordNotObject"))
                    }
                    records += try {
                        JSONObject(recordText)
                    } catch (failure: Exception) {
                        throw ColorNoteImportException(currentAndroidUiText("backup.colornoteNoteRecordMalformed"), failure)
                    }
                } else {
                    // Skip account, settings and unknown sections as opaque bytes.
                    input.position(input.position() + recordLength)
                }
            }
        }
        return records
    }
}
