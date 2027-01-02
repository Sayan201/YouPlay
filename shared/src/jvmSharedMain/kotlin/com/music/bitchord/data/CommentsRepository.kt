/*
 * Copyright (C) 2026-2027 YouPlay contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.music.bitchord.data

import com.music.bitchord.data.innertube.Innertube
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

data class CommentSortOption(
    val title: String,
    val token: String,
    val selected: Boolean,
)

data class SongComment(
    val id: String,
    val author: String,
    val avatarUrl: String?,
    val text: String,
    val publishedTime: String? = null,
    val likeCount: String? = null,
    val replyCount: Int = 0,
    val replyContinuation: String? = null,
    val isVerified: Boolean = false,
    val isCreator: Boolean = false,
    val isPinned: Boolean = false,
    val isHearted: Boolean = false,
    val creatorName: String? = null,
)

sealed interface CommentsResult {
    data class Loaded(
        val comments: List<SongComment>,
        val totalCount: String?,
        val sortOptions: List<CommentSortOption>,
        val nextContinuation: String?,
    ) : CommentsResult

    data object Disabled : CommentsResult

    data class Failed(val message: String? = null) : CommentsResult
}

data class CommentRepliesResult(
    val replies: List<SongComment>,
    val nextContinuation: String?,
)

/**
 * Read-only YouTube / YouTube Music comments via InnerTube `WEB` `/youtubei/v1/next`.
 * Works signed out or signed in; no cookies or auth headers required.
 */
object CommentsRepository {
    private const val NEXT_URL = "https://www.youtube.com/youtubei/v1/next?prettyPrint=false"
    private const val WEB_CLIENT_VERSION = "2.20250101.00.00"
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val videoIdPattern = Regex("[A-Za-z0-9_-]{11}")

    private val json = Json { ignoreUnknownKeys = true }

    private val client = HttpClient(OkHttp) {
        engine { preconfigured = Http.client }
        install(HttpTimeout) { requestTimeoutMillis = 15_000 }
    }

