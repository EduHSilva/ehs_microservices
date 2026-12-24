package com.edu.silva.study.infra.review

import com.edu.silva.study.infra.exceptions.InvalidRequestException
import com.sun.net.httpserver.HttpServer
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.PDPageContentStream
import org.apache.pdfbox.pdmodel.font.PDType1Font
import org.apache.pdfbox.pdmodel.font.Standard14Fonts
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.lang.reflect.InvocationTargetException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI

class DocumentTextExtractorTest {

    private val extractor = DocumentTextExtractor()

    private fun invokePrivate(name: String, vararg args: Any?): Any? {
        val method = DocumentTextExtractor::class.java.declaredMethods.first { it.name == name }
        method.trySetAccessible()
        return try {
            method.invoke(extractor, *args)
        } catch (ex: InvocationTargetException) {
            throw ex.targetException
        }
    }

    private fun htmlToText(html: String): String = invokePrivate("htmlToText", html) as String

    private fun normalizeGoogleDocs(url: String): String =
        invokePrivate("normalizeGoogleDocs", url) as String

    private fun assertPublicHost(uri: URI) {
        invokePrivate("assertPublicHost", uri)
    }

    private fun isInternalAddress(address: InetAddress): Boolean =
        invokePrivate("isInternalAddress", address) as Boolean

    private fun pdfBytes(text: String): ByteArray {
        val output = ByteArrayOutputStream()
        PDDocument().use { document ->
            val page = PDPage()
            document.addPage(page)
            PDPageContentStream(document, page).use { content ->
                content.beginText()
                content.setFont(PDType1Font(Standard14Fonts.FontName.HELVETICA), 12f)
                content.newLineAtOffset(50f, 700f)
                content.showText(text)
                content.endText()
            }
            document.save(output)
        }
        return output.toByteArray()
    }

    private fun docxBytes(): ByteArray {
        val output = ByteArrayOutputStream()
        XWPFDocument().use { document ->
            document.createParagraph().createRun().setText("  Introdução  ")
            document.createParagraph().createRun().setText("   ")
            document.createParagraph().createRun().setText("Segunda linha")
            val table = document.createTable(2, 2)
            table.getRow(0).getCell(0).setText("Célula 1")
            table.getRow(0).getCell(1).setText("Célula 2")
            table.getRow(1).getCell(1).setText("Valor 2")
            document.write(output)
        }
        return output.toByteArray()
    }

    @Test
    fun `extract reads txt and md files as utf8 regardless of extension case`() {
        val content = "Introdução com acentuação ção"
        val bytes = content.toByteArray(Charsets.UTF_8)

        assertThat(extractor.extract("notas.txt", bytes)).isEqualTo(content)
        assertThat(extractor.extract("NOTAS.TXT", bytes)).isEqualTo(content)
        assertThat(extractor.extract("resumo.md", bytes)).isEqualTo(content)
        assertThat(extractor.extract("RESUMO.MD", bytes)).isEqualTo(content)
    }

    @Test
    fun `extract reads plain content when extension is unknown or missing`() {
        val content = "Texto simples sem extensão conhecida"
        val bytes = content.toByteArray(Charsets.UTF_8)

        assertThat(extractor.extract("arquivo", bytes)).isEqualTo(content)
        assertThat(extractor.extract("arquivo.rtf", bytes)).isEqualTo(content)
        assertThat(extractor.extract("arquivo.pages", bytes)).isEqualTo(content)
        assertThat(extractor.extract(null, bytes)).isEqualTo(content)
    }

