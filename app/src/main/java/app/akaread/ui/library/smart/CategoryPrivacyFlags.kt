package app.akaread.ui.library.smart

import app.akaread.data.database.DatabaseHelper
import app.akaread.data.database.models.Category
import app.akaread.data.database.models.Manga

object CategoryPrivacyFlags {
    const val INCOGNITO_MASK: Int = 1 shl 16
    const val BIOMETRIC_LOCK_MASK: Int = 1 shl 17

    fun isIncognito(flags: Int): Boolean = (flags and INCOGNITO_MASK) != 0

    fun isBiometricLocked(flags: Int): Boolean = (flags and BIOMETRIC_LOCK_MASK) != 0

    fun withIncognito(
        flags: Int,
        enabled: Boolean,
    ): Int = if (enabled) flags or INCOGNITO_MASK else flags and INCOGNITO_MASK.inv()

    fun withBiometricLocked(
        flags: Int,
        enabled: Boolean,
    ): Int = if (enabled) flags or BIOMETRIC_LOCK_MASK else flags and BIOMETRIC_LOCK_MASK.inv()

    fun shouldSuppressHistory(
        globalOrSourceIncognito: Boolean,
        seriesCategories: Collection<Category>,
    ): Boolean = globalOrSourceIncognito || seriesCategories.any { it.isIncognito }

    fun shouldSuppressHistory(
        globalOrSourceIncognito: Boolean,
        isInIncognitoCategory: Boolean,
    ): Boolean = globalOrSourceIncognito || isInIncognitoCategory

    fun requiresBiometricUnlock(
        category: Category,
        unlockedCategoryIds: Set<Int>,
    ): Boolean {
        if (!category.isBiometricLocked) return false
        val id = category.id ?: return true
        return id !in unlockedCategoryIds
    }

    fun isExcludedFromShelves(category: Category): Boolean = category.isHidden || category.isBiometricLocked

    fun excludedCategoryIds(categories: Collection<Category>): Set<Int> =
        categories.filter(::isExcludedFromShelves).mapNotNull { it.id }.toSet()

    fun isSeriesInIncognitoCategory(
        db: DatabaseHelper,
        manga: Manga?,
    ): Boolean {
        if (manga == null || !manga.favorite || manga.id == null) return false
        return db.getCategoriesForManga(manga).executeAsBlocking().any { it.isIncognito }
    }
}

val Category.isIncognito: Boolean
    get() = CategoryPrivacyFlags.isIncognito(flags)

val Category.isBiometricLocked: Boolean
    get() = CategoryPrivacyFlags.isBiometricLocked(flags)

fun Category.setIncognito(enabled: Boolean) {
    flags = CategoryPrivacyFlags.withIncognito(flags, enabled)
}

fun Category.setBiometricLocked(enabled: Boolean) {
    flags = CategoryPrivacyFlags.withBiometricLocked(flags, enabled)
}
