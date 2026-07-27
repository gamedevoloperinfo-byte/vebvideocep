package okhttp3

import java.io.Closeable

class HttpUrl(private val value: String) {
    fun resolve(location: String): HttpUrl? = HttpUrl(java.net.URI(value).resolve(location).toString())
    override fun toString(): String = value
}

class Request private constructor(val url: HttpUrl) {
    class Builder {
        private var url: String = "https://www.instagram.com/"
        fun url(value: String) = apply { url = value }
        fun header(name: String, value: String) = apply { name.length + value.length }
        fun get() = apply { }
        fun build(): Request = Request(HttpUrl(url))
    }
}

class ResponseBody(private val value: String = "") {
    fun string(): String = value
}

class Response(
    val code: Int = 404,
    val request: Request = Request.Builder().build(),
) : Closeable {
    fun header(name: String): String? = null
    fun peekBody(byteCount: Long): ResponseBody = ResponseBody()
    override fun close() = Unit
}

class Call(private val request: Request) {
    fun execute(): Response = Response(request = request)
}

class OkHttpClient {
    class Builder {
        fun followRedirects(value: Boolean) = apply { value.hashCode() }
        fun followSslRedirects(value: Boolean) = apply { value.hashCode() }
        fun build(): OkHttpClient = OkHttpClient()
    }
    fun newBuilder(): Builder = Builder()
    fun newCall(request: Request): Call = Call(request)
}
