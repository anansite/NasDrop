package com.nasdrop

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.net.NetworkInterface
import java.util.Collections

/**
 * 把本机网卡清单和默认路由推给 Go 侧，并在网络变化或回前台时主动唤醒 tsnet 的 netmon。
 *
 * 为什么需要这个：
 * 1. Android SDK 30 起禁止 app UID 使用 NETLINK_ROUTE 和 /proc/net，Go 标准库的
 *    net.Interfaces() 必然失败，tsnet 会报 "route ip+net: netlinkrib: permission denied"。
 * 2. Android 上 tailscale netmon 默认每 10 分钟才轮询一次，切 Wi-Fi / 5G 或锁屏唤醒后
 *    如果只更新缓存而不调用 InjectEvent()，magicsock 会继续往旧接口发包直到超时。
 */
internal object IfaceReporter {

	private const val TAG = "IfaceReporter"

	@Volatile
	private var registered = false

	@Volatile
	private var lastSignature: String = ""

	/** 注册一次网络变化监听，并立刻推一份当前快照（启动前不触发 InjectEvent） */
	fun register(context: Context) {
		val cm = context.getSystemService(ConnectivityManager::class.java)
		syncState(cm?.getLinkProperties(cm.activeNetwork), notify = false)
		if (registered) return
		registered = true
		runCatching {
			if (cm == null) return
			cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
				override fun onAvailable(network: Network) {
					syncState(cm.getLinkProperties(network), notify = true)
				}

				override fun onLost(network: Network) {
					syncState(cm.getLinkProperties(cm.activeNetwork), notify = true)
				}

				override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
					// 仅当网卡列表或默认路由实际变化时才通知，避免 Wi-Fi 信号强度抖动频繁唤醒
					syncState(cm.getLinkProperties(network), notify = true, onlyIfChanged = true)
				}

				override fun onLinkPropertiesChanged(network: Network, lp: LinkProperties) {
					syncState(lp, notify = true)
				}
			})
			Log.i(TAG, "已注册网络变化监听")
		}.onFailure { Log.w(TAG, "注册网络监听失败", it) }
	}

	/** App 从后台回到前台时调用：刷新快照并强制唤醒 netmon + 清理半开连接 */
	fun notifyForeground(context: Context) {
		val cm = context.getSystemService(ConnectivityManager::class.java)
		syncState(cm?.getLinkProperties(cm.activeNetwork), notify = true, onlyIfChanged = false)
	}

	/**
	 * 严格按顺序执行：
	 * 1. 更新网卡列表 (SetInterfaces)
	 * 2. 更新默认路由 (SetDefaultRoute)
	 * 3. 若需要则通知 Go 唤醒 netmon 并清理空闲连接 (NotifyNetworkChange)
	 */
	@Synchronized
	private fun syncState(lp: LinkProperties?, notify: Boolean, onlyIfChanged: Boolean = false) {
		val json = runCatching { snapshot() }.getOrElse {
			Log.w(TAG, "读取网卡清单失败", it)
			return
		}
		val ifName = lp?.interfaceName.orEmpty()
		val gw = lp?.routes?.firstOrNull { it.isDefaultRoute }?.gateway?.hostAddress.orEmpty()
		val signature = "$ifName|$gw|$json"
		if (onlyIfChanged && signature == lastSignature) {
			return
		}
		lastSignature = signature

		runCatching { TsBridge.setInterfaces(json) }
			.onFailure { Log.w(TAG, "推送网卡清单失败", it) }
		if (ifName.isNotEmpty() || gw.isNotEmpty()) {
			runCatching { TsBridge.setDefaultRoute(ifName, gw) }
				.onFailure { Log.w(TAG, "推送默认路由失败", it) }
		}
		if (notify && TsBridge.port > 0) {
			TsBridge.notifyNetworkChange()
		}
	}

	/** 重新读取并推送。网络切换后调用，Go 侧下次取值就是新的。 */
	fun push() {
		syncState(lp = null, notify = false)
	}

	private fun snapshot(): String {
		val arr = JSONArray()
		// 用 Collections.list 转成 List，避免依赖 Kotlin 对 Enumeration 的扩展
		for (ni in Collections.list(NetworkInterface.getNetworkInterfaces())) {
			val addrs = JSONArray()
			for (ia in ni.interfaceAddresses) {
				val host = ia.address?.hostAddress ?: continue
				// IPv6 的 hostAddress 会带 %wlan0 这样的 scope，Go 的 ParseCIDR 不认
				val ip = host.substringBefore('%')
				addrs.put("$ip/${ia.networkPrefixLength}")
			}

			val flags = JSONArray()
			if (ni.isUp) flags.put("up")
			if (ni.isLoopback) flags.put("loopback")
			if (ni.isPointToPoint) flags.put("pointtopoint")
			if (ni.supportsMulticast()) flags.put("multicast")

			arr.put(
				JSONObject()
					.put("name", ni.name)
					.put("index", ni.index)
					.put("mtu", runCatching { ni.mtu }.getOrDefault(1500))
					.put("flags", flags)
					.put("addrs", addrs)
			)
		}
		return arr.toString()
	}
}
