package com.nasdrop.ui

import android.widget.Toast
import android.util.Log
import android.content.ClipboardManager
import android.content.ClipData
import android.content.Intent
import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nasdrop.BrowserViewModel
import com.nasdrop.ConnectionMode
import com.nasdrop.DeviceName
import com.nasdrop.NasSystemInfo
import com.nasdrop.Settings
import com.nasdrop.app
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
	vm: BrowserViewModel,
	onBack: () -> Unit,
	isInsideTab: Boolean = false,
) {
	val context = LocalContext.current
	val scope = rememberCoroutineScope()
	val app = context.app
	val colors = MaterialTheme.colorScheme
	val routeInfo by vm.routeInfo.collectAsState()

	var loaded by remember { mutableStateOf(false) }
	var baseUrl by remember { mutableStateOf(Settings().baseUrl) }
	var navUrl by remember { mutableStateOf(Settings().navUrl) }
	var user by remember { mutableStateOf(Settings().user) }
	var password by remember { mutableStateOf(Settings().password) }
	var passwordVisible by remember { mutableStateOf(false) }
	var connMode by remember { mutableStateOf(Settings().connectionMode) }
	val useTs = connMode != ConnectionMode.Direct
	var hostname by remember { mutableStateOf(DeviceName.defaultHostname(context)) }
	var authKey by remember { mutableStateOf("") }
	var trustAll by remember { mutableStateOf(Settings().trustAllCerts) }
	var currentPalette by remember { mutableStateOf(Settings().themePalette) }
	var webdavExpanded by remember { mutableStateOf(false) }
	var navExpanded by remember { mutableStateOf(false) }
	var networkExpanded by remember { mutableStateOf(false) }
	var preferenceExpanded by remember { mutableStateOf(false) }
	var aboutExpanded by remember { mutableStateOf(false) }

	var testing by remember { mutableStateOf(false) }
	var checkingUpdate by remember { mutableStateOf(false) }
	var cacheSizeStr by remember { mutableStateOf("计算中...") }
	var saving by remember { mutableStateOf(false) }
	var clearingCache by remember { mutableStateOf(false) }
	var saveError by remember { mutableStateOf<String?>(null) }

	BackHandler(enabled = saving || (!isInsideTab)) {
		if (!saving) onBack()
	}

	fun calculateCacheSize() {
		scope.launch {
			val size = withContext(Dispatchers.IO) {
				listOf("image_cache", "local_thumbs", "video_cache", "audio_cache").sumOf { dir ->
					context.cacheDir.resolve(dir).walkTopDown().filter { it.isFile }.sumOf { it.length() }
				}
			}
			val mb = size / (1024.0 * 1024.0)
			cacheSizeStr = if (mb >= 1.0) String.format("%.1f MB", mb) else String.format("%.0f KB", size / 1024.0)
		}
	}

	LaunchedEffect(Unit) {
		val s = withContext(Dispatchers.IO) { app.prefs.current() }
		baseUrl = s.baseUrl
		navUrl = s.navUrl
		user = s.user
		password = s.password
		connMode = s.connectionMode
		hostname = s.hostname
		authKey = s.authKey
		trustAll = s.trustAllCerts
		currentPalette = s.themePalette
		loaded = true
		calculateCacheSize()
		vm.refreshSystemInfo()
	}

	fun save(s: Settings) {
		if (saving) return
		saving = true
		saveError = null
		scope.launch {
			try {
				withContext(Dispatchers.IO) {
					app.prefs.save(s.copy(lastDir = app.prefs.current().lastDir))
				}
				Toast.makeText(context, "配置已保存并生效", Toast.LENGTH_SHORT).show()
				vm.refreshSystemInfo()
				if (!isInsideTab) onBack()
			} catch (e: CancellationException) {
				throw e
			} catch (e: Exception) {
				saveError = e.message ?: "保存失败，请重试"
				Log.e("SettingsScreen", "配置保存失败", e)
			} finally {
				saving = false
			}
		}
	}

	val content = @Composable {
		Column(
			modifier = Modifier
				.fillMaxSize()
				.verticalScroll(rememberScrollState())
				.padding(horizontal = 16.dp, vertical = 10.dp)
				.padding(bottom = if (isInsideTab) 96.dp else 24.dp),
			verticalArrangement = Arrangement.spacedBy(14.dp),
		) {
			// ==================== 分组 1: NAS 硬件与系统监控看板 ====================
			Card(
				shape = RoundedCornerShape(18.dp),
				colors = CardDefaults.cardColors(containerColor = colors.surface),
				elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
				modifier = Modifier.fillMaxWidth(),
			) {
				Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
					// 标题行
					Row(
						modifier = Modifier.fillMaxWidth(),
						verticalAlignment = Alignment.CenterVertically,
						horizontalArrangement = Arrangement.SpaceBetween,
					) {
						Row(
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(8.dp),
						) {
							Box(
								modifier = Modifier
									.size(32.dp)
									.clip(RoundedCornerShape(8.dp))
									.background(colors.primary.copy(alpha = 0.12f)),
								contentAlignment = Alignment.Center,
							) {
								Icon(
									imageVector = Icons.Rounded.Dns,
									contentDescription = null,
									tint = colors.primary,
									modifier = Modifier.size(18.dp),
								)
							}
							Column {
								Text(
									text = "NAS 硬件与系统看板",
									fontSize = 14.sp,
									fontWeight = FontWeight.Bold,
									color = colors.onSurface,
								)
								Text(
									text = if (vm.systemInfo != null) "已连接 · 实时动态更新" else "正在获取系统资源指标…",
									fontSize = 11.sp,
									color = colors.onSurfaceVariant,
								)
							}
						}

						Surface(
							shape = RoundedCornerShape(8.dp),
							color = if (vm.systemInfo != null) Color(0xFF10B981).copy(alpha = 0.15f) else colors.surfaceVariant.copy(alpha = 0.5f),
							modifier = Modifier.clickable { vm.refreshSystemInfo() },
						) {
							Row(
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(4.dp),
								modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
							) {
								Box(
									modifier = Modifier
										.size(6.dp)
										.clip(CircleShape)
										.background(if (vm.systemInfo != null) Color(0xFF10B981) else colors.onSurfaceVariant),
								)
								Text(
									text = if (vm.systemInfo != null) "在线" else "探测中",
									fontSize = 10.5.sp,
									fontWeight = FontWeight.SemiBold,
									color = if (vm.systemInfo != null) Color(0xFF059669) else colors.onSurfaceVariant,
								)
							}
						}
					}

					val info = vm.systemInfo
					if (info != null) {
						// 主机设备与系统摘要
						Surface(
							shape = RoundedCornerShape(10.dp),
							color = colors.surfaceVariant.copy(alpha = 0.35f),
							modifier = Modifier.fillMaxWidth(),
						) {
							Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
								Row(
									modifier = Modifier.fillMaxWidth(),
									horizontalArrangement = Arrangement.SpaceBetween,
								) {
									Text("主机: ${info.hostname.ifBlank { "iStoreOS" }}", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
									Text("${info.os} (${info.arch})", fontSize = 11.sp, color = colors.onSurfaceVariant)
								}
								Row(
									modifier = Modifier.fillMaxWidth(),
									horizontalArrangement = Arrangement.SpaceBetween,
								) {
									Text("持续运行: ${info.formattedUptime()}", fontSize = 11.sp, color = colors.onSurfaceVariant)
									Text("服务: ${info.service} v${info.version.ifBlank { "1.0.0" }}", fontSize = 11.sp, color = colors.outline)
								}
							}
						}

						// 存储空间进度条
						val disk = info.disk
						val diskPct = (disk.percent / 100.0).toFloat().coerceIn(0f, 1f)
						Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
							Row(
								modifier = Modifier.fillMaxWidth(),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.SpaceBetween,
							) {
								Text("存储空间池", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
								Text(
									String.format("%.1f%%", disk.percent),
									fontSize = 12.5.sp,
									fontWeight = FontWeight.Bold,
									color = if (disk.percent > 90.0) colors.error else colors.primary,
								)
							}
							CleanProgressBar(
								progress = diskPct,
								modifier = Modifier
									.fillMaxWidth()
									.height(6.dp)
									.clip(RoundedCornerShape(3.dp)),
								color = if (disk.percent > 90.0) colors.error else colors.primary,
								trackColor = colors.outlineVariant.copy(alpha = 0.3f),
							)
							Row(
								modifier = Modifier.fillMaxWidth(),
								horizontalArrangement = Arrangement.SpaceBetween,
							) {
								Text("已用 ${NasSystemInfo.formatBytes(disk.used)} / ${NasSystemInfo.formatBytes(disk.total)}", fontSize = 10.5.sp, color = colors.onSurfaceVariant)
								Text("剩余 ${NasSystemInfo.formatBytes(disk.free)} 可用", fontSize = 10.5.sp, fontWeight = FontWeight.Medium, color = colors.primary)
							}
						}

						// CPU 与内存双行指标
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.spacedBy(10.dp),
						) {
							// CPU
							Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
								Row(
									modifier = Modifier.fillMaxWidth(),
									horizontalArrangement = Arrangement.SpaceBetween,
								) {
									Text("CPU 负载", fontSize = 11.sp, color = colors.onSurfaceVariant)
									Text(String.format("%.1f%%", info.cpuPercent), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = colors.primary)
								}
								CleanProgressBar(
									progress = (info.cpuPercent / 100.0).toFloat().coerceIn(0f, 1f),
									modifier = Modifier
										.fillMaxWidth()
										.height(4.dp)
										.clip(RoundedCornerShape(2.dp)),
									color = colors.primary,
									trackColor = colors.outlineVariant.copy(alpha = 0.3f),
								)
								Text("${info.cpuCores} 核 · 负载 ${info.loadAvg.firstOrNull()?.let { String.format("%.2f", it) } ?: "--"}", fontSize = 10.sp, color = colors.outline)
							}

							// RAM
							Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
								Row(
									modifier = Modifier.fillMaxWidth(),
									horizontalArrangement = Arrangement.SpaceBetween,
								) {
									Text("运行内存 RAM", fontSize = 11.sp, color = colors.onSurfaceVariant)
									Text(String.format("%.1f%%", info.memory.percent), fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = colors.primary)
								}
								CleanProgressBar(
									progress = (info.memory.percent / 100.0).toFloat().coerceIn(0f, 1f),
									modifier = Modifier
										.fillMaxWidth()
										.height(4.dp)
										.clip(RoundedCornerShape(2.dp)),
									color = colors.primary,
									trackColor = colors.outlineVariant.copy(alpha = 0.3f),
								)
								Text("${NasSystemInfo.formatBytes(info.memory.used)} / ${NasSystemInfo.formatBytes(info.memory.total)}", fontSize = 10.sp, color = colors.outline)
							}
						}
					} else {
						Surface(
							shape = RoundedCornerShape(10.dp),
							color = colors.surfaceVariant.copy(alpha = 0.3f),
							modifier = Modifier.fillMaxWidth(),
						) {
							Row(
								modifier = Modifier.padding(12.dp),
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.SpaceBetween,
							) {
								Column(modifier = Modifier.weight(1f)) {
									Text("点击探测实时拉取 NAS 宿主机指标", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
									Text("支持 CPU、内存、存储空间池与运行时间监控", fontSize = 10.5.sp, color = colors.onSurfaceVariant)
								}
								TextButton(onClick = { vm.refreshSystemInfo() }) {
									Text("立即探测", fontSize = 12.sp, fontWeight = FontWeight.Bold)
								}
							}
						}
					}
				}
			}

			// ==================== 配置项分类条目（统一卡片分组，点击条目平滑展开配置） ====================
			Text(
				text = "系统与服务配置项",
				fontSize = 12.5.sp,
				fontWeight = FontWeight.SemiBold,
				color = colors.onSurfaceVariant,
				modifier = Modifier.padding(start = 4.dp, top = 2.dp),
			)

			Card(
				shape = RoundedCornerShape(16.dp),
				colors = CardDefaults.cardColors(containerColor = colors.surface),
				elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
				modifier = Modifier.fillMaxWidth(),
			) {
				Column(modifier = Modifier.fillMaxWidth()) {
					// 条目 1: WebDAV 服务接入配置
					SettingsEntryCard(
				title = "WebDAV 服务接入配置",
				summary = if (baseUrl.isNotBlank()) "$baseUrl · $user" else "点击展开配置接入地址与账户凭据",
				icon = Icons.Rounded.Cloud,
				iconTint = colors.primary,
				isExpanded = webdavExpanded,
				onToggle = { webdavExpanded = !webdavExpanded },
				trailingBadge = {
					Surface(
						shape = RoundedCornerShape(6.dp),
						color = if (baseUrl.isNotBlank() && user.isNotBlank()) Color(0xFF10B981).copy(alpha = 0.12f) else colors.surfaceVariant,
					) {
						Text(
							text = if (baseUrl.isNotBlank() && user.isNotBlank()) "已配置" else "待设置",
							fontSize = 10.5.sp,
							fontWeight = FontWeight.SemiBold,
							color = if (baseUrl.isNotBlank() && user.isNotBlank()) Color(0xFF059669) else colors.onSurfaceVariant,
							modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
						)
					}
				},
			) {
				Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
					// 服务地址
					OutlinedTextField(
						value = baseUrl,
						enabled = !saving,
						onValueChange = { baseUrl = it },
						label = { Text("WebDAV 服务接入地址", fontSize = 12.sp) },
						placeholder = { Text(Settings().baseUrl) },
						singleLine = true,
						shape = RoundedCornerShape(12.dp),
						colors = OutlinedTextFieldDefaults.colors(
							focusedBorderColor = colors.primary,
							unfocusedBorderColor = colors.outlineVariant,
							focusedContainerColor = colors.surface,
							unfocusedContainerColor = colors.background,
						),
						modifier = Modifier.fillMaxWidth(),
					)

					// 账号与密码同行并列
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(10.dp),
					) {
						OutlinedTextField(
							value = user,
							enabled = !saving,
							onValueChange = { user = it },
							label = { Text("账号", fontSize = 12.sp) },
							singleLine = true,
							shape = RoundedCornerShape(12.dp),
							colors = OutlinedTextFieldDefaults.colors(
								focusedBorderColor = colors.primary,
								unfocusedBorderColor = colors.outlineVariant,
								focusedContainerColor = colors.surface,
								unfocusedContainerColor = colors.background,
							),
							modifier = Modifier.weight(1f),
						)

						OutlinedTextField(
							value = password,
							enabled = !saving,
							onValueChange = { password = it },
							label = { Text("访问密码", fontSize = 12.sp) },
							singleLine = true,
							visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
							trailingIcon = {
								IconButton(onClick = { passwordVisible = !passwordVisible }) {
									Icon(
										imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
										contentDescription = "显隐",
										tint = colors.onSurfaceVariant,
										modifier = Modifier.size(20.dp),
									)
								}
							},
							shape = RoundedCornerShape(12.dp),
							colors = OutlinedTextFieldDefaults.colors(
								focusedBorderColor = colors.primary,
								unfocusedBorderColor = colors.outlineVariant,
								focusedContainerColor = colors.surface,
								unfocusedContainerColor = colors.background,
							),
							modifier = Modifier.weight(1f),
						)
					}

					saveError?.let { Text(it, color = colors.error, fontSize = 11.5.sp) }

					// 测试与保存并排紧凑按钮组
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(10.dp),
					) {
						OutlinedButton(
							onClick = {
								testing = true
								scope.launch {
									val result = withTimeoutOrNull(12_000) {
										withContext(Dispatchers.IO) {
											val effective = app.prefs.current()
											val dirty = effective.baseUrl != baseUrl || effective.user != user ||
												effective.password != password || effective.useTailscale != useTs ||
												effective.connectionMode != connMode || effective.hostname != hostname ||
												effective.authKey != authKey.trim() || effective.trustAllCerts != trustAll
											if (dirty) {
												"配置已修改，请先点「保存配置」再测试"
											} else {
												runCatching { app.repo.probeConnection(effective) }
													.fold(
														onSuccess = { "连接正常，WebDAV 服务响应成功" },
														onFailure = { "连接失败：${it.message ?: it.javaClass.simpleName}" },
													)
											}
										}
									} ?: "连接超时（12秒），请检查网络或服务地址"
									testing = false
									Toast.makeText(context, result, Toast.LENGTH_LONG).show()
								}
							},
							enabled = loaded && !testing && !saving,
							shape = RoundedCornerShape(12.dp),
							modifier = Modifier
								.weight(1f)
								.height(42.dp),
						) {
							if (testing) {
								CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = colors.primary)
								Spacer(modifier = Modifier.width(6.dp))
							}
							Text(if (testing) "测试中…" else "测试连通性", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
						}

						Button(
							onClick = {
								val s = Settings(
									baseUrl = baseUrl,
									navUrl = navUrl.trim(),
									user = user,
									password = password,
									useTailscale = useTs,
									connectionMode = connMode,
									hostname = hostname.ifBlank { DeviceName.defaultHostname(context) },
									authKey = authKey.trim(),
									trustAllCerts = trustAll,
									themePalette = currentPalette,
								)
								save(s)
							},
							enabled = loaded && !saving && !testing && baseUrl.isNotBlank() && user.isNotBlank(),
							colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
							shape = RoundedCornerShape(12.dp),
							modifier = Modifier
								.weight(1f)
								.height(42.dp),
						) {
							if (saving) {
								CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp, color = colors.onPrimary)
								Spacer(Modifier.width(6.dp))
							}
							Text(if (saving) "保存中…" else "保存配置", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = colors.onPrimary)
						}
					}
				}
			}

			HorizontalDivider(
				modifier = Modifier.padding(start = 58.dp),
				color = colors.outlineVariant.copy(alpha = 0.25f),
			)

			// 条目 2: NAS 聚合导航中心 (NAV)
			SettingsEntryCard(
				title = "NAS 聚合导航中心 (NAV)",
				summary = if (navUrl.isNotBlank()) navUrl else "https://nav.205002.xyz/ · 快捷工作台",
				icon = Icons.Rounded.Explore,
				iconTint = Color(0xFF6366F1),
				isExpanded = navExpanded,
				onToggle = { navExpanded = !navExpanded },
				trailingBadge = {
					Surface(
						shape = RoundedCornerShape(6.dp),
						color = Color(0xFF6366F1).copy(alpha = 0.12f),
						modifier = Modifier.clickable {
							try {
								val target = if (navUrl.isBlank()) "https://nav.205002.xyz/" else navUrl.trim()
								val intent = Intent(Intent.ACTION_VIEW, Uri.parse(target))
								context.startActivity(intent)
							} catch (e: Exception) {
								Toast.makeText(context, "无法打开浏览器: ${e.message}", Toast.LENGTH_SHORT).show()
							}
						},
					) {
						Row(
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(3.dp),
							modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp),
						) {
							Icon(
								imageVector = Icons.Rounded.OpenInBrowser,
								contentDescription = null,
								tint = Color(0xFF6366F1),
								modifier = Modifier.size(12.dp),
							)
							Text(
								text = "跳转",
								fontSize = 10.5.sp,
								fontWeight = FontWeight.Bold,
								color = Color(0xFF6366F1),
							)
						}
					}
				},
			) {
				Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
					OutlinedTextField(
						value = navUrl,
						enabled = !saving,
						onValueChange = { navUrl = it },
						label = { Text("导航服务网址 (NAV)", fontSize = 12.sp) },
						placeholder = { Text("https://nav.205002.xyz/") },
						singleLine = true,
						shape = RoundedCornerShape(12.dp),
						colors = OutlinedTextFieldDefaults.colors(
							focusedBorderColor = Color(0xFF6366F1),
							unfocusedBorderColor = colors.outlineVariant,
							focusedContainerColor = colors.surface,
							unfocusedContainerColor = colors.background,
						),
						trailingIcon = {
							IconButton(onClick = {
								val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
								val clip = ClipData.newPlainText("NAV URL", if (navUrl.isBlank()) "https://nav.205002.xyz/" else navUrl.trim())
								clipboard.setPrimaryClip(clip)
								Toast.makeText(context, "已复制导航网址", Toast.LENGTH_SHORT).show()
							}) {
								Icon(
									imageVector = Icons.Rounded.ContentCopy,
									contentDescription = "复制网址",
									tint = colors.onSurfaceVariant,
									modifier = Modifier.size(18.dp),
								)
							}
						},
						modifier = Modifier.fillMaxWidth(),
					)
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.End,
					) {
						TextButton(
							onClick = {
								try {
									val target = if (navUrl.isBlank()) "https://nav.205002.xyz/" else navUrl.trim()
									val intent = Intent(Intent.ACTION_VIEW, Uri.parse(target))
									context.startActivity(intent)
								} catch (e: Exception) {
									Toast.makeText(context, "无法打开浏览器: ${e.message}", Toast.LENGTH_SHORT).show()
								}
							}
						) {
							Icon(Icons.Rounded.OpenInBrowser, null, modifier = Modifier.size(15.dp), tint = Color(0xFF6366F1))
							Spacer(Modifier.width(4.dp))
							Text("在浏览器中打开", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF6366F1))
						}
					}
				}
			}

			// 条目 3: 传输模式与网络链路
			val isLan = routeInfo.isLan || routeInfo.isLanDirect
			val isDirect = routeInfo.isDirect && !routeInfo.isRelay
			val statusDotColor = when {
				isLan -> Color(0xFF2E7D32)
				isDirect -> Color(0xFF00796B)
				routeInfo.isRelay -> Color(0xFFE65100)
				else -> colors.onSurfaceVariant
			}
			val statusBgColor = when {
				isLan -> Color(0xFFE8F5E9)
				isDirect -> Color(0xFFE0F2F1)
				routeInfo.isRelay -> Color(0xFFFFF3E0)
				else -> colors.surfaceVariant.copy(alpha = 0.5f)
			}
			HorizontalDivider(
				modifier = Modifier.padding(start = 58.dp),
				color = colors.outlineVariant.copy(alpha = 0.25f),
			)

			val statusLabel = when {
				isLan -> "局域网直连"
				isDirect -> "极速直连 (P2P)"
				routeInfo.isRelay -> "远程中继"
				else -> "未连接"
			}

			SettingsEntryCard(
				title = "传输模式与网络链路",
				summary = "$statusLabel · ${if (connMode == ConnectionMode.Direct) "强制直连" else "智能自适应"}",
				icon = Icons.Rounded.Speed,
				iconTint = colors.primary,
				isExpanded = networkExpanded,
				onToggle = { networkExpanded = !networkExpanded },
				trailingBadge = {
					Box(
						modifier = Modifier
							.clip(RoundedCornerShape(6.dp))
							.background(statusBgColor)
							.clickable { vm.reloadSettings() }
							.padding(horizontal = 7.dp, vertical = 2.5.dp),
					) {
						Row(
							verticalAlignment = Alignment.CenterVertically,
							horizontalArrangement = Arrangement.spacedBy(4.dp),
						) {
							Box(
								modifier = Modifier
									.size(5.dp)
									.clip(CircleShape)
									.background(statusDotColor),
							)
							Text(
								text = statusLabel,
								fontSize = 10.5.sp,
								fontWeight = FontWeight.Medium,
								color = statusDotColor,
							)
						}
					}
				},
			) {
				Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
					// 模式选择
					Row(
						modifier = Modifier.fillMaxWidth(),
						horizontalArrangement = Arrangement.spacedBy(8.dp),
					) {
						FilterChip(
							selected = connMode == ConnectionMode.Direct,
							onClick = { connMode = ConnectionMode.Direct },
							enabled = !saving,
							label = { Text("⚡ 强制直连", fontSize = 12.sp) },
							modifier = Modifier.weight(1f),
						)
						FilterChip(
							selected = connMode != ConnectionMode.Direct,
							onClick = { connMode = ConnectionMode.Auto },
							enabled = !saving,
							label = { Text("🏠 智能自适应", fontSize = 12.sp) },
							modifier = Modifier.weight(1f),
						)
					}

					HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.4f), thickness = 0.5.dp)

					// 信任自签 SSL 证书
					SettingItemRow(
						icon = Icons.Rounded.Security,
						iconBg = colors.primary,
						title = "放行自签 SSL 证书",
						desc = "仅用于可信私有自建 WebDAV 服务",
						trailing = {
							Switch(
								checked = trustAll,
								enabled = !saving,
								onCheckedChange = { trustAll = it },
								colors = SwitchDefaults.colors(checkedThumbColor = colors.onPrimary, checkedTrackColor = colors.primary),
							)
						},
					)
				}
			}

			HorizontalDivider(
				modifier = Modifier.padding(start = 58.dp),
				color = colors.outlineVariant.copy(alpha = 0.25f),
			)

			// 条目 4: 本地离线与外观偏好
			val paletteTitle = ThemePalette.entries.firstOrNull { it.id.equals(currentPalette, ignoreCase = true) }?.title ?: "经典蓝"
			SettingsEntryCard(
				title = "本地离线与外观偏好",
				summary = "本地缓存 $cacheSizeStr · $paletteTitle",
				icon = Icons.Rounded.FolderSpecial,
				iconTint = colors.primary,
				isExpanded = preferenceExpanded,
				onToggle = { preferenceExpanded = !preferenceExpanded },
				trailingBadge = {
					Box(
						modifier = Modifier
							.size(13.dp)
							.clip(CircleShape)
							.background(colors.primary)
					)
				},
			) {
				Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
					// 清理全部本地缓存
					SettingItemRow(
						icon = Icons.Rounded.CleaningServices,
						iconBg = colors.primary,
						title = "清理全部本地缓存",
						desc = "图片/视频/语音缓存及本地索引 · 已占 $cacheSizeStr",
						trailing = {
							TextButton(enabled = !clearingCache && !saving, onClick = {
								clearingCache = true
								scope.launch {
									try {
										vm.clearAllCachesAndResync()
										calculateCacheSize()
										Toast.makeText(context, "本地缓存已清理，本地索引将重新扫描", Toast.LENGTH_SHORT).show()
									} catch (e: CancellationException) {
										throw e
									} catch (e: Exception) {
										Log.e("SettingsScreen", "本地缓存清理失败", e)
										Toast.makeText(context, "清理失败，请重试", Toast.LENGTH_SHORT).show()
									} finally {
										clearingCache = false
									}
								}
							}) {
								Text(if (clearingCache) "清理中…" else "立即清理", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.primary)
							}
						},
					)

					HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.4f), thickness = 0.5.dp)

					// 重建服务端索引：唯一会扫 NAS 磁盘的入口，其余页面一律读数据库
					val indexDesc = vm.serverStats?.let {
						if (it.photos + it.videos == 0) {
							"索引为空 · 若 NAS 上已有文件，点此扫盘建索引"
						} else {
							"扫描 NAS 目录与数据库对账 · 现有 ${it.photos} 张照片 / ${it.videos} 个视频"
						}
					} ?: "扫描 NAS 目录与数据库对账 · 用于补齐直接放入 NAS 的文件"
					SettingItemRow(
						icon = Icons.Rounded.Sync,
						iconBg = colors.tertiary,
						title = "重建服务端索引",
						desc = indexDesc,
						trailing = {
							TextButton(
								enabled = !vm.rebuildingIndex && !clearingCache && !saving,
								onClick = {
									scope.launch {
										try {
											Toast.makeText(context, "开始重建索引，大容量 NAS 可能需要数分钟", Toast.LENGTH_SHORT).show()
											val r = vm.rebuildServerIndex()
											val msg = if (!r.ok) {
												"重建失败，请检查 NAS 连接"
											} else {
												buildString {
													append("索引已重建 · 扫描 ${r.total} 个文件")
													if (r.added > 0) append("，新入库 ${r.added} 个")
													if (r.purged > 0) append("，清理 ${r.purged} 条失效记录")
													if (r.purgeSkipped) append("（扫描不完整，已跳过清理）")
												}
											}
											Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
										} catch (e: CancellationException) {
											throw e
										} catch (e: Exception) {
											Log.e("SettingsScreen", "重建服务端索引失败", e)
											Toast.makeText(context, "重建失败，请重试", Toast.LENGTH_SHORT).show()
										}
									}
								},
							) {
								Text(
									if (vm.rebuildingIndex) "重建中…" else "立即重建",
									fontSize = 12.sp,
									fontWeight = FontWeight.Bold,
									color = colors.tertiary,
								)
							}
						},
					)

					HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.4f), thickness = 0.5.dp)

					// 主题配色
					Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
						Text(text = "全局主题配色方案", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
						Row(
							modifier = Modifier.fillMaxWidth(),
							horizontalArrangement = Arrangement.SpaceBetween,
						) {
							ThemePalette.entries.forEach { p ->
								val isSelected = currentPalette.equals(p.id, ignoreCase = true)
								Column(
									horizontalAlignment = Alignment.CenterHorizontally,
									modifier = Modifier
										.clip(RoundedCornerShape(8.dp))
										.clickable {
											currentPalette = p.id
											scope.launch {
												val cur = app.prefs.current()
												app.prefs.save(cur.copy(themePalette = p.id))
											}
										}
										.padding(4.dp),
								) {
									Box(
										modifier = Modifier
											.size(30.dp)
											.clip(CircleShape)
											.background(Color(p.primaryHex))
											.then(
												if (isSelected) Modifier.border(2.5.dp, colors.onSurface, CircleShape)
												else Modifier
											),
										contentAlignment = Alignment.Center,
									) {
										if (isSelected) {
											Text("✓", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
										}
									}
									Spacer(modifier = Modifier.height(2.dp))
									Text(
										text = p.title,
										fontSize = 10.sp,
										fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
										color = if (isSelected) colors.primary else colors.onSurfaceVariant,
									)
								}
							}
						}
					}
				}
			}

			HorizontalDivider(
				modifier = Modifier.padding(start = 58.dp),
				color = colors.outlineVariant.copy(alpha = 0.25f),
			)

			// 条目 6: 关于与系统版本更新
			SettingsEntryCard(
				title = "关于与系统版本",
				summary = "NasDrop v${vm.currentVersionName} · ${if (vm.hasUpdate) "发现新版本" else "已是最新版本"}",
				icon = Icons.Rounded.RocketLaunch,
				iconTint = colors.primary,
				isExpanded = aboutExpanded,
				onToggle = { aboutExpanded = !aboutExpanded },
				trailingBadge = {
					if (vm.hasUpdate) {
						Surface(
							shape = RoundedCornerShape(6.dp),
							color = colors.error,
						) {
							Text(
								text = "NEW",
								fontSize = 9.5.sp,
								fontWeight = FontWeight.ExtraBold,
								color = colors.onPrimary,
								modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
							)
						}
					} else {
						Surface(
							shape = RoundedCornerShape(6.dp),
							color = colors.surfaceVariant,
						) {
							Text(
								text = "v${vm.currentVersionName}",
								fontSize = 10.sp,
								color = colors.onSurfaceVariant,
								modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
							)
						}
					}
				},
			) {
				Row(
					modifier = Modifier.fillMaxWidth(),
					verticalAlignment = Alignment.CenterVertically,
					horizontalArrangement = Arrangement.SpaceBetween,
				) {
					Column(modifier = Modifier.weight(1f)) {
						Text(
							text = "NasDrop 私有云轻量客户端",
							fontSize = 13.sp,
							fontWeight = FontWeight.Bold,
							color = colors.onSurface,
						)
						Spacer(modifier = Modifier.height(2.dp))
						Text(
							text = if (vm.hasUpdate) "发现新版本 v${vm.latestUpdateInfo?.versionName}，点击升级" else "已是最新版本 · 国内 CDN 加速中",
							fontSize = 11.sp,
							color = colors.onSurfaceVariant,
						)
					}

					Button(
						enabled = !checkingUpdate && !saving,
						onClick = {
							if (vm.hasUpdate) {
								vm.openUpdateDialog()
							} else {
								checkingUpdate = true
								vm.checkForUpdates(silent = false) { has ->
									checkingUpdate = false
									if (!has) {
										Toast.makeText(context, "当前已是最新版本", Toast.LENGTH_SHORT).show()
									}
								}
							}
						},
						colors = ButtonDefaults.buttonColors(
							containerColor = if (vm.hasUpdate) colors.primary else colors.outlineVariant.copy(alpha = 0.5f),
							contentColor = if (vm.hasUpdate) colors.onPrimary else colors.onSurfaceVariant,
						),
						shape = RoundedCornerShape(10.dp),
						contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
						modifier = Modifier.height(34.dp),
					) {
						if (checkingUpdate) {
							CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 1.5.dp, color = colors.primary)
						} else {
							Row(
								verticalAlignment = Alignment.CenterVertically,
								horizontalArrangement = Arrangement.spacedBy(4.dp),
							) {
								Icon(
									imageVector = Icons.Rounded.Upgrade,
									contentDescription = null,
									modifier = Modifier.size(15.dp),
								)
								Text(
									text = if (vm.hasUpdate) "立即更新" else "检查更新",
									fontSize = 12.sp,
									fontWeight = FontWeight.Bold,
								)
							}
						}
					}
				}
			}
				}
			}
		}
	}

	if (isInsideTab) {
		// 作为底部 Tab 页面时，使用平滑透明内嵌渲染
		content()
	} else {
		// 作为独立路由弹出时，带 TopAppBar 与 Back 按钮
		Scaffold(
			containerColor = colors.background,
			topBar = {
				TopAppBar(
					title = {
						Text(
							text = "系统与配置",
							fontSize = 17.sp,
							fontWeight = FontWeight.Bold,
							color = colors.onSurface,
						)
					},
					navigationIcon = {
						IconButton(onClick = onBack, enabled = !saving) {
							Icon(Icons.Rounded.ArrowBack, contentDescription = "返回", tint = colors.onSurface)
						}
					},
					actions = {
						IconButton(
							onClick = { vm.refreshSystemInfo() },
							enabled = !vm.isRefreshingSystem,
						) {
							if (vm.isRefreshingSystem) {
								CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.primary)
							} else {
								Icon(Icons.Rounded.Refresh, contentDescription = "刷新系统指标", tint = colors.onSurfaceVariant)
							}
						}
					},
					colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
				)
			},
		) { padding ->
			Box(modifier = Modifier.padding(padding)) {
				content()
			}
		}
	}
}

