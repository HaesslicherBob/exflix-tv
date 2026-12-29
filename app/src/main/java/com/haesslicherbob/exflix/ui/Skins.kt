package com.haesslicherbob.exflix.ui

import androidx.compose.runtime.Composable
import com.haesslicherbob.exflix.Screen

/**
 * Ein Design bringt auf Wunsch eigene Bedienung mit: den Rahmen (Navigation) und die Hauptbildschirme.
 * Was ein Skin nicht überschreibt, übernimmt er vom klassischen Aufbau. Ein weiteres Design:
 * `Look` um einen Eintrag ergänzen und seinen Skin mit [Design.register] anmelden.
 */
interface Skin {
    @Composable fun Frame(screen: Screen, content: @Composable () -> Unit) = MenuFrame(screen, content)
    @Composable fun Start(kind: String?) = StartScreen(kind)
    @Composable fun Detail(id: String, episode: String? = null) = DetailScreen(id, episode)
    @Composable fun Player(id: String, restart: Boolean, version: String?) = PlayerScreen(id, restart, version)
    @Composable fun Search() = SearchScreen()
}

object ClassicSkin : Skin
