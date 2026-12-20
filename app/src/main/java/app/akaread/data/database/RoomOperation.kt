package app.akaread.data.database

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DbOperation<T>(
    private val block: () -> T,
) {
    fun executeAsBlocking(): T = block()

    suspend fun executeOnIO(): T = withContext(Dispatchers.IO) { block() }
}

data class DbPutResult(
    val insertedId: Long? = null,
    val numberOfRowsUpdated: Int? = null,
) {
    fun insertedId(): Long? = insertedId

    fun wasInserted(): Boolean = insertedId != null

    fun wasUpdated(): Boolean = numberOfRowsUpdated != null && numberOfRowsUpdated > 0
}

data class DbPutResults<T>(
    private val results: Map<T, DbPutResult>,
) {
    fun results(): Map<T, DbPutResult> = results
}

data class DbDeleteResult(
    val numberOfRowsDeleted: Int,
) {
    fun numberOfRowsDeleted(): Int = numberOfRowsDeleted
}
