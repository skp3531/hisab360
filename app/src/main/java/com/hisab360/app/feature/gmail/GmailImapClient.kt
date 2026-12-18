package com.hisab360.app.feature.gmail

import com.hisab360.app.core.utilities.AppResult
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Socket
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.SocketFactory
import javax.net.ssl.SSLSocketFactory

data class GmailAttachment(
    val fileName: String,
    val contentType: String,
    val bytes: ByteArray
)

data class ParsedGmailMessage(
    val uid: String,
    val messageId: String,
    val subject: String,
    val from: String,
    val bodyText: String,
    val attachments: List<GmailAttachment>
)

@Singleton
class GmailImapClient @Inject constructor() {

    fun fetchStatementMessages(
        email: String,
        appPassword: String,
        sinceDate: LocalDate,
        host: String = DEFAULT_HOST,
        port: Int = DEFAULT_PORT,
        socketFactory: SocketFactory = SSLSocketFactory.getDefault()
    ): AppResult<List<ParsedGmailMessage>> {
        if (email.isBlank() || appPassword.isBlank()) {
            return AppResult.Error("Gmail email and App Password are required.")
        }
        var socket: Socket? = null
        return try {
            socket = socketFactory.createSocket(host, port).apply {
                soTimeout = 25_000
            }
            val input = BufferedInputStream(socket.getInputStream())
            val out = socket.getOutputStream()

            // Read IMAP server greeting
            val greeting = readLineAscii(input)
            if (greeting == null || !greeting.startsWith("* OK", ignoreCase = true)) {
                return AppResult.Error("Unexpected IMAP greeting: $greeting")
            }

            val loginTag = "A001"
            sendCommand(out, "$loginTag LOGIN ${quoteImap(email.trim())} ${quoteImap(appPassword)}")
            val loginResp = readTaggedResponse(input, loginTag)
            if (!loginResp.ok) {
                return AppResult.Error("Gmail authentication failed. Use a 16-character Google App Password with 2-Step Verification enabled.")
            }

            val selectTag = "A002"
            sendCommand(out, "$selectTag SELECT ${quoteImap("[Gmail]/All Mail")}")
            var selectResp = readTaggedResponse(input, selectTag)
            if (!selectResp.ok) {
                val inboxTag = "A003"
                sendCommand(out, "$inboxTag SELECT INBOX")
                selectResp = readTaggedResponse(input, inboxTag)
                if (!selectResp.ok) {
                    return AppResult.Error("Unable to open Gmail mailbox.")
                }
            }

            val imapDate = sinceDate.format(DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH))
            val searchTag = "A004"
            sendCommand(out, "$searchTag UID SEARCH SINCE $imapDate TEXT ${quoteImap("statement")}")
            val searchResp = readTaggedResponse(input, searchTag)
            if (!searchResp.ok) {
                return AppResult.Error("Gmail search failed: ${searchResp.summaryLine}")
            }

            val uids = searchResp.untaggedLines
                .firstOrNull { it.startsWith("* SEARCH", ignoreCase = true) }
                ?.removePrefix("* SEARCH")
                ?.trim()
                ?.split(Regex("\\s+"))
                ?.filter { it.isNotBlank() && it.all(Char::isDigit) }
                ?.takeLast(25)
                .orEmpty()

            val messages = mutableListOf<ParsedGmailMessage>()
            uids.forEachIndexed { idx, uid ->
                val fetchTag = "F${idx + 1}"
                sendCommand(out, "$fetchTag UID FETCH $uid (BODY.PEEK[])")
                val fetchResp = readTaggedResponseWithLiterals(input, fetchTag)
                if (fetchResp.ok && fetchResp.literals.isNotEmpty()) {
                    val rawEmail = fetchResp.literals.maxByOrNull { it.size } ?: return@forEachIndexed
                    messages += parseMimeEmail(uid, rawEmail)
                }
            }

            sendCommand(out, "Z999 LOGOUT")
            runCatching { readTaggedResponse(input, "Z999") }
            AppResult.Success(messages)
        } catch (e: Exception) {
            AppResult.Error("Gmail sync error: ${e.message ?: "Unable to connect to imap.gmail.com"}")
        } finally {
            runCatching { socket?.close() }
        }
    }

    private fun quoteImap(value: String): String {
        val escaped = value.replace("\\", "\\\\").replace("\"", "\\\"")
        return "\"$escaped\""
    }

    private fun sendCommand(out: OutputStream, cmd: String) {
        out.write((cmd + "\r\n").toByteArray(Charsets.UTF_8))
        out.flush()
    }

    private data class ImapResponse(
        val ok: Boolean,
        val summaryLine: String,
        val untaggedLines: List<String>,
        val literals: List<ByteArray> = emptyList()
    )

    private fun readTaggedResponse(input: BufferedInputStream, tag: String): ImapResponse {
        val lines = mutableListOf<String>()
        while (true) {
            val line = readLineAscii(input) ?: break
            if (line.startsWith("$tag ", ignoreCase = true)) {
                val ok = line.startsWith("$tag OK", ignoreCase = true)
                return ImapResponse(ok, line, lines)
            }
            lines += line
        }
        return ImapResponse(false, "EOF", lines)
    }

    private fun readTaggedResponseWithLiterals(input: BufferedInputStream, tag: String): ImapResponse {
        val lines = mutableListOf<String>()
        val literals = mutableListOf<ByteArray>()
        while (true) {
            val line = readLineAscii(input) ?: break
            if (line.startsWith("$tag ", ignoreCase = true)) {
                val ok = line.startsWith("$tag OK", ignoreCase = true)
                return ImapResponse(ok, line, lines, literals)
            }
            lines += line
            val litMatch = Regex("""\{(\d+)\}$""").find(line.trimEnd())
            if (litMatch != null) {
                val len = litMatch.groupValues[1].toIntOrNull() ?: 0
                if (len > 0 && len <= MAX_EMAIL_BYTES) {
                    val buf = ByteArray(len)
                    var offset = 0
                    while (offset < len) {
                        val read = input.read(buf, offset, len - offset)
                        if (read < 0) break
                        offset += read
                    }
                    literals += buf.copyOf(offset)
                }
            }
        }
        return ImapResponse(false, "EOF", lines, literals)
    }

    private fun readLineAscii(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        var b = input.read()
        if (b < 0) return null
        while (b >= 0) {
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
            b = input.read()
        }
        return out.toString(Charsets.ISO_8859_1.name())
    }

    companion object {
        const val DEFAULT_HOST = "imap.gmail.com"
        const val DEFAULT_PORT = 993
        private const val MAX_EMAIL_BYTES = 18 * 1024 * 1024

        fun parseMimeEmail(uid: String, rawBytes: ByteArray): ParsedGmailMessage {
            val rawText = rawBytes.toString(Charsets.ISO_8859_1)
            val (headerBlock, bodyBlock) = splitHeadersAndBody(rawText)
            val headers = parseHeaders(headerBlock)

            val subject = decodeRfc2047(headers["subject"].orEmpty())
            val from = decodeRfc2047(headers["from"].orEmpty())
            val msgId = headers["message-id"].orEmpty().ifBlank { "uid:$uid" }

            val textParts = mutableListOf<String>()
            val attachments = mutableListOf<GmailAttachment>()
            collectMimeParts(headers, bodyBlock, textParts, attachments)

            return ParsedGmailMessage(
                uid = uid,
                messageId = msgId,
                subject = subject,
                from = from,
                bodyText = textParts.joinToString("\n").trim(),
                attachments = attachments
            )
        }

        private fun collectMimeParts(
            headers: Map<String, String>,
            body: String,
            textParts: MutableList<String>,
            attachments: MutableList<GmailAttachment>
        ) {
            val contentType = headers["content-type"].orEmpty()
            val boundary = extractParam(contentType, "boundary")
            if (contentType.contains("multipart/", ignoreCase = true) && !boundary.isNullOrBlank()) {
                val delimiter = "--$boundary"
                val chunks = body.split(delimiter)
                for (chunk in chunks) {
                    val trimmed = chunk.trimStart('\r', '\n')
                    if (trimmed.isBlank() || trimmed.startsWith("--")) continue
                    val partBody = trimmed.removeSuffix("\r\n").removeSuffix("\n")
                    val (partHeaderBlock, innerBody) = splitHeadersAndBody(partBody)
                    val partHeaders = parseHeaders(partHeaderBlock)
                    collectMimeParts(partHeaders, innerBody, textParts, attachments)
                }
                return
            }

            val transferEncoding = headers["content-transfer-encoding"].orEmpty().trim().lowercase(Locale.ENGLISH)
            val disposition = headers["content-disposition"].orEmpty()
            val fileName = decodeRfc2047(
                extractParam(disposition, "filename")
                    ?: extractParam(contentType, "name")
                    ?: ""
            )

            val lowerName = fileName.lowercase(Locale.ENGLISH)
            val lowerCt = contentType.lowercase(Locale.ENGLISH)
            val isSupportedAttachment = lowerName.endsWith(".pdf") ||
                lowerName.endsWith(".csv") ||
                lowerName.endsWith(".xlsx") ||
                lowerCt.contains("application/pdf") ||
                lowerCt.contains("text/csv")

            if (isSupportedAttachment && fileName.isNotBlank()) {
                val decoded = decodeBodyBytes(body, transferEncoding)
                if (decoded.isNotEmpty()) {
                    attachments += GmailAttachment(
                        fileName = fileName,
                        contentType = contentType.substringBefore(';').trim(),
                        bytes = decoded
                    )
                }
            } else if (lowerCt.contains("text/plain") || contentType.isBlank()) {
                val decodedText = decodeBodyBytes(body, transferEncoding).toString(Charsets.UTF_8)
                textParts += decodedText
            }
        }

        private fun splitHeadersAndBody(raw: String): Pair<String, String> {
            val crlfIdx = raw.indexOf("\r\n\r\n")
            if (crlfIdx >= 0) return raw.substring(0, crlfIdx) to raw.substring(crlfIdx + 4)
            val lfIdx = raw.indexOf("\n\n")
            if (lfIdx >= 0) return raw.substring(0, lfIdx) to raw.substring(lfIdx + 2)
            return raw to ""
        }

        private fun parseHeaders(block: String): Map<String, String> {
            val unfolded = block.replace(Regex("\r?\n[ \t]+"), " ")
            val map = linkedMapOf<String, String>()
            for (line in unfolded.lines()) {
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val key = line.substring(0, idx).trim().lowercase(Locale.ENGLISH)
                    val value = line.substring(idx + 1).trim()
                    map[key] = value
                }
            }
            return map
        }

        private fun extractParam(headerValue: String, paramName: String): String? {
            val regex = Regex("""$paramName\*?=\s*"?([^";\r\n]+)"?""", RegexOption.IGNORE_CASE)
            return regex.find(headerValue)?.groupValues?.getOrNull(1)?.trim()?.removePrefix("UTF-8''")
        }

        private fun decodeBodyBytes(body: String, encoding: String): ByteArray {
            return when (encoding) {
                "base64" -> {
                    val clean = body.replace(Regex("\\s+"), "")
                    runCatching { Base64.getDecoder().decode(clean) }.getOrDefault(ByteArray(0))
                }
                "quoted-printable" -> decodeQuotedPrintable(body).toByteArray(Charsets.UTF_8)
                else -> body.toByteArray(Charsets.ISO_8859_1)
            }
        }

        private fun decodeQuotedPrintable(input: String): String {
            val normalized = input.replace(Regex("=\r?\n"), "")
            val out = ByteArrayOutputStream()
            var i = 0
            while (i < normalized.length) {
                val ch = normalized[i]
                if (ch == '=' && i + 2 < normalized.length) {
                    val hex = normalized.substring(i + 1, i + 3)
                    val parsed = hex.toIntOrNull(16)
                    if (parsed != null) {
                        out.write(parsed)
                        i += 3
                        continue
                    }
                }
                out.write(ch.code)
                i++
            }
            return out.toString(Charsets.UTF_8.name())
        }

        private fun decodeRfc2047(value: String): String {
            val regex = Regex("""=\?([^?]+)\?([BQ])\?([^?]+)\?=""", RegexOption.IGNORE_CASE)
            return regex.replace(value) { m ->
                val charset = m.groupValues[1]
                val enc = m.groupValues[2].uppercase(Locale.ENGLISH)
                val data = m.groupValues[3]
                runCatching {
                    val bytes = if (enc == "B") Base64.getDecoder().decode(data)
                    else decodeQuotedPrintable(data.replace('_', ' ')).toByteArray(Charsets.UTF_8)
                    String(bytes, java.nio.charset.Charset.forName(charset))
                }.getOrDefault(m.value)
            }
        }
    }
}
