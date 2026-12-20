package app.akaread.data.database

import app.akaread.core.database.AkaReadDatabase

interface DbProvider {
    val roomDb: AkaReadDatabase
}
