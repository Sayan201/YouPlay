package com.music.bitchord.data.innertube

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class YtmAutomixParserTest {

    private fun parseJson(raw: String) = Json.parseToJsonElement(raw).jsonObject

    @Test
    fun parseWatchAutomixEndpointReadsPlaylistIdAndVerbatimParams() {
        val response = parseJson(
            """
            {
              "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                  "tabbedRenderer": {
                    "watchNextTabbedResultsRenderer": {
                      "tabs": [
                        {
                          "tabRenderer": {
                            "content": {
                              "musicQueueRenderer": {
                                "content": {
                                  "playlistPanelRenderer": {
                                    "contents": [
                                      {
                                        "playlistPanelVideoRenderer": {
                                          "videoId": "W8a4sUabCUo",
                                          "title": { "runs": [ { "text": "Dandelions" } ] },
                                          "longBylineText": { "runs": [ { "text": "Ruth B." } ] }
                                        }
                                      },
                                      {
                                        "automixPreviewVideoRenderer": {
                                          "content": {
                                            "automixPlaylistVideoRenderer": {
                                              "navigationEndpoint": {
                                                "watchPlaylistEndpoint": {
                                                  "playlistId": "RDAMVMW8a4sUabCUo",
                                                  "params": "wAEB8gECeAE%3D"
                                                }
                                              }
                                            }
                                          }
                                        }
                                      }
                                    ]
                                  }
                                }
                              }
                            }
                          }
                        }
                      ]
                    }
                  }
                }
              }
            }
            """.trimIndent(),
        )

        val endpoint = InnertubeParser.parseWatchAutomixEndpoint(response)
        assertEquals(
            InnertubeParser.WatchEndpoint(
                playlistId = "RDAMVMW8a4sUabCUo",
                params = "wAEB8gECeAE%3D",
            ),
            endpoint,
        )
    }

    @Test
    fun parseWatchAutomixEndpointReturnsNullWhenAbsent() {
        val response = parseJson(
            """
            {
              "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {}
              }
            }
            """.trimIndent(),
        )
        assertNull(InnertubeParser.parseWatchAutomixEndpoint(response))
    }
}
