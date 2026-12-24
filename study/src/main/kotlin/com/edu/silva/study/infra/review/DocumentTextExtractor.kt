package com.edu.silva.study.infra.review

import com.edu.silva.study.infra.exceptions.InvalidRequestException
import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.springframework.stereotype.Component
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket

/**
 * Extrai texto de PDF, Word (.docx), HTML e texto puro. Usado pela revisão ABNT.
 * Tudo é feito em memória; nada é persistido.
 */
@Component
class DocumentTextExtractor {

    fun extract(fileName: String?, bytes: ByteArray): String {
        val name = fileName?.lowercase().orEmpty()
        return when {
            name.endsWith(".pdf") -> extractPdf(bytes)
            name.endsWith(".docx") -> extractDocx(bytes)
            name.endsWith(".doc") -> throw InvalidRequestException(
                "Formato .doc antigo não suportado. Salve o arquivo como .docx ou PDF e envie novamente."
            )
            name.endsWith(".txt") || name.endsWith(".md") -> String(bytes, Charsets.UTF_8)
            else -> extractByContent(bytes)
        }
    }

    fun extractUrl(rawUrl: String): String {
        val url = normalizeGoogleDocs(rawUrl.trim())
        val uri = runCatching { URI.create(url) }.getOrElse {
            throw InvalidRequestException("Link inválido. Informe uma URL http(s) completa.")
        }
        val (bytes, contentType, path) = fetch(uri)
        return when {
            contentType.contains("application/pdf") -> extractPdf(bytes)
            contentType.contains("msword") -> throw InvalidRequestException(
                "Formato .doc antigo não suportado. Salve o arquivo como .docx ou PDF e envie novamente."
            )
            contentType.contains("wordprocessingml") -> extractDocx(bytes)
            contentType.contains("text/html") -> htmlToText(String(bytes, Charsets.UTF_8))
            contentType.startsWith("text/") -> String(bytes, Charsets.UTF_8)
            else -> extract(path, bytes)
        }
    }

    /** Baixa o link seguindo redirecionamentos, mas bloqueia destinos internos (SSRF). */
    private fun fetch(start: URI): Triple<ByteArray, String, String> {
        var current = start
        repeat(MAX_REDIRECTS + 1) {
            if (current.scheme != "http" && current.scheme != "https") {
                throw InvalidRequestException("O link deve começar com http:// ou https://.")
            }
            val resolved = resolvePublicHost(current)
            val port = current.port.takeIf { it != -1 } ?: if (current.scheme == "https") 443 else 80
            val response = try {
                requestOnce(current, resolved, port)
            } catch (ex: InvalidRequestException) {
                throw ex
            } catch (ex: Exception) {
                throw InvalidRequestException("Não foi possível acessar o link informado.")
            }
            val location = response.headers["location"]
            when {
                response.status in 300..399 -> {
                    if (location.isNullOrBlank()) {
                        throw InvalidRequestException("O link redirecionou sem informar o destino.")
                    }
                    current = try {
                        current.resolve(location)
                    } catch (ex: Exception) {
                        throw InvalidRequestException("Link inválido. Informe uma URL http(s) completa.")
                    }
                    return@repeat
                }
                response.status !in 200..299 -> throw InvalidRequestException(
                    "O link respondeu ${response.status}. Verifique se o documento está público."
                )
                else -> return Triple(response.body, response.contentType, current.path.orEmpty())
            }
        }
        throw InvalidRequestException("O link redirecionou vezes demais.")
    }

    private data class ResolvedHost(val host: String, val addresses: List<InetAddress>)

    private data class FetchedResponse(
        val status: Int,
        val headers: Map<String, String>,
        val body: ByteArray
    ) {
        val contentType: String get() = headers["content-type"].orEmpty().lowercase()
    }

    private fun requestOnce(uri: URI, resolved: ResolvedHost, port: Int): FetchedResponse {
        val https = uri.scheme.equals("https", ignoreCase = true)
        var lastError: Exception? = null
        for (address in resolved.addresses) {
            val socket = try {
                socketOpener(address, port, resolved.host, https)
            } catch (ex: Exception) {
                lastError = ex
                continue
            }
            try {
                socket.use { conn ->
                    return exchange(uri, resolved.host, port, conn)
                }
            } catch (ex: InvalidRequestException) {
                throw ex
            } catch (ex: Exception) {
                lastError = ex
            }
        }
        throw lastError ?: IOException("Nenhum endereço público disponível para o link")
    }

