package dev.flowtype.guardrails

/**
 * Finds network code in source files. Only the :models module may contain any
 * (CLAUDE.md: "After setup, no feature may require the internet").
 */
object NetworkScanner {
    data class Rule(val pattern: Regex, val what: String)

    private val jvmRules = listOf(
        Rule(Regex("""\bjava\.net\.(\*|URL\b|URLConnection|HttpURLConnection|Socket|ServerSocket|DatagramSocket|MulticastSocket|InetAddress|Inet4Address|Inet6Address|InetSocketAddress|Proxy|http\.)"""), "java.net sockets, URLs or HTTP"),
        Rule(Regex("""\bjavax\.net\."""), "javax.net sockets"),
        Rule(Regex("""\bjava\.nio\.channels\.(\*|SocketChannel|ServerSocketChannel|DatagramChannel|AsynchronousSocketChannel)"""), "NIO socket channels"),
        Rule(Regex("""\bandroid\.net\.http\."""), "android.net.http"),
        Rule(Regex("""\bandroid\.app\.DownloadManager\b"""), "DownloadManager"),
        Rule(Regex("""\bandroid\.webkit\."""), "WebView"),
        Rule(Regex("""\bokhttp3\.|\bcom\.squareup\.okhttp\b"""), "OkHttp"),
        Rule(Regex("""\bretrofit2\."""), "Retrofit"),
        Rule(Regex("""\bio\.ktor\.client\."""), "Ktor client"),
        Rule(Regex("""\bcom\.android\.volley\."""), "Volley"),
        Rule(Regex("""\borg\.chromium\.net\."""), "Cronet"),
        Rule(Regex("""\borg\.apache\.http\."""), "Apache HTTP"),
        // LiteRT's API library can download models and NPU libraries (docs/DECISIONS.md).
        Rule(Regex("""\bcom\.google\.ai\.edge\.litert\.ModelProvider\b|\.downloadLibrary\s*\("""), "LiteRT download helpers"),
    )

    private val nativeRules = listOf(
        Rule(Regex("""#\s*include\s*[<"](sys/socket|netdb|netinet/[a-z_]+|arpa/inet|curl/curl)\.h[>"]"""), "socket headers"),
        Rule(Regex("""\b(socket|getaddrinfo|gethostbyname|connect)\s*\(\s*(AF_|PF_|[a-zA-Z_]+\s*,)"""), "socket calls"),
    )

    private val manifestRules = listOf(
        Rule(Regex("""<uses-permission[^>]*android\.permission\.INTERNET"(?![^>]*tools:node\s*=\s*"remove")"""), "the INTERNET permission"),
    )

    private val jvmExtensions = setOf("java", "kt", "kts")
    private val nativeExtensions = setOf("c", "cc", "cpp", "cxx", "h", "hh", "hpp")

    /** Rules for a file, by its name; empty when the file is not scanned. */
    fun rulesFor(fileName: String): List<Rule> {
        if (fileName == "AndroidManifest.xml") return manifestRules
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            in jvmExtensions -> jvmRules
            in nativeExtensions -> nativeRules
            else -> emptyList()
        }
    }

    /** One finding per matching line: "path:line: what". */
    fun scan(path: String, fileName: String, text: String): List<String> {
        val rules = rulesFor(fileName)
        if (rules.isEmpty()) return emptyList()
        val found = mutableListOf<String>()
        val lines = text.lines()
        for ((index, line) in lines.withIndex()) {
            val code = line.trimStart()
            if (code.startsWith("//") || code.startsWith("*") || code.startsWith("<!--")) continue
            for (rule in rules) {
                if (rule.pattern.containsMatchIn(line)) found += "$path:${index + 1}: ${rule.what}"
            }
        }
        // A manifest element can span lines; check it as one string too.
        if (fileName == "AndroidManifest.xml" && found.isEmpty()) {
            val flat = text.replace(Regex("""<!--.*?-->""", RegexOption.DOT_MATCHES_ALL), "").replace(Regex("""\s+"""), " ")
            for (rule in rules) if (rule.pattern.containsMatchIn(flat)) found += "$path: ${rule.what}"
        }
        return found
    }
}
