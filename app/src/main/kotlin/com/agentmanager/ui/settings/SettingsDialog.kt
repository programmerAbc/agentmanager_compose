package com.agentmanager.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import java.awt.Color as AwtColor
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agentmanager.data.AppPaths
import com.agentmanager.model.AppSettings
import com.agentmanager.model.CursorStyle
import com.agentmanager.model.ShellId
import com.agentmanager.model.ShellInfo
import com.agentmanager.ui.theme.AppThemeBundle
import com.agentmanager.ui.theme.AppThemeFactory
import com.agentmanager.ui.theme.ExpressiveIconButton
import com.agentmanager.ui.theme.ExpressiveMotion
import com.agentmanager.ui.theme.ExpressivePillButton
import com.agentmanager.ui.theme.GlassContainer
import com.winterm.render.FontManager
import kotlin.math.roundToInt

/**
 * 窗口内毛玻璃模态弹层包装器（弹簧入场缩放 + 点击空白关闭，配合主界面实时 Skia 高斯模糊）。
 */
@Composable
fun GlassModalBackdrop(
    bundle: AppThemeBundle,
    width: Dp,
    maxHeight: Dp = 740.dp,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val scale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.93f,
        animationSpec = ExpressiveMotion.spatialSpring(),
        label = "modal-scale",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        GlassContainer(
            bundle = bundle,
            backgroundColor = bundle.glassOverlay,
            shape = RoundedCornerShape(26.dp),
            modifier = Modifier
                .width(width)
                .heightIn(max = maxHeight)
                .scale(scale)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            content()
        }
    }
}

