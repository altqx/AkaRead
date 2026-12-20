package app.akaread.di

object AppGraph {
    @Volatile
    private var instance: AkaReadAppGraph? = null

    fun init(graph: AkaReadAppGraph) {
        instance = graph
    }

    fun get(): AkaReadAppGraph =
        checkNotNull(instance) { "AkaReadAppGraph has not been initialized" }
}

inline fun <T> fromAppGraph(crossinline selector: (AkaReadAppGraph) -> T): Lazy<T> =
    lazy { selector(AppGraph.get()) }
