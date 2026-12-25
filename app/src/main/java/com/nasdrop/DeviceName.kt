package com.nasdrop

import android.content.Context
import android.os.Build
import android.provider.Settings as AndroidSettings
import java.util.Locale

/**
 * 为内嵌 Tailscale 节点生成带 `nasdrop-` 前缀的真实设备名（符合 RFC 1123 DNS 标签规范）。
 *
 * 优先使用用户在系统设置里自定义的设备名（Settings.Global.DEVICE_NAME），
 * 若拿不到或清洗后为空（例如纯中文名），自动回退到厂商 + 型号（如 `nasdrop-honor-pad`）。
 */
object DeviceName {
	const val LEGACY_DEFAULT_HOSTNAME = "nasdrop-android"
	private const val PREFIX = "nasdrop-"
	private const val MAX_LEN = 63

	fun defaultHostname(context: Context? = null): String {
		val systemName = context?.let { ctx ->
			runCatching {
				AndroidSettings.Global.getString(ctx.contentResolver, AndroidSettings.Global.DEVICE_NAME)
			}.getOrNull()
		}.orEmpty()

		val systemSlug = sanitizeSlug(systemName)
		if (systemSlug.isNotEmpty()) {
			return withPrefix(systemSlug)
		}

		val modelSlug = sanitizeSlug(buildManufacturerModel())
		if (modelSlug.isNotEmpty()) {
			return withPrefix(modelSlug)
		}

		return LEGACY_DEFAULT_HOSTNAME
	}

	private fun buildManufacturerModel(): String {
		val manufacturer = Build.MANUFACTURER.orEmpty().trim()
		val model = Build.MODEL.orEmpty().trim()
		return when {
			manufacturer.isEmpty() -> model
			model.isEmpty() -> manufacturer
			model.startsWith(manufacturer, ignoreCase = true) -> model
			else -> "$manufacturer-$model"
		}
	}

	private fun withPrefix(slug: String): String {
		val stripped = slug.removePrefix(PREFIX).trim('-')
		val combined = if (stripped.isEmpty()) LEGACY_DEFAULT_HOSTNAME else "$PREFIX$stripped"
		return combined.take(MAX_LEN).trimEnd('-').ifEmpty { LEGACY_DEFAULT_HOSTNAME }
	}

	private fun sanitizeSlug(raw: String): String {
		val lower = raw.trim().lowercase(Locale.US)
		if (lower.isEmpty()) return ""
		val sb = StringBuilder(lower.length)
		var lastDash = false
		for (ch in lower) {
			when {
				ch in 'a'..'z' || ch in '0'..'9' -> {
					sb.append(ch)
					lastDash = false
				}
				ch == '-' || ch == '_' || ch == ' ' || ch == '.' -> {
					if (sb.isNotEmpty() && !lastDash) {
						sb.append('-')
						lastDash = true
					}
				}
			}
		}
		return sb.toString().trim('-')
	}
}
