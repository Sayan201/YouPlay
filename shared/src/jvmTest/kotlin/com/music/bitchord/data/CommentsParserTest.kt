package com.music.bitchord.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CommentsParserTest {

    private fun parse(raw: String) = Json.parseToJsonElement(raw).jsonObject

    @Test
    fun `parseInitial extracts token count and sort menu`() {
        val json = parse(
            """
            {
              "engagementPanels": [
                {
                  "engagementPanelSectionListRenderer": {
                    "panelIdentifier": "engagement-panel-comments-section",
                    "header": {
                      "engagementPanelTitleHeaderRenderer": {
                        "contextualInfo": { "runs": [ { "text": "2.4M" } ] },
                        "menu": {
                          "sortFilterSubMenuRenderer": {
                            "subMenuItems": [
                              {
                                "title": "Top",
                                "selected": true,
                                "serviceEndpoint": { "continuationCommand": { "token": "tok_top" } }
                              },
                              {
                                "title": "Newest",
                                "selected": false,
                                "serviceEndpoint": { "continuationCommand": { "token": "tok_new" } }
                              }
                            ]
                          }
                        }
                      }
                    },
                    "content": {
                      "sectionListRenderer": {
                        "contents": [
                          {
                            "itemSectionRenderer": {
                              "sectionIdentifier": "comment-item-section",
                              "contents": [
                                {
                                  "continuationItemRenderer": {
                                    "continuationEndpoint": { "continuationCommand": { "token": "tok_init" } }
                                  }
                                }
                              ]
                            }
                          }
                        ]
                      }
                    }
                  }
                }
              ]
            }
            """.trimIndent(),
        )

        val info = CommentsParser.parseInitial(json)
        assertFalse(info.disabled)
        assertEquals("tok_init", info.continuation)
        assertEquals("2.4M", info.totalCount)
        assertEquals(2, info.sortOptions.size)
        assertEquals("Top", info.sortOptions[0].title)
        assertTrue(info.sortOptions[0].selected)
        assertEquals("tok_new", info.sortOptions[1].token)
    }

    @Test
    fun `parseInitial marks disabled comments when messageRenderer says turned off`() {
        val json = parse(
            """
            {
              "engagementPanels": [
                {
                  "engagementPanelSectionListRenderer": {
                    "panelIdentifier": "engagement-panel-comments-section",
                    "content": {
                      "sectionListRenderer": {
                        "contents": [
                          {
                            "itemSectionRenderer": {
                              "contents": [
                                {
                                  "messageRenderer": {
                                    "text": { "runs": [ { "text": "Comments are turned off. " } ] }
                                  }
                                }
                              ]
                            }
                          }
                        ]
                      }
                    }
                  }
                }
              ]
            }
            """.trimIndent(),
        )

        val info = CommentsParser.parseInitial(json)
        assertTrue(info.disabled)
        assertNull(info.continuation)
    }

    @Test
    fun `parsePage decodes modern commentEntityPayload threads and pagination`() {
        val json = parse(
            """
            {
              "onResponseReceivedEndpoints": [
                {
                  "reloadContinuationItemsCommand": {
                    "slot": "RELOAD_CONTINUATION_SLOT_HEADER",
                    "continuationItems": [ { "commentsHeaderRenderer": {} } ]
                  }
                },
                {
                  "reloadContinuationItemsCommand": {
                    "slot": "RELOAD_CONTINUATION_SLOT_BODY",
                    "continuationItems": [
                      {
                        "commentThreadRenderer": {
                          "commentViewModel": {
                            "commentViewModel": {
                              "commentKey": "ck1",
                              "toolbarStateKey": "ts1",
                              "commentId": "c1",
                              "pinnedText": "Pinned by Artist"
                            }
                          },
                          "replies": {
                            "commentRepliesRenderer": {
                              "contents": [
                                {
                                  "continuationItemRenderer": {
                                    "continuationEndpoint": {
                                      "continuationCommand": { "token": "tok_replies_1" }
                                    }
                                  }
                                }
                              ]
                            }
                          }
                        }
                      },
                      {
                        "continuationItemRenderer": {
                          "continuationEndpoint": { "continuationCommand": { "token": "tok_page_2" } }
                        }
                      }
                    ]
                  }
                }
              ],
              "frameworkUpdates": {
                "entityBatchUpdate": {
                  "mutations": [
                    {
                      "entityKey": "ck1",
                      "payload": {
                        "commentEntityPayload": {
                          "properties": {
                            "commentId": "c1",
                            "content": { "content": "Instant classic." },
                            "publishedTime": "5 days ago"
                          },
                          "author": {
                            "displayName": "@Listener",
                            "avatarThumbnailUrl": "//yt3.ggpht.com/avatar.jpg",
                            "isVerified": true,
                            "isCreator": false
                          },
                          "toolbar": {
                            "likeCountNotliked": "1.4K",
                            "replyCount": "32",
                            "heartActiveTooltip": "❤ by @Artist"
                          }
                        }
                      }
                    },
                    {
                      "entityKey": "ts1",
                      "payload": {
                        "engagementToolbarStateEntityPayload": {
                          "heartState": "TOOLBAR_HEART_STATE_HEARTED"
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        )

        val result = assertIs<CommentsResult.Loaded>(CommentsParser.parsePage(json, isReplyPage = false))
        assertEquals("tok_page_2", result.nextContinuation)
        assertEquals(1, result.comments.size)
        val c = result.comments.single()
        assertEquals("c1", c.id)
        assertEquals("@Listener", c.author)
        assertEquals("https://yt3.ggpht.com/avatar.jpg", c.avatarUrl)
        assertEquals("Instant classic.", c.text)
        assertEquals("5 days ago", c.publishedTime)
        assertEquals("1.4K", c.likeCount)
        assertEquals(32, c.replyCount)
        assertEquals("tok_replies_1", c.replyContinuation)
        assertTrue(c.isVerified)
        assertTrue(c.isPinned)
        assertTrue(c.isHearted)
        assertEquals("@Artist", c.creatorName)
    }

    @Test
    fun `parseReplies handles single-nested commentViewModel and button continuation`() {
        val json = parse(
            """
            {
              "onResponseReceivedEndpoints": [
                {
                  "appendContinuationItemsAction": {
                    "continuationItems": [
                      {
                        "commentViewModel": {
                          "commentKey": "rk1",
                          "commentId": "r1"
                        }
                      },
                      {
                        "continuationItemRenderer": {
                          "button": {
                            "buttonRenderer": {
                              "command": {
                                "continuationCommand": { "token": "tok_more_replies" }
                              }
                            }
                          }
                        }
                      }
                    ]
                  }
                }
              ],
              "frameworkUpdates": {
                "entityBatchUpdate": {
                  "mutations": [
                    {
                      "entityKey": "rk1",
                      "payload": {
                        "commentEntityPayload": {
                          "properties": {
                            "commentId": "r1",
                            "content": { "content": "Agreed!" },
                            "publishedTime": "2 days ago"
                          },
                          "author": {
                            "displayName": "@Friend",
                            "avatarThumbnailUrl": "https://yt3.ggpht.com/f.jpg"
                          },
                          "toolbar": {
                            "likeCountNotliked": " ",
                            "replyCount": "0"
                          }
                        }
                      }
                    }
                  ]
                }
              }
            }
            """.trimIndent(),
        )

        val result = CommentsParser.parseReplies(json)
        assertEquals("tok_more_replies", result.nextContinuation)
        assertEquals(1, result.replies.size)
        assertEquals("Agreed!", result.replies[0].text)
        assertNull(result.replies[0].likeCount)
    }

    @Test
    fun `parsePage supports legacy commentRenderer fallback`() {
        val json = parse(
            """
            {
              "onResponseReceivedEndpoints": [
                {
                  "reloadContinuationItemsCommand": {
                    "slot": "RELOAD_CONTINUATION_SLOT_BODY",
                    "continuationItems": [
                      {
                        "commentThreadRenderer": {
                          "comment": {
                            "commentRenderer": {
                              "commentId": "leg1",
                              "authorText": { "simpleText": "OldSchool" },
                              "authorThumbnail": { "thumbnails": [ { "url": "//img/a.jpg" } ] },
                              "contentText": { "runs": [ { "text": "Great track" } ] },
                              "publishedTimeText": { "runs": [ { "text": "1 year ago" } ] },
                              "voteCount": { "simpleText": "42" },
                              "replyCount": 3,
                              "authorIsChannelOwner": true
                            }
                          }
                        }
                      }
                    ]
                  }
                }
              ]
            }
            """.trimIndent(),
        )

        val result = assertIs<CommentsResult.Loaded>(CommentsParser.parsePage(json, isReplyPage = false))
        assertEquals(1, result.comments.size)
        val c = result.comments.single()
        assertEquals("leg1", c.id)
        assertEquals("OldSchool", c.author)
        assertEquals("https://img/a.jpg", c.avatarUrl)
        assertEquals("Great track", c.text)
        assertEquals("42", c.likeCount)
        assertEquals(3, c.replyCount)
        assertTrue(c.isCreator)
    }
}
