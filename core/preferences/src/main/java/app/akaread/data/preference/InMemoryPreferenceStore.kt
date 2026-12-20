package app.akaread.data.preference

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

/**
 * Pure JVM [PreferenceStore] backed by a [MutableStateFlow] snapshot map.
 */
class InMemoryPreferenceStore(
    initialValues: Map<String, Any?> = emptyMap(),
) : PreferenceStore {
    private val state = MutableStateFlow(initialValues.toMap())

    override fun getString(
        key: String,
        defaultValue: String,
    ): Preference<String> =
        createPrimitivePreference(
            key = key,
            defaultValue = defaultValue,
            cast = { it as? String },
            encode = { it },
        )

    override fun getLong(
        key: String,
        defaultValue: Long,
    ): Preference<Long> =
        createPrimitivePreference(
            key = key,
            defaultValue = defaultValue,
            cast = { it as? Long },
            encode = { it },
        )

    override fun getInt(
        key: String,
        defaultValue: Int,
    ): Preference<Int> =
        createPrimitivePreference(
            key = key,
            defaultValue = defaultValue,
            cast = { it as? Int },
            encode = { it },
        )

    override fun getFloat(
        key: String,
        defaultValue: Float,
    ): Preference<Float> =
        createPrimitivePreference(
            key = key,
            defaultValue = defaultValue,
            cast = { it as? Float },
            encode = { it },
        )

    override fun getBoolean(
        key: String,
        defaultValue: Boolean,
    ): Preference<Boolean> =
        createPrimitivePreference(
            key = key,
            defaultValue = defaultValue,
            cast = { it as? Boolean },
            encode = { it },
        )

    override fun getStringSet(
        key: String,
        defaultValue: Set<String>,
    ): Preference<Set<String>> =
        createPrimitivePreference(
            key = key,
            defaultValue = defaultValue.toSet(),
            cast = { raw ->
                if (raw is Set<*> && raw.all { it is String }) {
                    raw.mapTo(linkedSetOf()) { it as String }
                } else {
                    null
                }
            },
            encode = { it.toSet() },
        )

    override fun <T> getObject(
        key: String,
        defaultValue: T,
        serializer: (T) -> String,
        deserializer: (String) -> T,
    ): Preference<T> =
        InMemoryPreference(
            state = state,
            key = key,
            defaultValue = defaultValue,
            decode = { raw ->
                val serialized = raw as? String ?: return@InMemoryPreference ReadResult.TypeMismatch
                try {
                    ReadResult.Value(deserializer(serialized))
                } catch (_: Exception) {
                    ReadResult.Value(defaultValue)
                }
            },
            encode = serializer,
        )

    override fun getAll(): Map<String, *> = state.value

    private fun <T> createPrimitivePreference(
        key: String,
        defaultValue: T,
        cast: (Any?) -> T?,
        encode: (T) -> Any?,
    ): Preference<T> =
        InMemoryPreference(
            state = state,
            key = key,
            defaultValue = defaultValue,
            decode = { raw ->
                val value = cast(raw)
                if (value != null) ReadResult.Value(value) else ReadResult.TypeMismatch
            },
            encode = encode,
        )

    private sealed interface ReadResult<out T> {
        data class Value<T>(
            val value: T,
        ) : ReadResult<T>

        data object TypeMismatch : ReadResult<Nothing>
    }

    private class InMemoryPreference<T>(
        private val state: MutableStateFlow<Map<String, Any?>>,
        private val key: String,
        private val defaultValue: T,
        private val decode: (Any?) -> ReadResult<T>,
        private val encode: (T) -> Any?,
    ) : Preference<T> {
        override fun key(): String = key

        override fun get(): T {
            val map = state.value
            if (!map.containsKey(key)) return defaultValue
            return when (val result = decode(map[key])) {
                is ReadResult.Value -> result.value
                ReadResult.TypeMismatch -> {
                    delete()
                    defaultValue
                }
            }
        }

        override fun set(value: T) {
            val encoded = encode(value)
            state.update { it + (key to encoded) }
        }

        override fun isSet(): Boolean = state.value.containsKey(key)

        override fun delete() {
            state.update { it - key }
        }

        override fun defaultValue(): T = defaultValue

        override fun changes(): Flow<T> =
            state
                .map { map ->
                    if (!map.containsKey(key)) {
                        defaultValue
                    } else {
                        when (val result = decode(map[key])) {
                            is ReadResult.Value -> result.value
                            ReadResult.TypeMismatch -> defaultValue
                        }
                    }
                }.distinctUntilChanged()

        override fun stateIn(scope: CoroutineScope): StateFlow<T> = changes().stateIn(scope, SharingStarted.Eagerly, get())
    }
}
