package app.akaread

import android.app.Application
import app.akaread.di.AkaReadAppGraph
import eu.kanade.tachiyomi.network.JavaScriptEngine
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import uy.kohesive.injekt.api.InjektModule
import uy.kohesive.injekt.api.InjektRegistrar
import uy.kohesive.injekt.api.addSingletonFactory

// Retains only the Injekt singletons that installed Tachiyomi extension APKs look up at runtime.
class AppModule(
    private val appGraph: AkaReadAppGraph,
) : InjektModule {
    override fun InjektRegistrar.registerInjectables() {
        addSingletonFactory<Application> { appGraph.application }
        addSingletonFactory<NetworkHelper> { appGraph.networkHelper }
        addSingletonFactory<JavaScriptEngine> { appGraph.javaScriptEngine }
        addSingletonFactory<Json> { appGraph.json }
        addSingletonFactory<ProtoBuf> { appGraph.protoBuf }
    }
}
