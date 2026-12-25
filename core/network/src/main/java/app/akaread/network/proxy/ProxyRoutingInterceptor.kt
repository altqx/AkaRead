package app.akaread.network.proxy

import okhttp3.Authenticator
import okhttp3.Credentials
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import java.net.InetSocketAddress
import java.net.Proxy

class ProxyRoutingInterceptor(
    private val ruleResolver: ProxyRuleResolver,
    private val localRelay: LocalProxyRelay,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val explicitSourceId = request.header(SOURCE_ID_HEADER)?.toLongOrNull()
        val cleanRequest =
            if (request.header(SOURCE_ID_HEADER) != null) {
                request.newBuilder().removeHeader(SOURCE_ID_HEADER).build()
            } else {
                request
            }

        if (!ruleResolver.hasAnyActiveProxy()) {
            return chain.proceed(cleanRequest)
        }

        val resolved = ruleResolver.resolveForUrl(cleanRequest.url, explicitSourceId)
        if (resolved.isDirect) {
            return chain
                .withProxy(Proxy.NO_PROXY)
                .withProxyAuthenticator(Authenticator.NONE)
                .proceed(cleanRequest)
        }

        val endpoint = resolved.endpoint
        return when (endpoint.type) {
            ProxyType.DIRECT -> {
                chain
                    .withProxy(Proxy.NO_PROXY)
                    .withProxyAuthenticator(Authenticator.NONE)
                    .proceed(cleanRequest)
            }
            ProxyType.HTTP -> {
                val httpProxy = Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved(endpoint.host, endpoint.port))
                val proxyAuth =
                    resolved.credentials?.takeIf { it.isPresent }?.let { creds ->
                        BasicProxyAuthenticator(Credentials.basic(creds.username, creds.password, Charsets.UTF_8))
                    } ?: Authenticator.NONE
                chain
                    .withProxy(httpProxy)
                    .withProxyAuthenticator(proxyAuth)
                    .proceed(cleanRequest)
            }
            ProxyType.SOCKS5 -> {
                if (!resolved.requiresAuth) {
                    val socksProxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress.createUnresolved(endpoint.host, endpoint.port))
                    chain
                        .withProxy(socksProxy)
                        .withProxyAuthenticator(Authenticator.NONE)
                        .proceed(cleanRequest)
                } else {
                    // OkHttp delegates SOCKS5 to java.net.Socket without calling proxyAuthenticator;
                    // route authenticated SOCKS5 through LocalProxyRelay to avoid global java.net.Authenticator.
                    val relayPort = localRelay.ensureStarted()
                    val relayProxy = Proxy(Proxy.Type.HTTP, InetSocketAddress.createUnresolved(LocalProxyRelay.LOOPBACK_HOST, relayPort))
                    val relayAuth = BasicProxyAuthenticator(localRelay.basicAuthHeaderValue)
                    chain
                        .withProxy(relayProxy)
                        .withProxyAuthenticator(relayAuth)
                        .proceed(cleanRequest)
                }
            }
        }
    }

    // OkHttp's Address equality compares proxyAuthenticator structurally; an anonymous lambda breaks connection pooling.
    internal data class BasicProxyAuthenticator(
        private val credentialHeader: String,
    ) : Authenticator {
        override fun authenticate(
            route: Route?,
            response: Response,
        ): Request? {
            if (response.request.header("Proxy-Authorization") == credentialHeader) {
                return null
            }
            return response.request
                .newBuilder()
                .header("Proxy-Authorization", credentialHeader)
                .build()
        }

        override fun toString(): String = "BasicProxyAuthenticator(***)"
    }

    companion object {
        const val SOURCE_ID_HEADER = "X-AkaRead-Source-Id"
    }
}
