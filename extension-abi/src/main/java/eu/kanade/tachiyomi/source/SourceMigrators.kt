package eu.kanade.tachiyomi.source

interface SourceMigrators {
    operator fun invoke(): List<SourceMigrator>
}
