/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */



package com.my.kizzy.gateway.entities.presence

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Assets(
    @SerialName("large_image")
    val largeImage: String?,
    @SerialName("small_image")
    val smallImage: String?,
    @SerialName("large_text")
    val largeText: String? = null,
    @SerialName("small_text")
    val smallText: String? = null,
    /** Where the artwork goes when it's clicked. Discord ignores it on clients that don't support it. */
    @SerialName("large_url")
    val largeUrl: String? = null,
    /** The same for the badge in the artwork's corner. */
    @SerialName("small_url")
    val smallUrl: String? = null,
)