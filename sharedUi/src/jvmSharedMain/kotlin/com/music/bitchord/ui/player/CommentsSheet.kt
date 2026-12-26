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
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import com.music.bitchord.data.model.ROW_ART_PX
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.model.artworkAt
import com.music.bitchord.sharedui.resources.Res
import com.music.bitchord.sharedui.resources.comments
import com.music.bitchord.sharedui.resources.comments_close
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

private val SHEET_BASE_COLOR = Color(0xFF0D0E12)
private val SHEET_SHAPE = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val COMMENT_CARD_SHAPE = RoundedCornerShape(18.dp)
private val AVATAR_FALLBACK_PALETTE = listOf(
    Color(0xFF5B6BFF) to Color(0xFF8B5CF6),
    Color(0xFFFF4D6D) to Color(0xFFFF8FA3),
    Color(0xFF00B4D8) to Color(0xFF48CAE4),
    Color(0xFFF59E0B) to Color(0xFFFBBF24),
    Color(0xFF10B981) to Color(0xFF34D399),
    Color(0xFFEC4899) to Color(0xFFF472B6),
)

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
 * Read-only YouTube / YouTube Music comments drawer styled with YouPlay's layered
 * frosted glass, dynamic artwork tinting, shimmer placeholders, threaded reply rails,
 * and spring-based motion.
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
        animationSpec = spring(
            dampingRatio = 0.85f,
            stiffness = Spring.StiffnessMediumLow,
        ),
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

    val rimBrush = remember(accent) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.22f),
                accent.copy(alpha = 0.14f),
                Color.White.copy(alpha = 0.05f),
            ),
        )
    }
    val topGlowBrush = remember(accent) {
        Brush.verticalGradient(
            colors = listOf(
                accent.copy(alpha = 0.18f),
                accent.copy(alpha = 0.04f),
                Color.Transparent,
            ),
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .containSheetGestures()
            .background(Color.Black.copy(alpha = 0.56f * scrimAlpha))
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        AnimatedVisibility(
            visible = shown,
            enter = if (reduceAnimation) {
                fadeIn(tween(140))
            } else {
                slideInVertically(
                    animationSpec = spring(
                        dampingRatio = 0.84f,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                ) { it } + fadeIn(tween(180))
            },
            exit = if (reduceAnimation) {
                fadeOut(tween(120))
            } else {
                slideOutVertically(tween(200, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(160))
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxHeight(0.76f)
                    .widthIn(max = DRAWER_MAX_WIDTH)
                    .fillMaxWidth()
                    .onSizeChanged { sheetHeight = it.height }
                    .offset { IntOffset(0, offset.roundToInt()) }
                    .elasticMenuTouch(enabled = !reduceAnimation)
                    .clip(SHEET_SHAPE)
                    .then(
                        if (reduceDynamicBlur) {
                            Modifier.background(SHEET_BASE_COLOR)
                        } else {
                            Modifier
                                .optimizedHazeEffect(
                                    state = hazeState,
                                    style = HazeMaterials.regular(SHEET_BASE_COLOR),
                                )
                                .background(SHEET_BASE_COLOR.copy(alpha = 0.84f))
                        },
                    )
                    .background(topGlowBrush)
                    .border(width = 1.dp, brush = rimBrush, shape = SHEET_SHAPE)
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = {},
                    )
                    .nestedScroll(drawerScroll)
                    .navigationBarsPadding(),
            ) {
                // Header: drag handle + mini artwork + title/count pill + song meta + close button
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
                        .padding(horizontal = 16.dp)
                        .padding(top = 10.dp, bottom = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .padding(bottom = 14.dp)
                            .size(width = 40.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.28f)),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Mini track artwork chip for immediate context
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(10.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            val artUrl = remember(song.thumbnailUrl) { song.artworkAt(ROW_ART_PX) }
                            if (!artUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = artUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.55f),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        Spacer(Modifier.width(11.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = stringResource(Res.string.comments),
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    color = Color.White,
                                )
                                if (!disabled && !totalCount.isNullOrBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(accent.copy(alpha = 0.20f))
                                            .border(0.7.dp, accent.copy(alpha = 0.42f), CircleShape)
                                            .padding(horizontal = 8.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            text = totalCount.orEmpty(),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            color = Color.White.copy(alpha = 0.92f),
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = listOfNotNull(
                                    song.title.takeIf { it.isNotBlank() },
                                    song.artist.takeIf { it.isNotBlank() },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                color = Color.White.copy(alpha = 0.52f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Spacer(Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f))
                                .border(0.8.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                                .clickable {
                                    haptics.play(Haptic.Tap)
                                    onDismiss()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(Res.string.comments_close),
                                tint = Color.White.copy(alpha = 0.88f),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    // Segmented glass sort control
                    if (!disabled && sortOptions.size > 1) {
                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.055f))
                                .border(0.8.dp, Color.White.copy(alpha = 0.09f), CircleShape)
                                .padding(3.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            sortOptions.forEachIndexed { index, option ->
                                val selected = index == selectedSortIndex
                                val bg by animateColorAsState(
                                    targetValue = if (selected) accent.copy(alpha = 0.30f) else Color.Transparent,
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                    label = "sortPillBg",
                                )
                                val borderColor by animateColorAsState(
                                    targetValue = if (selected) accent.copy(alpha = 0.60f) else Color.Transparent,
                                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                    label = "sortPillBorder",
                                )
                                val textColor by animateColorAsState(
                                    targetValue = if (selected) Color.White else Color.White.copy(alpha = 0.62f),
                                    animationSpec = tween(180),
                                    label = "sortPillText",
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(CircleShape)
                                        .background(bg)
                                        .border(0.8.dp, borderColor, CircleShape)
                                        .clickable { selectSort(index) }
                                        .padding(vertical = 7.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = option.title,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 12.5.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        ),
                                        color = textColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }

                // Subtle hairline fade separator
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.12f),
                                    accent.copy(alpha = 0.22f),
                                    Color.White.copy(alpha = 0.12f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )

                // Body
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    when {
                        loading -> {
                            CommentsShimmerList(reduceAnimation = reduceAnimation)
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
                                    start = 14.dp,
                                    end = 14.dp,
                                    top = 12.dp,
                                    bottom = 26.dp,
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(comments, key = { it.id }) { comment ->
                                    val expanded = expandedCommentIds[comment.id] == true
                                    val replyState = replyStates[comment.id]
                                    CommentThreadCard(
                                        comment = comment,
                                        accent = accent,
                                        reduceAnimation = reduceAnimation,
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
                                                .padding(vertical = 14.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            CircularProgressIndicator(
                                                color = accent.copy(alpha = 0.9f),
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
private fun CommentsShimmerList(reduceAnimation: Boolean) {
    val shimmerAlpha = if (reduceAnimation) {
        0.08f
    } else {
        val transition = rememberInfiniteTransition(label = "commentsShimmer")
        val value by transition.animateFloat(
            initialValue = 0.05f,
            targetValue = 0.14f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "commentsShimmerAlpha",
        )
        value
    }
    val fill = Color.White.copy(alpha = shimmerAlpha)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        repeat(5) { idx ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(COMMENT_CARD_SHAPE)
                    .background(Color.White.copy(alpha = 0.035f))
                    .border(0.7.dp, Color.White.copy(alpha = 0.06f), COMMENT_CARD_SHAPE)
                    .padding(13.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(fill),
                )
                Spacer(Modifier.width(11.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            Modifier
                                .width(if (idx % 2 == 0) 96.dp else 124.dp)
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(fill),
                        )
                        Box(
                            Modifier
                                .width(42.dp)
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(fill),
                        )
                    }
                    Box(
                        Modifier
                            .fillMaxWidth(if (idx % 3 == 0) 0.92f else 0.78f)
                            .height(11.dp)
                            .clip(CircleShape)
                            .background(fill),
                    )
                    if (idx % 2 == 0) {
                        Box(
                            Modifier
                                .fillMaxWidth(0.55f)
                                .height(11.dp)
                                .clip(CircleShape)
                                .background(fill),
                        )
                    }
                    Box(
                        Modifier
                            .padding(top = 2.dp)
                            .width(48.dp)
                            .height(18.dp)
                            .clip(CircleShape)
                            .background(fill),
                    )
                }
            }
        }
    }
}

@Composable
private fun CommentsStatusState(
    icon: ImageVector,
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
                .size(84.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.08f))
                .border(0.8.dp, accent.copy(alpha = 0.16f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.07f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.12f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.80f),
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            color = Color.White.copy(alpha = 0.94f),
            textAlign = TextAlign.Center,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = Color.White.copy(alpha = 0.54f),
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.28f))
                    .border(1.dp, accent.copy(alpha = 0.62f), CircleShape)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 24.dp, vertical = 10.dp),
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
private fun CommentThreadCard(
    comment: SongComment,
    accent: Color,
    reduceAnimation: Boolean,
    isTextExpanded: Boolean,
    onToggleTextExpand: () -> Unit,
    replyState: ReplyThreadState?,
    onToggleReplies: () -> Unit,
    onLoadMoreReplies: () -> Unit,
    expandedCommentIds: MutableMap<String, Boolean>,
) {
    val highlighted = comment.isPinned || comment.isCreator
    val cardBackground = if (highlighted) {
        Brush.linearGradient(
            listOf(
                accent.copy(alpha = 0.14f),
                Color.White.copy(alpha = 0.05f),
            ),
        )
    } else {
        Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.052f),
                Color.White.copy(alpha = 0.032f),
            ),
        )
    }
    val cardBorderColor = if (highlighted) {
        accent.copy(alpha = 0.30f)
    } else {
        Color.White.copy(alpha = 0.075f)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(COMMENT_CARD_SHAPE)
            .background(cardBackground)
            .border(0.8.dp, cardBorderColor, COMMENT_CARD_SHAPE)
            .padding(horizontal = 13.dp, vertical = 12.dp),
    ) {
        CommentContentRow(
            comment = comment,
            accent = accent,
            avatarSize = 36.dp,
            reduceAnimation = reduceAnimation,
            expanded = isTextExpanded,
            onToggleExpand = onToggleTextExpand,
        )

        val replyContinuation = comment.replyContinuation
        if (replyContinuation != null) {
            val isExpanded = replyState?.expanded == true
            val repliesLabel = when {
                isExpanded -> stringResource(Res.string.comments_hide_replies)
                comment.replyCount == 1 -> stringResource(Res.string.comments_view_replies_one)
                comment.replyCount > 1 -> stringResource(Res.string.comments_view_replies, comment.replyCount)
                else -> stringResource(Res.string.comments_view_replies_generic)
            }
            val chevronRotation by animateFloatAsState(
                targetValue = if (isExpanded) 180f else 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                label = "replyChevronRotation",
            )

            Row(
                modifier = Modifier
                    .padding(start = 46.dp, top = 8.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = if (isExpanded) 0.22f else 0.13f))
                    .border(
                        width = 0.7.dp,
                        color = accent.copy(alpha = if (isExpanded) 0.48f else 0.30f),
                        shape = CircleShape,
                    )
                    .clickable(onClick = onToggleReplies)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier
                        .size(15.dp)
                        .rotate(chevronRotation),
                )
                Text(
                    text = repliesLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White.copy(alpha = 0.92f),
                )
            }

            AnimatedVisibility(
                visible = isExpanded && replyState != null,
                enter = if (reduceAnimation) {
                    fadeIn(tween(120))
                } else {
                    expandVertically(
                        animationSpec = spring(
                            dampingRatio = 0.85f,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ) + fadeIn(tween(180))
                },
                exit = if (reduceAnimation) {
                    fadeOut(tween(100))
                } else {
                    shrinkVertically(tween(180)) + fadeOut(tween(120))
                },
            ) {
                val state = replyState ?: return@AnimatedVisibility
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(start = 17.dp, top = 10.dp),
                ) {
                    // Subtle vertical thread rail connecting replies to the parent avatar
                    Box(
                        modifier = Modifier
                            .width(1.5.dp)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        accent.copy(alpha = 0.45f),
                                        Color.White.copy(alpha = 0.14f),
                                        Color.Transparent,
                                    ),
                                ),
                            ),
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        when {
                            state.loading -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(vertical = 4.dp),
                                ) {
                                    CircularProgressIndicator(
                                        color = accent.copy(alpha = 0.85f),
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                            state.failed -> {
                                Text(
                                    text = stringResource(Res.string.comments_load_error),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.55f),
                                )
                            }
                            else -> {
                                state.replies.forEach { reply ->
                                    val replyExpanded = expandedCommentIds[reply.id] == true
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color.White.copy(alpha = 0.035f))
                                            .padding(horizontal = 10.dp, vertical = 9.dp),
                                    ) {
                                        CommentContentRow(
                                            comment = reply,
                                            accent = accent,
                                            avatarSize = 26.dp,
                                            reduceAnimation = reduceAnimation,
                                            expanded = replyExpanded,
                                            onToggleExpand = { expandedCommentIds[reply.id] = !replyExpanded },
                                        )
                                    }
                                }
                                if (state.loadingMore) {
                                    CircularProgressIndicator(
                                        color = accent.copy(alpha = 0.85f),
                                        strokeWidth = 2.dp,
                                        modifier = Modifier
                                            .padding(vertical = 2.dp)
                                            .size(16.dp),
                                    )
                                } else if (state.nextContinuation != null) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(accent.copy(alpha = 0.14f))
                                            .border(0.7.dp, accent.copy(alpha = 0.30f), CircleShape)
                                            .clickable(onClick = onLoadMoreReplies)
                                            .padding(horizontal = 12.dp, vertical = 5.dp),
                                    ) {
                                        Text(
                                            text = stringResource(Res.string.comments_show_more_replies),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.SemiBold,
                                            ),
                                            color = Color.White.copy(alpha = 0.90f),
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

@Composable
private fun CommentContentRow(
    comment: SongComment,
    accent: Color,
    avatarSize: Dp,
    reduceAnimation: Boolean,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
) {
    var hasOverflow by remember(comment.id) { mutableStateOf(false) }
    val avatarUrl = comment.avatarUrl
    val publishedTime = comment.publishedTime
    val likeCount = comment.likeCount

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        val avatarBorder = if (comment.isCreator) {
            Modifier.border(1.5.dp, accent.copy(alpha = 0.85f), CircleShape)
        } else {
            Modifier.border(0.8.dp, Color.White.copy(alpha = 0.14f), CircleShape)
        }
        val fallbackColors = remember(comment.author) {
            AVATAR_FALLBACK_PALETTE[(comment.author.hashCode() and Int.MAX_VALUE) % AVATAR_FALLBACK_PALETTE.size]
        }

        Box(
            modifier = Modifier
                .size(avatarSize)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(fallbackColors.first, fallbackColors.second)))
                .then(avatarBorder),
            contentAlignment = Alignment.Center,
        ) {
            if (!avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                )
            } else {
                Text(
                    text = comment.author.removePrefix("@").take(1).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = if (avatarSize > 30.dp) 13.sp else 11.sp,
                    ),
                    color = Color.White,
                )
            }
        }

        Spacer(Modifier.width(10.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (reduceAnimation) Modifier else Modifier.animateContentSize(
                        animationSpec = spring(
                            dampingRatio = 0.86f,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    ),
                ),
        ) {
            if (comment.isPinned) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .padding(bottom = 5.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.18f))
                        .border(0.6.dp, accent.copy(alpha = 0.36f), CircleShape)
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(10.dp),
                    )
                    Text(
                        text = stringResource(Res.string.comments_pinned),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color.White.copy(alpha = 0.88f),
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                val authorModifier = if (comment.isCreator) {
                    Modifier
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.32f))
                        .border(0.6.dp, accent.copy(alpha = 0.55f), CircleShape)
                        .padding(horizontal = 7.dp, vertical = 1.5.dp)
                } else {
                    Modifier
                }
                Text(
                    text = comment.author,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 12.5.sp,
                        fontWeight = if (comment.isCreator) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = if (comment.isCreator) Color.White else Color.White.copy(alpha = 0.78f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = authorModifier.weight(1f, fill = false),
                )
                if (comment.isVerified) {
                    Icon(
                        imageVector = Icons.Rounded.Verified,
                        contentDescription = null,
                        tint = accent.copy(alpha = 0.90f),
                        modifier = Modifier.size(13.dp),
                    )
                }
                if (!publishedTime.isNullOrBlank()) {
                    Text(
                        text = "· $publishedTime",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = Color.White.copy(alpha = 0.44f),
                        maxLines = 1,
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            Text(
                text = comment.text,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.8.sp,
                    lineHeight = 19.5.sp,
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
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = accent.copy(alpha = 0.92f),
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onToggleExpand,
                        ),
                )
            }

            if (!likeCount.isNullOrBlank() || comment.isHearted) {
                Row(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!likeCount.isNullOrBlank()) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.07f))
                                .border(0.6.dp, Color.White.copy(alpha = 0.09f), CircleShape)
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ThumbUp,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.65f),
                                modifier = Modifier.size(11.5.dp),
                            )
                            Text(
                                text = likeCount,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                color = Color.White.copy(alpha = 0.78f),
                            )
                        }
                    }
                    if (comment.isHearted) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0xFFFF2D55).copy(alpha = 0.16f))
                                .border(0.6.dp, Color(0xFFFF2D55).copy(alpha = 0.36f), CircleShape)
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = null,
                                tint = Color(0xFFFF4D6D),
                                modifier = Modifier.size(11.5.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
