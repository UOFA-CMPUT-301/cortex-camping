package com.example.cortex_camping.model.trailside

object TrailShareLink {
    private const val PREFIX = "cortexcamping://trailside/"

    const val CLIP_ARG = "clip"
    const val URI_PATTERN = "$PREFIX{$CLIP_ARG}"

    fun forClip(clip: TrailClip): String = PREFIX + clip.id

    fun clipIdFrom(link: String): String? =
        link.trim()
            .takeIf { it.startsWith(PREFIX) }
            ?.removePrefix(PREFIX)
            ?.substringBefore('?')
            ?.trimEnd('/')
            ?.takeIf { it.isNotBlank() && '/' !in it }
}
