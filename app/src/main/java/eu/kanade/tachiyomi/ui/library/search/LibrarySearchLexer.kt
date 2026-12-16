package eu.kanade.tachiyomi.ui.library.search

object LibrarySearchLexer {
    // Named matcher groups require Android 8. Keep field, operator and value positional.
    private val tokenPattern =
        Regex(
            """\(|\)|-(?![\s,])|\|\||&&|""" +
                """(?:([a-zA-Z_][a-zA-Z0-9_]*)(>=|<=|>|<|=|:))?""" +
                """(?:"([^"]*)"|'([^']*)'|([^\s,()]+))""",
        )

    sealed interface Token {
        data object LParen : Token

        data object RParen : Token

        data object And : Token

        data object Or : Token

        data object Not : Token

        data class CompField(
            val field: String,
            val comparator: String,
            val value: String,
        ) : Token

        data class Field(
            val field: String,
            val value: String,
        ) : Token

        data class General(
            val value: String,
        ) : Token
    }

    fun tokenize(input: String): List<Token> =
        tokenPattern.findAll(input).map { token ->
            when (token.value) {
                "(" -> Token.LParen
                ")" -> Token.RParen
                "&&" -> Token.And
                "||" -> Token.Or
                "-" -> Token.Not
                else -> {
                    val groups = token.groups
                    val field = groups[1]?.value
                    val operator = groups[2]?.value
                    val value = groups[3]?.value ?: groups[4]?.value ?: groups[5]!!.value
                    when {
                        field == null || operator == null -> Token.General(value)
                        operator == ":" -> Token.Field(field, value)
                        else -> Token.CompField(field, operator, value)
                    }
                }
            }
        }.toList()
}
