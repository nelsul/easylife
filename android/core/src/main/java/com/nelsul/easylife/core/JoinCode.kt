package com.nelsul.easylife.core

import java.net.URI

/**
 * The code in a house's link: `easylife://join/<code>` (what the link's page opens) or
 * `https://easylife.nelsul.com/join/<code>` (the link itself). Null for anything else (iOS `joinCode(from:)`).
 */
fun joinCode(url: String): String? {
	val uri = runCatching { URI(url) }.getOrNull() ?: return null
	val path = (uri.rawPath ?: "").split("/").filter { it.isNotEmpty() }
	val parts = if (uri.scheme == "easylife") listOfNotNull(uri.host) + path else path
	if (parts.size != 2 || parts[0] != "join") return null
	val code = parts[1].lowercase()
	if (code.length !in 6..32 || !code.all { it in 'a'..'z' || it in '0'..'9' }) return null
	return code
}

/**
 * Where an `easylife://open/<place>` link (from a widget or the Live Activity) asks to go: "list",
 * "stock" or "home". Null for other links.
 */
fun openTarget(url: String): String? {
	val uri = runCatching { URI(url) }.getOrNull() ?: return null
	if (uri.scheme != "easylife" || uri.host != "open") return null
	return when ((uri.rawPath ?: "").trim('/').substringAfterLast('/')) {
		"list" -> "list"
		"stock" -> "stock"
		else -> "home"
	}
}
