package com.screencompanions.app.engine

import com.screencompanions.app.characters.aviator.AviatorCharacterPack

object CharacterRegistry {

    /**
     * Add future cast members here one at a time.
     * Both CompanionStageView and the Hangar UI read from this list dynamically.
     */
    val availablePacks: List<CharacterPack> by lazy {
        listOf(
            AviatorCharacterPack(),
            com.screencompanions.app.characters.dogpack.DogPackCharacterPack()
        )
    }

    fun findPackById(id: String): CharacterPack? {
        return availablePacks.firstOrNull { it.manifest.id == id }
    }
}
