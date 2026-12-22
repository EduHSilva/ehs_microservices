package com.edu.silva.study.infra.review

import com.edu.silva.study.infra.exceptions.InvalidRequestException
import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.springframework.stereotype.Component
import java.io.ByteArrayInputStream
import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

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
        val client = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(10))
            .build()
        var current = start
        repeat(MAX_REDIRECTS + 1) {
            if (current.scheme != "http" && current.scheme != "https") {
                throw InvalidRequestException("O link deve começar com http:// ou https://.")
            }
            assertPublicHost(current)
            val request = HttpRequest.newBuilder(current)
                .timeout(Duration.ofSeconds(30))
                .header("User-Agent", "StudyFlow-ABNT/1.0")
                .GET()
                .build()
            val response = try {
                client.send(request, HttpResponse.BodyHandlers.ofInputStream())
            } catch (ex: Exception) {
                throw InvalidRequestException("Não foi possível acessar o link informado.")
            }
            val status = response.statusCode()
            if (status in 300..399) {
                val location = response.headers().firstValue("location").orElse(null)
                response.body().close()
                if (location.isNullOrBlank()) {
                    throw InvalidRequestException("O link redirecionou sem informar o destino.")
                }
                current = current.resolve(location)
                return@repeat
            }
            if (status !in 200..299) {
                response.body().close()
                throw InvalidRequestException(
                    "O link respondeu $status. Verifique se o documento está público."
                )
            }
            val bytes = response.body().use { input ->
                val buffer = input.readNBytes(MAX_BYTES + 1)
                if (buffer.size > MAX_BYTES) {
                    throw InvalidRequestException("O documento do link é muito grande (máx. 20 MB).")
                }
                buffer
            }
            val contentType = response.headers().firstValue("content-type").orElse("").lowercase()
            return Triple(bytes, contentType, current.path.orEmpty())
        }
        throw InvalidRequestException("O link redirecionou vezes demais.")
    }

    private fun assertPublicHost(uri: URI) {
        val host = uri.host?.lowercase()
        if (host.isNullOrBlank()) {
            throw InvalidRequestException("Link inválido. Informe uma URL http(s) completa.")
        }
        if (host == "localhost" || host.endsWith(".local")) {
            throw InvalidRequestException("O link aponta para um endereço interno e não pode ser analisado.")
        }
        val addresses = try {
            InetAddress.getAllByName(host)
        } catch (ex: Exception) {
            throw InvalidRequestException("Não foi possível resolver o endereço do link.")
        }
        val internal = addresses.any { isInternalAddress(it) }
        if (internal) {
            throw InvalidRequestException("O link aponta para um endereço interno e não pode ser analisado.")
        }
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

    private companion object {
        const val MAX_BYTES = 20 * 1024 * 1024
        const val MAX_REDIRECTS = 3
    }
}
