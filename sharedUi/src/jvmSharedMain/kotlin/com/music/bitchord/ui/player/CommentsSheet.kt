/*
 * Copyright (C) 2026 YouPlay contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CommentsDisabled
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.data.CommentSortOption
import com.music.bitchord.data.CommentsRepository
import com.music.bitchord.data.CommentsResult
import com.music.bitchord.data.SongComment
import com.music.bitchord.data.model.Song
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.comments_close
import com.music.bitchord.sharedui.resources.comments
import com.music.bitchord.sharedui.resources.comments_empty
import com.music.bitchord.sharedui.resources.comments_hide_replies
import com.music.bitchord.sharedui.resources.comments_load_error
import com.music.bitchord.sharedui.resources.comments_pinned
import com.music.bitchord.sharedui.resources.comments_read_more
import com.music.bitchord.sharedui.resources.comments_show_less
import com.music.bitchord.sharedui.resources.comments_show_more_replies
import com.music.bitchord.sharedui.resources.comments_turned_off
import com.music.bitchord.sharedui.resources.comments_turned_off_subtitle
import com.music.bitchord.sharedui.resources.comments_view_replies
import com.music.bitchord.sharedui.resources.comments_view_replies_generic
import com.music.bitchord.sharedui.resources.comments_view_replies_one
import com.music.bitchord.sharedui.resources.retry
import com.music.bitchord.ui.components.elasticMenuTouch
import com.music.bitchord.ui.components.optimizedHazeEffect
import com.music.bitchord.ui.haptics.Haptic
import com.music.bitchord.ui.haptics.rememberHaptics
import com.music.bitchord.ui.utils.containSheetGestures
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.materials.ExperimentalHazeMaterialsApi
import dev.chrisbanes.haze.materials.HazeMaterials
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

private const val COMMENTS_CACHE_LIMIT = 20
private const val DISMISS_DRAG_FRACTION = 0.25f

private data class CachedComments(
    val comments: List<SongComment>,
    val totalCount: String?,
    val sortOptions: List<CommentSortOption>,
    val selectedSortIndex: Int,
    val nextContinuation: String?,
    val disabled: Boolean = false,
)

private object CommentsCache {
    private val entries = object : LinkedHashMap<String, CachedComments>(COMMENTS_CACHE_LIMIT, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedComments>?): Boolean =
            size > COMMENTS_CACHE_LIMIT
    }

    @Synchronized
    fun get(videoId: String): CachedComments? = entries[videoId]

    @Synchronized
    fun put(videoId: String, data: CachedComments) {
        entries[videoId] = data
    }
}

private data class ReplyThreadState(
    val expanded: Boolean = false,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val replies: List<SongComment> = emptyList(),
    val nextContinuation: String? = null,
    val failed: Boolean = false,
)

/**
 * Read-only YouTube / YouTube Music comments drawer with frosted glass material,
 * Top/Newest sorting, infinite pagination, expandable reply threads, and a clear
 * "Comments are turned off" state when disabled for the track.
 */
