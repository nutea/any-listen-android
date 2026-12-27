package io.github.nutea.anylisten.core.model

enum class PlayerStyle(val hasWave: Boolean = false) {
    CLASSIC, IMMERSIVE,
    COSMIC_DUST(true), PULSE_PARTICLES(true), CRYSTAL_WAVE(true),
    SILK_RIBBON(true), VINYL(true), ECHO_ARCS(true);

    val isDarkPlayer: Boolean get() = this != CLASSIC

    companion object {
        fun decode(value: String?): PlayerStyle = entries.firstOrNull { it.name == value } ?: CLASSIC
    }
}
