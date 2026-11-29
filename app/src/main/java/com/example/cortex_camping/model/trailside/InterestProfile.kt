package com.example.cortex_camping.model.trailside

class InterestProfile {
    private val campsiteScores = mutableMapOf<String, Double>()
    private val tagScores = mutableMapOf<String, Double>()
    private val seenClipIds = mutableSetOf<String>()

    val isEmpty: Boolean
        get() = campsiteScores.isEmpty() && tagScores.isEmpty()

    val seen: Set<String>
        get() = seenClipIds.toSet()

    fun record(interaction: TrailInteraction) {
        seenClipIds += interaction.clipId
        val weight = interaction.type.weight
        if (interaction.campsiteId.isNotBlank()) campsiteScores.add(interaction.campsiteId, weight)
        interaction.tags.forEach { tagScores.add(normalize(it), weight) }
    }

    fun campsiteAffinity(campsiteId: String): Double = campsiteScores[campsiteId] ?: 0.0

    fun tagAffinity(tags: Collection<String>): Double = tags.sumOf { tagScores[normalize(it)] ?: 0.0 }

    fun topCampsites(limit: Int): List<String> =
        campsiteScores.entries.sortedByDescending { it.value }.take(limit).map { it.key }

    private fun MutableMap<String, Double>.add(key: String, amount: Double) {
        this[key] = (this[key] ?: 0.0) + amount
    }

    private fun normalize(tag: String) = tag.trim().lowercase()

    companion object {
        fun from(interactions: Iterable<TrailInteraction>) = InterestProfile().apply { interactions.forEach(::record) }
    }
}