@OptIn(ExperimentalHazeMaterialsApi::class)
@Composable
internal fun CommentsSheet(
    song: Song,
    hazeState: HazeState,
    accentColor: Color?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val reduceDynamicBlur by PlayerSettings.reduceDynamicBlur.collectAsStateWithLifecycle()
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()
    val accent = accentColor ?: Color(0xFFFF4D6D)

    var drag by remember { mutableFloatStateOf(0f) }
    var sheetHeight by remember { mutableIntStateOf(0) }
    val offset by animateFloatAsState(
        targetValue = drag,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "commentsDrawerOffset",
    )
    val scrimAlpha = if (sheetHeight > 0) (1f - offset / sheetHeight).coerceIn(0f, 1f) else 1f
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }

    val dismissOnRelease: () -> Unit = {
        if (sheetHeight > 0 && drag > sheetHeight * DISMISS_DRAG_FRACTION) onDismiss() else drag = 0f
    }

    val drawerScroll = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (drag <= 0f || available.y >= 0f) return Offset.Zero
                val used = available.y.coerceAtLeast(-drag)
                drag += used
                return Offset(0f, used)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f) drag += available.y
                if (drag > 0f && available.y < 0f) {
                    val used = available.y.coerceAtLeast(-drag)
                    drag += used
                    return Offset(0f, used)
                }
                return available
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (drag <= 0f) return Velocity.Zero
                dismissOnRelease()
                return available
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity) = available
        }
    }

    val videoId = song.videoId
    var loading by remember(videoId) { mutableStateOf(CommentsCache.get(videoId) == null) }
    var loadingMore by remember(videoId) { mutableStateOf(false) }
    var failed by remember(videoId) { mutableStateOf(false) }
    var disabled by remember(videoId) { mutableStateOf(CommentsCache.get(videoId)?.disabled == true) }
    var comments by remember(videoId) { mutableStateOf(CommentsCache.get(videoId)?.comments.orEmpty()) }
    var totalCount by remember(videoId) { mutableStateOf(CommentsCache.get(videoId)?.totalCount) }
    var sortOptions by remember(videoId) { mutableStateOf(CommentsCache.get(videoId)?.sortOptions.orEmpty()) }
    var selectedSortIndex by remember(videoId) { mutableIntStateOf(CommentsCache.get(videoId)?.selectedSortIndex ?: 0) }
    var nextContinuation by remember(videoId) { mutableStateOf(CommentsCache.get(videoId)?.nextContinuation) }
    var retryNonce by remember(videoId) { mutableIntStateOf(0) }

    val replyStates = remember(videoId) { mutableStateMapOf<String, ReplyThreadState>() }
    val expandedCommentIds = remember(videoId) { mutableStateMapOf<String, Boolean>() }
    val listState = rememberLazyListState()

    fun cacheCurrent() {
        CommentsCache.put(
            videoId,
            CachedComments(
                comments = comments,
                totalCount = totalCount,
                sortOptions = sortOptions,
                selectedSortIndex = selectedSortIndex,
                nextContinuation = nextContinuation,
                disabled = disabled,
            ),
        )
    }

    LaunchedEffect(videoId, retryNonce) {
        if (retryNonce == 0 && CommentsCache.get(videoId) != null) return@LaunchedEffect
        loading = true
        failed = false
        disabled = false
        if (retryNonce > 0) {
            comments = emptyList()
            nextContinuation = null
            replyStates.clear()
        }
        when (val result = CommentsRepository.loadInitial(videoId)) {
            is CommentsResult.Loaded -> {
                comments = result.comments
                totalCount = result.totalCount
                sortOptions = result.sortOptions
                selectedSortIndex = result.sortOptions.indexOfFirst { it.selected }.coerceAtLeast(0)
                nextContinuation = result.nextContinuation
                disabled = false
                failed = false
                cacheCurrent()
            }
            CommentsResult.Disabled -> {
                comments = emptyList()
                nextContinuation = null
                disabled = true
                failed = false
                cacheCurrent()
            }
            is CommentsResult.Failed -> {
                failed = true
            }
        }
        loading = false
    }

    fun selectSort(index: Int) {
        val option = sortOptions.getOrNull(index) ?: return
        if (index == selectedSortIndex && !failed) return
        haptics.play(Haptic.Select)
        selectedSortIndex = index
        loading = true
        failed = false
        comments = emptyList()
        nextContinuation = null
        replyStates.clear()
        scope.launch {
            when (val result = CommentsRepository.loadContinuation(videoId, option.token)) {
                is CommentsResult.Loaded -> {
                    comments = result.comments
                    nextContinuation = result.nextContinuation
                    totalCount = result.totalCount ?: totalCount
                    sortOptions = sortOptions.mapIndexed { i, s -> s.copy(selected = i == index) }
                    disabled = false
                    cacheCurrent()
                    listState.scrollToItem(0)
                }
                CommentsResult.Disabled -> {
                    disabled = true
                    cacheCurrent()
                }
                is CommentsResult.Failed -> failed = true
            }
            loading = false
        }
    }

    fun loadMoreComments() {
        val token = nextContinuation ?: return
        if (loading || loadingMore || disabled) return
        loadingMore = true
        scope.launch {
            when (val result = CommentsRepository.loadContinuation(videoId, token)) {
                is CommentsResult.Loaded -> {
                    val existing = comments.mapTo(mutableSetOf()) { it.id }
                    val fresh = result.comments.filter { it.id !in existing }
                    comments = comments + fresh
                    nextContinuation = result.nextContinuation
                    cacheCurrent()
                }
                CommentsResult.Disabled -> Unit
                is CommentsResult.Failed -> Unit
            }
            loadingMore = false
        }
    }

    fun toggleReplies(comment: SongComment) {
        val token = comment.replyContinuation ?: return
        val current = replyStates[comment.id] ?: ReplyThreadState()
        if (current.expanded) {
            replyStates[comment.id] = current.copy(expanded = false)
            return
        }
        if (current.replies.isNotEmpty() && !current.failed) {
            replyStates[comment.id] = current.copy(expanded = true)
            return
        }
        replyStates[comment.id] = current.copy(expanded = true, loading = true, failed = false)
        scope.launch {
            val res = CommentsRepository.loadReplies(videoId, token)
            res.onSuccess { page ->
                replyStates[comment.id] = ReplyThreadState(
                    expanded = true,
                    loading = false,
                    replies = page.replies,
                    nextContinuation = page.nextContinuation,
                )
            }.onFailure {
                replyStates[comment.id] = current.copy(expanded = true, loading = false, failed = true)
            }
        }
    }

    fun loadMoreReplies(comment: SongComment) {
        val current = replyStates[comment.id] ?: return
        val token = current.nextContinuation ?: return
        if (current.loadingMore) return
        replyStates[comment.id] = current.copy(loadingMore = true)
        scope.launch {
            CommentsRepository.loadReplies(videoId, token)
                .onSuccess { page ->
                    val existing = current.replies.mapTo(mutableSetOf()) { it.id }
                    val fresh = page.replies.filter { it.id !in existing }
                    replyStates[comment.id] = current.copy(
                        loadingMore = false,
                        replies = current.replies + fresh,
                        nextContinuation = page.nextContinuation,
                    )
                }
                .onFailure {
                    replyStates[comment.id] = current.copy(loadingMore = false)
                }
        }
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
            info.totalItemsCount > 0 && lastVisible >= info.totalItemsCount - 4
        }
    }
    LaunchedEffect(shouldLoadMore, nextContinuation, loading, loadingMore) {
        if (shouldLoadMore && nextContinuation != null && !loading && !loadingMore) {
            loadMoreComments()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .containSheetGestures()
            .background(SCRIM_COLOR.copy(alpha = SCRIM_COLOR.alpha * scrimAlpha))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = shown,
            enter = slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it },
            exit = slideOutVertically(tween(180)) { it },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight(0.74f)
                    .widthIn(max = DRAWER_MAX_WIDTH)
                    .fillMaxWidth()
                    .onSizeChanged { sheetHeight = it.height }
                    .offset { IntOffset(0, offset.roundToInt()) }
                    .elasticMenuTouch(enabled = !reduceAnimation)
                    .clip(DRAWER_SHAPE)
                    .then(
                        if (reduceDynamicBlur) {
                            Modifier.background(Color(0xFF121212))
                        } else {
                            Modifier
                                .optimizedHazeEffect(
                                    state = hazeState,
                                    style = HazeMaterials.regular(Color(0xFF141414)),
                                )
                                .background(Color(0xFF121212).copy(alpha = 0.90f))
                        },
                    )
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = {},
                    )
                    .nestedScroll(drawerScroll)
                    .navigationBarsPadding(),
            ) {
                // Header drag handle + title + count + close button
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(sheetHeight) {
                            detectVerticalDragGestures(
                                onDragEnd = dismissOnRelease,
                                onDragCancel = { drag = 0f },
                            ) { _, delta ->
                                drag = (drag + delta).coerceAtLeast(0f)
                            }
                        }
                        .padding(horizontal = 18.dp)
                        .padding(top = 10.dp, bottom = if (sortOptions.size > 1 && !disabled) 8.dp else 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .padding(bottom = 12.dp)
                            .size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.25f)),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(Res.string.comments),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = Color.White,
                        )
                        if (!disabled && !totalCount.isNullOrBlank()) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = totalCount.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = Color.White.copy(alpha = 0.55f),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f))
                                .clickable {
                                    haptics.play(Haptic.Tap)
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(Res.string.comments_close),
                                tint = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    if (!disabled && sortOptions.size > 1) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            sortOptions.forEachIndexed { index, option ->
                                val selected = index == selectedSortIndex
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) accent.copy(alpha = 0.28f)
                                            else Color.White.copy(alpha = 0.08f),
                                        )
                                        .border(
                                            width = 0.8.dp,
                                            color = if (selected) accent.copy(alpha = 0.65f)
                                            else Color.White.copy(alpha = 0.10f),
                                            shape = CircleShape,
                                        )
                                        .clickable { selectSort(index) }
                                        .padding(horizontal = 14.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = option.title,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        ),
                                        color = if (selected) Color.White else Color.White.copy(alpha = 0.72f),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = Color.White.copy(alpha = 0.08f),
                )

                // Body
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    when {
                        loading -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(
                                    color = accent,
                                    strokeWidth = 2.5.dp,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                        disabled -> {
                            CommentsStatusState(
                                icon = Icons.Rounded.CommentsDisabled,
                                title = stringResource(Res.string.comments_turned_off),
                                subtitle = stringResource(Res.string.comments_turned_off_subtitle),
                                actionLabel = null,
                                accent = accent,
                                onAction = null,
                            )
                        }
                        failed -> {
                            CommentsStatusState(
                                icon = Icons.Rounded.Refresh,
                                title = stringResource(Res.string.comments_load_error),
                                subtitle = null,
                                actionLabel = stringResource(Res.string.retry),
                                accent = accent,
                                onAction = {
                                    haptics.play(Haptic.Tap)
                                    retryNonce++
                                },
                            )
                        }
                        comments.isEmpty() -> {
                            CommentsStatusState(
                                icon = Icons.Rounded.CommentsDisabled,
                                title = stringResource(Res.string.comments_empty),
                                subtitle = null,
                                actionLabel = null,
                                accent = accent,
                                onAction = null,
                            )
                        }
                        else -> {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 18.dp,
                                    end = 18.dp,
                                    top = 12.dp,
                                    bottom = 24.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                            ) {
                                items(comments, key = { it.id }) { comment ->
                                    val expanded = expandedCommentIds[comment.id] == true
                                    val replyState = replyStates[comment.id]
                                    CommentThreadItem(
                                        comment = comment,
                                        accent = accent,
                                        isTextExpanded = expanded,
                                        onToggleTextExpand = {
                                            expandedCommentIds[comment.id] = !expanded
                                        },
                                        replyState = replyState,
                                        onToggleReplies = {
                                            haptics.play(Haptic.Tap)
                                            toggleReplies(comment)
                                        },
                                        onLoadMoreReplies = {
                                            haptics.play(Haptic.Tap)
                                            loadMoreReplies(comment)
                                        },
                                        expandedCommentIds = expandedCommentIds,
                                    )
                                }

                                if (loadingMore) {
                                    item(key = "comments_footer_loader") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 12.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            CircularProgressIndicator(
                                                color = accent.copy(alpha = 0.85f),
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(22.dp),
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
    }
}

@Composable
private fun CommentsStatusState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String?,
    actionLabel: String?,
    accent: Color,
    onAction: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.65f),
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White.copy(alpha = 0.92f),
            textAlign = TextAlign.Center,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.52f),
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.25f))
                    .border(0.8.dp, accent.copy(alpha = 0.55f), CircleShape)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 20.dp, vertical = 9.dp),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun CommentThreadItem(
    comment: SongComment,
    accent: Color,
    isTextExpanded: Boolean,
    onToggleTextExpand: () -> Unit,
    replyState: ReplyThreadState?,
    onToggleReplies: () -> Unit,
    onLoadMoreReplies: () -> Unit,
    expandedCommentIds: MutableMap<String, Boolean>,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        CommentRow(
            comment = comment,
            accent = accent,
            avatarSize = 34.dp,
            expanded = isTextExpanded,
            onToggleExpand = onToggleTextExpand,
        )

        if (comment.replyContinuation != null) {
            val isExpanded = replyState?.expanded == true
            val repliesLabel = when {
                isExpanded -> stringResource(Res.string.comments_hide_replies)
                comment.replyCount == 1 -> stringResource(Res.string.comments_view_replies_one)
                comment.replyCount > 1 -> stringResource(Res.string.comments_view_replies, comment.replyCount)
                else -> stringResource(Res.string.comments_view_replies_generic)
            }
            Row(
                modifier = Modifier
                    .padding(start = 44.dp, top = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleReplies)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = accent.copy(alpha = 0.92f),
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = repliesLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = accent.copy(alpha = 0.92f),
                )
            }

            if (isExpanded && replyState != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 46.dp, top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when {
                        replyState.loading -> {
                            CircularProgressIndicator(
                                color = accent.copy(alpha = 0.8f),
                                strokeWidth = 2.dp,
                                modifier = Modifier
                                    .padding(vertical = 4.dp)
                                    .size(18.dp),
                            )
                        }
                        replyState.failed -> {
                            Text(
                                text = stringResource(Res.string.comments_load_error),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.55f),
                            )
                        }
                        else -> {
                            replyState.replies.forEach { reply ->
                                val replyExpanded = expandedCommentIds[reply.id] == true
                                CommentRow(
                                    comment = reply,
                                    accent = accent,
                                    avatarSize = 26.dp,
                                    expanded = replyExpanded,
                                    onToggleExpand = { expandedCommentIds[reply.id] = !replyExpanded },
                                )
                            }
                            if (replyState.loadingMore) {
                                CircularProgressIndicator(
                                    color = accent.copy(alpha = 0.8f),
                                    strokeWidth = 2.dp,
                                    modifier = Modifier
                                        .padding(vertical = 2.dp)
                                        .size(16.dp),
                                )
                            } else if (replyState.nextContinuation != null) {
                                Text(
                                    text = stringResource(Res.string.comments_show_more_replies),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = accent.copy(alpha = 0.92f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(onClick = onLoadMoreReplies)
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentRow(
    comment: SongComment,
    accent: Color,
    avatarSize: androidx.compose.ui.unit.Dp,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
) {
    var hasOverflow by remember(comment.id) { mutableStateOf(false) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(avatarSize)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            if (!comment.avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = comment.avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
            } else {
                Text(
                    text = comment.author.removePrefix("@").take(1).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White.copy(alpha = 0.80f),
                )
            }
        }

        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            if (comment.isPinned) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(bottom = 2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(11.dp),
                    )
                    Text(
                        text = stringResource(Res.string.comments_pinned),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.55f),
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val authorModifier = if (comment.isCreator) {
                    Modifier
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.28f))
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                } else {
                    Modifier
                }
                Text(
                    text = comment.author,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (comment.isCreator) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = if (comment.isCreator) Color.White else Color.White.copy(alpha = 0.68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = authorModifier.weight(1f, fill = false),
                )
                if (comment.isVerified) {
                    Icon(
                        imageVector = Icons.Rounded.Verified,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.65f),
                        modifier = Modifier.size(12.dp),
                    )
                }
                if (!comment.publishedTime.isNullOrBlank()) {
                    Text(
                        text = "· ${comment.publishedTime}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.44f),
                        maxLines = 1,
                    )
                }
            }

            Spacer(Modifier.height(3.dp))

            Text(
                text = comment.text,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                ),
                color = Color.White.copy(alpha = 0.92f),
                maxLines = if (expanded) Int.MAX_VALUE else 4,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = { result ->
                    if (!expanded && result.hasVisualOverflow) hasOverflow = true
                },
                modifier = if (hasOverflow || expanded) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onToggleExpand,
                    )
                } else {
                    Modifier
                },
            )

            if (hasOverflow || expanded) {
                Text(
                    text = stringResource(
                        if (expanded) Res.string.comments_show_less else Res.string.comments_read_more,
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = Color.White.copy(alpha = 0.52f),
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onToggleExpand,
                        ),
                )
            }

            val likeCount = comment.likeCount
            if (!likeCount.isNullOrBlank() || comment.isHearted) {
                Row(
                    modifier = Modifier.padding(top = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (!likeCount.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ThumbUp,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.48f),
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = likeCount,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.55f),
                            )
                        }
                    }
                    if (comment.isHearted) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = null,
                            tint = Color(0xFFFF2D55).copy(alpha = 0.90f),
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }
        }
    }
}