    private fun exchange(uri: URI, host: String, port: Int, socket: Socket): FetchedResponse {
        val output = socket.getOutputStream()
        val input = BufferedInputStream(socket.getInputStream())
        val headerHost = hostForHeader(host)
        val hostHeader = if (isDefaultPort(uri, port)) headerHost else "$headerHost:$port"
        val request = "GET ${requestPath(uri)} HTTP/1.1\r\n" +
            "Host: $hostHeader\r\n" +
            "User-Agent: StudyFlow-ABNT/1.0\r\n" +
            "Accept: */*\r\n" +
            "Connection: close\r\n\r\n"
        output.write(request.toByteArray(Charsets.ISO_8859_1))
        output.flush()

        val statusLine = readLine(input) ?: throw IOException("Resposta HTTP vazia")
        val status = statusLine.split(' ', limit = 3)
            .getOrNull(1)
            ?.toIntOrNull()
            ?: throw IOException("Status HTTP inválido")
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val separator = line.indexOf(':')
            if (separator > 0) {
                val name = line.substring(0, separator).trim().lowercase()
                val value = line.substring(separator + 1).trim()
                headers[name] = headers[name]?.let { "$it, $value" } ?: value
            }
        }
        if (status !in 200..299) {
            return FetchedResponse(status, headers, ByteArray(0))
        }
        val chunked = headers["transfer-encoding"]?.contains("chunked", ignoreCase = true) == true
        val body = if (chunked) readChunked(input) else readLimited(input)
        return FetchedResponse(status, headers, body)
    }

    private fun requestPath(uri: URI): String {
        val path = uri.rawPath.takeUnless { it.isNullOrEmpty() } ?: "/"
        val query = uri.rawQuery
        return if (query.isNullOrEmpty()) path else "$path?$query"
    }

    private fun isDefaultPort(uri: URI, port: Int): Boolean =
        (uri.scheme == "https" && port == 443) || (uri.scheme == "http" && port == 80)

    private fun hostForHeader(host: String): String =
        if (host.contains(':') && !host.startsWith("[")) "[$host]" else host

    private fun readLimited(input: BufferedInputStream): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            output.write(buffer, 0, read)
            if (output.size() > MAX_BYTES) {
                throw InvalidRequestException("O documento do link é muito grande (máx. 20 MB).")
            }
        }
        return output.toByteArray()
    }

    private fun readChunked(input: BufferedInputStream): ByteArray {
        val output = ByteArrayOutputStream()
        while (true) {
            val sizeLine = readLine(input) ?: throw IOException("Chunked incompleto")
            val size = sizeLine.substringBefore(';').trim().toIntOrNull(16)
                ?: throw IOException("Tamanho de chunk inválido")
            if (size == 0) {
                while (true) {
                    val trailer = readLine(input) ?: break
                    if (trailer.isEmpty()) break
                }
                break
            }
            if (output.size() + size > MAX_BYTES) {
                throw InvalidRequestException("O documento do link é muito grande (máx. 20 MB).")
            }
            val chunk = ByteArray(size)
            readFully(input, chunk)
            output.write(chunk)
            val terminator = readLine(input)
            if (!terminator.isNullOrEmpty()) throw IOException("Terminador de chunk inválido")
        }
        return output.toByteArray()
    }

    private fun readFully(input: BufferedInputStream, target: ByteArray) {
        var offset = 0
        while (offset < target.size) {
            val read = input.read(target, offset, target.size - offset)
            if (read == -1) throw IOException("Chunked incompleto")
            offset += read
        }
    }

    private fun readLine(input: BufferedInputStream): String? {
        val output = ByteArrayOutputStream()
        while (true) {
            val byte = input.read()
            if (byte == -1) {
                return if (output.size() == 0) null else output.toString(Charsets.ISO_8859_1)
            }
            if (byte == '\n'.code) {
                return output.toString(Charsets.ISO_8859_1).removeSuffix("\r")
            }
            output.write(byte)
            if (output.size() > MAX_HEADER_LINE_BYTES) throw IOException("Linha HTTP muito longa")
        }
    }

    private fun connectPinned(address: InetAddress, port: Int, host: String, https: Boolean): Socket {
        val raw = Socket()
        try {
            raw.connect(InetSocketAddress(address, port), CONNECT_TIMEOUT_MS)
            raw.soTimeout = READ_TIMEOUT_MS
            if (!https) return raw
            val socket = SSLContext.getDefault().socketFactory
                .createSocket(raw, host, port, true) as SSLSocket
            val parameters = socket.sslParameters
            parameters.endpointIdentificationAlgorithm = "HTTPS"
            if (!isIpLiteral(host)) {
                parameters.serverNames = listOf(SNIHostName(host))
            }
            socket.sslParameters = parameters
            socket.startHandshake()
            return socket
        } catch (ex: Exception) {
            try {
                raw.close()
            } catch (_: Exception) {
            }
            throw ex
        }
    }

    private fun isIpLiteral(host: String): Boolean =
        host.contains(':') || host.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$"))

    private fun resolvePublicHost(uri: URI): ResolvedHost {
        val host = uri.host?.removeSurrounding("[", "]")?.lowercase()
        if (host.isNullOrBlank()) {
            throw InvalidRequestException("Link inválido. Informe uma URL http(s) completa.")
        }
        if (host == "localhost" || host.endsWith(".local")) {
            throw InvalidRequestException("O link aponta para um endereço interno e não pode ser analisado.")
        }
        val addresses = try {
            hostResolver(host)
        } catch (ex: Exception) {
            throw InvalidRequestException("Não foi possível resolver o endereço do link.")
        }
        if (addresses.isEmpty()) {
            throw InvalidRequestException("Não foi possível resolver o endereço do link.")
        }
        if (addresses.any { isInternalAddress(it) }) {
            throw InvalidRequestException("O link aponta para um endereço interno e não pode ser analisado.")
        }
        return ResolvedHost(host, addresses)
    }

    private fun assertPublicHost(uri: URI) {
        resolvePublicHost(uri)
    }

    private fun isInternalAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress
        ) return true
        val bytes = address.address
        if (bytes.size == 4) {
            val first = bytes[0].toInt() and 0xFF
            val second = bytes[1].toInt() and 0xFF
            if (first == 0) return true
            if (first == 100 && second in 64..127) return true
        } else if (bytes.size == 16) {
            val first = bytes[0].toInt() and 0xFF
            if ((first and 0xFE) == 0xFC) return true
            val ipv4MappedPrefix = bytes.take(10).all { it == 0.toByte() } &&
                bytes[10] == 0xFF.toByte() && bytes[11] == 0xFF.toByte()
            if (ipv4MappedPrefix) {
                return isInternalAddress(InetAddress.getByAddress(bytes.copyOfRange(12, 16)))
            }
        }
        return false
    }

    private fun extractByContent(bytes: ByteArray): String {
        if (bytes.size >= 4 && bytes[0] == '%'.code.toByte() && bytes[1] == 'P'.code.toByte()) {
            return extractPdf(bytes)
        }
        if (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()) {
            return extractDocx(bytes)
        }
        return String(bytes, Charsets.UTF_8)
    }

    private fun extractPdf(bytes: ByteArray): String {
        return try {
            Loader.loadPDF(bytes).use { document ->
                PDFTextStripper().getText(document)
            }
        } catch (ex: Exception) {
            throw InvalidRequestException("Não foi possível ler o PDF. Verifique se o arquivo não está protegido por senha.")
        }
    }

    private fun extractDocx(bytes: ByteArray): String {
        return try {
            XWPFDocument(ByteArrayInputStream(bytes)).use { document ->
                val sb = StringBuilder()
                document.paragraphs.forEach { paragraph ->
                    val line = paragraph.text.trim()
                    if (line.isNotEmpty()) sb.append(line).append('\n')
                }
                document.tables.forEach { table ->
                    table.rows.forEach { row ->
                        val cells = row.tableCells.map { it.text.trim() }.filter { it.isNotEmpty() }
                        if (cells.isNotEmpty()) sb.append(cells.joinToString(" | ")).append('\n')
                    }
                }
                sb.toString()
            }
        } catch (ex: Exception) {
            throw InvalidRequestException("Não foi possível ler o arquivo Word. Envie um .docx válido.")
        }
    }

    private fun htmlToText(html: String): String {
        var text = html
            .replace(Regex("(?is)<(script|style)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</p>"), "\n\n")
            .replace(Regex("(?i)</(div|h[1-6]|li|tr)>"), "\n")
            .replace(Regex("(?s)<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
        text = text.lines().joinToString("\n") { it.replace(Regex("[ \\t]+"), " ").trim() }
        return text.replace(Regex("\n{3,}"), "\n\n").trim()
    }

    private fun normalizeGoogleDocs(url: String): String {
        val match = Regex("https?://docs\\.google\\.com/document/d/([a-zA-Z0-9_-]+)").find(url)
        return if (match != null) {
            "https://docs.google.com/document/d/${match.groupValues[1]}/export?format=docx"
        } else url
    }

    internal var hostResolver: (String) -> List<InetAddress> = { host ->
        InetAddress.getAllByName(host).toList()
    }

    internal var socketOpener: (InetAddress, Int, String, Boolean) -> Socket =
        { address, port, host, https -> connectPinned(address, port, host, https) }

    private companion object {
        const val MAX_BYTES = 20 * 1024 * 1024
        const val MAX_REDIRECTS = 3
        const val MAX_HEADER_LINE_BYTES = 8192
        const val CONNECT_TIMEOUT_MS = 10_000
        const val READ_TIMEOUT_MS = 30_000
    }
}
