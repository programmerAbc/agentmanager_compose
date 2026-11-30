package com.agentmanager.ui.git

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agentmanager.model.GitScanState
import com.agentmanager.model.GitSnapshot
import com.agentmanager.model.RepoBranchState
import com.agentmanager.model.RepositoryBranch
import com.agentmanager.ui.theme.AppThemeBundle
import com.agentmanager.ui.theme.ExpressiveIconButton
import com.agentmanager.ui.theme.ExpressiveMotion
import com.agentmanager.ui.theme.GlassContainer
import com.agentmanager.ui.theme.fluentRevealHighlight

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GitRepositoriesPanel(
    bundle: AppThemeBundle,
    snapshot: GitSnapshot?,
    onRefresh: () -> Unit,
    onClose: () -> Unit,
    onCopyBranch: (String) -> Unit,
    onSearchFocusChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var search by remember { mutableStateOf("") }
    DisposableEffect(Unit) {
        onDispose { onSearchFocusChanged(false) }
    }

    val allRepos = snapshot?.repositories.orEmpty()
    val filtered = remember(allRepos, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) allRepos
        else allRepos.filter { r ->
            r.relativePath.lowercase().contains(q) ||
                (r.branch?.lowercase()?.contains(q) == true) ||
                (r.shortOid?.lowercase()?.contains(q) == true)
        }
    }

    val dirtyRepoCount = remember(allRepos) { allRepos.count { (it.dirtyCount ?: 0) > 0 } }
    val allKnownClean = remember(allRepos) {
        allRepos.isNotEmpty() && allRepos.all { it.dirtyCount == 0 }
    }

    GlassContainer(
        bundle = bundle,
        backgroundColor = bundle.glassSidebar,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier
            .width(340.dp)
            .fillMaxHeight()
            .padding(end = 10.dp, top = 8.dp, bottom = 10.dp),
    ) {
        Column(modifier = Modifier.fillMaxHeight()) {
            // 顶部标题栏
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountTree,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Git 仓库",
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                ExpressiveIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "刷新",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    size = 34.dp,
                    iconSize = 18.dp,
                    onClick = onRefresh,
                )
                Spacer(Modifier.width(2.dp))
                ExpressiveIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "关闭",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    size = 34.dp,
                    iconSize = 18.dp,
                    onClick = onClose,
                )
            }

            // 搜索框（补齐 Fluent Reveal 指针动态打光 + 聚焦高亮边框）
            var searchFocused by remember { mutableStateOf(false) }
            val searchBorderColor by animateColorAsState(
                targetValue = if (searchFocused) MaterialTheme.colorScheme.primary else bundle.subtleBorder,
                animationSpec = ExpressiveMotion.effectsSpring(),
                label = "git-search-border",
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .height(38.dp)
                    .clip(RoundedCornerShape(19.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f))
                    .border(1.dp, searchBorderColor, RoundedCornerShape(19.dp))
                    .fluentRevealHighlight(cornerRadius = 19.dp, borderAlpha = 0.45f, surfaceAlpha = 0.08f)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = if (searchFocused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (search.isEmpty()) {
                        Text(
                            text = "筛选仓库或分支…",
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            fontSize = 13.sp,
                        )
                    }
                    BasicTextField(
                        value = search,
                        onValueChange = { search = it },
                        singleLine = true,
                        textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged {
                                searchFocused = it.hasFocus
                                onSearchFocusChanged(it.hasFocus)
                            },
                    )
                }
                if (search.isNotEmpty()) {
                    IconButton(onClick = { search = "" }, modifier = Modifier.size(22.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "清空", modifier = Modifier.size(15.dp))
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = bundle.subtleBorder)

            // 列表区
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    snapshot == null || snapshot.scanState == GitScanState.SCANNING -> {
                        CenteredStatusText("正在扫描第一层 Git 仓库…")
                    }
                    snapshot.scanState == GitScanState.MISSING_GIT -> {
                        CenteredStatusText("未检测到 Git（请确认 git.exe 已加入 PATH）")
                    }
                    snapshot.scanState == GitScanState.ERROR -> {
                        CenteredStatusText(snapshot.error ?: "扫描仓库失败")
                    }
                    allRepos.isEmpty() -> {
                        CenteredStatusText("根目录及第一层子目录中未发现 Git 仓库")
                    }
                    filtered.isEmpty() -> {
                        CenteredStatusText("没有匹配的仓库或分支")
                    }
                    else -> {
                        val repoListState = rememberLazyListState()
                        Box(modifier = Modifier.fillMaxSize()) {
                            LazyColumn(
                                state = repoListState,
                                contentPadding = PaddingValues(start = 12.dp, top = 12.dp, end = 18.dp, bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(filtered, key = { it.id }) { repo ->
                                    RepoCard(repo = repo, onCopyBranch = onCopyBranch)
                                }
                            }
                            VerticalScrollbar(
                                adapter = rememberScrollbarAdapter(repoListState),
                                style = LocalScrollbarStyle.current.copy(
                                    thickness = 6.dp,
                                    shape = RoundedCornerShape(999.dp),
                                    unhoverColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
                                    hoverColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f),
                                    minimalHeight = 28.dp,
                                ),
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                                    .padding(vertical = 6.dp, horizontal = 3.dp),
                            )
                        }
                    }
                }
            }

            // 底部状态行
            HorizontalDivider(color = bundle.subtleBorder)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "仅第一层子目录 · ${allRepos.size} 个仓库",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp,
                )
                val summaryText = when {
                    dirtyRepoCount > 0 -> "$dirtyRepoCount 个未提交"
                    allKnownClean -> "全部已提交"
                    else -> ""
                }
                if (summaryText.isNotEmpty()) {
                    Text(
                        text = summaryText,
                        color = if (dirtyRepoCount > 0) Color(0xFFF0B443) else MaterialTheme.colorScheme.tertiary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RepoCard(
    repo: RepositoryBranch,
    onCopyBranch: (String) -> Unit,
) {
    val branchLabel = when (repo.state) {
        RepoBranchState.BRANCH -> repo.branch ?: "HEAD"
        RepoBranchState.UNBORN -> "${repo.branch ?: "main"} (尚无提交)"
        RepoBranchState.DETACHED -> "分离 HEAD @ ${repo.shortOid ?: "?"}"
        RepoBranchState.ERROR -> repo.error ?: "读取失败"
    }
    val copyValue = when (repo.state) {
        RepoBranchState.BRANCH, RepoBranchState.UNBORN -> repo.branch
        RepoBranchState.DETACHED -> repo.shortOid
        RepoBranchState.ERROR -> null
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
            .fluentRevealHighlight(
                cornerRadius = 16.dp,
                borderRadius = 175.dp,
                surfaceRadius = 135.dp,
                borderAlpha = 0.56f,
                surfaceAlpha = 0.10f,
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = repo.relativePath,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(RoundedCornerShape(999.dp))
                    .background(MaterialTheme.colorScheme.secondaryContainer)
                    .clickable(enabled = copyValue != null) {
                        copyValue?.let(onCopyBranch)
                    }
                    .padding(horizontal = 11.dp, vertical = 4.dp),
            ) {
                Text(
                    text = branchLabel,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.weight(1f))

            DirtyIndicatorBadge(repo = repo)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DirtyIndicatorBadge(repo: RepositoryBranch) {
    val dirty = repo.dirtyCount
    val (label, bgColor, fgColor, tooltipText) = when {
        dirty == null -> Quad(
            "—",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "状态未知或读取失败",
        )
        dirty == 0 -> Quad(
            "✓",
            Color(0x288CD98A),
            MaterialTheme.colorScheme.tertiary,
            "工作区干净",
        )
        else -> {
            val display = if (dirty > 999) "● 999+" else "● $dirty"
            Quad(
                display,
                Color(0x2EF0B443),
                Color(0xFFF0B443),
                "已暂存 ${repo.stagedCount} · 已修改 ${repo.modifiedCount} · 未跟踪 ${repo.untrackedCount}",
            )
        }
    }

    TooltipArea(
        tooltip = {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 6.dp,
            ) {
                Text(
                    text = tooltipText,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        },
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(bgColor)
                .padding(horizontal = 9.dp, vertical = 3.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                color = fgColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
private fun CenteredStatusText(text: String) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.5.sp,
        )
    }
}
