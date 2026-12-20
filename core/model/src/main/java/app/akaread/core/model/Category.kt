package app.akaread.core.model

data class Category(
    val id: Int,
    val name: String,
    val order: Int = 0,
    val flags: Int = 0,
    val seriesOrder: List<Long> = emptyList(),
)