@Composable
private fun SettingItemRow(
	icon: ImageVector,
	iconBg: Color,
	title: String,
	desc: String,
	trailing: @Composable () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	Row(
		modifier = Modifier.fillMaxWidth(),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.SpaceBetween,
	) {
		Row(
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.spacedBy(10.dp),
			modifier = Modifier.weight(1f),
		) {
			Box(
				modifier = Modifier
					.size(30.dp)
					.clip(RoundedCornerShape(8.dp))
					.background(iconBg.copy(alpha = 0.12f)),
				contentAlignment = Alignment.Center,
			) {
				Icon(imageVector = icon, contentDescription = null, tint = iconBg, modifier = Modifier.size(16.dp))
			}
			Column {
				Text(text = title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
				Text(text = desc, fontSize = 10.5.sp, color = colors.onSurfaceVariant)
			}
		}
		trailing()
	}
}

/**
 * 结构化配置折叠卡片：以条目形式清晰展示当前配置摘要，点击整行平滑展开具体参数调节与保存。
 */
@Composable
private fun SettingsEntryCard(
	title: String,
	summary: String,
	icon: ImageVector,
	iconTint: Color,
	iconBg: Color = iconTint.copy(alpha = 0.12f),
	isExpanded: Boolean,
	onToggle: () -> Unit,
	trailingBadge: (@Composable () -> Unit)? = null,
	content: @Composable () -> Unit,
) {
	val colors = MaterialTheme.colorScheme
	Column(modifier = Modifier.fillMaxWidth()) {
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.clickable { onToggle() }
				.padding(horizontal = 14.dp, vertical = 13.dp),
			verticalAlignment = Alignment.CenterVertically,
			horizontalArrangement = Arrangement.SpaceBetween,
		) {
			Row(
				modifier = Modifier.weight(1f),
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(10.dp),
			) {
				Box(
					modifier = Modifier
						.size(34.dp)
						.clip(RoundedCornerShape(9.dp))
						.background(iconBg),
					contentAlignment = Alignment.Center,
				) {
					Icon(
						imageVector = icon,
						contentDescription = null,
						tint = iconTint,
						modifier = Modifier.size(18.dp),
					)
				}
				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = title,
						fontSize = 13.5.sp,
						fontWeight = FontWeight.Bold,
						color = colors.onSurface,
					)
					Spacer(modifier = Modifier.height(1.5.dp))
					Text(
						text = summary,
						fontSize = 11.sp,
						color = colors.onSurfaceVariant,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis,
					)
				}
			}

			Row(
				verticalAlignment = Alignment.CenterVertically,
				horizontalArrangement = Arrangement.spacedBy(6.dp),
			) {
				trailingBadge?.invoke()
				Icon(
					imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ChevronRight,
					contentDescription = if (isExpanded) "收起" else "展开",
					tint = colors.onSurfaceVariant.copy(alpha = 0.7f),
					modifier = Modifier.size(18.dp),
				)
			}
		}

		AnimatedVisibility(
			visible = isExpanded,
			enter = expandVertically() + fadeIn(),
			exit = shrinkVertically() + fadeOut(),
		) {
			Column(
				modifier = Modifier
					.fillMaxWidth()
					.background(colors.surfaceVariant.copy(alpha = 0.35f))
					.padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 14.dp),
				verticalArrangement = Arrangement.spacedBy(10.dp),
			) {
				content()
			}
		}
	}
}

/**
 * 消除 Material 3 LinearProgressIndicator 结尾残留圆点/停止指示器瑕疵的纯净进度条。
 */
@Composable
fun CleanProgressBar(
	progress: Float,
	modifier: Modifier = Modifier,
	color: Color = MaterialTheme.colorScheme.primary,
	trackColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
) {
	val safeProgress = progress.coerceIn(0f, 1f)
	Box(
		modifier = modifier.background(trackColor)
	) {
		if (safeProgress > 0f) {
			Box(
				modifier = Modifier
					.fillMaxWidth(safeProgress)
					.fillMaxHeight()
					.background(color)
			)
		}
	}
}
