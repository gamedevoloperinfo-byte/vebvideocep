package org.json

class JSONObject {
    private val values = linkedMapOf<String, Any?>()
    constructor()
    constructor(source: String) {
        // Compile/test stub only. The local contract tests do not depend on parsing.
        if (source.isBlank()) throw IllegalArgumentException("empty JSON")
    }
    fun put(name: String, value: Any?): JSONObject = apply { values[name] = value }
    fun optString(name: String): String = values[name]?.toString().orEmpty()
    fun optInt(name: String, fallback: Int = 0): Int = (values[name] as? Number)?.toInt() ?: fallback
    fun optLong(name: String, fallback: Long = 0L): Long = (values[name] as? Number)?.toLong() ?: fallback
    override fun toString(): String = values.toString()
}
