package app.akaread.data.database

import app.akaread.core.database.AkaReadDatabase
import java.util.concurrent.Callable

inline fun AkaReadDatabase.inTransaction(crossinline block: () -> Unit) {
    runInTransaction { block() }
}

inline fun <T> AkaReadDatabase.inTransactionReturn(crossinline block: () -> T): T =
    runInTransaction(Callable { block() })
