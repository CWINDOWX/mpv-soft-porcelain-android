package live.mehiz.mpvkt.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.zip.GZIPInputStream

data class HttpResponse(
  val code: Int,
  val body: String,
  val error: String? = null,
) {
  val isSuccessful: Boolean get() = code in 200..299 && error == null
}

object PorcelainHttpClient {
  private const val CONNECT_TIMEOUT_MS = 12_000
  private const val READ_TIMEOUT_MS = 20_000
  private const val MAX_BODY_BYTES = 16 * 1024 * 1024 // 16 MB safety cap

  suspend fun request(
    method: String,
    url: String,
    headers: Map<String, String> = emptyMap(),
    jsonBody: String? = null,
    contentType: String? = null,
    retries: Int = if (method.equals("GET", ignoreCase = true)) 1 else 0,
  ): HttpResponse = withContext(Dispatchers.IO) {
    var attempt = 0
    var lastResult: HttpResponse? = null
    while (attempt <= retries) {
      val result = executeOnce(method, url, headers, jsonBody, contentType)
      lastResult = result
      val shouldRetry = result.code == 0 || result.code == 429 || result.code == 502 || result.code == 503 || result.code == 504
      if (!shouldRetry || attempt >= retries) return@withContext result
      attempt++
      delay(650L * attempt)
    }
    lastResult ?: HttpResponse(0, "", "网络请求失败")
  }

  private fun executeOnce(
    method: String,
    urlStr: String,
    headers: Map<String, String>,
    jsonBody: String?,
    contentType: String?,
  ): HttpResponse {
    var currentMethod = method.uppercase()
    var currentUrlStr = urlStr
    var currentBody = jsonBody
    var currentContentType = contentType
    val hasAuth = headers.keys.any { it.equals("Authorization", ignoreCase = true) }

    for (hop in 0 until 4) {
      var conn: HttpURLConnection? = null
      try {
        val currentUrl = URL(currentUrlStr)
        conn = (currentUrl.openConnection() as HttpURLConnection).apply {
          requestMethod = currentMethod
          instanceFollowRedirects = false
          connectTimeout = CONNECT_TIMEOUT_MS
          readTimeout = READ_TIMEOUT_MS
          setRequestProperty("Accept", "application/json")
          setRequestProperty("Accept-Encoding", "gzip")
          headers.forEach { (k, v) -> setRequestProperty(k, v) }
          if (currentBody != null) {
            doOutput = true
            val ctype = currentContentType ?: "application/json; charset=UTF-8"
            if (ctype.isNotEmpty()) {
              setRequestProperty("Content-Type", ctype)
            }
          }
        }

        if (currentBody != null) {
          val bytes = currentBody.toByteArray(Charsets.UTF_8)
          conn.setFixedLengthStreamingMode(bytes.size)
          conn.outputStream.use { it.write(bytes) }
        }

        val statusCode = conn.responseCode
        if (statusCode in setOf(301, 302, 303, 307, 308)) {
          val location = conn.getHeaderField("Location")?.trim().orEmpty()
          if (location.isEmpty()) {
            return HttpResponse(code = statusCode, body = "", error = "服务器返回重定向但缺少目标地址 (HTTP $statusCode)")
          }
          val nextUrl = URL(currentUrl, location)
          val sameHost = currentUrl.host.equals(nextUrl.host, ignoreCase = true)
          val downgraded = currentUrl.protocol.equals("https", ignoreCase = true) &&
            nextUrl.protocol.equals("http", ignoreCase = true)
          if (hasAuth && (!sameHost || downgraded)) {
            return HttpResponse(
              code = statusCode,
              body = "",
              error = "目标重定向至 ${nextUrl.host}，已中止以保护登录凭据，请直接填写最终镜像地址",
            )
          }
          if (currentMethod !in setOf("GET", "HEAD") && !sameHost) {
            return HttpResponse(
              code = statusCode,
              body = "",
              error = "写请求被重定向至其他域名 (${nextUrl.host})，请直接填写最终镜像地址",
            )
          }
          if (statusCode == 303) {
            currentMethod = "GET"
            currentBody = null
          }
          currentUrlStr = nextUrl.toString()
          continue
        }

        val rawStream = if (statusCode in 200..399) conn.inputStream else (conn.errorStream ?: conn.inputStream)
        var truncated = false
        val body = if (rawStream != null) {
          val isGzip = conn.contentEncoding.equals("gzip", ignoreCase = true)
          val decoded = if (isGzip) GZIPInputStream(BufferedInputStream(rawStream)) else BufferedInputStream(rawStream)
          decoded.use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
              val read = input.read(buf)
              if (read <= 0) break
              total += read
              if (total > MAX_BODY_BYTES) {
                truncated = true
                break
              }
              out.write(buf, 0, read)
            }
            if (truncated) "" else out.toString(Charsets.UTF_8.name())
          }
        } else {
          ""
        }

        if (truncated) {
          return HttpResponse(code = 0, body = "", error = "响应数据超过 16 MiB 上限，已中止读取")
        }
        return HttpResponse(code = statusCode, body = body)
      } catch (_: SocketTimeoutException) {
        return HttpResponse(code = 0, body = "", error = "网络请求超时，请检查网络或代理设置")
      } catch (_: UnknownHostException) {
        return HttpResponse(code = 0, body = "", error = "无法解析服务器地址，请检查网络连接")
      } catch (e: IOException) {
        return HttpResponse(code = 0, body = "", error = "网络连接失败：${e.message ?: "IO 错误"}")
      } catch (e: Exception) {
        return HttpResponse(code = 0, body = "", error = e.message ?: "请求异常")
      } finally {
        conn?.disconnect()
      }
    }
    return HttpResponse(code = 308, body = "", error = "重定向次数过多，请检查镜像站地址")
  }
}
