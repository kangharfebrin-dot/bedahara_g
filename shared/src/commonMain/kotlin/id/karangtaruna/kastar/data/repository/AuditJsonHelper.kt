package id.karangtaruna.kastar.data.repository

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

fun auditJson(vararg pairs: Pair<String, Any?>): String {
    val map = linkedMapOf<String, JsonPrimitive>()
    for ((k, v) in pairs) {
        map[k] = when (v) {
            null -> JsonPrimitive(null as String?)
            is Number -> JsonPrimitive(v)
            is Boolean -> JsonPrimitive(v)
            else -> JsonPrimitive(v.toString())
        }
    }
    return JsonObject(map).toString()
}
