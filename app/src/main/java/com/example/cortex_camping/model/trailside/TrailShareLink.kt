package com.example.cortex_camping.model.trailside

/** Builds and parses the deep links used to share Trailside clips. */
object TrailShareLink {
    private const val PREFIX = "cortexcamping://trailside/"

    /** Navigation argument that holds the clip ID. */
    const val CLIP_ARG = "clip"
    /** Deep link pattern for the navigation graph. */
    const val URI_PATTERN = "$PREFIX{$CLIP_ARG}"

    /** The share link for [clip]. */
    fun forClip(clip: TrailClip): String = PREFIX + clip.id

    /** The clip ID in [link], or null if it isn't a valid clip link. */
    fun clipIdFrom(link: String): String? =
        link.trim()
            .takeIf { it.startsWith(PREFIX) }
            ?.removePrefix(PREFIX)
            ?.substringBefore('?')
            ?.trimEnd('/')
            ?.takeIf { it.isNotBlank() && '/' !in it }
}
