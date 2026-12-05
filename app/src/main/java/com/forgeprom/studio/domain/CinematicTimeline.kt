package com.forgeprom.studio.domain

/** Stable ordering operations for episode scenes; IDs remain unchanged when reordered. */
object CinematicTimeline {
    fun moveScene(document: CinematicDocument, episodeNumber: Int, index: Int, delta: Int): CinematicDocument {
        require(delta == -1 || delta == 1)
        return document.copy(episodes = document.episodes.map { episode ->
            if (episode.number != episodeNumber) return@map episode
            val scenes = episode.scenes.toMutableList()
            val target = index + delta
            if (index !in scenes.indices || target !in scenes.indices) return@map episode
            val moving = scenes[index]
            scenes[index] = scenes[target]
            scenes[target] = moving
            episode.copy(scenes = scenes.mapIndexed { newIndex, scene -> scene.copy(number = newIndex + 1) })
        })
    }
}
