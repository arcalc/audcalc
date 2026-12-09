package com.arcalc.audcalc.providers

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request as NpRequest
import org.schabi.newpipe.extractor.downloader.Response as NpResponse
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import java.util.concurrent.TimeUnit

class NewPipeOkHttpDownloader(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) : Downloader() {

    override fun execute(request: NpRequest): NpResponse {
        val method = request.httpMethod()
        val data = request.dataToSend()
        val body = if (data != null && (method == "POST" || method == "PUT")) {
            data.toRequestBody(null)
        } else {
            null
        }

        val builder = Request.Builder()
            .url(request.url())
            .method(method, body)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
            )

        request.headers().forEach { (key, values) ->
            if (values.isNotEmpty()) {
                builder.removeHeader(key)
                values.forEach { v -> builder.addHeader(key, v) }
            }
        }

        client.newCall(builder.build()).execute().use { resp ->
            if (resp.code == 429) {
                throw ReCaptchaException("reCaptcha Challenge requested", request.url())
            }
            val responseBody = resp.body?.string() ?: ""
            val latestUrl = resp.request.url.toString()
            return NpResponse(
                resp.code,
                resp.message,
                resp.headers.toMultimap(),
                responseBody,
                latestUrl
            )
        }
    }
}