    suspend fun loadInitial(videoId: String): CommentsResult = withContext(Dispatchers.IO) {
        if (!videoIdPattern.matches(videoId)) return@withContext CommentsResult.Disabled
        try {
            val watchNext = postNext(
                refererVideoId = videoId,
                body = buildJsonObject {
                    putContext()
                    put("videoId", videoId)
                },
            )
            val initial = CommentsParser.parseInitial(watchNext)
            if (initial.disabled || initial.continuation == null) {
                return@withContext CommentsResult.Disabled
            }
            val pageJson = postNext(
                refererVideoId = videoId,
                body = buildJsonObject {
                    putContext()
                    put("continuation", initial.continuation)
                },
            )
            when (val page = CommentsParser.parsePage(pageJson, isReplyPage = false)) {
                is CommentsResult.Loaded -> page.copy(
                    totalCount = page.totalCount ?: initial.totalCount,
                    sortOptions = initial.sortOptions.ifEmpty { page.sortOptions },
                )
                CommentsResult.Disabled -> CommentsResult.Disabled
                is CommentsResult.Failed -> page
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CommentsResult.Failed(e.message)
        }
    }

    suspend fun loadContinuation(
        videoId: String,
        token: String,
    ): CommentsResult = withContext(Dispatchers.IO) {
        try {
            val pageJson = postNext(
                refererVideoId = videoId,
                body = buildJsonObject {
                    putContext()
                    put("continuation", token)
                },
            )
            CommentsParser.parsePage(pageJson, isReplyPage = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CommentsResult.Failed(e.message)
        }
    }

    suspend fun loadReplies(
        videoId: String,
        token: String,
    ): Result<CommentRepliesResult> = withContext(Dispatchers.IO) {
        try {
            val pageJson = postNext(
                refererVideoId = videoId,
                body = buildJsonObject {
                    putContext()
                    put("continuation", token)
                },
            )
            Result.success(CommentsParser.parseReplies(pageJson))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun postNext(refererVideoId: String, body: JsonObject): JsonObject {
        val response = client.post(NEXT_URL) {
            contentType(ContentType.Application.Json)
            header("User-Agent", USER_AGENT)
            header("Origin", "https://www.youtube.com")
            header("Referer", "https://www.youtube.com/watch?v=$refererVideoId")
            header("Cookie", "SOCS=CAI")
            setBody(body.toString())
        }
        check(response.status.value in 200..299) { "HTTP ${response.status.value}" }
        return json.parseToJsonElement(response.bodyAsText()).jsonObject
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putContext() {
        putJsonObject("context") {
            putJsonObject("client") {
                put("clientName", "WEB")
                put("clientVersion", WEB_CLIENT_VERSION)
                put("hl", Innertube.currentLanguage)
            }
        }
    }
}

internal object CommentsParser {
    private const val COMMENTS_PANEL_ID = "engagement-panel-comments-section"
    private const val COMMENTS_SECTION_ID = "comment-item-section"

    data class InitialInfo(
        val continuation: String? = null,
        val totalCount: String? = null,
        val sortOptions: List<CommentSortOption> = emptyList(),
        val disabled: Boolean = false,
    )

    fun parseInitial(root: JsonObject): InitialInfo {
        val panel = root.arr("engagementPanels").firstNotNullOfOrNull { el ->
            el.objOrNull()?.objOrNull("engagementPanelSectionListRenderer")?.takeIf { p ->
                p.str("panelIdentifier") == COMMENTS_PANEL_ID || p.str("targetId") == COMMENTS_PANEL_ID
            }
        }
        val header = panel?.objOrNull("header")?.objOrNull("engagementPanelTitleHeaderRenderer")
        val totalCount = header?.get("contextualInfo")?.text()?.takeIf { it.any(Char::isDigit) }
        val sortOptions = header?.objOrNull("menu")
            ?.objOrNull("sortFilterSubMenuRenderer")
            ?.arr("subMenuItems")
            ?.mapNotNull { item ->
                val obj = item.objOrNull() ?: return@mapNotNull null
                val title = obj.str("title")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val token = obj.objOrNull("serviceEndpoint")
                    ?.objOrNull("continuationCommand")
                    ?.str("token")
                    ?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                CommentSortOption(
                    title = title,
                    token = token,
                    selected = obj.bool("selected") == true,
                )
            }.orEmpty()

        val panelSections = panel?.objOrNull("content")
            ?.objOrNull("sectionListRenderer")
            ?.arr("contents")
            ?.mapNotNull { it.objOrNull()?.objOrNull("itemSectionRenderer") }
            .orEmpty()

        val fallbackSections = root.objOrNull("contents")
            ?.objOrNull("twoColumnWatchNextResults")
            ?.objOrNull("results")
            ?.objOrNull("results")
            ?.arr("contents")
            ?.mapNotNull {
                it.objOrNull()?.objOrNull("itemSectionRenderer")
                    ?.takeIf { sec -> sec.str("sectionIdentifier") == COMMENTS_SECTION_ID }
            }.orEmpty()

        val sections = panelSections.ifEmpty { fallbackSections }
        var continuation: String? = null
        var sawDisabledMessage = false

        for (section in sections) {
            for (content in section.arr("contents")) {
                val obj = content.objOrNull() ?: continue
                if (continuation == null) {
                    continuation = obj.objOrNull("continuationItemRenderer")?.continuationToken()
                }
                val message = obj.objOrNull("messageRenderer")
                if (message != null && message.looksDisabledMessage()) {
                    sawDisabledMessage = true
                }
            }
        }

        if (continuation == null) {
            val panelMessage = panel?.findFirst("messageRenderer")
            if (panelMessage != null && panelMessage.looksDisabledMessage()) {
                sawDisabledMessage = true
            }
        }

        return InitialInfo(
            continuation = continuation ?: sortOptions.firstOrNull { it.selected }?.token
                ?: sortOptions.firstOrNull()?.token,
            totalCount = totalCount,
            sortOptions = sortOptions,
            disabled = sawDisabledMessage || (continuation == null && sortOptions.isEmpty()),
        )
    }

    fun parsePage(root: JsonObject, isReplyPage: Boolean): CommentsResult {
        val mutations = root.extractEntityPayloads()
        val items = root.continuationItems(preferBody = !isReplyPage)

        var totalCount: String? = null
        var sortOptions: List<CommentSortOption> = emptyList()
        var sawDisabledMessage = false
        val comments = mutableListOf<SongComment>()
        var nextContinuation: String? = null

        val headerItems = root.headerContinuationItems()
        for (item in headerItems) {
            val hdr = item.objOrNull("commentsHeaderRenderer") ?: continue
            totalCount = totalCount ?: hdr["countText"]?.text()?.takeIf { it.any(Char::isDigit) }
            if (sortOptions.isEmpty()) {
                sortOptions = hdr.objOrNull("sortMenu")
                    ?.objOrNull("sortFilterSubMenuRenderer")
                    ?.arr("subMenuItems")
                    ?.mapNotNull { sub ->
                        val obj = sub.objOrNull() ?: return@mapNotNull null
                        val title = obj.str("title")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                        val token = obj.objOrNull("serviceEndpoint")
                            ?.objOrNull("continuationCommand")
                            ?.str("token")
                            ?.takeIf { it.isNotBlank() }
                            ?: return@mapNotNull null
                        CommentSortOption(title, token, obj.bool("selected") == true)
                    }.orEmpty()
            }
        }

        for (item in items) {
            val message = item.objOrNull("messageRenderer")
            if (message != null && message.looksDisabledMessage()) {
                sawDisabledMessage = true
                continue
            }

            item.objOrNull("continuationItemRenderer")?.continuationToken()?.let { tok ->
                nextContinuation = tok
                return@let
            }

            val parsed = parseCommentItem(item, mutations)
            if (parsed != null) {
                comments += parsed
            }
        }

        if (comments.isEmpty() && sawDisabledMessage) {
            return CommentsResult.Disabled
        }

        return CommentsResult.Loaded(
            comments = comments,
            totalCount = totalCount,
            sortOptions = sortOptions,
            nextContinuation = nextContinuation,
        )
    }

    fun parseReplies(root: JsonObject): CommentRepliesResult {
        val mutations = root.extractEntityPayloads()
        val items = root.continuationItems(preferBody = true)
        val replies = mutableListOf<SongComment>()
        var nextContinuation: String? = null

        for (item in items) {
            item.objOrNull("continuationItemRenderer")?.continuationToken()?.let { tok ->
                nextContinuation = tok
                return@let
            }
            parseCommentItem(item, mutations)?.let { replies += it }
        }

        return CommentRepliesResult(replies = replies, nextContinuation = nextContinuation)
    }

    private fun parseCommentItem(item: JsonObject, entities: EntityMaps): SongComment? {
        // Modern format: top-level commentThreadRenderer wraps commentViewModel twice;
        // reply items wrap commentViewModel once.
        val thread = item.objOrNull("commentThreadRenderer")
        val cvmOuter = thread?.objOrNull("commentViewModel") ?: item.objOrNull("commentViewModel")
        val cvm = cvmOuter?.objOrNull("commentViewModel") ?: cvmOuter

        val repliesObj = thread?.objOrNull("replies")?.objOrNull("commentRepliesRenderer")
        val replyContinuation = repliesObj?.arr("contents")
            ?.firstNotNullOfOrNull { it.objOrNull()?.objOrNull("continuationItemRenderer")?.continuationToken() }
            ?: repliesObj?.objOrNull("viewReplies")
                ?.objOrNull("buttonRenderer")
                ?.objOrNull("command")
                ?.objOrNull("continuationCommand")
                ?.str("token")
                ?.takeIf { it.isNotBlank() }

        if (cvm != null) {
            val commentKey = cvm.str("commentKey")
            val payload = commentKey?.let { entities.comments[it] }
            if (payload != null) {
                val props = payload.objOrNull("properties")
                val author = payload.objOrNull("author")
                val toolbar = payload.objOrNull("toolbar")
                val id = props?.str("commentId") ?: cvm.str("commentId") ?: commentKey
                val contentText = props?.objOrNull("content")?.str("content")?.trim().orEmpty()
                if (contentText.isEmpty()) return null

                val toolbarStateKey = cvm.str("toolbarStateKey") ?: props?.str("toolbarStateKey")
                val toolbarState = toolbarStateKey?.let { entities.toolbarStates[it] }
                val isHearted = toolbarState?.str("heartState") == "TOOLBAR_HEART_STATE_HEARTED"
                val creatorName = toolbar?.str("heartActiveTooltip")
                    ?.substringAfter(" by ", missingDelimiterValue = "")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }

                val rawLikes = toolbar?.str("likeCountNotliked")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                val replyCount = parseCompactInt(toolbar?.str("replyCount"))

                return SongComment(
                    id = id,
                    author = author?.str("displayName")?.takeIf { it.isNotBlank() } ?: "Unknown",
                    avatarUrl = author?.str("avatarThumbnailUrl")?.normalizeUrl(),
                    text = contentText,
                    publishedTime = props?.str("publishedTime")?.takeIf { it.isNotBlank() },
                    likeCount = rawLikes,
                    replyCount = replyCount,
                    replyContinuation = replyContinuation,
                    isVerified = author?.bool("isVerified") == true || author?.bool("isArtist") == true,
                    isCreator = author?.bool("isCreator") == true,
                    isPinned = cvm.str("pinnedText")?.isNotBlank() == true,
                    isHearted = isHearted,
                    creatorName = creatorName,
                )
            }
        }

        // Legacy fallback: commentRenderer inside thread or item.
        val legacy = thread?.objOrNull("comment")?.objOrNull("commentRenderer")
            ?: item.objOrNull("commentRenderer")
            ?: return null
        val contentText = legacy["contentText"]?.text()?.trim().orEmpty()
        if (contentText.isEmpty()) return null
        val id = legacy.str("commentId") ?: return null
        val avatarUrl = legacy.objOrNull("authorThumbnail")
            ?.arr("thumbnails")
            ?.lastOrNull()
            ?.objOrNull()
            ?.str("url")
            ?.normalizeUrl()
        val rawLikes = legacy["voteCount"]?.text()?.trim()?.takeIf { it.isNotEmpty() }
        val replyCount = (legacy["replyCount"] as? JsonPrimitive)?.intOrNull ?: 0
        val hasVerifiedBadge = legacy.arr("authorCommentBadge").isNotEmpty() ||
            legacy.objOrNull("authorCommentBadge") != null

        return SongComment(
            id = id,
            author = legacy["authorText"]?.text()?.takeIf { it.isNotBlank() } ?: "Unknown",
            avatarUrl = avatarUrl,
            text = contentText,
            publishedTime = legacy["publishedTimeText"]?.text()?.takeIf { it.isNotBlank() },
            likeCount = rawLikes,
            replyCount = replyCount,
            replyContinuation = replyContinuation,
            isVerified = hasVerifiedBadge,
            isCreator = legacy.bool("authorIsChannelOwner") == true,
            isPinned = legacy.objOrNull("pinnedCommentBadge") != null,
            isHearted = false,
            creatorName = null,
        )
    }

    private data class EntityMaps(
        val comments: Map<String, JsonObject>,
        val toolbarStates: Map<String, JsonObject>,
    )

    private fun JsonObject.extractEntityPayloads(): EntityMaps {
        val comments = mutableMapOf<String, JsonObject>()
        val toolbarStates = mutableMapOf<String, JsonObject>()
        val mutations = objOrNull("frameworkUpdates")
            ?.objOrNull("entityBatchUpdate")
            ?.arr("mutations")
            .orEmpty()
        for (mutation in mutations) {
            val obj = mutation.objOrNull() ?: continue
            val key = obj.str("entityKey") ?: continue
            val payload = obj.objOrNull("payload") ?: continue
            payload.objOrNull("commentEntityPayload")?.let { comments[key] = it }
            payload.objOrNull("engagementToolbarStateEntityPayload")?.let { toolbarStates[key] = it }
        }
        return EntityMaps(comments, toolbarStates)
    }

    private fun JsonObject.headerContinuationItems(): List<JsonObject> {
        val endpoints = arr("onResponseReceivedEndpoints")
            .ifEmpty { arr("onResponseReceivedActions") }
        val result = mutableListOf<JsonObject>()
        for (ep in endpoints) {
            val reload = ep.objOrNull()?.objOrNull("reloadContinuationItemsCommand") ?: continue
            if (reload.str("slot") == "RELOAD_CONTINUATION_SLOT_HEADER") {
                reload.arr("continuationItems").mapNotNullTo(result) { it.objOrNull() }
            }
        }
        return result
    }

    private fun JsonObject.continuationItems(preferBody: Boolean): List<JsonObject> {
        val endpoints = arr("onResponseReceivedEndpoints")
            .ifEmpty { arr("onResponseReceivedActions") }
        val body = mutableListOf<JsonObject>()
        val other = mutableListOf<JsonObject>()
        for (ep in endpoints) {
            val epObj = ep.objOrNull() ?: continue
            epObj.objOrNull("reloadContinuationItemsCommand")?.let { cmd ->
                val slot = cmd.str("slot")
                if (slot == "RELOAD_CONTINUATION_SLOT_HEADER") return@let
                val target = if (slot == "RELOAD_CONTINUATION_SLOT_BODY") body else other
                cmd.arr("continuationItems").mapNotNullTo(target) { it.objOrNull() }
            }
            epObj.objOrNull("appendContinuationItemsAction")?.let { action ->
                action.arr("continuationItems").mapNotNullTo(body) { it.objOrNull() }
            }
        }
        return if (preferBody && body.isNotEmpty()) body else (body + other)
    }

    private fun JsonObject.continuationToken(): String? {
        val direct = objOrNull("continuationEndpoint")
            ?.objOrNull("continuationCommand")
            ?.str("token")
            ?.takeIf { it.isNotBlank() }
        if (direct != null) return direct
        return objOrNull("button")
            ?.objOrNull("buttonRenderer")
            ?.objOrNull("command")
            ?.objOrNull("continuationCommand")
            ?.str("token")
            ?.takeIf { it.isNotBlank() }
    }

    private fun JsonObject.looksDisabledMessage(): Boolean {
        val text = (this["text"]?.text() ?: this["subtext"]?.text()).orEmpty().lowercase()
        return text.contains("turned off") ||
            text.contains("disabled") ||
            text.contains("comments are off")
    }

    private fun parseCompactInt(raw: String?): Int {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return 0
        text.toIntOrNull()?.let { return it }
        val clean = text.replace(",", "")
        val multiplier = when {
            clean.endsWith("K", ignoreCase = true) -> 1_000.0
            clean.endsWith("M", ignoreCase = true) -> 1_000_000.0
            else -> return 0
        }
        return (clean.dropLast(1).toDoubleOrNull()?.times(multiplier))?.toInt() ?: 0
    }

    private fun String.normalizeUrl(): String =
        if (startsWith("//")) "https:$this" else this

    private fun JsonElement.objOrNull(): JsonObject? = this as? JsonObject
    private fun JsonObject.objOrNull(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): List<JsonElement> = (this[key] as? JsonArray).orEmpty()
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.toBooleanStrictOrNull()

    private fun JsonElement.text(): String? = (this as? JsonObject)?.let {
        it.str("simpleText") ?: (it["runs"] as? JsonArray)?.joinToString("") { run ->
            (run as? JsonObject)?.str("text").orEmpty()
        }
    }?.takeIf { it.isNotBlank() }

    private fun JsonElement.findFirst(key: String): JsonObject? = when (this) {
        is JsonObject -> (this[key] as? JsonObject)
            ?: values.firstNotNullOfOrNull { it.findFirst(key) }
        is JsonArray -> firstNotNullOfOrNull { it.findFirst(key) }
        else -> null
    }
}
