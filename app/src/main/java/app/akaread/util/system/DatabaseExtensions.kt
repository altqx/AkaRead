package app.akaread.util.system

import app.akaread.data.database.DbOperation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

suspend fun <T> DbOperation<T>.executeOnIO(): T = withContext(Dispatchers.IO) { executeAsBlocking() }