@Composable
fun SettingsDialog(
    bundle: AppThemeBundle,
    settings: AppSettings,
    shells: List<ShellInfo>,
    appPaths: AppPaths,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onOpenDir: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val availableFonts = remember { FontManager.availableMonospaceFonts() }
    var shellMenuOpen by remember { mutableStateOf(false) }
    var fontMenuOpen by remember { mutableStateOf(false) }
    var customSeedInput by remember(settings.themeSeed) { mutableStateOf(settings.themeSeed) }
    var claudeCmd by remember(settings.claudeCommand) { mutableStateOf(settings.claudeCommand) }
    var codexCmd by remember(settings.codexCommand) { mutableStateOf(settings.codexCommand) }
    var agyCmd by remember(settings.agyCommand) { mutableStateOf(settings.agyCommand) }

    GlassModalBackdrop(bundle = bundle, width = 620.dp, maxHeight = 740.dp, onDismiss = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "设置",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                ExpressiveIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    size = 36.dp,
                    iconSize = 20.dp,
                    onClick = onDismiss,
                )
            }
            HorizontalDivider(color = bundle.subtleBorder)

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                SectionTitle("终端")

                SettingRow("默认终端（新开终端生效）") {
                    Box {
                        OutlinedButton(onClick = { shellMenuOpen = true }, shape = RoundedCornerShape(12.dp)) {
                            Text(settings.shellEnum.label, fontSize = 14.sp)
                        }
                        DropdownMenu(expanded = shellMenuOpen, onDismissRequest = { shellMenuOpen = false }) {
                            for (s in shells) {
                                val installed = s.path != null
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = if (installed) s.id.label else "${s.id.label}（未安装）",
                                            fontSize = 14.sp,
                                        )
                                    },
                                    enabled = installed || s.id == ShellId.AUTO,
                                    onClick = {
                                        shellMenuOpen = false
                                        onUpdateSettings { it.copy(shell = s.id.id) }
                                    },
                                )
                            }
                        }
                    }
                }

                SettingRow("终端字体") {
                    Box {
                        OutlinedButton(onClick = { fontMenuOpen = true }, shape = RoundedCornerShape(12.dp)) {
                            Text(settings.fontFamily, fontSize = 14.sp)
                        }
                        DropdownMenu(
                            expanded = fontMenuOpen,
                            onDismissRequest = { fontMenuOpen = false },
                            modifier = Modifier.heightIn(max = 320.dp),
                        ) {
                            for (family in availableFonts) {
                                DropdownMenuItem(
                                    text = { Text(family, fontSize = 14.sp) },
                                    onClick = {
                                        fontMenuOpen = false
                                        onUpdateSettings { it.copy(fontFamily = family) }
                                    },
                                )
                            }
                        }
                    }
                }

                Column {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("字号", fontSize = 14.5.sp, color = MaterialTheme.colorScheme.onSurface)
                        Text("${settings.fontSize} px", fontSize = 13.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Slider(
                        value = settings.fontSize.toFloat(),
                        onValueChange = { v -> onUpdateSettings { it.copy(fontSize = v.roundToInt()) } },
                        valueRange = AppSettings.MIN_FONT_SIZE.toFloat()..AppSettings.MAX_FONT_SIZE.toFloat(),
                    )
                }

                Column {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("行高", fontSize = 14.5.sp, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "%.2f".format(settings.lineHeight),
                            fontSize = 13.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Slider(
                        value = settings.lineHeight.toFloat(),
                        onValueChange = { v ->
                            val rounded = (v * 20).roundToInt() / 20.0
                            onUpdateSettings { it.copy(lineHeight = rounded) }
                        },
                        valueRange = AppSettings.MIN_LINE_HEIGHT.toFloat()..AppSettings.MAX_LINE_HEIGHT.toFloat(),
                    )
                }

                SettingRow("光标样式") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (style in CursorStyle.entries) {
                            val selected = settings.cursorStyleEnum == style
                            ExpressivePillButton(
                                onClick = { onUpdateSettings { it.copy(cursorStyle = style.id) } },
                                containerColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                                height = 36.dp,
                                horizontalPadding = 14.dp,
                                restCornerRadius = 12.dp,
                                pressedCornerRadius = 8.dp,
                            ) {
                                Text(
                                    style.label,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = bundle.subtleBorder)

                SectionTitle("外观 · Material Design 3 Expressive")
                var showColorPicker by remember { mutableStateOf(false) }
                val isCustomSeed = remember(settings.themeSeed) {
                    AppThemeFactory.PRESET_SEEDS.none { it.first.equals(settings.themeSeed, ignoreCase = true) }
                }
                val rainbowBrush = remember {
                    Brush.sweepGradient(
                        listOf(
                            Color(0xFFFF3B30),
                            Color(0xFFFFCC00),
                            Color(0xFF34C759),
                            Color(0xFF00C7BE),
                            Color(0xFF007AFF),
                            Color(0xFFAF52DE),
                            Color(0xFFFF2D55),
                            Color(0xFFFF3B30),
                        ),
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for ((hex, _) in AppThemeFactory.PRESET_SEEDS) {
                        val selected = settings.themeSeed.equals(hex, ignoreCase = true)
                        val swatchColor = AppThemeFactory.parseHexColor(hex)
                        val checkColor = if (hex.equals("#FFFFFF", ignoreCase = true)) Color.Black else Color.White
                        val swatchScale by animateFloatAsState(
                            targetValue = if (selected) 1.12f else 1f,
                            animationSpec = ExpressiveMotion.spatialSpring(),
                            label = "swatch-scale",
                        )
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .scale(swatchScale)
                                .clip(CircleShape)
                                .background(swatchColor)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                    shape = CircleShape,
                                )
                                .clickable {
                                    customSeedInput = hex
                                    showColorPicker = false
                                    onUpdateSettings { it.copy(themeSeed = hex) }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = checkColor, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    // 彩球：点击展开纯 Compose HSV 调色盘自定义任意颜色
                    val orbScale by animateFloatAsState(
                        targetValue = if (isCustomSeed || showColorPicker) 1.12f else 1f,
                        animationSpec = ExpressiveMotion.spatialSpring(),
                        label = "orb-scale",
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .scale(orbScale)
                            .clip(CircleShape)
                            .background(rainbowBrush)
                            .border(
                                width = if (isCustomSeed || showColorPicker) 2.5.dp else 1.dp,
                                color = if (isCustomSeed || showColorPicker) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                shape = CircleShape,
                            )
                            .clickable { showColorPicker = !showColorPicker },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (isCustomSeed) Icons.Rounded.Check else Icons.Rounded.Colorize,
                            contentDescription = "自定义颜色",
                            tint = Color.White,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }

                // 可展开的纯 Compose GPU HSV 调色盘
                AnimatedVisibility(
                    visible = showColorPicker,
                    enter = expandVertically(ExpressiveMotion.spatialSpring()) + fadeIn(ExpressiveMotion.effectsSpring()),
                    exit = shrinkVertically(ExpressiveMotion.effectsSpring()) + fadeOut(ExpressiveMotion.effectsSpring()),
                ) {
                    InlineHsvColorPicker(
                        seedHex = settings.themeSeed,
                        onColorPicked = { hex ->
                            customSeedInput = hex
                            onUpdateSettings { it.copy(themeSeed = hex) }
                        },
                    )
                }

                HorizontalDivider(color = bundle.subtleBorder)

                SettingRow("液态玻璃光学折射（Liquid Glass）") {
                    Switch(
                        checked = settings.liquidGlassEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(liquidGlassEnabled = enabled) }
                        },
                    )
                }

                SettingRow("指针动态打光（Fluent Reveal）") {
                    Switch(
                        checked = settings.pointerRevealEnabled,
                        onCheckedChange = { enabled ->
                            onUpdateSettings { it.copy(pointerRevealEnabled = enabled) }
                        },
                    )
                }

                HorizontalDivider(color = bundle.subtleBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionTitle("极光背景（Gemini 烟雾垂幕）")
                    ExpressivePillButton(
                        onClick = {
                            onUpdateSettings {
                                it.copy(
                                    auroraUndulate = AppSettings.DEFAULT_AURORA_UNDULATE,
                                    auroraCurtain = AppSettings.DEFAULT_AURORA_CURTAIN,
                                    auroraDepth = AppSettings.DEFAULT_AURORA_DEPTH,
                                    auroraIntensity = AppSettings.DEFAULT_AURORA_INTENSITY,
                                    auroraSpeed = AppSettings.DEFAULT_AURORA_SPEED,
                                )
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        height = 30.dp,
                        horizontalPadding = 12.dp,
                        restCornerRadius = 15.dp,
                    ) {
                        Text("恢复默认", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }

                AuroraSliderRow(
                    label = "边缘起伏 / 烟雾感",
                    value = settings.auroraUndulate.toFloat(),
                    range = 0.0f..1.6f,
                    onChange = { v -> onUpdateSettings { it.copy(auroraUndulate = (v * 20).roundToInt() / 20.0) } },
                )
                AuroraSliderRow(
                    label = "纵向极光垂幕纹理",
                    value = settings.auroraCurtain.toFloat(),
                    range = 0.0f..1.5f,
                    onChange = { v -> onUpdateSettings { it.copy(auroraCurtain = (v * 20).roundToInt() / 20.0) } },
                )
                AuroraSliderRow(
                    label = "顶部垂落深度",
                    value = settings.auroraDepth.toFloat(),
                    range = 0.35f..0.82f,
                    onChange = { v -> onUpdateSettings { it.copy(auroraDepth = (v * 50).roundToInt() / 50.0) } },
                )
                AuroraSliderRow(
                    label = "亮度强度",
                    value = settings.auroraIntensity.toFloat(),
                    range = 0.35f..1.25f,
                    onChange = { v -> onUpdateSettings { it.copy(auroraIntensity = (v * 20).roundToInt() / 20.0) } },
                )
                AuroraSliderRow(
                    label = "流动速度",
                    value = settings.auroraSpeed.toFloat(),
                    range = 0.2f..2.5f,
                    onChange = { v -> onUpdateSettings { it.copy(auroraSpeed = (v * 10).roundToInt() / 10.0) } },
                )

                OutlinedTextField(
                    value = customSeedInput,
                    onValueChange = {
                        customSeedInput = it
                        if (AppSettings.THEME_SEED_REGEX.matches(it.trim())) {
                            onUpdateSettings { s -> s.copy(themeSeed = it.trim().uppercase()) }
                        }
                    },
                    label = { Text("自定义种子色 (#RRGGBB)", fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.width(240.dp),
                )

                HorizontalDivider(color = bundle.subtleBorder)

                SectionTitle("AI 助手启动命令")
                OutlinedTextField(
                    value = claudeCmd,
                    onValueChange = {
                        claudeCmd = it
                        onUpdateSettings { s -> s.copy(claudeCommand = it) }
                    },
                    label = { Text("Claude 命令", fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = codexCmd,
                    onValueChange = {
                        codexCmd = it
                        onUpdateSettings { s -> s.copy(codexCommand = it) }
                    },
                    label = { Text("Codex 命令", fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = agyCmd,
                    onValueChange = {
                        agyCmd = it
                        onUpdateSettings { s -> s.copy(agyCommand = it) }
                    },
                    label = { Text("AGY 命令", fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = {
                        claudeCmd = AppSettings.DEFAULT_CLAUDE_COMMAND
                        codexCmd = AppSettings.DEFAULT_CODEX_COMMAND
                        agyCmd = AppSettings.DEFAULT_AGY_COMMAND
                        onUpdateSettings {
                            it.copy(
                                claudeCommand = AppSettings.DEFAULT_CLAUDE_COMMAND,
                                codexCommand = AppSettings.DEFAULT_CODEX_COMMAND,
                                agyCommand = AppSettings.DEFAULT_AGY_COMMAND,
                            )
                        }
                    },
                ) {
                    Text("恢复默认命令", fontSize = 13.5.sp)
                }

                HorizontalDivider(color = bundle.subtleBorder)

                SectionTitle("关于")
                Text(
                    text = "${AppPaths.APP_NAME} v${AppPaths.APP_VERSION}",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Java ${System.getProperty("java.version")} · ${System.getProperty("os.name")} · Compose Multiplatform + libghostty-vt + OpenConsole ConPTY + Skia GPU",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { onOpenDir(appPaths.dataDir.toString()) }, shape = RoundedCornerShape(12.dp)) {
                        Text("打开数据目录", fontSize = 13.5.sp)
                    }
                    OutlinedButton(onClick = { onOpenDir(appPaths.logsDir.toString()) }, shape = RoundedCornerShape(12.dp)) {
                        Text("打开日志目录", fontSize = 13.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun AboutDialog(
    bundle: AppThemeBundle,
    appPaths: AppPaths,
    onOpenDir: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    GlassModalBackdrop(bundle = bundle, width = 460.dp, onDismiss = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "${AppPaths.APP_NAME} v${AppPaths.APP_VERSION}",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "基于 Compose Multiplatform Desktop + Skia GPU + libghostty-vt + OpenConsole ConPTY 构建。",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text("数据目录：${appPaths.dataDir}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Java：${System.getProperty("java.version")}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExpressivePillButton(
                    onClick = { onOpenDir(appPaths.dataDir.toString()) },
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    height = 40.dp,
                    horizontalPadding = 18.dp,
                    restCornerRadius = 20.dp,
                    modifier = Modifier.widthIn(min = 112.dp),
                ) {
                    Text("打开数据目录", color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
                ExpressivePillButton(
                    onClick = onDismiss,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    height = 40.dp,
                    horizontalPadding = 20.dp,
                    restCornerRadius = 20.dp,
                    modifier = Modifier.widthIn(min = 84.dp),
                ) {
                    Text("关闭", color = MaterialTheme.colorScheme.onPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun RenameProjectDialog(
    bundle: AppThemeBundle,
    initialName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(initialName) { mutableStateOf(initialName) }
    GlassModalBackdrop(bundle = bundle, width = 440.dp, onDismiss = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("重命名项目", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("项目名称", fontSize = 13.5.sp) },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExpressivePillButton(
                    onClick = onDismiss,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    height = 40.dp,
                    horizontalPadding = 20.dp,
                    restCornerRadius = 20.dp,
                    modifier = Modifier.widthIn(min = 84.dp),
                ) {
                    Text("取消", color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
                ExpressivePillButton(
                    onClick = { onConfirm(text.trim()) },
                    enabled = text.isNotBlank(),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    height = 40.dp,
                    horizontalPadding = 20.dp,
                    restCornerRadius = 20.dp,
                    modifier = Modifier.widthIn(min = 84.dp),
                ) {
                    Text("确定", color = MaterialTheme.colorScheme.onPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun ConfirmDialog(
    bundle: AppThemeBundle,
    title: String,
    message: String,
    confirmLabel: String = "确定",
    isDestructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    GlassModalBackdrop(bundle = bundle, width = 460.dp, onDismiss = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text(message, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExpressivePillButton(
                    onClick = onDismiss,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    height = 40.dp,
                    horizontalPadding = 20.dp,
                    restCornerRadius = 20.dp,
                    modifier = Modifier.widthIn(min = 84.dp),
                ) {
                    Text("取消", color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
                val btnBg = if (isDestructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                val btnFg = if (isDestructive) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
                ExpressivePillButton(
                    onClick = onConfirm,
                    containerColor = btnBg,
                    contentColor = btnFg,
                    height = 40.dp,
                    horizontalPadding = 20.dp,
                    restCornerRadius = 20.dp,
                    modifier = Modifier.widthIn(min = 84.dp),
                ) {
                    Text(confirmLabel, color = btnFg, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun InlineHsvColorPicker(
    seedHex: String,
    onColorPicked: (String) -> Unit,
) {
    val initialColor = remember(seedHex) { AppThemeFactory.parseHexColor(seedHex) }
    val initHsb = remember(seedHex) {
        FloatArray(3).also {
            AwtColor.RGBtoHSB(
                (initialColor.red * 255).roundToInt(),
                (initialColor.green * 255).roundToInt(),
                (initialColor.blue * 255).roundToInt(),
                it,
            )
        }
    }
    var hue by remember { mutableStateOf(initHsb[0]) }
    var sat by remember { mutableStateOf(initHsb[1].coerceAtLeast(0.15f)) }
    var bri by remember { mutableStateOf(initHsb[2].coerceAtLeast(0.25f)) }

    fun emitColor(h: Float, s: Float, b: Float) {
        val awt = AwtColor.getHSBColor(h.coerceIn(0f, 1f), s.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
        onColorPicked("#%02X%02X%02X".format(awt.red, awt.green, awt.blue))
    }

    val pureHueColor = remember(hue) {
        val awt = AwtColor.getHSBColor(hue, 1f, 1f)
        Color(awt.red, awt.green, awt.blue)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 2D 饱和度/明度色板
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .clip(RoundedCornerShape(12.dp))
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        sat = (offset.x / size.width).coerceIn(0f, 1f)
                        bri = (1f - offset.y / size.height).coerceIn(0f, 1f)
                        emitColor(hue, sat, bri)
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        sat = (change.position.x / size.width).coerceIn(0f, 1f)
                        bri = (1f - change.position.y / size.height).coerceIn(0f, 1f)
                        emitColor(hue, sat, bri)
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(brush = Brush.horizontalGradient(listOf(Color.White, pureHueColor)))
                drawRect(brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                val cx = sat * size.width
                val cy = (1f - bri) * size.height
                drawCircle(color = Color.White, radius = 8.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = 2.5.dp.toPx()))
                drawCircle(color = Color.Black.copy(alpha = 0.6f), radius = 9.5.dp.toPx(), center = Offset(cx, cy), style = Stroke(width = 1.dp.toPx()))
            }
        }

        // 彩虹色相滑条
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp)
                .clip(RoundedCornerShape(10.dp))
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        hue = (offset.x / size.width).coerceIn(0f, 0.999f)
                        emitColor(hue, sat, bri)
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        hue = (change.position.x / size.width).coerceIn(0f, 0.999f)
                        emitColor(hue, sat, bri)
                    }
                },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color(0xFFFF0000),
                            Color(0xFFFFFF00),
                            Color(0xFF00FF00),
                            Color(0xFF00FFFF),
                            Color(0xFF0000FF),
                            Color(0xFFFF00FF),
                            Color(0xFFFF0000),
                        ),
                    ),
                )
                val hx = hue * size.width
                drawCircle(color = Color.White, radius = 8.dp.toPx(), center = Offset(hx, size.height / 2f), style = Stroke(width = 2.5.dp.toPx()))
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        color = MaterialTheme.colorScheme.primary,
        fontSize = 14.5.sp,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun SettingRow(
    label: String,
    control: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, fontSize = 14.5.sp, color = MaterialTheme.colorScheme.onSurface)
        control()
    }
}

@Composable
private fun AuroraSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
            Text(
                "%.2f".format(value),
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
        )
    }
}
