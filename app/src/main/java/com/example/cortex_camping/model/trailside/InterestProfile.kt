package com.example.cortex_camping.model.trailside

/**
 * What a user has shown interest in on Trailside, built up from their interactions.
 * Each interaction adds its [InteractionType.weight] to the clip's campsite and tags.
 */
class InterestProfile {
    private val campsiteScores = mutableMapOf<String, Double>()
    private val tagScores = mutableMapOf<String, Double>()
    private val seenClipIds = mutableSetOf<String>()

    /** True if no interactions have added any interest yet. */
    val isEmpty: Boolean
        get() = campsiteScores.isEmpty() && tagScores.isEmpty()

    /** IDs of every clip the user has interacted with. */
    val seen: Set<String>
        get() = seenClipIds.toSet()

    /**
     * Adds one interaction to the profile.
     *
     * @param interaction what the user did and which clip they did it to
     */
    fun record(interaction: TrailInteraction) {
        seenClipIds += interaction.clipId
        val weight = interaction.type.weight
        if (interaction.campsiteId.isNotBlank()) campsiteScores.add(interaction.campsiteId, weight)
        interaction.tags.forEach { tagScores.add(normalize(it), weight) }
    }

    /** How interested the user is in [campsiteId], 0.0 if not at all. */
    fun campsiteAffinity(campsiteId: String): Double = campsiteScores[campsiteId] ?: 0.0

    /** The user's combined interest in [tags], 0.0 if not at all. */
    fun tagAffinity(tags: Collection<String>): Double = tags.sumOf { tagScores[normalize(it)] ?: 0.0 }

    /** The IDs of up to [limit] campsites the user is most interested in, most interesting first. */
    fun topCampsites(limit: Int): List<String> =
        campsiteScores.entries.sortedByDescending { it.value }.take(limit).map { it.key }

    private fun MutableMap<String, Double>.add(key: String, amount: Double) {
        this[key] = (this[key] ?: 0.0) + amount
    }

    private fun normalize(tag: String) = tag.trim().lowercase()

    companion object {
        /** Builds a profile from a user's past [interactions]. */
        fun from(interactions: Iterable<TrailInteraction>) = InterestProfile().apply { interactions.forEach(::record) }
    }
}