    @Test
    fun `extract rejects legacy doc format`() {
        assertThatThrownBy { extractor.extract("trabalho.doc", ByteArray(10)) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Formato .doc antigo não suportado. Salve o arquivo como .docx ou PDF e envie novamente.")

        assertThatThrownBy { extractor.extract("TRABALHO.DOC", ByteArray(10)) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Formato .doc antigo não suportado. Salve o arquivo como .docx ou PDF e envie novamente.")
    }

    @Test
    fun `extract rejects invalid pdf content`() {
        assertThatThrownBy { extractor.extract("trabalho.pdf", "não é um pdf".toByteArray()) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Não foi possível ler o PDF. Verifique se o arquivo não está protegido por senha.")
    }

    @Test
    fun `extract rejects invalid docx content`() {
        assertThatThrownBy { extractor.extract("trabalho.docx", "não é um docx".toByteArray()) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Não foi possível ler o arquivo Word. Envie um .docx válido.")
    }

    @Test
    fun `extract dispatches pdf by magic bytes when extension is unknown`() {
        val bytes = pdfBytes("Conteudo do PDF")

        val text = extractor.extract("arquivo.bin", bytes)

        assertThat(text).contains("Conteudo do PDF")
    }

    @Test
    fun `extract dispatches docx by magic bytes when extension is unknown`() {
        val bytes = docxBytes()

        val text = extractor.extract("arquivo.bin", bytes)

        assertThat(text).contains("Introdução")
    }

    @Test
    fun `extract detects invalid pdf by magic bytes with unknown extension`() {
        val bytes = "%PDF-1.7 conteúdo inválido".toByteArray()

        assertThatThrownBy { extractor.extract("arquivo.bin", bytes) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Não foi possível ler o PDF. Verifique se o arquivo não está protegido por senha.")
    }

    @Test
    fun `extract detects invalid docx by magic bytes with unknown extension`() {
        val bytes = byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 1, 2, 3)

        assertThatThrownBy { extractor.extract("arquivo.bin", bytes) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Não foi possível ler o arquivo Word. Envie um .docx válido.")
    }

    @Test
    fun `extract reads valid pdf file`() {
        val bytes = pdfBytes("Conteudo do PDF")

        val text = extractor.extract("trabalho.PDF", bytes)

        assertThat(text).contains("Conteudo do PDF")
    }

    @Test
    fun `extract reads valid docx paragraphs and tables`() {
        val bytes = docxBytes()

        val text = extractor.extract("trabalho.DOCX", bytes)

        assertThat(text.lines().filter { it.isNotBlank() }).containsExactly(
            "Introdução",
            "Segunda linha",
            "Célula 1 | Célula 2",
            "Valor 2"
        )
    }

    @Test
    fun `extractUrl rejects malformed urls and unsupported schemes`() {
        assertThatThrownBy { extractor.extractUrl("isto não é uma url") }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Link inválido. Informe uma URL http(s) completa.")

        assertThatThrownBy { extractor.extractUrl("http:///sem-host") }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Link inválido. Informe uma URL http(s) completa.")

        assertThatThrownBy { extractor.extractUrl("ftp://example.com/trabalho.pdf") }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("O link deve começar com http:// ou https://.")

        assertThatThrownBy { extractor.extractUrl("file:///etc/passwd") }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("O link deve começar com http:// ou https://.")

        assertThatThrownBy { extractor.extractUrl("mailto:aluno@example.com") }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("O link deve começar com http:// ou https://.")
    }

    @Test
    fun `extractUrl blocks localhost and local domains before any request`() {
        for (url in listOf(
            "http://localhost/trabalho.pdf",
            "https://LOCALHOST/trabalho.pdf",
            "http://meu-pc.local/trabalho.pdf",
            "https://servidor.LOCAL/trabalho.pdf"
        )) {
            assertThatThrownBy { extractor.extractUrl(url) }
                .describedAs(url)
                .isInstanceOf(InvalidRequestException::class.java)
                .hasMessage("O link aponta para um endereço interno e não pode ser analisado.")
        }
    }

    @Test
    fun `extractUrl blocks internal ip addresses before any request`() {
        val internalUrls = listOf(
            "http://127.0.0.1/trabalho.pdf",
            "http://10.0.0.1/trabalho.pdf",
            "http://172.16.0.1/trabalho.pdf",
            "http://172.31.255.255/trabalho.pdf",
            "http://192.168.1.1/trabalho.pdf",
            "http://169.254.169.254/trabalho.pdf",
            "http://0.0.0.0/trabalho.pdf",
            "http://100.64.0.1/trabalho.pdf",
            "http://224.0.0.1/trabalho.pdf"
        )

        for (url in internalUrls) {
            assertThatThrownBy { extractor.extractUrl(url) }
                .describedAs(url)
                .isInstanceOf(InvalidRequestException::class.java)
                .hasMessage("O link aponta para um endereço interno e não pode ser analisado.")
        }
    }

    @Test
    fun `extractUrl trims url before validation`() {
        assertThatThrownBy { extractor.extractUrl("   http://localhost/trabalho.pdf   ") }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("O link aponta para um endereço interno e não pode ser analisado.")
    }

    @Test
    fun `assertPublicHost allows public ipv4 addresses`() {
        val publicUrls = listOf(
            "http://8.8.8.8/trabalho.pdf",
            "https://1.1.1.1/trabalho.pdf",
            "http://172.15.255.255/trabalho.pdf",
            "http://172.32.0.1/trabalho.pdf",
            "http://192.169.1.1/trabalho.pdf",
            "http://100.63.255.255/trabalho.pdf",
            "http://100.128.0.1/trabalho.pdf",
            "http://169.253.1.1/trabalho.pdf",
            "http://223.255.255.254/trabalho.pdf"
        )

        for (url in publicUrls) {
            assertThatCode { assertPublicHost(URI.create(url)) }
                .describedAs(url)
                .doesNotThrowAnyException()
        }
    }

    @Test
    fun `assertPublicHost rejects host without name`() {
        assertThatThrownBy { assertPublicHost(URI.create("http:///sem-host")) }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("Link inválido. Informe uma URL http(s) completa.")
    }

    @Test
    fun `isInternalAddress classifies internal ipv4 ranges`() {
        val internal = listOf(
            "0.0.0.0",
            "0.1.2.3",
            "127.0.0.1",
            "10.0.0.1",
            "172.16.0.1",
            "172.31.255.255",
            "192.168.0.1",
            "169.254.1.1",
            "100.64.0.1",
            "100.127.255.255",
            "224.0.0.1",
            "239.255.255.255"
        )

        for (ip in internal) {
            assertThat(isInternalAddress(InetAddress.getByName(ip)))
                .describedAs(ip)
                .isTrue()
        }
    }

    @Test
    fun `isInternalAddress allows public ipv4 ranges`() {
        val external = listOf(
            "8.8.8.8",
            "1.1.1.1",
            "11.0.0.1",
            "172.15.255.255",
            "172.32.0.1",
            "192.169.1.1",
            "100.63.255.255",
            "100.128.0.1",
            "169.253.1.1",
            "223.255.255.254"
        )

        for (ip in external) {
            assertThat(isInternalAddress(InetAddress.getByName(ip)))
                .describedAs(ip)
                .isFalse()
        }
    }

    @Test
    fun `isInternalAddress classifies internal and public ipv6 addresses`() {
        assertThat(isInternalAddress(InetAddress.getByName("::"))).isTrue()
        assertThat(isInternalAddress(InetAddress.getByName("::1"))).isTrue()
        assertThat(isInternalAddress(InetAddress.getByName("fe80::1"))).isTrue()
        assertThat(isInternalAddress(InetAddress.getByName("ff02::1"))).isTrue()
        assertThat(isInternalAddress(InetAddress.getByName("fc00::1"))).isTrue()
        assertThat(isInternalAddress(InetAddress.getByName("fd12:3456:789a::1"))).isTrue()

        assertThat(isInternalAddress(InetAddress.getByName("2001:4860:4860::8888"))).isFalse()
        assertThat(isInternalAddress(InetAddress.getByName("2606:4700:4700::1111"))).isFalse()
        assertThat(isInternalAddress(InetAddress.getByName("2001:db8::1"))).isFalse()
    }

    @Test
    fun `htmlToText converts paragraphs breaks and entities`() {
        val html = "<p>Olá&nbsp;mundo</p><p>Linha<br/>quebrada</p>"

        val text = htmlToText(html)

        assertThat(text).isEqualTo("Olá mundo\n\nLinha\nquebrada")
    }

    @Test
    fun `htmlToText removes scripts styles tags and decodes entities`() {
        val html = """
            <html>
            <head>
                <style>body { color: red; }</style>
                <script>alert('invasivo')</script>
            </head>
            <body>
                <h1>Título</h1>
                <p>Primeiro &amp; segundo</p>
                <div>Linha&nbsp;com&nbsp;espaços<br/>Nova linha</div>
                <ul>
                    <li>Item &lt;1&gt;</li>
                    <li>&quot;Aspas&quot; &#39;simples&#39;</li>
                </ul>
            </body>
            </html>
        """.trimIndent()

        val text = htmlToText(html)

        assertThat(text).contains("Título")
        assertThat(text).contains("Primeiro & segundo")
        assertThat(text).contains("Linha com espaços")
        assertThat(text).contains("Nova linha")
        assertThat(text).contains("Item <1>")
        assertThat(text).contains("\"Aspas\" 'simples'")
        assertThat(text).doesNotContain("color: red")
        assertThat(text).doesNotContain("alert")
        assertThat(text).doesNotContain("<style>")
        assertThat(text).doesNotContain("<script>")
        assertThat(text).doesNotContain("<h1>")
    }

    @Test
    fun `htmlToText collapses multiple blank lines and trims lines`() {
        val html = "<p>  A  </p><p></p><p>   </p><p>B</p>"

        val text = htmlToText(html)

        assertThat(text).doesNotContain("\n\n\n")
        assertThat(text.lines()).allSatisfy { line ->
            assertThat(line).isEqualTo(line.trim())
        }
        assertThat(text).startsWith("A")
        assertThat(text).endsWith("B")
    }

    @Test
    fun `normalizeGoogleDocs rewrites google docs links to docx export`() {
        assertThat(
            normalizeGoogleDocs("https://docs.google.com/document/d/ABC123_-/edit?usp=sharing")
        ).isEqualTo("https://docs.google.com/document/d/ABC123_-/export?format=docx")

        assertThat(normalizeGoogleDocs("http://docs.google.com/document/d/XYZ/edit"))
            .isEqualTo("https://docs.google.com/document/d/XYZ/export?format=docx")

        assertThat(normalizeGoogleDocs("https://docs.google.com/document/d/ID_123"))
            .isEqualTo("https://docs.google.com/document/d/ID_123/export?format=docx")
    }

    @Test
    fun `normalizeGoogleDocs leaves non document links unchanged`() {
        val urls = listOf(
            "https://docs.google.com/spreadsheets/d/ABC/edit",
            "https://drive.google.com/file/d/ABC/view?usp=sharing",
            "https://example.com/document/d/ABC/edit",
            "http://localhost/document/d/ABC/edit"
        )

        for (url in urls) {
            assertThat(normalizeGoogleDocs(url)).describedAs(url).isEqualTo(url)
        }
    }
    private fun startHttpServer(): HttpServer {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            try {
                exchange.requestHeaders["Host"]?.firstOrNull()
                when (exchange.requestURI.path) {
                    "/redirect" -> {
                        exchange.responseHeaders.add("Location", "/doc.txt")
                        exchange.sendResponseHeaders(302, -1)
                    }
                    "/cross-host" -> {
                        exchange.responseHeaders.add("Location", "http://second.example/doc.txt")
                        exchange.sendResponseHeaders(302, -1)
                    }
                    "/chunked.txt" -> {
                        exchange.responseHeaders.add("Content-Type", "text/plain; charset=utf-8")
                        exchange.sendResponseHeaders(200, 0)
                        exchange.responseBody.use { it.write("chunked body".toByteArray(Charsets.UTF_8)) }
                    }
                    "/missing" -> {
                        exchange.sendResponseHeaders(404, -1)
                    }
                    else -> {
                        exchange.responseHeaders.add("Content-Type", "text/plain; charset=utf-8")
                        val body = "conteudo do link".toByteArray(Charsets.UTF_8)
                        exchange.sendResponseHeaders(200, body.size.toLong())
                        exchange.responseBody.use { it.write(body) }
                    }
                }
            } finally {
                exchange.close()
            }
        }
        server.start()
        return server
    }

    private fun useLocalServer(
        server: HttpServer,
        hostAddresses: Map<String, String>,
        opened: MutableList<Triple<String, Boolean, String>>,
        resolvedHosts: MutableList<String>
    ) {
        extractor.hostResolver = { host ->
            resolvedHosts.add(host)
            listOf(InetAddress.getByName(hostAddresses.getValue(host)))
        }
        extractor.socketOpener = { address, _, host, https ->
            opened.add(Triple(address.hostAddress, https, host))
            Socket().apply {
                connect(InetSocketAddress("127.0.0.1", server.address.port), 2_000)
                soTimeout = 5_000
            }
        }
    }

    @Test
    fun `extractUrl resolves once and connects to the validated address instead of re-resolving hostname`() {
        val server = startHttpServer()
        try {
            val opened = mutableListOf<Triple<String, Boolean, String>>()
            val resolved = mutableListOf<String>()
            useLocalServer(server, mapOf("public.example" to "93.184.216.34"), opened, resolved)

            val text = extractor.extractUrl("http://public.example/doc.txt")

            assertThat(text).isEqualTo("conteudo do link")
            assertThat(resolved).containsExactly("public.example")
            assertThat(opened).containsExactly(Triple("93.184.216.34", false, "public.example"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `extractUrl follows redirects validating and pinning each destination`() {
        val server = startHttpServer()
        try {
            val opened = mutableListOf<Triple<String, Boolean, String>>()
            val resolved = mutableListOf<String>()
            useLocalServer(
                server,
                mapOf("public.example" to "93.184.216.34", "second.example" to "93.184.216.36"),
                opened,
                resolved
            )

            val text = extractor.extractUrl("http://public.example/cross-host")

            assertThat(text).isEqualTo("conteudo do link")
            assertThat(resolved).containsExactly("public.example", "second.example")
            assertThat(opened).containsExactly(
                Triple("93.184.216.34", false, "public.example"),
                Triple("93.184.216.36", false, "second.example")
            )
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `extractUrl reads relative redirect and supports chunked responses`() {
        val server = startHttpServer()
        try {
            val opened = mutableListOf<Triple<String, Boolean, String>>()
            val resolved = mutableListOf<String>()
            useLocalServer(server, mapOf("public.example" to "93.184.216.34"), opened, resolved)

            assertThat(extractor.extractUrl("http://public.example/redirect")).isEqualTo("conteudo do link")
            assertThat(extractor.extractUrl("http://public.example/chunked.txt")).isEqualTo("chunked body")
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `extractUrl marks https requests and surfaces non-success status`() {
        val server = startHttpServer()
        try {
            val opened = mutableListOf<Triple<String, Boolean, String>>()
            val resolved = mutableListOf<String>()
            useLocalServer(server, mapOf("public.example" to "93.184.216.34"), opened, resolved)

            assertThat(extractor.extractUrl("https://public.example/doc.txt")).isEqualTo("conteudo do link")
            assertThat(opened.single().second).isTrue()

            assertThatThrownBy { extractor.extractUrl("http://public.example/missing") }
                .isInstanceOf(InvalidRequestException::class.java)
                .hasMessage("O link respondeu 404. Verifique se o documento está público.")
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `extractUrl blocks internal address returned by resolver for a public hostname`() {
        extractor.hostResolver = { listOf(InetAddress.getByName("10.0.0.1")) }

        assertThatThrownBy { extractor.extractUrl("http://rebind.example/doc.txt") }
            .isInstanceOf(InvalidRequestException::class.java)
            .hasMessage("O link aponta para um endereço interno e não pode ser analisado.")
    }

}
