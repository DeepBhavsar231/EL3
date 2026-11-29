package com.bitchat.android.mesh

/** Optional human-readable envelope inside the existing signed public MESSAGE payload. */
object EmergencySosCodec {
    data class Request(val id: String, val category: String, val createdAt: Long, val description: String)
    private val categories = setOf("MEDICAL", "TRAPPED", "FLOOD", "FIRE", "EVACUATION", "OTHER")
    private val identifier = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    fun encode(request: Request): String {
        require(identifier.matches(request.id) && request.category in categories && request.createdAt > 0)
        require(request.description.length <= 280 && request.description.none { it.isISOControl() })
        return listOf(EmergencyPolicy.SOS_TEXT, "RelayAid SOS/1", "Request: ${request.id}",
            "Category: ${request.category}", "Created: ${request.createdAt}", "Details: ${request.description}").joinToString("\n")
    }
    fun decode(text: String): Request? {
        if (text.length > 700) return null
        val parts = text.split('\n')
        if (parts.size != 6 || parts[0] != EmergencyPolicy.SOS_TEXT || parts[1] != "RelayAid SOS/1") return null
        if (!parts[2].startsWith("Request: ") || !parts[3].startsWith("Category: ") ||
            !parts[4].startsWith("Created: ") || !parts[5].startsWith("Details: ")) return null
        val request = Request(parts[2].removePrefix("Request: "), parts[3].removePrefix("Category: "),
            parts[4].removePrefix("Created: ").toLongOrNull() ?: return null, parts[5].removePrefix("Details: "))
        return request.takeIf { identifier.matches(it.id) && it.category in categories && it.createdAt > 0 &&
            it.description.length <= 280 && it.description.none(Char::isISOControl) }
    }
}
